package com.example.util

import com.example.data.model.AppMenuCatalog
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
import org.json.JSONArray
import org.json.JSONObject

enum class RestoreMode {
    REPLACE_ALL,
    MERGE_MISSING
}

data class BackupScopeOptions(
    val includeStoreProfile: Boolean = true,
    val includeMasterData: Boolean = true,
    val includeFinance: Boolean = true,
    val includeTransactions: Boolean = true
) {
    val hasAnySelection: Boolean
        get() = includeStoreProfile || includeMasterData || includeFinance || includeTransactions
}

data class DatabaseBackupPayload(
    val version: Int = 2,
    val exportedAt: Long = System.currentTimeMillis(),
    val storeProfile: StoreProfile? = null,
    val categories: List<Category> = emptyList(),
    val products: List<Product> = emptyList(),
    val discountPackages: List<DiscountPackage> = emptyList(),
    val priceTiers: List<PriceTier> = emptyList(),
    val customers: List<Customer> = emptyList(),
    val suppliers: List<Supplier> = emptyList(),
    val operators: List<Operator> = emptyList(),
    val cashboxes: List<Cashbox> = emptyList(),
    val cashFlows: List<CashFlow> = emptyList(),
    val productTransactions: List<ProductTransaction> = emptyList(),
    val financialTransactions: List<FinancialTransaction> = emptyList(),
    val debts: List<DebtRecord> = emptyList()
) {
    val masterRecordCount: Int
        get() = categories.size + products.size + discountPackages.size +
            priceTiers.size + customers.size + suppliers.size + operators.size

    val financeRecordCount: Int
        get() = cashboxes.size + cashFlows.size + financialTransactions.size + debts.size

    val transactionRecordCount: Int
        get() = productTransactions.size

    val totalRecordCount: Int
        get() = (if (storeProfile != null) 1 else 0) +
            masterRecordCount + financeRecordCount + transactionRecordCount
}

data class RestoreExecutionSummary(
    val mode: RestoreMode,
    val restoredCount: Int,
    val skippedCount: Int,
    val details: Map<String, Int> = emptyMap()
)

object DatabaseBackupCodec {
    private val VALID_DOC_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{1,128}$")

    private val KNOWN_KEYS = setOf(
        "storeProfile",
        "categories",
        "products",
        "discountPackages",
        "priceTiers",
        "customers",
        "suppliers",
        "operators",
        "cashboxes",
        "cashFlows",
        "productTransactions",
        "financialTransactions",
        "debts"
    )

    fun sanitizeDocId(rawId: String): String {
        val trimmed = rawId.trim()
        return if (VALID_DOC_ID_REGEX.matches(trimmed)) trimmed else ""
    }

