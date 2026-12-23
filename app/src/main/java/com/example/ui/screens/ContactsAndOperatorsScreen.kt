package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.Customer
import com.example.data.model.Operator
import com.example.data.model.PriceTier
import com.example.data.model.StoreProfile
import com.example.data.model.Supplier
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KasirTopBar
import com.example.ui.components.OperatorPinPromptDialog
import com.example.ui.theme.LossRed
import com.example.ui.viewmodel.PosViewModel
import com.example.ui.viewmodel.UiState

@Composable
fun ContactsAndOperatorsScreen(
    initialTab: String,
    viewModel: PosViewModel,
    onBack: () -> Unit
) {
    val customersState by viewModel.customersState.collectAsStateWithLifecycle()
    val suppliersState by viewModel.suppliersState.collectAsStateWithLifecycle()
    val operatorsState by viewModel.operatorsState.collectAsStateWithLifecycle()
    val tiersState by viewModel.priceTiersState.collectAsStateWithLifecycle()
    val storeState by viewModel.storeProfileState.collectAsStateWithLifecycle()
    val registerState by viewModel.registerState.collectAsStateWithLifecycle()

    val customers = (customersState as? UiState.Success)?.data.orEmpty()
    val suppliers = (suppliersState as? UiState.Success)?.data.orEmpty()
    val operators = (operatorsState as? UiState.Success)?.data.orEmpty()
    val tiers = (tiersState as? UiState.Success)?.data.orEmpty()
    val store = (storeState as? UiState.Success)?.data ?: StoreProfile()
    val activeOp = registerState.activeOperator ?: operators.firstOrNull { it.active }

    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var editingCustomer by remember { mutableStateOf<Customer?>(null) }
    var showCustomerDialog by remember { mutableStateOf(false) }
    var editingSupplier by remember { mutableStateOf<Supplier?>(null) }
    var showSupplierDialog by remember { mutableStateOf(false) }
    var editingOperator by remember { mutableStateOf<Operator?>(null) }
    var showOperatorDialog by remember { mutableStateOf(false) }
    var pendingPinOperator by remember { mutableStateOf<Operator?>(null) }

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

    if (showCustomerDialog) {
        CustomerFormDialog(
            initial = editingCustomer,
            tiers = tiers,
            onDismiss = { showCustomerDialog = false; editingCustomer = null },
            onSave = {
                showCustomerDialog = false; editingCustomer = null
                viewModel.saveCustomer(it)
            }
        )
    }

    if (showSupplierDialog) {
        SupplierFormDialog(
            initial = editingSupplier,
            onDismiss = { showSupplierDialog = false; editingSupplier = null },
            onSave = {
                showSupplierDialog = false; editingSupplier = null
                viewModel.saveSupplier(it)
            }
        )
    }

    if (showOperatorDialog) {
        OperatorFormDialog(
            initial = editingOperator,
            onDismiss = { showOperatorDialog = false; editingOperator = null },
            onSave = {
                showOperatorDialog = false; editingOperator = null
                viewModel.saveOperator(it)
            }
        )
    }

    Scaffold(
        topBar = {
            KasirTopBar(
                title = "Kontak & User Operator",
                subtitle = "Customer, Supplier & Petugas Kasir",
                onBack = onBack
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    when (activeTab) {
                        "CUSTOMER" -> { editingCustomer = null; showCustomerDialog = true }
                        "SUPPLIER" -> { editingSupplier = null; showSupplierDialog = true }
                        "OPERATOR" -> { editingOperator = null; showOperatorDialog = true }
                    }
                },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = {
                    Text(
                        when (activeTab) {
                            "SUPPLIER" -> "Tambah Supplier"
                            "OPERATOR" -> "Tambah Operator"
                            else -> "Tambah Customer"
                        }
                    )
                }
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
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = activeTab == "CUSTOMER", onClick = { activeTab = "CUSTOMER" }, label = { Text("Data Customer") })
                FilterChip(selected = activeTab == "SUPPLIER", onClick = { activeTab = "SUPPLIER" }, label = { Text("Data Supplier") })
                FilterChip(selected = activeTab == "OPERATOR", onClick = { activeTab = "OPERATOR" }, label = { Text("Operator") })
            }

            when (activeTab) {
                "CUSTOMER" -> {
                    if (customers.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Filled.People,
                            title = "Belum Ada Data Customer",
                            description = "Simpan nomor WhatsApp customer untuk mempermudah pengiriman nota & piutang.",
                            actionLabel = "Tambah Customer",
                            onAction = { editingCustomer = null; showCustomerDialog = true }
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 88.dp)
                        ) {
                            items(customers, key = { it.id }) { cust ->
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { editingCustomer = cust; showCustomerDialog = true }
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(cust.name, fontWeight = FontWeight.Bold)
                                            Text(
                                                text = "${cust.phone.ifBlank { "Tanpa No. HP" }} • Level: ${cust.priceTierName}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            if (cust.address.isNotBlank()) {
                                                Text(cust.address, style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                        IconButton(onClick = { viewModel.deleteCustomer(cust.id) }) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Hapus", tint = LossRed)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                "SUPPLIER" -> {
                    if (suppliers.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Filled.LocalShipping,
                            title = "Belum Ada Data Supplier",
                            description = "Simpan kontak pemasok barang untuk transaksi pembelian & hutang.",
                            actionLabel = "Tambah Supplier",
                            onAction = { editingSupplier = null; showSupplierDialog = true }
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 88.dp)
                        ) {
                            items(suppliers, key = { it.id }) { sup ->
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { editingSupplier = sup; showSupplierDialog = true }
                                            .padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(sup.name, fontWeight = FontWeight.Bold)
                                            Text(
                                                text = "${sup.company.ifBlank { "Perorangan" }} • ${sup.phone.ifBlank { "Tanpa Telp" }}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { viewModel.deleteSupplier(sup.id) }) {
                                            Icon(Icons.Filled.Delete, contentDescription = "Hapus", tint = LossRed)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                "OPERATOR" -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 88.dp)
                    ) {
                        items(operators, key = { it.id }) { op ->
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { editingOperator = op; showOperatorDialog = true }
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(op.name, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = "Role: ${op.role} • ${if (op.active) "Aktif" else "Nonaktif"} • ${if (op.pinCode.isNotBlank()) "PIN User Aktif" else "Tanpa PIN"}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row {
                                        TextButton(onClick = {
                                            val requiredPin = if (op.pinCode.isNotBlank()) op.pinCode else if (store.pinEnabled) store.pinHash else ""
                                            if (op.id != activeOp?.id && requiredPin.isNotBlank()) {
                                                pendingPinOperator = op
                                            } else {
                                                viewModel.selectOperator(op)
                                                viewModel.showMessage("Operator aktif: ${op.name}")
                                            }
                                        }) {
                                            Text("Pakai")
                                        }
                                        IconButton(onClick = { viewModel.deleteOperator(op.id) }) {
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
private fun CustomerFormDialog(
    initial: Customer?,
    tiers: List<PriceTier>,
    onDismiss: () -> Unit,
    onSave: (Customer) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var phone by remember { mutableStateOf(initial?.phone ?: "") }
    var address by remember { mutableStateOf(initial?.address ?: "") }
    var tierId by remember { mutableStateOf(initial?.priceTierId ?: tiers.firstOrNull()?.id ?: "") }
    var tierName by remember { mutableStateOf(initial?.priceTierName ?: tiers.firstOrNull()?.name ?: "Reguler") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var showTierMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Tambah Customer" else "Edit Customer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Customer *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("No. WhatsApp / HP") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Alamat") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Box {
                    OutlinedButton(onClick = { showTierMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Level Harga: $tierName")
                    }
                    DropdownMenu(expanded = showTierMenu, onDismissRequest = { showTierMenu = false }) {
                        tiers.forEach { t ->
                            DropdownMenuItem(text = { Text(t.name) }, onClick = {
                                tierId = t.id; tierName = t.name; showTierMenu = false
                            })
                        }
                    }
                }
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Catatan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave((initial ?: Customer()).copy(name = name, phone = phone, address = address, priceTierId = tierId, priceTierName = tierName, notes = notes)) },
                enabled = name.isNotBlank()
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun SupplierFormDialog(
    initial: Supplier?,
    onDismiss: () -> Unit,
    onSave: (Supplier) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var company by remember { mutableStateOf(initial?.company ?: "") }
    var phone by remember { mutableStateOf(initial?.phone ?: "") }
    var address by remember { mutableStateOf(initial?.address ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Tambah Supplier" else "Edit Supplier") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Kontak *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = company, onValueChange = { company = it }, label = { Text("Nama Toko / PT") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("No. Telepon / WA") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Alamat") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Catatan") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave((initial ?: Supplier()).copy(name = name, company = company, phone = phone, address = address, notes = notes)) },
                enabled = name.isNotBlank()
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun OperatorFormDialog(
    initial: Operator?,
    onDismiss: () -> Unit,
    onSave: (Operator) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var role by remember { mutableStateOf(initial?.role ?: "KASIR") }
    var pinCode by remember { mutableStateOf(initial?.pinCode ?: "") }
    var phone by remember { mutableStateOf(initial?.phone ?: "") }
    var active by remember { mutableStateOf(initial?.active ?: true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Tambah Operator" else "Edit Operator") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Operator *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("OWNER", "KASIR", "GUDANG").forEach { r ->
                        FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r) })
                    }
                }
                OutlinedTextField(
                    value = pinCode,
                    onValueChange = { if (it.length <= 8 && it.all { c -> c.isDigit() }) pinCode = it },
                    label = { Text("PIN Keamanan User (4-6 digit)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("No. HP") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Status Aktif")
                    Switch(checked = active, onCheckedChange = { active = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave((initial ?: Operator()).copy(name = name, role = role, pinCode = pinCode, phone = phone, active = active)) },
                enabled = name.isNotBlank()
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
