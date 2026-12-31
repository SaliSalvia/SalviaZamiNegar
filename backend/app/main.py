from __future__ import annotations

import json
import math
import secrets
import uuid
from typing import List, Optional

from fastapi import BackgroundTasks, Depends, FastAPI, Header, HTTPException, Request, status
from fastapi.middleware.cors import CORSMiddleware
from pydantic import BaseModel, Field
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from .config import settings
from .db import Base, SessionLocal, engine, get_db, get_db_backend_name
from .models import (
    AreaModel,
    CandidateReviewModel,
    FieldReportModel,
    JobModel,
    LayerOutputModel,
)
from .services.agentmail_service import (
    AgentmailConfigurationError,
    InvalidWebhookPayload,
    InvalidWebhookSignature,
    get_agentmail_adapter,
)
from .services.insar_service import check_insar_coverage, compute_insar_window, get_insar_source_mode
from .services.sentinel2_service import check_sentinel2_coverage, compute_sentinel2_indices
from .services.storage_cache import upload_layer_json_if_configured

Base.metadata.create_all(bind=engine)

app = FastAPI(
    title="زمین‌نگار میراث — Backend API",
    version="1.0.0",
    description="Lightweight FastAPI + Rasterio COG service for Sentinel-2 and InSAR screening layers.",
)

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_methods=["*"],
    allow_headers=["*"],
)


def verify_token(authorization: Optional[str] = Header(default=None)):
    expected = settings.API_BEARER_TOKEN
    if not expected:
        # Never silently disable authentication in a deployed environment.
        # Keep /health public, but fail closed for every protected endpoint.
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="احراز هویت سرور پیکربندی نشده است؛ API_BEARER_TOKEN را تنظیم کنید.",
        )
    if not authorization or not authorization.startswith("Bearer "):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="توکن Bearer الزامی است.",
        )
    supplied = authorization[len("Bearer ") :].strip()
    if not secrets.compare_digest(supplied, expected):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="توکن نامعتبر است.",
        )


class AreaCreateRequest(BaseModel):
    name: str = Field(min_length=1, max_length=255)
    min_lat: float = Field(ge=-80.0, le=80.0)
    max_lat: float = Field(ge=-80.0, le=80.0)
    min_lon: float = Field(ge=-180.0, le=180.0)
    max_lon: float = Field(ge=-180.0, le=180.0)
    area_width_meters: float = Field(default=1000.0, gt=50.0, le=50000.0)


class JobCreateRequest(BaseModel):
    layers: List[str] = Field(default_factory=lambda: ["s2_ndmi", "s2_smtv", "insar_velocity"])


class ReviewCreateRequest(BaseModel):
    decision: str = Field(min_length=1, max_length=32)
    reason: str = Field(default="", max_length=2000)


class FieldReportCreateRequest(BaseModel):
    client_uuid: str = Field(min_length=4, max_length=128)
    candidate_key: str = Field(min_length=1, max_length=128)
    lat: float = Field(ge=-90.0, le=90.0)
    lon: float = Field(ge=-180.0, le=180.0)
    finding_type: str = Field(min_length=1, max_length=255)
    observation: str = Field(min_length=1, max_length=4000)


def _approx_width_meters(min_lat: float, max_lat: float, min_lon: float, max_lon: float) -> float:
    mid_lat = math.radians((min_lat + max_lat) / 2.0)
    h = abs(max_lat - min_lat) * 111320.0
    w = abs(max_lon - min_lon) * 111320.0 * math.cos(mid_lat)
    return max(h, w)


