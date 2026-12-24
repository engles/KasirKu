from __future__ import annotations

import csv
import io
from datetime import datetime, timezone
from typing import Any

RETURN_KIND_BARANG = "RETUR_BARANG"
RETURN_KIND_UANG = "RETUR_UANG"

MONTH_NAMES_ID = [
    "Januari",
    "Februari",
    "Maret",
    "April",
    "Mei",
    "Juni",
    "Juli",
    "Agustus",
    "September",
    "Oktober",
    "November",
    "Desember",
]


def _to_float(val: Any, default: float = 0.0) -> float:
    try:
        return float(val) if val is not None else default
    except (TypeError, ValueError):
        return default


def _to_int(val: Any, default: int = 0) -> int:
    try:
        return int(val) if val is not None else default
    except (TypeError, ValueError):
        return default


def _dt_from_millis(epoch_millis: int) -> datetime:
    return datetime.fromtimestamp(max(epoch_millis, 0) / 1000.0)


def format_date_only(epoch_millis: int) -> str:
    return _dt_from_millis(epoch_millis).strftime("%d/%m/%Y")


def format_time_only(epoch_millis: int) -> str:
    return _dt_from_millis(epoch_millis).strftime("%H:%M")


def format_datetime(epoch_millis: int) -> str:
    return _dt_from_millis(epoch_millis).strftime("%d/%m/%Y %H:%M")


def is_same_day(epoch_millis: int, ref_dt: datetime) -> bool:
    dt = _dt_from_millis(epoch_millis)
    return (dt.year, dt.month, dt.day) == (ref_dt.year, ref_dt.month, ref_dt.day)


def is_same_month(epoch_millis: int, ref_dt: datetime) -> bool:
    dt = _dt_from_millis(epoch_millis)
    return (dt.year, dt.month) == (ref_dt.year, ref_dt.month)


def is_same_year(epoch_millis: int, ref_dt: datetime) -> bool:
    dt = _dt_from_millis(epoch_millis)
    return dt.year == ref_dt.year


def matches_period(epoch_millis: int, period: str, ref_dt: datetime) -> bool:
    p = (period or "SEMUA").upper()
    if p == "HARIAN":
        return is_same_day(epoch_millis, ref_dt)
    if p == "BULANAN":
        return is_same_month(epoch_millis, ref_dt)
    if p == "TAHUNAN":
        return is_same_year(epoch_millis, ref_dt)
    return True


def period_label_id(period: str, ref_dt: datetime) -> str:
    p = (period or "SEMUA").upper()
    if p == "HARIAN":
        return f"Harian ({ref_dt.strftime('%d/%m/%Y')})"
    if p == "BULANAN":
        month_name = MONTH_NAMES_ID[ref_dt.month - 1]
        return f"Bulanan ({month_name} {ref_dt.year})"
    if p == "TAHUNAN":
        return f"Tahunan ({ref_dt.year})"
    return "Semua Periode"


def is_goods_return(tx: dict[str, Any]) -> bool:
    return tx.get("txType") == "RETUR_PENJUALAN" and tx.get("priceTierName") == RETURN_KIND_BARANG


def stock_delta_for_line(tx: dict[str, Any], line_qty: int) -> int:
    qty = max(line_qty, 0)
    tx_type = tx.get("txType", "")
    if tx_type in ("PENJUALAN", "RETUR_PEMBELIAN"):
        return -qty
    if tx_type == "PEMBELIAN":
        return qty
    if tx_type == "RETUR_PENJUALAN":
        return -qty if is_goods_return(tx) else qty
    return 0


def tx_type_label(tx: dict[str, Any]) -> str:
    tx_type = tx.get("txType", "")
    if tx_type == "PENJUALAN":
        return "Penjualan"
    if tx_type == "PEMBELIAN":
        return "Pembelian"
    if tx_type == "RETUR_PEMBELIAN":
        return "Retur Beli"
    if tx_type == "RETUR_PENJUALAN":
        return "Retur Jual (Barang)" if is_goods_return(tx) else "Retur Jual (Uang)"
    return tx_type or "Transaksi"


