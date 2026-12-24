package com.example.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.*
import com.example.data.repository.PosRepository
import com.example.util.BackupScopeOptions
import com.example.util.DatabaseBackupCodec
import com.example.util.DatabaseBackupPayload
import com.example.util.DeviceInfoHelper
import com.example.util.RestoreExecutionSummary
import com.example.util.RestoreMode
import com.example.util.SalesReturnHelper
import com.example.util.StockValidationHelper
import com.example.util.formatQueueCode
import com.example.util.generateInvoiceNumber
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class CartItem(
    val product: Product,
    val quantity: Long = 1L
)

data class PosRegisterUiState(
    val cart: List<CartItem> = emptyList(),
    val selectedCategory: String = "Semua",
    val searchQuery: String = "",
    val selectedCustomer: Customer? = null,
    val selectedPriceTier: PriceTier? = null,
    val selectedDiscount: DiscountPackage? = null,
    val selectedCashbox: Cashbox? = null,
    val activeOperator: Operator? = null,
    val lastReceipt: ProductTransaction? = null,
    val isSubmitting: Boolean = false,
    val isUnlocked: Boolean = false,
    val statusMessage: String? = null
)

data class BackupRestoreUiState(
    val isExporting: Boolean = false,
    val isRestoring: Boolean = false,
    val previewPayload: DatabaseBackupPayload? = null,
    val previewFileName: String = "",
    val lastRestoreSummary: RestoreExecutionSummary? = null,
    val errorMessage: String? = null
)

