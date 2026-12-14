package com.example.ui.screens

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
import com.example.data.model.Cashbox
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KasirTopBar
import com.example.ui.components.SummaryMetricCard
import com.example.ui.theme.LossRed
import com.example.ui.theme.MonoNumberStyle
import com.example.ui.theme.ProfitGreen
import com.example.ui.viewmodel.PosViewModel
import com.example.ui.viewmodel.UiState
import com.example.util.formatDateTime
import com.example.util.formatRupiah

@Composable
fun FinanceCashboxScreen(
    initialTab: String,
    viewModel: PosViewModel,
    onBack: () -> Unit
) {
    val cashboxesState by viewModel.cashboxesState.collectAsStateWithLifecycle()
    val flowsState by viewModel.cashFlowsState.collectAsStateWithLifecycle()

    val cashboxes = (cashboxesState as? UiState.Success)?.data.orEmpty()
    val flows = (flowsState as? UiState.Success)?.data.orEmpty()

    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var showAddCashbox by remember { mutableStateOf(false) }
    var showAdjustDialog by remember { mutableStateOf<Pair<Boolean, Cashbox?>?>(null) }
    var showTransferDialog by remember { mutableStateOf(false) }

    val totalCashBalance = cashboxes.sumOf { it.balance }

    if (showAddCashbox) {
        AddCashboxDialog(
            onDismiss = { showAddCashbox = false },
            onSave = { box ->
                showAddCashbox = false
                viewModel.saveCashbox(box)
            }
        )
    }

    showAdjustDialog?.let { (isAddition, presetBox) ->
        AdjustBalanceDialog(
            isAddition = isAddition,
            cashboxes = cashboxes,
            preset = presetBox,
            onDismiss = { showAdjustDialog = null },
            onConfirm = { box, amount, note ->
                showAdjustDialog = null
                viewModel.adjustCashboxBalance(box, isAddition, amount, note)
            }
        )
    }

    if (showTransferDialog) {
        TransferBalanceDialog(
            cashboxes = cashboxes,
            onDismiss = { showTransferDialog = false },
            onTransfer = { from, to, amount, note ->
                showTransferDialog = false
                viewModel.transferCashboxBalance(from, to, amount, note)
            }
        )
    }

    Scaffold(
        topBar = {
            KasirTopBar(
                title = "Keuangan & Cashbox",
                subtitle = "Saldo Laci, Arus Uang & Mutasi Kas",
                onBack = onBack
            )
        },
        floatingActionButton = {
            if (activeTab == "CASHBOX") {
                ExtendedFloatingActionButton(
                    onClick = { showAddCashbox = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Tambah Cashbox") }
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
                FilterChip(selected = activeTab == "CASHBOX", onClick = { activeTab = "CASHBOX" }, label = { Text("Cashbox") })
                FilterChip(selected = activeTab == "ARUS_UANG", onClick = { activeTab = "ARUS_UANG" }, label = { Text("Arus Uang") })
                FilterChip(
                    selected = false,
                    onClick = { showAdjustDialog = true to cashboxes.firstOrNull() },
                    label = { Text("+ Tambah Saldo") }
                )
                FilterChip(
                    selected = false,
                    onClick = { showAdjustDialog = false to cashboxes.firstOrNull() },
                    label = { Text("- Kurangi Saldo") }
                )
                FilterChip(
                    selected = false,
                    onClick = { showTransferDialog = true },
                    label = { Text("Pindah Saldo") }
                )
            }

            SummaryMetricCard(
                label = "Total Saldo Seluruh Cashbox",
                value = formatRupiah(totalCashBalance),
                accentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
            )

            if (activeTab == "CASHBOX") {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 88.dp)
                ) {
                    items(cashboxes, key = { it.id }) { box ->
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(box.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text("Tipe: ${box.boxType}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(
                                        text = formatRupiah(box.balance),
                                        style = MaterialTheme.typography.titleMedium.merge(MonoNumberStyle),
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { showAdjustDialog = true to box }, modifier = Modifier.weight(1f)) {
                                        Text("+ Saldo")
                                    }
                                    OutlinedButton(onClick = { showAdjustDialog = false to box }, modifier = Modifier.weight(1f)) {
                                        Text("- Saldo")
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                if (flows.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Filled.SwapVert,
                        title = "Belum Ada Arus Uang",
                        description = "Mutasi masuk dan keluar dari penjualan, pengeluaran, dan penambahan saldo muncul di sini."
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        items(flows, key = { it.id }) { flow ->
                            val isIn = flow.flowType == "IN" || flow.flowType == "TRANSFER_IN"
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(flow.category, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = "${flow.cashboxName} • ${flow.note}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = formatDateTime(flow.epochMillis),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = (if (isIn) "+" else "-") + formatRupiah(flow.amount),
                                        style = MaterialTheme.typography.titleSmall.merge(MonoNumberStyle),
                                        color = if (isIn) ProfitGreen else LossRed,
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

@Composable
private fun AddCashboxDialog(
    onDismiss: () -> Unit,
    onSave: (Cashbox) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var boxType by remember { mutableStateOf("TUNAI") }
    var balance by remember { mutableStateOf("0") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tambah Cashbox") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Cashbox (cth: Bank BCA)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("TUNAI", "BANK", "EWALLET").forEach { t ->
                        FilterChip(selected = boxType == t, onClick = { boxType = t }, label = { Text(t) })
                    }
                }
                OutlinedTextField(
                    value = balance,
                    onValueChange = { if (it.all { c -> c.isDigit() }) balance = it },
                    label = { Text("Saldo Awal (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(Cashbox(name = name, boxType = boxType, balance = balance.toDoubleOrNull() ?: 0.0)) },
                enabled = name.isNotBlank()
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun AdjustBalanceDialog(
    isAddition: Boolean,
    cashboxes: List<Cashbox>,
    preset: Cashbox?,
    onDismiss: () -> Unit,
    onConfirm: (Cashbox, Double, String) -> Unit
) {
    var selectedBox by remember { mutableStateOf(preset ?: cashboxes.firstOrNull()) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var showBoxes by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isAddition) "Penambahan Saldo" else "Pengurangan Saldo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    OutlinedButton(onClick = { showBoxes = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Cashbox: ${selectedBox?.name ?: "Pilih"}")
                    }
                    DropdownMenu(expanded = showBoxes, onDismissRequest = { showBoxes = false }) {
                        cashboxes.forEach { b ->
                            DropdownMenuItem(text = { Text("${b.name} (${formatRupiah(b.balance)})") }, onClick = {
                                selectedBox = b; showBoxes = false
                            })
                        }
                    }
                }
                OutlinedTextField(
                    value = amount,
                    onValueChange = { if (it.all { c -> c.isDigit() }) amount = it },
                    label = { Text("Nominal (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Keterangan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = { selectedBox?.let { onConfirm(it, amount.toDoubleOrNull() ?: 0.0, note) } },
                enabled = selectedBox != null && (amount.toDoubleOrNull() ?: 0.0) > 0
            ) { Text("Proses") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun TransferBalanceDialog(
    cashboxes: List<Cashbox>,
    onDismiss: () -> Unit,
    onTransfer: (Cashbox, Cashbox, Double, String) -> Unit
) {
    var fromBox by remember { mutableStateOf(cashboxes.firstOrNull()) }
    var toBox by remember { mutableStateOf(cashboxes.getOrNull(1) ?: cashboxes.firstOrNull()) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var showFrom by remember { mutableStateOf(false) }
    var showTo by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pemindahan Saldo Antar Cashbox") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    OutlinedButton(onClick = { showFrom = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Dari: ${fromBox?.name ?: "-"}")
                    }
                    DropdownMenu(expanded = showFrom, onDismissRequest = { showFrom = false }) {
                        cashboxes.forEach { b ->
                            DropdownMenuItem(text = { Text(b.name) }, onClick = { fromBox = b; showFrom = false })
                        }
                    }
                }
                Box {
                    OutlinedButton(onClick = { showTo = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Ke: ${toBox?.name ?: "-"}")
                    }
                    DropdownMenu(expanded = showTo, onDismissRequest = { showTo = false }) {
                        cashboxes.forEach { b ->
                            DropdownMenuItem(text = { Text(b.name) }, onClick = { toBox = b; showTo = false })
                        }
                    }
                }
                OutlinedTextField(
                    value = amount,
                    onValueChange = { if (it.all { c -> c.isDigit() }) amount = it },
                    label = { Text("Nominal Pemindahan (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Catatan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (fromBox != null && toBox != null) {
                        onTransfer(fromBox!!, toBox!!, amount.toDoubleOrNull() ?: 0.0, note)
                    }
                },
                enabled = fromBox != null && toBox != null && fromBox?.id != toBox?.id && (amount.toDoubleOrNull() ?: 0.0) > 0
            ) { Text("Pindahkan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