def _csv_string(headers: list[str], rows: list[list[Any]], meta_lines: list[list[Any]] | None = None) -> str:
    buf = io.StringIO()
    writer = csv.writer(buf)
    if meta_lines:
        for line in meta_lines:
            writer.writerow(line)
        writer.writerow([])
    writer.writerow(headers)
    for r in rows:
        writer.writerow(r)
    return buf.getvalue()


def summarize_cash_flow(
    flows: list[dict[str, Any]],
    cashboxes: list[dict[str, Any]],
    period: str = "BULANAN",
    cashbox_id: str = "ALL",
    now_millis: int | None = None,
) -> dict[str, Any]:
    now_ms = now_millis if now_millis is not None else int(datetime.now(timezone.utc).timestamp() * 1000)
    ref_dt = _dt_from_millis(now_ms)

    selected_box = None if cashbox_id == "ALL" else next((b for b in cashboxes if b.get("id") == cashbox_id), None)
    filter_name = selected_box.get("name", "Cashbox") if selected_box else "Semua Cashbox"

    matching = [
        f
        for f in flows
        if (cashbox_id == "ALL" or f.get("cashboxId") == cashbox_id)
        and matches_period(_to_int(f.get("epochMillis"), now_ms), period, ref_dt)
    ]
    matching.sort(key=lambda f: _to_int(f.get("epochMillis"), 0))

    def is_debit(flow_type: str) -> bool:
        return flow_type in ("IN", "TRANSFER_IN")

    total_debit = sum(_to_float(f.get("amount")) for f in matching if is_debit(str(f.get("flowType", ""))))
    total_credit = sum(_to_float(f.get("amount")) for f in matching if not is_debit(str(f.get("flowType", ""))))
    net_change = total_debit - total_credit

    if cashbox_id == "ALL":
        closing_balance = sum(_to_float(b.get("balance")) for b in cashboxes)
    else:
        closing_balance = _to_float(selected_box.get("balance"), net_change) if selected_box else net_change
    opening_balance = closing_balance - net_change

    running = opening_balance
    rows: list[dict[str, Any]] = []
    for idx, flow in enumerate(matching, start=1):
        amt = _to_float(flow.get("amount"))
        ftype = str(flow.get("flowType", "IN"))
        debit = amt if is_debit(ftype) else 0.0
        credit = amt if not is_debit(ftype) else 0.0
        running += debit - credit

        parts = [str(flow.get(k, "")).strip() for k in ("category", "note") if str(flow.get(k, "")).strip()]
        desc = " - ".join(parts) if parts else {
            "IN": "Kas Masuk",
            "OUT": "Kas Keluar",
            "TRANSFER_IN": "Transfer Masuk",
            "TRANSFER_OUT": "Transfer Keluar",
        }.get(ftype, "Mutasi Kas")

        epoch = _to_int(flow.get("epochMillis"), now_ms)
        rows.append(
            {
                "index": idx,
                "epochMillis": epoch,
                "dateText": format_date_only(epoch),
                "timeText": format_time_only(epoch),
                "dateTimeText": format_datetime(epoch),
                "reference": str(flow.get("referenceId") or ftype),
                "description": desc,
                "cashboxName": str(flow.get("cashboxName") or "Kas Utama"),
                "operatorName": str(flow.get("operatorName") or "Sistem"),
                "flowType": ftype,
                "debit": debit,
                "credit": credit,
                "runningBalance": running,
            }
        )

    return {
        "period": period.upper(),
        "periodLabel": period_label_id(period, ref_dt),
        "cashboxFilterId": cashbox_id,
        "cashboxFilterName": filter_name,
        "generatedAtMillis": now_ms,
        "generatedAtText": format_datetime(now_ms),
        "openingBalance": opening_balance,
        "totalDebit": total_debit,
        "totalCredit": total_credit,
        "netChange": net_change,
        "closingBalance": closing_balance,
        "rows": rows,
    }


