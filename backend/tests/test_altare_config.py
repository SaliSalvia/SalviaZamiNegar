"""Unit tests for Altare deployment config, SQLite WAL hardening, and /health metadata."""

from __future__ import annotations

import os
import sqlite3
import sys
import tempfile
import unittest
from pathlib import Path

BACKEND_ROOT = Path(__file__).resolve().parents[1]
if str(BACKEND_ROOT) not in sys.path:
    sys.path.insert(0, str(BACKEND_ROOT))


class AltareConfigTests(unittest.TestCase):
    def test_env_int_clamping_and_invalid_fallback(self):
        from app.config import _env_int

        old = os.environ.get("TEST_CLAMP_VAR")
        try:
            os.environ["TEST_CLAMP_VAR"] = "500"
            self.assertEqual(_env_int("TEST_CLAMP_VAR", 48, 16, 256), 256)

            os.environ["TEST_CLAMP_VAR"] = "4"
            self.assertEqual(_env_int("TEST_CLAMP_VAR", 48, 16, 256), 16)

            os.environ["TEST_CLAMP_VAR"] = "not-a-number"
            self.assertEqual(_env_int("TEST_CLAMP_VAR", 48, 16, 256), 48)
        finally:
            if old is None:
                os.environ.pop("TEST_CLAMP_VAR", None)
            else:
                os.environ["TEST_CLAMP_VAR"] = old

    def test_db_normalization_and_backend_name(self):
        try:
            from app import db
        except ImportError:
            self.skipTest("sqlalchemy not installed in this environment")

        self.assertEqual(
            db._normalize_db_url("postgres://u:p@host:5432/dbname"),
            "postgresql://u:p@host:5432/dbname",
        )
        self.assertEqual(db._normalize_db_url(""), "sqlite:///./zeminegar.db")
        self.assertEqual(db.get_db_backend_name("sqlite:////data/zeminegar.db"), "sqlite")
        self.assertEqual(db.get_db_backend_name("postgresql://u:p@h/d"), "postgresql")

    def test_stdlib_sqlite_wal_and_backup_roundtrip(self):
        with tempfile.TemporaryDirectory() as tmpdir:
            src_path = Path(tmpdir) / "nested" / "data" / "zeminegar.db"
            backup_path = Path(tmpdir) / "backup.db"
            src_path.parent.mkdir(parents=True, exist_ok=True)
            src = sqlite3.connect(str(src_path), timeout=15.0)
            try:
                mode = src.execute("PRAGMA journal_mode=WAL;").fetchone()[0]
                src.execute("PRAGMA synchronous=NORMAL;")
                src.execute("PRAGMA foreign_keys=ON;")
                src.execute("PRAGMA busy_timeout=15000;")
                src.execute("CREATE TABLE areas (id TEXT PRIMARY KEY, name TEXT NOT NULL)")
                src.execute("INSERT INTO areas (id, name) VALUES ('a1', 'test-aoi')")
                src.commit()
                self.assertEqual(str(mode).lower(), "wal")

                dst = sqlite3.connect(str(backup_path))
                try:
                    src.backup(dst)
                    row = dst.execute("SELECT name FROM areas WHERE id='a1'").fetchone()
                    self.assertEqual(row[0], "test-aoi")
                finally:
                    dst.close()
            finally:
                src.close()

    def test_sqlite_parent_dir_and_wal_pragmas(self):
        try:
            from sqlalchemy import create_engine, text
        except ImportError:
            self.skipTest("sqlalchemy not installed in this environment")

        from app import db

        with tempfile.TemporaryDirectory() as tmpdir:
            nested_db = Path(tmpdir) / "nested" / "data" / "zeminegar.db"
            url = f"sqlite:///{nested_db}"
            db._ensure_sqlite_parent_dir(url)
            self.assertTrue(nested_db.parent.is_dir())

            eng = create_engine(url, connect_args={"check_same_thread": False, "timeout": 15.0})
            db._attach_sqlite_pragmas(eng, 15000)
            try:
                with eng.connect() as conn:
                    journal_mode = conn.execute(text("PRAGMA journal_mode;")).scalar()
                    busy_timeout = conn.execute(text("PRAGMA busy_timeout;")).scalar()
                    foreign_keys = conn.execute(text("PRAGMA foreign_keys;")).scalar()
                    self.assertEqual(str(journal_mode).lower(), "wal")
                    self.assertGreaterEqual(int(busy_timeout), 15000)
                    self.assertEqual(int(foreign_keys), 1)
            finally:
                eng.dispose()

    def test_health_endpoint_and_bearer_auth(self):
        try:
            from fastapi import HTTPException
            from app import config, db, main
        except ImportError:
            self.skipTest("fastapi/backend dependencies not installed in this environment")

        old_token = config.settings.API_BEARER_TOKEN
        old_s2 = config.settings.S2_GRID_SIZE
        old_insar = config.settings.INSAR_GRID_SIZE
        try:
            config.settings.S2_GRID_SIZE = 96
            config.settings.INSAR_GRID_SIZE = 64
            payload = main.health()
            self.assertEqual(payload["status"], "ok")
            self.assertEqual(payload["s2_grid_size"], 96)
            self.assertEqual(payload["insar_grid_size"], 64)
            self.assertIn(payload["db_backend"], ("sqlite", "postgresql", "other"))
            self.assertIn("max_aoi_width_meters", payload)

            config.settings.API_BEARER_TOKEN = "secret-test-token"
            with self.assertRaises(HTTPException) as ctx:
                main.verify_token(None)
            self.assertEqual(ctx.exception.status_code, 401)

            with self.assertRaises(HTTPException) as ctx2:
                main.verify_token("Bearer wrong-token")
            self.assertEqual(ctx2.exception.status_code, 401)

            # Should not raise for matching token
            main.verify_token("Bearer secret-test-token")
        finally:
            config.settings.API_BEARER_TOKEN = old_token
            config.settings.S2_GRID_SIZE = old_s2
            config.settings.INSAR_GRID_SIZE = old_insar


if __name__ == "__main__":
    unittest.main()
