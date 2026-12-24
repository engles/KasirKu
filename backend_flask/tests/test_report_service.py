import os
import sys
import tempfile
import unittest
from datetime import datetime
from pathlib import Path

BACKEND_ROOT = Path(__file__).resolve().parents[1]
REPO_ROOT = BACKEND_ROOT.parent
if str(BACKEND_ROOT) not in sys.path:
    sys.path.insert(0, str(BACKEND_ROOT))

from kasirku_reports.env_and_session import (  # noqa: E402
    FileSessionStore,
    load_dotenv_file,
    resolve_secret_key,
)
from kasirku_reports.firestore_client import (  # noqa: E402
    decode_firestore_document,
    decode_firestore_value,
    load_firebase_config,
)
from kasirku_reports.report_service import (  # noqa: E402
    RETURN_KIND_BARANG,
    RETURN_KIND_UANG,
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


def _millis(year: int, month: int, day: int, hour: int = 10, minute: int = 0) -> int:
    return int(datetime(year, month, day, hour, minute).timestamp() * 1000)


class KasirKuBackendTests(unittest.TestCase):
    def setUp(self) -> None:
        self.now_ms = _millis(2026, 5, 18, 15, 0)
        self.products = [
            {"id": "p1", "name": "Kopi Arabika", "unit": "Pcs", "stock": 14},
            {"id": "p2", "name": "Gula Aren", "unit": "Botol", "stock": 5},
        ]
        self.cashboxes = [
            {"id": "c1", "name": "Kas Laci", "boxType": "TUNAI", "balance": 750000.0, "defaultBox": True},
            {"id": "c2", "name": "QRIS", "boxType": "E_WALLET", "balance": 250000.0, "defaultBox": False},
        ]
        self.cash_flows = [
            {
                "id": "cf1",
                "cashboxId": "c1",
                "cashboxName": "Kas Laci",
                "flowType": "IN",
                "amount": 300000.0,
                "category": "Penjualan",
                "note": "INV-001",
                "referenceId": "INV-001",
                "epochMillis": _millis(2026, 5, 18, 9, 0),
            },
            {
                "id": "cf2",
                "cashboxId": "c1",
                "cashboxName": "Kas Laci",
                "flowType": "OUT",
                "amount": 50000.0,
                "category": "Listrik",
                "note": "Token PLN",
                "referenceId": "EXP-001",
                "epochMillis": _millis(2026, 5, 18, 11, 0),
            },
        ]
        self.product_txs = [
            {
                "id": "tx1",
                "invoiceNumber": "BELI-001",
                "txType": "PEMBELIAN",
                "contactName": "Supplier Kopi",
                "paymentMethod": "TUNAI",
                "totalAmount": 200000.0,
                "discountAmount": 0.0,
                "taxAmount": 0.0,
                "epochMillis": _millis(2026, 5, 18, 8, 0),
                "items": [
                    {
                        "productId": "p1",
                        "productName": "Kopi Arabika",
                        "quantity": 10,
                        "unitPrice": 20000.0,
                        "costPrice": 20000.0,
                        "subtotal": 200000.0,
                    }
                ],
            },
            {
                "id": "tx2",
                "invoiceNumber": "INV-001",
                "txType": "PENJUALAN",
                "contactName": "Budi",
                "operatorName": "Kasir 1",
                "paymentMethod": "TUNAI",
                "totalAmount": 120000.0,
                "discountAmount": 0.0,
                "taxAmount": 0.0,
                "epochMillis": _millis(2026, 5, 18, 9, 30),
                "items": [
                    {
                        "productId": "p1",
                        "productName": "Kopi Arabika",
                        "quantity": 4,
                        "unitPrice": 30000.0,
                        "costPrice": 20000.0,
                        "subtotal": 120000.0,
                    }
                ],
            },
            {
                "id": "tx3",
                "invoiceNumber": "RET-001",
                "txType": "RETUR_PENJUALAN",
                "priceTierName": RETURN_KIND_BARANG,
                "contactName": "Budi",
                "paymentMethod": "TUNAI",
                "totalAmount": 30000.0,
                "epochMillis": _millis(2026, 5, 18, 10, 0),
                "items": [
                    {
                        "productId": "p1",
                        "productName": "Kopi Arabika",
                        "quantity": 1,
                        "unitPrice": 30000.0,
                        "costPrice": 20000.0,
                        "subtotal": 30000.0,
                    }
                ],
            },
            {
                "id": "tx4",
                "invoiceNumber": "RET-002",
                "txType": "RETUR_PENJUALAN",
                "priceTierName": RETURN_KIND_UANG,
                "contactName": "Ani",
                "paymentMethod": "TUNAI",
                "totalAmount": 25000.0,
                "epochMillis": _millis(2026, 5, 18, 12, 0),
                "items": [
                    {
                        "productId": "p2",
                        "productName": "Gula Aren",
                        "quantity": 1,
                        "unitPrice": 25000.0,
                        "costPrice": 15000.0,
                        "subtotal": 25000.0,
                    }
                ],
            },
        ]
        self.financial_txs = [
            {"id": "f1", "txType": "PEMASUKAN_LAIN", "amount": 40000.0, "epochMillis": _millis(2026, 5, 18, 10, 15)},
            {"id": "f2", "txType": "PENGELUARAN", "amount": 50000.0, "epochMillis": _millis(2026, 5, 18, 11, 0)},
        ]
        self.debts = [
            {
                "kind": "PIUTANG",
                "contactName": "Toko Maju",
                "referenceInvoice": "INV-002",
                "status": "BELUM_LUNAS",
                "dueDateText": "25/05/2026",
                "totalAmount": 100000.0,
                "paidAmount": 25000.0,
            },
            {
                "kind": "HUTANG",
                "contactName": "PT Supplier",
                "referenceInvoice": "BELI-002",
                "status": "BELUM_LUNAS",
                "dueDateText": "30/05/2026",
                "totalAmount": 200000.0,
                "paidAmount": 50000.0,
            },
        ]

    def test_load_firebase_config_from_repo(self) -> None:
        cfg = load_firebase_config(REPO_ROOT)
        self.assertTrue(cfg.project_id)
        self.assertTrue(cfg.database_id)
        self.assertTrue(cfg.web_api_key)

    def test_decode_firestore_document(self) -> None:
        raw_doc = {
            "name": "projects/p/databases/d/documents/users/u1/products/prod_1",
            "fields": {
                "name": {"stringValue": "Teh Tarik"},
                "stock": {"integerValue": "12"},
                "sellPrice": {"doubleValue": 15000.0},
                "active": {"booleanValue": True},
                "tags": {"arrayValue": {"values": [{"stringValue": "minuman"}]}},
                "meta": {"mapValue": {"fields": {"unit": {"stringValue": "Cup"}}}},
            },
        }
        decoded = decode_firestore_document(raw_doc)
        self.assertEqual(decoded["id"], "prod_1")
        self.assertEqual(decoded["name"], "Teh Tarik")
        self.assertEqual(decoded["stock"], 12)
        self.assertEqual(decoded["sellPrice"], 15000.0)
        self.assertTrue(decoded["active"])
        self.assertEqual(decoded["tags"], ["minuman"])
        self.assertEqual(decoded["meta"], {"unit": "Cup"})
        self.assertIsNone(decode_firestore_value({"nullValue": None}))

    def test_cash_flow_summary_and_csv(self) -> None:
        summary = summarize_cash_flow(
            flows=self.cash_flows,
            cashboxes=self.cashboxes,
            period="HARIAN",
            cashbox_id="c1",
            now_millis=self.now_ms,
        )
        self.assertEqual(summary["totalDebit"], 300000.0)
        self.assertEqual(summary["totalCredit"], 50000.0)
        self.assertEqual(summary["netChange"], 250000.0)
        self.assertEqual(summary["openingBalance"], 500000.0)
        self.assertEqual(summary["closingBalance"], 750000.0)
        self.assertEqual(len(summary["rows"]), 2)
        self.assertEqual(summary["rows"][0]["runningBalance"], 800000.0)
        self.assertEqual(summary["rows"][1]["runningBalance"], 750000.0)

        csv_text = build_cash_flow_csv(summary, "Toko Uji")
        self.assertIn("LAPORAN ARUS KAS - Toko Uji", csv_text)
        self.assertIn("INV-001", csv_text)

    def test_stock_mutation_summary_including_goods_vs_cash_return(self) -> None:
        summary = summarize_stock_mutations(
            transactions=self.product_txs,
            products=self.products,
            period="HARIAN",
            product_id="ALL",
            now_millis=self.now_ms,
        )
        # Pembelian +10, Penjualan -4, Retur Jual Barang -1, Retur Jual Uang +1 => in=11, out=5, net=+6
        self.assertEqual(summary["totalIn"], 11)
        self.assertEqual(summary["totalOut"], 5)
        self.assertEqual(summary["netChange"], 6)
        self.assertEqual(summary["totalCurrentStock"], 19)
        self.assertEqual(summary["openingStock"], 13)
        self.assertEqual(len(summary["rows"]), 4)
        self.assertEqual(summary["rows"][2]["typeLabel"], "Retur Jual (Barang)")
        self.assertEqual(summary["rows"][2]["qtyOut"], 1)
        self.assertEqual(summary["rows"][3]["typeLabel"], "Retur Jual (Uang)")
        self.assertEqual(summary["rows"][3]["qtyIn"], 1)

        csv_text = build_stock_mutation_csv(summary, "Toko Uji")
        self.assertIn("LAPORAN MUTASI STOK - Toko Uji", csv_text)
        self.assertIn("Retur Jual (Barang)", csv_text)

    def test_daily_sales_and_best_sellers(self) -> None:
        daily = summarize_daily_sales(self.product_txs, date_str="2026-05-18", now_millis=self.now_ms)
        self.assertEqual(daily["totalTransactions"], 1)
        self.assertEqual(daily["totalSales"], 120000.0)
        self.assertEqual(daily["estimatedGrossProfit"], 40000.0)
        self.assertEqual(len(daily["notas"]), 1)
        self.assertEqual(len(daily["notas"][0]["items"]), 1)

        best = summarize_best_sellers(self.product_txs, period="SEMUA", now_millis=self.now_ms)
        self.assertEqual(len(best), 1)
        self.assertEqual(best[0]["productName"], "Kopi Arabika")
        self.assertEqual(best[0]["totalQuantity"], 4)

        self.assertIn("LAPORAN PENJUALAN HARIAN", build_daily_sales_csv(daily, "Toko Uji"))
        self.assertIn("LAPORAN PRODUK TERLARIS", build_best_sellers_csv(best, "SEMUA", "Toko Uji"))

    def test_general_and_balance_reports_and_backup_normalization(self) -> None:
        general = summarize_general_report(
            product_txs=self.product_txs,
            financial_txs=self.financial_txs,
            period="HARIAN",
            now_millis=self.now_ms,
        )
        self.assertEqual(general["totalSales"], 120000.0)
        self.assertEqual(general["totalSalesReturn"], 55000.0)
        self.assertEqual(general["totalPurchase"], 200000.0)
        self.assertEqual(general["totalOtherIncome"], 40000.0)
        self.assertEqual(general["totalExpenses"], 50000.0)
        self.assertIn("LAPORAN HARIAN - Toko Uji", build_general_report_csv(general, "Toko Uji"))

        balance = summarize_balance_report(self.cashboxes, self.debts)
        self.assertEqual(balance["totalCashSaldo"], 1000000.0)
        self.assertEqual(balance["totalPiutang"], 75000.0)
        self.assertEqual(balance["totalHutang"], 150000.0)
        self.assertEqual(balance["netPosition"], 925000.0)
        self.assertIn("LAPORAN SALDO - Toko Uji", build_balance_report_csv(balance, "Toko Uji"))

        normalized = normalize_backup_json(
            {
                "storeProfile": {"storeName": "Warung Berkah"},
                "products": [{"name": "Air Mineral", "stock": 24, "sellPrice": 4000}],
                "cashboxes": [{"name": "Kas", "balance": 100000}],
            }
        )
        self.assertEqual(normalized["storeProfile"]["storeName"], "Warung Berkah")
        self.assertEqual(normalized["products"][0]["id"], "prod_1")
        self.assertEqual(normalized["cashboxes"][0]["id"], "box_1")

    def test_dotenv_loader_secret_key_and_file_session_store(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            tmp_dir = Path(tmp)
            env_file = tmp_dir / ".env"
            env_file.write_text(
                '# comment\nKASIRKU_TEST_VAR="hello_pa"\nexport KASIRKU_TEST_QUOTED=\'world\'\n',
                encoding="utf-8",
            )
            os.environ.pop("KASIRKU_TEST_VAR", None)
            os.environ.pop("KASIRKU_TEST_QUOTED", None)
            load_dotenv_file(env_file)
            self.assertEqual(os.environ.get("KASIRKU_TEST_VAR"), "hello_pa")
            self.assertEqual(os.environ.get("KASIRKU_TEST_QUOTED"), "world")
            os.environ.pop("KASIRKU_TEST_VAR", None)
            os.environ.pop("KASIRKU_TEST_QUOTED", None)

            prev_secret = os.environ.pop("FLASK_SECRET_KEY", None)
            try:
                k1 = resolve_secret_key(tmp_dir)
                k2 = resolve_secret_key(tmp_dir)
                self.assertEqual(k1, k2)
                self.assertGreaterEqual(len(k1), 32)
            finally:
                if prev_secret is not None:
                    os.environ["FLASK_SECRET_KEY"] = prev_secret

            store = FileSessionStore(store_dir=tmp_dir / "sessions")
            sid = "valid_session_id_1234567890"
            store.save(sid, {"authMode": "backup", "uid": "u1"})
            loaded = store.get(sid)
            self.assertIsNotNone(loaded)
            self.assertEqual(loaded["uid"], "u1")
            self.assertIsNone(store.get("../escape_attempt_12345"))
            store.delete(sid)
            self.assertIsNone(store.get(sid))


if __name__ == "__main__":
    unittest.main()