def build_cash_flow_csv(summary: dict[str, Any], store_name: str) -> str:
    meta = [
        [f"LAPORAN ARUS KAS - {store_name}"],
        ["Periode", summary["periodLabel"]],
        ["Akun / Cashbox", summary["cashboxFilterName"]],
        ["Saldo Awal", int(round(summary["openingBalance"]))],
        ["Total Debet (Masuk)", int(round(summary["totalDebit"]))],
        ["Total Kredit (Keluar)", int(round(summary["totalCredit"]))],
        ["Saldo Akhir", int(round(summary["closingBalance"]))],
    ]
    rows = [
        [
            r["index"],
            r["dateTimeText"],
            r["cashboxName"],
            r["reference"],
            r["description"],
            int(round(r["debit"])),
            int(round(r["credit"])),
            int(round(r["runningBalance"])),
        ]
        for r in summary["rows"]
    ]
    return _csv_string(["No", "Tanggal", "Cashbox", "Referensi", "Keterangan", "Debet", "Kredit", "Saldo"], rows, meta)


def summarize_stock_mutations(
    transactions: list[dict[str, Any]],
    products: list[dict[str, Any]],
    period: str = "BULANAN",
    product_id: str = "ALL",
    now_millis: int | None = None,
) -> dict[str, Any]:
    now_ms = now_millis if now_millis is not None else int(datetime.now(timezone.utc).timestamp() * 1000)
    ref_dt = _dt_from_millis(now_ms)

    product_by_id = {str(p.get("id", "")): p for p in products if p.get("id")}
    selected_product = None if product_id == "ALL" else product_by_id.get(product_id)
    filter_name = selected_product.get("name", "Produk") if selected_product else "Semua Produk"

    matching_txs = [
        tx
        for tx in transactions
        if matches_period(_to_int(tx.get("epochMillis"), now_ms), period, ref_dt)
    ]
    matching_txs.sort(key=lambda t: _to_int(t.get("epochMillis"), 0))

    meta_by_key: dict[str, tuple[str, str, str]] = {}
    for p in products:
        pid = str(p.get("id", ""))
        if pid:
            meta_by_key[pid] = (pid, str(p.get("name", "Produk")), str(p.get("unit") or "Pcs"))

    raw_lines: list[dict[str, Any]] = []
    net_by_key: dict[str, int] = {}
    in_by_key: dict[str, int] = {}
    out_by_key: dict[str, int] = {}
    count_by_key: dict[str, int] = {}

    for tx in matching_txs:
        for line in tx.get("items", []) or []:
            pid = str(line.get("productId", ""))
            pname = str(line.get("productName", "Produk"))
            key = pid or pname.strip().lower()
            if product_id != "ALL" and pid != product_id:
                continue

            qty = _to_int(line.get("quantity"), 0)
            delta = stock_delta_for_line(tx, qty)
            qty_in = delta if delta > 0 else 0
            qty_out = -delta if delta < 0 else 0
            prod = product_by_id.get(pid)
            resolved_name = str(prod.get("name")) if prod and prod.get("name") else pname
            unit = str(prod.get("unit") or "Pcs") if prod else "Pcs"

            meta_by_key.setdefault(key, (pid, resolved_name, unit))
            net_by_key[key] = net_by_key.get(key, 0) + delta
            in_by_key[key] = in_by_key.get(key, 0) + qty_in
            out_by_key[key] = out_by_key.get(key, 0) + qty_out
            count_by_key[key] = count_by_key.get(key, 0) + 1

            raw_lines.append(
                {
                    "tx": tx,
                    "key": key,
                    "productId": pid,
                    "productName": resolved_name,
                    "unit": unit,
                    "qtyIn": qty_in,
                    "qtyOut": qty_out,
                    "delta": delta,
                }
            )

    current_by_key: dict[str, int] = {}
    opening_by_key: dict[str, int] = {}
    for key, (pid, _, _) in meta_by_key.items():
        curr = _to_int(product_by_id[pid].get("stock"), 0) if pid in product_by_id else 0
        net = net_by_key.get(key, 0)
        current_by_key[key] = curr
        opening_by_key[key] = max(curr - net, 0)

    running_by_key = dict(opening_by_key)
    rows: list[dict[str, Any]] = []
    for idx, raw in enumerate(raw_lines, start=1):
        key = raw["key"]
        next_running = running_by_key.get(key, 0) + raw["delta"]
        running_by_key[key] = next_running
        tx = raw["tx"]
        epoch = _to_int(tx.get("epochMillis"), now_ms)
        rows.append(
            {
                "index": idx,
                "epochMillis": epoch,
                "dateText": format_date_only(epoch),
                "timeText": format_time_only(epoch),
                "dateTimeText": format_datetime(epoch),
                "invoiceNumber": str(tx.get("invoiceNumber") or tx.get("txType") or "-"),
                "txType": str(tx.get("txType", "")),
                "typeLabel": tx_type_label(tx),
                "productId": raw["productId"],
                "productName": raw["productName"],
                "unit": raw["unit"],
                "qtyIn": raw["qtyIn"],
                "qtyOut": raw["qtyOut"],
                "netDelta": raw["delta"],
                "runningStock": next_running,
                "contactName": str(tx.get("contactName") or "Umum"),
                "operatorName": str(tx.get("operatorName") or "Owner"),
            }
        )

    product_summaries: list[dict[str, Any]] = []
    for key, (pid, pname, unit) in meta_by_key.items():
        if product_id != "ALL" and pid != product_id:
            continue
        t_in = in_by_key.get(key, 0)
        t_out = out_by_key.get(key, 0)
        mov = count_by_key.get(key, 0)
        curr = current_by_key.get(key, 0)
        if product_id == "ALL" and mov == 0 and curr == 0:
            continue
        product_summaries.append(
            {
                "productId": pid,
                "productName": pname,
                "unit": unit,
                "openingStock": opening_by_key.get(key, 0),
                "totalIn": t_in,
                "totalOut": t_out,
                "netDelta": net_by_key.get(key, 0),
                "currentStock": curr,
                "movementCount": mov,
            }
        )

    product_summaries.sort(
        key=lambda ps: (-(ps["totalIn"] + ps["totalOut"]), -ps["currentStock"], ps["productName"].lower())
    )

    total_in = sum(r["qtyIn"] for r in rows)
    total_out = sum(r["qtyOut"] for r in rows)
    net_change = total_in - total_out
    total_current_stock = (
        _to_int(selected_product.get("stock"), 0)
        if selected_product is not None
        else sum(_to_int(p.get("stock"), 0) for p in products)
    )
    opening_stock = max(total_current_stock - net_change, 0)

    return {
        "period": period.upper(),
        "periodLabel": period_label_id(period, ref_dt),
        "productFilterId": product_id,
        "productFilterName": filter_name,
        "generatedAtMillis": now_ms,
        "generatedAtText": format_datetime(now_ms),
        "openingStock": opening_stock,
        "totalIn": total_in,
        "totalOut": total_out,
        "netChange": net_change,
        "totalCurrentStock": total_current_stock,
        "rows": rows,
        "productSummaries": product_summaries,
    }


