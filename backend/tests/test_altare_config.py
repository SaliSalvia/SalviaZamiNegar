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

            config.settings.API_BEARER_TOKEN = ""
            with self.assertRaises(HTTPException) as missing_ctx:
                main.verify_token(None)
            self.assertEqual(missing_ctx.exception.status_code, 503)

            config.settings.API_BEARER_TOKEN = "secret-test-token"
            with self.assertRaises(HTTPException) as ctx:
                main.verify_token(None)
            self.assertEqual(ctx.exception.status_code, 401)

            with self.assertRaises(HTTPException) as ctx2:
                main.verify_token("Bearer wrong-token")
            self.assertEqual(ctx2.exception.status_code, 401)

            # Should not raise for matching token
            main.verify_token("Bearer secret-test-token")
            self.assertIn("s2_composite_scenes", payload)
            self.assertIn("s2_max_cloud_cover", payload)
            self.assertIn("s2_fallback_cloud_cover", payload)
            self.assertIn("insar_source_mode", payload)
        finally:
            config.settings.API_BEARER_TOKEN = old_token
            config.settings.S2_GRID_SIZE = old_s2
            config.settings.INSAR_GRID_SIZE = old_insar

    def test_env_float_choice_and_url_helpers(self):
        from app.config import (
            DEFAULT_INSAR_VELOCITY_TIFF_URL,
            DEFAULT_STAC_API_URL,
            _env_choice,
            _env_float,
            _env_url_or_default,
        )

        key = "TEST_ZEMINEGAR_HELPER"
        old = os.environ.get(key)
        try:
            for bad in ("abc", "nan", "inf", "-inf", ""):
                os.environ[key] = bad
                self.assertEqual(_env_float(key, 15.0, 0.0, 100.0), 15.0)
            os.environ[key] = "150.5"
            self.assertEqual(_env_float(key, 15.0, 0.0, 100.0), 100.0)
            os.environ[key] = "-5"
            self.assertEqual(_env_float(key, 15.0, 0.0, 100.0), 0.0)

            os.environ[key] = "CUBIC"
            self.assertEqual(_env_choice(key, "bilinear", ("bilinear", "cubic")), "cubic")
            os.environ[key] = "invalid"
            self.assertEqual(_env_choice(key, "bilinear", ("bilinear", "cubic")), "bilinear")

            os.environ.pop(key, None)
            self.assertEqual(_env_url_or_default(key, DEFAULT_STAC_API_URL), DEFAULT_STAC_API_URL)
            os.environ[key] = "none"
            self.assertEqual(_env_url_or_default(key, DEFAULT_INSAR_VELOCITY_TIFF_URL, True), "")
            os.environ[key] = "/data/iran_insar.tif"
            self.assertEqual(
                _env_url_or_default(key, DEFAULT_INSAR_VELOCITY_TIFF_URL, True),
                "/data/iran_insar.tif",
            )
            self.assertEqual(
                _env_url_or_default(key, DEFAULT_STAC_API_URL, False),
                DEFAULT_STAC_API_URL,
            )
            os.environ[key] = "ftp://invalid.example.com/a.tif"
            self.assertEqual(
                _env_url_or_default(key, DEFAULT_INSAR_VELOCITY_TIFF_URL, True),
                DEFAULT_INSAR_VELOCITY_TIFF_URL,
            )
        finally:
            if old is None:
                os.environ.pop(key, None)
            else:
                os.environ[key] = old

    def test_high_accuracy_defaults_profile(self):
        from app.config import DEFAULT_INSAR_VELOCITY_TIFF_URL, DEFAULT_STAC_API_URL, settings

        self.assertTrue(DEFAULT_STAC_API_URL.startswith("https://"))
        self.assertTrue(DEFAULT_INSAR_VELOCITY_TIFF_URL.startswith("https://"))
        self.assertGreaterEqual(settings.S2_COMPOSITE_SCENES, 1)
        self.assertLessEqual(settings.MAX_CLOUD_COVER, settings.S2_FALLBACK_CLOUD_COVER)
        self.assertGreaterEqual(settings.S2_DAYS_BACK, 14)
        self.assertGreaterEqual(settings.S2_MAX_ITEMS, settings.S2_COMPOSITE_SCENES)
        self.assertGreaterEqual(settings.S2_GRID_SIZE, 16)
        self.assertGreaterEqual(settings.INSAR_GRID_SIZE, 16)
        self.assertGreaterEqual(settings.GDAL_CACHEMAX, 32)
        self.assertGreaterEqual(settings.GDAL_HTTP_MAX_RETRY, 0)

    def test_combine_scene_median_suppresses_outliers(self):
        try:
            import numpy as np
            from app.services.sentinel2_service import combine_scene_median
        except ImportError:
            self.skipTest("numpy/rasterio/pystac_client not installed in this environment")

        s1 = np.array([[0.10, np.nan], [0.20, np.nan]], dtype=np.float32)
        s2 = np.array([[0.12, 0.30], [0.85, np.nan]], dtype=np.float32)  # 0.85 irrigation/cloud spike
        s3 = np.array([[0.11, 0.32], [0.22, np.nan]], dtype=np.float32)

        comp = combine_scene_median([s1, s2, s3])
        self.assertAlmostEqual(float(comp[0, 0]), 0.11, places=5)
        self.assertAlmostEqual(float(comp[0, 1]), 0.31, places=5)
        self.assertAlmostEqual(float(comp[1, 0]), 0.22, places=5)
        self.assertTrue(np.isnan(comp[1, 1]))

    def test_deploy_script_backfill_preserves_custom_and_secrets(self):
        import subprocess

        script = BACKEND_ROOT / "deploy-altare.sh"
        with tempfile.TemporaryDirectory() as tmpdir:
            tmp = Path(tmpdir)
            env_file = tmp / ".env.altare"
            tpl_file = tmp / "altare.env.example"
            tpl_file.write_text(
                "API_BEARER_TOKEN=\n"
                "TUNNEL_TOKEN=should-not-copy\n"
                "MAX_CLOUD_COVER=15\n"
                "S2_COMPOSITE_SCENES=3\n"
                "INSAR_VELOCITY_TIFF_URL=https://example.org/a.tif?download=1\n",
                encoding="utf-8",
            )
            env_file.write_text(
                "API_BEARER_TOKEN=\n"
                "MAX_CLOUD_COVER=10\n"
                "INSAR_VELOCITY_TIFF_URL=\n",
                encoding="utf-8",
            )
            # Source only the helper functions by stopping before `case "$MODE"`
            raw = script.read_text(encoding="utf-8").split('case "$MODE" in', 1)[0]
            runner = tmp / "run_helpers.sh"
            runner.write_text(
                raw
                + '\nENV_FILE="' + str(env_file) + '"'
                + '\nTEMPLATE_FILE="' + str(tpl_file) + '"'
                + '\nbackfill_default_env_vars\n',
                encoding="utf-8",
            )
            res = subprocess.run(["bash", str(runner)], capture_output=True, text=True, check=True)
            self.assertIn("تکمیل شد", res.stdout)
            updated = env_file.read_text(encoding="utf-8")
            # Preserved user value
            self.assertIn("MAX_CLOUD_COVER=10\n", updated)
            # Backfilled missing and blank non-secret keys (including query string with '=')
            self.assertIn("S2_COMPOSITE_SCENES=3\n", updated)
            self.assertIn("INSAR_VELOCITY_TIFF_URL=https://example.org/a.tif?download=1\n", updated)
            # Did NOT copy secret key
            self.assertNotIn("should-not-copy", updated)

    def test_deploy_script_hardware_profile_tiers(self):
        import subprocess

        script = BACKEND_ROOT / "deploy-altare.sh"
        raw = script.read_text(encoding="utf-8").split('case "$MODE" in', 1)[0]
        cases = [
            (4096, "3072m", "96", "64", "512"),
            (2048, "1280m", "64", "48", "256"),
            (512, "420m", "48", "32", "64"),
        ]
        for ram_mb, mem_limit, s2_grid, insar_grid, gdal_cache in cases:
            with tempfile.TemporaryDirectory() as tmpdir:
                tmp = Path(tmpdir)
                env_file = tmp / ".env.altare"
                env_file.write_text("", encoding="utf-8")
                runner = tmp / "run_hw.sh"
                runner.write_text(
                    raw
                    + '\nENV_FILE="' + str(env_file) + '"'
                    + f'\ndetect_host_ram_mb() {{ echo "{ram_mb}"; }}'
                    + '\napply_hardware_profile'
                    + '\nurl_encode "https://demo.trycloudflare.com"\n',
                    encoding="utf-8",
                )
                res = subprocess.run(["bash", str(runner)], capture_output=True, text=True, check=True)
                self.assertIn("https%3A%2F%2Fdemo.trycloudflare.com", res.stdout)
                text = env_file.read_text(encoding="utf-8")
                self.assertIn(f"BACKEND_MEM_LIMIT={mem_limit}\n", text)
                self.assertIn(f"S2_GRID_SIZE={s2_grid}\n", text)
                self.assertIn(f"INSAR_GRID_SIZE={insar_grid}\n", text)
                self.assertIn(f"GDAL_CACHEMAX={gdal_cache}\n", text)


if __name__ == "__main__":
    unittest.main()

