package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.*
import com.example.util.BackupScopeOptions
import com.example.util.DatabaseBackupCodec
import com.example.util.DatabaseBackupPayload
import com.example.util.RestoreExecutionSummary
import com.example.util.RestoreMode
import com.example.util.SalesReturnHelper
import com.example.util.StockValidationHelper
import com.example.util.generateInvoiceNumber
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class PosRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Pengguna harus masuk dengan Google terlebih dahulu.")
    }

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    private fun <T> observeCollection(
        uid: String,
        collectionName: String,
        clazz: Class<T>,
        orderByField: String? = null,
        descending: Boolean = false
    ): Flow<List<T>> = flow {
        val baseCol = userDoc(uid).collection(collectionName)
        val query: Query = if (orderByField != null) {
            baseCol.orderBy(
                orderByField,
                if (descending) Query.Direction.DESCENDING else Query.Direction.ASCENDING
            )
        } else {
            baseCol
        }
        val path = "users/$uid/$collectionName"
        emitAll(
            query.snapshots()
                .map { snapshot -> snapshot.toObjects(clazz, ServerTimestampBehavior.ESTIMATE) }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeStoreProfile(uid: String): Flow<StoreProfile> = flow {
        val docRef = userDoc(uid).collection("store_profile").document("main")
        emitAll(
            docRef.snapshots()
                .map { snap ->
                    snap.toObject(StoreProfile::class.java, ServerTimestampBehavior.ESTIMATE)
                        ?: StoreProfile(userId = uid)
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, docRef.path)
                    }
                    throw error
                }
        )
    }

    fun observeCategories(uid: String) =
        observeCollection(uid, "categories", Category::class.java, "name", false)

    fun observeProducts(uid: String) =
        observeCollection(uid, "products", Product::class.java, "name", false)

    fun observeDiscountPackages(uid: String) =
        observeCollection(uid, "discount_packages", DiscountPackage::class.java, "name", false)

    fun observePriceTiers(uid: String) =
        observeCollection(uid, "price_tiers", PriceTier::class.java, "name", false)

    fun observeCustomers(uid: String) =
        observeCollection(uid, "customers", Customer::class.java, "name", false)

    fun observeSuppliers(uid: String) =
        observeCollection(uid, "suppliers", Supplier::class.java, "name", false)

    fun observeOperators(uid: String) =
        observeCollection(uid, "operators", Operator::class.java, "name", false)

    fun observeCashboxes(uid: String) =
        observeCollection(uid, "cashboxes", Cashbox::class.java, "name", false)

    fun observeCashFlows(uid: String) =
        observeCollection(uid, "cash_flows", CashFlow::class.java, "epochMillis", true)

    fun observeProductTransactions(uid: String) =
        observeCollection(uid, "product_transactions", ProductTransaction::class.java, "epochMillis", true)

    fun observeFinancialTransactions(uid: String) =
        observeCollection(uid, "financial_transactions", FinancialTransaction::class.java, "epochMillis", true)

    fun observeDebts(uid: String) =
        observeCollection(uid, "debts", DebtRecord::class.java, "epochMillis", true)

    fun observeDevices(uid: String) =
        observeCollection(uid, "device", DeviceInfo::class.java, "lastSeenEpochMillis", true)

    suspend fun ensureInitialWorkspace(): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Belum login"))
        val profileRef = userDoc(uid).collection("store_profile").document("main")
        return try {
            val profileSnap = profileRef.get().await()
            if (!profileSnap.exists()) {
                val batch = db.batch()
                val defaultProfile = StoreProfile(
                    userId = uid,
                    storeName = "Toko KasirKu",
                    tagline = "Cepat, Rapi, Terpercaya",
                    email = auth.currentUser?.email ?: ""
                )
                batch.set(profileRef, defaultProfile.toCreateMap(uid))

                val cashboxRef = userDoc(uid).collection("cashboxes").document("kas_utama")
                batch.set(
                    cashboxRef,
                    Cashbox(
                        userId = uid,
                        name = "Kas Laci Utama",
                        boxType = "TUNAI",
                        balance = 0.0,
                        defaultBox = true
                    ).toCreateMap(uid)
                )

                val tierRef = userDoc(uid).collection("price_tiers").document("reguler")
                batch.set(
                    tierRef,
                    PriceTier(
                        userId = uid,
                        name = "Reguler",
                        adjustmentPercent = 0.0,
                        description = "Harga jual standar"
                    ).toCreateMap(uid)
                )

                val opRef = userDoc(uid).collection("operators").document("owner_default")
                batch.set(
                    opRef,
                    Operator(
                        userId = uid,
                        name = auth.currentUser?.displayName?.takeIf { it.isNotBlank() } ?: "Owner",
                        role = "OWNER",
                        active = true
                    ).toCreateMap(uid)
                )
                batch.commit().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, profileRef.path)
            Result.failure(e)
        }
    }

    suspend fun saveStoreProfile(profile: StoreProfile): Result<Unit> {
        var path = "users/unauthenticated/store_profile/main"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("store_profile").document("main")
            path = docRef.path
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(profile.toUpdateMap()).await()
            } else {
                docRef.set(profile.toCreateMap(uid)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun resetQueueNumber(): Result<Unit> {
        var path = "users/unauthenticated/store_profile/main"
        return try {
            val uid = requireUserId()
            val docRef = userDoc(uid).collection("store_profile").document("main")
            path = docRef.path
            docRef.update(
                mapOf(
                    "nextQueueNumber" to 1L,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun upsertDeviceInfo(deviceId: String, info: DeviceInfo): Result<Unit> {
        var path = "users/unauthenticated/device/$deviceId"
        return try {
            val uid = requireUserId()
            require(deviceId.isNotBlank()) { "ID perangkat tidak boleh kosong" }
            val docRef = userDoc(uid).collection("device").document(deviceId)
            path = docRef.path
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(info.toUpdateMap()).await()
            } else {
                docRef.set(info.toCreateMap(uid)).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteDeviceInfo(deviceId: String): Result<Unit> = deleteGeneric("device", deviceId)

    // Generic CRUD helpers for master data
    suspend fun saveCategory(category: Category): Result<Unit> = saveGeneric(
        collection = "categories",
        docId = category.id,
        createMap = { uid -> category.toCreateMap(uid) },
        updateMap = { category.toUpdateMap() }
    )

    suspend fun deleteCategory(categoryId: String): Result<Unit> = deleteGeneric("categories", categoryId)

    suspend fun saveProduct(product: Product): Result<Unit> = saveGeneric(
        collection = "products",
        docId = product.id,
        createMap = { uid -> product.toCreateMap(uid) },
        updateMap = { product.toUpdateMap() }
    )

    suspend fun deleteProduct(productId: String): Result<Unit> = deleteGeneric("products", productId)

    suspend fun adjustProductStock(product: Product, newStock: Long, reason: String): Result<Unit> {
        var path = "users/unauthenticated/products/${product.id}"
        return try {
            val uid = requireUserId()
            require(product.id.isNotBlank()) { "ID produk tidak valid" }
            val safeStock = newStock.coerceAtLeast(0L)
            val docRef = userDoc(uid).collection("products").document(product.id)
            path = docRef.path
            docRef.update(
                mapOf(
                    "stock" to safeStock,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveDiscountPackage(pkg: DiscountPackage): Result<Unit> = saveGeneric(
        collection = "discount_packages",
        docId = pkg.id,
        createMap = { uid -> pkg.toCreateMap(uid) },
        updateMap = { pkg.toUpdateMap() }
    )

    suspend fun deleteDiscountPackage(id: String): Result<Unit> = deleteGeneric("discount_packages", id)

    suspend fun savePriceTier(tier: PriceTier): Result<Unit> = saveGeneric(
        collection = "price_tiers",
        docId = tier.id,
        createMap = { uid -> tier.toCreateMap(uid) },
        updateMap = { tier.toUpdateMap() }
    )

    suspend fun deletePriceTier(id: String): Result<Unit> = deleteGeneric("price_tiers", id)

    suspend fun saveCustomer(customer: Customer): Result<Unit> = saveGeneric(
        collection = "customers",
        docId = customer.id,
        createMap = { uid -> customer.toCreateMap(uid) },
        updateMap = { customer.toUpdateMap() }
    )

    suspend fun deleteCustomer(id: String): Result<Unit> = deleteGeneric("customers", id)

    suspend fun saveSupplier(supplier: Supplier): Result<Unit> = saveGeneric(
        collection = "suppliers",
        docId = supplier.id,
        createMap = { uid -> supplier.toCreateMap(uid) },
        updateMap = { supplier.toUpdateMap() }
    )

    suspend fun deleteSupplier(id: String): Result<Unit> = deleteGeneric("suppliers", id)

    suspend fun saveOperator(operator: Operator): Result<Unit> = saveGeneric(
        collection = "operators",
        docId = operator.id,
        createMap = { uid -> operator.toCreateMap(uid) },
        updateMap = { operator.toUpdateMap() }
    )

    suspend fun deleteOperator(id: String): Result<Unit> = deleteGeneric("operators", id)

    suspend fun saveCashbox(cashbox: Cashbox): Result<Unit> = saveGeneric(
        collection = "cashboxes",
        docId = cashbox.id,
        createMap = { uid -> cashbox.toCreateMap(uid) },
        updateMap = { cashbox.toUpdateMap() }
    )

    suspend fun deleteCashbox(id: String): Result<Unit> = deleteGeneric("cashboxes", id)

    suspend fun executeProductTransaction(
        tx: ProductTransaction,
        currentProducts: List<Product>,
        currentCashbox: Cashbox?,
        storeProfile: StoreProfile,
        dueDateText: String = ""
    ): Result<ProductTransaction> {
        var path = "users/unauthenticated/product_transactions"
        return try {
            val uid = requireUserId()
            require(tx.items.isNotEmpty()) { "Daftar produk tidak boleh kosong" }
            val stockError = StockValidationHelper.validateOutgoingItems(
                txType = tx.txType,
                items = tx.items,
                products = currentProducts,
                returnKind = tx.priceTierName
            )
            if (stockError != null) {
                throw IllegalStateException(stockError)
            }
            val batch = db.batch()
            val txRef = userDoc(uid).collection("product_transactions").document()
            path = txRef.path

            val finalInvoice = tx.invoiceNumber.ifBlank { generateInvoiceNumber(tx.txType) }
            val finalTx = tx.copy(
                id = txRef.id,
                userId = uid,
                invoiceNumber = finalInvoice
            )
            batch.set(txRef, finalTx.toCreateMap(uid))

            // 1. Update stock per product
            val productMap = currentProducts.associateBy { it.id }
            val deltaByProductId = mutableMapOf<String, Long>()
            finalTx.items.forEach { line ->
                val delta = SalesReturnHelper.stockDeltaForLine(finalTx, line.quantity)
                deltaByProductId[line.productId] = (deltaByProductId[line.productId] ?: 0L) + delta
            }
            deltaByProductId.forEach { (productId, totalDelta) ->
                val prod = productMap[productId]
                if (prod != null) {
                    val updatedStock = (prod.stock + totalDelta).coerceAtLeast(0L)
                    val prodRef = userDoc(uid).collection("products").document(prod.id)
                    batch.update(
                        prodRef,
                        mapOf(
                            "stock" to updatedStock,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }

            // 2. Cashbox & CashFlow OR DebtRecord (when TEMPO)
            val isGoodsReturn = SalesReturnHelper.isGoodsReturn(finalTx)
            if (tx.paymentMethod == "TEMPO" && (tx.txType == "PENJUALAN" || tx.txType == "PEMBELIAN")) {
                val debtRef = userDoc(uid).collection("debts").document()
                val debtKind = if (tx.txType == "PENJUALAN") "PIUTANG" else "HUTANG"
                val paidNow = tx.paidAmount.coerceIn(0.0, tx.totalAmount)
                val status = when {
                    paidNow >= tx.totalAmount -> "LUNAS"
                    paidNow > 0.0 -> "CICILAN"
                    else -> "BELUM_LUNAS"
                }
                val debt = DebtRecord(
                    userId = uid,
                    kind = debtKind,
                    contactId = tx.contactId,
                    contactName = tx.contactName.ifBlank { "Kontak" },
                    contactPhone = tx.contactPhone,
                    totalAmount = tx.totalAmount.coerceAtLeast(1.0),
                    paidAmount = paidNow,
                    status = status,
                    dueDateText = dueDateText,
                    notes = "Dari transaksi $finalInvoice",
                    referenceInvoice = finalInvoice,
                    epochMillis = tx.epochMillis
                )
                batch.set(debtRef, debt.toCreateMap(uid))

                if (paidNow > 0 && currentCashbox != null) {
                    val isInflow = tx.txType == "PENJUALAN"
                    val cashDelta = if (isInflow) paidNow else -paidNow
                    val boxRef = userDoc(uid).collection("cashboxes").document(currentCashbox.id)
                    batch.update(
                        boxRef,
                        mapOf(
                            "balance" to (currentCashbox.balance + cashDelta),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                    val flowRef = userDoc(uid).collection("cash_flows").document()
                    batch.set(
                        flowRef,
                        CashFlow(
                            userId = uid,
                            cashboxId = currentCashbox.id,
                            cashboxName = currentCashbox.name,
                            flowType = if (isInflow) "IN" else "OUT",
                            category = "DP ${tx.txType.replace('_', ' ')}",
                            amount = paidNow,
                            note = "$finalInvoice - ${tx.contactName}",
                            referenceId = txRef.id,
                            operatorName = tx.operatorName,
                            epochMillis = tx.epochMillis
                        ).toCreateMap(uid)
                    )
                }
            } else if (!isGoodsReturn && currentCashbox != null && tx.totalAmount > 0) {
                val isInflow = tx.txType == "PENJUALAN" || tx.txType == "RETUR_PEMBELIAN"
                val cashDelta = if (isInflow) tx.totalAmount else -tx.totalAmount
                val boxRef = userDoc(uid).collection("cashboxes").document(currentCashbox.id)
                batch.update(
                    boxRef,
                    mapOf(
                        "balance" to (currentCashbox.balance + cashDelta),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                val flowRef = userDoc(uid).collection("cash_flows").document()
                batch.set(
                    flowRef,
                    CashFlow(
                        userId = uid,
                        cashboxId = currentCashbox.id,
                        cashboxName = currentCashbox.name,
                        flowType = if (isInflow) "IN" else "OUT",
                        category = tx.txType.replace('_', ' '),
                        amount = tx.totalAmount,
                        note = "$finalInvoice - ${tx.contactName}",
                        referenceId = txRef.id,
                        operatorName = tx.operatorName,
                        epochMillis = tx.epochMillis
                    ).toCreateMap(uid)
                )
            }

            // 3. Increment queue number on PENJUALAN if queueEnabled
            if (tx.txType == "PENJUALAN" && tx.queueNumber.isNotBlank()) {
                val profileRef = userDoc(uid).collection("store_profile").document("main")
                val nextNum = (storeProfile.nextQueueNumber + 1L).coerceIn(1L, 999999L)
                batch.update(
                    profileRef,
                    mapOf(
                        "nextQueueNumber" to nextNum,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            Result.success(finalTx)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordFinancialTransaction(
        finTx: FinancialTransaction,
        cashbox: Cashbox
    ): Result<Unit> {
        var path = "users/unauthenticated/financial_transactions"
        return try {
            val uid = requireUserId()
            require(finTx.title.isNotBlank()) { "Judul transaksi tidak boleh kosong" }
            require(finTx.amount > 0) { "Nominal harus lebih dari 0" }
            val batch = db.batch()
            val txRef = userDoc(uid).collection("financial_transactions").document()
            path = txRef.path
            batch.set(txRef, finTx.copy(cashboxId = cashbox.id, cashboxName = cashbox.name).toCreateMap(uid))

            val isInflow = finTx.txType == "PEMASUKAN_LAIN"
            val newBalance = cashbox.balance + if (isInflow) finTx.amount else -finTx.amount
            val boxRef = userDoc(uid).collection("cashboxes").document(cashbox.id)
            batch.update(
                boxRef,
                mapOf(
                    "balance" to newBalance,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val flowRef = userDoc(uid).collection("cash_flows").document()
            batch.set(
                flowRef,
                CashFlow(
                    userId = uid,
                    cashboxId = cashbox.id,
                    cashboxName = cashbox.name,
                    flowType = if (isInflow) "IN" else "OUT",
                    category = finTx.txType.replace('_', ' '),
                    amount = finTx.amount,
                    note = finTx.title,
                    referenceId = txRef.id,
                    operatorName = finTx.operatorName,
                    epochMillis = finTx.epochMillis
                ).toCreateMap(uid)
            )

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun adjustCashboxBalance(
        cashbox: Cashbox,
        isAddition: Boolean,
        amount: Double,
        note: String,
        operatorName: String
    ): Result<Unit> {
        var path = "users/unauthenticated/cashboxes/${cashbox.id}"
        return try {
            val uid = requireUserId()
            require(amount > 0) { "Nominal saldo harus lebih dari 0" }
            val batch = db.batch()
            val boxRef = userDoc(uid).collection("cashboxes").document(cashbox.id)
            path = boxRef.path
            val delta = if (isAddition) amount else -amount
            batch.update(
                boxRef,
                mapOf(
                    "balance" to (cashbox.balance + delta),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val flowRef = userDoc(uid).collection("cash_flows").document()
            batch.set(
                flowRef,
                CashFlow(
                    userId = uid,
                    cashboxId = cashbox.id,
                    cashboxName = cashbox.name,
                    flowType = if (isAddition) "IN" else "OUT",
                    category = if (isAddition) "Penambahan Saldo" else "Pengurangan Saldo",
                    amount = amount,
                    note = note.ifBlank { if (isAddition) "Tambah modal kas" else "Tarik kas" },
                    operatorName = operatorName,
                    epochMillis = System.currentTimeMillis()
                ).toCreateMap(uid)
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun transferCashboxBalance(
        fromBox: Cashbox,
        toBox: Cashbox,
        amount: Double,
        note: String,
        operatorName: String
    ): Result<Unit> {
        var path = "users/unauthenticated/cashboxes/${fromBox.id}"
        return try {
            val uid = requireUserId()
            require(fromBox.id != toBox.id) { "Pilih cashbox tujuan yang berbeda" }
            require(amount > 0) { "Nominal pemindahan harus lebih dari 0" }
            val batch = db.batch()
            val now = System.currentTimeMillis()

            val fromRef = userDoc(uid).collection("cashboxes").document(fromBox.id)
            path = fromRef.path
            batch.update(
                fromRef,
                mapOf(
                    "balance" to (fromBox.balance - amount),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val toRef = userDoc(uid).collection("cashboxes").document(toBox.id)
            batch.update(
                toRef,
                mapOf(
                    "balance" to (toBox.balance + amount),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val outFlow = userDoc(uid).collection("cash_flows").document()
            batch.set(
                outFlow,
                CashFlow(
                    userId = uid,
                    cashboxId = fromBox.id,
                    cashboxName = fromBox.name,
                    flowType = "TRANSFER_OUT",
                    category = "Pemindahan Saldo",
                    amount = amount,
                    note = "Ke ${toBox.name}${if (note.isNotBlank()) " - $note" else ""}",
                    operatorName = operatorName,
                    epochMillis = now
                ).toCreateMap(uid)
            )

            val inFlow = userDoc(uid).collection("cash_flows").document()
            batch.set(
                inFlow,
                CashFlow(
                    userId = uid,
                    cashboxId = toBox.id,
                    cashboxName = toBox.name,
                    flowType = "TRANSFER_IN",
                    category = "Pemindahan Saldo",
                    amount = amount,
                    note = "Dari ${fromBox.name}${if (note.isNotBlank()) " - $note" else ""}",
                    operatorName = operatorName,
                    epochMillis = now + 1
                ).toCreateMap(uid)
            )

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun createDebt(debt: DebtRecord): Result<Unit> = saveGeneric(
        collection = "debts",
        docId = "",
        createMap = { uid -> debt.toCreateMap(uid) },
        updateMap = { emptyMap() }
    )

    suspend fun payDebtInstallment(
        debt: DebtRecord,
        payAmount: Double,
        cashbox: Cashbox,
        operatorName: String
    ): Result<Unit> {
        var path = "users/unauthenticated/debts/${debt.id}"
        return try {
            val uid = requireUserId()
            require(debt.id.isNotBlank()) { "ID hutang/piutang tidak valid" }
            require(payAmount > 0 && payAmount <= debt.remainingAmount + 0.01) {
                "Nominal bayar harus antara 1 dan ${debt.remainingAmount.toLong()}"
            }
            val newPaid = (debt.paidAmount + payAmount).coerceAtMost(debt.totalAmount)
            val newStatus = if (newPaid >= debt.totalAmount - 0.01) "LUNAS" else "CICILAN"
            val finalPaid = if (newStatus == "LUNAS") debt.totalAmount else newPaid

            val batch = db.batch()
            val debtRef = userDoc(uid).collection("debts").document(debt.id)
            path = debtRef.path
            batch.update(
                debtRef,
                mapOf(
                    "paidAmount" to finalPaid,
                    "status" to newStatus,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val isReceivable = debt.kind == "PIUTANG"
            val cashDelta = if (isReceivable) payAmount else -payAmount
            val boxRef = userDoc(uid).collection("cashboxes").document(cashbox.id)
            batch.update(
                boxRef,
                mapOf(
                    "balance" to (cashbox.balance + cashDelta),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val flowRef = userDoc(uid).collection("cash_flows").document()
            batch.set(
                flowRef,
                CashFlow(
                    userId = uid,
                    cashboxId = cashbox.id,
                    cashboxName = cashbox.name,
                    flowType = if (isReceivable) "IN" else "OUT",
                    category = if (isReceivable) "Pelunasan Piutang" else "Pembayaran Hutang",
                    amount = payAmount,
                    note = "${debt.contactName}${if (debt.referenceInvoice.isNotBlank()) " (${debt.referenceInvoice})" else ""}",
                    referenceId = debt.id,
                    operatorName = operatorName,
                    epochMillis = System.currentTimeMillis()
                ).toCreateMap(uid)
            )

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteDebt(id: String): Result<Unit> = deleteGeneric("debts", id)

    suspend fun resetAllStoreData(keepStoreSettings: Boolean): Result<Unit> {
        return try {
            val uid = requireUserId()
            val collections = mutableListOf(
                "categories",
                "products",
                "discount_packages",
                "price_tiers",
                "customers",
                "suppliers",
                "operators",
                "cashboxes",
                "cash_flows",
                "product_transactions",
                "financial_transactions",
                "debts"
            )
            if (!keepStoreSettings) {
                collections.add("store_profile")
            }

            val refsToDelete = mutableListOf<com.google.firebase.firestore.DocumentReference>()
            for (col in collections) {
                val snap = userDoc(uid).collection(col).get().await()
                snap.documents.forEach { refsToDelete.add(it.reference) }
            }

            refsToDelete.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { batch.delete(it) }
                batch.commit().await()
            }

            ensureInitialWorkspace()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "users/${auth.currentUser?.uid}/reset")
            Result.failure(e)
        }
    }

    suspend fun fetchFullDatabaseBackup(
        options: BackupScopeOptions = BackupScopeOptions()
    ): Result<DatabaseBackupPayload> {
        var currentPath = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val userRef = userDoc(uid)

            val storeProfile = if (options.includeStoreProfile) {
                currentPath = "users/$uid/store_profile/main"
                val snap = userRef.collection("store_profile").document("main").get().await()
                snap.toObject(StoreProfile::class.java, ServerTimestampBehavior.ESTIMATE)
                    ?: StoreProfile(userId = uid)
            } else {
                null
            }

            suspend fun <T> fetchList(col: String, clazz: Class<T>): List<T> {
                currentPath = "users/$uid/$col"
                return userRef.collection(col).get().await()
                    .toObjects(clazz, ServerTimestampBehavior.ESTIMATE)
            }

            val categories = if (options.includeMasterData) fetchList("categories", Category::class.java) else emptyList()
            val products = if (options.includeMasterData) fetchList("products", Product::class.java) else emptyList()
            val discountPackages = if (options.includeMasterData) fetchList("discount_packages", DiscountPackage::class.java) else emptyList()
            val priceTiers = if (options.includeMasterData) fetchList("price_tiers", PriceTier::class.java) else emptyList()
            val customers = if (options.includeMasterData) fetchList("customers", Customer::class.java) else emptyList()
            val suppliers = if (options.includeMasterData) fetchList("suppliers", Supplier::class.java) else emptyList()
            val operators = if (options.includeMasterData) fetchList("operators", Operator::class.java) else emptyList()

            val cashboxes = if (options.includeFinance) fetchList("cashboxes", Cashbox::class.java) else emptyList()
            val cashFlows = if (options.includeFinance) fetchList("cash_flows", CashFlow::class.java) else emptyList()
            val financialTransactions = if (options.includeFinance) fetchList("financial_transactions", FinancialTransaction::class.java) else emptyList()
            val debts = if (options.includeFinance) fetchList("debts", DebtRecord::class.java) else emptyList()

            val productTransactions = if (options.includeTransactions) fetchList("product_transactions", ProductTransaction::class.java) else emptyList()

            Result.success(
                DatabaseBackupPayload(
                    version = 2,
                    exportedAt = System.currentTimeMillis(),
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, currentPath)
            Result.failure(e)
        }
    }

    suspend fun restoreFullDatabase(
        payload: DatabaseBackupPayload,
        mode: RestoreMode,
        options: BackupScopeOptions = BackupScopeOptions()
    ): Result<RestoreExecutionSummary> {
        var currentPath = "users/unauthenticated/restore"
        return try {
            val uid = requireUserId()
            val userRef = userDoc(uid)
            val details = linkedMapOf<String, Int>()
            var skippedCount = 0

            val collectionsToProcess = mutableListOf<String>()
            if (options.includeStoreProfile && payload.storeProfile != null) {
                collectionsToProcess.add("store_profile")
            }
            if (options.includeMasterData) {
                collectionsToProcess.addAll(
                    listOf(
                        "categories",
                        "products",
                        "discount_packages",
                        "price_tiers",
                        "customers",
                        "suppliers",
                        "operators"
                    )
                )
            }
            if (options.includeFinance) {
                collectionsToProcess.addAll(
                    listOf("cashboxes", "cash_flows", "financial_transactions", "debts")
                )
            }
            if (options.includeTransactions) {
                collectionsToProcess.add("product_transactions")
            }

            if (collectionsToProcess.isEmpty()) {
                return Result.failure(IllegalArgumentException("Pilih minimal satu bagian data untuk dipulihkan."))
            }

            val existingIdsByCollection = mutableMapOf<String, Set<String>>()

            if (mode == RestoreMode.REPLACE_ALL) {
                val refsToDelete = mutableListOf<DocumentReference>()
                for (col in collectionsToProcess) {
                    currentPath = "users/$uid/$col"
                    val snap = userRef.collection(col).get().await()
                    snap.documents.forEach { refsToDelete.add(it.reference) }
                }
                refsToDelete.chunked(400).forEach { chunk ->
                    val batch = db.batch()
                    chunk.forEach { batch.delete(it) }
                    batch.commit().await()
                }
            } else {
                for (col in collectionsToProcess) {
                    currentPath = "users/$uid/$col"
                    val snap = userRef.collection(col).get().await()
                    existingIdsByCollection[col] = snap.documents.map { it.id }.toSet()
                }
            }

            val setWrites = mutableListOf<Pair<DocumentReference, Map<String, Any>>>()
            var storeProfileUpdate: Pair<DocumentReference, Map<String, Any>>? = null

            if (options.includeStoreProfile && payload.storeProfile != null) {
                val ref = userRef.collection("store_profile").document("main")
                val existsInMerge = mode == RestoreMode.MERGE_MISSING &&
                    ("main" in existingIdsByCollection["store_profile"].orEmpty())
                if (existsInMerge) {
                    storeProfileUpdate = ref to payload.storeProfile.toUpdateMap()
                } else {
                    setWrites.add(ref to payload.storeProfile.toCreateMap(uid))
                }
                details["Profil Toko"] = 1
            }

            fun <T> enqueueCollection(
                collectionName: String,
                label: String,
                items: List<T>,
                idProvider: (T) -> String,
                mapBuilder: (T) -> Map<String, Any>
            ) {
                if (items.isEmpty()) return
                val colRef = userRef.collection(collectionName)
                val existingIds = existingIdsByCollection[collectionName].orEmpty()
                var added = 0
                for (item in items) {
                    val safeId = DatabaseBackupCodec.sanitizeDocId(idProvider(item))
                    if (mode == RestoreMode.MERGE_MISSING && safeId.isNotBlank() && safeId in existingIds) {
                        skippedCount++
                        continue
                    }
                    val docRef = if (safeId.isNotBlank()) colRef.document(safeId) else colRef.document()
                    setWrites.add(docRef to mapBuilder(item))
                    added++
                }
                if (added > 0) details[label] = added
            }

            if (options.includeMasterData) {
                enqueueCollection("categories", "Kategori", payload.categories, { it.id }) { it.toCreateMap(uid) }
                enqueueCollection("products", "Produk", payload.products, { it.id }) { it.toCreateMap(uid) }
                enqueueCollection("discount_packages", "Paket Diskon", payload.discountPackages, { it.id }) { it.toCreateMap(uid) }
                enqueueCollection("price_tiers", "Level Harga", payload.priceTiers, { it.id }) { it.toCreateMap(uid) }
                enqueueCollection("customers", "Customer", payload.customers, { it.id }) { it.toCreateMap(uid) }
                enqueueCollection("suppliers", "Supplier", payload.suppliers, { it.id }) { it.toCreateMap(uid) }
                enqueueCollection("operators", "Operator", payload.operators, { it.id }) { it.toCreateMap(uid) }
            }

            val fallbackCashboxId = payload.cashboxes.firstOrNull()?.id?.ifBlank { "main_cash" } ?: "main_cash"

            if (options.includeFinance) {
                enqueueCollection("cashboxes", "Cashbox", payload.cashboxes, { it.id }) { it.toCreateMap(uid) }
                enqueueCollection("cash_flows", "Arus Kas", payload.cashFlows, { it.id }) { flow ->
                    val resolved = if (flow.cashboxId.isBlank()) flow.copy(cashboxId = fallbackCashboxId) else flow
                    resolved.toCreateMap(uid)
                }
                enqueueCollection("financial_transactions", "Transaksi Keuangan", payload.financialTransactions, { it.id }) { ft ->
                    val resolved = if (ft.cashboxId.isBlank()) ft.copy(cashboxId = fallbackCashboxId) else ft
                    resolved.toCreateMap(uid)
                }
                enqueueCollection("debts", "Hutang & Piutang", payload.debts, { it.id }) { it.toCreateMap(uid) }
            }

            if (options.includeTransactions) {
                enqueueCollection("product_transactions", "Transaksi Produk", payload.productTransactions, { it.id }) {
                    it.toCreateMap(uid)
                }
            }

            if (storeProfileUpdate != null) {
                currentPath = storeProfileUpdate.first.path
                storeProfileUpdate.first.update(storeProfileUpdate.second).await()
            }

            setWrites.chunked(400).forEach { chunk ->
                currentPath = chunk.first().first.path
                val batch = db.batch()
                chunk.forEach { (ref, map) -> batch.set(ref, map) }
                batch.commit().await()
            }

            val restoredCount = details.values.sum()
            Result.success(
                RestoreExecutionSummary(
                    mode = mode,
                    restoredCount = restoredCount,
                    skippedCount = skippedCount,
                    details = details
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, currentPath)
            Result.failure(e)
        }
    }

    fun buildBackupJson(
        storeProfile: StoreProfile,
        categories: List<Category>,
        products: List<Product>,
        discountPackages: List<DiscountPackage>,
        priceTiers: List<PriceTier>,
        customers: List<Customer>,
        suppliers: List<Supplier>,
        operators: List<Operator>,
        cashboxes: List<Cashbox>,
        cashFlows: List<CashFlow> = emptyList(),
        productTransactions: List<ProductTransaction> = emptyList(),
        financialTransactions: List<FinancialTransaction> = emptyList(),
        debts: List<DebtRecord> = emptyList()
    ): String {
        val payload = DatabaseBackupPayload(
            version = 2,
            exportedAt = System.currentTimeMillis(),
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
        return DatabaseBackupCodec.encodeBackupJson(payload)
    }

    suspend fun importBackupJson(jsonString: String): Result<Int> {
        val decoded = DatabaseBackupCodec.decodeBackupJson(jsonString)
            .getOrElse { return Result.failure(it) }
        return restoreFullDatabase(decoded, RestoreMode.MERGE_MISSING, BackupScopeOptions())
            .map { it.restoredCount }
    }

    private suspend fun saveGeneric(
        collection: String,
        docId: String,
        createMap: (String) -> Map<String, Any>,
        updateMap: () -> Map<String, Any>
    ): Result<Unit> {
        var path = "users/unauthenticated/$collection"
        return try {
            val uid = requireUserId()
            val colRef = userDoc(uid).collection(collection)
            if (docId.isBlank()) {
                val docRef = colRef.document()
                path = docRef.path
                docRef.set(createMap(uid)).await()
            } else {
                val docRef = colRef.document(docId)
                path = docRef.path
                docRef.update(updateMap()).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    private suspend fun deleteGeneric(collection: String, docId: String): Result<Unit> {
        var path = "users/unauthenticated/$collection/$docId"
        return try {
            val uid = requireUserId()
            require(docId.isNotBlank()) { "ID dokumen tidak boleh kosong" }
            val docRef = userDoc(uid).collection(collection).document(docId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