def build_stock_mutation_csv(summary: dict[str, Any], store_name: str) -> str:
    meta = [
        [f"LAPORAN MUTASI STOK - {store_name}"],
        ["Periode", summary["periodLabel"]],
        ["Filter Produk", summary["productFilterName"]],
        ["Stok Awal", summary["openingStock"]],
        ["Stok Masuk", summary["totalIn"]],
        ["Stok Keluar", summary["totalOut"]],
        ["Stok Akhir", summary["totalCurrentStock"]],
    ]
    rows = [
        [
            r["index"],
            r["dateTimeText"],
            r["invoiceNumber"],
            r["typeLabel"],
            r["productName"],
            r["unit"],
            r["qtyIn"],
            r["qtyOut"],
            r["runningStock"],
            r["contactName"],
        ]
        for r in summary["rows"]
    ]
    return _csv_string(
        ["No", "Tanggal", "No Nota", "Jenis Transaksi", "Nama Produk", "Satuan", "Masuk", "Keluar", "Saldo Stok", "Kontak"],
        rows,
        meta,
    )


def summarize_best_sellers(
    transactions: list[dict[str, Any]],
    period: str = "SEMUA",
    now_millis: int | None = None,
) -> list[dict[str, Any]]:
    now_ms = now_millis if now_millis is not None else int(datetime.now(timezone.utc).timestamp() * 1000)
    ref_dt = _dt_from_millis(now_ms)

    sales = [
        tx
        for tx in transactions
        if tx.get("txType") == "PENJUALAN" and matches_period(_to_int(tx.get("epochMillis"), now_ms), period, ref_dt)
    ]

    grouped: dict[str, dict[str, Any]] = {}
    tx_seen_per_product: dict[str, set[str]] = {}
    for tx in sales:
        tx_key = str(tx.get("id") or tx.get("invoiceNumber") or id(tx))
        for line in tx.get("items", []) or []:
            pid = str(line.get("productId", ""))
            pname = str(line.get("productName", "Produk"))
            key = pid or pname.strip().lower()
            qty = _to_int(line.get("quantity"), 0)
            unit_price = _to_float(line.get("unitPrice"))
            cost_price = _to_float(line.get("costPrice"))
            subtotal = _to_float(line.get("subtotal"), unit_price * qty)
            profit = (unit_price - cost_price) * qty

            entry = grouped.setdefault(
                key,
                {
                    "productId": pid,
                    "productName": pname,
                    "totalQuantity": 0,
                    "transactionCount": 0,
                    "totalRevenue": 0.0,
                    "estimatedProfit": 0.0,
                },
            )
            entry["totalQuantity"] += qty
            entry["totalRevenue"] += subtotal
            entry["estimatedProfit"] += profit
            seen = tx_seen_per_product.setdefault(key, set())
            if tx_key not in seen:
                seen.add(tx_key)
                entry["transactionCount"] += 1

    result = list(grouped.values())
    result.sort(key=lambda item: (-item["totalQuantity"], -item["transactionCount"], -item["totalRevenue"]))
    return result


