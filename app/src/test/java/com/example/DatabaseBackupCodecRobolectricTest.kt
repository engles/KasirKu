package com.example

import com.example.data.model.CashFlow
import com.example.data.model.Cashbox
import com.example.data.model.Category
import com.example.data.model.Customer
import com.example.data.model.DebtRecord
import com.example.data.model.DiscountPackage
import com.example.data.model.FinancialTransaction
import com.example.data.model.Operator
import com.example.data.model.PriceTier
import com.example.data.model.Product
import com.example.data.model.ProductTransaction
import com.example.data.model.StoreProfile
import com.example.data.model.Supplier
import com.example.data.model.TransactionLineItem
import com.example.util.BackupScopeOptions
import com.example.util.DatabaseBackupCodec
import com.example.util.DatabaseBackupPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DatabaseBackupCodecRobolectricTest {

    @Test
    fun `encode and decode full backup preserves all 13 collections and document ids`() {
        val original = DatabaseBackupPayload(
            version = 2,
            exportedAt = 1716000000000L,
            storeProfile = StoreProfile(
                id = "main",
                storeName = "Toko Maju Jaya",
                taxPercent = 11.0,
                printerName = "RPP02N",
                printerPaperMm = 80L,
                pinEnabled = true,
                roleHiddenMenus = mapOf("KASIR" to listOf("PENGATURAN"))
            ),
            categories = listOf(Category(id = "cat_1", name = "Minuman", colorHex = "#0B4F3F")),
            products = listOf(
                Product(
                    id = "prod_1",
                    name = "Kopi Susu",
                    sku = "KPS-01",
                    barcode = "899123456",
                    categoryId = "cat_1",
                    categoryName = "Minuman",
                    buyPrice = 8000.0,
                    sellPrice = 18000.0,
                    stock = 35L
                )
            ),
            discountPackages = listOf(DiscountPackage(id = "disc_1", name = "Promo 10%", discountValue = 10.0)),
            priceTiers = listOf(PriceTier(id = "tier_1", name = "Grosir", adjustmentPercent = -10.0)),
            customers = listOf(Customer(id = "cust_1", name = "Budi", priceTierId = "tier_1", priceTierName = "Grosir")),
            suppliers = listOf(Supplier(id = "supp_1", name = "PT Kopi", company = "PT Kopi Nusantara")),
            operators = listOf(Operator(id = "op_1", name = "Siti", role = "KASIR", pinCode = "1234")),
            cashboxes = listOf(Cashbox(id = "box_1", name = "Kas Laci", boxType = "TUNAI", balance = 500000.0, defaultBox = true)),
            cashFlows = listOf(
                CashFlow(
                    id = "cf_1",
                    cashboxId = "box_1",
                    cashboxName = "Kas Laci",
                    flowType = "IN",
                    category = "Penjualan",
                    amount = 36000.0,
                    referenceId = "tx_1",
                    epochMillis = 1716000000100L
                )
            ),
            productTransactions = listOf(
                ProductTransaction(
                    id = "tx_1",
                    invoiceNumber = "INV-001",
                    txType = "PENJUALAN",
                    contactId = "cust_1",
                    contactName = "Budi",
                    cashboxId = "box_1",
                    totalAmount = 36000.0,
                    items = listOf(
                        TransactionLineItem(
                            productId = "prod_1",
                            productName = "Kopi Susu",
                            unitPrice = 18000.0,
                            costPrice = 8000.0,
                            quantity = 2L,
                            subtotal = 36000.0
                        )
                    ),
                    epochMillis = 1716000000100L
                )
            ),
            financialTransactions = listOf(
                FinancialTransaction(
                    id = "ft_1",
                    txType = "PENGELUARAN_UMUM",
                    title = "Beli Es Batu",
                    amount = 15000.0,
                    cashboxId = "box_1",
                    epochMillis = 1716000000200L
                )
            ),
            debts = listOf(
                DebtRecord(
                    id = "debt_1",
                    kind = "PIUTANG",
                    contactId = "cust_1",
                    contactName = "Budi",
                    totalAmount = 50000.0,
                    paidAmount = 10000.0,
                    status = "CICILAN",
                    referenceInvoice = "INV-002",
                    epochMillis = 1716000000300L
                )
            )
        )

        val json = DatabaseBackupCodec.encodeBackupJson(original)
        val decodedResult = DatabaseBackupCodec.decodeBackupJson(json)
        assertTrue(decodedResult.isSuccess)
        val decoded = decodedResult.getOrThrow()

        assertEquals("Toko Maju Jaya", decoded.storeProfile?.storeName)
        assertEquals(80L, decoded.storeProfile?.printerPaperMm)
        assertEquals(listOf("PENGATURAN"), decoded.storeProfile?.roleHiddenMenus?.get("KASIR"))
        assertEquals("cat_1", decoded.categories.single().id)
        assertEquals("prod_1", decoded.products.single().id)
        assertEquals("cat_1", decoded.products.single().categoryId)
        assertEquals("disc_1", decoded.discountPackages.single().id)
        assertEquals("tier_1", decoded.priceTiers.single().id)
        assertEquals("cust_1", decoded.customers.single().id)
        assertEquals("supp_1", decoded.suppliers.single().id)
        assertEquals("1234", decoded.operators.single().pinCode)
        assertEquals("box_1", decoded.cashboxes.single().id)
        assertEquals("cf_1", decoded.cashFlows.single().id)
        assertEquals("tx_1", decoded.productTransactions.single().id)
        assertEquals(2L, decoded.productTransactions.single().items.single().quantity)
        assertEquals("ft_1", decoded.financialTransactions.single().id)
        assertEquals("INV-002", decoded.debts.single().referenceInvoice)
    }

    @Test
    fun `encodeBackupJson respects selected scope toggles`() {
        val payload = DatabaseBackupPayload(
            storeProfile = StoreProfile(storeName = "Toko A"),
            products = listOf(Product(id = "p1", name = "Sabun", sellPrice = 5000.0, stock = 10)),
            cashboxes = listOf(Cashbox(id = "b1", name = "Kas", balance = 10000.0)),
            productTransactions = listOf(
                ProductTransaction(
                    id = "t1",
                    invoiceNumber = "INV-1",
                    totalAmount = 5000.0,
                    items = listOf(TransactionLineItem(productId = "p1", productName = "Sabun", quantity = 1))
                )
            )
        )

        val masterOnlyJson = DatabaseBackupCodec.encodeBackupJson(
            payload,
            BackupScopeOptions(
                includeStoreProfile = false,
                includeMasterData = true,
                includeFinance = false,
                includeTransactions = false
            )
        )
        val decoded = DatabaseBackupCodec.decodeBackupJson(masterOnlyJson).getOrThrow()
        assertNull(decoded.storeProfile)
        assertEquals(1, decoded.products.size)
        assertTrue(decoded.cashboxes.isEmpty())
        assertTrue(decoded.productTransactions.isEmpty())
    }

    @Test
    fun `decodeBackupJson rejects unrelated json and filters empty transaction items`() {
        val invalid = DatabaseBackupCodec.decodeBackupJson("""{"hello": "world"}""")
        assertTrue(invalid.isFailure)

        val withEmptyTxItems = """
            {
              "products": [{"name": "Roti", "sellPrice": 5000, "stock": 4}],
              "productTransactions": [
                {"invoiceNumber": "EMPTY-1", "totalAmount": 0, "items": []},
                {"invoiceNumber": "VALID-1", "totalAmount": 5000, "items": [{"productName": "Roti", "quantity": 1, "unitPrice": 5000, "subtotal": 5000}]}
              ]
            }
        """.trimIndent()
        val parsed = DatabaseBackupCodec.decodeBackupJson(withEmptyTxItems).getOrThrow()
        assertNotNull(parsed)
        assertEquals(1, parsed.products.size)
        assertEquals(1, parsed.productTransactions.size)
        assertEquals("VALID-1", parsed.productTransactions.single().invoiceNumber)
        assertEquals("", DatabaseBackupCodec.sanitizeDocId("../bad/id"))
        assertEquals("valid_doc-123", DatabaseBackupCodec.sanitizeDocId(" valid_doc-123 "))
    }
}