    fun encodeBackupJson(
        payload: DatabaseBackupPayload,
        options: BackupScopeOptions = BackupScopeOptions()
    ): String {
        val root = JSONObject()
        root.put("app", "KasirKu")
        root.put("version", 2)
        root.put("exportedAt", payload.exportedAt.coerceAtLeast(1L))

        if (options.includeStoreProfile && payload.storeProfile != null) {
            val sp = payload.storeProfile
            root.put("storeProfile", JSONObject().apply {
                put("id", sanitizeDocId(sp.id).ifBlank { "main" })
                put("storeName", sp.storeName)
                put("tagline", sp.tagline)
                put("phone", sp.phone)
                put("email", sp.email)
                put("address", sp.address)
                put("latitude", sp.latitude)
                put("longitude", sp.longitude)
                put("taxPercent", sp.taxPercent)
                put("receiptFooter", sp.receiptFooter)
                put("queuePrefix", sp.queuePrefix)
                put("nextQueueNumber", sp.nextQueueNumber)
                put("queueEnabled", sp.queueEnabled)
                put("posMode", sp.posMode)
                put("themeMode", sp.themeMode)
                put("printerName", sp.printerName)
                put("printerAddress", sp.printerAddress)
                put("printerPaperMm", sp.printerPaperMm)
                put("autoPrint", sp.autoPrint)
                put("pinEnabled", sp.pinEnabled)
                put("pinHash", sp.pinHash)
                put("hiddenMenus", JSONArray(sp.hiddenMenus))
                put("roleHiddenMenus", JSONObject().apply {
                    AppMenuCatalog.ROLES.forEach { role ->
                        val items = sp.roleHiddenMenus[role].orEmpty()
                        put(role, JSONArray(items))
                    }
                })
            })
        }

        if (options.includeMasterData) {
            root.put("categories", JSONArray(payload.categories.map { c ->
                JSONObject().apply {
                    put("id", sanitizeDocId(c.id))
                    put("name", c.name)
                    put("colorHex", c.colorHex)
                }
            }))
            root.put("products", JSONArray(payload.products.map { p ->
                JSONObject().apply {
                    put("id", sanitizeDocId(p.id))
                    put("name", p.name)
                    put("sku", p.sku)
                    put("barcode", p.barcode)
                    put("categoryId", p.categoryId)
                    put("categoryName", p.categoryName)
                    put("buyPrice", p.buyPrice)
                    put("sellPrice", p.sellPrice)
                    put("stock", p.stock)
                    put("minStock", p.minStock)
                    put("unit", p.unit)
                    put("active", p.active)
                }
            }))
            root.put("discountPackages", JSONArray(payload.discountPackages.map { d ->
                JSONObject().apply {
                    put("id", sanitizeDocId(d.id))
                    put("name", d.name)
                    put("discountType", d.discountType)
                    put("discountValue", d.discountValue)
                    put("minPurchase", d.minPurchase)
                    put("active", d.active)
                }
            }))
            root.put("priceTiers", JSONArray(payload.priceTiers.map { t ->
                JSONObject().apply {
                    put("id", sanitizeDocId(t.id))
                    put("name", t.name)
                    put("adjustmentPercent", t.adjustmentPercent)
                    put("description", t.description)
                }
            }))
            root.put("customers", JSONArray(payload.customers.map { c ->
                JSONObject().apply {
                    put("id", sanitizeDocId(c.id))
                    put("name", c.name)
                    put("phone", c.phone)
                    put("address", c.address)
                    put("priceTierId", c.priceTierId)
                    put("priceTierName", c.priceTierName)
                    put("notes", c.notes)
                }
            }))
            root.put("suppliers", JSONArray(payload.suppliers.map { s ->
                JSONObject().apply {
                    put("id", sanitizeDocId(s.id))
                    put("name", s.name)
                    put("company", s.company)
                    put("phone", s.phone)
                    put("address", s.address)
                    put("notes", s.notes)
                }
            }))
            root.put("operators", JSONArray(payload.operators.map { o ->
                JSONObject().apply {
                    put("id", sanitizeDocId(o.id))
                    put("name", o.name)
                    put("role", o.role)
                    put("pinCode", o.pinCode)
                    put("phone", o.phone)
                    put("active", o.active)
                }
            }))
        }

        if (options.includeFinance) {
            root.put("cashboxes", JSONArray(payload.cashboxes.map { b ->
                JSONObject().apply {
                    put("id", sanitizeDocId(b.id))
                    put("name", b.name)
                    put("boxType", b.boxType)
                    put("balance", b.balance)
                    put("defaultBox", b.defaultBox)
                }
            }))
            root.put("cashFlows", JSONArray(payload.cashFlows.map { f ->
                JSONObject().apply {
                    put("id", sanitizeDocId(f.id))
                    put("cashboxId", f.cashboxId)
                    put("cashboxName", f.cashboxName)
                    put("flowType", f.flowType)
                    put("category", f.category)
                    put("amount", f.amount)
                    put("note", f.note)
                    put("referenceId", f.referenceId)
                    put("operatorName", f.operatorName)
                    put("epochMillis", f.epochMillis)
                }
            }))
            root.put("financialTransactions", JSONArray(payload.financialTransactions.map { ft ->
                JSONObject().apply {
                    put("id", sanitizeDocId(ft.id))
                    put("txType", ft.txType)
                    put("title", ft.title)
                    put("amount", ft.amount)
                    put("cashboxId", ft.cashboxId)
                    put("cashboxName", ft.cashboxName)
                    put("operatorName", ft.operatorName)
                    put("notes", ft.notes)
                    put("epochMillis", ft.epochMillis)
                }
            }))
            root.put("debts", JSONArray(payload.debts.map { d ->
                JSONObject().apply {
                    put("id", sanitizeDocId(d.id))
                    put("kind", d.kind)
                    put("contactId", d.contactId)
                    put("contactName", d.contactName)
                    put("contactPhone", d.contactPhone)
                    put("totalAmount", d.totalAmount)
                    put("paidAmount", d.paidAmount)
                    put("status", d.status)
                    put("dueDateText", d.dueDateText)
                    put("notes", d.notes)
                    put("referenceInvoice", d.referenceInvoice)
                    put("epochMillis", d.epochMillis)
                }
            }))
        }

        if (options.includeTransactions) {
            root.put("productTransactions", JSONArray(payload.productTransactions.map { tx ->
                JSONObject().apply {
                    put("id", sanitizeDocId(tx.id))
                    put("invoiceNumber", tx.invoiceNumber)
                    put("txType", tx.txType)
                    put("queueNumber", tx.queueNumber)
                    put("contactId", tx.contactId)
                    put("contactName", tx.contactName)
                    put("contactPhone", tx.contactPhone)
                    put("operatorName", tx.operatorName)
                    put("cashboxId", tx.cashboxId)
                    put("cashboxName", tx.cashboxName)
                    put("priceTierName", tx.priceTierName)
                    put("discountName", tx.discountName)
                    put("paymentMethod", tx.paymentMethod)
                    put("subtotal", tx.subtotal)
                    put("discountAmount", tx.discountAmount)
                    put("taxAmount", tx.taxAmount)
                    put("totalAmount", tx.totalAmount)
                    put("paidAmount", tx.paidAmount)
                    put("changeAmount", tx.changeAmount)
                    put("notes", tx.notes)
                    put("epochMillis", tx.epochMillis)
                    put("items", JSONArray(tx.items.map { item ->
                        JSONObject().apply {
                            put("productId", item.productId)
                            put("productName", item.productName)
                            put("barcode", item.barcode)
                            put("unitPrice", item.unitPrice)
                            put("costPrice", item.costPrice)
                            put("quantity", item.quantity)
                            put("subtotal", item.subtotal)
                        }
                    }))
                }
            }))
        }

        return root.toString(2)
    }

