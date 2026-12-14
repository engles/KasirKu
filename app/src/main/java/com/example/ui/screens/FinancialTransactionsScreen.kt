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
import com.example.data.model.DebtRecord
import com.example.data.model.FinancialTransaction
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KasirTopBar
import com.example.ui.components.SummaryMetricCard
import com.example.ui.theme.LossRed
import com.example.ui.theme.MonoNumberStyle
import com.example.ui.theme.ProfitGreen
import com.example.ui.theme.WarningAmber
import com.example.ui.viewmodel.PosViewModel
import com.example.ui.viewmodel.UiState
import com.example.util.formatDateTime
import com.example.util.formatRupiah

@Composable
fun FinancialTransactionsScreen(
    initialTab: String,
    viewModel: PosViewModel,
    onBack: () -> Unit
) {
    val finState by viewModel.financialTransactionsState.collectAsStateWithLifecycle()
    val debtsState by viewModel.debtsState.collectAsStateWithLifecycle()
    val cashboxesState by viewModel.cashboxesState.collectAsStateWithLifecycle()
    val regState by viewModel.registerState.collectAsStateWithLifecycle()

    val finTxs = (finState as? UiState.Success)?.data.orEmpty()
    val debts = (debtsState as? UiState.Success)?.data.orEmpty()
    val cashboxes = (cashboxesState as? UiState.Success)?.data.orEmpty()

    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var showAddFinDialog by remember { mutableStateOf(false) }
    var showAddDebtDialog by remember { mutableStateOf(false) }
    var payingDebt by remember { mutableStateOf<DebtRecord?>(null) }

    val isDebtTab = activeTab == "HUTANG" || activeTab == "PIUTANG"

    if (showAddFinDialog) {
        AddFinancialTxDialog(
            txType = if (isDebtTab) "PENGELUARAN_UMUM" else activeTab,
            cashboxes = cashboxes,
            operatorName = regState.activeOperator?.name ?: "Owner",
            onDismiss = { showAddFinDialog = false },
            onSave = { tx, box ->
                showAddFinDialog = false
                viewModel.recordFinancialTx(tx, box)
            }
        )
    }

    if (showAddDebtDialog) {
        AddDebtDialog(
            kind = if (activeTab == "HUTANG") "HUTANG" else "PIUTANG",
            onDismiss = { showAddDebtDialog = false },
            onSave = { debt ->
                showAddDebtDialog = false
                viewModel.createDebt(debt)
            }
        )
    }

    payingDebt?.let { debt ->
        PayDebtDialog(
            debt = debt,
            cashboxes = cashboxes,
            onDismiss = { payingDebt = null },
            onPay = { amount, box ->
                payingDebt = null
                viewModel.payDebtInstallment(debt, amount, box)
            }
        )
    }

    Scaffold(
        topBar = {
            KasirTopBar(
                title = "Transaksi Keuangan",
                subtitle = "Pengeluaran, Pemasukan, Hutang & Piutang",
                onBack = onBack
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    if (isDebtTab) showAddDebtDialog = true else showAddFinDialog = true
                },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Tambah ${finTabLabel(activeTab)}") }
            )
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
                    "PENGELUARAN_UMUM" to "Pengeluaran Umum",
                    "PENGELUARAN_PENGIRIMAN" to "Pengiriman",
                    "PEMASUKAN_LAIN" to "Pemasukan Lain",
                    "HUTANG" to "Hutang",
                    "PIUTANG" to "Piutang"
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = activeTab == key,
                        onClick = { activeTab = key },
                        label = { Text(label) }
                    )
                }
            }

            if (isDebtTab) {
                val list = debts.filter { it.kind == activeTab }
                val totalOutstanding = list.sumOf { it.remainingAmount }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SummaryMetricCard(
                        label = if (activeTab == "HUTANG") "Sisa Hutang Toko" else "Sisa Piutang Pelanggan",
                        value = formatRupiah(totalOutstanding),
                        accentColor = if (activeTab == "HUTANG") LossRed else WarningAmber,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricCard(
                        label = "Belum Lunas",
                        value = "${list.count { it.status != "LUNAS" }} catatan",
                        modifier = Modifier.weight(1f)
                    )
                }

                if (list.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Filled.AccountBalanceWallet,
                        title = "Belum Ada Catatan ${finTabLabel(activeTab)}",
                        description = "Catat ${finTabLabel(activeTab).lowercase()} manual atau otomatis dari transaksi tempo."
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 88.dp)
                    ) {
                        items(list, key = { it.id }) { debt ->
                            Card(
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
                                        Text(debt.contactName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        AssistChip(
                                            onClick = {},
                                            label = { Text(debt.status.replace('_', ' ')) }
                                        )
                                    }
                                    if (debt.dueDateText.isNotBlank()) {
                                        Text(
                                            text = "Jatuh tempo: ${debt.dueDateText}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("Total: ${formatRupiah(debt.totalAmount)}", style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle))
                                        Text(
                                            "Sisa: ${formatRupiah(debt.remainingAmount)}",
                                            style = MaterialTheme.typography.titleSmall.merge(MonoNumberStyle),
                                            color = if (debt.status == "LUNAS") ProfitGreen else LossRed
                                        )
                                    }
                                    if (debt.status != "LUNAS") {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.End
                                        ) {
                                            OutlinedButton(onClick = { payingDebt = debt }) {
                                                Text("Bayar / Cicil")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                val filtered = finTxs.filter { it.txType == activeTab }
                val totalAmount = filtered.sumOf { it.amount }
                SummaryMetricCard(
                    label = "Total ${finTabLabel(activeTab)}",
                    value = formatRupiah(totalAmount),
                    accentColor = if (activeTab == "PEMASUKAN_LAIN") ProfitGreen else LossRed,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
                )

                if (filtered.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Filled.Payments,
                        title = "Belum Ada ${finTabLabel(activeTab)}",
                        description = "Tekan tombol + di bawah untuk mencatat transaksi baru."
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(bottom = 88.dp)
                    ) {
                        items(filtered, key = { it.id }) { tx ->
                            val isIncome = tx.txType == "PEMASUKAN_LAIN"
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
                                        Text(tx.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = "${tx.cashboxName} • ${formatDateTime(tx.epochMillis)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (tx.notes.isNotBlank()) {
                                            Text(tx.notes, style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    Text(
                                        text = (if (isIncome) "+" else "-") + formatRupiah(tx.amount),
                                        style = MaterialTheme.typography.titleSmall.merge(MonoNumberStyle),
                                        color = if (isIncome) ProfitGreen else LossRed,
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

private fun finTabLabel(key: String): String = when (key) {
    "PENGELUARAN_UMUM" -> "Pengeluaran Umum"
    "PENGELUARAN_PENGIRIMAN" -> "Pengeluaran Pengiriman"
    "PEMASUKAN_LAIN" -> "Pemasukan Lain"
    "HUTANG" -> "Hutang"
    "PIUTANG" -> "Piutang"
    else -> "Transaksi"
}

@Composable
private fun AddFinancialTxDialog(
    txType: String,
    cashboxes: List<Cashbox>,
    operatorName: String,
    onDismiss: () -> Unit,
    onSave: (FinancialTransaction, Cashbox) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var selectedBox by remember { mutableStateOf(cashboxes.firstOrNull { it.defaultBox } ?: cashboxes.firstOrNull()) }
    var showBoxes by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tambah ${finTabLabel(txType)}", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Keterangan / Judul") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = amount,
                    onValueChange = { if (it.all { c -> c.isDigit() }) amount = it },
                    label = { Text("Nominal (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Box {
                    OutlinedButton(onClick = { showBoxes = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Cashbox: ${selectedBox?.name ?: "Tidak ada"}")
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
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Catatan (Opsional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val box = selectedBox ?: return@Button
                    onSave(
                        FinancialTransaction(
                            txType = txType,
                            title = title,
                            amount = amount.toDoubleOrNull() ?: 0.0,
                            cashboxId = box.id,
                            cashboxName = box.name,
                            operatorName = operatorName,
                            notes = notes
                        ),
                        box
                    )
                },
                enabled = title.isNotBlank() && (amount.toDoubleOrNull() ?: 0.0) > 0 && selectedBox != null
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun AddDebtDialog(
    kind: String,
    onDismiss: () -> Unit,
    onSave: (DebtRecord) -> Unit
) {
    var contactName by remember { mutableStateOf("") }
    var contactPhone by remember { mutableStateOf("") }
    var totalAmount by remember { mutableStateOf("") }
    var dueDate by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Catat ${if (kind == "HUTANG") "Hutang" else "Piutang"}", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = contactName,
                    onValueChange = { contactName = it },
                    label = { Text(if (kind == "HUTANG") "Nama Supplier / Pemberi" else "Nama Pelanggan") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = contactPhone,
                    onValueChange = { contactPhone = it },
                    label = { Text("No. HP / WhatsApp") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = totalAmount,
                    onValueChange = { if (it.all { c -> c.isDigit() }) totalAmount = it },
                    label = { Text("Total Nominal (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = dueDate,
                    onValueChange = { dueDate = it },
                    label = { Text("Tanggal Jatuh Tempo") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Catatan") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        DebtRecord(
                            kind = kind,
                            contactName = contactName,
                            contactPhone = contactPhone,
                            totalAmount = totalAmount.toDoubleOrNull() ?: 0.0,
                            paidAmount = 0.0,
                            status = "BELUM_LUNAS",
                            dueDateText = dueDate,
                            notes = notes
                        )
                    )
                },
                enabled = contactName.isNotBlank() && (totalAmount.toDoubleOrNull() ?: 0.0) > 0
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun PayDebtDialog(
    debt: DebtRecord,
    cashboxes: List<Cashbox>,
    onDismiss: () -> Unit,
    onPay: (Double, Cashbox) -> Unit
) {
    var payInput by remember { mutableStateOf(debt.remainingAmount.toLong().toString()) }
    var selectedBox by remember { mutableStateOf(cashboxes.firstOrNull { it.defaultBox } ?: cashboxes.firstOrNull()) }
    var showBoxes by remember { mutableStateOf(false) }
    val amount = payInput.toDoubleOrNull() ?: 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bayar ${if (debt.kind == "HUTANG") "Hutang" else "Piutang"}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${debt.contactName} • Sisa: ${formatRupiah(debt.remainingAmount)}")
                OutlinedTextField(
                    value = payInput,
                    onValueChange = { if (it.all { c -> c.isDigit() }) payInput = it },
                    label = { Text("Nominal Pembayaran (Rp)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Box {
                    OutlinedButton(onClick = { showBoxes = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Cashbox: ${selectedBox?.name ?: "Pilih Cashbox"}")
                    }
                    DropdownMenu(expanded = showBoxes, onDismissRequest = { showBoxes = false }) {
                        cashboxes.forEach { b ->
                            DropdownMenuItem(text = { Text(b.name) }, onClick = {
                                selectedBox = b; showBoxes = false
                            })
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { selectedBox?.let { onPay(amount, it) } },
                enabled = selectedBox != null && amount > 0 && amount <= debt.remainingAmount + 0.01
            ) { Text("Bayar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