@app.get("/health")
def health():
    return {
        "status": "ok",
        "service": "zeminegar-backend",
        "db_backend": get_db_backend_name(),
        "s2_grid_size": settings.S2_GRID_SIZE,
        "insar_grid_size": settings.INSAR_GRID_SIZE,
        "max_aoi_width_meters": int(settings.MAX_AOI_WIDTH_METERS),
        "s2_composite_scenes": settings.S2_COMPOSITE_SCENES,
        "s2_max_cloud_cover": settings.MAX_CLOUD_COVER,
        "s2_fallback_cloud_cover": settings.S2_FALLBACK_CLOUD_COVER,
        "s2_days_back": settings.S2_DAYS_BACK,
        "s2_min_valid_pixel_pct": settings.S2_MIN_VALID_PIXEL_PCT,
        "s2_bare_soil_ndvi_max": settings.S2_BARE_SOIL_NDVI_MAX,
        "s2_resampling": settings.S2_RESAMPLING,
        "insar_configured": bool(settings.INSAR_VELOCITY_TIFF_URL),
        "insar_source_mode": get_insar_source_mode(),
        "firebase_storage_cache": bool(settings.FIREBASE_STORAGE_BUCKET),
    }


@app.post("/webhooks/agentmail")
async def agentmail_inbound_webhook(request: Request):
    payload = await request.body()
    try:
        adapter = get_agentmail_adapter()
    except AgentmailConfigurationError as exc:
        raise HTTPException(status_code=503, detail="AgentMail پیکربندی نشده است.") from exc
    try:
        result = adapter.handle_webhook_event(payload, dict(request.headers))
    except InvalidWebhookSignature as exc:
        raise HTTPException(status_code=401, detail="امضای وبهوک معتبر نیست.") from exc
    except InvalidWebhookPayload as exc:
        raise HTTPException(status_code=400, detail="بدنه وبهوک نامعتبر است.") from exc
    return {
        "ok": True,
        "status": result.status,
        "event_id": result.event_id,
        "pending_replies": len(adapter.pending_replies),
    }


@app.post("/projects/areas", dependencies=[Depends(verify_token)])
def register_area(req: AreaCreateRequest, db: Session = Depends(get_db)):
    coords = (req.min_lat, req.max_lat, req.min_lon, req.max_lon, req.area_width_meters)
    if not all(math.isfinite(v) for v in coords) or req.max_lat <= req.min_lat or req.max_lon <= req.min_lon:
        raise HTTPException(status_code=400, detail="مختصات محدوده نامعتبر است.")
    approx_w = _approx_width_meters(req.min_lat, req.max_lat, req.min_lon, req.max_lon)
    if approx_w > settings.MAX_AOI_WIDTH_METERS:
        raise HTTPException(
            status_code=400,
            detail=f"بیشینه عرض مجاز روی این سرور {int(settings.MAX_AOI_WIDTH_METERS)} متر است.",
        )
    area_id = uuid.uuid4().hex[:16]
    row = AreaModel(
        id=area_id,
        name=req.name.strip(),
        min_lat=req.min_lat,
        max_lat=req.max_lat,
        min_lon=req.min_lon,
        max_lon=req.max_lon,
        area_width_meters=req.area_width_meters,
    )
    db.add(row)
    db.commit()
    return {"area_id": area_id, "name": row.name}


@app.get("/areas/{area_id}/coverage", dependencies=[Depends(verify_token)])
def get_area_coverage(area_id: str, db: Session = Depends(get_db)):
    area = db.query(AreaModel).filter(AreaModel.id == area_id).first()
    if not area:
        raise HTTPException(status_code=404, detail="محدوده یافت نشد.")
    s2 = check_sentinel2_coverage(area.min_lat, area.max_lat, area.min_lon, area.max_lon)
    insar = check_insar_coverage(area.min_lat, area.max_lat, area.min_lon, area.max_lon)
    return {
        "area_id": area.id,
        "layers": [
            s2,
            {
                **s2,
                "layer_name": "s2_smtv",
                "note_fa": s2["note_fa"].replace("Sentinel-2 L2A", "شاخص رطوبت خاک لخت SMTVI"),
            },
            insar,
        ],
    }