def build_best_sellers_csv(items: list[dict[str, Any]], period: str, store_name: str) -> str:
    meta = [
        [f"LAPORAN PRODUK TERLARIS ({period.upper()}) - {store_name}"],
        ["Tanggal Cetak", format_datetime(int(datetime.now(timezone.utc).timestamp() * 1000))],
    ]
    rows = [
        [
            idx,
            item["productName"],
            item["transactionCount"],
            item["totalQuantity"],
            int(round(item["totalRevenue"])),
            int(round(item["estimatedProfit"])),
        ]
        for idx, item in enumerate(items, start=1)
    ]
    return _csv_string(["Peringkat", "Nama Produk", "Frekuensi Transaksi", "Total Terjual", "Total Omzet", "Estimasi Laba"], rows, meta)


def summarize_daily_sales(
    transactions: list[dict[str, Any]],
    date_str: str | None = None,
    now_millis: int | None = None,
) -> dict[str, Any]:
    now_ms = now_millis if now_millis is not None else int(datetime.now(timezone.utc).timestamp() * 1000)
    if date_str:
        try:
            ref_dt = datetime.strptime(date_str, "%Y-%m-%d")
        except ValueError:
            ref_dt = _dt_from_millis(now_ms)
    else:
        ref_dt = _dt_from_millis(now_ms)

    daily_sales = [
        tx
        for tx in transactions
        if tx.get("txType") == "PENJUALAN" and is_same_day(_to_int(tx.get("epochMillis"), now_ms), ref_dt)
    ]
    daily_sales.sort(key=lambda tx: _to_int(tx.get("epochMillis"), 0))

    total_sales = sum(_to_float(tx.get("totalAmount")) for tx in daily_sales)
    total_discount = sum(_to_float(tx.get("discountAmount")) for tx in daily_sales)
    total_tax = sum(_to_float(tx.get("taxAmount")) for tx in daily_sales)
    total_items = 0
    gross_profit = 0.0
    payment_breakdown: dict[str, dict[str, Any]] = {}

    notas: list[dict[str, Any]] = []
    for tx in daily_sales:
        method = str(tx.get("paymentMethod") or "TUNAI")
        amt = _to_float(tx.get("totalAmount"))
        pb = payment_breakdown.setdefault(method, {"method": method, "count": 0, "amount": 0.0})
        pb["count"] += 1
        pb["amount"] += amt

        items = tx.get("items", []) or []
        tx_qty = 0
        norm_items = []
        for line in items:
            q = _to_int(line.get("quantity"), 0)
            up = _to_float(line.get("unitPrice"))
            cp = _to_float(line.get("costPrice"))
            sub = _to_float(line.get("subtotal"), up * q)
            tx_qty += q
            gross_profit += (up - cp) * q
            norm_items.append(
                {
                    "productName": str(line.get("productName", "Produk")),
                    "quantity": q,
                    "unitPrice": up,
                    "subtotal": sub,
                }
            )
        total_items += tx_qty
        epoch = _to_int(tx.get("epochMillis"), now_ms)
        notas.append(
            {
                "invoiceNumber": str(tx.get("invoiceNumber") or "-"),
                "timeText": format_time_only(epoch),
                "dateTimeText": format_datetime(epoch),
                "contactName": str(tx.get("contactName") or "Umum"),
                "operatorName": str(tx.get("operatorName") or "Owner"),
                "paymentMethod": method,
                "itemCount": tx_qty,
                "totalAmount": amt,
                "items": norm_items,
            }
        )

    item_sales = summarize_best_sellers(daily_sales, period="SEMUA", now_millis=int(ref_dt.timestamp() * 1000))

    return {
        "dateIso": ref_dt.strftime("%Y-%m-%d"),
        "dateLabel": ref_dt.strftime("%d/%m/%Y"),
        "totalTransactions": len(daily_sales),
        "totalItems": total_items,
        "totalSales": total_sales,
        "totalDiscount": total_discount,
        "totalTax": total_tax,
        "estimatedGrossProfit": gross_profit - total_discount,
        "paymentBreakdown": list(payment_breakdown.values()),
        "notas": notas,
        "itemSales": item_sales,
    }


