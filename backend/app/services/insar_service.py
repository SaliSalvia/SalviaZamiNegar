"""
Windowed reader for a hosted or locally cached InSAR subsidence velocity GeoTIFF (mm/year),
such as the Iran 100m subsidence dataset (Haghighi & Motagh / Zenodo DOI 10.5281/zenodo.10815578)
or a Cloud-Optimized COMET-LiCSAR velocity product.

Strictly honest: if INSAR_VELOCITY_TIFF_URL is disabled, unreachable, or the AOI
is outside the raster bounds, returns unavailable/missing instead of mock data.
"""

from __future__ import annotations

import math
from typing import Any, Dict, Optional, Tuple

import numpy as np
import rasterio
from rasterio.enums import Resampling
from rasterio.warp import transform_bounds
from rasterio.windows import from_bounds

from ..config import settings


def get_insar_source_mode(raw_url: Optional[str] = None) -> str:
    val = (settings.INSAR_VELOCITY_TIFF_URL if raw_url is None else raw_url).strip()
    if not val:
        return "disabled"
    lower = val.lower()
    if lower.startswith("file://") or val.startswith("/"):
        return "local"
    return "remote"


def _resolve_insar_target(raw_url: str) -> Tuple[str, bool]:
    cleaned = raw_url.strip()
    if cleaned.lower().startswith("file://"):
        return cleaned[len("file://") :], False
    if cleaned.startswith("/"):
        return cleaned, False
    return cleaned, True


def _insar_gdal_env(target: str, is_remote: bool) -> Dict[str, str]:
    env: Dict[str, str] = {
        "GDAL_DISABLE_READDIR_ON_OPEN": "EMPTY_DIR",
        "GDAL_CACHEMAX": str(settings.GDAL_CACHEMAX),
    }
    if is_remote:
        env.update(
            {
                "GDAL_HTTP_TIMEOUT": str(settings.INSAR_HTTP_TIMEOUT),
                "GDAL_HTTP_MAX_RETRY": str(settings.GDAL_HTTP_MAX_RETRY),
                "GDAL_HTTP_RETRY_DELAY": str(settings.GDAL_HTTP_RETRY_DELAY),
                "GDAL_HTTP_MULTIRANGE": "YES",
            }
        )
        # Allow explicitly configured URLs that carry query strings (e.g. Zenodo ?download=1)
        if "?" in target:
            env["CPL_VSIL_CURL_ALLOWED_EXTENSIONS"] = ""
    return env


def _resolution_meters(src: rasterio.DatasetReader, center_lat: float) -> float:
    res_x = abs(float(src.res[0])) if src.res else 0.0
    if res_x <= 0.0:
        return 100.0
    if src.crs and src.crs.is_projected:
        return round(res_x, 1)
    # Geographic CRS (degrees -> meters at center_lat)
    return round(res_x * 111320.0 * max(math.cos(math.radians(center_lat)), 0.1), 1)


def check_insar_coverage(
    min_lat: float, max_lat: float, min_lon: float, max_lon: float
) -> Dict[str, Any]:
    raw_url = settings.INSAR_VELOCITY_TIFF_URL
    if not raw_url:
        return {
            "layer_name": "insar_velocity",
            "status": "missing_config",
            "resolution_meters": 100.0,
            "date": "",
            "cloud_cover_pct": None,
            "note_fa": "آدرس فایل نشست زمین (INSAR_VELOCITY_TIFF_URL) روی سرور غیرفعال است.",
        }
    target, is_remote = _resolve_insar_target(raw_url)
    source_mode_fa = "سرور راه دور (COG/GeoTIFF)" if is_remote else "فایل محلی روی دیسک سرور"
    try:
        with rasterio.Env(**_insar_gdal_env(target, is_remote)):
            with rasterio.open(target) as src:
                left, bottom, right, top = transform_bounds(
                    "EPSG:4326", src.crs, min_lon, min_lat, max_lon, max_lat
                )
                b = src.bounds
                overlaps = not (right < b.left or left > b.right or top < b.bottom or bottom > b.top)
                if not overlaps:
                    return {
                        "layer_name": "insar_velocity",
                        "status": "unavailable",
                        "resolution_meters": 100.0,
                        "date": "",
                        "cloud_cover_pct": None,
                        "note_fa": "محدوده انتخابی خارج از پوشش فایل GeoTIFF نشست زمین پیکربندی‌شده است.",
                    }
                mid_lat = (min_lat + max_lat) / 2.0
                return {
                    "layer_name": "insar_velocity",
                    "status": "available",
                    "resolution_meters": _resolution_meters(src, mid_lat),
                    "date": "2014-2020" if "2014-2020" in target else "multi-year",
                    "cloud_cover_pct": None,
                    "note_fa": f"فایل نشست زمین InSAR از {source_mode_fa} آماده برش پنجره‌ای برای این محدوده است.",
                }
    except Exception as exc:
        return {
            "layer_name": "insar_velocity",
            "status": "unavailable",
            "resolution_meters": 100.0,
            "date": "",
            "cloud_cover_pct": None,
            "note_fa": f"عدم دسترسی به فایل GeoTIFF نشست زمین ({source_mode_fa}): {exc}",
        }


