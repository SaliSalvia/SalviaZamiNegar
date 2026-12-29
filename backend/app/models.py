from datetime import datetime, timezone

from sqlalchemy import Column, DateTime, Float, ForeignKey, Integer, String, Text

from .db import Base


def utcnow() -> datetime:
    return datetime.now(timezone.utc)


class AreaModel(Base):
    __tablename__ = "areas"

    id = Column(String(64), primary_key=True, index=True)
    name = Column(String(255), nullable=False)
    min_lat = Column(Float, nullable=False)
    max_lat = Column(Float, nullable=False)
    min_lon = Column(Float, nullable=False)
    max_lon = Column(Float, nullable=False)
    area_width_meters = Column(Float, nullable=False, default=1000.0)
    created_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)


class JobModel(Base):
    __tablename__ = "jobs"

    id = Column(String(64), primary_key=True, index=True)
    area_id = Column(String(64), ForeignKey("areas.id", ondelete="CASCADE"), nullable=False, index=True)
    status = Column(String(32), nullable=False, default="queued")  # queued, running, done, failed
    progress = Column(Float, nullable=False, default=0.0)
    message = Column(Text, nullable=False, default="")
    requested_layers_json = Column(Text, nullable=False, default="[]")
    produced_layers_json = Column(Text, nullable=False, default="[]")
    error_text = Column(Text, nullable=True)
    created_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)
    updated_at = Column(DateTime(timezone=True), default=utcnow, onupdate=utcnow, nullable=False)


class LayerOutputModel(Base):
    __tablename__ = "layers_meta"

    id = Column(String(128), primary_key=True, index=True)
    job_id = Column(String(64), ForeignKey("jobs.id", ondelete="CASCADE"), nullable=False, index=True)
    area_id = Column(String(64), ForeignKey("areas.id", ondelete="CASCADE"), nullable=False, index=True)
    layer_name = Column(String(64), nullable=False, index=True)
    source = Column(String(255), nullable=False, default="")
    resolution_meters = Column(Float, nullable=False, default=10.0)
    scene_date = Column(String(64), nullable=False, default="")
    cloud_cover_pct = Column(Float, nullable=True)
    unit = Column(String(32), nullable=False, default="")
    rows = Column(Integer, nullable=False)
    cols = Column(Integer, nullable=False)
    min_value = Column(Float, nullable=False)
    max_value = Column(Float, nullable=False)
    payload_json = Column(Text, nullable=False)
    storage_uri = Column(String(512), nullable=True)
    created_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)


class CandidateReviewModel(Base):
    __tablename__ = "reviews"

    id = Column(Integer, primary_key=True, autoincrement=True)
    candidate_key = Column(String(128), nullable=False, index=True)
    decision = Column(String(32), nullable=False)
    reason = Column(Text, nullable=False, default="")
    created_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)


class FieldReportModel(Base):
    __tablename__ = "field_reports"

    id = Column(Integer, primary_key=True, autoincrement=True)
    client_uuid = Column(String(128), unique=True, nullable=False, index=True)
    candidate_key = Column(String(128), nullable=False, index=True)
    lat = Column(Float, nullable=False)
    lon = Column(Float, nullable=False)
    finding_type = Column(String(255), nullable=False)
    observation = Column(Text, nullable=False)
    created_at = Column(DateTime(timezone=True), default=utcnow, nullable=False)
