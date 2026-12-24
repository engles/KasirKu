from __future__ import annotations

import json
import os
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass
from pathlib import Path
from typing import Any


@dataclass(frozen=True)
class FirebaseAppConfig:
    project_id: str
    database_id: str
    web_api_key: str
    google_web_client_id: str


def load_firebase_config(repo_root: Path | None = None) -> FirebaseAppConfig:
    """Loads Firebase project settings from environment variables or config files."""
    backend_dir = Path(__file__).resolve().parents[1]
    root = repo_root or Path(__file__).resolve().parents[2]
    search_dirs = [backend_dir, root, root / "app"]

    project_id = os.environ.get("FIREBASE_PROJECT_ID", "").strip()
    web_api_key = os.environ.get("FIREBASE_WEB_API_KEY", "").strip()
    google_web_client_id = os.environ.get("GOOGLE_WEB_CLIENT_ID", "").strip()
    database_id = os.environ.get("FIRESTORE_DATABASE_ID", "").strip()

    gs_path = next((d / "google-services.json" for d in search_dirs if (d / "google-services.json").exists()), None)
    if gs_path is not None and (not project_id or not web_api_key or not google_web_client_id):
        try:
            gs_data = json.loads(gs_path.read_text(encoding="utf-8"))
            project_info = gs_data.get("project_info", {})
            if not project_id:
                project_id = str(project_info.get("project_id", ""))
            clients = gs_data.get("client", [])
            if clients:
                first_client = clients[0]
                if not web_api_key:
                    api_keys = first_client.get("api_key", [])
                    if api_keys:
                        web_api_key = str(api_keys[0].get("current_key", ""))
                if not google_web_client_id:
                    for oauth in first_client.get("oauth_client", []):
                        if oauth.get("client_type") == 3 and oauth.get("client_id"):
                            google_web_client_id = str(oauth["client_id"])
                            break
        except (OSError, json.JSONDecodeError):
            pass

    fb_path = next((d / "firebase.json" for d in search_dirs if (d / "firebase.json").exists()), None)
    if fb_path is not None and not database_id:
        try:
            fb_data = json.loads(fb_path.read_text(encoding="utf-8"))
            firestore_cfg = fb_data.get("firestore", [])
            if isinstance(firestore_cfg, list) and firestore_cfg:
                database_id = str(firestore_cfg[0].get("database", "(default)"))
            elif isinstance(firestore_cfg, dict):
                database_id = str(firestore_cfg.get("database", "(default)"))
        except (OSError, json.JSONDecodeError):
            pass

    return FirebaseAppConfig(
        project_id=project_id,
        database_id=database_id or "(default)",
        web_api_key=web_api_key,
        google_web_client_id=google_web_client_id,
    )


def decode_firestore_value(raw: dict[str, Any] | None) -> Any:
    """Converts a Firestore REST API typed value dict into plain Python types."""
    if not isinstance(raw, dict):
        return None
    if "stringValue" in raw:
        return raw["stringValue"]
    if "integerValue" in raw:
        try:
            return int(raw["integerValue"])
        except (TypeError, ValueError):
            return 0
    if "doubleValue" in raw:
        try:
            return float(raw["doubleValue"])
        except (TypeError, ValueError):
            return 0.0
    if "booleanValue" in raw:
        return bool(raw["booleanValue"])
    if "timestampValue" in raw:
        return raw["timestampValue"]
    if "nullValue" in raw:
        return None
    if "arrayValue" in raw:
        values = raw["arrayValue"].get("values", [])
        return [decode_firestore_value(v) for v in values]
    if "mapValue" in raw:
        fields = raw["mapValue"].get("fields", {})
        return {k: decode_firestore_value(v) for k, v in fields.items()}
    return None


def decode_firestore_document(doc: dict[str, Any]) -> dict[str, Any]:
    """Converts a Firestore REST document payload into a plain dict including its document id."""
    name = str(doc.get("name", ""))
    doc_id = name.rsplit("/", 1)[-1] if "/" in name else name
    fields = doc.get("fields", {})
    out = {k: decode_firestore_value(v) for k, v in fields.items()}
    if doc_id:
        out["id"] = doc_id
    return out


