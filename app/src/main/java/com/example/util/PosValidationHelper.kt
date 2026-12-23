package com.example.util

import com.example.data.model.Operator
import com.example.data.model.Product
import com.example.data.model.StoreProfile
import com.example.data.model.TransactionLineItem

object StockValidationHelper {
    fun requiresAvailableStock(txType: String): Boolean {
        return txType == "PENJUALAN" || txType == "RETUR_PEMBELIAN"
    }

    fun validateOutgoingItems(
        txType: String,
        items: List<TransactionLineItem>,
        products: List<Product>
    ): String? {
        if (!requiresAvailableStock(txType)) return null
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
