package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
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
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KasirTopBar
import com.example.ui.components.ReceiptDialog
import com.example.ui.theme.LossRed
import com.example.ui.theme.MonoNumberStyle
import com.example.ui.theme.ProfitGreen
import com.example.ui.viewmodel.PosViewModel
import com.example.ui.viewmodel.UiState
import com.example.util.formatDateTime
import com.example.util.formatRupiah

@Composable
fun ProductSupplyReturnScreen(
    initialTxType: String,
    viewModel: PosViewModel,
    onBack: () -> Unit
) {
    val storeState by viewModel.storeProfileState.collectAsStateWithLifecycle()
    val productsState by viewModel.productsState.collectAsStateWithLifecycle()
    val customersState by viewModel.customersState.collectAsStateWithLifecycle()
    val suppliersState by viewModel.suppliersState.collectAsStateWithLifecycle()
    val cashboxesState by viewModel.cashboxesState.collectAsStateWithLifecycle()
    val txsState by viewModel.productTransactionsState.collectAsStateWithLifecycle()

    val store = (storeState as? UiState.Success)?.data ?: StoreProfile()
    val products = (productsState as? UiState.Success)?.data.orEmpty()
    val customers = (customersState as? UiState.Success)?.data.orEmpty()
    val suppliers = (suppliersState as? UiState.Success)?.data.orEmpty()
    val cashboxes = (cashboxesState as? UiState.Success)?.data.orEmpty()
    val transactions = (txsState as? UiState.Success)?.data.orEmpty()

    var activeType by remember(initialTxType) { mutableStateOf(initialTxType) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var previewTx by remember { mutableStateOf<ProductTransaction?>(null) }

    val filteredTx = remember(transactions, activeType) {
        if (activeType == "ALL") transactions else transactions.filter { it.txType == activeType }
    }

    previewTx?.let { tx ->
        ReceiptDialog(
            transaction = tx,
            storeProfile = store,
            onDismiss = { previewTx = null },
            onStatusMessage = { viewModel.showMessage(it) }
        )
    }

    if (showCreateDialog) {
        SupplyReturnFormDialog(
            txType = if (activeType == "ALL") "PEMBELIAN" else activeType,
            products = products,
            customers = customers,
            suppliers = suppliers,
            cashboxes = cashboxes,
            onDismiss = { showCreateDialog = false },
            onSubmit = { contactId, contactName, contactPhone, method, paid, notes, due, items, box ->
                showCreateDialog = false
                viewModel.submitSupplyOrReturnTransaction(
                    txType = if (activeType == "ALL") "PEMBELIAN" else activeType,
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

    Scaffold(
        topBar = {
            KasirTopBar(
                title = "Transaksi Produk",
                subtitle = "Penjualan, Retur & Pembelian Stok",
                onBack = onBack
            )
        },
        floatingActionButton = {
            if (activeType != "PENJUALAN" && activeType != "ALL") {
                ExtendedFloatingActionButton(
                    onClick = { showCreateDialog = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Catat ${txTypeLabel(activeType)}") }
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
                    "PENJUALAN" to "Penjualan",
                    "RETUR_PENJUALAN" to "Retur Penjualan",
                    "PEMBELIAN" to "Pembelian",
                    "RETUR_PEMBELIAN" to "Retur Pembelian",
                    "ALL" to "Semua"
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = activeType == key,
                        onClick = { activeType = key },
                        label = { Text(label) }
                    )
                }
            }

            if (filteredTx.isEmpty()) {
                EmptyStateCard(
                    icon = Icons.Filled.ReceiptLong,
                    title = "Belum Ada Transaksi ${txTypeLabel(activeType)}",
                    description = "Catat transaksi baru atau ubah filter kategori di atas.",
                    actionLabel = if (activeType != "PENJUALAN" && activeType != "ALL") "Catat Sekarang" else null,
                    onAction = if (activeType != "PENJUALAN" && activeType != "ALL") {
                        { showCreateDialog = true }
                    } else null
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    items(filteredTx, key = { it.id }) { tx ->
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
                                            text = txTypeLabel(tx.txType),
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
                                        text = (if (isInflow) "+" else "-") + formatRupiah(tx.totalAmount),
                                        style = MaterialTheme.typography.titleMedium.merge(MonoNumberStyle),
                                        color = if (isInflow) ProfitGreen else LossRed,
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

private fun txTypeLabel(txType: String): String = when (txType) {
    "PENJUALAN" -> "Penjualan"
    "RETUR_PENJUALAN" -> "Retur Penjualan"
    "PEMBELIAN" -> "Pembelian"
    "RETUR_PEMBELIAN" -> "Retur Pembelian"
    else -> "Semua"
}

@Composable
private fun SupplyReturnFormDialog(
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
    val isSupplierFlow = txType == "PEMBELIAN" || txType == "RETUR_PEMBELIAN"
    val requiresStock = txType == "RETUR_PEMBELIAN"
    var selectedContactId by remember { mutableStateOf("") }
    var selectedContactName by remember { mutableStateOf(if (isSupplierFlow) "Supplier Umum" else "Pelanggan Umum") }
    var selectedContactPhone by remember { mutableStateOf("") }
    var selectedCashbox by remember { mutableStateOf(cashboxes.firstOrNull { it.defaultBox } ?: cashboxes.firstOrNull()) }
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
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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

                if (paymentMethod == "TEMPO" && txType == "PEMBELIAN") {
                    OutlinedTextField(
                        value = paidInput,
                        onValueChange = { if (it.all { ch -> ch.isDigit() }) paidInput = it },
                        label = { Text("DP Dibayar (Rp)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = dueDate,
                        onValueChange = { dueDate = it },
                        label = { Text("Jatuh Tempo (cth: 2026-12-30)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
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
