"""
Real Sentinel-2 L2A windowed reader using Element 84 Earth Search STAC API.
Reads ONLY the byte-range windows covering the user's AOI and combines up to
S2_COMPOSITE_SCENES cloud-masked scenes via pixel-wise nan-median compositing
to suppress residual cloud shadows, transient irrigation, and sensor noise.
"""

from __future__ import annotations

import warnings
from datetime import datetime, timedelta, timezone
from itertools import islice
from typing import Any, Dict, List, Optional, Tuple

import numpy as np
import rasterio
from pystac_client import Client
from rasterio.enums import Resampling
from rasterio.warp import transform_bounds
from rasterio.windows import from_bounds
from shapely.geometry import box

from ..config import settings


def _get_resampling_enum(name: str) -> Resampling:
    mapping = {
        "bilinear": Resampling.bilinear,
        "nearest": Resampling.nearest,
        "average": Resampling.average,
        "cubic": Resampling.cubic,
    }
    return mapping.get((name or "").strip().lower(), Resampling.bilinear)


def _gdal_env() -> Dict[str, str]:
    return {
        "GDAL_DISABLE_READDIR_ON_OPEN": "EMPTY_DIR",
        "CPL_VSIL_CURL_ALLOWED_EXTENSIONS": ".tif,.tiff,.TIF,.TIFF",
        "GDAL_HTTP_TIMEOUT": str(settings.GDAL_HTTP_TIMEOUT),
        "GDAL_HTTP_MAX_RETRY": str(settings.GDAL_HTTP_MAX_RETRY),
        "GDAL_HTTP_RETRY_DELAY": str(settings.GDAL_HTTP_RETRY_DELAY),
        "GDAL_CACHEMAX": str(settings.GDAL_CACHEMAX),
    }


def _search_scenes(
    client: Client,
    aoi_geojson: Dict[str, Any],
    start_dt: datetime,
    end_dt: datetime,
    max_cloud: float,
    max_items: int,
) -> List[Any]:
    common = {
        "collections": ["sentinel-2-l2a"],
        "intersects": aoi_geojson,
        "datetime": f"{start_dt.strftime('%Y-%m-%d')}/{end_dt.strftime('%Y-%m-%d')}",
    }
    try:
        search = client.search(
            **common,
            query={"eo:cloud_cover": {"lt": max_cloud}},
            max_items=max_items,
        )
        items = list(search.items())
    except Exception:
        # Some STAC deployments reject the legacy query extension. Retry without
        # it, then apply the same strict metadata validation locally. Do not pass
        # max_items here: it can truncate the unfiltered result set before a later
        # page contains a scene that satisfies the cloud threshold.
        #
        # Keep the compatibility scan bounded to avoid walking an unexpectedly
        # large catalogue. ItemSearch.items() follows STAC pagination links.
        fallback_scan_limit = max(200, max_items * 10)
        fallback_search = client.search(**common)
        items = list(islice(fallback_search.items(), fallback_scan_limit))

    scored_items = []
    for item in items:
        raw_cloud = item.properties.get("eo:cloud_cover")
        try:
            cloud = float(raw_cloud)
        except (TypeError, ValueError):
            continue
        if not np.isfinite(cloud) or not 0.0 <= cloud <= 100.0 or cloud >= max_cloud:
            continue
        scored_items.append((cloud, item))

    scored_items.sort(
        key=lambda pair: (
            pair[0],
            -(pair[1].datetime.timestamp() if pair[1].datetime else 0.0),
        )
    )
    return [item for _, item in scored_items]


def _find_candidate_scenes(
    min_lon: float,
    min_lat: float,
    max_lon: float,
    max_lat: float,
    limit: Optional[int] = None,
    days_back: Optional[int] = None,
    strict_cloud: Optional[float] = None,
    fallback_cloud: Optional[float] = None,
) -> Tuple[List[Any], bool, float]:
    """
    Returns (selected_items, used_fallback, applied_cloud_cap).
    Tries strict cloud threshold first; falls back only when zero strict scenes match.
    """
    max_n = max(1, limit if limit is not None else settings.S2_COMPOSITE_SCENES)
    lookback = max(14, days_back if days_back is not None else settings.S2_DAYS_BACK)
    cap_strict = strict_cloud if strict_cloud is not None else settings.MAX_CLOUD_COVER
    cap_fallback = max(
        cap_strict,
        fallback_cloud if fallback_cloud is not None else settings.S2_FALLBACK_CLOUD_COVER,
    )
    max_items = max(max_n, settings.S2_MAX_ITEMS)

    client = Client.open(settings.STAC_API_URL)
    end_dt = datetime.now(timezone.utc)
    start_dt = end_dt - timedelta(days=lookback)
    aoi = box(min_lon, min_lat, max_lon, max_lat).__geo_interface__

    items = _search_scenes(client, aoi, start_dt, end_dt, cap_strict, max_items)
    if items:
        return items[:max_n], False, cap_strict

    if cap_fallback > cap_strict:
        fallback_items = _search_scenes(client, aoi, start_dt, end_dt, cap_fallback, max_items)
        if fallback_items:
            return fallback_items[:max_n], True, cap_fallback

    return [], False, cap_strict


