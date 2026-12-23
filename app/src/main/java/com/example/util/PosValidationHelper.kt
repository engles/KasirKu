package com.example.util

import com.example.data.model.Operator
import com.example.data.model.Product
import com.example.data.model.ProductTransaction
import com.example.data.model.StoreProfile
import com.example.data.model.TransactionLineItem
import java.util.Locale

object SalesReturnHelper {
    const val RETURN_KIND_BARANG = "RETUR_BARANG"
    const val RETURN_KIND_UANG = "RETUR_UANG"

    data class ReturnableInvoiceItem(
        val lineItem: TransactionLineItem,
        val soldQty: Long,
        val alreadyReturnedQty: Long,
        val maxReturnQty: Long
    )

    fun returnKindLabel(returnKind: String): String = when (returnKind) {
        RETURN_KIND_BARANG -> "Retur Barang (Tukar)"
        else -> "Refund Uang"
    }

    fun isGoodsReturn(tx: ProductTransaction): Boolean {
        return tx.txType == "RETUR_PENJUALAN" && tx.priceTierName == RETURN_KIND_BARANG
    }

    fun sourceInvoiceOf(tx: ProductTransaction): String {
        return if (tx.txType == "RETUR_PENJUALAN") tx.discountName.trim() else ""
    }

    fun stockDeltaForLine(tx: ProductTransaction, lineQty: Long): Long {
        val qty = lineQty.coerceAtLeast(0L)
        return when (tx.txType) {
            "PENJUALAN", "RETUR_PEMBELIAN" -> -qty
            "PEMBELIAN" -> qty
            "RETUR_PENJUALAN" -> if (isGoodsReturn(tx)) -qty else qty
            else -> 0L
        }
    }

    fun eligibleSalesInvoices(transactions: List<ProductTransaction>): List<ProductTransaction> {
        return transactions
            .filter { it.txType == "PENJUALAN" && it.items.isNotEmpty() }
            .sortedByDescending { it.epochMillis }
    }

    fun returnableItemsForInvoice(
        invoice: ProductTransaction,
        allTransactions: List<ProductTransaction>
    ): List<ReturnableInvoiceItem> {
        val priorReturns = allTransactions.filter {
            it.txType == "RETUR_PENJUALAN" && sourceInvoiceOf(it).equals(invoice.invoiceNumber, ignoreCase = true)
        }
        val returnedByKey = mutableMapOf<String, Long>()
        priorReturns.forEach { ret ->
            ret.items.forEach { item ->
                val key = itemKey(item)
                returnedByKey[key] = (returnedByKey[key] ?: 0L) + item.quantity.coerceAtLeast(0L)
            }
        }

        val soldGrouped = linkedMapOf<String, TransactionLineItem>()
        invoice.items.forEach { item ->
            val key = itemKey(item)
            val existing = soldGrouped[key]
            if (existing == null) {
                soldGrouped[key] = item
            } else {
                val totalQty = existing.quantity + item.quantity
                soldGrouped[key] = existing.copy(
                    quantity = totalQty,
                    subtotal = existing.unitPrice * totalQty
                )
            }
        }

        return soldGrouped.entries.map { (key, item) ->
            val soldQty = item.quantity.coerceAtLeast(0L)
            val alreadyReturned = (returnedByKey[key] ?: 0L).coerceAtLeast(0L)
            val remaining = (soldQty - alreadyReturned).coerceAtLeast(0L)
            ReturnableInvoiceItem(
                lineItem = item,
                soldQty = soldQty,
                alreadyReturnedQty = alreadyReturned,
                maxReturnQty = remaining
            )
        }
    }