class FirestoreRestClient:
    """Lightweight Firestore REST API client using a Firebase Auth user ID token."""

    def __init__(self, config: FirebaseAppConfig):
        self.config = config

    def verify_id_token(self, id_token: str) -> dict[str, Any]:
        """Verifies a Firebase Auth ID token via Identity Toolkit accounts:lookup."""
        if not self.config.web_api_key:
            raise ValueError("FIREBASE_WEB_API_KEY belum dikonfigurasi.")
        url = (
            "https://identitytoolkit.googleapis.com/v1/accounts:lookup"
            f"?key={urllib.parse.quote(self.config.web_api_key)}"
        )
        payload = json.dumps({"idToken": id_token}).encode("utf-8")
        req = urllib.request.Request(
            url,
            data=payload,
            headers={"Content-Type": "application/json"},
            method="POST",
        )
        try:
            with urllib.request.urlopen(req, timeout=15) as resp:
                body = json.loads(resp.read().decode("utf-8"))
        except urllib.error.HTTPError as exc:
            detail = exc.read().decode("utf-8", errors="ignore")
            raise PermissionError(f"Token Firebase tidak valid ({exc.code}): {detail}") from exc

        users = body.get("users", [])
        if not users:
            raise PermissionError("Akun Firebase tidak ditemukan untuk token ini.")
        user = users[0]
        return {
            "uid": str(user.get("localId", "")),
            "email": str(user.get("email", "")),
            "displayName": str(user.get("displayName", user.get("email", "Pengguna"))),
        }

    def list_user_collection(
        self,
        uid: str,
        id_token: str,
        collection_name: str,
        page_size: int = 500,
    ) -> list[dict[str, Any]]:
        """Fetches all documents in users/{uid}/{collection_name} via Firestore REST API."""
        if not self.config.project_id:
            raise ValueError("FIREBASE_PROJECT_ID belum dikonfigurasi.")
        encoded_db = urllib.parse.quote(self.config.database_id, safe="")
        encoded_uid = urllib.parse.quote(uid, safe="")
        encoded_col = urllib.parse.quote(collection_name, safe="")
        base_url = (
            f"https://firestore.googleapis.com/v1/projects/{self.config.project_id}"
            f"/databases/{encoded_db}/documents/users/{encoded_uid}/{encoded_col}"
        )

        docs: list[dict[str, Any]] = []
        next_page_token = ""
        while True:
            params = {"pageSize": str(page_size)}
            if next_page_token:
                params["pageToken"] = next_page_token
            url = f"{base_url}?{urllib.parse.urlencode(params)}"
            req = urllib.request.Request(
                url,
                headers={"Authorization": f"Bearer {id_token}"},
                method="GET",
            )
            try:
                with urllib.request.urlopen(req, timeout=20) as resp:
                    payload = json.loads(resp.read().decode("utf-8"))
            except urllib.error.HTTPError as exc:
                if exc.code == 404:
                    return []
                detail = exc.read().decode("utf-8", errors="ignore")
                raise PermissionError(
                    f"Gagal membaca koleksi {collection_name} ({exc.code}): {detail}"
                ) from exc

            for raw_doc in payload.get("documents", []):
                docs.append(decode_firestore_document(raw_doc))

            next_page_token = str(payload.get("nextPageToken", ""))
            if not next_page_token:
                break
        return docs

    def fetch_all_report_data(self, uid: str, id_token: str) -> dict[str, Any]:
        """Loads all collections required to render every KasirKu report."""
        store_docs = self.list_user_collection(uid, id_token, "store_profile", page_size=10)
        store_profile = next(
            (d for d in store_docs if d.get("id") == "main"),
            store_docs[0] if store_docs else {"storeName": "Toko KasirKu"},
        )
        return {
            "storeProfile": store_profile,
            "products": self.list_user_collection(uid, id_token, "products"),
            "categories": self.list_user_collection(uid, id_token, "categories"),
            "cashboxes": self.list_user_collection(uid, id_token, "cashboxes"),
            "cashFlows": self.list_user_collection(uid, id_token, "cash_flows"),
            "productTransactions": self.list_user_collection(uid, id_token, "product_transactions"),
            "financialTransactions": self.list_user_collection(uid, id_token, "financial_transactions"),
            "debts": self.list_user_collection(uid, id_token, "debts"),
        }