def check_sentinel2_coverage(
    min_lat: float, max_lat: float, min_lon: float, max_lon: float
) -> Dict[str, Any]:
    try:
        scenes, used_fallback, applied_cap = _find_candidate_scenes(
            min_lon, min_lat, max_lon, max_lat
        )
        if not scenes:
            return {
                "layer_name": "s2_ndmi",
                "status": "unavailable",
                "resolution_meters": 20.0,
                "date": "",
                "cloud_cover_pct": None,
                "note_fa": (
                    f"در {settings.S2_DAYS_BACK} روز گذشته تصویر Sentinel-2 کم‌ابر "
                    f"(سقف {settings.S2_FALLBACK_CLOUD_COVER:.0f}٪) یافت نشد."
                ),
            }
        scene = scenes[0]
        cloud = float(scene.properties.get("eo:cloud_cover", 0.0))
        date_str = scene.datetime.strftime("%Y-%m-%d") if scene.datetime else ""
        status = "available" if (not used_fallback and cloud <= settings.MAX_CLOUD_COVER) else "low_quality"
        mode_note = (
            f"حالت جایگزین ابر تا {applied_cap:.0f}٪"
            if used_fallback
            else f"حالت سخت‌گیرانه ابر ≤{applied_cap:.0f}٪"
        )
        comp_note = (
            f"آماده ترکیب میانه {len(scenes)} صحنه"
            if len(scenes) > 1
            else "۱ صحنه قابل دسترس"
        )
        return {
            "layer_name": "s2_ndmi",
            "status": status,
            "resolution_meters": 20.0,
            "date": date_str,
            "cloud_cover_pct": round(cloud, 1),
            "scene_id": scene.id,
            "composite_candidates": len(scenes),
            "note_fa": (
                f"تصویر Sentinel-2 L2A تاریخ {date_str} با پوشش ابر کل صحنه {cloud:.1f}% "
                f"({comp_note} · {mode_note} · تفکیک واقعی باند SWIR16: ۲۰ متر)."
            ),
        }
    except Exception as exc:
        return {
            "layer_name": "s2_ndmi",
            "status": "unavailable",
            "resolution_meters": 20.0,
            "date": "",
            "cloud_cover_pct": None,
            "note_fa": f"خطا در استعلام کاتالوگ STAC: {exc}",
        }


def _extract_scale_offset(src: rasterio.DatasetReader, asset_obj: Any) -> Tuple[float, float]:
    """
    Sentinel-2 L2A Collection 1 / PB >= 04.00 scenes include an additive offset (-0.1 / -1000 DN).
    Prefer dataset scales/offsets, falling back to STAC raster:bands metadata, then standard 0.0001/0.0.
    """
    scale = float(src.scales[0]) if src.scales and src.scales[0] not in (None, 0) else 0.0
    offset = float(src.offsets[0]) if src.offsets and src.offsets[0] is not None else 0.0
    if scale > 0.0 and (scale != 1.0 or offset != 0.0):
        return scale, offset

    extra = getattr(asset_obj, "extra_fields", None) or {}
    raster_bands = extra.get("raster:bands")
    if isinstance(raster_bands, list) and raster_bands:
        b0 = raster_bands[0]
        if isinstance(b0, dict):
            rb_scale = b0.get("scale")
            rb_offset = b0.get("offset")
            if isinstance(rb_scale, (int, float)) and rb_scale > 0:
                return float(rb_scale), float(rb_offset) if isinstance(rb_offset, (int, float)) else 0.0

    return 0.0001, 0.0


