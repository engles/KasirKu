package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties

@Keep
@IgnoreExtraProperties
data class StoreProfile(
    @DocumentId val id: String = "main",
    val userId: String = "",
    val storeName: String = "KasirKu Store",
    val tagline: String = "Solusi Kasir & Inventori Modern",
    val phone: String = "",
    val email: String = "",
    val address: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val taxPercent: Double = 0.0,
    val receiptFooter: String = "Terima kasih telah berbelanja!",
    val queuePrefix: String = "A",
    val nextQueueNumber: Long = 1L,
    val queueEnabled: Boolean = true,
    val posMode: String = "RESTO_ANTRIAN",
    val themeMode: String = "SYSTEM",
    val printerName: String = "",
    val printerAddress: String = "",
    val printerPaperMm: Long = 58L,
    val autoPrint: Boolean = false,
    val pinEnabled: Boolean = false,
    val pinHash: String = "",
    val hiddenMenus: List<String> = emptyList(),
    val roleHiddenMenus: Map<String, List<String>> = emptyMap(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun hiddenMenusForRole(role: String): Set<String> {
        val normalizedRole = if (role in AppMenuCatalog.ROLES) role else "OWNER"
        val roleSpecific = roleHiddenMenus[normalizedRole]
        val base = if (roleSpecific != null) roleSpecific.toSet() else hiddenMenus.toSet()
        return if (normalizedRole == "OWNER") base - AppMenuCatalog.KEY_PENGATURAN else base
    }

    private fun sanitizedRoleHiddenMenus(): Map<String, List<String>> {
        return AppMenuCatalog.ROLES.associateWith { role ->
            val list = roleHiddenMenus[role] ?: if (role == "OWNER") hiddenMenus else emptyList()
            val cleaned = list.distinct().take(40)
            if (role == "OWNER") cleaned.filterNot { it == AppMenuCatalog.KEY_PENGATURAN } else cleaned
        }
    }

    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "storeName" to storeName.ifBlank { "KasirKu Store" }.take(120),
        "tagline" to tagline.take(200),
        "phone" to phone.take(40),
        "email" to email.take(120),
        "address" to address.take(300),
        "latitude" to latitude,
        "longitude" to longitude,
        "taxPercent" to taxPercent.coerceIn(0.0, 100.0),
        "receiptFooter" to receiptFooter.take(300),
        "queuePrefix" to queuePrefix.ifBlank { "A" }.take(10),
        "nextQueueNumber" to nextQueueNumber.coerceIn(1L, 999999L),
        "queueEnabled" to queueEnabled,
        "posMode" to (if (posMode in listOf("RETAIL", "RESTO_ANTRIAN")) posMode else "RESTO_ANTRIAN"),
        "themeMode" to (if (themeMode in listOf("SYSTEM", "LIGHT", "DARK")) themeMode else "SYSTEM"),
        "printerName" to printerName.take(120),
        "printerAddress" to printerAddress.take(64),
        "printerPaperMm" to (if (printerPaperMm == 80L) 80L else 58L),
        "autoPrint" to autoPrint,
        "pinEnabled" to pinEnabled,
        "pinHash" to pinHash.take(128),
        "hiddenMenus" to hiddenMenus.take(40),
        "roleHiddenMenus" to sanitizedRoleHiddenMenus(),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "storeName" to storeName.ifBlank { "KasirKu Store" }.take(120),
        "tagline" to tagline.take(200),
        "phone" to phone.take(40),
        "email" to email.take(120),
        "address" to address.take(300),
        "latitude" to latitude,
        "longitude" to longitude,
        "taxPercent" to taxPercent.coerceIn(0.0, 100.0),
        "receiptFooter" to receiptFooter.take(300),
        "queuePrefix" to queuePrefix.ifBlank { "A" }.take(10),
        "nextQueueNumber" to nextQueueNumber.coerceIn(1L, 999999L),
        "queueEnabled" to queueEnabled,
        "posMode" to (if (posMode in listOf("RETAIL", "RESTO_ANTRIAN")) posMode else "RESTO_ANTRIAN"),
        "themeMode" to (if (themeMode in listOf("SYSTEM", "LIGHT", "DARK")) themeMode else "SYSTEM"),
        "printerName" to printerName.take(120),
        "printerAddress" to printerAddress.take(64),
        "printerPaperMm" to (if (printerPaperMm == 80L) 80L else 58L),
        "autoPrint" to autoPrint,
        "pinEnabled" to pinEnabled,
        "pinHash" to pinHash.take(128),
        "hiddenMenus" to hiddenMenus.take(40),
        "roleHiddenMenus" to sanitizedRoleHiddenMenus(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

object AppMenuCatalog {
    val ROLES = listOf("OWNER", "KASIR", "GUDANG")
    const val KEY_PENGATURAN = "PENGATURAN"

    val transactionMenus = listOf(
        "PENJUALAN" to "Penjualan (Kasir)",
        "RETUR_PENJUALAN" to "Retur Penjualan",
        "PEMBELIAN" to "Pembelian",
        "RETUR_PEMBELIAN" to "Retur Pembelian",
        "PENGELUARAN_UMUM" to "Pengeluaran Umum",
        "PENGELUARAN_PENGIRIMAN" to "Pengeluaran Pengiriman",
        "PEMASUKAN_LAIN" to "Pemasukan Lain-lain",
        "HUTANG" to "Hutang",
        "PIUTANG" to "Piutang"
    )

    val manageMenus = listOf(
        "KATEGORI" to "Kategori Produk",
        "PRODUK" to "Data Produk",
        "STOK" to "Data Stok",
        "PAKET_DISKON" to "Paket Diskon",
        "LEVEL_HARGA" to "Level Harga",
        "CUSTOMER" to "Data Customer",
        "SUPPLIER" to "Data Supplier",
        "OPERATOR" to "Operator (User)",
        "CASHBOX" to "Cashbox",
        "ARUS_UANG" to "Arus Uang"
    )

    val reportAndSettingsMenus = listOf(
        "LAPORAN_HARIAN" to "Laporan Harian",
        "LAPORAN_BULANAN" to "Laporan Bulanan",
        "LAPORAN_TAHUNAN" to "Laporan Tahunan",
        "LAPORAN_SALDO" to "Laporan Saldo",
        "LAPORAN_MUTASI_STOK" to "Laporan Mutasi Stok",
        KEY_PENGATURAN to "Pengaturan Toko"
    )
}

@Keep
@IgnoreExtraProperties
data class Category(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val colorHex: String = "#0B4F3F",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "name" to name.trim().take(80),
        "colorHex" to colorHex.take(16),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "name" to name.trim().take(80),
        "colorHex" to colorHex.take(16),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class Product(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val sku: String = "",
    val barcode: String = "",
    val categoryId: String = "",
    val categoryName: String = "Umum",
    val buyPrice: Double = 0.0,
    val sellPrice: Double = 0.0,
    val stock: Long = 0L,
    val minStock: Long = 5L,
    val unit: String = "Pcs",
    val active: Boolean = true,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "name" to name.trim().take(150),
        "sku" to sku.trim().take(64),
        "barcode" to barcode.trim().take(128),
        "categoryId" to categoryId.take(128),
        "categoryName" to categoryName.ifBlank { "Umum" }.take(80),
        "buyPrice" to buyPrice.coerceAtLeast(0.0),
        "sellPrice" to sellPrice.coerceAtLeast(0.0),
        "stock" to stock.coerceAtLeast(0L),
        "minStock" to minStock.coerceAtLeast(0L),
        "unit" to unit.ifBlank { "Pcs" }.take(32),
        "active" to active,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "name" to name.trim().take(150),
        "sku" to sku.trim().take(64),
        "barcode" to barcode.trim().take(128),
        "categoryId" to categoryId.take(128),
        "categoryName" to categoryName.ifBlank { "Umum" }.take(80),
        "buyPrice" to buyPrice.coerceAtLeast(0.0),
        "sellPrice" to sellPrice.coerceAtLeast(0.0),
        "stock" to stock.coerceAtLeast(0L),
        "minStock" to minStock.coerceAtLeast(0L),
        "unit" to unit.ifBlank { "Pcs" }.take(32),
        "active" to active,
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class DiscountPackage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val discountType: String = "PERCENT",
    val discountValue: Double = 0.0,
    val minPurchase: Double = 0.0,
    val active: Boolean = true,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "name" to name.trim().take(100),
        "discountType" to (if (discountType == "AMOUNT") "AMOUNT" else "PERCENT"),
        "discountValue" to discountValue.coerceAtLeast(0.0),
        "minPurchase" to minPurchase.coerceAtLeast(0.0),
        "active" to active,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "name" to name.trim().take(100),
        "discountType" to (if (discountType == "AMOUNT") "AMOUNT" else "PERCENT"),
        "discountValue" to discountValue.coerceAtLeast(0.0),
        "minPurchase" to minPurchase.coerceAtLeast(0.0),
        "active" to active,
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class PriceTier(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val adjustmentPercent: Double = 0.0,
    val description: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "name" to name.trim().take(80),
        "adjustmentPercent" to adjustmentPercent.coerceIn(-100.0, 1000.0),
        "description" to description.take(200),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "name" to name.trim().take(80),
        "adjustmentPercent" to adjustmentPercent.coerceIn(-100.0, 1000.0),
        "description" to description.take(200),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class Customer(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val phone: String = "",
    val address: String = "",
    val priceTierId: String = "",
    val priceTierName: String = "Reguler",
    val notes: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "name" to name.trim().take(120),
        "phone" to phone.trim().take(40),
        "address" to address.trim().take(300),
        "priceTierId" to priceTierId.take(128),
        "priceTierName" to priceTierName.ifBlank { "Reguler" }.take(80),
        "notes" to notes.trim().take(300),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "name" to name.trim().take(120),
        "phone" to phone.trim().take(40),
        "address" to address.trim().take(300),
        "priceTierId" to priceTierId.take(128),
        "priceTierName" to priceTierName.ifBlank { "Reguler" }.take(80),
        "notes" to notes.trim().take(300),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class Supplier(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val company: String = "",
    val phone: String = "",
    val address: String = "",
    val notes: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "name" to name.trim().take(120),
        "company" to company.trim().take(120),
        "phone" to phone.trim().take(40),
        "address" to address.trim().take(300),
        "notes" to notes.trim().take(300),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "name" to name.trim().take(120),
        "company" to company.trim().take(120),
        "phone" to phone.trim().take(40),
        "address" to address.trim().take(300),
        "notes" to notes.trim().take(300),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class Operator(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val role: String = "KASIR",
    val pinCode: String = "",
    val phone: String = "",
    val active: Boolean = true,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "name" to name.trim().take(100),
        "role" to (if (role in listOf("OWNER", "KASIR", "GUDANG")) role else "KASIR"),
        "pinCode" to pinCode.trim().take(12),
        "phone" to phone.trim().take(40),
        "active" to active,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "name" to name.trim().take(100),
        "role" to (if (role in listOf("OWNER", "KASIR", "GUDANG")) role else "KASIR"),
        "pinCode" to pinCode.trim().take(12),
        "phone" to phone.trim().take(40),
        "active" to active,
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class Cashbox(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val boxType: String = "TUNAI",
    val balance: Double = 0.0,
    val defaultBox: Boolean = false,
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "name" to name.trim().take(100),
        "boxType" to (if (boxType in listOf("TUNAI", "BANK", "EWALLET")) boxType else "TUNAI"),
        "balance" to balance,
        "defaultBox" to defaultBox,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "name" to name.trim().take(100),
        "boxType" to (if (boxType in listOf("TUNAI", "BANK", "EWALLET")) boxType else "TUNAI"),
        "balance" to balance,
        "defaultBox" to defaultBox,
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class CashFlow(
    @DocumentId val id: String = "",
    val userId: String = "",
    val cashboxId: String = "",
    val cashboxName: String = "",
    val flowType: String = "IN",
    val category: String = "",
    val amount: Double = 0.0,
    val note: String = "",
    val referenceId: String = "",
    val operatorName: String = "",
    val epochMillis: Long = System.currentTimeMillis(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "cashboxId" to cashboxId.take(128),
        "cashboxName" to cashboxName.take(100),
        "flowType" to (if (flowType in listOf("IN", "OUT", "TRANSFER_IN", "TRANSFER_OUT")) flowType else "IN"),
        "category" to category.ifBlank { "Transaksi" }.take(100),
        "amount" to amount.coerceAtLeast(0.0),
        "note" to note.take(300),
        "referenceId" to referenceId.take(128),
        "operatorName" to operatorName.take(100),
        "epochMillis" to epochMillis.coerceAtLeast(1L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class TransactionLineItem(
    val productId: String = "",
    val productName: String = "",
    val barcode: String = "",
    val unitPrice: Double = 0.0,
    val costPrice: Double = 0.0,
    val quantity: Long = 1L,
    val subtotal: Double = 0.0
) {
    fun toMap(): Map<String, Any> = mapOf(
        "productId" to productId,
        "productName" to productName,
        "barcode" to barcode,
        "unitPrice" to unitPrice,
        "costPrice" to costPrice,
        "quantity" to quantity,
        "subtotal" to subtotal
    )
}

@Keep
@IgnoreExtraProperties
data class ProductTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val invoiceNumber: String = "",
    val txType: String = "PENJUALAN",
    val queueNumber: String = "",
    val contactId: String = "",
    val contactName: String = "Umum",
    val contactPhone: String = "",
    val operatorName: String = "Admin",
    val cashboxId: String = "",
    val cashboxName: String = "",
    val priceTierName: String = "Reguler",
    val discountName: String = "",
    val paymentMethod: String = "TUNAI",
    val subtotal: Double = 0.0,
    val discountAmount: Double = 0.0,
    val taxAmount: Double = 0.0,
    val totalAmount: Double = 0.0,
    val paidAmount: Double = 0.0,
    val changeAmount: Double = 0.0,
    val notes: String = "",
    val items: List<TransactionLineItem> = emptyList(),
    val epochMillis: Long = System.currentTimeMillis(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "invoiceNumber" to invoiceNumber.take(64),
        "txType" to (if (txType in listOf("PENJUALAN", "RETUR_PENJUALAN", "PEMBELIAN", "RETUR_PEMBELIAN")) txType else "PENJUALAN"),
        "queueNumber" to queueNumber.take(24),
        "contactId" to contactId.take(128),
        "contactName" to contactName.ifBlank { "Umum" }.take(120),
        "contactPhone" to contactPhone.take(40),
        "operatorName" to operatorName.ifBlank { "Admin" }.take(100),
        "cashboxId" to cashboxId.take(128),
        "cashboxName" to cashboxName.take(100),
        "priceTierName" to priceTierName.take(80),
        "discountName" to discountName.take(100),
        "paymentMethod" to (if (paymentMethod in listOf("TUNAI", "QRIS", "TRANSFER", "TEMPO")) paymentMethod else "TUNAI"),
        "subtotal" to subtotal.coerceAtLeast(0.0),
        "discountAmount" to discountAmount.coerceAtLeast(0.0),
        "taxAmount" to taxAmount.coerceAtLeast(0.0),
        "totalAmount" to totalAmount.coerceAtLeast(0.0),
        "paidAmount" to paidAmount.coerceAtLeast(0.0),
        "changeAmount" to changeAmount.coerceAtLeast(0.0),
        "notes" to notes.take(300),
        "items" to items.take(100).map { it.toMap() },
        "epochMillis" to epochMillis.coerceAtLeast(1L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class FinancialTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val txType: String = "PENGELUARAN_UMUM",
    val title: String = "",
    val amount: Double = 0.0,
    val cashboxId: String = "",
    val cashboxName: String = "",
    val operatorName: String = "Admin",
    val notes: String = "",
    val epochMillis: Long = System.currentTimeMillis(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "txType" to (if (txType in listOf("PENGELUARAN_UMUM", "PENGELUARAN_PENGIRIMAN", "PEMASUKAN_LAIN")) txType else "PENGELUARAN_UMUM"),
        "title" to title.trim().take(150),
        "amount" to amount.coerceAtLeast(1.0),
        "cashboxId" to cashboxId.take(128),
        "cashboxName" to cashboxName.take(100),
        "operatorName" to operatorName.ifBlank { "Admin" }.take(100),
        "notes" to notes.take(300),
        "epochMillis" to epochMillis.coerceAtLeast(1L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class DebtRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val kind: String = "PIUTANG",
    val contactId: String = "",
    val contactName: String = "",
    val contactPhone: String = "",
    val totalAmount: Double = 0.0,
    val paidAmount: Double = 0.0,
    val status: String = "BELUM_LUNAS",
    val dueDateText: String = "",
    val notes: String = "",
    val referenceInvoice: String = "",
    val epochMillis: Long = System.currentTimeMillis(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    val remainingAmount: Double get() = (totalAmount - paidAmount).coerceAtLeast(0.0)

    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "kind" to (if (kind == "HUTANG") "HUTANG" else "PIUTANG"),
        "contactId" to contactId.take(128),
        "contactName" to contactName.trim().take(120),
        "contactPhone" to contactPhone.trim().take(40),
        "totalAmount" to totalAmount.coerceAtLeast(1.0),
        "paidAmount" to paidAmount.coerceIn(0.0, totalAmount.coerceAtLeast(1.0)),
        "status" to (if (status in listOf("BELUM_LUNAS", "CICILAN", "LUNAS")) status else "BELUM_LUNAS"),
        "dueDateText" to dueDateText.take(40),
        "notes" to notes.take(300),
        "referenceInvoice" to referenceInvoice.take(64),
        "epochMillis" to epochMillis.coerceAtLeast(1L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

@Keep
@IgnoreExtraProperties
data class DeviceInfo(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceName: String = "",
    val deviceType: String = "Handphone",
    val manufacturer: String = "",
    val model: String = "",
    val osName: String = "Android",
    val osVersion: String = "",
    val sdkInt: Long = 1L,
    val appVersion: String = "1.0",
    val lastSeenEpochMillis: Long = System.currentTimeMillis(),
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
) {
    fun toCreateMap(uid: String): Map<String, Any> = mapOf(
        "userId" to uid,
        "deviceName" to deviceName.ifBlank { "Perangkat Android" }.take(150),
        "deviceType" to deviceType.ifBlank { "Handphone" }.take(100),
        "manufacturer" to manufacturer.take(80),
        "model" to model.take(100),
        "osName" to osName.ifBlank { "Android" }.take(40),
        "osVersion" to osVersion.ifBlank { "Android" }.take(80),
        "sdkInt" to sdkInt.coerceIn(1L, 200L),
        "appVersion" to appVersion.take(40),
        "lastSeenEpochMillis" to lastSeenEpochMillis.coerceAtLeast(1L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )

    fun toUpdateMap(): Map<String, Any> = mapOf(
        "deviceName" to deviceName.ifBlank { "Perangkat Android" }.take(150),
        "deviceType" to deviceType.ifBlank { "Handphone" }.take(100),
        "manufacturer" to manufacturer.take(80),
        "model" to model.take(100),
        "osName" to osName.ifBlank { "Android" }.take(40),
        "osVersion" to osVersion.ifBlank { "Android" }.take(80),
        "sdkInt" to sdkInt.coerceIn(1L, 200L),
        "appVersion" to appVersion.take(40),
        "lastSeenEpochMillis" to lastSeenEpochMillis.coerceAtLeast(1L),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}
