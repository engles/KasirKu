from __future__ import annotations

import os
import secrets
import time
import json
from functools import wraps
from pathlib import Path
from typing import Any, Callable

from flask import (
    Flask,
    Response,
    jsonify,
    redirect,
    render_template,
    request,
    session,
    url_for,
)
from werkzeug.middleware.proxy_fix import ProxyFix

from kasirku_reports.env_and_session import (
    FileSessionStore,
    load_dotenv_file,
    resolve_secret_key,
)
from kasirku_reports.firestore_client import FirestoreRestClient, load_firebase_config
from kasirku_reports.report_service import (
    build_balance_report_csv,
    build_best_sellers_csv,
    build_cash_flow_csv,
    build_daily_sales_csv,
    build_general_report_csv,
    build_stock_mutation_csv,
    normalize_backup_json,
    summarize_balance_report,
    summarize_best_sellers,
    summarize_cash_flow,
    summarize_daily_sales,
    summarize_general_report,
    summarize_stock_mutations,
)

BASE_DIR = Path(__file__).resolve().parent
REPO_ROOT = BASE_DIR.parent

load_dotenv_file(BASE_DIR / ".env")

app = Flask(
    __name__,
    template_folder=str(BASE_DIR / "templates"),
    static_folder=str(BASE_DIR / "static"),
)
app.wsgi_app = ProxyFix(app.wsgi_app, x_for=1, x_proto=1, x_host=1)  # type: ignore[method-assign]
app.secret_key = resolve_secret_key(BASE_DIR)
app.config["MAX_CONTENT_LENGTH"] = 16 * 1024 * 1024  # 16 MB max backup upload
app.config["SESSION_COOKIE_HTTPONLY"] = True
app.config["SESSION_COOKIE_SAMESITE"] = "Lax"
app.config["SESSION_COOKIE_SECURE"] = os.environ.get("FLASK_COOKIE_SECURE", "").lower() in ("1", "true", "yes")

firebase_config = load_firebase_config(REPO_ROOT)
firestore_client = FirestoreRestClient(firebase_config)

# Cross-worker file-backed session store so PythonAnywhere/Gunicorn workers share sessions & avoid 4 KB cookie limits.
_SESSION_STORE = FileSessionStore(idle_ttl_seconds=12 * 3600.0)
_DATASET_CACHE_TTL_SECONDS = 60.0


def _get_current_session_data() -> dict[str, Any] | None:
    _SESSION_STORE.prune()
    sid = session.get("sid")
    if not sid or not isinstance(sid, str):
        return None
    return _SESSION_STORE.get(sid)


def _create_server_session(payload: dict[str, Any]) -> str:
    old_sid = session.get("sid")
    if isinstance(old_sid, str) and old_sid:
        _SESSION_STORE.delete(old_sid)
    sid = secrets.token_urlsafe(32)
    _SESSION_STORE.save(sid, payload)
    session["sid"] = sid
    return sid


def _clear_server_session() -> None:
    sid = session.get("sid")
    if isinstance(sid, str) and sid:
        _SESSION_STORE.delete(sid)
    session.clear()


def _get_dataset_for_session(entry: dict[str, Any], force_refresh: bool = False) -> dict[str, Any]:
    if entry.get("authMode") == "backup":
        return entry["dataset"]

    now = time.time()
    cached = entry.get("dataset")
    cached_at = float(entry.get("datasetFetchedAt", 0.0))
    if not force_refresh and cached is not None and (now - cached_at) < _DATASET_CACHE_TTL_SECONDS:
        return cached

    dataset = firestore_client.fetch_all_report_data(entry["uid"], entry["idToken"])
    entry["dataset"] = dataset
    entry["datasetFetchedAt"] = now
    sid = session.get("sid")
    if isinstance(sid, str) and sid:
        _SESSION_STORE.save(sid, entry)
    return dataset


def _login_required(api: bool = False) -> Callable[..., Any]:
    def decorator(fn: Callable[..., Any]) -> Callable[..., Any]:
        @wraps(fn)
        def wrapper(*args: Any, **kwargs: Any) -> Any:
            entry = _get_current_session_data()
            if entry is None:
                if api:
                    return jsonify({"error": "Sesi berakhir atau belum login. Silakan masuk kembali."}), 401
                return redirect(url_for("login_page"))
            return fn(entry, *args, **kwargs)

        return wrapper

    return decorator


def _store_name(dataset: dict[str, Any]) -> str:
    profile = dataset.get("storeProfile") or {}
    return str(profile.get("storeName") or "Toko KasirKu")