class PosViewModel(
    private val repository: PosRepository,
    private val currentUserId: String
) : ViewModel() {

    private val _registerState = MutableStateFlow(PosRegisterUiState())
    val registerState: StateFlow<PosRegisterUiState> = _registerState.asStateFlow()

    private val _backupRestoreState = MutableStateFlow(BackupRestoreUiState())
    val backupRestoreState: StateFlow<BackupRestoreUiState> = _backupRestoreState.asStateFlow()

    val storeProfileState: StateFlow<UiState<StoreProfile>> =
        repository.observeStoreProfile(currentUserId).toUiState("Profil Toko")

    val categoriesState: StateFlow<UiState<List<Category>>> =
        repository.observeCategories(currentUserId).toUiState("Kategori")

    val productsState: StateFlow<UiState<List<Product>>> =
        repository.observeProducts(currentUserId).toUiState("Produk")

    val discountPackagesState: StateFlow<UiState<List<DiscountPackage>>> =
        repository.observeDiscountPackages(currentUserId).toUiState("Paket Diskon")

    val priceTiersState: StateFlow<UiState<List<PriceTier>>> =
        repository.observePriceTiers(currentUserId).toUiState("Level Harga")

    val customersState: StateFlow<UiState<List<Customer>>> =
        repository.observeCustomers(currentUserId).toUiState("Customer")

    val suppliersState: StateFlow<UiState<List<Supplier>>> =
        repository.observeSuppliers(currentUserId).toUiState("Supplier")

    val operatorsState: StateFlow<UiState<List<Operator>>> =
        repository.observeOperators(currentUserId).toUiState("Operator")

    val cashboxesState: StateFlow<UiState<List<Cashbox>>> =
        repository.observeCashboxes(currentUserId).toUiState("Cashbox")

    val cashFlowsState: StateFlow<UiState<List<CashFlow>>> =
        repository.observeCashFlows(currentUserId).toUiState("Arus Uang")

    val productTransactionsState: StateFlow<UiState<List<ProductTransaction>>> =
        repository.observeProductTransactions(currentUserId).toUiState("Transaksi Produk")

    val financialTransactionsState: StateFlow<UiState<List<FinancialTransaction>>> =
        repository.observeFinancialTransactions(currentUserId).toUiState("Transaksi Keuangan")

    val debtsState: StateFlow<UiState<List<DebtRecord>>> =
        repository.observeDebts(currentUserId).toUiState("Hutang Piutang")

    val devicesState: StateFlow<UiState<List<DeviceInfo>>> =
        repository.observeDevices(currentUserId).toUiState("Perangkat")

    init {
        viewModelScope.launch {
            repository.ensureInitialWorkspace()
        }
    }

    private fun <T> Flow<T>.toUiState(label: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w("PosViewModel", "Error observing $label", rootError)
                emit(UiState.Error(rootError.message ?: "Gagal memuat $label"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading
            )

    fun clearMessage() {
        _registerState.update { it.copy(statusMessage = null) }
    }

    fun showMessage(msg: String) {
        _registerState.update { it.copy(statusMessage = msg) }
    }

    fun dismissReceipt() {
        _registerState.update { it.copy(lastReceipt = null) }
    }

    fun showReceipt(tx: ProductTransaction) {
        _registerState.update { it.copy(lastReceipt = tx) }
    }

    fun setUnlocked(unlocked: Boolean) {
        _registerState.update { it.copy(isUnlocked = unlocked) }
    }

    fun setSearchQuery(query: String) {
        _registerState.update { it.copy(searchQuery = query) }
    }

    fun setSelectedCategory(category: String) {
        _registerState.update { it.copy(selectedCategory = category) }
    }

    fun selectCustomer(customer: Customer?) {
        val tiers = (priceTiersState.value as? UiState.Success)?.data.orEmpty()
        val matchedTier = if (customer != null && customer.priceTierId.isNotBlank()) {
            tiers.firstOrNull { it.id == customer.priceTierId }
        } else {
            _registerState.value.selectedPriceTier
        }
        _registerState.update {
            it.copy(selectedCustomer = customer, selectedPriceTier = matchedTier)
        }
    }

    fun selectPriceTier(tier: PriceTier?) {
        _registerState.update { it.copy(selectedPriceTier = tier) }
    }

    fun selectDiscountPackage(pkg: DiscountPackage?) {
        _registerState.update { it.copy(selectedDiscount = pkg) }
    }

    fun selectCashbox(cashbox: Cashbox?) {
        _registerState.update { it.copy(selectedCashbox = cashbox) }
    }

    fun selectOperator(operator: Operator?) {
        _registerState.update { it.copy(activeOperator = operator) }
    }

    fun addProductToCart(product: Product): Boolean {
        val latestProducts = (productsState.value as? UiState.Success)?.data
        val latestProduct = latestProducts?.firstOrNull { it.id == product.id } ?: product
        val existingQty = _registerState.value.cart.firstOrNull { it.product.id == latestProduct.id }?.quantity ?: 0L
        val error = StockValidationHelper.canAddProductToSale(latestProduct, existingQty)
        if (error != null) {
            showMessage(error)
            return false
        }
        _registerState.update { state ->
            val existing = state.cart.firstOrNull { it.product.id == latestProduct.id }
            val nextCart = if (existing != null) {
                state.cart.map {
                    if (it.product.id == latestProduct.id) {
                        it.copy(product = latestProduct, quantity = it.quantity + 1)
                    } else it
                }
            } else {
                state.cart + CartItem(product = latestProduct, quantity = 1L)
            }
            state.copy(cart = nextCart)
        }
        return true
    }

    fun addProductByBarcode(barcodeOrSku: String): Boolean {
        val code = barcodeOrSku.trim()
        if (code.isBlank()) return false
        val products = (productsState.value as? UiState.Success)?.data.orEmpty()
        val match = products.firstOrNull {
            it.barcode.equals(code, ignoreCase = true) || it.sku.equals(code, ignoreCase = true)
        }
        return if (match != null) {
            if (addProductToCart(match)) {
                showMessage("Ditambahkan: ${match.name}")
                true
            } else {
                false
            }
        } else {
            showMessage("Barcode '$code' tidak ditemukan di Data Produk")
            false
        }
    }

    fun updateCartQuantity(productId: String, newQty: Long) {
        val latestProducts = (productsState.value as? UiState.Success)?.data.orEmpty()
        val currentItem = _registerState.value.cart.firstOrNull { it.product.id == productId } ?: return
        val latestProduct = latestProducts.firstOrNull { it.id == productId } ?: currentItem.product

        if (newQty <= 0L) {
            _registerState.update { state ->
                state.copy(cart = state.cart.filterNot { it.product.id == productId })
            }
            return
        }
        if (latestProduct.stock <= 0L) {
            _registerState.update { state ->
                state.copy(
                    cart = state.cart.filterNot { it.product.id == productId },
                    statusMessage = "Stok ${latestProduct.name} habis (0), dihapus dari keranjang"
                )
            }
            return
        }
        val clampedQty = newQty.coerceAtMost(latestProduct.stock)
        if (newQty > latestProduct.stock) {
            showMessage("Maksimal stok ${latestProduct.name} adalah ${latestProduct.stock}")
        }
        _registerState.update { state ->
            val nextCart = state.cart.map {
                if (it.product.id == productId) it.copy(product = latestProduct, quantity = clampedQty) else it
            }
            state.copy(cart = nextCart)
        }
    }

    fun clearCart() {
        _registerState.update {
            it.copy(cart = emptyList(), selectedDiscount = null, selectedCustomer = null)
        }
    }

    fun unitPriceWithTier(basePrice: Double, tier: PriceTier?): Double {
        if (tier == null) return basePrice
        return (basePrice * (1.0 + tier.adjustmentPercent / 100.0)).coerceAtLeast(0.0)
    }

    fun calculateCartTotals(
        state: PosRegisterUiState,
        store: StoreProfile
    ): CartTotals {
        val subtotal = state.cart.sumOf {
            unitPriceWithTier(it.product.sellPrice, state.selectedPriceTier) * it.quantity
        }
        val pkg = state.selectedDiscount
        val discountAmount = if (pkg != null && pkg.active && subtotal >= pkg.minPurchase) {
            if (pkg.discountType == "PERCENT") {
                (subtotal * (pkg.discountValue / 100.0)).coerceAtMost(subtotal)
            } else {
                pkg.discountValue.coerceAtMost(subtotal)
            }
        } else {
            0.0
        }
        val afterDiscount = (subtotal - discountAmount).coerceAtLeast(0.0)
        val taxAmount = if (store.taxPercent > 0.0) afterDiscount * (store.taxPercent / 100.0) else 0.0
        val grandTotal = afterDiscount + taxAmount
        return CartTotals(
            subtotal = subtotal,
            discountAmount = discountAmount,
            taxAmount = taxAmount,
            grandTotal = grandTotal
        )
    }

    fun checkoutSale(
        paymentMethod: String,
        paidAmount: Double,
        notes: String,
        dueDateText: String
    ) {
        val state = _registerState.value
        if (state.cart.isEmpty()) {
            showMessage("Keranjang masih kosong")
            return
        }
        val store = (storeProfileState.value as? UiState.Success)?.data ?: StoreProfile()
        val products = (productsState.value as? UiState.Success)?.data.orEmpty()
        val cashboxes = (cashboxesState.value as? UiState.Success)?.data.orEmpty()
        val operators = (operatorsState.value as? UiState.Success)?.data.orEmpty()

        val activeCashbox = state.selectedCashbox
            ?: cashboxes.firstOrNull { it.defaultBox }
            ?: cashboxes.firstOrNull()

        val activeOp = state.activeOperator
            ?: operators.firstOrNull { it.active }

        val totals = calculateCartTotals(state, store)
        val queueStr = if (store.posMode == "RESTO_ANTRIAN" && store.queueEnabled) {
            formatQueueCode(store.queuePrefix, store.nextQueueNumber)
        } else ""

        val lineItems = state.cart.map { item ->
            val uPrice = unitPriceWithTier(item.product.sellPrice, state.selectedPriceTier)
            TransactionLineItem(
                productId = item.product.id,
                productName = item.product.name,
                barcode = item.product.barcode,
                unitPrice = uPrice,
                costPrice = item.product.buyPrice,
                quantity = item.quantity,
                subtotal = uPrice * item.quantity
            )
        }
        val stockError = StockValidationHelper.validateOutgoingItems("PENJUALAN", lineItems, products)
        if (stockError != null) {
            showMessage(stockError)
            return
        }

        val effectivePaid = if (paymentMethod == "TEMPO") paidAmount.coerceAtMost(totals.grandTotal) else paidAmount
        val change = if (paymentMethod == "TUNAI") (effectivePaid - totals.grandTotal).coerceAtLeast(0.0) else 0.0

        val tx = ProductTransaction(
            invoiceNumber = generateInvoiceNumber("PENJUALAN"),
            txType = "PENJUALAN",
            queueNumber = queueStr,
            contactId = state.selectedCustomer?.id ?: "",
            contactName = state.selectedCustomer?.name ?: "Umum",
            contactPhone = state.selectedCustomer?.phone ?: "",
            operatorName = activeOp?.name ?: "Owner",
            cashboxId = activeCashbox?.id ?: "",
            cashboxName = activeCashbox?.name ?: "",
            priceTierName = state.selectedPriceTier?.name ?: "Reguler",
            discountName = state.selectedDiscount?.name ?: "",
            paymentMethod = paymentMethod,
            subtotal = totals.subtotal,
            discountAmount = totals.discountAmount,
            taxAmount = totals.taxAmount,
            totalAmount = totals.grandTotal,
            paidAmount = effectivePaid,
            changeAmount = change,
            notes = notes,
            items = lineItems,
            epochMillis = System.currentTimeMillis()
        )

        viewModelScope.launch {
            _registerState.update { it.copy(isSubmitting = true) }
            val result = repository.executeProductTransaction(
                tx = tx,
                currentProducts = products,
                currentCashbox = activeCashbox,
                storeProfile = store,
                dueDateText = dueDateText
            )
            result.fold(
                onSuccess = { saved ->
                    _registerState.update {
                        it.copy(
                            cart = emptyList(),
                            selectedDiscount = null,
                            isSubmitting = false,
                            lastReceipt = saved,
                            statusMessage = "Penjualan ${saved.invoiceNumber} berhasil!"
                        )
                    }
                },
                onFailure = { err ->
                    _registerState.update {
                        it.copy(
                            isSubmitting = false,
                            statusMessage = "Gagal memproses penjualan: ${err.localizedMessage}"
                        )
                    }
                }
            )
        }
    }

    fun submitSupplyOrReturnTransaction(
        txType: String,
        contactId: String,
        contactName: String,
        contactPhone: String,
        paymentMethod: String,
        paidAmount: Double,
        notes: String,
        dueDateText: String,
        items: List<TransactionLineItem>,
        cashbox: Cashbox?,
        sourceInvoice: ProductTransaction? = null,
        returnKind: String = ""
    ) {
        if (items.isEmpty()) {
            showMessage("Pilih minimal satu produk")
            return
        }
        val store = (storeProfileState.value as? UiState.Success)?.data ?: StoreProfile()
        val products = (productsState.value as? UiState.Success)?.data.orEmpty()
        val allTransactions = (productTransactionsState.value as? UiState.Success)?.data.orEmpty()

        val validationError = if (txType == "RETUR_PENJUALAN") {
            val effectiveKind = returnKind.ifBlank { SalesReturnHelper.RETURN_KIND_BARANG }
            SalesReturnHelper.validateSalesReturnAgainstInvoice(
                invoice = sourceInvoice,
                returnItems = items,
                allTransactions = allTransactions,
                products = products,
                returnKind = effectiveKind
            )
        } else {
            StockValidationHelper.validateOutgoingItems(txType, items, products)
        }
        if (validationError != null) {
            showMessage(validationError)
            return
        }

        val operators = (operatorsState.value as? UiState.Success)?.data.orEmpty()
        val activeOp = _registerState.value.activeOperator ?: operators.firstOrNull { it.active }
        val total = items.sumOf { it.subtotal }
        val effectiveReturnKind = if (txType == "RETUR_PENJUALAN") {
            returnKind.ifBlank { SalesReturnHelper.RETURN_KIND_BARANG }
        } else ""
        val effectiveNotes = if (txType == "RETUR_PENJUALAN" && sourceInvoice != null) {
            val prefix = "Nota: ${sourceInvoice.invoiceNumber} (${SalesReturnHelper.returnKindLabel(effectiveReturnKind)})"
            if (notes.isBlank()) prefix else "$prefix • ${notes.trim()}"
        } else {
            notes
        }

        val tx = ProductTransaction(
            invoiceNumber = generateInvoiceNumber(txType),
            txType = txType,
            contactId = if (txType == "RETUR_PENJUALAN" && sourceInvoice != null) sourceInvoice.contactId else contactId,
            contactName = (if (txType == "RETUR_PENJUALAN" && sourceInvoice != null) sourceInvoice.contactName else contactName).ifBlank { "Umum" },
            contactPhone = if (txType == "RETUR_PENJUALAN" && sourceInvoice != null) sourceInvoice.contactPhone else contactPhone,
            operatorName = activeOp?.name ?: "Owner",
            cashboxId = cashbox?.id ?: "",
            cashboxName = cashbox?.name ?: "",
            priceTierName = if (txType == "RETUR_PENJUALAN") effectiveReturnKind else "Reguler",
            discountName = if (txType == "RETUR_PENJUALAN") (sourceInvoice?.invoiceNumber ?: "") else "",
            paymentMethod = paymentMethod,
            subtotal = total,
            totalAmount = total,
            paidAmount = when {
                txType == "RETUR_PENJUALAN" && effectiveReturnKind == SalesReturnHelper.RETURN_KIND_BARANG -> 0.0
                paymentMethod == "TEMPO" -> paidAmount
                else -> total
            },
            notes = effectiveNotes,
            items = items,
            epochMillis = System.currentTimeMillis()
        )
        launchMutation("Transaksi berhasil dicatat") {
            repository.executeProductTransaction(tx, products, cashbox, store, dueDateText).map { Unit }
        }
    }

    // Master data & financial actions
    fun saveStoreProfile(profile: StoreProfile) = launchMutation("Pengaturan toko tersimpan") {
        repository.saveStoreProfile(profile)
    }

    fun resetQueueNumber() = launchMutation("Nomor antrian direset ke 001") {
        repository.resetQueueNumber()
    }

    fun syncCurrentDevice(context: Context) {
        viewModelScope.launch {
            val deviceId = DeviceInfoHelper.getOrCreateDeviceId(context)
            val info = DeviceInfoHelper.collectDeviceInfo(context)
            repository.upsertDeviceInfo(deviceId, info)
        }
    }

    fun deleteDevice(deviceId: String) = launchMutation("Perangkat dihapus") {
        repository.deleteDeviceInfo(deviceId)
    }

    fun saveCategory(category: Category) = launchMutation("Kategori tersimpan") {
        repository.saveCategory(category)
    }

    fun deleteCategory(id: String) = launchMutation("Kategori dihapus") {
        repository.deleteCategory(id)
    }

    fun saveProduct(product: Product) = launchMutation("Produk tersimpan") {
        repository.saveProduct(product)
    }

    fun deleteProduct(id: String) = launchMutation("Produk dihapus") {
        repository.deleteProduct(id)
    }

    fun adjustStock(product: Product, newStock: Long, reason: String) = launchMutation("Stok diperbarui") {
        repository.adjustProductStock(product, newStock, reason)
    }

    fun saveDiscountPackage(pkg: DiscountPackage) = launchMutation("Paket diskon tersimpan") {
        repository.saveDiscountPackage(pkg)
    }

    fun deleteDiscountPackage(id: String) = launchMutation("Paket diskon dihapus") {
        repository.deleteDiscountPackage(id)
    }

    fun savePriceTier(tier: PriceTier) = launchMutation("Level harga tersimpan") {
        repository.savePriceTier(tier)
    }

    fun deletePriceTier(id: String) = launchMutation("Level harga dihapus") {
        repository.deletePriceTier(id)
    }

    fun saveCustomer(customer: Customer) = launchMutation("Data customer tersimpan") {
        repository.saveCustomer(customer)
    }

    fun deleteCustomer(id: String) = launchMutation("Customer dihapus") {
        repository.deleteCustomer(id)
    }

    fun saveSupplier(supplier: Supplier) = launchMutation("Data supplier tersimpan") {
        repository.saveSupplier(supplier)
    }

    fun deleteSupplier(id: String) = launchMutation("Supplier dihapus") {
        repository.deleteSupplier(id)
    }

    fun saveOperator(operator: Operator) {
        viewModelScope.launch {
            repository.saveOperator(operator).fold(
                onSuccess = {
                    _registerState.update { state ->
                        val updatedActive = if (state.activeOperator?.id == operator.id && operator.id.isNotBlank()) {
                            operator
                        } else {
                            state.activeOperator
                        }
                        state.copy(
                            activeOperator = updatedActive,
                            statusMessage = "Data operator tersimpan"
                        )
                    }
                },
                onFailure = { err ->
                    showMessage("Gagal: ${err.localizedMessage ?: "Terjadi kesalahan"}")
                }
            )
        }
    }

    fun deleteOperator(id: String) = launchMutation("Operator dihapus") {
        repository.deleteOperator(id)
    }

    fun saveCashbox(cashbox: Cashbox) = launchMutation("Cashbox tersimpan") {
        repository.saveCashbox(cashbox)
    }

    fun deleteCashbox(id: String) = launchMutation("Cashbox dihapus") {
        repository.deleteCashbox(id)
    }

    fun recordFinancialTx(finTx: FinancialTransaction, cashbox: Cashbox) = launchMutation("Transaksi keuangan tercatat") {
        repository.recordFinancialTransaction(finTx, cashbox)
    }

    fun adjustCashboxBalance(cashbox: Cashbox, isAddition: Boolean, amount: Double, note: String) {
        val opName = _registerState.value.activeOperator?.name ?: "Owner"
        launchMutation(if (isAddition) "Saldo ditambahkan" else "Saldo dikurangi") {
            repository.adjustCashboxBalance(cashbox, isAddition, amount, note, opName)
        }
    }

    fun transferCashboxBalance(fromBox: Cashbox, toBox: Cashbox, amount: Double, note: String) {
        val opName = _registerState.value.activeOperator?.name ?: "Owner"
        launchMutation("Pemindahan saldo berhasil") {
            repository.transferCashboxBalance(fromBox, toBox, amount, note, opName)
        }
    }

    fun createDebt(debt: DebtRecord) = launchMutation("Catatan ${debt.kind.lowercase()} tersimpan") {
        repository.createDebt(debt)
    }

    fun payDebtInstallment(debt: DebtRecord, amount: Double, cashbox: Cashbox) {
        val opName = _registerState.value.activeOperator?.name ?: "Owner"
        launchMutation("Pembayaran dicatat") {
            repository.payDebtInstallment(debt, amount, cashbox, opName)
        }
    }

    fun deleteDebt(id: String) = launchMutation("Catatan dihapus") {
        repository.deleteDebt(id)
    }

    fun resetAllData(keepStoreSettings: Boolean) = launchMutation("Data berhasil direset") {
        repository.resetAllStoreData(keepStoreSettings)
    }

    fun importBackupJson(json: String) {
        viewModelScope.launch {
            repository.importBackupJson(json).fold(
                onSuccess = { count -> showMessage("Berhasil memulihkan $count data dari backup") },
                onFailure = { err -> showMessage("Gagal impor backup: ${err.localizedMessage}") }
            )
        }
    }

    suspend fun exportFullBackupJsonString(
        options: BackupScopeOptions = BackupScopeOptions()
    ): Result<String> {
        _backupRestoreState.update { it.copy(isExporting = true, errorMessage = null) }
        val result = repository.fetchFullDatabaseBackup(options).map { payload ->
            DatabaseBackupCodec.encodeBackupJson(payload, options)
        }
        _backupRestoreState.update { state ->
            state.copy(
                isExporting = false,
                errorMessage = result.exceptionOrNull()?.localizedMessage
            )
        }
        return result
    }

    fun loadBackupPreviewFromJson(fileName: String, json: String) {
        DatabaseBackupCodec.decodeBackupJson(json).fold(
            onSuccess = { payload ->
                _backupRestoreState.update {
                    it.copy(
                        previewPayload = payload,
                        previewFileName = fileName.ifBlank { "backup_kasirku.json" },
                        lastRestoreSummary = null,
                        errorMessage = null
                    )
                }
            },
            onFailure = { err ->
                _backupRestoreState.update {
                    it.copy(
                        previewPayload = null,
                        previewFileName = "",
                        errorMessage = err.localizedMessage ?: "File backup JSON tidak valid."
                    )
                }
                showMessage("File backup tidak valid: ${err.localizedMessage}")
            }
        )
    }

    fun clearBackupPreview() {
        _backupRestoreState.update {
            it.copy(previewPayload = null, previewFileName = "", lastRestoreSummary = null, errorMessage = null)
        }
    }

    fun executeRestoreFromPreview(mode: RestoreMode, options: BackupScopeOptions) {
        val payload = _backupRestoreState.value.previewPayload ?: run {
            showMessage("Pilih file backup JSON terlebih dahulu")
            return
        }
        viewModelScope.launch {
            _backupRestoreState.update {
                it.copy(isRestoring = true, errorMessage = null, lastRestoreSummary = null)
            }
            repository.restoreFullDatabase(payload, mode, options).fold(
                onSuccess = { summary ->
                    _backupRestoreState.update {
                        it.copy(
                            isRestoring = false,
                            lastRestoreSummary = summary,
                            errorMessage = null
                        )
                    }
                    showMessage("Restore selesai: ${summary.restoredCount} data dipulihkan")
                },
                onFailure = { err ->
                    _backupRestoreState.update {
                        it.copy(
                            isRestoring = false,
                            errorMessage = err.localizedMessage ?: "Gagal memulihkan database."
                        )
                    }
                    showMessage("Gagal restore database: ${err.localizedMessage}")
                }
            )
        }
    }

    fun buildBackupJsonString(): String {
        val store = (storeProfileState.value as? UiState.Success)?.data ?: StoreProfile()
        val cats = (categoriesState.value as? UiState.Success)?.data.orEmpty()
        val prods = (productsState.value as? UiState.Success)?.data.orEmpty()
        val pkgs = (discountPackagesState.value as? UiState.Success)?.data.orEmpty()
        val tiers = (priceTiersState.value as? UiState.Success)?.data.orEmpty()
        val custs = (customersState.value as? UiState.Success)?.data.orEmpty()
        val supps = (suppliersState.value as? UiState.Success)?.data.orEmpty()
        val ops = (operatorsState.value as? UiState.Success)?.data.orEmpty()
        val boxes = (cashboxesState.value as? UiState.Success)?.data.orEmpty()
        val flows = (cashFlowsState.value as? UiState.Success)?.data.orEmpty()
        val prodTxs = (productTransactionsState.value as? UiState.Success)?.data.orEmpty()
        val finTxs = (financialTransactionsState.value as? UiState.Success)?.data.orEmpty()
        val debts = (debtsState.value as? UiState.Success)?.data.orEmpty()
        return repository.buildBackupJson(
            storeProfile = store,
            categories = cats,
            products = prods,
            discountPackages = pkgs,
            priceTiers = tiers,
            customers = custs,
            suppliers = supps,
            operators = ops,
            cashboxes = boxes,
            cashFlows = flows,
            productTransactions = prodTxs,
            financialTransactions = finTxs,
            debts = debts
        )
    }

    private fun launchMutation(successMsg: String, block: suspend () -> Result<Unit>) {
        viewModelScope.launch {
            block().fold(
                onSuccess = { showMessage(successMsg) },
                onFailure = { err -> showMessage("Gagal: ${err.localizedMessage ?: "Terjadi kesalahan"}") }
            )
        }
    }
}

data class CartTotals(
    val subtotal: Double,
    val discountAmount: Double,
    val taxAmount: Double,
    val grandTotal: Double
)
