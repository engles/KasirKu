package com.example

import android.content.Context
import android.graphics.BitmapFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.AppMenuCatalog
import com.example.data.model.CashFlow
import com.example.data.model.Cashbox
import com.example.data.model.Operator
import com.example.data.model.Product
import com.example.data.model.ProductTransaction
import com.example.data.model.StoreProfile
import com.example.data.model.TransactionLineItem
import com.example.util.CashFlowPdfHelper
import com.example.util.DailySalesPdfHelper
import com.example.util.DeviceInfoHelper
import com.example.util.PinSecurityHelper
import com.example.util.ReceiptSharePrinterHelper
import com.example.util.SalesReturnHelper
import com.example.util.StockMutationPdfHelper
import com.example.util.StockValidationHelper
import com.example.util.formatPrintTimestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PosFeaturesRobolectricTest {

    @Test
    fun `role hidden menus filter independently and protect owner settings`() {
        val store = StoreProfile(
            roleHiddenMenus = mapOf(
                "OWNER" to listOf(AppMenuCatalog.KEY_PENGATURAN, "HUTANG"),
                "KASIR" to listOf("PEMBELIAN", AppMenuCatalog.KEY_PENGATURAN),
                "GUDANG" to listOf("PENJUALAN", "KAS")
            )
        )

        val ownerHidden = store.hiddenMenusForRole("OWNER")
        assertFalse(AppMenuCatalog.KEY_PENGATURAN in ownerHidden)
        assertTrue("HUTANG" in ownerHidden)

        val kasirHidden = store.hiddenMenusForRole("KASIR")
        assertTrue("PEMBELIAN" in kasirHidden)
        assertTrue(AppMenuCatalog.KEY_PENGATURAN in kasirHidden)

        val gudangHidden = store.hiddenMenusForRole("GUDANG")
        assertTrue("PENJUALAN" in gudangHidden)
        assertFalse("PEMBELIAN" in gudangHidden)
    }

    @Test
    fun `queue number hidden in Kasir Cepat mode and shown in Resto Antrian mode`() {
        val tx = ProductTransaction(
            invoiceNumber = "INV-1001",
            queueNumber = "A-007",
            totalAmount = 25000.0,
            paidAmount = 30000.0,
            changeAmount = 5000.0,
            items = listOf(
                TransactionLineItem(
                    productName = "Nasi Goreng",
                    unitPrice = 25000.0,
                    quantity = 1,
                    subtotal = 25000.0
                )
            )
        )

        val kasirCepat = StoreProfile(posMode = "RETAIL", queueEnabled = true)
        assertFalse(ReceiptSharePrinterHelper.shouldShowQueueNumber(tx, kasirCepat))
        val textKasirCepat = ReceiptSharePrinterHelper.buildReceiptText(tx, kasirCepat)
        assertFalse(textKasirCepat.contains("Antrian"))

        val restoAntrian = StoreProfile(posMode = "RESTO_ANTRIAN", queueEnabled = true)
        assertTrue(ReceiptSharePrinterHelper.shouldShowQueueNumber(tx, restoAntrian))
        val textResto = ReceiptSharePrinterHelper.buildReceiptText(tx, restoAntrian)
        assertTrue(textResto.contains("Antrian  : A-007"))
    }

    @Test
    fun `receipt generates non-empty png image file`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tx = ProductTransaction(
            invoiceNumber = "INV-IMG-01",
            queueNumber = "B-012",
            totalAmount = 18000.0,
            paidAmount = 20000.0,
            changeAmount = 2000.0,
            items = listOf(
                TransactionLineItem(
                    productName = "Kopi Susu Gula Aren",
                    unitPrice = 18000.0,
                    quantity = 1,
                    subtotal = 18000.0
                )
            )
        )
        val store = StoreProfile(storeName = "KasirKu Bistro", posMode = "RESTO_ANTRIAN")

        val imgFile = ReceiptSharePrinterHelper.generateReceiptImageFile(context, tx, store)
        assertTrue(imgFile.exists())
        assertTrue(imgFile.length() > 100L)
        assertTrue(imgFile.name.endsWith(".png"))
    }

    @Test
    fun `shared receipt layout includes queue block height only in Resto Antrian mode`() {
        val tx = ProductTransaction(
            invoiceNumber = "INV-PDF-01",
            queueNumber = "B-012",
            totalAmount = 18000.0,
            paidAmount = 20000.0,
            changeAmount = 2000.0,
            items = listOf(
                TransactionLineItem(
                    productName = "Kopi Susu Gula Aren",
                    unitPrice = 18000.0,
                    quantity = 1,
                    subtotal = 18000.0
                )
            )
        )
        val kasirCepat = StoreProfile(storeName = "KasirKu Bistro", posMode = "RETAIL")
        val restoAntrian = StoreProfile(storeName = "KasirKu Bistro", posMode = "RESTO_ANTRIAN")

        val hKasirCepat = ReceiptSharePrinterHelper.measureReceiptHeight(tx, kasirCepat)
        val hResto = ReceiptSharePrinterHelper.measureReceiptHeight(tx, restoAntrian)
        assertTrue(hKasirCepat > 200f)
        assertTrue(hResto > hKasirCepat)
    }

    @Test
    fun `device info collects device type and android os`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val deviceId = DeviceInfoHelper.getOrCreateDeviceId(context)
        assertTrue(deviceId.startsWith("dev_"))
        assertEquals(deviceId, DeviceInfoHelper.getOrCreateDeviceId(context))

        val info = DeviceInfoHelper.collectDeviceInfo(context)
        assertTrue(info.deviceType in listOf("Handphone", "Tablet"))
        assertEquals("Android", info.osName)
        assertTrue(info.osVersion.startsWith("Android"))
        assertTrue(info.sdkInt >= 1L)
    }

    @Test
    fun `receipt image and pdf dimensions match 58mm and 80mm printer settings`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tx = ProductTransaction(
            invoiceNumber = "INV-PAPER-01",
            totalAmount = 25000.0,
            paidAmount = 25000.0,
            items = listOf(
                TransactionLineItem(
                    productName = "Es Teh Manis Jumbo",
                    unitPrice = 25000.0,
                    quantity = 1,
                    subtotal = 25000.0
                )
            )
        )
        val store58 = StoreProfile(storeName = "KasirKu 58", printerPaperMm = 58L)
        val store80 = StoreProfile(storeName = "KasirKu 80", printerPaperMm = 80L)

        assertEquals(384, ReceiptSharePrinterHelper.paperWidthPx(store58))
        assertEquals(576, ReceiptSharePrinterHelper.paperWidthPx(store80))

        val img58 = ReceiptSharePrinterHelper.generateReceiptImageFile(context, tx, store58)
        val img80 = ReceiptSharePrinterHelper.generateReceiptImageFile(context, tx, store80)
        val bmp58 = BitmapFactory.decodeFile(img58.absolutePath)
        val bmp80 = BitmapFactory.decodeFile(img80.absolutePath)
        assertNotNull(bmp58)
        assertNotNull(bmp80)
        assertEquals(768, bmp58.width)
        assertEquals(1152, bmp80.width)
    }

    @Test
    fun `zero stock products are blocked on sales and purchase returns but allowed on restock`() {
        val emptyProd = Product(id = "p0", name = "Air Mineral", stock = 0L, active = true)
        val limitedProd = Product(id = "p2", name = "Roti Bakar", stock = 2L, active = true)

        assertNotNull(StockValidationHelper.canAddProductToSale(emptyProd, 0L))
        assertNull(StockValidationHelper.canAddProductToSale(limitedProd, 0L))
        assertNull(StockValidationHelper.canAddProductToSale(limitedProd, 1L))
        assertNotNull(StockValidationHelper.canAddProductToSale(limitedProd, 2L))

        val emptyLine = listOf(
            TransactionLineItem(productId = "p0", productName = "Air Mineral", quantity = 1L, unitPrice = 5000.0, subtotal = 5000.0)
        )
        val exceedLine = listOf(
            TransactionLineItem(productId = "p2", productName = "Roti Bakar", quantity = 3L, unitPrice = 10000.0, subtotal = 30000.0)
        )
        val products = listOf(emptyProd, limitedProd)

        assertNotNull(StockValidationHelper.validateOutgoingItems("PENJUALAN", emptyLine, products))
        assertNotNull(StockValidationHelper.validateOutgoingItems("RETUR_PEMBELIAN", emptyLine, products))
        assertNotNull(StockValidationHelper.validateOutgoingItems("PENJUALAN", exceedLine, products))

        assertNull(StockValidationHelper.validateOutgoingItems("PEMBELIAN", emptyLine, products))
        assertNull(StockValidationHelper.validateOutgoingItems("RETUR_PENJUALAN", emptyLine, products))
    }

    @Test
    fun `pin security follows active user pin and falls back to store pin when blank`() {
        val owner = Operator(id = "op1", name = "Owner", role = "OWNER", pinCode = "1111", active = true)
        val kasir = Operator(id = "op2", name = "Kasir A", role = "KASIR", pinCode = "2222", active = true)
        val gudangNoPin = Operator(id = "op3", name = "Gudang", role = "GUDANG", pinCode = "", active = true)
        val store = StoreProfile(pinEnabled = true, pinHash = "9999")

        assertTrue(PinSecurityHelper.shouldLockApp(store, listOf(owner, kasir), isUnlocked = false))
        assertFalse(PinSecurityHelper.shouldLockApp(store, listOf(owner, kasir), isUnlocked = true))

        assertEquals("1111", PinSecurityHelper.effectivePinForOperator(owner, store))
        assertEquals("2222", PinSecurityHelper.effectivePinForOperator(kasir, store))
        assertEquals("9999", PinSecurityHelper.effectivePinForOperator(gudangNoPin, store))

        assertTrue(PinSecurityHelper.verifyPin("2222", kasir, store))
        assertFalse(PinSecurityHelper.verifyPin("1111", kasir, store))
        assertTrue(PinSecurityHelper.verifyPin("9999", gudangNoPin, store))

        val storeNoFallback = StoreProfile(pinEnabled = true, pinHash = "")
        assertTrue(PinSecurityHelper.shouldLockApp(storeNoFallback, listOf(kasir), isUnlocked = false))
        assertEquals("", PinSecurityHelper.effectivePinForOperator(gudangNoPin, storeNoFallback))
    }

    @Test
    fun `daily sales summary filters date and renders A4 preview bitmaps`() {
        val now = System.currentTimeMillis()
        val yesterday = now - 2 * 86_400_000L

        val todaySale1 = ProductTransaction(
            invoiceNumber = "INV-H1",
            txType = "PENJUALAN",
            paymentMethod = "TUNAI",
            subtotal = 50000.0,
            totalAmount = 50000.0,
            epochMillis = now,
            items = listOf(
                TransactionLineItem(
                    productName = "Kopi Susu",
                    unitPrice = 25000.0,
                    costPrice = 12000.0,
                    quantity = 2L,
                    subtotal = 50000.0
                )
            )
        )
        val todaySale2 = ProductTransaction(
            invoiceNumber = "INV-H2",
            txType = "PENJUALAN",
            paymentMethod = "QRIS",
            subtotal = 30000.0,
            discountAmount = 5000.0,
            totalAmount = 25000.0,
            epochMillis = now + 1000L,
            items = listOf(
                TransactionLineItem(
                    productName = "Nasi Goreng",
                    unitPrice = 30000.0,
                    costPrice = 15000.0,
                    quantity = 1L,
                    subtotal = 30000.0
                )
            )
        )
        val todayPurchase = ProductTransaction(
            invoiceNumber = "PO-H1",
            txType = "PEMBELIAN",
            totalAmount = 100000.0,
            epochMillis = now
        )
        val oldSale = ProductTransaction(
            invoiceNumber = "INV-OLD",
            txType = "PENJUALAN",
            totalAmount = 99000.0,
            epochMillis = yesterday
        )

        val summary = DailySalesPdfHelper.summarizeDailySales(
            listOf(todaySale1, todaySale2, todayPurchase, oldSale),
            now
        )

        assertEquals(2, summary.totalTransactions)
        assertEquals(3L, summary.totalItems)
        assertEquals(75000.0, summary.totalSales, 0.01)
        assertEquals(36000.0, summary.estimatedGrossProfit, 0.01)
        assertEquals(1, summary.paymentBreakdown["TUNAI"]?.first)
        assertEquals(1, summary.paymentBreakdown["QRIS"]?.first)
        assertEquals(2, summary.itemSales.size)
        assertEquals("Kopi Susu", summary.itemSales[0].productName)
        assertEquals(2L, summary.itemSales[0].totalQuantity)
        assertEquals(1, summary.itemSales[0].transactionCount)
        assertEquals("Nasi Goreng", summary.itemSales[1].productName)

        val store = StoreProfile(storeName = "KasirKu A4")
        val bitmaps = DailySalesPdfHelper.renderDailySalesA4PreviewBitmaps(summary, store, scale = 1.0f)
        assertEquals(1, bitmaps.size)
        assertEquals(DailySalesPdfHelper.A4_WIDTH_PT, bitmaps.first().width)
        assertEquals(DailySalesPdfHelper.A4_HEIGHT_PT, bitmaps.first().height)

        val manySales = (1..25).map { idx ->
            todaySale1.copy(invoiceNumber = "INV-$idx", epochMillis = now + idx * 100L)
        }
        val multiSummary = DailySalesPdfHelper.summarizeDailySales(manySales, now)
        val multiBitmaps = DailySalesPdfHelper.renderDailySalesA4PreviewBitmaps(multiSummary, store, scale = 1.0f)
        assertEquals(2, multiBitmaps.size)

        val manyDistinctItemsSale = ProductTransaction(
            invoiceNumber = "INV-ITEMS",
            txType = "PENJUALAN",
            paymentMethod = "TUNAI",
            totalAmount = 300000.0,
            epochMillis = now,
            items = (1..25).map { idx ->
                TransactionLineItem(
                    productId = "item_$idx",
                    productName = "Produk Harian $idx",
                    unitPrice = 10000.0,
                    costPrice = 6000.0,
                    quantity = idx.toLong(),
                    subtotal = 10000.0 * idx
                )
            }
        )
        val itemOverflowSummary = DailySalesPdfHelper.summarizeDailySales(listOf(manyDistinctItemsSale), now)
        assertEquals(25, itemOverflowSummary.itemSales.size)
        assertEquals("Produk Harian 25", itemOverflowSummary.itemSales.first().productName)
        val itemOverflowBitmaps = DailySalesPdfHelper.renderDailySalesA4PreviewBitmaps(itemOverflowSummary, store, scale = 1.0f)
        assertEquals(2, itemOverflowBitmaps.size)

        val tenNotasFiveItems = (1..10).map { nIdx ->
            ProductTransaction(
                invoiceNumber = "INV-DETAIL-$nIdx",
                txType = "PENJUALAN",
                paymentMethod = "TUNAI",
                totalAmount = 50000.0,
                epochMillis = now + nIdx * 100L,
                items = (1..5).map { iIdx ->
                    TransactionLineItem(
                        productId = "p_${nIdx}_$iIdx",
                        productName = "Barang Nota $nIdx-$iIdx",
                        unitPrice = 10000.0,
                        quantity = 1L,
                        subtotal = 10000.0
                    )
                }
            )
        }
        val detailSummary = DailySalesPdfHelper.summarizeDailySales(tenNotasFiveItems, now)
        val detailBitmaps = DailySalesPdfHelper.renderDailySalesA4PreviewBitmaps(detailSummary, store, scale = 1.0f)
        assertTrue(detailBitmaps.size >= 2)
    }

    @Test
    fun `best selling products report ranks items by sold quantity and transaction frequency`() {
        val now = System.currentTimeMillis()
        val lastYear = now - 400L * 86_400_000L

        val tx1 = ProductTransaction(
            id = "tx1",
            invoiceNumber = "INV-1",
            txType = "PENJUALAN",
            epochMillis = now,
            items = listOf(
                TransactionLineItem(
                    productId = "p1",
                    productName = "Es Kopi Susu",
                    unitPrice = 18000.0,
                    costPrice = 8000.0,
                    quantity = 2L,
                    subtotal = 36000.0
                ),
                TransactionLineItem(
                    productId = "p2",
                    productName = "Roti Bakar",
                    unitPrice = 15000.0,
                    costPrice = 7000.0,
                    quantity = 1L,
                    subtotal = 15000.0
                )
            )
        )
        val tx2 = ProductTransaction(
            id = "tx2",
            invoiceNumber = "INV-2",
            txType = "PENJUALAN",
            epochMillis = now + 2000L,
            items = listOf(
                TransactionLineItem(
                    productId = "p1",
                    productName = "Es Kopi Susu",
                    unitPrice = 18000.0,
                    costPrice = 8000.0,
                    quantity = 3L,
                    subtotal = 54000.0
                )
            )
        )
        val tx3Old = ProductTransaction(
            id = "tx3",
            invoiceNumber = "INV-3",
            txType = "PENJUALAN",
            epochMillis = lastYear,
            items = listOf(
                TransactionLineItem(
                    productId = "p2",
                    productName = "Roti Bakar",
                    unitPrice = 15000.0,
                    costPrice = 7000.0,
                    quantity = 10L,
                    subtotal = 150000.0
                )
            )
        )
        val txPurchaseIgnored = ProductTransaction(
            id = "po1",
            invoiceNumber = "PO-1",
            txType = "PEMBELIAN",
            epochMillis = now,
            items = listOf(
                TransactionLineItem(
                    productId = "p3",
                    productName = "Gula Pasir",
                    unitPrice = 14000.0,
                    quantity = 50L,
                    subtotal = 700000.0
                )
            )
        )

        val allStats = DailySalesPdfHelper.summarizeBestSellingProducts(
            transactions = listOf(tx1, tx2, tx3Old, txPurchaseIgnored),
            period = "SEMUA",
            nowMillis = now
        )
        assertEquals(2, allStats.size)
        assertEquals("Roti Bakar", allStats[0].productName)
        assertEquals(11L, allStats[0].totalQuantity)
        assertEquals(2, allStats[0].transactionCount)
        assertEquals("Es Kopi Susu", allStats[1].productName)
        assertEquals(5L, allStats[1].totalQuantity)
        assertEquals(2, allStats[1].transactionCount)

        val todayStats = DailySalesPdfHelper.summarizeBestSellingProducts(
            transactions = listOf(tx1, tx2, tx3Old, txPurchaseIgnored),
            period = "HARIAN",
            nowMillis = now
        )
        assertEquals(2, todayStats.size)
        assertEquals("Es Kopi Susu", todayStats[0].productName)
        assertEquals(5L, todayStats[0].totalQuantity)
        assertEquals(2, todayStats[0].transactionCount)
        assertEquals(50000.0, todayStats[0].estimatedProfit, 0.01)
    }

    @Test
    fun `cash flow accounting report splits debit credit computes running balance and renders A4 bitmaps`() {
        val now = System.currentTimeMillis()
        val lastYear = now - 400L * 86_400_000L

        val boxCash = Cashbox(id = "box_cash", name = "Kas Laci", boxType = "TUNAI", balance = 1_300_000.0)
        val boxBank = Cashbox(id = "box_bank", name = "BCA", boxType = "BANK", balance = 500_000.0)

        val flows = listOf(
            CashFlow(
                id = "f1",
                cashboxId = "box_cash",
                cashboxName = "Kas Laci",
                flowType = "IN",
                category = "Penjualan",
                amount = 400_000.0,
                note = "Penjualan pagi",
                referenceId = "INV-101",
                epochMillis = now - 3000L
            ),
            CashFlow(
                id = "f2",
                cashboxId = "box_cash",
                cashboxName = "Kas Laci",
                flowType = "OUT",
                category = "Belanja Stok",
                amount = 150_000.0,
                note = "Beli gula",
                referenceId = "PO-201",
                epochMillis = now - 2000L
            ),
            CashFlow(
                id = "f3",
                cashboxId = "box_bank",
                cashboxName = "BCA",
                flowType = "TRANSFER_IN",
                category = "Setoran",
                amount = 200_000.0,
                note = "Transfer dari laci",
                referenceId = "TRF-01",
                epochMillis = now - 1000L
            ),
            CashFlow(
                id = "f4",
                cashboxId = "box_cash",
                cashboxName = "Kas Laci",
                flowType = "TRANSFER_OUT",
                category = "Setoran",
                amount = 200_000.0,
                note = "Transfer ke BCA",
                referenceId = "TRF-01",
                epochMillis = now - 1000L
            ),
            CashFlow(
                id = "f_old",
                cashboxId = "box_cash",
                cashboxName = "Kas Laci",
                flowType = "IN",
                category = "Tahun Lalu",
                amount = 900_000.0,
                epochMillis = lastYear
            )
        )

        val summary = CashFlowPdfHelper.summarizeCashFlow(
            flows = flows,
            cashboxes = listOf(boxCash, boxBank),
            period = "HARIAN",
            cashboxId = "ALL",
            nowMillis = now
        )
        assertEquals(4, summary.rows.size)
        assertEquals(600_000.0, summary.totalDebit, 0.01)
        assertEquals(350_000.0, summary.totalCredit, 0.01)
        assertEquals(250_000.0, summary.netChange, 0.01)
        assertEquals(1_800_000.0, summary.closingBalance, 0.01)
        assertEquals(1_550_000.0, summary.openingBalance, 0.01)
        assertEquals(1_950_000.0, summary.rows[0].runningBalance, 0.01)
        assertEquals(1_800_000.0, summary.rows[1].runningBalance, 0.01)
        assertEquals(1_800_000.0, summary.rows.last().runningBalance, 0.01)

        val cashOnly = CashFlowPdfHelper.summarizeCashFlow(
            flows = flows,
            cashboxes = listOf(boxCash, boxBank),
            period = "HARIAN",
            cashboxId = "box_cash",
            nowMillis = now
        )
        assertEquals(3, cashOnly.rows.size)
        assertEquals(400_000.0, cashOnly.totalDebit, 0.01)
        assertEquals(350_000.0, cashOnly.totalCredit, 0.01)
        assertEquals(1_300_000.0, cashOnly.closingBalance, 0.01)
        assertEquals(1_250_000.0, cashOnly.openingBalance, 0.01)

        val store = StoreProfile(storeName = "KasirKu Accounting")
        val csv = CashFlowPdfHelper.buildCashFlowCsv(summary, store)
        assertTrue(csv.contains("LAPORAN ARUS KAS - KasirKu Accounting"))
        assertFalse(csv.contains("AKUNTING"))
        assertTrue(csv.contains("Debet,Kredit,Saldo"))
        assertTrue(csv.contains("Penjualan pagi"))

        val singleBitmaps = CashFlowPdfHelper.renderCashFlowA4PreviewBitmaps(summary, store, scale = 1.0f)
        assertEquals(1, singleBitmaps.size)
        assertEquals(CashFlowPdfHelper.A4_WIDTH_PT, singleBitmaps.first().width)
        assertEquals(CashFlowPdfHelper.A4_HEIGHT_PT, singleBitmaps.first().height)

        val manyFlows = (1..24).map { idx ->
            CashFlow(
                id = "m_$idx",
                cashboxId = "box_cash",
                cashboxName = "Kas Laci",
                flowType = if (idx % 2 == 0) "OUT" else "IN",
                category = "Mutasi $idx",
                amount = 10_000.0 * idx,
                epochMillis = now - (30 - idx) * 1000L
            )
        }
        val multiSummary = CashFlowPdfHelper.summarizeCashFlow(manyFlows, listOf(boxCash), "HARIAN", "ALL", now)
        val multiBitmaps = CashFlowPdfHelper.renderCashFlowA4PreviewBitmaps(multiSummary, store, scale = 1.0f)
        assertEquals(2, multiBitmaps.size)
    }

    @Test
    fun `receipt text includes Dicetak timestamp below footer in dd_MM_yyyy HH_mm format`() {
        val cal = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 23, 14, 5, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val printedAt = cal.timeInMillis
        assertEquals("23/12/2026 14:05", formatPrintTimestamp(printedAt))

        val tx = ProductTransaction(
            invoiceNumber = "INV-TIME-01",
            totalAmount = 15000.0,
            paidAmount = 20000.0,
            changeAmount = 5000.0,
            items = listOf(
                TransactionLineItem(
                    productName = "Teh Tarik",
                    unitPrice = 15000.0,
                    quantity = 1,
                    subtotal = 15000.0
                )
            )
        )
        val store = StoreProfile(
            storeName = "KasirKu",
            receiptFooter = "Terima kasih telah berbelanja"
        )
        val receiptText = ReceiptSharePrinterHelper.buildReceiptText(
            tx = tx,
            store = store,
            printedAtMillis = printedAt
        )
        val footerIdx = receiptText.indexOf("Terima kasih telah berbelanja")
        val dicetakLine = "Dicetak : 23/12/2026 14:05"
        val dicetakIdx = receiptText.indexOf(dicetakLine)
        assertTrue(footerIdx >= 0)
        assertTrue(dicetakIdx > footerIdx)
    }

    @Test
    fun `sales return validates against source invoice limits and goods return reduces stock`() {
        val prodA = Product(id = "p_a", name = "Kopi Arabika", stock = 2L, sellPrice = 30000.0, active = true)
        val prodB = Product(id = "p_b", name = "Susu Oat", stock = 5L, sellPrice = 20000.0, active = true)
        val prodOther = Product(id = "p_other", name = "Matcha Powder", stock = 10L, sellPrice = 40000.0, active = true)
        val products = listOf(prodA, prodB, prodOther)

        val saleInvoice = ProductTransaction(
            id = "tx_sale_1",
            invoiceNumber = "INV-2026-001",
            txType = "PENJUALAN",
            contactId = "c1",
            contactName = "Budi",
            epochMillis = 1000L,
            items = listOf(
                TransactionLineItem(productId = "p_a", productName = "Kopi Arabika", unitPrice = 30000.0, quantity = 3L, subtotal = 90000.0),
                TransactionLineItem(productId = "p_b", productName = "Susu Oat", unitPrice = 20000.0, quantity = 2L, subtotal = 40000.0)
            )
        )
        val priorPartialReturn = ProductTransaction(
            id = "tx_ret_prev",
            invoiceNumber = "RJ-2026-001",
            txType = "RETUR_PENJUALAN",
            priceTierName = SalesReturnHelper.RETURN_KIND_UANG,
            discountName = "INV-2026-001",
            epochMillis = 2000L,
            items = listOf(
                TransactionLineItem(productId = "p_a", productName = "Kopi Arabika", unitPrice = 30000.0, quantity = 1L, subtotal = 30000.0)
            )
        )
        val allTransactions = listOf(saleInvoice, priorPartialReturn)

        val eligibleInvoices = SalesReturnHelper.eligibleSalesInvoices(allTransactions)
        assertEquals(1, eligibleInvoices.size)
        assertEquals("INV-2026-001", eligibleInvoices.first().invoiceNumber)

        val returnables = SalesReturnHelper.returnableItemsForInvoice(saleInvoice, allTransactions)
        assertEquals(2, returnables.size)
        assertEquals(3L, returnables[0].soldQty)
        assertEquals(1L, returnables[0].alreadyReturnedQty)
        assertEquals(2L, returnables[0].maxReturnQty)
        assertEquals(2L, returnables[1].maxReturnQty)

        // Reject item not present in the source invoice
        val notOnInvoice = listOf(
            TransactionLineItem(productId = "p_other", productName = "Matcha Powder", unitPrice = 40000.0, quantity = 1L, subtotal = 40000.0)
        )
        assertNotNull(
            SalesReturnHelper.validateSalesReturnAgainstInvoice(
                invoice = saleInvoice,
                returnItems = notOnInvoice,
                allTransactions = allTransactions,
                products = products,
                returnKind = SalesReturnHelper.RETURN_KIND_UANG
            )
        )

        // Reject quantity exceeding remaining invoice quota (sold 3, already returned 1 -> max 2)
        val exceedInvoiceQty = listOf(
            TransactionLineItem(productId = "p_a", productName = "Kopi Arabika", unitPrice = 30000.0, quantity = 3L, subtotal = 90000.0)
        )
        assertNotNull(
            SalesReturnHelper.validateSalesReturnAgainstInvoice(
                invoice = saleInvoice,
                returnItems = exceedInvoiceQty,
                allTransactions = allTransactions,
                products = products,
                returnKind = SalesReturnHelper.RETURN_KIND_UANG
            )
        )

        // Goods return checks store stock as well (prodA store stock = 2, requesting 2 is valid)
        val validQty = listOf(
            TransactionLineItem(productId = "p_a", productName = "Kopi Arabika", unitPrice = 30000.0, quantity = 2L, subtotal = 60000.0)
        )
        assertNull(
            SalesReturnHelper.validateSalesReturnAgainstInvoice(
                invoice = saleInvoice,
                returnItems = validQty,
                allTransactions = allTransactions,
                products = products,
                returnKind = SalesReturnHelper.RETURN_KIND_BARANG
            )
        )

        // Goods return blocks when store stock is 0 or insufficient
        val lowStockProducts = listOf(prodA.copy(stock = 1L), prodB)
        assertNotNull(
            SalesReturnHelper.validateSalesReturnAgainstInvoice(
                invoice = saleInvoice,
                returnItems = validQty,
                allTransactions = allTransactions,
                products = lowStockProducts,
                returnKind = SalesReturnHelper.RETURN_KIND_BARANG
            )
        )
        // Cash refund return still succeeds even if store stock is 0 because returned goods replenish stock
        assertNull(
            SalesReturnHelper.validateSalesReturnAgainstInvoice(
                invoice = saleInvoice,
                returnItems = validQty,
                allTransactions = allTransactions,
                products = lowStockProducts,
                returnKind = SalesReturnHelper.RETURN_KIND_UANG
            )
        )

        // Verify stock delta direction: goods return subtracts stock (-qty), cash return adds stock (+qty)
        val goodsReturnTx = ProductTransaction(
            txType = "RETUR_PENJUALAN",
            priceTierName = SalesReturnHelper.RETURN_KIND_BARANG,
            discountName = "INV-2026-001"
        )
        val cashReturnTx = ProductTransaction(
            txType = "RETUR_PENJUALAN",
            priceTierName = SalesReturnHelper.RETURN_KIND_UANG,
            discountName = "INV-2026-001"
        )
        assertTrue(SalesReturnHelper.isGoodsReturn(goodsReturnTx))
        assertFalse(SalesReturnHelper.isGoodsReturn(cashReturnTx))
        assertEquals(-2L, SalesReturnHelper.stockDeltaForLine(goodsReturnTx, 2L))
        assertEquals(2L, SalesReturnHelper.stockDeltaForLine(cashReturnTx, 2L))
    }

    @Test
    fun `stock mutation report aggregates in out returns per product and renders A4 bitmaps`() {
        val now = System.currentTimeMillis()
        val lastYear = now - 400L * 86_400_000L

        val prodKopi = Product(id = "p_kopi", name = "Kopi Tubruk", stock = 12L, unit = "Pack", active = true)
        val prodGula = Product(id = "p_gula", name = "Gula Aren", stock = 5L, unit = "Botol", active = true)
        val products = listOf(prodKopi, prodGula)

        val txs = listOf(
            // Purchase +10 Kopi, +4 Gula
            ProductTransaction(
                id = "t1",
                invoiceNumber = "PO-001",
                txType = "PEMBELIAN",
                contactName = "Supplier Jaya",
                epochMillis = now - 5000L,
                items = listOf(
                    TransactionLineItem(productId = "p_kopi", productName = "Kopi Tubruk", quantity = 10L),
                    TransactionLineItem(productId = "p_gula", productName = "Gula Aren", quantity = 4L)
                )
            ),
            // Sale -3 Kopi, -1 Gula
            ProductTransaction(
                id = "t2",
                invoiceNumber = "INV-001",
                txType = "PENJUALAN",
                contactName = "Budi",
                epochMillis = now - 4000L,
                items = listOf(
                    TransactionLineItem(productId = "p_kopi", productName = "Kopi Tubruk", quantity = 3L),
                    TransactionLineItem(productId = "p_gula", productName = "Gula Aren", quantity = 1L)
                )
            ),
            // Goods sales return -1 Kopi (replacement given reduces stock)
            ProductTransaction(
                id = "t3",
                invoiceNumber = "RJ-001",
                txType = "RETUR_PENJUALAN",
                priceTierName = SalesReturnHelper.RETURN_KIND_BARANG,
                discountName = "INV-001",
                contactName = "Budi",
                epochMillis = now - 3000L,
                items = listOf(
                    TransactionLineItem(productId = "p_kopi", productName = "Kopi Tubruk", quantity = 1L)
                )
            ),
            // Cash refund sales return +1 Gula
            ProductTransaction(
                id = "t4",
                invoiceNumber = "RJ-002",
                txType = "RETUR_PENJUALAN",
                priceTierName = SalesReturnHelper.RETURN_KIND_UANG,
                discountName = "INV-001",
                contactName = "Budi",
                epochMillis = now - 2000L,
                items = listOf(
                    TransactionLineItem(productId = "p_gula", productName = "Gula Aren", quantity = 1L)
                )
            ),
            // Purchase return -2 Kopi
            ProductTransaction(
                id = "t5",
                invoiceNumber = "RB-001",
                txType = "RETUR_PEMBELIAN",
                contactName = "Supplier Jaya",
                epochMillis = now - 1000L,
                items = listOf(
                    TransactionLineItem(productId = "p_kopi", productName = "Kopi Tubruk", quantity = 2L)
                )
            ),
            // Old year transaction ignored in HARIAN
            ProductTransaction(
                id = "t_old",
                invoiceNumber = "PO-OLD",
                txType = "PEMBELIAN",
                epochMillis = lastYear,
                items = listOf(
                    TransactionLineItem(productId = "p_kopi", productName = "Kopi Tubruk", quantity = 50L)
                )
            )
        )

        val summaryAll = StockMutationPdfHelper.summarizeStockMutations(
            transactions = txs,
            products = products,
            period = "HARIAN",
            productId = "ALL",
            nowMillis = now
        )
        // Total In: 10 + 4 + 1 = 15, Total Out: 3 + 1 + 1 + 2 = 7, Net: +8
        // Current stock total: 12 + 5 = 17, Opening stock: 17 - 8 = 9
        assertEquals(7, summaryAll.rows.size)
        assertEquals(15L, summaryAll.totalIn)
        assertEquals(7L, summaryAll.totalOut)
        assertEquals(8L, summaryAll.netChange)
        assertEquals(17L, summaryAll.totalCurrentStock)
        assertEquals(9L, summaryAll.openingStock)

        val kopiOnly = StockMutationPdfHelper.summarizeStockMutations(
            transactions = txs,
            products = products,
            period = "HARIAN",
            productId = "p_kopi",
            nowMillis = now
        )
        // Kopi: +10 -3 -1 -2 = +4 net. Current = 12 => Opening = 8
        assertEquals(4, kopiOnly.rows.size)
        assertEquals(10L, kopiOnly.totalIn)
        assertEquals(6L, kopiOnly.totalOut)
        assertEquals(8L, kopiOnly.openingStock)
        assertEquals(12L, kopiOnly.totalCurrentStock)
        assertEquals(18L, kopiOnly.rows[0].runningStock)
        assertEquals(15L, kopiOnly.rows[1].runningStock)
        assertEquals(14L, kopiOnly.rows[2].runningStock)
        assertEquals(12L, kopiOnly.rows[3].runningStock)

        val store = StoreProfile(storeName = "KasirKu Gudang")
        val csv = StockMutationPdfHelper.buildStockMutationCsv(summaryAll, store)
        assertTrue(csv.contains("LAPORAN MUTASI STOK - KasirKu Gudang"))
        assertTrue(csv.contains("Kopi Tubruk"))
        assertTrue(csv.contains("Retur Jual (Barang)"))

        val bitmaps = StockMutationPdfHelper.renderStockMutationA4PreviewBitmaps(summaryAll, store, scale = 1.0f)
        assertEquals(1, bitmaps.size)
        assertEquals(StockMutationPdfHelper.A4_WIDTH_PT, bitmaps.first().width)
        assertEquals(StockMutationPdfHelper.A4_HEIGHT_PT, bitmaps.first().height)

        val manyTxs = (1..24).map { idx ->
            ProductTransaction(
                id = "m_$idx",
                invoiceNumber = "INV-M-$idx",
                txType = "PENJUALAN",
                epochMillis = now - (30 - idx) * 1000L,
                items = listOf(TransactionLineItem(productId = "p_kopi", productName = "Kopi Tubruk", quantity = 1L))
            )
        }
        val multiSummary = StockMutationPdfHelper.summarizeStockMutations(manyTxs, products, "HARIAN", "ALL", now)
        val multiBitmaps = StockMutationPdfHelper.renderStockMutationA4PreviewBitmaps(multiSummary, store, scale = 1.0f)
        assertEquals(2, multiBitmaps.size)
    }

    @Test
    fun `cash flow historical day month year selection rolls back subsequent balances accurately`() {
        val cal = java.util.Calendar.getInstance()
        cal.set(2025, java.util.Calendar.MAY, 10, 10, 0, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        val may10 = cal.timeInMillis

        cal.set(2025, java.util.Calendar.MAY, 20, 14, 0, 0)
        val may20 = cal.timeInMillis

        cal.set(2025, java.util.Calendar.JUNE, 5, 9, 0, 0)
        val june05 = cal.timeInMillis

        cal.set(2026, java.util.Calendar.JANUARY, 15, 11, 0, 0)
        val jan2026 = cal.timeInMillis

        // Live balance = 1_500_000 (after all flows: +300k May10, -100k May20, +200k Jun5, +400k Jan2026)
        val box = Cashbox(id = "kas1", name = "Kas Utama", balance = 1_500_000.0)
        val flows = listOf(
            CashFlow(id = "f1", cashboxId = "kas1", cashboxName = "Kas Utama", flowType = "IN", amount = 300_000.0, epochMillis = may10),
            CashFlow(id = "f2", cashboxId = "kas1", cashboxName = "Kas Utama", flowType = "OUT", amount = 100_000.0, epochMillis = may20),
            CashFlow(id = "f3", cashboxId = "kas1", cashboxName = "Kas Utama", flowType = "IN", amount = 200_000.0, epochMillis = june05),
            CashFlow(id = "f4", cashboxId = "kas1", cashboxName = "Kas Utama", flowType = "IN", amount = 400_000.0, epochMillis = jan2026)
        )

        // Pick May 10, 2025 (HARIAN): net after = -100k + 200k + 400k = +500k => closing = 1_000_000, opening = 700_000
        val daySum = CashFlowPdfHelper.summarizeCashFlow(flows, listOf(box), "HARIAN", "kas1", nowMillis = may10, generatedAtMillis = jan2026)
        assertEquals(1, daySum.rows.size)
        assertEquals(1_000_000.0, daySum.closingBalance, 0.01)
        assertEquals(700_000.0, daySum.openingBalance, 0.01)
        assertEquals(1_000_000.0, daySum.rows.first().runningBalance, 0.01)
        assertTrue(daySum.periodLabel.contains("2025"))

        // Pick May 2025 (BULANAN): net after = +200k + 400k = +600k => closing = 900_000, net in May = +200k => opening = 700_000
        val monthSum = CashFlowPdfHelper.summarizeCashFlow(flows, listOf(box), "BULANAN", "kas1", nowMillis = may20, generatedAtMillis = jan2026)
        assertEquals(2, monthSum.rows.size)
        assertEquals(900_000.0, monthSum.closingBalance, 0.01)
        assertEquals(700_000.0, monthSum.openingBalance, 0.01)
        assertTrue(monthSum.periodLabel.contains("2025"))

        // Pick 2025 (TAHUNAN): net after = +400k => closing = 1_100_000, net in 2025 = +400k => opening = 700_000
        val yearSum = CashFlowPdfHelper.summarizeCashFlow(flows, listOf(box), "TAHUNAN", "kas1", nowMillis = june05, generatedAtMillis = jan2026)
        assertEquals(3, yearSum.rows.size)
        assertEquals(1_100_000.0, yearSum.closingBalance, 0.01)
        assertEquals(700_000.0, yearSum.openingBalance, 0.01)
        assertEquals("Tahunan (2025)", yearSum.periodLabel)
    }

    @Test
    fun `stock mutation journal builds per-product Saldo Awal and Saldo Akhir with historical rollback`() {
        val cal = java.util.Calendar.getInstance()
        cal.set(2025, java.util.Calendar.MARCH, 5, 9, 0, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        val mar05 = cal.timeInMillis

        cal.set(2025, java.util.Calendar.MARCH, 18, 15, 0, 0)
        val mar18 = cal.timeInMillis

        cal.set(2025, java.util.Calendar.APRIL, 2, 10, 0, 0)
        val apr02 = cal.timeInMillis

        cal.set(2026, java.util.Calendar.FEBRUARY, 1, 10, 0, 0)
        val feb2026 = cal.timeInMillis

        val products = listOf(
            Product(id = "p_kopi", name = "Kopi Susu", unit = "Cup", stock = 30L),
            Product(id = "p_teh", name = "Teh Lemon", unit = "Cup", stock = 12L)
        )
        val txs = listOf(
            ProductTransaction(
                id = "tx1",
                invoiceNumber = "PO-MAR-01",
                txType = "PEMBELIAN",
                epochMillis = mar05,
                items = listOf(TransactionLineItem(productId = "p_kopi", productName = "Kopi Susu", quantity = 15L))
            ),
            ProductTransaction(
                id = "tx2",
                invoiceNumber = "INV-MAR-02",
                txType = "PENJUALAN",
                epochMillis = mar18,
                items = listOf(
                    TransactionLineItem(productId = "p_kopi", productName = "Kopi Susu", quantity = 5L),
                    TransactionLineItem(productId = "p_teh", productName = "Teh Lemon", quantity = 3L)
                )
            ),
            ProductTransaction(
                id = "tx3",
                invoiceNumber = "PO-APR-01",
                txType = "PEMBELIAN",
                epochMillis = apr02,
                items = listOf(TransactionLineItem(productId = "p_kopi", productName = "Kopi Susu", quantity = 10L))
            ),
            ProductTransaction(
                id = "tx4",
                invoiceNumber = "INV-2026-01",
                txType = "PENJUALAN",
                epochMillis = feb2026,
                items = listOf(TransactionLineItem(productId = "p_teh", productName = "Teh Lemon", quantity = 4L))
            )
        )

        // Pick March 2025 (BULANAN):
        // Kopi live=30, after Mar=+10 => closing=20, net Mar=+15-5=+10 => opening=10
        // Teh live=12, after Mar=-4 => closing=16, net Mar=-3 => opening=19
        val marSummary = StockMutationPdfHelper.summarizeStockMutations(
            transactions = txs,
            products = products,
            period = "BULANAN",
            productId = "ALL",
            nowMillis = mar18,
            generatedAtMillis = feb2026
        )
        assertEquals(2, marSummary.productJournals.size)
        val kopiJournal = marSummary.productJournals.first { it.productId == "p_kopi" }
        assertEquals(10L, kopiJournal.openingStock)
        assertEquals(15L, kopiJournal.totalIn)
        assertEquals(5L, kopiJournal.totalOut)
        assertEquals(20L, kopiJournal.closingStock)
        assertEquals(2, kopiJournal.rows.size)
        assertEquals(25L, kopiJournal.rows[0].runningStock)
        assertEquals(20L, kopiJournal.rows[1].runningStock)

        val tehJournal = marSummary.productJournals.first { it.productId == "p_teh" }
        assertEquals(19L, tehJournal.openingStock)
        assertEquals(0L, tehJournal.totalIn)
        assertEquals(3L, tehJournal.totalOut)
        assertEquals(16L, tehJournal.closingStock)
        assertEquals(1, tehJournal.rows.size)
        assertEquals(16L, tehJournal.rows[0].runningStock)

        val csv = StockMutationPdfHelper.buildStockMutationCsv(marSummary, StoreProfile(storeName = "Toko Uji"))
        assertTrue(csv.contains("JURNAL MUTASI STOK PER BARANG"))
        assertTrue(csv.contains("\"Saldo Awal\""))
        assertTrue(csv.contains("\"Saldo Akhir\""))
        assertTrue(csv.contains("Kopi Susu"))
        assertTrue(csv.contains("Teh Lemon"))

        val yearSummary = StockMutationPdfHelper.summarizeStockMutations(
            transactions = txs,
            products = products,
            period = "TAHUNAN",
            productId = "p_kopi",
            nowMillis = mar05,
            generatedAtMillis = feb2026
        )
        // Kopi 2025: no tx after 2025 => closing=30, net=+15-5+10=+20 => opening=10
        assertEquals(1, yearSummary.productJournals.size)
        assertEquals(10L, yearSummary.productJournals.first().openingStock)
        assertEquals(30L, yearSummary.productJournals.first().closingStock)
        assertEquals("Tahunan (2025)", yearSummary.periodLabel)
    }

    @Test
    fun `stock mutation REKAP_PRODUK renders compact summary A4 bitmaps and summary-only csv`() {
        val now = System.currentTimeMillis()
        val products = (1..26).map { idx ->
            Product(id = "p_$idx", name = "Barang Ringkas $idx", unit = "Pcs", stock = idx.toLong() * 2L)
        }
        val txs = products.mapIndexed { idx, p ->
            ProductTransaction(
                id = "tx_$idx",
                invoiceNumber = "INV-$idx",
                txType = "PENJUALAN",
                epochMillis = now - idx * 1000L,
                items = listOf(TransactionLineItem(productId = p.id, productName = p.name, quantity = 1L))
            )
        }

        val summary = StockMutationPdfHelper.summarizeStockMutations(
            transactions = txs,
            products = products,
            period = "BULANAN",
            productId = "ALL",
            nowMillis = now
        )
        val store = StoreProfile(storeName = "Toko Ringkas")

        val summaryCsv = StockMutationPdfHelper.buildStockMutationCsv(summary, store, viewMode = "REKAP_PRODUK")
        assertTrue(summaryCsv.contains("REKAP RINGKAS MUTASI STOK - Toko Ringkas"))
        assertTrue(summaryCsv.contains("REKAP PER PRODUK"))
        assertFalse(summaryCsv.contains("JURNAL MUTASI STOK PER BARANG"))

        val summaryBitmaps = StockMutationPdfHelper.renderStockMutationA4PreviewBitmaps(
            summary = summary,
            store = store,
            scale = 1.0f,
            viewMode = "REKAP_PRODUK"
        )
        // 26 products > 22 rows on page 1 => 2 A4 pages
        assertEquals(2, summaryBitmaps.size)
        assertEquals(StockMutationPdfHelper.A4_WIDTH_PT, summaryBitmaps.first().width)
        assertEquals(StockMutationPdfHelper.A4_HEIGHT_PT, summaryBitmaps.first().height)
    }

    @Test
    fun `sales report supports HARIAN BULANAN TAHUNAN and SEMUA periods`() {
        val cal = java.util.Calendar.getInstance()
        cal.set(2025, java.util.Calendar.JULY, 10, 10, 0, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        val july10 = cal.timeInMillis

        cal.set(2025, java.util.Calendar.JULY, 25, 16, 0, 0)
        val july25 = cal.timeInMillis

        cal.set(2025, java.util.Calendar.OCTOBER, 3, 12, 0, 0)
        val oct03 = cal.timeInMillis

        cal.set(2026, java.util.Calendar.JANUARY, 5, 9, 0, 0)
        val jan2026 = cal.timeInMillis

        val txs = listOf(
            ProductTransaction(invoiceNumber = "INV-1", txType = "PENJUALAN", totalAmount = 10_000.0, subtotal = 10_000.0, epochMillis = july10),
            ProductTransaction(invoiceNumber = "INV-2", txType = "PENJUALAN", totalAmount = 20_000.0, subtotal = 20_000.0, epochMillis = july25),
            ProductTransaction(invoiceNumber = "INV-3", txType = "PENJUALAN", totalAmount = 30_000.0, subtotal = 30_000.0, epochMillis = oct03),
            ProductTransaction(invoiceNumber = "INV-4", txType = "PENJUALAN", totalAmount = 40_000.0, subtotal = 40_000.0, epochMillis = jan2026)
        )

        val daily = DailySalesPdfHelper.summarizeDailySales(txs, july10, period = "HARIAN")
        assertEquals(1, daily.totalTransactions)
        assertEquals(10_000.0, daily.totalSales, 0.01)

        val monthly = DailySalesPdfHelper.summarizeDailySales(txs, july10, period = "BULANAN")
        assertEquals(2, monthly.totalTransactions)
        assertEquals(30_000.0, monthly.totalSales, 0.01)
        assertTrue(monthly.periodLabel.contains("2025"))

        val yearly = DailySalesPdfHelper.summarizeDailySales(txs, july10, period = "TAHUNAN")
        assertEquals(3, yearly.totalTransactions)
        assertEquals(60_000.0, yearly.totalSales, 0.01)
        assertEquals("Tahun 2025", yearly.periodLabel)

        val all = DailySalesPdfHelper.summarizeDailySales(txs, july10, period = "SEMUA")
        assertEquals(4, all.totalTransactions)
        assertEquals(100_000.0, all.totalSales, 0.01)
        assertEquals("Semua Periode", all.periodLabel)

        val bitmaps = DailySalesPdfHelper.renderDailySalesA4PreviewBitmaps(monthly, StoreProfile(storeName = "KasirKu"), scale = 1.0f)
        assertEquals(1, bitmaps.size)
    }
}