def _safe_filename(prefix: str, suffix: str = "csv") -> str:
    stamp = time.strftime("%Y%m%d_%H%M")
    return f"{prefix}_{stamp}.{suffix}"


def _csv_response(csv_text: str, filename: str) -> Response:
    # Add UTF-8 BOM so Microsoft Excel renders Indonesian characters properly.
    body = "\ufeff" + csv_text
    return Response(
        body,
        mimetype="text/csv; charset=utf-8",
        headers={"Content-Disposition": f'attachment; filename="{filename}"'},
    )


@app.get("/health")
def health() -> Response:
    return jsonify(
        {
            "status": "ok",
            "projectId": firebase_config.project_id,
            "databaseId": firebase_config.database_id,
            "firebaseConfigured": bool(firebase_config.project_id and firebase_config.web_api_key),
        }
    )


@app.get("/login")
def login_page() -> Any:
    if _get_current_session_data() is not None:
        return redirect(url_for("dashboard_page"))
    public_firebase = {
        "apiKey": firebase_config.web_api_key,
        "authDomain": f"{firebase_config.project_id}.firebaseapp.com" if firebase_config.project_id else "",
        "projectId": firebase_config.project_id,
        "databaseId": firebase_config.database_id,
        "googleWebClientId": firebase_config.google_web_client_id,
    }
    return render_template("login.html", firebase_config=public_firebase)


@app.post("/api/session/firebase")
def create_firebase_session() -> Any:
    data = request.get_json(silent=True) or {}
    id_token = str(data.get("idToken") or "").strip()
    if not id_token:
        return jsonify({"error": "idToken wajib diisi."}), 400
    try:
        user_info = firestore_client.verify_id_token(id_token)
        dataset = firestore_client.fetch_all_report_data(user_info["uid"], id_token)
    except PermissionError as exc:
        return jsonify({"error": str(exc)}), 401
    except ValueError as exc:
        return jsonify({"error": str(exc)}), 500
    except Exception as exc:
        return jsonify({"error": f"Gagal terhubung ke Firebase: {exc}"}), 502

    _create_server_session(
        {
            "authMode": "firebase",
            "uid": user_info["uid"],
            "idToken": id_token,
            "user": user_info,
            "dataset": dataset,
            "datasetFetchedAt": time.time(),
        }
    )
    return jsonify({"ok": True, "user": user_info, "storeName": _store_name(dataset)})


@app.post("/api/session/backup")
def create_backup_session() -> Any:
    raw_payload: dict[str, Any] | None = None
    if "file" in request.files:
        uploaded = request.files["file"]
        if not uploaded or not uploaded.filename:
            return jsonify({"error": "File backup JSON belum dipilih."}), 400
        try:
            raw_text = uploaded.read().decode("utf-8")
            parsed = json.loads(raw_text)
            if isinstance(parsed, dict):
                raw_payload = parsed
        except (UnicodeDecodeError, json.JSONDecodeError):
            return jsonify({"error": "Format file bukan JSON KasirKu yang valid."}), 400
    else:
        parsed = request.get_json(silent=True)
        if isinstance(parsed, dict):
            raw_payload = parsed

    if raw_payload is None:
        return jsonify({"error": "Data backup JSON tidak valid."}), 400

    dataset = normalize_backup_json(raw_payload)
    store_name = _store_name(dataset)
    user_info = {
        "uid": "backup-local",
        "email": "Mode Backup JSON",
        "displayName": store_name,
    }
    _create_server_session(
        {
            "authMode": "backup",
            "uid": "backup-local",
            "user": user_info,
            "dataset": dataset,
            "datasetFetchedAt": time.time(),
        }
    )
    return jsonify({"ok": True, "user": user_info, "storeName": store_name})


@app.post("/api/logout")
def logout() -> Any:
    _clear_server_session()
    return jsonify({"ok": True})


@app.get("/")
@_login_required(api=False)
def dashboard_page(entry: dict[str, Any]) -> Any:
    dataset = _get_dataset_for_session(entry, force_refresh=False)
    return render_template(
        "dashboard.html",
        user=entry["user"],
        auth_mode=entry["authMode"],
        store_profile=dataset.get("storeProfile") or {"storeName": "Toko KasirKu"},
    )