def compute_insar_window(
    min_lat: float,
    max_lat: float,
    min_lon: float,
    max_lon: float,
    grid_size: Optional[int] = None,
) -> Optional[Dict[str, Any]]:
    raw_url = settings.INSAR_VELOCITY_TIFF_URL
    if not raw_url:
        return None
    target_size = max(16, grid_size if grid_size is not None else settings.INSAR_GRID_SIZE)
    target, is_remote = _resolve_insar_target(raw_url)
    try:
        with rasterio.Env(**_insar_gdal_env(target, is_remote)):
            with rasterio.open(target) as src:
                left, bottom, right, top = transform_bounds(
                    "EPSG:4326", src.crs, min_lon, min_lat, max_lon, max_lat
                )
                b = src.bounds
                if right < b.left or left > b.right or top < b.bottom or bottom > b.top:
                    return None
                win = (
                    from_bounds(left, bottom, right, top, transform=src.transform)
                    .round_offsets()
                    .round_lengths()
                )
                if win.width <= 0 or win.height <= 0:
                    return None
                masked = src.read(
                    1,
                    window=win,
                    out_shape=(target_size, target_size),
                    resampling=Resampling.bilinear,
                    boundless=True,
                    masked=True,
                )
                arr = masked.filled(0).astype(np.float32)
                invalid = np.ma.getmaskarray(masked) | ~np.isfinite(arr)
                if src.nodata is not None:
                    invalid = invalid | np.isclose(arr, float(src.nodata))

                scale = float(src.scales[0]) if src.scales and src.scales[0] not in (None, 0) else 1.0
                offset = float(src.offsets[0]) if src.offsets and src.offsets[0] is not None else 0.0
                if scale != 1.0 or offset != 0.0:
                    arr = arr * scale + offset

                arr = np.where(invalid, np.nan, arr)
                valid = arr[np.isfinite(arr)]
                if valid.size == 0:
                    return None
                valid_pct = float(valid.size / arr.size * 100.0)
                mid_lat = (min_lat + max_lat) / 2.0
                res_m = _resolution_meters(src, mid_lat)
                clean = np.nan_to_num(arr, nan=0.0)
                scene_date = "2014-2020" if "2014-2020" in target else "multi-year"
                src_label = (
                    "InSAR Local GeoTIFF (mm/yr)"
                    if not is_remote
                    else "InSAR Velocity COG (mm/yr)"
                )
                return {
                    "layer_name": "insar_velocity",
                    "source": src_label,
                    "resolution_meters": res_m,
                    "scene_date": scene_date,
                    "cloud_cover_pct": None,
                    "valid_pixel_pct": round(valid_pct, 1),
                    "unit": "mm/yr",
                    "rows": int(clean.shape[0]),
                    "cols": int(clean.shape[1]),
                    "min_lat": min_lat,
                    "max_lat": max_lat,
                    "min_lon": min_lon,
                    "max_lon": max_lon,
                    "min_value": float(np.min(valid)),
                    "max_value": float(np.max(valid)),
                    "values": [round(float(v), 2) for v in clean.ravel()],
                    "note_fa": (
                        f"سرعت نشست سطحی (mm/yr) — دوره {scene_date}، "
                        f"تفکیک واقعی ~{res_m:.0f} متر (معتبر: {valid_pct:.0f}%)، مناسب پایش فرونشست‌های پهن."
                    ),
                }
    except Exception:
        return None