def _run_processing_job(job_id: str, area_id: str, requested_layers: List[str]):
    db = SessionLocal()
    try:
        job = db.query(JobModel).filter(JobModel.id == job_id).first()
        area = db.query(AreaModel).filter(AreaModel.id == area_id).first()
        if not job or not area:
            return

        job.status = "running"
        job.progress = 0.15
        job.message = "در حال جستجوی تصویر کم‌ابر Sentinel-2 در STAC..."
        db.commit()

        produced: List[str] = []
        notes: List[str] = []
        wants_s2 = any(l in requested_layers for l in ("s2_ndmi", "s2_smtv"))
        wants_insar = "insar_velocity" in requested_layers

        if wants_s2:
            s2_layers, s2_msg = compute_sentinel2_indices(
                area.min_lat,
                area.max_lat,
                area.min_lon,
                area.max_lon,
                grid_size=settings.S2_GRID_SIZE,
            )
            notes.append(s2_msg)
            for layer in s2_layers:
                if layer["layer_name"] not in requested_layers:
                    continue
                storage_uri = upload_layer_json_if_configured(
                    f"layers/{area_id}/{job_id}_{layer['layer_name']}.json", layer
                )
                db.add(
                    LayerOutputModel(
                        id=f"{job_id}_{layer['layer_name']}",
                        job_id=job_id,
                        area_id=area_id,
                        layer_name=layer["layer_name"],
                        source=layer["source"],
                        resolution_meters=layer["resolution_meters"],
                        scene_date=layer["scene_date"],
                        cloud_cover_pct=layer["cloud_cover_pct"],
                        unit=layer["unit"],
                        rows=layer["rows"],
                        cols=layer["cols"],
                        min_value=layer["min_value"],
                        max_value=layer["max_value"],
                        payload_json=json.dumps(layer, ensure_ascii=False),
                        storage_uri=storage_uri,
                    )
                )
                produced.append(layer["layer_name"])
            job.progress = 0.68
            job.message = "لایه Sentinel-2 بررسی شد؛ در حال بررسی نشست زمین InSAR..."
            db.commit()

        if wants_insar:
            insar = compute_insar_window(
                area.min_lat,
                area.max_lat,
                area.min_lon,
                area.max_lon,
                grid_size=settings.INSAR_GRID_SIZE,
            )
            if insar is not None:
                storage_uri = upload_layer_json_if_configured(
                    f"layers/{area_id}/{job_id}_insar_velocity.json", insar
                )
                db.add(
                    LayerOutputModel(
                        id=f"{job_id}_insar_velocity",
                        job_id=job_id,
                        area_id=area_id,
                        layer_name="insar_velocity",
                        source=insar["source"],
                        resolution_meters=insar["resolution_meters"],
                        scene_date=insar["scene_date"],
                        cloud_cover_pct=None,
                        unit=insar["unit"],
                        rows=insar["rows"],
                        cols=insar["cols"],
                        min_value=insar["min_value"],
                        max_value=insar["max_value"],
                        payload_json=json.dumps(insar, ensure_ascii=False),
                        storage_uri=storage_uri,
                    )
                )
                produced.append("insar_velocity")
                notes.append("لایه سرعت نشست زمین InSAR برش داده شد.")
            else:
                notes.append("لایه InSAR پیکربندی نشده یا خارج از پوشش محدوده است.")

        job.status = "done"
        job.progress = 1.0
        job.produced_layers_json = json.dumps(produced)
        job.message = " | ".join(notes) if notes else "پردازش پایان یافت."
        db.commit()
    except Exception as exc:
        db.rollback()
        try:
            job = db.query(JobModel).filter(JobModel.id == job_id).first()
            if job:
                job.status = "failed"
                job.error_text = str(exc)
                job.message = f"خطا در پردازش: {exc}"
                db.commit()
        except Exception:
            pass
    finally:
        db.close()


@app.post("/areas/{area_id}/jobs", dependencies=[Depends(verify_token)])
def create_job(
    area_id: str,
    req: JobCreateRequest,
    background_tasks: BackgroundTasks,
    db: Session = Depends(get_db),
):
    area = db.query(AreaModel).filter(AreaModel.id == area_id).first()
    if not area:
        raise HTTPException(status_code=404, detail="محدوده یافت نشد.")
    allowed_layers = {"s2_ndmi", "s2_smtv", "insar_velocity"}
    filtered_layers = [l for l in req.layers if l in allowed_layers]
    if not filtered_layers:
        raise HTTPException(
            status_code=400,
            detail="حداقل یک لایه معتبر (s2_ndmi, s2_smtv, insar_velocity) باید انتخاب شود.",
        )
    job_id = uuid.uuid4().hex[:16]
    job = JobModel(
        id=job_id,
        area_id=area_id,
        status="queued",
        progress=0.05,
        message="در صف پردازش...",
        requested_layers_json=json.dumps(filtered_layers),
        produced_layers_json="[]",
    )
    db.add(job)
    db.commit()
    background_tasks.add_task(_run_processing_job, job_id, area_id, filtered_layers)
    return {"job_id": job_id, "status": "queued"}