@app.get("/api/overview")
@_login_required(api=True)
def api_overview(entry: dict[str, Any]) -> Any:
    refresh = request.args.get("refresh") == "1"
    try:
        dataset = _get_dataset_for_session(entry, force_refresh=refresh)
    except PermissionError as exc:
        return jsonify({"error": str(exc)}), 401

    products = [
        {
            "id": str(p.get("id", "")),
            "name": str(p.get("name", "Produk")),
            "unit": str(p.get("unit") or "Pcs"),
            "stock": int(p.get("stock") or 0),
        }
        for p in dataset.get("products", [])
    ]
    products.sort(key=lambda item: item["name"].lower())

    cashboxes = [
        {
            "id": str(b.get("id", "")),
            "name": str(b.get("name", "Cashbox")),
            "boxType": str(b.get("boxType", "TUNAI")),
            "balance": float(b.get("balance") or 0.0),
        }
        for b in dataset.get("cashboxes", [])
    ]

    return jsonify(
        {
            "user": entry["user"],
            "authMode": entry["authMode"],
            "storeProfile": dataset.get("storeProfile") or {"storeName": "Toko KasirKu"},
            "products": products,
            "cashboxes": cashboxes,
            "counts": {
                "products": len(products),
                "cashboxes": len(cashboxes),
                "transactions": len(dataset.get("productTransactions", [])),
                "cashFlows": len(dataset.get("cashFlows", [])),
                "debts": len(dataset.get("debts", [])),
            },
        }
    )


@app.get("/api/reports/cash-flow")
@_login_required(api=True)
def api_cash_flow(entry: dict[str, Any]) -> Any:
    refresh = request.args.get("refresh") == "1"
    period = (request.args.get("period") or "BULANAN").upper()
    cashbox_id = request.args.get("cashboxId") or "ALL"
    try:
        dataset = _get_dataset_for_session(entry, force_refresh=refresh)
    except PermissionError as exc:
        return jsonify({"error": str(exc)}), 401

    summary = summarize_cash_flow(
        flows=dataset.get("cashFlows", []),
        cashboxes=dataset.get("cashboxes", []),
        period=period,
        cashbox_id=cashbox_id,
    )
    summary["storeName"] = _store_name(dataset)
    return jsonify(summary)


@app.get("/api/reports/cash-flow.csv")
@_login_required(api=True)
def api_cash_flow_csv(entry: dict[str, Any]) -> Any:
    period = (request.args.get("period") or "BULANAN").upper()
    cashbox_id = request.args.get("cashboxId") or "ALL"
    dataset = _get_dataset_for_session(entry, force_refresh=False)
    summary = summarize_cash_flow(
        flows=dataset.get("cashFlows", []),
        cashboxes=dataset.get("cashboxes", []),
        period=period,
        cashbox_id=cashbox_id,
    )
    csv_text = build_cash_flow_csv(summary, _store_name(dataset))
    return _csv_response(csv_text, _safe_filename(f"arus_kas_{period.lower()}"))


@app.get("/api/reports/stock-mutation")
@_login_required(api=True)
def api_stock_mutation(entry: dict[str, Any]) -> Any:
    refresh = request.args.get("refresh") == "1"
    period = (request.args.get("period") or "BULANAN").upper()
    product_id = request.args.get("productId") or "ALL"
    try:
        dataset = _get_dataset_for_session(entry, force_refresh=refresh)
    except PermissionError as exc:
        return jsonify({"error": str(exc)}), 401

    summary = summarize_stock_mutations(
        transactions=dataset.get("productTransactions", []),
        products=dataset.get("products", []),
        period=period,
        product_id=product_id,
    )
    summary["storeName"] = _store_name(dataset)
    return jsonify(summary)


@app.get("/api/reports/stock-mutation.csv")
@_login_required(api=True)
def api_stock_mutation_csv(entry: dict[str, Any]) -> Any:
    period = (request.args.get("period") or "BULANAN").upper()
    product_id = request.args.get("productId") or "ALL"
    dataset = _get_dataset_for_session(entry, force_refresh=False)
    summary = summarize_stock_mutations(
        transactions=dataset.get("productTransactions", []),
        products=dataset.get("products", []),
        period=period,
        product_id=product_id,
    )
    csv_text = build_stock_mutation_csv(summary, _store_name(dataset))
    return _csv_response(csv_text, _safe_filename(f"mutasi_stok_{period.lower()}"))


@app.get("/api/reports/daily-sales")
@_login_required(api=True)
def api_daily_sales(entry: dict[str, Any]) -> Any:
    refresh = request.args.get("refresh") == "1"
    date_str = (request.args.get("date") or "").strip() or None
    try:
        dataset = _get_dataset_for_session(entry, force_refresh=refresh)
    except PermissionError as exc:
        return jsonify({"error": str(exc)}), 401

    summary = summarize_daily_sales(
        transactions=dataset.get("productTransactions", []),
        date_str=date_str,
    )
    summary["storeName"] = _store_name(dataset)
    return jsonify(summary)


