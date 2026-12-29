from pathlib import Path

from sqlalchemy import create_engine, event
from sqlalchemy.orm import declarative_base, sessionmaker

from .config import settings


def _normalize_db_url(raw_url: str) -> str:
    if not raw_url:
        return "sqlite:///./zeminegar.db"
    # Render sometimes provides postgres:// which SQLAlchemy 2 requires as postgresql://
    if raw_url.startswith("postgres://"):
        return "postgresql://" + raw_url[len("postgres://") :]
    return raw_url


def _ensure_sqlite_parent_dir(db_url: str) -> None:
    if not db_url.startswith("sqlite:///") or db_url == "sqlite:///:memory:":
        return
    raw_path = db_url[len("sqlite:///") :]
    if not raw_path or raw_path == ":memory:":
        return
    parent = Path(raw_path).expanduser().parent
    if str(parent) and str(parent) != ".":
        parent.mkdir(parents=True, exist_ok=True)


def get_db_backend_name(db_url: str | None = None) -> str:
    url = (db_url or DB_URL).lower()
    if url.startswith("sqlite"):
        return "sqlite"
    if url.startswith("postgresql") or url.startswith("postgres"):
        return "postgresql"
    return "other"


def _attach_sqlite_pragmas(target_engine, busy_timeout_ms: int) -> None:
    @event.listens_for(target_engine, "connect")
    def _set_sqlite_pragma(dbapi_connection, _connection_record):
        cursor = dbapi_connection.cursor()
        try:
            cursor.execute("PRAGMA journal_mode=WAL;")
            cursor.execute("PRAGMA synchronous=NORMAL;")
            cursor.execute("PRAGMA foreign_keys=ON;")
            cursor.execute(f"PRAGMA busy_timeout={int(busy_timeout_ms)};")
        finally:
            cursor.close()


DB_URL = _normalize_db_url(settings.DATABASE_URL)
_ensure_sqlite_parent_dir(DB_URL)

is_sqlite = DB_URL.startswith("sqlite")
connect_args = (
    {
        "check_same_thread": False,
        "timeout": max(1.0, settings.SQLITE_BUSY_TIMEOUT_MS / 1000.0),
    }
    if is_sqlite
    else {}
)

engine = create_engine(DB_URL, connect_args=connect_args, pool_pre_ping=True)
if is_sqlite:
    _attach_sqlite_pragmas(engine, settings.SQLITE_BUSY_TIMEOUT_MS)

SessionLocal = sessionmaker(autocommit=False, autoflush=False, bind=engine)
Base = declarative_base()


def get_db():
    db = SessionLocal()
    try:
        yield db
    finally:
        db.close()