def build_daily_sales_csv(summary: dict[str, Any], store_name: str) -> str:
    meta = [
        [f"LAPORAN PENJUALAN HARIAN - {store_name}"],
        ["Tanggal", summary["dateLabel"]],
        ["Omzet Penjualan", int(round(summary["totalSales"]))],
        ["Jumlah Transaksi", summary["totalTransactions"]],
        ["Estimasi Laba Kotor", int(round(summary["estimatedGrossProfit"]))],
    ]
    rows = [
        [
            n["invoiceNumber"],
            n["timeText"],
            n["contactName"],
            n["operatorName"],
            n["paymentMethod"],
            n["itemCount"],
            int(round(n["totalAmount"])),
        ]
        for n in summary["notas"]
    ]
    return _csv_string(["No Nota", "Waktu", "Pelanggan", "Kasir", "Metode", "Item", "Total"], rows, meta)


def summarize_general_report(
    product_txs: list[dict[str, Any]],
    financial_txs: list[dict[str, Any]],
    period: str = "HARIAN",
    now_millis: int | None = None,
) -> dict[str, Any]:
    now_ms = now_millis if now_millis is not None else int(datetime.now(timezone.utc).timestamp() * 1000)
    ref_dt = _dt_from_millis(now_ms)

    f_prod = [t for t in product_txs if matches_period(_to_int(t.get("epochMillis"), now_ms), period, ref_dt)]
    f_fin = [t for t in financial_txs if matches_period(_to_int(t.get("epochMillis"), now_ms), period, ref_dt)]

    total_sales = sum(_to_float(t.get("totalAmount")) for t in f_prod if t.get("txType") == "PENJUALAN")
    total_sales_return = sum(_to_float(t.get("totalAmount")) for t in f_prod if t.get("txType") == "RETUR_PENJUALAN")
    total_purchase = sum(_to_float(t.get("totalAmount")) for t in f_prod if t.get("txType") == "PEMBELIAN")
    total_purchase_return = sum(_to_float(t.get("totalAmount")) for t in f_prod if t.get("txType") == "RETUR_PEMBELIAN")
    total_other_income = sum(_to_float(t.get("amount")) for t in f_fin if t.get("txType") == "PEMASUKAN_LAIN")
    total_expenses = sum(_to_float(t.get("amount")) for t in f_fin if t.get("txType") != "PEMASUKAN_LAIN")
    net_profit_estimate = (total_sales - total_sales_return + total_other_income) - (total_purchase + total_expenses)

    recent_prod = sorted(f_prod, key=lambda t: _to_int(t.get("epochMillis"), 0), reverse=True)
    tx_rows = [
        {
            "invoiceNumber": str(t.get("invoiceNumber") or "-"),
            "dateTimeText": format_datetime(_to_int(t.get("epochMillis"), now_ms)),
            "txType": tx_type_label(t),
            "contactName": str(t.get("contactName") or "Umum"),
            "paymentMethod": str(t.get("paymentMethod") or "TUNAI"),
            "totalAmount": _to_float(t.get("totalAmount")),
        }
        for t in recent_prod
    ]

    return {
        "period": period.upper(),
        "periodLabel": period_label_id(period, ref_dt),
        "salesCount": sum(1 for t in f_prod if t.get("txType") == "PENJUALAN"),
        "totalSales": total_sales,
        "totalSalesReturn": total_sales_return,
        "totalPurchase": total_purchase,
        "totalPurchaseReturn": total_purchase_return,
        "totalOtherIncome": total_other_income,
        "totalExpenses": total_expenses,
        "netProfitEstimate": net_profit_estimate,
        "transactions": tx_rows,
    }