def _read_band_window(
    asset_obj: Any,
    min_lon: float,
    min_lat: float,
    max_lon: float,
    max_lat: float,
    out_shape: Tuple[int, int],
) -> np.ndarray:
    href = asset_obj.href
    resampling = _get_resampling_enum(settings.S2_RESAMPLING)
    with rasterio.Env(**_gdal_env()):
        with rasterio.open(href) as src:
            left, bottom, right, top = transform_bounds(
                "EPSG:4326", src.crs, min_lon, min_lat, max_lon, max_lat
            )
            win = from_bounds(left, bottom, right, top, transform=src.transform)
            win = win.round_offsets().round_lengths()
            if win.width <= 0 or win.height <= 0:
                raise ValueError("محدوده انتخابی خارج از مرز تصویر ماهواره‌ای است.")
            masked = src.read(
                1,
                window=win,
                out_shape=out_shape,
                resampling=resampling,
                boundless=True,
                masked=True,
            )
            raw = masked.filled(0).astype(np.float32)
            invalid = np.ma.getmaskarray(masked) | (raw <= 0)
            if src.nodata is not None:
                invalid = invalid | np.isclose(raw, float(src.nodata))

            scale, offset = _extract_scale_offset(src, asset_obj)
            refl = raw * scale + offset
            refl = np.where(invalid, np.nan, np.clip(refl, 0.0, 1.0))
            return refl.astype(np.float32)


def _read_scl_valid_mask(
    asset_obj: Any,
    min_lon: float,
    min_lat: float,
    max_lon: float,
    max_lat: float,
    out_shape: Tuple[int, int],
) -> Tuple[np.ndarray, float]:
    """
    Reads Sentinel-2 Scene Classification Layer (SCL) over the exact AOI window.
    Always uses nearest-neighbor resampling for discrete class IDs.
    Conservative land-only mask: retain SCL classes 4 (vegetation) and 5 (bare soil);
    reject nodata, defective, dark/shadow, water, unclassified, cloud and snow classes.
    """
    href = asset_obj.href
    with rasterio.Env(**_gdal_env()):
        with rasterio.open(href) as src:
            left, bottom, right, top = transform_bounds(
                "EPSG:4326", src.crs, min_lon, min_lat, max_lon, max_lat
            )
            win = from_bounds(left, bottom, right, top, transform=src.transform)
            win = win.round_offsets().round_lengths()
            if win.width <= 0 or win.height <= 0:
                raise ValueError("SCL window out of bounds")
            scl = src.read(
                1,
                window=win,
                out_shape=out_shape,
                resampling=Resampling.nearest,
                boundless=True,
                fill_value=0,
            )
            # Keep only confident land classes 4 (vegetation) and 5 (bare soil).
            # Mask nodata, defective, dark/shadow, water, unclassified, cloud and snow.
            bad_classes = (0, 1, 2, 3, 6, 7, 8, 9, 10, 11)
            cloud_classes = (3, 8, 9, 10)
            valid = ~np.isin(scl, bad_classes)
            cloud_pct = float(np.mean(np.isin(scl, cloud_classes)) * 100.0)
            return valid, cloud_pct


def combine_scene_median(arrays: List[np.ndarray]) -> np.ndarray:
    """
    Pixel-wise nan-median across multiple masked 2D arrays without emitting
    all-NaN RuntimeWarnings.
    """
    if not arrays:
        raise ValueError("arrays must not be empty")
    if len(arrays) == 1:
        return np.array(arrays[0], dtype=np.float32, copy=True)
    stack = np.stack([np.asarray(a, dtype=np.float32) for a in arrays], axis=0)
    with warnings.catch_warnings():
        warnings.simplefilter("ignore", RuntimeWarning)
        return np.nanmedian(stack, axis=0).astype(np.float32)