    fun validateSalesReturnAgainstInvoice(
        invoice: ProductTransaction?,
        returnItems: List<TransactionLineItem>,
        allTransactions: List<ProductTransaction>,
        products: List<Product>,
        returnKind: String
    ): String? {
        if (invoice == null) {
            return "Pilih nota / invoice penjualan terlebih dahulu"
        }
        if (invoice.txType != "PENJUALAN") {
            return "Transaksi yang dipilih bukan nota penjualan"
        }
        if (returnItems.isEmpty()) {
            return "Pilih minimal satu barang dari nota untuk diretur"
        }

        val allowedByKey = returnableItemsForInvoice(invoice, allTransactions)
            .associateBy { itemKey(it.lineItem) }

        val requestedByKey = mutableMapOf<String, Long>()
        val nameByKey = mutableMapOf<String, String>()
        returnItems.forEach { line ->
            if (line.quantity <= 0L) {
                return "Jumlah retur ${line.productName} harus lebih dari 0"
            }
            val key = itemKey(line)
            requestedByKey[key] = (requestedByKey[key] ?: 0L) + line.quantity
            nameByKey[key] = line.productName
        }

        for ((key, reqQty) in requestedByKey) {
            val allowed = allowedByKey[key]
                ?: return "${nameByKey[key] ?: "Produk"} tidak ada di nota ${invoice.invoiceNumber}"
            if (allowed.maxReturnQty <= 0L) {
                return "Seluruh stok ${allowed.lineItem.productName} pada nota ${invoice.invoiceNumber} sudah diretur"
            }
            if (reqQty > allowed.maxReturnQty) {
                return "Jumlah retur ${allowed.lineItem.productName} maksimal ${allowed.maxReturnQty} sesuai sisa di nota"
            }
        }

        if (returnKind == RETURN_KIND_BARANG) {
            val stockErr = StockValidationHelper.validateOutgoingItems(
                txType = "RETUR_PENJUALAN",
                items = returnItems,
                products = products,
                returnKind = returnKind
            )
            if (stockErr != null) return stockErr
        }

        return null
    }

    private fun itemKey(item: TransactionLineItem): String {
        return item.productId.ifBlank { item.productName.trim().lowercase(Locale.getDefault()) }
    }
}

object StockValidationHelper {
    fun requiresAvailableStock(txType: String, returnKind: String = ""): Boolean {
        return txType == "PENJUALAN" ||
            txType == "RETUR_PEMBELIAN" ||
            (txType == "RETUR_PENJUALAN" && returnKind == SalesReturnHelper.RETURN_KIND_BARANG)
    }

    fun validateOutgoingItems(
        txType: String,
        items: List<TransactionLineItem>,
        products: List<Product>,
        returnKind: String = ""
    ): String? {
        if (!requiresAvailableStock(txType, returnKind)) return null
        val productMap = products.associateBy { it.id }
        val requestedByProduct = mutableMapOf<String, Long>()
        items.forEach { line ->
            if (line.quantity <= 0L) {
                return "Jumlah ${line.productName} harus lebih dari 0"
            }
            requestedByProduct[line.productId] =
                (requestedByProduct[line.productId] ?: 0L) + line.quantity
        }
        for ((productId, totalQty) in requestedByProduct) {
            val product = productMap[productId]
            if (product != null) {
                if (product.stock <= 0L) {
                    return "Stok ${product.name} habis (0), tidak dapat ditransaksikan"
                }
                if (totalQty > product.stock) {
                    return "Stok ${product.name} tidak mencukupi (tersedia ${product.stock}, diminta $totalQty)"
                }
            }
        }
        return null
    }

    fun canAddProductToSale(
        product: Product,
        currentCartQty: Long
    ): String? {
        if (!product.active) {
            return "Produk ${product.name} sedang nonaktif"
        }
        if (product.stock <= 0L) {
            return "Stok ${product.name} habis (0), tidak dapat ditransaksikan"
        }
        if (currentCartQty + 1L > product.stock) {
            return "Stok ${product.name} hanya tersisa ${product.stock}"
        }
        return null
    }
}

object PinSecurityHelper {
    fun effectivePinForOperator(operator: Operator?, store: StoreProfile): String {
        val opPin = operator?.pinCode?.trim().orEmpty()
        return if (opPin.isNotBlank()) opPin else store.pinHash.trim()
    }

    fun hasAnyConfiguredPin(store: StoreProfile, operators: List<Operator>): Boolean {
        return operators.any { it.active && it.pinCode.isNotBlank() } || store.pinHash.isNotBlank()
    }

    fun shouldLockApp(
        store: StoreProfile,
        operators: List<Operator>,
        isUnlocked: Boolean
    ): Boolean {
        if (!store.pinEnabled || isUnlocked) return false
        return hasAnyConfiguredPin(store, operators)
    }

    fun defaultLockOperator(
        operators: List<Operator>,
        activeOperator: Operator?,
        store: StoreProfile
    ): Operator? {
        val activeOps = operators.filter { it.active }
        if (activeOperator != null && effectivePinForOperator(activeOperator, store).isNotBlank()) {
            return activeOperator
        }
        return activeOps.firstOrNull { effectivePinForOperator(it, store).isNotBlank() }
            ?: activeOperator
            ?: activeOps.firstOrNull()
    }

    fun verifyPin(enteredPin: String, operator: Operator?, store: StoreProfile): Boolean {
        val expected = effectivePinForOperator(operator, store)
        return expected.isNotBlank() && enteredPin == expected
    }
}