@app.get("/jobs/{job_id}", dependencies=[Depends(verify_token)])
def get_job(job_id: str, db: Session = Depends(get_db)):
    job = db.query(JobModel).filter(JobModel.id == job_id).first()
    if not job:
        raise HTTPException(status_code=404, detail="کار پردازشی یافت نشد.")
    try:
        produced = json.loads(job.produced_layers_json or "[]")
    except ValueError:
        produced = []
    return {
        "job_id": job.id,
        "area_id": job.area_id,
        "status": job.status,
        "progress": job.progress,
        "message": job.message,
        "produced_layers": produced,
        "error": job.error_text,
    }


@app.get("/jobs/{job_id}/layers/{layer_name}", dependencies=[Depends(verify_token)])
def get_job_layer(job_id: str, layer_name: str, db: Session = Depends(get_db)):
    if layer_name not in {"s2_ndmi", "s2_smtv", "insar_velocity"}:
        raise HTTPException(status_code=404, detail="نام لایه معتبر نیست.")
    row = (
        db.query(LayerOutputModel)
        .filter(LayerOutputModel.job_id == job_id, LayerOutputModel.layer_name == layer_name)
        .first()
    )
    if not row:
        raise HTTPException(status_code=404, detail="لایه مورد نظر تولید نشده است.")
    try:
        payload = json.loads(row.payload_json)
    except ValueError as exc:
        raise HTTPException(status_code=500, detail="داده ذخیره‌شده لایه آسیب دیده است.") from exc
    if row.storage_uri:
        payload["storage_uri"] = row.storage_uri
    return payload


@app.post("/candidates/{candidate_key}/reviews", dependencies=[Depends(verify_token)])
def save_review(candidate_key: str, req: ReviewCreateRequest, db: Session = Depends(get_db)):
    normalized_decision = req.decision.strip().lower()
    allowed_decisions = {"pending", "visit", "reject", "needs_data", "needs_more_data", "for_visit", "rejected"}
    if normalized_decision not in allowed_decisions:
        raise HTTPException(
            status_code=400,
            detail="مقدار تصمیم بازبین نامعتبر است.",
        )
    row = CandidateReviewModel(
        candidate_key=candidate_key[:128],
        decision=normalized_decision,
        reason=req.reason.strip(),
    )
    db.add(row)
    db.commit()
    return {"ok": True, "id": row.id, "candidate_key": candidate_key}


@app.post("/field-reports", dependencies=[Depends(verify_token)])
def save_field_report(req: FieldReportCreateRequest, db: Session = Depends(get_db)):
    if not (math.isfinite(req.lat) and math.isfinite(req.lon)):
        raise HTTPException(status_code=400, detail="مختصات گزارش میدانی نامعتبر است.")
    existing = db.query(FieldReportModel).filter(FieldReportModel.client_uuid == req.client_uuid).first()
    if existing:
        return {"ok": True, "id": existing.id, "duplicate": True}
    row = FieldReportModel(
        client_uuid=req.client_uuid,
        candidate_key=req.candidate_key,
        lat=req.lat,
        lon=req.lon,
        finding_type=req.finding_type,
        observation=req.observation,
    )
    db.add(row)
    try:
        db.commit()
    except IntegrityError:
        # Concurrent offline syncs can race after the initial idempotency lookup.
        db.rollback()
        existing = (
            db.query(FieldReportModel)
            .filter(FieldReportModel.client_uuid == req.client_uuid)
            .first()
        )
        if existing:
            return {"ok": True, "id": existing.id, "duplicate": True}
        raise HTTPException(status_code=409, detail="ثبت گزارش میدانی تکراری است.")
    return {"ok": True, "id": row.id, "duplicate": False}