def compute_sentinel2_indices(
    min_lat: float,
    max_lat: float,
    min_lon: float,
    max_lon: float,
    grid_size: Optional[int] = None,
) -> Tuple[List[Dict[str, Any]], str]:
    """
    Returns (list_of_layer_dicts, summary_message_fa).
    Computes NDMI and SMTVI (bare-soil moisture & vegetation-adjusted anomaly index)
    using a strict multi-scene nan-median composite when multiple clean scenes exist.
    """
    target_size = max(16, grid_size if grid_size is not None else settings.S2_GRID_SIZE)
    scenes, used_fallback, applied_cap = _find_candidate_scenes(
        min_lon, min_lat, max_lon, max_lat
    )
    if not scenes:
        return [], (
            f"تصویر Sentinel-2 کم‌ابر در {settings.S2_DAYS_BACK} روز گذشته "
            f"(سقف {settings.S2_FALLBACK_CLOUD_COVER:.0f}٪) یافت نشد؛ لایه‌های رطوبت خاک تولید نشدند."
        )

    out_shape = (target_size, target_size)
    required = ("red", "nir", "swir16")

    ndmi_stack: List[np.ndarray] = []
    ndvi_stack: List[np.ndarray] = []
    used_dates: List[str] = []
    used_ids: List[str] = []
    used_clouds: List[float] = []

    for scene in scenes:
        assets = scene.assets
        if not all(k in assets for k in required):
            continue
        try:
            red = _read_band_window(assets["red"], min_lon, min_lat, max_lon, max_lat, out_shape)
            nir = _read_band_window(assets["nir"], min_lon, min_lat, max_lon, max_lat, out_shape)
            swir16 = _read_band_window(assets["swir16"], min_lon, min_lat, max_lon, max_lat, out_shape)

            # Cloud metadata must remain explicit and valid; missing metadata is
            # never interpreted as a cloud-free scene.
            try:
                tile_cloud = float(scene.properties.get("eo:cloud_cover"))
            except (TypeError, ValueError):
                continue
            if not np.isfinite(tile_cloud) or not 0.0 <= tile_cloud <= 100.0:
                continue

            # SCL is mandatory for this moisture composite. If the asset is
            # absent or unreadable, skip the scene instead of treating every
            # pixel as valid (fail-open masking creates false anomalies).
            if "scl" not in assets:
                continue
            try:
                scl_mask, aoi_cloud_pct = _read_scl_valid_mask(
                    assets["scl"], min_lon, min_lat, max_lon, max_lat, out_shape
                )
            except Exception:
                continue
            if (
                scl_mask.shape != out_shape
                or not np.isfinite(aoi_cloud_pct)
                or not 0.0 <= aoi_cloud_pct <= 100.0
            ):
                continue

            valid_base = scl_mask & np.isfinite(red) & np.isfinite(nir) & np.isfinite(swir16)
            scene_valid_pct = float(np.mean(valid_base) * 100.0)
            if scene_valid_pct < 10.0:
                continue

            ndvi_den = nir + red
            ndmi_den = nir + swir16
            scene_ndvi = np.where(
                valid_base & (ndvi_den > 0.02),
                (nir - red) / np.where(ndvi_den > 0.02, ndvi_den, 1.0),
                np.nan,
            )
            scene_ndmi = np.where(
                valid_base & (ndmi_den > 0.02),
                (nir - swir16) / np.where(ndmi_den > 0.02, ndmi_den, 1.0),
                np.nan,
            )
            ndmi_stack.append(np.clip(scene_ndmi, -1.0, 1.0).astype(np.float32))
            ndvi_stack.append(np.clip(scene_ndvi, -1.0, 1.0).astype(np.float32))
            used_dates.append(scene.datetime.strftime("%Y-%m-%d") if scene.datetime else "")
            used_ids.append(scene.id)
            used_clouds.append(aoi_cloud_pct)
        except Exception:
            continue

    if not ndmi_stack:
        return [], "پیکسل معتبر کافی برای محاسبه NDMI پس از حذف ابر و سایه باقی نماند."

    ndmi = combine_scene_median(ndmi_stack)
    ndvi = combine_scene_median(ndvi_stack)

    valid_ndmi = ndmi[np.isfinite(ndmi)]
    if valid_ndmi.size == 0:
        return [], "پیکسل معتبر کافی برای محاسبه NDMI پس از ترکیب میانه باقی نماند."

    valid_pct = float(valid_ndmi.size / ndmi.size * 100.0)
    if valid_pct < settings.S2_MIN_VALID_PIXEL_PCT:
        return [], (
            f"در محدوده انتخابی حتی پس از ترکیب {len(ndmi_stack)} صحنه فقط {valid_pct:.0f}% پیکسل "
            f"معتبر و بدون ابر باقی ماند (حداقل مجاز: {settings.S2_MIN_VALID_PIXEL_PCT:.0f}%)."
        )

    bare_threshold = settings.S2_BARE_SOIL_NDVI_MAX
    bare_min_ratio = settings.S2_BARE_SOIL_MIN_PCT / 100.0
    bare_mask = np.isfinite(ndmi) & np.isfinite(ndvi) & (ndvi < bare_threshold)
    bare_ndmi = ndmi[bare_mask]
    if bare_ndmi.size >= max(10, int(bare_min_ratio * valid_ndmi.size)):
        ndmi_median = float(np.median(bare_ndmi))
        baseline_note = f"مبنای خاک لخت (NDVI<{bare_threshold:.2f})"
    else:
        ndmi_median = float(np.median(valid_ndmi))
        baseline_note = "میانه کل محدوده"

    # SMTVI-style bare-soil moisture anomaly index: emphasizes moisture deviations where vegetation is sparse
    bare_weight = np.clip(1.0 - np.maximum(np.nan_to_num(ndvi, nan=0.0), 0.0), 0.15, 1.0)
    smtv = np.where(np.isfinite(ndmi), np.clip((ndmi - ndmi_median) * bare_weight, -1.0, 1.0), np.nan)

    clean_dates = sorted([d for d in used_dates if d])
    latest_date = clean_dates[-1] if clean_dates else ""
    date_range = (
        f"{clean_dates[0]} تا {clean_dates[-1]}"
        if len(clean_dates) >= 2 and clean_dates[0] != clean_dates[-1]
        else latest_date
    )
    avg_aoi_cloud = float(sum(used_clouds) / len(used_clouds)) if used_clouds else 0.0
    n_scenes = len(ndmi_stack)
    cloud_mode = "fallback" if used_fallback else "strict"
    mode_fa = (
        f"ابر جایگزین ≤{applied_cap:.0f}٪"
        if used_fallback
        else f"ابر سخت‌گیرانه ≤{applied_cap:.0f}٪"
    )
    comp_fa = f"میانه {n_scenes} صحنه ({date_range})" if n_scenes > 1 else f"تک‌صحنه {latest_date}"
    source_label = (
        f"Sentinel-2 L2A Median ({n_scenes} scenes)"
        if n_scenes > 1
        else f"Sentinel-2 L2A ({used_ids[0][:24]})"
    )
    quality_warn = f" · هشدار: فقط {valid_pct:.0f}% پیکسل بدون ابر" if valid_pct < 70.0 else ""

    def pack_layer(name: str, arr: np.ndarray, unit: str, res_m: float, fill_val: float, note: str) -> Dict[str, Any]:
        finite_vals = arr[np.isfinite(arr)]
        v_min = float(np.min(finite_vals)) if finite_vals.size > 0 else 0.0
        v_max = float(np.max(finite_vals)) if finite_vals.size > 0 else 0.0
        clean = np.where(np.isfinite(arr), arr, fill_val)
        return {
            "layer_name": name,
            "source": source_label,
            "resolution_meters": res_m,
            "scene_date": latest_date,
            "date_range": date_range,
            "composite_scenes": n_scenes,
            "cloud_filter_mode": cloud_mode,
            "cloud_cover_pct": round(avg_aoi_cloud, 1),
            "valid_pixel_pct": round(valid_pct, 1),
            "scene_ids": used_ids,
            "unit": unit,
            "rows": int(clean.shape[0]),
            "cols": int(clean.shape[1]),
            "min_lat": min_lat,
            "max_lat": max_lat,
            "min_lon": min_lon,
            "max_lon": max_lon,
            "min_value": v_min,
            "max_value": v_max,
            "values": [round(float(v), 4) for v in clean.ravel()],
            "note_fa": note,
        }

    layers = [
        pack_layer(
            "s2_ndmi",
            ndmi,
            "idx",
            20.0,
            ndmi_median,
            f"شاخص رطوبت NDMI — {comp_fa} ({mode_fa}، ابر محدوده: {avg_aoi_cloud:.1f}%، معتبر: {valid_pct:.0f}%) — تفکیک واقعی ۲۰ متر (B11/B08).{quality_warn}",
        ),
        pack_layer(
            "s2_smtv",
            smtv,
            "idx",
            20.0,
            0.0,
            f"شاخص رطوبت خاک لخت SMTVI — {comp_fa} ({baseline_note}، {mode_fa}، ابر محدوده: {avg_aoi_cloud:.1f}%، تعدیل‌شده با NDVI و ماسک SCL).{quality_warn}",
        ),
    ]
    return layers, (
        f"۲ لایه واقعی Sentinel-2 با {comp_fa} ({mode_fa}، ابر محدوده {avg_aoi_cloud:.1f}%، "
        f"پیکسل معتبر {valid_pct:.0f}%) محاسبه شد."
    )
