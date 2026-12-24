package com.example.ui.screens

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.StoreProfile
import com.example.ui.components.KasirTopBar
import com.example.ui.viewmodel.PosViewModel
import com.example.ui.viewmodel.UiState
import com.example.util.BackupScopeOptions
import com.example.util.DatabaseBackupPayload
import com.example.util.ReceiptSharePrinterHelper
import com.example.util.RestoreMode
import com.example.util.formatDateTime
import kotlinx.coroutines.launch

@Composable
fun BackupRestoreScreen(
    viewModel: PosViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val storeState by viewModel.storeProfileState.collectAsStateWithLifecycle()
    val categoriesState by viewModel.categoriesState.collectAsStateWithLifecycle()
    val productsState by viewModel.productsState.collectAsStateWithLifecycle()
    val packagesState by viewModel.discountPackagesState.collectAsStateWithLifecycle()
    val tiersState by viewModel.priceTiersState.collectAsStateWithLifecycle()
    val customersState by viewModel.customersState.collectAsStateWithLifecycle()
    val suppliersState by viewModel.suppliersState.collectAsStateWithLifecycle()
    val operatorsState by viewModel.operatorsState.collectAsStateWithLifecycle()
    val cashboxesState by viewModel.cashboxesState.collectAsStateWithLifecycle()
    val cashFlowsState by viewModel.cashFlowsState.collectAsStateWithLifecycle()
    val productTxsState by viewModel.productTransactionsState.collectAsStateWithLifecycle()
    val finTxsState by viewModel.financialTransactionsState.collectAsStateWithLifecycle()
    val debtsState by viewModel.debtsState.collectAsStateWithLifecycle()
    val backupUi by viewModel.backupRestoreState.collectAsStateWithLifecycle()

    val store = (storeState as? UiState.Success)?.data ?: StoreProfile()
    val catCount = (categoriesState as? UiState.Success)?.data?.size ?: 0
    val prodCount = (productsState as? UiState.Success)?.data?.size ?: 0
    val pkgCount = (packagesState as? UiState.Success)?.data?.size ?: 0
    val tierCount = (tiersState as? UiState.Success)?.data?.size ?: 0
    val custCount = (customersState as? UiState.Success)?.data?.size ?: 0
    val suppCount = (suppliersState as? UiState.Success)?.data?.size ?: 0
    val opCount = (operatorsState as? UiState.Success)?.data?.size ?: 0
    val boxCount = (cashboxesState as? UiState.Success)?.data?.size ?: 0
    val flowCount = (cashFlowsState as? UiState.Success)?.data?.size ?: 0
    val prodTxCount = (productTxsState as? UiState.Success)?.data?.size ?: 0
    val finTxCount = (finTxsState as? UiState.Success)?.data?.size ?: 0
    val debtCount = (debtsState as? UiState.Success)?.data?.size ?: 0

    val masterTotal = catCount + prodCount + pkgCount + tierCount + custCount + suppCount + opCount
    val financeTotal = boxCount + flowCount + finTxCount + debtCount
    val totalRecords = 1 + masterTotal + financeTotal + prodTxCount

    var exportScope by remember { mutableStateOf(BackupScopeOptions()) }
    var restoreScope by remember { mutableStateOf(BackupScopeOptions()) }
    var selectedRestoreMode by remember { mutableStateOf(RestoreMode.REPLACE_ALL) }
    var showRestoreConfirmDialog by remember { mutableStateOf(false) }

    val saveBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                viewModel.exportFullBackupJsonString(exportScope).fold(
                    onSuccess = { json ->
                        try {
                            context.contentResolver.openOutputStream(uri)?.use { out ->
                                out.write(json.toByteArray(Charsets.UTF_8))
                            }
                            viewModel.showMessage("Backup database lengkap berhasil disimpan")
                        } catch (e: Exception) {
                            viewModel.showMessage("Gagal menulis file backup: ${e.localizedMessage}")
                        }
                    },
                    onFailure = { err ->
                        viewModel.showMessage("Gagal menyiapkan backup: ${err.localizedMessage}")
                    }
                )
            }
        }
    }

    val openBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                var displayName = "backup_kasirku.json"
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            displayName = c.getString(idx) ?: displayName
                        }
                    }
                }
                val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (json.isNullOrBlank()) {
                    viewModel.showMessage("File backup kosong atau tidak terbaca")
                } else {
                    viewModel.loadBackupPreviewFromJson(displayName, json)
                }
            } catch (e: Exception) {
                viewModel.showMessage("Gagal membuka file backup: ${e.localizedMessage}")
            }
        }
    }

    if (showRestoreConfirmDialog && backupUi.previewPayload != null) {
        val preview = backupUi.previewPayload!!
        val modeDesc = if (selectedRestoreMode == RestoreMode.REPLACE_ALL) {
            "Mode Pulihkan Penuh akan MENGHAPUS data lama pada kategori yang dicentang lalu menggantinya dengan isi file backup (${preview.totalRecordCount} data)."
        } else {
            "Mode Gabungkan Data akan MENAMBAHKAN data baru dari file backup tanpa menghapus data yang sudah ada."
        }
        AlertDialog(
            onDismissRequest = { showRestoreConfirmDialog = false },
            icon = {
                Icon(
                    imageVector = Icons.Filled.Warning,
                    contentDescription = null,
                    tint = if (selectedRestoreMode == RestoreMode.REPLACE_ALL) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            },
            title = { Text("Konfirmasi Restore Database", fontWeight = FontWeight.Bold) },
            text = { Text(modeDesc) },
            confirmButton = {
                Button(
                    onClick = {
                        showRestoreConfirmDialog = false
                        viewModel.executeRestoreFromPreview(selectedRestoreMode, restoreScope)
                    },
                    colors = if (selectedRestoreMode == RestoreMode.REPLACE_ALL) {
                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                    modifier = Modifier.testTag("confirm_restore_button")
                ) {
                    Text(if (selectedRestoreMode == RestoreMode.REPLACE_ALL) "Ya, Timpa & Pulihkan" else "Ya, Gabungkan Data")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirmDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            KasirTopBar(
                title = "Backup & Restore Database",
                subtitle = store.storeName,
                onBack = onBack
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Live database status card
            ElevatedCard(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.elevatedCardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Storage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Database Aktif Saat Ini",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Total $totalRecords dokumen tersinkronisasi di cloud",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DbStatChip("Master Data", "$masterTotal", Modifier.weight(1f))
                        DbStatChip("Keuangan", "$financeTotal", Modifier.weight(1f))
                        DbStatChip("Transaksi", "$prodTxCount", Modifier.weight(1f))
                    }
                }
            }

            // Section 1: Comprehensive Backup
            ElevatedCard(
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Backup,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                "Cadangkan Database (Backup)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Ekspor langsung dari Firestore agar seluruh tabel & ID referensi utuh",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    HorizontalDivider()

                    ScopeCheckRow(
                        checked = exportScope.includeStoreProfile,
                        title = "Profil & Pengaturan Toko",
                        subtitle = "Info toko, pajak, printer, kunci PIN, dan izin menu role",
                        onToggle = { exportScope = exportScope.copy(includeStoreProfile = it) }
                    )
                    ScopeCheckRow(
                        checked = exportScope.includeMasterData,
                        title = "Master Data ($masterTotal data)",
                        subtitle = "$prodCount produk, $catCount kategori, $custCount pelanggan, $suppCount supplier, $opCount operator, $pkgCount diskon, $tierCount level harga",
                        onToggle = { exportScope = exportScope.copy(includeMasterData = it) }
                    )
                    ScopeCheckRow(
                        checked = exportScope.includeFinance,
                        title = "Keuangan & Hutang Piutang ($financeTotal data)",
                        subtitle = "$boxCount cashbox, $flowCount arus kas, $finTxCount transaksi keuangan, $debtCount hutang/piutang",
                        onToggle = { exportScope = exportScope.copy(includeFinance = it) }
                    )
                    ScopeCheckRow(
                        checked = exportScope.includeTransactions,
                        title = "Riwayat Transaksi & Mutasi Stok ($prodTxCount nota)",
                        subtitle = "Semua nota penjualan, pembelian, retur beserta rincian itemnya",
                        onToggle = { exportScope = exportScope.copy(includeTransactions = it) }
                    )

                    if (backupUi.isExporting) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 4.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Mengambil seluruh database dari cloud...", style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                val stamp = System.currentTimeMillis()
                                saveBackupLauncher.launch("kasirku_full_backup_$stamp.json")
                            },
                            enabled = exportScope.hasAnySelection && !backupUi.isExporting && !backupUi.isRestoring,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("backup_save_button")
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Simpan File")
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    viewModel.exportFullBackupJsonString(exportScope).fold(
                                        onSuccess = { json ->
                                            ReceiptSharePrinterHelper.shareCacheFile(
                                                context = context,
                                                subFolder = "backups",
                                                fileName = "kasirku_full_backup_${System.currentTimeMillis()}.json",
                                                mimeType = "application/json",
                                                content = json,
                                                chooserTitle = "Bagikan Backup Database KasirKu"
                                            )
                                        },
                                        onFailure = { err ->
                                            viewModel.showMessage("Gagal menyiapkan backup: ${err.localizedMessage}")
                                        }
                                    )
                                }
                            },
                            enabled = exportScope.hasAnySelection && !backupUi.isExporting && !backupUi.isRestoring,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("backup_share_button")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Bagikan / Cloud")
                        }
                    }
                }
            }

            // Section 2: Comprehensive Restore
            ElevatedCard(
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Restore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                "Pulihkan Database (Restore)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Pratinjau isi file JSON terlebih dahulu sebelum memulihkan data",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { openBackupLauncher.launch(arrayOf("application/json", "*/*")) },
                        enabled = !backupUi.isRestoring,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("restore_pick_file_button")
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (backupUi.previewPayload == null) {
                                "Pilih File Backup (.json)"
                            } else {
                                "Ganti File Backup (.json)"
                            }
                        )
                    }

                    if (backupUi.errorMessage != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = backupUi.errorMessage!!,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    val preview = backupUi.previewPayload
                    if (preview != null) {
                        BackupPreviewCard(
                            fileName = backupUi.previewFileName,
                            payload = preview,
                            onClear = { viewModel.clearBackupPreview() }
                        )

                        Text(
                            "Pilih Bagian yang Akan Dipulihkan",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )

                        ScopeCheckRow(
                            checked = restoreScope.includeStoreProfile && preview.storeProfile != null,
                            enabled = preview.storeProfile != null,
                            title = "Profil & Pengaturan Toko",
                            subtitle = if (preview.storeProfile != null) preview.storeProfile.storeName else "Tidak tersedia di file ini",
                            onToggle = { restoreScope = restoreScope.copy(includeStoreProfile = it) }
                        )
                        ScopeCheckRow(
                            checked = restoreScope.includeMasterData && preview.masterRecordCount > 0,
                            enabled = preview.masterRecordCount > 0,
                            title = "Master Data (${preview.masterRecordCount} data)",
                            subtitle = "${preview.products.size} produk, ${preview.categories.size} kategori, ${preview.customers.size} customer, ${preview.suppliers.size} supplier",
                            onToggle = { restoreScope = restoreScope.copy(includeMasterData = it) }
                        )
                        ScopeCheckRow(
                            checked = restoreScope.includeFinance && preview.financeRecordCount > 0,
                            enabled = preview.financeRecordCount > 0,
                            title = "Keuangan & Hutang (${preview.financeRecordCount} data)",
                            subtitle = "${preview.cashboxes.size} cashbox, ${preview.cashFlows.size} arus kas, ${preview.financialTransactions.size} transaksi keuangan, ${preview.debts.size} hutang/piutang",
                            onToggle = { restoreScope = restoreScope.copy(includeFinance = it) }
                        )
                        ScopeCheckRow(
                            checked = restoreScope.includeTransactions && preview.transactionRecordCount > 0,
                            enabled = preview.transactionRecordCount > 0,
                            title = "Riwayat Transaksi Produk (${preview.transactionRecordCount} nota)",
                            subtitle = "Penjualan, pembelian, dan retur beserta rincian barang",
                            onToggle = { restoreScope = restoreScope.copy(includeTransactions = it) }
                        )

                        Text(
                            "Mode Pemulihan",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )

                        RestoreModeOptionCard(
                            selected = selectedRestoreMode == RestoreMode.REPLACE_ALL,
                            title = "Pulihkan Penuh (Timpa Database)",
                            description = "Hapus data lama pada bagian yang dipilih lalu tulis ulang seluruh data backup agar identik.",
                            onClick = { selectedRestoreMode = RestoreMode.REPLACE_ALL }
                        )
                        RestoreModeOptionCard(
                            selected = selectedRestoreMode == RestoreMode.MERGE_MISSING,
                            title = "Gabungkan Data (Tambah Baru Saja)",
                            description = "Tambahkan data dari backup yang belum ada ID-nya tanpa menghapus data saat ini.",
                            onClick = { selectedRestoreMode = RestoreMode.MERGE_MISSING }
                        )

                        if (backupUi.isRestoring) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text("Memulihkan database ke Firestore...", style = MaterialTheme.typography.bodySmall)
                            }
                        }

                        val effectiveOptions = restoreScope.copy(
                            includeStoreProfile = restoreScope.includeStoreProfile && preview.storeProfile != null,
                            includeMasterData = restoreScope.includeMasterData && preview.masterRecordCount > 0,
                            includeFinance = restoreScope.includeFinance && preview.financeRecordCount > 0,
                            includeTransactions = restoreScope.includeTransactions && preview.transactionRecordCount > 0
                        )

                        Button(
                            onClick = { showRestoreConfirmDialog = true },
                            enabled = effectiveOptions.hasAnySelection && !backupUi.isRestoring && !backupUi.isExporting,
                            colors = if (selectedRestoreMode == RestoreMode.REPLACE_ALL) {
                                ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                            } else {
                                ButtonDefaults.buttonColors()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("restore_execute_button")
                        ) {
                            Icon(Icons.Filled.CloudDone, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Mulai Restore Database", fontWeight = FontWeight.Bold)
                        }
                    }

                    backupUi.lastRestoreSummary?.let { summary ->
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        "Restore Berhasil: ${summary.restoredCount} Data Dipulihkan",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                if (summary.skippedCount > 0) {
                                    Text(
                                        "${summary.skippedCount} data duplikat dilewati (sudah ada).",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                                summary.details.forEach { (label, count) ->
                                    Text(
                                        "• $label: $count data",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun DbStatChip(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ScopeCheckRow(
    checked: Boolean,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onToggle: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = enabled) { onToggle(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = checked,
            enabled = enabled,
            onCheckedChange = { onToggle(it) }
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun BackupPreviewCard(
    fileName: String,
    payload: DatabaseBackupPayload,
    onClear: () -> Unit
) {
    OutlinedCard(
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Pratinjau: $fileName", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Format v${payload.version} • Diekspor ${formatDateTime(payload.exportedAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onClear) {
                    Icon(Icons.Filled.Close, contentDescription = "Tutup pratinjau", modifier = Modifier.size(20.dp))
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            Text(
                "Total ${payload.totalRecordCount} dokumen siap dipulihkan:",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                "Produk: ${payload.products.size} • Kategori: ${payload.categories.size} • Customer: ${payload.customers.size} • Supplier: ${payload.suppliers.size}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Cashbox: ${payload.cashboxes.size} • Arus Kas: ${payload.cashFlows.size} • Transaksi: ${payload.productTransactions.size} • Keuangan: ${payload.financialTransactions.size} • Hutang/Piutang: ${payload.debts.size}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RestoreModeOptionCard(
    selected: Boolean,
    title: String,
    description: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        },
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = selected, onClick = onClick)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