def build_general_report_csv(summary: dict[str, Any], store_name: str) -> str:
    meta = [
        [f"LAPORAN {summary['period']} - {store_name}"],
        ["Periode", summary["periodLabel"]],
        ["Penjualan", int(round(summary["totalSales"]))],
        ["Retur Penjualan", int(round(summary["totalSalesReturn"]))],
        ["Pembelian Stok", int(round(summary["totalPurchase"]))],
        ["Pemasukan Lain", int(round(summary["totalOtherIncome"]))],
        ["Pengeluaran", int(round(summary["totalExpenses"]))],
        ["Arus Bersih", int(round(summary["netProfitEstimate"]))],
    ]
    rows = [
        [r["invoiceNumber"], r["dateTimeText"], r["txType"], r["contactName"], r["paymentMethod"], int(round(r["totalAmount"]))]
        for r in summary["transactions"]
    ]
    return _csv_string(["No Nota", "Waktu", "Tipe", "Kontak", "Metode", "Total"], rows, meta)


def summarize_balance_report(cashboxes: list[dict[str, Any]], debts: list[dict[str, Any]]) -> dict[str, Any]:
    total_cash = sum(_to_float(b.get("balance")) for b in cashboxes)
    debt_items = []
    total_piutang = 0.0
    total_hutang = 0.0
    for d in debts:
        tot = _to_float(d.get("totalAmount"))
        paid = _to_float(d.get("paidAmount"))
        rem = max(tot - paid, 0.0)
        kind = str(d.get("kind") or "PIUTANG")
        if kind == "PIUTANG":
            total_piutang += rem
        elif kind == "HUTANG":
            total_hutang += rem
        debt_items.append(
            {
                "kind": kind,
                "contactName": str(d.get("contactName") or "-"),
                "referenceInvoice": str(d.get("referenceInvoice") or "-"),
                "status": str(d.get("status") or "BELUM_LUNAS"),
                "dueDateText": str(d.get("dueDateText") or "-"),
                "totalAmount": tot,
                "paidAmount": paid,
                "remainingAmount": rem,
            }
        )

    box_rows = [
        {
            "id": str(b.get("id", "")),
            "name": str(b.get("name") or "Cashbox"),
            "boxType": str(b.get("boxType") or "TUNAI"),
            "balance": _to_float(b.get("balance")),
            "defaultBox": bool(b.get("defaultBox", False)),
        }
        for b in cashboxes
    ]
    return {
        "totalCashSaldo": total_cash,
        "totalPiutang": total_piutang,
        "totalHutang": total_hutang,
        "netPosition": total_cash + total_piutang - total_hutang,
        "cashboxes": box_rows,
        "debts": debt_items,
    }


