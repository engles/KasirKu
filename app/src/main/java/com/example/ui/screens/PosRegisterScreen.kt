package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.model.*
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.OperatorPinPromptDialog
import com.example.ui.components.ReceiptDialog
import com.example.ui.theme.MonoNumberStyle
import com.example.ui.viewmodel.PosViewModel
import com.example.ui.viewmodel.UiState
import com.example.util.PinSecurityHelper
import com.example.util.ReceiptSharePrinterHelper
import com.example.util.formatQueueCode
import com.example.util.formatRupiah

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PosRegisterScreen(
    viewModel: PosViewModel,
    onNavigateToProducts: () -> Unit,
    onNavigateToSalesHistory: () -> Unit
) {
    val context = LocalContext.current
    val registerState by viewModel.registerState.collectAsStateWithLifecycle()
    val storeState by viewModel.storeProfileState.collectAsStateWithLifecycle()
    val productsState by viewModel.productsState.collectAsStateWithLifecycle()
    val categoriesState by viewModel.categoriesState.collectAsStateWithLifecycle()
    val customersState by viewModel.customersState.collectAsStateWithLifecycle()
    val priceTiersState by viewModel.priceTiersState.collectAsStateWithLifecycle()
    val discountsState by viewModel.discountPackagesState.collectAsStateWithLifecycle()
    val cashboxesState by viewModel.cashboxesState.collectAsStateWithLifecycle()
    val operatorsState by viewModel.operatorsState.collectAsStateWithLifecycle()

    val store = (storeState as? UiState.Success)?.data ?: StoreProfile()
    val products = (productsState as? UiState.Success)?.data.orEmpty()
    val categories = (categoriesState as? UiState.Success)?.data.orEmpty()
    val customers = (customersState as? UiState.Success)?.data.orEmpty()
    val priceTiers = (priceTiersState as? UiState.Success)?.data.orEmpty()
    val discounts = (discountsState as? UiState.Success)?.data.orEmpty()
    val cashboxes = (cashboxesState as? UiState.Success)?.data.orEmpty()
    val operators = (operatorsState as? UiState.Success)?.data.orEmpty()

    var showScanner by remember { mutableStateOf(false) }
    var showCartSheet by remember { mutableStateOf(false) }
    var showPaymentDialog by remember { mutableStateOf(false) }
    var showOperatorPicker by remember { mutableStateOf(false) }
    var pendingPinOperator by remember { mutableStateOf<Operator?>(null) }
    var barcodeQuickInput by remember { mutableStateOf("") }

    val storeLogoFile = remember { ReceiptSharePrinterHelper.loadInternalAssetFile(context, "store_logo.jpg") }
    val totals = viewModel.calculateCartTotals(registerState, store)
    val totalQty = registerState.cart.sumOf { it.quantity }
    val activeOp = registerState.activeOperator?.let { sel ->
        operators.firstOrNull { it.id == sel.id } ?: sel
    } ?: operators.firstOrNull { it.active }
    val canLockScreen = store.pinEnabled && PinSecurityHelper.hasAnyConfiguredPin(store, operators)

    val filteredProducts = remember(products, registerState.searchQuery, registerState.selectedCategory) {
        products.filter { p ->
            val matchCat = registerState.selectedCategory == "Semua" || p.categoryName == registerState.selectedCategory
            val q = registerState.searchQuery.trim()
            val matchQuery = q.isBlank() ||
                p.name.contains(q, ignoreCase = true) ||
                p.barcode.contains(q, ignoreCase = true) ||
                p.sku.contains(q, ignoreCase = true)
            matchCat && matchQuery
        }
    }

    if (showScanner) {
        BarcodeScannerDialog(
            title = "Scan Barcode Penjualan",
            onDismiss = { showScanner = false },
            onBarcodeDetected = { code ->
                showScanner = false
                viewModel.addProductByBarcode(code)
            }
        )
    }

    registerState.lastReceipt?.let { receipt ->
        ReceiptDialog(
            transaction = receipt,
            storeProfile = store,
            onDismiss = { viewModel.dismissReceipt() },
            onStatusMessage = { viewModel.showMessage(it) }
        )
    }

    fun requestSelectOperator(target: Operator) {
        if (target.id == activeOp?.id) {
            showOperatorPicker = false
            return
        }
        val requiredPin = if (target.pinCode.isNotBlank()) target.pinCode else if (store.pinEnabled) store.pinHash else ""
        if (requiredPin.isNotBlank()) {
            showOperatorPicker = false
            pendingPinOperator = target
        } else {
            viewModel.selectOperator(target)
            showOperatorPicker = false
        }
    }

    pendingPinOperator?.let { target ->
        val expected = if (target.pinCode.isNotBlank()) target.pinCode else store.pinHash
        OperatorPinPromptDialog(
            targetOperator = target,
            expectedPin = expected,
            onDismiss = { pendingPinOperator = null },
            onVerified = {
                viewModel.selectOperator(target)
                viewModel.showMessage("Operator aktif: ${target.name}")
                pendingPinOperator = null
            }
        )
    }

    if (showOperatorPicker) {
        AlertDialog(
            onDismissRequest = { showOperatorPicker = false },
            title = { Text("Pilih Operator Kasir") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    operators.filter { it.active }.forEach { op ->
                        ListItem(
                            headlineContent = { Text(op.name, fontWeight = FontWeight.SemiBold) },
                            supportingContent = {
                                Text("Role: ${op.role}${if (op.pinCode.isNotBlank()) " • PIN User Aktif" else ""}")
                            },
                            leadingContent = {
                                RadioButton(
                                    selected = activeOp?.id == op.id,
                                    onClick = { requestSelectOperator(op) }
                                )
                            },
                            modifier = Modifier.clickable { requestSelectOperator(op) }
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOperatorPicker = false }) { Text("Tutup") }
            }
        )
    }

    if (showCartSheet && registerState.cart.isNotEmpty()) {
        CartItemsBottomSheet(
            registerState = registerState,
            totals = totals,
            products = products,
            onDismiss = { showCartSheet = false },
            onUpdateQty = viewModel::updateCartQuantity,
            onClearCart = {
                viewModel.clearCart()
                showCartSheet = false
            },
            onProceedToPayment = {
                showCartSheet = false
                showPaymentDialog = true
            }
        )
    }

    if (showPaymentDialog && registerState.cart.isNotEmpty()) {
        PaymentFormDialog(
            registerState = registerState,
            store = store,
            totals = totals,
            products = products,
            customers = customers,
            priceTiers = priceTiers,
            discounts = discounts,
            cashboxes = cashboxes,
            onDismiss = { showPaymentDialog = false },
            onSelectCustomer = viewModel::selectCustomer,
            onSelectTier = viewModel::selectPriceTier,
            onSelectDiscount = viewModel::selectDiscountPackage,
            onSelectCashbox = viewModel::selectCashbox,
            onCheckout = { method, paid, notes, dueDate ->
                showPaymentDialog = false
                viewModel.checkoutSale(method, paid, notes, dueDate)
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Store & Queue Header
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        if (storeLogoFile != null) {
                            AsyncImage(
                                model = storeLogoFile,
                                contentDescription = "Logo Toko",
                                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Image(
                                painter = painterResource(id = R.drawable.img_default_store_logo_1797249032888),
                                contentDescription = "Logo Toko",
                                modifier = Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)),
                                contentScale = ContentScale.Crop
                            )
                        }
                        Column {
                            Text(
                                text = store.storeName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { showOperatorPicker = true }
                            ) {
                                Icon(
                                    Icons.Filled.Badge,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Kasir: ${activeOp?.name ?: "Owner"} (${activeOp?.role ?: "OWNER"})",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (store.posMode == "RESTO_ANTRIAN" && store.queueEnabled) {
                            AssistChip(
                                onClick = { viewModel.resetQueueNumber() },
                                label = {
                                    Text(
                                        text = "Antrian ${formatQueueCode(store.queuePrefix, store.nextQueueNumber)}",
                                        style = MaterialTheme.typography.labelMedium.merge(MonoNumberStyle)
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.ConfirmationNumber,
                                        contentDescription = "Nomor Antrian",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            )
                        }
                        if (canLockScreen) {
                            IconButton(onClick = { viewModel.setUnlocked(false) }) {
                                Icon(Icons.Filled.Lock, contentDescription = "Kunci Aplikasi")
                            }
                        }
                        IconButton(onClick = onNavigateToSalesHistory) {
                            Icon(Icons.Filled.History, contentDescription = "Riwayat Penjualan")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Search & Barcode Scanner Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = registerState.searchQuery,
                        onValueChange = {
                            viewModel.setSearchQuery(it)
                            barcodeQuickInput = it
                        },
                        placeholder = { Text("Cari nama / scan barcode...") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (registerState.searchQuery.isNotBlank()) {
                                IconButton(onClick = {
                                    viewModel.setSearchQuery("")
                                    barcodeQuickInput = ""
                                }) {
                                    Icon(Icons.Filled.Clear, contentDescription = "Hapus pencarian")
                                }
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (barcodeQuickInput.isNotBlank() && viewModel.addProductByBarcode(barcodeQuickInput)) {
                                    viewModel.setSearchQuery("")
                                    barcodeQuickInput = ""
                                }
                            }
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("pos_search_input")
                    )

                    FilledTonalIconButton(
                        onClick = { showScanner = true },
                        modifier = Modifier
                            .size(52.dp)
                            .testTag("pos_barcode_scan_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.QrCodeScanner,
                            contentDescription = "Scan Barcode Kamera"
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Category Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = registerState.selectedCategory == "Semua",
                        onClick = { viewModel.setSelectedCategory("Semua") },
                        label = { Text("Semua") }
                    )
                    categories.forEach { cat ->
                        FilterChip(
                            selected = registerState.selectedCategory == cat.name,
                            onClick = { viewModel.setSelectedCategory(cat.name) },
                            label = { Text(cat.name) }
                        )
                    }
                }
            }
        }

        // Product Grid + Floating Cart Dock
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (productsState) {
                is UiState.Loading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                is UiState.Error -> {
                    EmptyStateCard(
                        icon = Icons.Filled.Warning,
                        title = "Gagal Memuat Produk",
                        description = (productsState as UiState.Error).message
                    )
                }
                is UiState.Success -> {
                    if (filteredProducts.isEmpty()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            EmptyStateCard(
                                icon = Icons.Filled.Inventory2,
                                title = if (products.isEmpty()) "Belum Ada Produk" else "Produk Tidak Ditemukan",
                                description = if (products.isEmpty()) {
                                    "Tambahkan produk pertama Anda di menu Data Produk untuk mulai berjualan."
                                } else {
                                    "Coba kata kunci lain atau scan barcode produk lain."
                                },
                                actionLabel = if (products.isEmpty()) "Tambah Produk" else null,
                                onAction = if (products.isEmpty()) onNavigateToProducts else null
                            )
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 156.dp),
                            contentPadding = PaddingValues(
                                start = 14.dp,
                                top = 14.dp,
                                end = 14.dp,
                                bottom = if (registerState.cart.isNotEmpty()) 104.dp else 16.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(filteredProducts, key = { it.id }) { product ->
                                val inCartQty = registerState.cart.firstOrNull { it.product.id == product.id }?.quantity ?: 0L
                                val displayPrice = viewModel.unitPriceWithTier(product.sellPrice, registerState.selectedPriceTier)
                                PosProductCard(
                                    product = product,
                                    displayPrice = displayPrice,
                                    inCartQty = inCartQty,
                                    onClick = { viewModel.addProductToCart(product) }
                                )
                            }
                        }
                    }
                }
            }

            // Floating Dock Checkout Bar
            androidx.compose.animation.AnimatedVisibility(
                visible = registerState.cart.isNotEmpty(),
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
                        .testTag("pos_cart_bar")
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
                                .testTag("pos_cart_area")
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
                                    text = formatRupiah(totals.grandTotal),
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
                                .testTag("pos_bayar_button")
                        ) {
                            Icon(Icons.Filled.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Bayar", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PosProductCard(
    product: Product,
    displayPrice: Double,
    inCartQty: Long,
    onClick: () -> Unit
) {
    val isOutOfStock = product.stock <= 0L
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
                if (inCartQty > 0) {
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
                    text = if (isOutOfStock) "Stok 0" else "Stok ${product.stock}",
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
private fun CartItemsBottomSheet(
    registerState: com.example.ui.viewmodel.PosRegisterUiState,
    totals: com.example.ui.viewmodel.CartTotals,
    products: List<Product>,
    onDismiss: () -> Unit,
    onUpdateQty: (String, Long) -> Unit,
    onClearCart: () -> Unit,
    onProceedToPayment: () -> Unit
) {
    val productMap = remember(products) { products.associateBy { it.id } }
    val totalQty = registerState.cart.sumOf { it.quantity }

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
                        text = "${registerState.cart.size} produk • $totalQty item",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = onClearCart,
                    modifier = Modifier.testTag("cart_clear_button")
                ) {
                    Text("Kosongkan", color = MaterialTheme.colorScheme.error)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            registerState.cart.forEach { item ->
                val availableStock = productMap[item.product.id]?.stock ?: item.product.stock
                val lineTotal = item.product.sellPrice * item.quantity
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
                                text = item.product.name,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatRupiah(item.product.sellPrice)} • Stok $availableStock",
                                style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle),
                                color = if (availableStock <= 0L || item.quantity > availableStock) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Text(
                                text = "Subtotal: ${formatRupiah(lineTotal)}",
                                style = MaterialTheme.typography.labelMedium.merge(MonoNumberStyle),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { onUpdateQty(item.product.id, item.quantity - 1) },
                                modifier = Modifier.testTag("cart_dec_${item.product.id}")
                            ) {
                                Icon(Icons.Filled.RemoveCircleOutline, contentDescription = "Kurangi")
                            }
                            Text(
                                text = "${item.quantity}",
                                style = MaterialTheme.typography.titleSmall.merge(MonoNumberStyle),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                            IconButton(
                                onClick = { onUpdateQty(item.product.id, item.quantity + 1) },
                                enabled = availableStock > 0L && item.quantity < availableStock,
                                modifier = Modifier.testTag("cart_inc_${item.product.id}")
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
                    text = formatRupiah(totals.grandTotal),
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
                        .testTag("cart_to_payment_button")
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
private fun PaymentFormDialog(
    registerState: com.example.ui.viewmodel.PosRegisterUiState,
    store: StoreProfile,
    totals: com.example.ui.viewmodel.CartTotals,
    products: List<Product>,
    customers: List<Customer>,
    priceTiers: List<PriceTier>,
    discounts: List<DiscountPackage>,
    cashboxes: List<Cashbox>,
    onDismiss: () -> Unit,
    onSelectCustomer: (Customer?) -> Unit,
    onSelectTier: (PriceTier?) -> Unit,
    onSelectDiscount: (DiscountPackage?) -> Unit,
    onSelectCashbox: (Cashbox?) -> Unit,
    onCheckout: (paymentMethod: String, paidAmount: Double, notes: String, dueDate: String) -> Unit
) {
    var paymentMethod by remember { mutableStateOf("TUNAI") }
    var paidInput by remember(totals.grandTotal) { mutableStateOf(totals.grandTotal.toLong().toString()) }
    var notes by remember { mutableStateOf("") }
    var dueDateText by remember { mutableStateOf("") }
    var showCustomerMenu by remember { mutableStateOf(false) }
    var showTierMenu by remember { mutableStateOf(false) }
    var showDiscountMenu by remember { mutableStateOf(false) }
    var showCashboxMenu by remember { mutableStateOf(false) }

    val activeCashbox = registerState.selectedCashbox
        ?: cashboxes.firstOrNull { it.defaultBox }
        ?: cashboxes.firstOrNull()

    val paidNumeric = paidInput.toDoubleOrNull() ?: 0.0
    val change = (paidNumeric - totals.grandTotal).coerceAtLeast(0.0)
    val productMap = remember(products) { products.associateBy { it.id } }
    val hasStockIssue = registerState.cart.any { item ->
        val available = productMap[item.product.id]?.stock ?: item.product.stock
        available <= 0L || item.quantity > available
    }
    val totalQty = registerState.cart.sumOf { it.quantity }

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
                .testTag("payment_form_dialog")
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
                            text = "$totalQty item",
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
                                text = formatRupiah(totals.subtotal),
                                style = MaterialTheme.typography.titleLarge.merge(MonoNumberStyle),
                                fontWeight = FontWeight.Bold
                            )
                        }
                        if (totals.discountAmount > 0) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = "Diskon",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "-${formatRupiah(totals.discountAmount)}",
                                    style = MaterialTheme.typography.titleMedium.merge(MonoNumberStyle),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (totals.taxAmount > 0) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = "Pajak (${store.taxPercent.toInt()}%)",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = formatRupiah(totals.taxAmount),
                                    style = MaterialTheme.typography.titleMedium.merge(MonoNumberStyle),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        if (totals.discountAmount > 0 || totals.taxAmount > 0) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = "Total",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = formatRupiah(totals.grandTotal),
                                    style = MaterialTheme.typography.titleLarge.merge(MonoNumberStyle),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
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

                // Customer, Price Tier, Discount, Cashbox selectors
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { showCustomerMenu = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = registerState.selectedCustomer?.name ?: "Pelanggan: Umum",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        DropdownMenu(expanded = showCustomerMenu, onDismissRequest = { showCustomerMenu = false }) {
                            DropdownMenuItem(text = { Text("Umum") }, onClick = {
                                onSelectCustomer(null); showCustomerMenu = false
                            })
                            customers.forEach { cust ->
                                DropdownMenuItem(text = { Text("${cust.name} (${cust.priceTierName})") }, onClick = {
                                    onSelectCustomer(cust); showCustomerMenu = false
                                })
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { showTierMenu = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Level: ${registerState.selectedPriceTier?.name ?: "Reguler"}",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        DropdownMenu(expanded = showTierMenu, onDismissRequest = { showTierMenu = false }) {
                            priceTiers.forEach { tier ->
                                DropdownMenuItem(
                                    text = { Text("${tier.name} (${tier.adjustmentPercent.toInt()}%)") },
                                    onClick = { onSelectTier(tier); showTierMenu = false }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { showDiscountMenu = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = registerState.selectedDiscount?.name ?: "Diskon: Tidak Ada",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        DropdownMenu(expanded = showDiscountMenu, onDismissRequest = { showDiscountMenu = false }) {
                            DropdownMenuItem(text = { Text("Tanpa Diskon") }, onClick = {
                                onSelectDiscount(null); showDiscountMenu = false
                            })
                            discounts.filter { it.active }.forEach { pkg ->
                                val desc = if (pkg.discountType == "PERCENT") "${pkg.discountValue.toInt()}%" else formatRupiah(pkg.discountValue)
                                DropdownMenuItem(
                                    text = { Text("${pkg.name} (-$desc)") },
                                    onClick = { onSelectDiscount(pkg); showDiscountMenu = false }
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedButton(
                            onClick = { showCashboxMenu = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = activeCashbox?.name ?: "Pilih Cashbox",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        DropdownMenu(expanded = showCashboxMenu, onDismissRequest = { showCashboxMenu = false }) {
                            cashboxes.forEach { box ->
                                DropdownMenuItem(
                                    text = { Text("${box.name} (${formatRupiah(box.balance)})") },
                                    onClick = { onSelectCashbox(box); showCashboxMenu = false }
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
                    listOf("TUNAI", "QRIS", "TRANSFER", "TEMPO").forEach { method ->
                        FilterChip(
                            selected = paymentMethod == method,
                            onClick = {
                                paymentMethod = method
                                paidInput = if (method == "TEMPO") "0" else totals.grandTotal.toLong().toString()
                            },
                            label = { Text(if (method == "TEMPO") "Kredit / Piutang" else method) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = paidInput,
                    onValueChange = { if (it.all { ch -> ch.isDigit() }) paidInput = it },
                    label = { Text(if (paymentMethod == "TEMPO") "Uang Muka / DP (Rp)" else "Jumlah Bayar (Rp)") },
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
                            totals.grandTotal.toLong(),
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
                        value = dueDateText,
                        onValueChange = { dueDateText = it },
                        label = { Text("Jatuh Tempo Piutang (cth: 2026-12-30)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Catatan Nota (Opsional)") },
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
                    onClick = { onCheckout(paymentMethod, paidNumeric, notes, dueDateText) },
                    enabled = !hasStockIssue && (paymentMethod == "TEMPO" || paidNumeric >= totals.grandTotal),
                    modifier = Modifier.fillMaxWidth().height(52.dp).testTag("confirm_checkout_button"),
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
