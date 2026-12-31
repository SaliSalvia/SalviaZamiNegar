import os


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
    if parsed != parsed:  # NaN guard
        return default
    return max(min_value, min(max_value, parsed))


class Settings:
    DATABASE_URL: str = os.getenv("DATABASE_URL", "").strip()
    API_BEARER_TOKEN: str = os.getenv("API_BEARER_TOKEN", "").strip()
    STAC_API_URL: str = os.getenv(
        "STAC_API_URL", "https://earth-search.aws.element84.com/v1"
    ).strip()
    INSAR_VELOCITY_TIFF_URL: str = os.getenv("INSAR_VELOCITY_TIFF_URL", "").strip()
    FIREBASE_STORAGE_BUCKET: str = os.getenv("FIREBASE_STORAGE_BUCKET", "").strip()
    GOOGLE_APPLICATION_CREDENTIALS_JSON: str = os.getenv(
        "GOOGLE_APPLICATION_CREDENTIALS_JSON", ""
    ).strip()
    MAX_AOI_WIDTH_METERS: float = _env_float("MAX_AOI_WIDTH_METERS", 5000.0, 100.0, 50000.0)
    MAX_CLOUD_COVER: float = _env_float("MAX_CLOUD_COVER", 30.0, 0.0, 100.0)
    TARGET_GRID_SIZE: int = _env_int("TARGET_GRID_SIZE", 64, 16, 256)
    S2_GRID_SIZE: int = _env_int("S2_GRID_SIZE", min(TARGET_GRID_SIZE, 48), 16, 256)
    INSAR_GRID_SIZE: int = _env_int("INSAR_GRID_SIZE", 32, 16, 192)
    SQLITE_BUSY_TIMEOUT_MS: int = _env_int("SQLITE_BUSY_TIMEOUT_MS", 15000, 1000, 60000)


settings = Settings()