def build_balance_report_csv(summary: dict[str, Any], store_name: str) -> str:
    meta = [
        [f"LAPORAN SALDO - {store_name}"],
        ["Total Saldo Kas", int(round(summary["totalCashSaldo"]))],
        ["Total Piutang", int(round(summary["totalPiutang"]))],
        ["Total Hutang", int(round(summary["totalHutang"]))],
        ["Posisi Bersih", int(round(summary["netPosition"]))],
    ]
    rows = [[b["name"], b["boxType"], int(round(b["balance"]))] for b in summary["cashboxes"]]
    return _csv_string(["Nama Cashbox", "Tipe", "Saldo"], rows, meta)


def normalize_backup_json(payload: dict[str, Any]) -> dict[str, Any]:
    """Converts a KasirKu Android exported backup JSON into the internal report dataset structure."""
    products = []
    for idx, p in enumerate(payload.get("products", []) or [], start=1):
        products.append(
            {
                "id": p.get("id") or f"prod_{idx}",
                "name": p.get("name", "Produk"),
                "sku": p.get("sku", ""),
                "barcode": p.get("barcode", ""),
                "categoryName": p.get("categoryName", "Umum"),
                "buyPrice": _to_float(p.get("buyPrice")),
                "sellPrice": _to_float(p.get("sellPrice")),
                "stock": _to_int(p.get("stock")),
                "unit": p.get("unit", "Pcs"),
                "active": bool(p.get("active", True)),
            }
        )
    cashboxes = []
    for idx, b in enumerate(payload.get("cashboxes", []) or [], start=1):
        cashboxes.append(
            {
                "id": b.get("id") or f"box_{idx}",
                "name": b.get("name", "Cashbox"),
                "boxType": b.get("boxType", "TUNAI"),
                "balance": _to_float(b.get("balance")),
                "defaultBox": bool(b.get("defaultBox", False)),
            }
        )
    return {
        "storeProfile": payload.get("storeProfile") or {"storeName": "Toko KasirKu"},
        "products": products,
        "categories": payload.get("categories", []) or [],
        "cashboxes": cashboxes,
        "cashFlows": payload.get("cashFlows", []) or [],
        "productTransactions": payload.get("productTransactions", []) or [],
        "financialTransactions": payload.get("financialTransactions", []) or [],
        "debts": payload.get("debts", []) or [],
    }
