package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.*
import com.example.ui.components.BarcodeScannerDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KasirTopBar
import com.example.ui.theme.LossRed
import com.example.ui.theme.MonoNumberStyle
import com.example.ui.theme.ProfitGreen
import com.example.ui.viewmodel.PosViewModel
import com.example.ui.viewmodel.UiState
import com.example.util.formatRupiah

@Composable
fun ProductCatalogScreen(
    initialTab: String,
    viewModel: PosViewModel,
    onBack: () -> Unit
) {
    val categoriesState by viewModel.categoriesState.collectAsStateWithLifecycle()
    val productsState by viewModel.productsState.collectAsStateWithLifecycle()
    val discountsState by viewModel.discountPackagesState.collectAsStateWithLifecycle()
    val tiersState by viewModel.priceTiersState.collectAsStateWithLifecycle()

    val categories = (categoriesState as? UiState.Success)?.data.orEmpty()
    val products = (productsState as? UiState.Success)?.data.orEmpty()
    val discounts = (discountsState as? UiState.Success)?.data.orEmpty()
    val tiers = (tiersState as? UiState.Success)?.data.orEmpty()

    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var editingProduct by remember { mutableStateOf<Product?>(null) }
    var showProductDialog by remember { mutableStateOf(false) }
    var editingCategory by remember { mutableStateOf<Category?>(null) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var adjustingProduct by remember { mutableStateOf<Product?>(null) }
    var editingDiscount by remember { mutableStateOf<DiscountPackage?>(null) }
    var showDiscountDialog by remember { mutableStateOf(false) }
    var editingTier by remember { mutableStateOf<PriceTier?>(null) }
    var showTierDialog by remember { mutableStateOf(false) }

    if (showProductDialog) {
        ProductFormDialog(
            initial = editingProduct,
            categories = categories,
            onDismiss = { showProductDialog = false; editingProduct = null },
            onSave = { prod ->
                showProductDialog = false
                editingProduct = null
                viewModel.saveProduct(prod)
            }
        )
    }

    if (showCategoryDialog) {
        CategoryFormDialog(
            initial = editingCategory,
            onDismiss = { showCategoryDialog = false; editingCategory = null },
            onSave = { cat ->
                showCategoryDialog = false
                editingCategory = null
                viewModel.saveCategory(cat)
            }
        )
    }

    adjustingProduct?.let { prod ->
        StockAdjustDialog(
            product = prod,
            onDismiss = { adjustingProduct = null },
            onConfirm = { newStock, reason ->
                adjustingProduct = null
                viewModel.adjustStock(prod, newStock, reason)
            }
        )
    }

    if (showDiscountDialog) {
        DiscountPackageDialog(
            initial = editingDiscount,
            onDismiss = { showDiscountDialog = false; editingDiscount = null },
            onSave = { pkg ->
                showDiscountDialog = false
                editingDiscount = null
                viewModel.saveDiscountPackage(pkg)
            }
        )
    }

    if (showTierDialog) {
        PriceTierDialog(
            initial = editingTier,
            onDismiss = { showTierDialog = false; editingTier = null },
            onSave = { tier ->
                showTierDialog = false
                editingTier = null
                viewModel.savePriceTier(tier)
            }
        )
    }

    Scaffold(
        topBar = {
            KasirTopBar(
                title = "Manajemen Produk",
                subtitle = "Kategori, Data Produk, Stok, Diskon & Harga",
                onBack = onBack
            )
        },
        floatingActionButton = {
            if (activeTab != "STOK") {
                ExtendedFloatingActionButton(
                    onClick = {
                        when (activeTab) {
                            "KATEGORI" -> { editingCategory = null; showCategoryDialog = true }
                            "PRODUK" -> { editingProduct = null; showProductDialog = true }
                            "DISKON" -> { editingDiscount = null; showDiscountDialog = true }
                            "LEVEL_HARGA" -> { editingTier = null; showTierDialog = true }
                        }
                    },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = {
                        Text(
                            when (activeTab) {
                                "KATEGORI" -> "Tambah Kategori"
                                "DISKON" -> "Tambah Diskon"
                                "LEVEL_HARGA" -> "Tambah Level"
                                else -> "Tambah Produk"
                            }
                        )
                    }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "PRODUK" to "Data Produk",
                    "KATEGORI" to "Kategori Produk",
                    "STOK" to "Data Stok",
                    "DISKON" to "Paket Diskon",
                    "LEVEL_HARGA" to "Level Harga"
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = activeTab == key,
                        onClick = { activeTab = key },
                        label = { Text(label) }
                    )
                }
            }

            when (activeTab) {
                "KATEGORI" -> {
                    if (categories.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Filled.Category,
                            title = "Belum Ada Kategori",
                            description = "Buat kategori produk seperti Minuman, Makanan, atau Sembako.",
                            actionLabel = "Tambah Kategori",
                            onAction = { editingCategory = null; showCategoryDialog = true }
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 88.dp)
                        ) {
                            items(categories, key = { it.id }) { cat ->
                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Icon(Icons.Filled.Label, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                            Text(cat.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        }
                                        Row {
                                            IconButton(onClick = { editingCategory = cat; showCategoryDialog = true }) {
                                                Icon(Icons.Filled.Edit, contentDescription = "Ubah")
                                            }
                                            IconButton(onClick = { viewModel.deleteCategory(cat.id) }) {
                                                Icon(Icons.Filled.Delete, contentDescription = "Hapus", tint = LossRed)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                "PRODUK" -> {
                    if (products.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Filled.Inventory2,
                            title = "Belum Ada Data Produk",
                            description = "Tambahkan produk beserta harga modal, harga jual, stok, dan barcode.",
                            actionLabel = "Tambah Produk",
                            onAction = { editingProduct = null; showProductDialog = true }
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 88.dp)
                        ) {
                            items(products, key = { it.id }) { prod ->
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { editingProduct = prod; showProductDialog = true }
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(prod.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            Text(
                                                text = "${prod.categoryName} • ${if (prod.barcode.isNotBlank()) prod.barcode else "Tanpa barcode"}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = "Jual: ${formatRupiah(prod.sellPrice)} | Stok: ${prod.stock} ${prod.unit}",
                                                style = MaterialTheme.typography.labelMedium.merge(MonoNumberStyle),
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        IconButton(onClick = { viewModel.deleteProduct(prod.id) }) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Hapus", tint = LossRed)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                "STOK" -> {
                    if (products.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Filled.Warehouse,
                            title = "Data Stok Kosong",
                            description = "Tambahkan produk di tab Data Produk untuk memantau dan menyesuaikan stok."
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 24.dp)
                        ) {
                            items(products, key = { it.id }) { prod ->
                                val isLow = prod.stock <= prod.minStock
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(prod.name, fontWeight = FontWeight.Bold)
                                            Text(
                                                text = "Stok: ${prod.stock} ${prod.unit} (Min: ${prod.minStock})",
                                                style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle),
                                                color = if (isLow) LossRed else ProfitGreen
                                            )
                                        }
                                        OutlinedButton(onClick = { adjustingProduct = prod }) {
                                            Text("Sesuaikan")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                "DISKON" -> {
                    if (discounts.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Filled.LocalOffer,
                            title = "Belum Ada Paket Diskon",
                            description = "Buat promo diskon persen (%) atau potongan rupiah untuk transaksi kasir.",
                            actionLabel = "Tambah Paket Diskon",
                            onAction = { editingDiscount = null; showDiscountDialog = true }
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 88.dp)
                        ) {
                            items(discounts, key = { it.id }) { pkg ->
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(pkg.name, fontWeight = FontWeight.Bold)
                                            val valueText = if (pkg.discountType == "PERCENT") "${pkg.discountValue.toInt()}%" else formatRupiah(pkg.discountValue)
                                            Text(
                                                text = "Potongan $valueText • Min. Belanja ${formatRupiah(pkg.minPurchase)}",
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                        Row {
                                            IconButton(onClick = { editingDiscount = pkg; showDiscountDialog = true }) {
                                                Icon(Icons.Filled.Edit, contentDescription = "Ubah")
                                            }
                                            IconButton(onClick = { viewModel.deleteDiscountPackage(pkg.id) }) {
                                                Icon(Icons.Filled.Delete, contentDescription = "Hapus", tint = LossRed)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                "LEVEL_HARGA" -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 88.dp)
                    ) {
                        items(tiers, key = { it.id }) { tier ->
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(tier.name, fontWeight = FontWeight.Bold)
                                        val adj = tier.adjustmentPercent
                                        Text(
                                            text = "Penyesuaian: ${if (adj >= 0) "+${adj.toInt()}%" else "${adj.toInt()}%"} • ${tier.description}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row {
                                        IconButton(onClick = { editingTier = tier; showTierDialog = true }) {
                                            Icon(Icons.Filled.Edit, contentDescription = "Ubah")
                                        }
                                        IconButton(onClick = { viewModel.deletePriceTier(tier.id) }) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Hapus", tint = LossRed)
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

@Composable
private fun ProductFormDialog(
    initial: Product?,
    categories: List<Category>,
    onDismiss: () -> Unit,
    onSave: (Product) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var sku by remember { mutableStateOf(initial?.sku ?: "") }
    var barcode by remember { mutableStateOf(initial?.barcode ?: "") }
    var categoryName by remember { mutableStateOf(initial?.categoryName ?: categories.firstOrNull()?.name ?: "Umum") }
    var categoryId by remember { mutableStateOf(initial?.categoryId ?: categories.firstOrNull()?.id ?: "") }
    var buyPrice by remember { mutableStateOf(initial?.buyPrice?.toLong()?.toString() ?: "0") }
    var sellPrice by remember { mutableStateOf(initial?.sellPrice?.toLong()?.toString() ?: "") }
    var stock by remember { mutableStateOf(initial?.stock?.toString() ?: "0") }
    var minStock by remember { mutableStateOf(initial?.minStock?.toString() ?: "5") }
    var unit by remember { mutableStateOf(initial?.unit ?: "Pcs") }
    var showCategoryDropdown by remember { mutableStateOf(false) }
    var showScanner by remember { mutableStateOf(false) }

    if (showScanner) {
        BarcodeScannerDialog(
            title = "Scan Barcode Produk",
            onDismiss = { showScanner = false },
            onBarcodeDetected = { code ->
                barcode = code
                showScanner = false
            }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Tambah Produk" else "Edit Produk", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama Produk *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = barcode,
                        onValueChange = { barcode = it },
                        label = { Text("Barcode") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    FilledTonalIconButton(onClick = { showScanner = true }) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = "Scan Barcode")
                    }
                }
                OutlinedTextField(
                    value = sku,
                    onValueChange = { sku = it },
                    label = { Text("Kode SKU") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Box {
                    OutlinedButton(onClick = { showCategoryDropdown = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Kategori: $categoryName")
                    }
                    DropdownMenu(expanded = showCategoryDropdown, onDismissRequest = { showCategoryDropdown = false }) {
                        DropdownMenuItem(text = { Text("Umum") }, onClick = {
                            categoryId = ""; categoryName = "Umum"; showCategoryDropdown = false
                        })
                        categories.forEach { c ->
                            DropdownMenuItem(text = { Text(c.name) }, onClick = {
                                categoryId = c.id; categoryName = c.name; showCategoryDropdown = false
                            })
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = buyPrice,
                        onValueChange = { if (it.all { c -> c.isDigit() }) buyPrice = it },
                        label = { Text("Harga Beli") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = sellPrice,
                        onValueChange = { if (it.all { c -> c.isDigit() }) sellPrice = it },
                        label = { Text("Harga Jual *") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = stock,
                        onValueChange = { if (it.all { c -> c.isDigit() }) stock = it },
                        label = { Text("Stok") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = minStock,
                        onValueChange = { if (it.all { c -> c.isDigit() }) minStock = it },
                        label = { Text("Min. Stok") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = unit,
                    onValueChange = { unit = it },
                    label = { Text("Satuan (Pcs/Box/Cup)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        (initial ?: Product()).copy(
                            name = name,
                            sku = sku,
                            barcode = barcode,
                            categoryId = categoryId,
                            categoryName = categoryName,
                            buyPrice = buyPrice.toDoubleOrNull() ?: 0.0,
                            sellPrice = sellPrice.toDoubleOrNull() ?: 0.0,
                            stock = stock.toLongOrNull() ?: 0L,
                            minStock = minStock.toLongOrNull() ?: 5L,
                            unit = unit.ifBlank { "Pcs" },
                            active = true
                        )
                    )
                },
                enabled = name.isNotBlank() && (sellPrice.toDoubleOrNull() ?: -1.0) >= 0
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun CategoryFormDialog(
    initial: Category?,
    onDismiss: () -> Unit,
    onSave: (Category) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Tambah Kategori" else "Ubah Kategori") },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Nama Kategori") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave((initial ?: Category()).copy(name = name)) },
                enabled = name.isNotBlank()
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun StockAdjustDialog(
    product: Product,
    onDismiss: () -> Unit,
    onConfirm: (Long, String) -> Unit
) {
    var stockInput by remember { mutableStateOf(product.stock.toString()) }
    var reason by remember { mutableStateOf("Stock Opname") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Penyesuaian Stok: ${product.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = stockInput,
                    onValueChange = { if (it.all { c -> c.isDigit() }) stockInput = it },
                    label = { Text("Jumlah Stok Baru (${product.unit})") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = reason,
                    onValueChange = { reason = it },
                    label = { Text("Alasan (Stok Masuk / Opname)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(stockInput.toLongOrNull() ?: product.stock, reason) },
                enabled = stockInput.toLongOrNull() != null
            ) { Text("Update Stok") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun DiscountPackageDialog(
    initial: DiscountPackage?,
    onDismiss: () -> Unit,
    onSave: (DiscountPackage) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var type by remember { mutableStateOf(initial?.discountType ?: "PERCENT") }
    var value by remember { mutableStateOf(initial?.discountValue?.toLong()?.toString() ?: "") }
    var minPurchase by remember { mutableStateOf(initial?.minPurchase?.toLong()?.toString() ?: "0") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Tambah Paket Diskon" else "Edit Paket Diskon") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama Promo / Paket") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = type == "PERCENT", onClick = { type = "PERCENT" }, label = { Text("Persen (%)") })
                    FilterChip(selected = type == "AMOUNT", onClick = { type = "AMOUNT" }, label = { Text("Nominal (Rp)") })
                }
                OutlinedTextField(
                    value = value,
                    onValueChange = { if (it.all { c -> c.isDigit() }) value = it },
                    label = { Text(if (type == "PERCENT") "Nilai Diskon (%)" else "Potongan (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = minPurchase,
                    onValueChange = { if (it.all { c -> c.isDigit() }) minPurchase = it },
                    label = { Text("Minimal Belanja (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        (initial ?: DiscountPackage()).copy(
                            name = name,
                            discountType = type,
                            discountValue = value.toDoubleOrNull() ?: 0.0,
                            minPurchase = minPurchase.toDoubleOrNull() ?: 0.0,
                            active = true
                        )
                    )
                },
                enabled = name.isNotBlank() && (value.toDoubleOrNull() ?: 0.0) > 0
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun PriceTierDialog(
    initial: PriceTier?,
    onDismiss: () -> Unit,
    onSave: (PriceTier) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var adjustment by remember { mutableStateOf(initial?.adjustmentPercent?.toInt()?.toString() ?: "0") }
    var desc by remember { mutableStateOf(initial?.description ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Tambah Level Harga" else "Edit Level Harga") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama Level (cth: Grosir, Reseller)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = adjustment,
                    onValueChange = { adjustment = it },
                    label = { Text("Penyesuaian % (cth: -10 atau 15)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Deskripsi") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        (initial ?: PriceTier()).copy(
                            name = name,
                            adjustmentPercent = adjustment.toDoubleOrNull() ?: 0.0,
                            description = desc
                        )
                    )
                },
                enabled = name.isNotBlank()
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
