package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.*
import com.example.util.SalesReturnHelper
import com.example.util.StockValidationHelper
import com.example.util.generateInvoiceNumber
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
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
import org.json.JSONArray
import org.json.JSONObject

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
        debts: List<DebtRecord>
    ): String {
        val root = JSONObject()
        root.put("version", 1)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("storeProfile", JSONObject().apply {
            put("storeName", storeProfile.storeName)
            put("tagline", storeProfile.tagline)
            put("phone", storeProfile.phone)
            put("email", storeProfile.email)
            put("address", storeProfile.address)
            put("taxPercent", storeProfile.taxPercent)
            put("receiptFooter", storeProfile.receiptFooter)
            put("queuePrefix", storeProfile.queuePrefix)
            put("queueEnabled", storeProfile.queueEnabled)
            put("posMode", storeProfile.posMode)
        })
        root.put("categories", JSONArray(categories.map { c ->
            JSONObject().apply { put("name", c.name); put("colorHex", c.colorHex) }
        }))
        root.put("products", JSONArray(products.map { p ->
            JSONObject().apply {
                put("name", p.name); put("sku", p.sku); put("barcode", p.barcode)
                put("categoryName", p.categoryName); put("buyPrice", p.buyPrice)
                put("sellPrice", p.sellPrice); put("stock", p.stock)
                put("minStock", p.minStock); put("unit", p.unit); put("active", p.active)
            }
        }))
        root.put("discountPackages", JSONArray(discountPackages.map { d ->
            JSONObject().apply {
                put("name", d.name); put("discountType", d.discountType)
                put("discountValue", d.discountValue); put("minPurchase", d.minPurchase); put("active", d.active)
            }
        }))
        root.put("priceTiers", JSONArray(priceTiers.map { t ->
            JSONObject().apply {
                put("name", t.name); put("adjustmentPercent", t.adjustmentPercent); put("description", t.description)
            }
        }))
        root.put("customers", JSONArray(customers.map { c ->
            JSONObject().apply {
                put("name", c.name); put("phone", c.phone); put("address", c.address)
                put("priceTierName", c.priceTierName); put("notes", c.notes)
            }
        }))
        root.put("suppliers", JSONArray(suppliers.map { s ->
            JSONObject().apply {
                put("name", s.name); put("company", s.company); put("phone", s.phone)
                put("address", s.address); put("notes", s.notes)
            }
        }))
        root.put("operators", JSONArray(operators.map { o ->
            JSONObject().apply {
                put("name", o.name); put("role", o.role); put("phone", o.phone); put("active", o.active)
            }
        }))
        root.put("cashboxes", JSONArray(cashboxes.map { b ->
            JSONObject().apply {
                put("name", b.name); put("boxType", b.boxType); put("balance", b.balance); put("defaultBox", b.defaultBox)
            }
        }))
        root.put("debts", JSONArray(debts.map { d ->
            JSONObject().apply {
                put("kind", d.kind); put("contactName", d.contactName); put("contactPhone", d.contactPhone)
                put("totalAmount", d.totalAmount); put("paidAmount", d.paidAmount)
                put("status", d.status); put("dueDateText", d.dueDateText); put("notes", d.notes)
            }
        }))
        return root.toString(2)
    }

    suspend fun importBackupJson(jsonString: String): Result<Int> {
        return try {
            val uid = requireUserId()
            val root = JSONObject(jsonString)
            var count = 0
            val writes = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>()

            root.optJSONArray("categories")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val ref = userDoc(uid).collection("categories").document()
                    writes.add(ref to Category(name = o.optString("name", "Kategori"), colorHex = o.optString("colorHex", "#0B4F3F")).toCreateMap(uid))
                    count++
                }
            }
            root.optJSONArray("products")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val ref = userDoc(uid).collection("products").document()
                    writes.add(
                        ref to Product(
                            name = o.optString("name", "Produk"),
                            sku = o.optString("sku", ""),
                            barcode = o.optString("barcode", ""),
                            categoryName = o.optString("categoryName", "Umum"),
                            buyPrice = o.optDouble("buyPrice", 0.0),
                            sellPrice = o.optDouble("sellPrice", 0.0),
                            stock = o.optLong("stock", 0L),
                            minStock = o.optLong("minStock", 5L),
                            unit = o.optString("unit", "Pcs"),
                            active = o.optBoolean("active", true)
                        ).toCreateMap(uid)
                    )
                    count++
                }
            }
            root.optJSONArray("customers")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val ref = userDoc(uid).collection("customers").document()
                    writes.add(
                        ref to Customer(
                            name = o.optString("name", "Pelanggan"),
                            phone = o.optString("phone", ""),
                            address = o.optString("address", ""),
                            priceTierName = o.optString("priceTierName", "Reguler"),
                            notes = o.optString("notes", "")
                        ).toCreateMap(uid)
                    )
                    count++
                }
            }
            root.optJSONArray("suppliers")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val ref = userDoc(uid).collection("suppliers").document()
                    writes.add(
                        ref to Supplier(
                            name = o.optString("name", "Supplier"),
                            company = o.optString("company", ""),
                            phone = o.optString("phone", ""),
                            address = o.optString("address", ""),
                            notes = o.optString("notes", "")
                        ).toCreateMap(uid)
                    )
                    count++
                }
            }
            root.optJSONArray("discountPackages")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val ref = userDoc(uid).collection("discount_packages").document()
                    writes.add(
                        ref to DiscountPackage(
                            name = o.optString("name", "Diskon"),
                            discountType = o.optString("discountType", "PERCENT"),
                            discountValue = o.optDouble("discountValue", 0.0),
                            minPurchase = o.optDouble("minPurchase", 0.0),
                            active = o.optBoolean("active", true)
                        ).toCreateMap(uid)
                    )
                    count++
                }
            }

            writes.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { (ref, map) -> batch.set(ref, map) }
                batch.commit().await()
            }
            Result.success(count)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/${auth.currentUser?.uid}/import")
            Result.failure(e)
        }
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
