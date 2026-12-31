import math
import os
from typing import Tuple

DEFAULT_STAC_API_URL = "https://earth-search.aws.element84.com/v1"
DEFAULT_INSAR_VELOCITY_TIFF_URL = (
    "https://zenodo.org/records/10815578/files/"
    "Iran_subsidence_rate_2014-2020_Sentinel-1_InSAR_desc_v1.0.0.tif?download=1"
)
_DISABLED_SENTINELS = {"none", "off", "disabled", "false", "0"}


def _env_int(name: str, default: int, min_value: int, max_value: int) -> int:
    raw = os.getenv(name, "").strip()
    if not raw:
        return default
    try:
        parsed = int(raw)
    except ValueError:
        return default
    return max(min_value, min(max_value, parsed))


def _env_float(name: str, default: float, min_value: float, max_value: float) -> float:
    raw = os.getenv(name, "").strip()
    if not raw:
        return default
    try:
        parsed = float(raw)
    except ValueError:
        return default
    if not math.isfinite(parsed):
        return default
    return max(min_value, min(max_value, parsed))


def _env_choice(name: str, default: str, allowed: Tuple[str, ...]) -> str:
    raw = os.getenv(name, "").strip().lower()
    if not raw or raw not in allowed:
        return default
    return raw


def _env_url_or_default(name: str, default: str, allow_local_path: bool = False) -> str:
    raw = os.getenv(name)
    if raw is None:
        return default
    cleaned = raw.strip()
    if not cleaned:
        return default
    if cleaned.lower() in _DISABLED_SENTINELS:
        return ""
    lower = cleaned.lower()
    if lower.startswith(("https://", "http://")):
        return cleaned
    if allow_local_path and (lower.startswith("file://") or cleaned.startswith("/")):
        return cleaned
    return default


class Settings:
    DATABASE_URL: str = os.getenv("DATABASE_URL", "").strip()
    API_BEARER_TOKEN: str = os.getenv("API_BEARER_TOKEN", "").strip()
    STAC_API_URL: str = _env_url_or_default("STAC_API_URL", DEFAULT_STAC_API_URL)
    INSAR_VELOCITY_TIFF_URL: str = _env_url_or_default(
        "INSAR_VELOCITY_TIFF_URL",
        DEFAULT_INSAR_VELOCITY_TIFF_URL,
        allow_local_path=True,
    )
    FIREBASE_STORAGE_BUCKET: str = os.getenv("FIREBASE_STORAGE_BUCKET", "").strip()
    GOOGLE_APPLICATION_CREDENTIALS_JSON: str = os.getenv(
        "GOOGLE_APPLICATION_CREDENTIALS_JSON", ""
    ).strip()

    # Spatial resolution & AOI profile (balanced defaults for 4 GiB RAM / 125% CPU)
    MAX_AOI_WIDTH_METERS: float = _env_float("MAX_AOI_WIDTH_METERS", 10000.0, 100.0, 50000.0)
    TARGET_GRID_SIZE: int = _env_int("TARGET_GRID_SIZE", 96, 16, 256)
    S2_GRID_SIZE: int = _env_int("S2_GRID_SIZE", TARGET_GRID_SIZE, 16, 256)
    INSAR_GRID_SIZE: int = _env_int("INSAR_GRID_SIZE", 64, 16, 192)

    # Sentinel-2 strict multi-scene median composite profile
    MAX_CLOUD_COVER: float = _env_float("MAX_CLOUD_COVER", 15.0, 0.0, 100.0)
    S2_FALLBACK_CLOUD_COVER: float = max(
        MAX_CLOUD_COVER,
        _env_float("S2_FALLBACK_CLOUD_COVER", 30.0, 0.0, 100.0),
    )
    S2_DAYS_BACK: int = _env_int("S2_DAYS_BACK", 365, 14, 1095)
    S2_MAX_ITEMS: int = _env_int("S2_MAX_ITEMS", 24, 1, 60)
    S2_COMPOSITE_SCENES: int = _env_int("S2_COMPOSITE_SCENES", 3, 1, 9)
    S2_MIN_VALID_PIXEL_PCT: float = _env_float("S2_MIN_VALID_PIXEL_PCT", 45.0, 5.0, 95.0)
    S2_BARE_SOIL_NDVI_MAX: float = _env_float("S2_BARE_SOIL_NDVI_MAX", 0.30, 0.05, 0.60)
    S2_BARE_SOIL_MIN_PCT: float = _env_float("S2_BARE_SOIL_MIN_PCT", 10.0, 1.0, 80.0)
    S2_RESAMPLING: str = _env_choice(
        "S2_RESAMPLING", "bilinear", ("bilinear", "nearest", "average", "cubic")
    )

    # GDAL / remote COG resilience tuning
    GDAL_CACHEMAX: int = _env_int("GDAL_CACHEMAX", 512, 32, 2048)
    GDAL_HTTP_TIMEOUT: int = _env_int("GDAL_HTTP_TIMEOUT", 30, 5, 120)
    GDAL_HTTP_MAX_RETRY: int = _env_int("GDAL_HTTP_MAX_RETRY", 3, 0, 8)
    GDAL_HTTP_RETRY_DELAY: float = _env_float("GDAL_HTTP_RETRY_DELAY", 2.0, 0.5, 15.0)
    INSAR_HTTP_TIMEOUT: int = _env_int("INSAR_HTTP_TIMEOUT", 25, 5, 120)

    # SQLite WAL durability tuning
    SQLITE_BUSY_TIMEOUT_MS: int = _env_int("SQLITE_BUSY_TIMEOUT_MS", 15000, 1000, 60000)


settings = Settings()