@app.get("/api/reports/daily-sales.csv")
@_login_required(api=True)
def api_daily_sales_csv(entry: dict[str, Any]) -> Any:
    date_str = (request.args.get("date") or "").strip() or None
    dataset = _get_dataset_for_session(entry, force_refresh=False)
    summary = summarize_daily_sales(
        transactions=dataset.get("productTransactions", []),
        date_str=date_str,
    )
    csv_text = build_daily_sales_csv(summary, _store_name(dataset))
    return _csv_response(csv_text, _safe_filename("penjualan_harian"))


@app.get("/api/reports/best-sellers")
@_login_required(api=True)
def api_best_sellers(entry: dict[str, Any]) -> Any:
    refresh = request.args.get("refresh") == "1"
    period = (request.args.get("period") or "SEMUA").upper()
    try:
        dataset = _get_dataset_for_session(entry, force_refresh=refresh)
    except PermissionError as exc:
        return jsonify({"error": str(exc)}), 401

    items = summarize_best_sellers(
        transactions=dataset.get("productTransactions", []),
        period=period,
    )
    return jsonify(
        {
            "storeName": _store_name(dataset),
            "period": period,
            "items": items,
        }
    )


@app.get("/api/reports/best-sellers.csv")
@_login_required(api=True)
def api_best_sellers_csv(entry: dict[str, Any]) -> Any:
    period = (request.args.get("period") or "SEMUA").upper()
    dataset = _get_dataset_for_session(entry, force_refresh=False)
    items = summarize_best_sellers(
        transactions=dataset.get("productTransactions", []),
        period=period,
    )
    csv_text = build_best_sellers_csv(items, period, _store_name(dataset))
    return _csv_response(csv_text, _safe_filename(f"produk_terlaris_{period.lower()}"))


@app.get("/api/reports/general")
@_login_required(api=True)
def api_general_report(entry: dict[str, Any]) -> Any:
    refresh = request.args.get("refresh") == "1"
    period = (request.args.get("period") or "HARIAN").upper()
    try:
        dataset = _get_dataset_for_session(entry, force_refresh=refresh)
    except PermissionError as exc:
        return jsonify({"error": str(exc)}), 401

    summary = summarize_general_report(
        product_txs=dataset.get("productTransactions", []),
        financial_txs=dataset.get("financialTransactions", []),
        period=period,
    )
    summary["storeName"] = _store_name(dataset)
    return jsonify(summary)


@app.get("/api/reports/general.csv")
@_login_required(api=True)
def api_general_report_csv(entry: dict[str, Any]) -> Any:
    period = (request.args.get("period") or "HARIAN").upper()
    dataset = _get_dataset_for_session(entry, force_refresh=False)
    summary = summarize_general_report(
        product_txs=dataset.get("productTransactions", []),
        financial_txs=dataset.get("financialTransactions", []),
        period=period,
    )
    csv_text = build_general_report_csv(summary, _store_name(dataset))
    return _csv_response(csv_text, _safe_filename(f"laporan_{period.lower()}"))


@app.get("/api/reports/balance")
@_login_required(api=True)
def api_balance_report(entry: dict[str, Any]) -> Any:
    refresh = request.args.get("refresh") == "1"
    try:
        dataset = _get_dataset_for_session(entry, force_refresh=refresh)
    except PermissionError as exc:
        return jsonify({"error": str(exc)}), 401

    summary = summarize_balance_report(
        cashboxes=dataset.get("cashboxes", []),
        debts=dataset.get("debts", []),
    )
    summary["storeName"] = _store_name(dataset)
    return jsonify(summary)


@app.get("/api/reports/balance.csv")
@_login_required(api=True)
def api_balance_report_csv(entry: dict[str, Any]) -> Any:
    dataset = _get_dataset_for_session(entry, force_refresh=False)
    summary = summarize_balance_report(
        cashboxes=dataset.get("cashboxes", []),
        debts=dataset.get("debts", []),
    )
    csv_text = build_balance_report_csv(summary, _store_name(dataset))
    return _csv_response(csv_text, _safe_filename("laporan_saldo"))


if __name__ == "__main__":
    host = os.environ.get("FLASK_HOST", "0.0.0.0")
    port = int(os.environ.get("FLASK_PORT", "5000"))
    debug = os.environ.get("FLASK_DEBUG", "").lower() in ("1", "true", "yes")
    app.run(host=host, port=port, debug=debug)
