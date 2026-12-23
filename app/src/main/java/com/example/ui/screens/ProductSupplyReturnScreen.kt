package com.example.ui.screens

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.*
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KasirTopBar
import com.example.ui.components.ReceiptDialog
import com.example.ui.theme.LossRed
import com.example.ui.theme.MonoNumberStyle
import com.example.ui.theme.ProfitGreen
import com.example.ui.viewmodel.PosViewModel
import com.example.ui.viewmodel.UiState
import com.example.util.SalesReturnHelper
import com.example.util.StockValidationHelper
import com.example.util.formatDateTime
import com.example.util.formatRupiah

private fun isReturnTxType(txType: String): Boolean =
    txType == "RETUR_PENJUALAN" || txType == "RETUR_PEMBELIAN"

@Composable
fun ProductSupplyReturnScreen(
    initialTxType: String,
    initialShowHistory: Boolean = false,
    viewModel: PosViewModel,
    onBack: () -> Unit
) {
    val storeState by viewModel.storeProfileState.collectAsStateWithLifecycle()
    val productsState by viewModel.productsState.collectAsStateWithLifecycle()
    val categoriesState by viewModel.categoriesState.collectAsStateWithLifecycle()
    val customersState by viewModel.customersState.collectAsStateWithLifecycle()
    val suppliersState by viewModel.suppliersState.collectAsStateWithLifecycle()
    val cashboxesState by viewModel.cashboxesState.collectAsStateWithLifecycle()
    val txsState by viewModel.productTransactionsState.collectAsStateWithLifecycle()

    val store = (storeState as? UiState.Success)?.data ?: StoreProfile()
    val products = (productsState as? UiState.Success)?.data.orEmpty()
    val categories = (categoriesState as? UiState.Success)?.data.orEmpty()
    val customers = (customersState as? UiState.Success)?.data.orEmpty()
    val suppliers = (suppliersState as? UiState.Success)?.data.orEmpty()
    val cashboxes = (cashboxesState as? UiState.Success)?.data.orEmpty()
    val transactions = (txsState as? UiState.Success)?.data.orEmpty()

    var activeType by remember(initialTxType) { mutableStateOf(initialTxType) }
    var viewMode by remember(initialTxType, initialShowHistory) {
        mutableStateOf(
            if (initialShowHistory || initialTxType == "ALL" || isReturnTxType(initialTxType)) {
                "HISTORY"
            } else {
                "GRID"
            }
        )
    }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("Semua") }
    var showScanner by remember { mutableStateOf(false) }
    var showCartSheet by remember { mutableStateOf(false) }
    var showPaymentDialog by remember { mutableStateOf(false) }
    var showClassicReturnDialog by remember { mutableStateOf(false) }
    var previewTx by remember { mutableStateOf<ProductTransaction?>(null) }

    val selectedLines = remember { mutableStateListOf<TransactionLineItem>() }

    val isReturnType = isReturnTxType(activeType)
    val supportsGrid = activeType == "PENJUALAN" || activeType == "PEMBELIAN"
    val isSupplierFlow = activeType == "PEMBELIAN" || activeType == "RETUR_PEMBELIAN"
    val requiresStock = StockValidationHelper.requiresAvailableStock(activeType)

    fun unitPriceForType(product: Product): Double {
        return if (isSupplierFlow) {
            product.buyPrice.takeIf { it > 0.0 } ?: product.sellPrice
        } else {
            product.sellPrice
        }
    }

    fun addProductToLines(product: Product) {
        val existingIndex = selectedLines.indexOfFirst { it.productId == product.id }
        val currentQty = if (existingIndex >= 0) selectedLines[existingIndex].quantity else 0L
        if (requiresStock) {
            val stockErr = StockValidationHelper.canAddProductToSale(product, currentQty)
            if (stockErr != null) {
                viewModel.showMessage(stockErr)
                return
            }
        }
        val unitPrice = unitPriceForType(product)
        if (existingIndex >= 0) {
            val cur = selectedLines[existingIndex]
            val newQty = cur.quantity + 1L
            selectedLines[existingIndex] = cur.copy(
                unitPrice = unitPrice,
                quantity = newQty,
                subtotal = unitPrice * newQty
            )
        } else {
            selectedLines.add(
                TransactionLineItem(
                    productId = product.id,
                    productName = product.name,
                    barcode = product.barcode,
                    unitPrice = unitPrice,
                    costPrice = product.buyPrice,
                    quantity = 1L,
                    subtotal = unitPrice
                )
            )
        }
    }

    fun updateLineQuantity(productId: String, newQty: Long) {
        val idx = selectedLines.indexOfFirst { it.productId == productId }
        if (idx < 0) return
        if (newQty <= 0L) {
            selectedLines.removeAt(idx)
            return
        }
        val prod = products.firstOrNull { it.id == productId }
        if (requiresStock && prod != null) {
            if (prod.stock <= 0L) {
                selectedLines.removeAt(idx)
                viewModel.showMessage("Stok ${prod.name} habis (0)")
                return
            }
            if (newQty > prod.stock) {
                viewModel.showMessage("Maksimal stok ${prod.name} adalah ${prod.stock}")
                return
            }
        }
        val cur = selectedLines[idx]
        selectedLines[idx] = cur.copy(quantity = newQty, subtotal = cur.unitPrice * newQty)
    }

    val filteredProducts = remember(products, searchQuery, selectedCategory) {
        products.filter { p ->
            val matchCat = selectedCategory == "Semua" || p.categoryName == selectedCategory
            val q = searchQuery.trim()
            val matchQuery = q.isBlank() ||
                p.name.contains(q, ignoreCase = true) ||
                p.barcode.contains(q, ignoreCase = true) ||
                p.sku.contains(q, ignoreCase = true)
            matchCat && matchQuery
        }
    }

    val filteredTx = remember(transactions, activeType) {
        if (activeType == "ALL") transactions else transactions.filter { it.txType == activeType }
    }

    val totalQty = selectedLines.sumOf { it.quantity }
    val cartTotal = selectedLines.sumOf { it.subtotal }

    if (showScanner) {
        BarcodeScannerDialog(
            title = "Scan Barcode ${txTypeLabel(activeType)}",
            onDismiss = { showScanner = false },
            onBarcodeDetected = { code ->
                showScanner = false
                val match = products.firstOrNull {
                    it.barcode.equals(code.trim(), ignoreCase = true) ||
                        it.sku.equals(code.trim(), ignoreCase = true)
                }
                if (match != null) {
                    addProductToLines(match)
                } else {
                    viewModel.showMessage("Produk dengan kode '$code' tidak ditemukan")
                }
            }
        )
    }

    previewTx?.let { tx ->
        ReceiptDialog(
            transaction = tx,
            storeProfile = store,
            onDismiss = { previewTx = null },
            onStatusMessage = { viewModel.showMessage(it) }
        )
    }

    if (showClassicReturnDialog && activeType == "RETUR_PENJUALAN") {
        SalesReturnInvoiceFormDialog(
            products = products,
            transactions = transactions,
            cashboxes = cashboxes,
            onDismiss = { showClassicReturnDialog = false },
            onSubmit = { invoice, returnKind, method, notes, items, box ->
                showClassicReturnDialog = false
                viewModel.submitSupplyOrReturnTransaction(
                    txType = "RETUR_PENJUALAN",
                    contactId = invoice.contactId,
                    contactName = invoice.contactName,
                    contactPhone = invoice.contactPhone,
                    paymentMethod = method,
                    paidAmount = 0.0,
                    notes = notes,
                    dueDateText = "",
                    items = items,
                    cashbox = box,
                    sourceInvoice = invoice,
                    returnKind = returnKind
                )
            }
        )
    } else if (showClassicReturnDialog && activeType == "RETUR_PEMBELIAN") {
        SupplyReturnClassicFormDialog(
            txType = activeType,
            products = products,
            customers = customers,
            suppliers = suppliers,
            cashboxes = cashboxes,
            onDismiss = { showClassicReturnDialog = false },
            onSubmit = { contactId, contactName, contactPhone, method, paid, notes, due, items, box ->
                showClassicReturnDialog = false
                viewModel.submitSupplyOrReturnTransaction(
                    txType = activeType,
                    contactId = contactId,
                    contactName = contactName,
                    contactPhone = contactPhone,
                    paymentMethod = method,
                    paidAmount = paid,
                    notes = notes,
                    dueDateText = due,
                    items = items,
                    cashbox = box
                )
            }
        )
    }

    if (showCartSheet && supportsGrid && selectedLines.isNotEmpty()) {
        SupplyReturnCartBottomSheet(
            txType = activeType,
            lines = selectedLines,
            products = products,
            requiresStock = requiresStock,
            totalAmount = cartTotal,
            onDismiss = { showCartSheet = false },
            onUpdateQty = ::updateLineQuantity,
            onClearCart = {
                selectedLines.clear()
                showCartSheet = false
            },
            onProceedToPayment = {
                showCartSheet = false
                showPaymentDialog = true
            }
        )
    }

    if (showPaymentDialog && supportsGrid && selectedLines.isNotEmpty()) {
        SupplyReturnPaymentDialog(
            txType = activeType,
            lines = selectedLines,
            products = products,
            customers = customers,
            suppliers = suppliers,
            cashboxes = cashboxes,
            requiresStock = requiresStock,
            isSupplierFlow = isSupplierFlow,
            onDismiss = { showPaymentDialog = false },
            onSubmit = { contactId, contactName, contactPhone, method, paid, notes, due, box ->
                showPaymentDialog = false
                viewModel.submitSupplyOrReturnTransaction(
                    txType = activeType,
                    contactId = contactId,
                    contactName = contactName,
                    contactPhone = contactPhone,
                    paymentMethod = method,
                    paidAmount = paid,
                    notes = notes,
                    dueDateText = due,
                    items = selectedLines.toList(),
                    cashbox = box
                )
                selectedLines.clear()
            }
        )
    }

    Scaffold(
        topBar = {
            KasirTopBar(
                title = "Transaksi Produk",
                subtitle = when {
                    supportsGrid && viewMode == "GRID" -> "${txTypeLabel(activeType)} • Pilih barang model grid"
                    else -> "Riwayat ${txTypeLabel(activeType)}"
                },
                onBack = onBack,
                actions = {
                    if (supportsGrid) {
                        IconButton(
                            onClick = { viewMode = if (viewMode == "GRID") "HISTORY" else "GRID" },
                            modifier = Modifier.testTag("product_tx_mode_toggle")
                        ) {
                            Icon(
                                imageVector = if (viewMode == "GRID") Icons.Filled.History else Icons.Filled.GridView,
                                contentDescription = if (viewMode == "GRID") "Lihat Riwayat" else "Mode Grid Barang"
                            )
                        }
                    }
                }
            )
        },
        floatingActionButton = {
            if (isReturnType) {
                ExtendedFloatingActionButton(
                    onClick = { showClassicReturnDialog = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Catat ${txTypeLabel(activeType)}") },
                    modifier = Modifier.testTag("return_create_fab")
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(top = 8.dp, bottom = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "PENJUALAN" to "Penjualan",
                        "RETUR_PENJUALAN" to "Retur Penjualan",
                        "PEMBELIAN" to "Pembelian",
                        "RETUR_PEMBELIAN" to "Retur Pembelian",
                        "ALL" to "Semua Riwayat"
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = activeType == key,
                            onClick = {
                                if (activeType != key) {
                                    selectedLines.clear()
                                    activeType = key
                                    viewMode = if (key == "ALL" || isReturnTxType(key)) "HISTORY" else "GRID"
                                }
                            },
                            label = { Text(label) },
                            modifier = Modifier.testTag("tx_type_chip_${key.lowercase()}")
                        )
                    }
                }

                if (supportsGrid) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = viewMode == "GRID",
                            onClick = { viewMode = "GRID" },
                            leadingIcon = { Icon(Icons.Filled.GridView, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Pilih Barang (Grid)") },
                            modifier = Modifier.testTag("tx_mode_grid")
                        )
                        FilterChip(
                            selected = viewMode == "HISTORY",
                            onClick = { viewMode = "HISTORY" },
                            leadingIcon = { Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = { Text("Riwayat (${filteredTx.size})") },
                            modifier = Modifier.testTag("tx_mode_history")
                        )
                    }
                }
            }

            if (supportsGrid && viewMode == "GRID") {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Cari nama / scan barcode...") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            trailingIcon = {
                                if (searchQuery.isNotBlank()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(Icons.Filled.Clear, contentDescription = "Hapus pencarian")
                                    }
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    val match = products.firstOrNull {
                                        it.barcode.equals(searchQuery.trim(), ignoreCase = true) ||
                                            it.sku.equals(searchQuery.trim(), ignoreCase = true)
                                    }
                                    if (match != null) {
                                        addProductToLines(match)
                                        searchQuery = ""
                                    }
                                }
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tx_grid_search_input")
                        )
                        FilledTonalIconButton(
                            onClick = { showScanner = true },
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("tx_grid_scan_button")
                        ) {
                            Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scan Barcode")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedCategory == "Semua",
                            onClick = { selectedCategory = "Semua" },
                            label = { Text("Semua") }
                        )
                        categories.forEach { cat ->
                            FilterChip(
                                selected = selectedCategory == cat.name,
                                onClick = { selectedCategory = cat.name },
                                label = { Text(cat.name) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (productsState) {
                        is UiState.Loading -> {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        }
                        is UiState.Error -> {
                            Column(modifier = Modifier.padding(16.dp)) {
                                EmptyStateCard(
                                    icon = Icons.Filled.Warning,
                                    title = "Gagal Memuat Produk",
                                    description = (productsState as UiState.Error).message
                                )
                            }
                        }
                        is UiState.Success -> {
                            if (filteredProducts.isEmpty()) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    EmptyStateCard(
                                        icon = Icons.Filled.Inventory2,
                                        title = if (products.isEmpty()) "Belum Ada Produk" else "Produk Tidak Ditemukan",
                                        description = "Coba kata kunci lain atau tambahkan produk terlebih dahulu."
                                    )
                                }
                            } else {
                                LazyVerticalGrid(
                                    columns = GridCells.Adaptive(minSize = 156.dp),
                                    contentPadding = PaddingValues(
                                        start = 14.dp,
                                        top = 10.dp,
                                        end = 14.dp,
                                        bottom = if (selectedLines.isNotEmpty()) 104.dp else 16.dp
                                    ),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxSize().testTag("tx_product_grid")
                                ) {
                                    items(filteredProducts, key = { it.id }) { product ->
                                        val inCartQty = selectedLines.firstOrNull { it.productId == product.id }?.quantity ?: 0L
                                        SupplyReturnProductGridCard(
                                            product = product,
                                            displayPrice = unitPriceForType(product),
                                            inCartQty = inCartQty,
                                            requiresStock = requiresStock,
                                            onClick = { addProductToLines(product) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = selectedLines.isNotEmpty(),
                        enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                        exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .widthIn(max = 560.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary,
                            tonalElevation = 8.dp,
                            shadowElevation = 12.dp,
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tx_cart_bar")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .clickable { showCartSheet = true }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                        .testTag("tx_cart_area")
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.secondary
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.ShoppingBag,
                                                contentDescription = "Lihat Daftar Belanja",
                                                tint = MaterialTheme.colorScheme.onSecondary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = "$totalQty",
                                                style = MaterialTheme.typography.labelLarge.merge(MonoNumberStyle),
                                                color = MaterialTheme.colorScheme.onSecondary,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Daftar Belanja • Ketuk rincian",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = formatRupiah(cartTotal),
                                            style = MaterialTheme.typography.titleMedium.merge(MonoNumberStyle),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(8.dp))

                                Button(
                                    onClick = { showPaymentDialog = true },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.onPrimary,
                                        contentColor = MaterialTheme.colorScheme.primary
                                    ),
                                    shape = RoundedCornerShape(18.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("tx_bayar_button")
                                ) {
                                    Icon(Icons.Filled.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Bayar", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    if (filteredTx.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.AutoMirrored.Filled.ReceiptLong,
                            title = "Belum Ada Transaksi ${txTypeLabel(activeType)}",
                            description = if (isReturnType) {
                                "Catat transaksi baru atau ubah filter kategori di atas."
                            } else {
                                "Catat transaksi baru lewat mode grid barang atau ubah filter kategori."
                            },
                            actionLabel = when {
                                isReturnType -> "Catat Sekarang"
                                supportsGrid -> "Buat ${txTypeLabel(activeType)}"
                                else -> null
                            },
                            onAction = when {
                                isReturnType -> ({ showClassicReturnDialog = true })
                                supportsGrid -> ({ viewMode = "GRID" })
                                else -> null
                            }
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            contentPadding = PaddingValues(bottom = if (isReturnType) 88.dp else 24.dp)
                        ) {
                            items(filteredTx, key = { it.id }) { tx ->
                                val isGoodsRet = SalesReturnHelper.isGoodsReturn(tx)
                                val srcInvoice = SalesReturnHelper.sourceInvoiceOf(tx)
                                val isInflow = tx.txType == "PENJUALAN" || tx.txType == "RETUR_PEMBELIAN"
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { previewTx = tx },
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = tx.invoiceNumber,
                                                style = MaterialTheme.typography.titleSmall.merge(MonoNumberStyle),
                                                fontWeight = FontWeight.Bold
                                            )
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer
                                            ) {
                                                Text(
                                                    text = if (isGoodsRet) "Retur Barang" else txTypeLabel(tx.txType),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "${tx.contactName} • ${tx.items.sumOf { it.quantity }} item (${tx.paymentMethod})",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (srcInvoice.isNotBlank()) {
                                            Text(
                                                text = "Dari Nota: $srcInvoice • ${if (isGoodsRet) "Stok berkurang" else "Refund kas"}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        if (tx.queueNumber.isNotBlank()) {
                                            Text(
                                                text = "No. Antrian: ${tx.queueNumber}",
                                                style = MaterialTheme.typography.labelSmall.merge(MonoNumberStyle),
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = formatDateTime(tx.epochMillis),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = when {
                                                    isGoodsRet -> "Tukar Barang (${formatRupiah(tx.totalAmount)})"
                                                    isInflow -> "+" + formatRupiah(tx.totalAmount)
                                                    else -> "-" + formatRupiah(tx.totalAmount)
                                                },
                                                style = MaterialTheme.typography.titleMedium.merge(MonoNumberStyle),
                                                color = when {
                                                    isGoodsRet -> MaterialTheme.colorScheme.primary
                                                    isInflow -> ProfitGreen
                                                    else -> LossRed
                                                },
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun txTypeLabel(txType: String): String = when (txType) {
    "PENJUALAN" -> "Penjualan"
    "RETUR_PENJUALAN" -> "Retur Penjualan"
    "PEMBELIAN" -> "Pembelian"
    "RETUR_PEMBELIAN" -> "Retur Pembelian"
    else -> "Semua"
}

@Composable
private fun SalesReturnInvoiceFormDialog(
    products: List<Product>,
    transactions: List<ProductTransaction>,
    cashboxes: List<Cashbox>,
    onDismiss: () -> Unit,
    onSubmit: (
        invoice: ProductTransaction,
        returnKind: String,
        method: String,
        notes: String,
        items: List<TransactionLineItem>,
        cashbox: Cashbox?
    ) -> Unit
) {
    val eligibleInvoices = remember(transactions) {
        SalesReturnHelper.eligibleSalesInvoices(transactions)
    }
    var invoiceSearch by remember { mutableStateOf("") }
    var showInvoiceMenu by remember { mutableStateOf(false) }
    var selectedInvoice by remember { mutableStateOf<ProductTransaction?>(eligibleInvoices.firstOrNull()) }
    var returnKind by remember { mutableStateOf(SalesReturnHelper.RETURN_KIND_BARANG) }
    var paymentMethod by remember { mutableStateOf("TUNAI") }
    var notes by remember { mutableStateOf("") }
    val selectedCashbox = remember(cashboxes) { cashboxes.firstOrNull { it.defaultBox } ?: cashboxes.firstOrNull() }
    val returnQtyByKey = remember { mutableStateMapOf<String, Long>() }

    val filteredInvoices = remember(eligibleInvoices, invoiceSearch) {
        val q = invoiceSearch.trim()
        if (q.isBlank()) {
            eligibleInvoices
        } else {
            eligibleInvoices.filter {
                it.invoiceNumber.contains(q, ignoreCase = true) ||
                    it.contactName.contains(q, ignoreCase = true)
            }
        }
    }

    val returnableItems = remember(selectedInvoice, transactions) {
        selectedInvoice?.let { SalesReturnHelper.returnableItemsForInvoice(it, transactions) }.orEmpty()
    }

    val productMap = remember(products) { products.associateBy { it.id } }

    fun itemKey(item: TransactionLineItem): String =
        item.productId.ifBlank { item.productName.trim().lowercase() }

    fun maxAllowedFor(entry: SalesReturnHelper.ReturnableInvoiceItem): Long {
        if (returnKind == SalesReturnHelper.RETURN_KIND_BARANG) {
            val storeStock = productMap[entry.lineItem.productId]?.stock ?: entry.maxReturnQty
            return minOf(entry.maxReturnQty, storeStock).coerceAtLeast(0L)
        }
        return entry.maxReturnQty.coerceAtLeast(0L)
    }

    LaunchedEffect(selectedInvoice?.id, returnKind) {
        returnableItems.forEach { entry ->
            val key = itemKey(entry.lineItem)
            val maxAllowed = maxAllowedFor(entry)
            val cur = returnQtyByKey[key] ?: 0L
            if (cur > maxAllowed) {
                if (maxAllowed <= 0L) returnQtyByKey.remove(key) else returnQtyByKey[key] = maxAllowed
            }
        }
    }

    val chosenItems = returnableItems.mapNotNull { entry ->
        val qty = returnQtyByKey[itemKey(entry.lineItem)] ?: 0L
        if (qty > 0L) {
            entry.lineItem.copy(
                quantity = qty,
                subtotal = entry.lineItem.unitPrice * qty
            )
        } else {
            null
        }
    }

    val totalReturnAmount = chosenItems.sumOf { it.subtotal }
    val validationError = SalesReturnHelper.validateSalesReturnAgainstInvoice(
        invoice = selectedInvoice,
        returnItems = chosenItems,
        allTransactions = transactions,
        products = products,
        returnKind = returnKind
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Catat Retur Penjualan",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (eligibleInvoices.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        title = "Belum Ada Nota Penjualan",
                        description = "Lakukan transaksi penjualan terlebih dahulu sebelum mencatat retur penjualan."
                    )
                } else {
                    OutlinedTextField(
                        value = invoiceSearch,
                        onValueChange = { invoiceSearch = it },
                        label = { Text("Cari No. Nota / Pelanggan") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sales_return_invoice_search")
                    )

                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { showInvoiceMenu = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("sales_return_invoice_picker")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = selectedInvoice?.let { "${it.invoiceNumber} (${it.contactName})" }
                                    ?: "Pilih Nota Penjualan",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(
                            expanded = showInvoiceMenu,
                            onDismissRequest = { showInvoiceMenu = false }
                        ) {
                            filteredInvoices.forEach { inv ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                text = "${inv.invoiceNumber} • ${inv.contactName}",
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "${formatDateTime(inv.epochMillis)} • ${formatRupiah(inv.totalAmount)}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    },
                                    onClick = {
                                        if (selectedInvoice?.id != inv.id) {
                                            returnQtyByKey.clear()
                                            selectedInvoice = inv
                                        }
                                        showInvoiceMenu = false
                                    }
                                )
                            }
                        }
                    }

                    selectedInvoice?.let { inv ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Nota: ${inv.invoiceNumber}",
                                    style = MaterialTheme.typography.labelLarge.merge(MonoNumberStyle),
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Pelanggan: ${inv.contactName} • ${formatDateTime(inv.epochMillis)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Text("Jenis Retur", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        FilterChip(
                            selected = returnKind == SalesReturnHelper.RETURN_KIND_BARANG,
                            onClick = { returnKind = SalesReturnHelper.RETURN_KIND_BARANG },
                            label = { Text("Retur Barang") },
                            modifier = Modifier.testTag("sales_return_kind_barang")
                        )
                        FilterChip(
                            selected = returnKind == SalesReturnHelper.RETURN_KIND_UANG,
                            onClick = { returnKind = SalesReturnHelper.RETURN_KIND_UANG },
                            label = { Text("Refund Uang") },
                            modifier = Modifier.testTag("sales_return_kind_uang")
                        )
                    }
                    Text(
                        text = if (returnKind == SalesReturnHelper.RETURN_KIND_BARANG) {
                            "Retur berupa barang: mengurangi stok toko sebagai barang pengganti (tanpa potong kas)."
                        } else {
                            "Retur berupa uang: mengembalikan dana dari kas & menambah stok toko."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Text(
                        text = "Barang pada Nota (${returnableItems.size})",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )

                    returnableItems.forEach { entry ->
                        val item = entry.lineItem
                        val key = itemKey(item)
                        val qty = returnQtyByKey[key] ?: 0L
                        val storeStock = productMap[item.productId]?.stock
                        val maxAllowed = maxAllowedFor(entry)

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.productName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${formatRupiah(item.unitPrice)} • Di nota: ${entry.soldQty} (Sisa: ${entry.maxReturnQty})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (returnKind == SalesReturnHelper.RETURN_KIND_BARANG && storeStock != null) {
                                        Text(
                                            text = if (storeStock <= 0L) "Stok toko habis (0)" else "Stok toko: $storeStock",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (storeStock <= 0L) LossRed else MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            if (qty <= 1L) returnQtyByKey.remove(key)
                                            else returnQtyByKey[key] = qty - 1L
                                        },
                                        enabled = qty > 0L
                                    ) {
                                        Icon(Icons.Filled.RemoveCircleOutline, contentDescription = "Kurangi")
                                    }
                                    Text(
                                        text = "$qty",
                                        style = MaterialTheme.typography.titleSmall.merge(MonoNumberStyle),
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                    IconButton(
                                        onClick = {
                                            if (qty < maxAllowed) {
                                                returnQtyByKey[key] = qty + 1L
                                            }
                                        },
                                        enabled = qty < maxAllowed
                                    ) {
                                        Icon(Icons.Filled.AddCircleOutline, contentDescription = "Tambah")
                                    }
                                }
                            }
                        }
                    }

                    if (returnKind == SalesReturnHelper.RETURN_KIND_UANG) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("TUNAI", "TRANSFER").forEach { m ->
                                FilterChip(
                                    selected = paymentMethod == m,
                                    onClick = { paymentMethod = m },
                                    label = { Text(m) }
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text("Catatan Retur") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text(
                        text = "Nilai Retur: ${formatRupiah(totalReturnAmount)}",
                        style = MaterialTheme.typography.titleMedium.merge(MonoNumberStyle),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val inv = selectedInvoice ?: return@Button
                    onSubmit(
                        inv,
                        returnKind,
                        if (returnKind == SalesReturnHelper.RETURN_KIND_BARANG) "TUNAI" else paymentMethod,
                        notes,
                        chosenItems,
                        selectedCashbox
                    )
                },
                enabled = selectedInvoice != null && chosenItems.isNotEmpty() && validationError == null,
                modifier = Modifier.testTag("sales_return_submit_button")
            ) {
                Text("Simpan Retur")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

@Composable
private fun SupplyReturnClassicFormDialog(
    txType: String,
    products: List<Product>,
    customers: List<Customer>,
    suppliers: List<Supplier>,
    cashboxes: List<Cashbox>,
    onDismiss: () -> Unit,
    onSubmit: (
        contactId: String,
        contactName: String,
        contactPhone: String,
        method: String,
        paid: Double,
        notes: String,
        dueDate: String,
        items: List<TransactionLineItem>,
        cashbox: Cashbox?
    ) -> Unit
) {
    val isSupplierFlow = txType == "RETUR_PEMBELIAN"
    val requiresStock = txType == "RETUR_PEMBELIAN"
    var selectedContactId by remember { mutableStateOf("") }
    var selectedContactName by remember { mutableStateOf(if (isSupplierFlow) "Supplier Umum" else "Pelanggan Umum") }
    var selectedContactPhone by remember { mutableStateOf("") }
    val selectedCashbox = remember { cashboxes.firstOrNull { it.defaultBox } ?: cashboxes.firstOrNull() }
    var paymentMethod by remember { mutableStateOf("TUNAI") }
    var paidInput by remember { mutableStateOf("0") }
    var dueDate by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    val selectedLines = remember { mutableStateListOf<TransactionLineItem>() }

    var showProductPicker by remember { mutableStateOf(false) }
    var showContactMenu by remember { mutableStateOf(false) }

    val total = selectedLines.sumOf { it.subtotal }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Catat ${txTypeLabel(txType)}", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box {
                    OutlinedButton(onClick = { showContactMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (isSupplierFlow) "Supplier: $selectedContactName" else "Customer: $selectedContactName")
                    }
                    DropdownMenu(expanded = showContactMenu, onDismissRequest = { showContactMenu = false }) {
                        if (isSupplierFlow) {
                            suppliers.forEach { sup ->
                                DropdownMenuItem(text = { Text(sup.name) }, onClick = {
                                    selectedContactId = sup.id
                                    selectedContactName = sup.name
                                    selectedContactPhone = sup.phone
                                    showContactMenu = false
                                })
                            }
                        } else {
                            customers.forEach { cust ->
                                DropdownMenuItem(text = { Text(cust.name) }, onClick = {
                                    selectedContactId = cust.id
                                    selectedContactName = cust.name
                                    selectedContactPhone = cust.phone
                                    showContactMenu = false
                                })
                            }
                        }
                    }
                }

                Box {
                    OutlinedButton(onClick = { showProductPicker = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.AddShoppingCart, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Tambah Produk (${selectedLines.size})")
                    }
                    DropdownMenu(expanded = showProductPicker, onDismissRequest = { showProductPicker = false }) {
                        products.forEach { p ->
                            val unitP = if (isSupplierFlow) p.buyPrice.takeIf { it > 0 } ?: p.sellPrice else p.sellPrice
                            val currentSelectedQty = selectedLines.firstOrNull { it.productId == p.id }?.quantity ?: 0L
                            val isBlockedByStock = requiresStock && (p.stock <= 0L || currentSelectedQty >= p.stock)
                            val stockNote = if (requiresStock && p.stock <= 0L) "Stok Habis (0)" else "Stok ${p.stock}"
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${p.name} - ${formatRupiah(unitP)} ($stockNote)",
                                        color = if (isBlockedByStock) LossRed else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                enabled = !isBlockedByStock,
                                onClick = {
                                    val idx = selectedLines.indexOfFirst { it.productId == p.id }
                                    if (idx >= 0) {
                                        val cur = selectedLines[idx]
                                        val newQ = cur.quantity + 1
                                        if (!requiresStock || newQ <= p.stock) {
                                            selectedLines[idx] = cur.copy(quantity = newQ, subtotal = newQ * cur.unitPrice)
                                        }
                                    } else if (!requiresStock || p.stock > 0L) {
                                        selectedLines.add(
                                            TransactionLineItem(
                                                productId = p.id,
                                                productName = p.name,
                                                barcode = p.barcode,
                                                unitPrice = unitP,
                                                costPrice = p.buyPrice,
                                                quantity = 1L,
                                                subtotal = unitP
                                            )
                                        )
                                    }
                                    showProductPicker = false
                                }
                            )
                        }
                    }
                }

                selectedLines.forEachIndexed { index, line ->
                    val maxAvailable = products.firstOrNull { it.id == line.productId }?.stock ?: 0L
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(line.productName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            Text("${line.quantity} x ${formatRupiah(line.unitPrice)}", style = MaterialTheme.typography.labelSmall)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = {
                                if (line.quantity <= 1L) {
                                    selectedLines.removeAt(index)
                                } else {
                                    val newQ = line.quantity - 1L
                                    selectedLines[index] = line.copy(quantity = newQ, subtotal = newQ * line.unitPrice)
                                }
                            }) {
                                Icon(Icons.Filled.RemoveCircleOutline, contentDescription = "Kurangi")
                            }
                            IconButton(
                                onClick = {
                                    val newQ = line.quantity + 1L
                                    if (!requiresStock || newQ <= maxAvailable) {
                                        selectedLines[index] = line.copy(quantity = newQ, subtotal = newQ * line.unitPrice)
                                    }
                                },
                                enabled = !requiresStock || line.quantity < maxAvailable
                            ) {
                                Icon(Icons.Filled.AddCircleOutline, contentDescription = "Tambah")
                            }
                            IconButton(onClick = { selectedLines.removeAt(index) }) {
                                Icon(Icons.Filled.Delete, contentDescription = "Hapus", tint = LossRed)
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("TUNAI", "TRANSFER", "TEMPO").forEach { m ->
                        FilterChip(
                            selected = paymentMethod == m,
                            onClick = { paymentMethod = m },
                            label = { Text(m) }
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Catatan") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Total: ${formatRupiah(total)}",
                    style = MaterialTheme.typography.titleMedium.merge(MonoNumberStyle),
                    fontWeight = FontWeight.Bold
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSubmit(
                        selectedContactId,
                        selectedContactName,
                        selectedContactPhone,
                        paymentMethod,
                        paidInput.toDoubleOrNull() ?: 0.0,
                        notes,
                        dueDate,
                        selectedLines.toList(),
                        selectedCashbox
                    )
                },
                enabled = selectedLines.isNotEmpty() && (!requiresStock || selectedLines.all { line ->
                    val available = products.firstOrNull { it.id == line.productId }?.stock ?: 0L
                    available > 0L && line.quantity <= available
                })
            ) {
                Text("Simpan")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Batal") }
        }
    )
}

@Composable
private fun SupplyReturnProductGridCard(
    product: Product,
    displayPrice: Double,
    inCartQty: Long,
    requiresStock: Boolean,
    onClick: () -> Unit
) {
    val isOutOfStock = requiresStock && product.stock <= 0L
    val isLowStock = !isOutOfStock && product.stock <= product.minStock
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isOutOfStock) {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isOutOfStock) 0.dp else 1.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp).alpha(if (isOutOfStock) 0.72f else 1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = product.categoryName.ifBlank { "Umum" },
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (inCartQty > 0L) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            text = "${inCartQty}x",
                            style = MaterialTheme.typography.labelSmall.merge(MonoNumberStyle),
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                } else if (isOutOfStock) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = "Habis",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = product.name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (product.barcode.isNotBlank()) {
                Text(
                    text = product.barcode,
                    style = MaterialTheme.typography.labelSmall.merge(MonoNumberStyle),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = formatRupiah(displayPrice),
                    style = MaterialTheme.typography.titleSmall.merge(MonoNumberStyle),
                    color = if (isOutOfStock) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (product.stock <= 0L) "Stok 0" else "Stok ${product.stock}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isOutOfStock) FontWeight.Bold else FontWeight.Normal,
                    color = if (isOutOfStock || isLowStock) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SupplyReturnCartBottomSheet(
    txType: String,
    lines: List<TransactionLineItem>,
    products: List<Product>,
    requiresStock: Boolean,
    totalAmount: Double,
    onDismiss: () -> Unit,
    onUpdateQty: (String, Long) -> Unit,
    onClearCart: () -> Unit,
    onProceedToPayment: () -> Unit
) {
    val productMap = remember(products) { products.associateBy { it.id } }
    val totalQty = lines.sumOf { it.quantity }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Daftar Belanja",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${txTypeLabel(txType)} • ${lines.size} produk • $totalQty item",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = onClearCart,
                    modifier = Modifier.testTag("tx_cart_clear_button")
                ) {
                    Text("Kosongkan", color = MaterialTheme.colorScheme.error)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            lines.forEach { line ->
                val availableStock = productMap[line.productId]?.stock ?: 0L
                val stockInvalid = requiresStock && (availableStock <= 0L || line.quantity > availableStock)
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = line.productName,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatRupiah(line.unitPrice)} • Stok $availableStock",
                                style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle),
                                color = if (stockInvalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Subtotal: ${formatRupiah(line.subtotal)}",
                                style = MaterialTheme.typography.labelMedium.merge(MonoNumberStyle),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { onUpdateQty(line.productId, line.quantity - 1L) }) {
                                Icon(Icons.Filled.RemoveCircleOutline, contentDescription = "Kurangi")
                            }
                            Text(
                                text = "${line.quantity}",
                                style = MaterialTheme.typography.titleSmall.merge(MonoNumberStyle),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            IconButton(
                                onClick = { onUpdateQty(line.productId, line.quantity + 1L) },
                                enabled = !requiresStock || (availableStock > 0L && line.quantity < availableStock)
                            ) {
                                Icon(Icons.Filled.AddCircleOutline, contentDescription = "Tambah")
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Estimasi Total", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = formatRupiah(totalAmount),
                    style = MaterialTheme.typography.titleLarge.merge(MonoNumberStyle),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f).height(50.dp)
                ) {
                    Text("Tutup")
                }
                Button(
                    onClick = onProceedToPayment,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("tx_cart_to_payment_button")
                ) {
                    Icon(Icons.Filled.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Bayar", fontWeight = FontWeight.Bold)
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@Composable
private fun SupplyReturnPaymentDialog(
    txType: String,
    lines: List<TransactionLineItem>,
    products: List<Product>,
    customers: List<Customer>,
    suppliers: List<Supplier>,
    cashboxes: List<Cashbox>,
    requiresStock: Boolean,
    isSupplierFlow: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (
        contactId: String,
        contactName: String,
        contactPhone: String,
        method: String,
        paid: Double,
        notes: String,
        dueDate: String,
        cashbox: Cashbox?
    ) -> Unit
) {
    val subtotal = lines.sumOf { it.subtotal }
    val totalQty = lines.sumOf { it.quantity }
    var selectedContactId by remember { mutableStateOf("") }
    var selectedContactName by remember { mutableStateOf(if (isSupplierFlow) "Supplier Umum" else "Pelanggan Umum") }
    var selectedContactPhone by remember { mutableStateOf("") }
    var selectedCashbox by remember { mutableStateOf(cashboxes.firstOrNull { it.defaultBox } ?: cashboxes.firstOrNull()) }
    var paymentMethod by remember { mutableStateOf("TUNAI") }
    var paidInput by remember(subtotal) { mutableStateOf(subtotal.toLong().toString()) }
    var dueDate by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    var showContactMenu by remember { mutableStateOf(false) }
    var showCashboxMenu by remember { mutableStateOf(false) }

    val paidNumeric = paidInput.toDoubleOrNull() ?: 0.0
    val change = (paidNumeric - subtotal).coerceAtLeast(0.0)
    val productMap = remember(products) { products.associateBy { it.id } }
    val hasStockIssue = requiresStock && lines.any { line ->
        val available = productMap[line.productId]?.stock ?: 0L
        available <= 0L || line.quantity > available
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .widthIn(max = 540.dp)
                .heightIn(max = 760.dp)
                .testTag("tx_payment_form_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pembayaran",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${txTypeLabel(txType)} • $totalQty item",
                            style = MaterialTheme.typography.labelMedium.merge(MonoNumberStyle),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Tutup Pembayaran")
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = "Subtotal",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = formatRupiah(subtotal),
                                style = MaterialTheme.typography.titleLarge.merge(MonoNumberStyle),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                text = "Bayar",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = formatRupiah(paidNumeric),
                                style = MaterialTheme.typography.titleLarge.merge(MonoNumberStyle),
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (paymentMethod != "TEMPO") {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = "Kembalian",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = formatRupiah(change),
                                    style = MaterialTheme.typography.titleLarge.merge(MonoNumberStyle),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { showContactMenu = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (isSupplierFlow) "Supplier: $selectedContactName" else "Pelanggan: $selectedContactName",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        DropdownMenu(expanded = showContactMenu, onDismissRequest = { showContactMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(if (isSupplierFlow) "Supplier Umum" else "Pelanggan Umum") },
                                onClick = {
                                    selectedContactId = ""
                                    selectedContactName = if (isSupplierFlow) "Supplier Umum" else "Pelanggan Umum"
                                    selectedContactPhone = ""
                                    showContactMenu = false
                                }
                            )
                            if (isSupplierFlow) {
                                suppliers.forEach { sup ->
                                    DropdownMenuItem(text = { Text(sup.name) }, onClick = {
                                        selectedContactId = sup.id
                                        selectedContactName = sup.name
                                        selectedContactPhone = sup.phone
                                        showContactMenu = false
                                    })
                                }
                            } else {
                                customers.forEach { cust ->
                                    DropdownMenuItem(text = { Text(cust.name) }, onClick = {
                                        selectedContactId = cust.id
                                        selectedContactName = cust.name
                                        selectedContactPhone = cust.phone
                                        showContactMenu = false
                                    })
                                }
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { showCashboxMenu = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = selectedCashbox?.name ?: "Pilih Cashbox",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        DropdownMenu(expanded = showCashboxMenu, onDismissRequest = { showCashboxMenu = false }) {
                            cashboxes.forEach { box ->
                                DropdownMenuItem(
                                    text = { Text("${box.name} (${formatRupiah(box.balance)})") },
                                    onClick = {
                                        selectedCashbox = box
                                        showCashboxMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text("Metode Pembayaran", style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("TUNAI", "QRIS", "TRANSFER", "TEMPO").forEach { m ->
                        FilterChip(
                            selected = paymentMethod == m,
                            onClick = {
                                paymentMethod = m
                                paidInput = if (m == "TEMPO") "0" else subtotal.toLong().toString()
                            },
                            label = { Text(if (m == "TEMPO") "Kredit / Tempo" else m) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = paidInput,
                    onValueChange = { if (it.all { ch -> ch.isDigit() }) paidInput = it },
                    label = { Text(if (paymentMethod == "TEMPO") "DP Dibayar (Rp)" else "Jumlah Bayar (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (paymentMethod == "TUNAI") {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            subtotal.toLong(),
                            50000L,
                            100000L,
                            200000L
                        ).distinct().forEach { preset ->
                            AssistChip(
                                onClick = { paidInput = preset.toString() },
                                label = { Text(formatRupiah(preset.toDouble())) }
                            )
                        }
                    }
                }

                if (paymentMethod == "TEMPO") {
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = dueDate,
                        onValueChange = { dueDate = it },
                        label = { Text("Jatuh Tempo (cth: 2026-12-30)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Catatan (Opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (hasStockIssue) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Ada produk dengan stok 0 atau jumlah melebihi stok. Kurangi atau hapus item dari daftar belanja terlebih dahulu.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = {
                        onSubmit(
                            selectedContactId,
                            selectedContactName,
                            selectedContactPhone,
                            paymentMethod,
                            paidNumeric,
                            notes,
                            dueDate,
                            selectedCashbox
                        )
                    },
                    enabled = !hasStockIssue && (paymentMethod == "TEMPO" || paidNumeric >= subtotal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("tx_confirm_payment_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.Payments, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Bayar", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