    fun decodeBackupJson(jsonString: String): Result<DatabaseBackupPayload> {
        return try {
            val root = JSONObject(jsonString)
            if (KNOWN_KEYS.none { root.has(it) }) {
                return Result.failure(IllegalArgumentException("File bukan format backup database KasirKu yang valid."))
            }

            val version = root.optInt("version", 1)
            val exportedAt = root.optLong("exportedAt", System.currentTimeMillis()).coerceAtLeast(1L)

            val storeProfile = root.optJSONObject("storeProfile")?.let { sp ->
                val hiddenMenus = buildList {
                    sp.optJSONArray("hiddenMenus")?.let { arr ->
                        for (i in 0 until arr.length()) {
                            val item = arr.optString(i, "").trim()
                            if (item.isNotBlank()) add(item)
                        }
                    }
                }
                val roleHiddenMenus = mutableMapOf<String, List<String>>()
                sp.optJSONObject("roleHiddenMenus")?.let { roleObj ->
                    AppMenuCatalog.ROLES.forEach { role ->
                        roleObj.optJSONArray(role)?.let { arr ->
                            val list = buildList {
                                for (i in 0 until arr.length()) {
                                    val v = arr.optString(i, "").trim()
                                    if (v.isNotBlank()) add(v)
                                }
                            }
                            roleHiddenMenus[role] = list
                        }
                    }
                }
                StoreProfile(
                    id = sanitizeDocId(sp.optString("id", "main")).ifBlank { "main" },
                    storeName = sp.optString("storeName", "KasirKu Store").ifBlank { "KasirKu Store" },
                    tagline = sp.optString("tagline", ""),
                    phone = sp.optString("phone", ""),
                    email = sp.optString("email", ""),
                    address = sp.optString("address", ""),
                    latitude = sp.optDouble("latitude", 0.0),
                    longitude = sp.optDouble("longitude", 0.0),
                    taxPercent = sp.optDouble("taxPercent", 0.0).coerceIn(0.0, 100.0),
                    receiptFooter = sp.optString("receiptFooter", "Terima kasih telah berbelanja!"),
                    queuePrefix = sp.optString("queuePrefix", "A").ifBlank { "A" },
                    nextQueueNumber = sp.optLong("nextQueueNumber", 1L).coerceIn(1L, 999999L),
                    queueEnabled = sp.optBoolean("queueEnabled", true),
                    posMode = sp.optString("posMode", "RESTO_ANTRIAN"),
                    themeMode = sp.optString("themeMode", "SYSTEM"),
                    printerName = sp.optString("printerName", ""),
                    printerAddress = sp.optString("printerAddress", ""),
                    printerPaperMm = if (sp.optLong("printerPaperMm", 58L) == 80L) 80L else 58L,
                    autoPrint = sp.optBoolean("autoPrint", false),
                    pinEnabled = sp.optBoolean("pinEnabled", false),
                    pinHash = sp.optString("pinHash", ""),
                    hiddenMenus = hiddenMenus,
                    roleHiddenMenus = roleHiddenMenus
                )
            }

            val categories = parseArray(root.optJSONArray("categories")) { o, _ ->
                Category(
                    id = sanitizeDocId(o.optString("id", "")),
                    name = o.optString("name", "").ifBlank { "Kategori" },
                    colorHex = o.optString("colorHex", "#0B4F3F").ifBlank { "#0B4F3F" }
                )
            }

            val products = parseArray(root.optJSONArray("products")) { o, _ ->
                Product(
                    id = sanitizeDocId(o.optString("id", "")),
                    name = o.optString("name", "").ifBlank { "Produk" },
                    sku = o.optString("sku", ""),
                    barcode = o.optString("barcode", ""),
                    categoryId = o.optString("categoryId", ""),
                    categoryName = o.optString("categoryName", "Umum").ifBlank { "Umum" },
                    buyPrice = o.optDouble("buyPrice", 0.0).coerceAtLeast(0.0),
                    sellPrice = o.optDouble("sellPrice", 0.0).coerceAtLeast(0.0),
                    stock = o.optLong("stock", 0L).coerceAtLeast(0L),
                    minStock = o.optLong("minStock", 5L).coerceAtLeast(0L),
                    unit = o.optString("unit", "Pcs").ifBlank { "Pcs" },
                    active = o.optBoolean("active", true)
                )
            }

            val discountPackages = parseArray(root.optJSONArray("discountPackages")) { o, _ ->
                DiscountPackage(
                    id = sanitizeDocId(o.optString("id", "")),
                    name = o.optString("name", "").ifBlank { "Diskon" },
                    discountType = if (o.optString("discountType", "PERCENT") == "AMOUNT") "AMOUNT" else "PERCENT",
                    discountValue = o.optDouble("discountValue", 0.0).coerceAtLeast(0.0),
                    minPurchase = o.optDouble("minPurchase", 0.0).coerceAtLeast(0.0),
                    active = o.optBoolean("active", true)
                )
            }

            val priceTiers = parseArray(root.optJSONArray("priceTiers")) { o, _ ->
                PriceTier(
                    id = sanitizeDocId(o.optString("id", "")),
                    name = o.optString("name", "").ifBlank { "Reguler" },
                    adjustmentPercent = o.optDouble("adjustmentPercent", 0.0).coerceIn(-100.0, 1000.0),
                    description = o.optString("description", "")
                )
            }

            val customers = parseArray(root.optJSONArray("customers")) { o, _ ->
                Customer(
                    id = sanitizeDocId(o.optString("id", "")),
                    name = o.optString("name", "").ifBlank { "Pelanggan" },
                    phone = o.optString("phone", ""),
                    address = o.optString("address", ""),
                    priceTierId = o.optString("priceTierId", ""),
                    priceTierName = o.optString("priceTierName", "Reguler").ifBlank { "Reguler" },
                    notes = o.optString("notes", "")
                )
            }

            val suppliers = parseArray(root.optJSONArray("suppliers")) { o, _ ->
                Supplier(
                    id = sanitizeDocId(o.optString("id", "")),
                    name = o.optString("name", "").ifBlank { "Supplier" },
                    company = o.optString("company", ""),
                    phone = o.optString("phone", ""),
                    address = o.optString("address", ""),
                    notes = o.optString("notes", "")
                )
            }

            val operators = parseArray(root.optJSONArray("operators")) { o, _ ->
                val rawRole = o.optString("role", "KASIR")
                Operator(
                    id = sanitizeDocId(o.optString("id", "")),
                    name = o.optString("name", "").ifBlank { "Operator" },
                    role = if (rawRole in AppMenuCatalog.ROLES) rawRole else "KASIR",
                    pinCode = o.optString("pinCode", ""),
                    phone = o.optString("phone", ""),
                    active = o.optBoolean("active", true)
                )
            }

            val cashboxes = parseArray(root.optJSONArray("cashboxes")) { o, _ ->
                val rawType = o.optString("boxType", "TUNAI")
                Cashbox(
                    id = sanitizeDocId(o.optString("id", "")),
                    name = o.optString("name", "").ifBlank { "Kas Utama" },
                    boxType = if (rawType in listOf("TUNAI", "BANK", "EWALLET")) rawType else "TUNAI",
                    balance = o.optDouble("balance", 0.0),
                    defaultBox = o.optBoolean("defaultBox", false)
                )
            }

            val cashFlows = parseArray(root.optJSONArray("cashFlows")) { o, _ ->
                val rawFlow = o.optString("flowType", "IN")
                CashFlow(
                    id = sanitizeDocId(o.optString("id", "")),
                    cashboxId = o.optString("cashboxId", ""),
                    cashboxName = o.optString("cashboxName", ""),
                    flowType = if (rawFlow in listOf("IN", "OUT", "TRANSFER_IN", "TRANSFER_OUT")) rawFlow else "IN",
                    category = o.optString("category", "").ifBlank { "Transaksi" },
                    amount = o.optDouble("amount", 0.0).coerceAtLeast(0.0),
                    note = o.optString("note", ""),
                    referenceId = o.optString("referenceId", ""),
                    operatorName = o.optString("operatorName", ""),
                    epochMillis = o.optLong("epochMillis", exportedAt).coerceAtLeast(1L)
                )
            }

            val productTransactions = parseArray(root.optJSONArray("productTransactions")) { o, index ->
                val itemsArr = o.optJSONArray("items")
                val parsedItems = buildList {
                    if (itemsArr != null) {
                        for (j in 0 until minOf(itemsArr.length(), 100)) {
                            val itemObj = itemsArr.optJSONObject(j) ?: continue
                            add(
                                TransactionLineItem(
                                    productId = itemObj.optString("productId", ""),
                                    productName = itemObj.optString("productName", "Produk").ifBlank { "Produk" },
                                    barcode = itemObj.optString("barcode", ""),
                                    unitPrice = itemObj.optDouble("unitPrice", 0.0).coerceAtLeast(0.0),
                                    costPrice = itemObj.optDouble("costPrice", 0.0).coerceAtLeast(0.0),
                                    quantity = itemObj.optLong("quantity", 1L).coerceAtLeast(1L),
                                    subtotal = itemObj.optDouble("subtotal", 0.0).coerceAtLeast(0.0)
                                )
                            )
                        }
                    }
                }
                if (parsedItems.isEmpty()) {
                    null
                } else {
                    val rawTxType = o.optString("txType", "PENJUALAN")
                    val rawMethod = o.optString("paymentMethod", "TUNAI")
                    ProductTransaction(
                        id = sanitizeDocId(o.optString("id", "")),
                        invoiceNumber = o.optString("invoiceNumber", "").ifBlank { "INV-R${index + 1}" },
                        txType = if (rawTxType in listOf("PENJUALAN", "RETUR_PENJUALAN", "PEMBELIAN", "RETUR_PEMBELIAN")) rawTxType else "PENJUALAN",
                        queueNumber = o.optString("queueNumber", ""),
                        contactId = o.optString("contactId", ""),
                        contactName = o.optString("contactName", "Umum").ifBlank { "Umum" },
                        contactPhone = o.optString("contactPhone", ""),
                        operatorName = o.optString("operatorName", "Admin").ifBlank { "Admin" },
                        cashboxId = o.optString("cashboxId", ""),
                        cashboxName = o.optString("cashboxName", ""),
                        priceTierName = o.optString("priceTierName", "Reguler"),
                        discountName = o.optString("discountName", ""),
                        paymentMethod = if (rawMethod in listOf("TUNAI", "QRIS", "TRANSFER", "TEMPO")) rawMethod else "TUNAI",
                        subtotal = o.optDouble("subtotal", 0.0).coerceAtLeast(0.0),
                        discountAmount = o.optDouble("discountAmount", 0.0).coerceAtLeast(0.0),
                        taxAmount = o.optDouble("taxAmount", 0.0).coerceAtLeast(0.0),
                        totalAmount = o.optDouble("totalAmount", 0.0).coerceAtLeast(0.0),
                        paidAmount = o.optDouble("paidAmount", 0.0).coerceAtLeast(0.0),
                        changeAmount = o.optDouble("changeAmount", 0.0).coerceAtLeast(0.0),
                        notes = o.optString("notes", ""),
                        items = parsedItems,
                        epochMillis = o.optLong("epochMillis", exportedAt).coerceAtLeast(1L)
                    )
                }
            }

            val financialTransactions = parseArray(root.optJSONArray("financialTransactions")) { o, _ ->
                val rawType = o.optString("txType", "PENGELUARAN_UMUM")
                FinancialTransaction(
                    id = sanitizeDocId(o.optString("id", "")),
                    txType = if (rawType in listOf("PENGELUARAN_UMUM", "PENGELUARAN_PENGIRIMAN", "PEMASUKAN_LAIN")) rawType else "PENGELUARAN_UMUM",
                    title = o.optString("title", "").ifBlank { "Transaksi Keuangan" },
                    amount = o.optDouble("amount", 1.0).coerceAtLeast(1.0),
                    cashboxId = o.optString("cashboxId", ""),
                    cashboxName = o.optString("cashboxName", ""),
                    operatorName = o.optString("operatorName", "Admin").ifBlank { "Admin" },
                    notes = o.optString("notes", ""),
                    epochMillis = o.optLong("epochMillis", exportedAt).coerceAtLeast(1L)
                )
            }

            val debts = parseArray(root.optJSONArray("debts")) { o, _ ->
                val totalAmt = o.optDouble("totalAmount", 1.0).coerceAtLeast(1.0)
                val paidAmt = o.optDouble("paidAmount", 0.0).coerceIn(0.0, totalAmt)
                val rawKind = o.optString("kind", "PIUTANG")
                val rawStatus = o.optString("status", "BELUM_LUNAS")
                DebtRecord(
                    id = sanitizeDocId(o.optString("id", "")),
                    kind = if (rawKind == "HUTANG") "HUTANG" else "PIUTANG",
                    contactId = o.optString("contactId", ""),
                    contactName = o.optString("contactName", "").ifBlank { "Kontak" },
                    contactPhone = o.optString("contactPhone", ""),
                    totalAmount = totalAmt,
                    paidAmount = paidAmt,
                    status = if (rawStatus in listOf("BELUM_LUNAS", "CICILAN", "LUNAS")) rawStatus else "BELUM_LUNAS",
                    dueDateText = o.optString("dueDateText", ""),
                    notes = o.optString("notes", ""),
                    referenceInvoice = o.optString("referenceInvoice", ""),
                    epochMillis = o.optLong("epochMillis", exportedAt).coerceAtLeast(1L)
                )
            }

            Result.success(
                DatabaseBackupPayload(
                    version = version,
                    exportedAt = exportedAt,
                    storeProfile = storeProfile,
                    categories = categories,
                    products = products,
                    discountPackages = discountPackages,
                    priceTiers = priceTiers,
                    customers = customers,
                    suppliers = suppliers,
                    operators = operators,
                    cashboxes = cashboxes,
                    cashFlows = cashFlows,
                    productTransactions = productTransactions,
                    financialTransactions = financialTransactions,
                    debts = debts
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private inline fun <T> parseArray(
        arr: JSONArray?,
        mapper: (JSONObject, Int) -> T?
    ): List<T> {
        if (arr == null) return emptyList()
        val result = ArrayList<T>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val mapped = mapper(obj, i)
            if (mapped != null) result.add(mapped)
        }
        return result
    }
}
