"""
Optional persistent raster JSON cache backed by Firebase Cloud Storage.
Useful on Render's free tier where local disk is ephemeral.
No Firestore required: stores cropped JSON artifacts only when env vars are set.
"""

from __future__ import annotations

import json
from typing import Any, Dict, Optional

from ..config import settings


def upload_layer_json_if_configured(object_path: str, payload: Dict[str, Any]) -> Optional[str]:
    bucket_name = settings.FIREBASE_STORAGE_BUCKET
    creds_json = settings.GOOGLE_APPLICATION_CREDENTIALS_JSON
    if not bucket_name or not creds_json:
        return None
    try:
        from google.cloud import storage
        from google.oauth2 import service_account

        info = json.loads(creds_json)
        credentials = service_account.Credentials.from_service_account_info(info)
        client = storage.Client(credentials=credentials, project=info.get("project_id"))
        bucket = client.bucket(bucket_name)
        blob = bucket.blob(object_path)
        blob.upload_from_string(
            json.dumps(payload, ensure_ascii=False),
            content_type="application/json",
        )
        return f"gs://{bucket_name}/{object_path}"
    except Exception:
        return None
