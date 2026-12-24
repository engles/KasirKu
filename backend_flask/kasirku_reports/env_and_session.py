from __future__ import annotations

import json
import os
import re
import secrets
import tempfile
import time
from pathlib import Path
from typing import Any

_VALID_SID_RE = re.compile(r"^[A-Za-z0-9_-]{16,128}$")


def load_dotenv_file(env_path: Path) -> None:
    """Loads key=value pairs from a .env file into os.environ without overwriting existing vars."""
    if not env_path.is_file():
        return
    try:
        lines = env_path.read_text(encoding="utf-8").splitlines()
    except OSError:
        return
    for raw_line in lines:
        line = raw_line.strip()
        if not line or line.startswith("#"):
            continue
        if line.startswith("export "):
            line = line[7:].strip()
        if "=" not in line:
            continue
        key, val = line.split("=", 1)
        key = key.strip()
        val = val.strip()
        if not key:
            continue
        if len(val) >= 2 and ((val[0] == '"' and val[-1] == '"') or (val[0] == "'" and val[-1] == "'")):
            val = val[1:-1]
        if val:
            os.environ.setdefault(key, val)


def resolve_secret_key(base_dir: Path) -> str:
    """Returns FLASK_SECRET_KEY from environment or persists a shared key for WSGI workers."""
    env_key = os.environ.get("FLASK_SECRET_KEY", "").strip()
    if env_key and not env_key.startswith("ganti_dengan_secret"):
        return env_key

    key_file = base_dir / ".flask_secret_key"
    try:
        if key_file.is_file():
            existing = key_file.read_text(encoding="utf-8").strip()
            if len(existing) >= 32:
                return existing
        generated = secrets.token_hex(32)
        key_file.write_text(generated, encoding="utf-8")
        try:
            os.chmod(key_file, 0o600)
        except OSError:
            pass
        return generated
    except OSError:
        fallback_file = Path(tempfile.gettempdir()) / f"kasirku_secret_{abs(hash(str(base_dir)))}.key"
        try:
            if fallback_file.is_file():
                existing = fallback_file.read_text(encoding="utf-8").strip()
                if len(existing) >= 32:
                    return existing
            generated = secrets.token_hex(32)
            fallback_file.write_text(generated, encoding="utf-8")
            try:
                os.chmod(fallback_file, 0o600)
            except OSError:
                pass
            return generated
        except OSError:
            return secrets.token_hex(32)


class FileSessionStore:
    """Process-safe file-backed session store suitable for single or multi-worker WSGI (e.g. PythonAnywhere)."""

    def __init__(self, store_dir: Path | None = None, idle_ttl_seconds: float = 12 * 3600.0):
        self.store_dir = store_dir or (Path(tempfile.gettempdir()) / "kasirku_flask_sessions")
        self.idle_ttl_seconds = idle_ttl_seconds
        self.store_dir.mkdir(parents=True, exist_ok=True)
        try:
            os.chmod(self.store_dir, 0o700)
        except OSError:
            pass

    def _path_for(self, sid: str) -> Path | None:
        if not sid or not _VALID_SID_RE.match(sid):
            return None
        return self.store_dir / f"{sid}.json"

    def prune(self) -> None:
        now = time.time()
        try:
            for file_path in self.store_dir.glob("*.json"):
                try:
                    data = json.loads(file_path.read_text(encoding="utf-8"))
                    if now - float(data.get("lastAccess", 0.0)) > self.idle_ttl_seconds:
                        file_path.unlink(missing_ok=True)
                except (OSError, json.JSONDecodeError, ValueError):
                    file_path.unlink(missing_ok=True)
        except OSError:
            pass

    def get(self, sid: str) -> dict[str, Any] | None:
        path = self._path_for(sid)
        if path is None or not path.is_file():
            return None
        try:
            data = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError):
            return None
        if not isinstance(data, dict):
            return None
        if time.time() - float(data.get("lastAccess", 0.0)) > self.idle_ttl_seconds:
            self.delete(sid)
            return None
        data["lastAccess"] = time.time()
        self.save(sid, data)
        return data

    def save(self, sid: str, payload: dict[str, Any]) -> None:
        path = self._path_for(sid)
        if path is None:
            raise ValueError("Session ID tidak valid.")
        payload["lastAccess"] = time.time()
        tmp_path = self.store_dir / f".tmp_{sid}_{secrets.token_hex(6)}.json"
        tmp_path.write_text(json.dumps(payload, ensure_ascii=False), encoding="utf-8")
        try:
            os.chmod(tmp_path, 0o600)
        except OSError:
            pass
        os.replace(tmp_path, path)

    def delete(self, sid: str) -> None:
        path = self._path_for(sid)
        if path is not None:
            try:
                path.unlink(missing_ok=True)
            except OSError:
                pass
