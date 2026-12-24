package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.model.AppMenuCatalog
import com.example.data.model.DeviceInfo
import com.example.data.model.Operator
import com.example.data.model.ProductTransaction
import com.example.data.model.StoreProfile
import com.example.data.model.TransactionLineItem
import com.example.ui.auth.signOutUser
import com.example.ui.components.KasirTopBar
import com.example.ui.components.SignaturePadDialog
import com.example.ui.viewmodel.PosViewModel
import com.example.ui.viewmodel.UiState
import com.example.util.DeviceInfoHelper
import com.example.util.PairedPrinterDevice
import com.example.util.ReceiptSharePrinterHelper
import com.example.util.formatDateTime
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    viewModel: PosViewModel,
    onOpenBackupRestore: () -> Unit = {},
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val storeState by viewModel.storeProfileState.collectAsStateWithLifecycle()
    val operatorsState by viewModel.operatorsState.collectAsStateWithLifecycle()
    val registerState by viewModel.registerState.collectAsStateWithLifecycle()
    val devicesState by viewModel.devicesState.collectAsStateWithLifecycle()
    val store = (storeState as? UiState.Success)?.data ?: StoreProfile()
    val operators = (operatorsState as? UiState.Success)?.data.orEmpty()
    val activeOp = registerState.activeOperator?.let { sel ->
        operators.firstOrNull { it.id == sel.id } ?: sel
    } ?: operators.firstOrNull { it.active }
    val devices = (devicesState as? UiState.Success)?.data.orEmpty()
    val currentDeviceSnapshot = remember(context) { DeviceInfoHelper.collectDeviceInfo(context) }

    var showStoreDialog by remember { mutableStateOf(false) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var showLogoDialog by remember { mutableStateOf<String?>(null) } // "STORE" or "RECEIPT"
    var showPrinterDialog by remember { mutableStateOf(false) }
    var showModeDialog by remember { mutableStateOf(false) }
    var showMenuDialog by remember { mutableStateOf(false) }
    var showDevicesDialog by remember { mutableStateOf(false) }
    var showLocationDialog by remember { mutableStateOf(false) }
    var showSignatureDialog by remember { mutableStateOf(false) }
    var showTermsDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }
    var showTransferDialog by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                val json = viewModel.buildBackupJsonString()
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
                viewModel.showMessage("Backup JSON berhasil disimpan")
            } catch (e: Exception) {
                viewModel.showMessage("Gagal menyimpan backup: ${e.localizedMessage}")
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                if (!json.isNullOrBlank()) {
                    viewModel.importBackupJson(json)
                }
            } catch (e: Exception) {
                viewModel.showMessage("Gagal membaca file backup: ${e.localizedMessage}")
            }
        }
    }

    if (showStoreDialog) {
        StoreProfileDialog(
            store = store,
            onDismiss = { showStoreDialog = false },
            onSave = { updated ->
                showStoreDialog = false
                viewModel.saveStoreProfile(updated)
            }
        )
    }

    if (showPasswordDialog) {
        PasswordPinDialog(
            store = store,
            operators = operators,
            activeOperator = activeOp,
            onDismiss = { showPasswordDialog = false },
            onSave = { enabled, fallbackPin, updatedOp ->
                showPasswordDialog = false
                if (updatedOp != null) {
                    viewModel.saveOperator(updatedOp)
                }
                viewModel.saveStoreProfile(store.copy(pinEnabled = enabled, pinHash = fallbackPin))
            }
        )
    }

    showLogoDialog?.let { kind ->
        LogoPickerDialog(
            isReceiptLogo = kind == "RECEIPT",
            onDismiss = { showLogoDialog = null },
            onSaved = { msg ->
                showLogoDialog = null
                viewModel.showMessage(msg)
            }
        )
    }

    if (showPrinterDialog) {
        PrinterSettingsDialog(
            store = store,
            onDismiss = { showPrinterDialog = false },
            onSave = { name, addr, paper, autoPrint ->
                showPrinterDialog = false
                viewModel.saveStoreProfile(
                    store.copy(
                        printerName = name,
                        printerAddress = addr,
                        printerPaperMm = paper,
                        autoPrint = autoPrint
                    )
                )
            },
            onStatus = { viewModel.showMessage(it) }
        )
    }

    if (showModeDialog) {
        ModeSettingsDialog(
            store = store,
            onDismiss = { showModeDialog = false },
            onSave = { updated ->
                showModeDialog = false
                viewModel.saveStoreProfile(updated)
            },
            onResetQueue = { viewModel.resetQueueNumber() }
        )
    }

    if (showMenuDialog) {
        MenuVisibilityDialog(
            store = store,
            onDismiss = { showMenuDialog = false },
            onSave = { roleMap ->
                showMenuDialog = false
                viewModel.saveStoreProfile(
                    store.copy(
                        hiddenMenus = roleMap["OWNER"].orEmpty(),
                        roleHiddenMenus = roleMap
                    )
                )
            }
        )
    }

    if (showDevicesDialog) {
        RegisteredDevicesDialog(
            devices = devices,
            currentDevice = currentDeviceSnapshot,
            onSyncNow = {
                viewModel.syncCurrentDevice(context)
                viewModel.showMessage("Informasi perangkat diperbarui ke Firebase")
            },
            onDeleteDevice = { id -> viewModel.deleteDevice(id) },
            onDismiss = { showDevicesDialog = false }
        )
    }

    if (showLocationDialog) {
        StoreLocationDialog(
            store = store,
            onDismiss = { showLocationDialog = false },
            onSave = { address, lat, lon ->
                showLocationDialog = false
                viewModel.saveStoreProfile(store.copy(address = address, latitude = lat, longitude = lon))
            }
        )
    }

    if (showSignatureDialog) {
        SignaturePadDialog(
            onDismiss = { showSignatureDialog = false },
            onSaveBitmap = { bmp ->
                showSignatureDialog = false
                val file = ReceiptSharePrinterHelper.saveBitmapToInternal(context, bmp, "signature.png")
                viewModel.showMessage(if (file != null) "Tanda tangan tersimpan" else "Gagal menyimpan tanda tangan")
            }
        )
    }

    if (showTermsDialog) {
        AlertDialog(
            onDismissRequest = { showTermsDialog = false },
            title = { Text("Syarat & Ketentuan", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "KasirKu POS adalah aplikasi kasir dan pembukuan usaha. Pemilik toko bertanggung jawab atas keakuratan harga, stok, pajak, dan pencadangan data berkala. Data tersimpan aman pada akun Google terautentikasi Anda."
                )
            },
            confirmButton = { TextButton(onClick = { showTermsDialog = false }) { Text("Mengerti") } }
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("Tentang KasirKu", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("KasirKu POS v1.0", fontWeight = FontWeight.SemiBold)
                    Text("Aplikasi kasir lengkap dengan barcode scanner kamera & HID, printer thermal Bluetooth ESC/POS, mode Kasir Cepat / Resto & Antrian, serta berbagi nota WhatsApp, PDF & Gambar.")
                }
            },
            confirmButton = { TextButton(onClick = { showAboutDialog = false }) { Text("Tutup") } }
        )
    }

    if (showResetDialog) {
        var keepStore by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("Reset Data Toko?", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Tindakan ini akan menghapus seluruh produk, transaksi, pelanggan, supplier, hutang/piutang, dan arus kas.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = keepStore, onCheckedChange = { keepStore = it })
                        Text("Pertahankan Pengaturan Toko")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetDialog = false
                        viewModel.resetAllData(keepStore)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Ya, Reset Data") }
            },
            dismissButton = { TextButton(onClick = { showResetDialog = false }) { Text("Batal") } }
        )
    }

    if (showTransferDialog) {
        AlertDialog(
            onDismissRequest = { showTransferDialog = false },
            title = { Text("Transfer Data (Ekspor / Impor)", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Ekspor seluruh katalog & kontak menjadi file JSON atau pulihkan dari perangkat lain.")
                    Button(
                        onClick = {
                            showTransferDialog = false
                            exportBackupLauncher.launch("kasirku_backup_${System.currentTimeMillis()}.json")
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Ekspor Data (.json)") }
                    OutlinedButton(
                        onClick = {
                            showTransferDialog = false
                            importBackupLauncher.launch(arrayOf("application/json", "*/*"))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Impor / Pulihkan Data (.json)") }
                }
            },
            confirmButton = { TextButton(onClick = { showTransferDialog = false }) { Text("Tutup") } }
        )
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            title = { Text("Logout Akun?") },
            text = { Text("Anda akan keluar dari sesi kasir akun Google saat ini.") },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutConfirm = false
                        signOutUser(credentialManager, scope)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Logout") }
            },
            dismissButton = { TextButton(onClick = { showLogoutConfirm = false }) { Text("Batal") } }
        )
    }

    Scaffold(
        topBar = {
            KasirTopBar(
                title = "Pengaturan",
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SettingsSectionLabel("Profil & Operasional Toko")
            SettingsRowItem(Icons.Filled.Store, "Pengaturan Toko", store.storeName) { showStoreDialog = true }
            SettingsRowItem(Icons.Filled.LocationOn, "Lokasi Toko", store.address.ifBlank { "Atur alamat & GPS toko" }) { showLocationDialog = true }
            SettingsRowItem(Icons.Filled.Image, "Pengaturan Logo Toko", "Pilih logo utama toko") { showLogoDialog = "STORE" }
            SettingsRowItem(Icons.Filled.Receipt, "Pengaturan Logo Struk", "Pilih logo pada header struk") { showLogoDialog = "RECEIPT" }
            SettingsRowItem(Icons.Filled.Draw, "Tanda Tangan", "Gambar tanda tangan digital nota") { showSignatureDialog = true }

            SettingsSectionLabel("Perangkat, Mode & Keamanan")
            SettingsRowItem(
                Icons.Filled.Print,
                "Pengaturan Printer",
                store.printerName.ifBlank { "Bluetooth Thermal 58mm / 80mm" }
            ) { showPrinterDialog = true }
            val modeLabel = if (store.posMode == "RETAIL") "Kasir Cepat" else "Resto & Antrian"
            SettingsRowItem(
                Icons.Filled.Tune,
                "Pengaturan Mode",
                "Mode $modeLabel • Tema ${store.themeMode}"
            ) { showModeDialog = true }
            SettingsRowItem(
                Icons.Filled.DashboardCustomize,
                "Pengaturan Menu (Per Role)",
                "Atur hak akses menu untuk Owner, Kasir & Gudang"
            ) { showMenuDialog = true }
            SettingsRowItem(
                Icons.Filled.Devices,
                "Informasi Perangkat",
                "${currentDeviceSnapshot.deviceType} • ${currentDeviceSnapshot.osVersion} (${devices.size} tersimpan)"
            ) { showDevicesDialog = true }
            val pinSubtitle = if (store.pinEnabled) {
                val opLabel = activeOp?.name ?: "User"
                val source = if (activeOp?.pinCode?.isNotBlank() == true) "PIN User" else "PIN Cadangan"
                "Kunci PIN Aktif • $opLabel ($source)"
            } else {
                "Nonaktif • Atur PIN keamanan per user"
            }
            SettingsRowItem(
                Icons.Filled.Lock,
                "Pengaturan Password / PIN",
                pinSubtitle
            ) { showPasswordDialog = true }

            SettingsSectionLabel("Backup, Transfer & Reset")
            SettingsRowItem(
                Icons.Filled.Storage,
                "Backup & Restore Database",
                "Cadangkan & pulihkan menyeluruh semua data toko, stok & transaksi"
            ) { onOpenBackupRestore() }
            SettingsRowItem(Icons.Filled.CloudUpload, "Backup GoogleDrive", "Kirim file backup JSON ke Google Drive") {
                val json = viewModel.buildBackupJsonString()
                ReceiptSharePrinterHelper.shareCacheFile(
                    context = context,
                    subFolder = "backups",
                    fileName = "kasirku_gdrive_${System.currentTimeMillis()}.json",
                    mimeType = "application/json",
                    content = json,
                    chooserTitle = "Backup ke Google Drive",
                    targetPackage = "com.google.android.apps.docs"
                )
            }
            SettingsRowItem(Icons.Filled.Backup, "Backup Dropbox", "Kirim file backup JSON ke Dropbox") {
                val json = viewModel.buildBackupJsonString()
                ReceiptSharePrinterHelper.shareCacheFile(
                    context = context,
                    subFolder = "backups",
                    fileName = "kasirku_dropbox_${System.currentTimeMillis()}.json",
                    mimeType = "application/json",
                    content = json,
                    chooserTitle = "Backup ke Dropbox",
                    targetPackage = "com.dropbox.android"
                )
            }
            SettingsRowItem(Icons.Filled.ImportExport, "Transfer Data", "Ekspor & impor database JSON") { showTransferDialog = true }
            SettingsRowItem(Icons.Filled.DeleteForever, "Reset Data", "Bersihkan transaksi & data toko") { showResetDialog = true }

            SettingsSectionLabel("Informasi & Akun")
            SettingsRowItem(Icons.Filled.Description, "Terms", "Syarat dan ketentuan penggunaan") { showTermsDialog = true }
            SettingsRowItem(Icons.Filled.Info, "About", "Tentang KasirKu POS") { showAboutDialog = true }

            Spacer(modifier = Modifier.height(6.dp))
            Button(
                onClick = { showLogoutConfirm = true },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().height(50.dp).testTag("logout_button")
            ) {
                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Logout", fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SettingsSectionLabel(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp, bottom = 2.dp)
    )
}

@Composable
private fun SettingsRowItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StoreProfileDialog(
    store: StoreProfile,
    onDismiss: () -> Unit,
    onSave: (StoreProfile) -> Unit
) {
    var name by remember { mutableStateOf(store.storeName) }
    var tagline by remember { mutableStateOf(store.tagline) }
    var phone by remember { mutableStateOf(store.phone) }
    var email by remember { mutableStateOf(store.email) }
    var tax by remember { mutableStateOf(store.taxPercent.toInt().toString()) }
    var footer by remember { mutableStateOf(store.receiptFooter) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pengaturan Toko", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Nama Toko") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = tagline, onValueChange = { tagline = it }, label = { Text("Tagline") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("No. Telepon Toko") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email Toko") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = tax,
                    onValueChange = { if (it.all { c -> c.isDigit() }) tax = it },
                    label = { Text("Pajak / PPN (%)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(value = footer, onValueChange = { footer = it }, label = { Text("Footer Struk") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    store.copy(
                        storeName = name.ifBlank { "KasirKu Store" },
                        tagline = tagline,
                        phone = phone,
                        email = email,
                        taxPercent = (tax.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0),
                        receiptFooter = footer
                    )
                )
            }) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun PasswordPinDialog(
    store: StoreProfile,
    operators: List<Operator>,
    activeOperator: Operator?,
    onDismiss: () -> Unit,
    onSave: (enabled: Boolean, fallbackPin: String, updatedOperator: Operator?) -> Unit
) {
    val activeOps = remember(operators) { operators.filter { it.active } }
    var enabled by remember { mutableStateOf(store.pinEnabled) }
    var selectedOpId by remember(activeOperator?.id, activeOps) {
        mutableStateOf(activeOperator?.id ?: activeOps.firstOrNull()?.id ?: "")
    }
    val selectedOp = activeOps.firstOrNull { it.id == selectedOpId }
    var userPin by remember(selectedOpId) { mutableStateOf(selectedOp?.pinCode ?: "") }
    var fallbackPin by remember { mutableStateOf(store.pinHash) }

    val anyOtherUserHasPin = activeOps.any { it.id != selectedOp?.id && it.pinCode.length >= 4 }
    val canSave = !enabled || userPin.length >= 4 || fallbackPin.length >= 4 || anyOtherUserHasPin

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pengaturan Password / PIN", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Aktifkan Kunci PIN")
                    Switch(checked = enabled, onCheckedChange = { enabled = it })
                }

                if (activeOps.isNotEmpty()) {
                    Text("Pilih User untuk Diatur PIN:", style = MaterialTheme.typography.labelMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        activeOps.forEach { op ->
                            FilterChip(
                                selected = selectedOp?.id == op.id,
                                onClick = { selectedOpId = op.id },
                                label = { Text("${op.name} (${op.role})") }
                            )
                        }
                    }

                    if (selectedOp != null) {
                        OutlinedTextField(
                            value = userPin,
                            onValueChange = { if (it.length <= 8 && it.all { c -> c.isDigit() }) userPin = it },
                            label = { Text("PIN User ${selectedOp.name} (4-6 digit)") },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("settings_user_pin_input")
                        )
                    }
                }

                OutlinedTextField(
                    value = fallbackPin,
                    onValueChange = { if (it.length <= 8 && it.all { c -> c.isDigit() }) fallbackPin = it },
                    label = { Text("PIN Cadangan Toko (jika user tanpa PIN)") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("settings_store_pin_input")
                )

                if (enabled && !canSave) {
                    Text(
                        text = "Isi minimal 4 digit PIN untuk user atau PIN cadangan toko.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val updatedOp = selectedOp?.takeIf { userPin != it.pinCode }?.copy(pinCode = userPin)
                    onSave(enabled, fallbackPin, updatedOp)
                },
                enabled = canSave
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun LogoPickerDialog(
    isReceiptLogo: Boolean,
    onDismiss: () -> Unit,
    onSaved: (String) -> Unit
) {
    val context = LocalContext.current
    val fileName = if (isReceiptLogo) "receipt_logo.jpg" else "store_logo.jpg"
    var previewFile by remember { mutableStateOf(ReceiptSharePrinterHelper.loadInternalAssetFile(context, fileName)) }

    val picker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            val saved = ReceiptSharePrinterHelper.savePickedImageToInternal(context, uri, fileName)
            previewFile = saved
            onSaved(if (saved != null) "Logo berhasil diperbarui" else "Gagal menyimpan logo")
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isReceiptLogo) "Logo Struk" else "Logo Toko") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                if (previewFile != null) {
                    AsyncImage(
                        model = previewFile,
                        contentDescription = "Preview Logo",
                        modifier = Modifier.size(120.dp).clip(RoundedCornerShape(16.dp)),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Text("Belum ada logo khusus dipilih. Gunakan galeri untuk memilih gambar.")
                }
                Spacer(modifier = Modifier.height(14.dp))
                Button(onClick = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    Text("Pilih dari Galeri")
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Selesai") } }
    )
}

@Composable
private fun PrinterSettingsDialog(
    store: StoreProfile,
    onDismiss: () -> Unit,
    onSave: (String, String, Long, Boolean) -> Unit,
    onStatus: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var printerName by remember { mutableStateOf(store.printerName) }
    var printerAddress by remember { mutableStateOf(store.printerAddress) }
    var paperMm by remember { mutableStateOf(store.printerPaperMm) }
    var autoPrint by remember { mutableStateOf(store.autoPrint) }
    var pairedDevices by remember { mutableStateOf<List<PairedPrinterDevice>>(emptyList()) }
    var btInfo by remember { mutableStateOf<String?>(null) }

    val btPerms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
    } else {
        arrayOf(Manifest.permission.BLUETOOTH)
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.all { it }) {
            ReceiptSharePrinterHelper.getPairedBluetoothPrinters(context).fold(
                onSuccess = { pairedDevices = it; btInfo = if (it.isEmpty()) "Tidak ada printer ter-pairing" else null },
                onFailure = { btInfo = it.localizedMessage }
            )
        } else {
            btInfo = "Izin Bluetooth diperlukan untuk membaca printer ter-pairing."
        }
    }

    LaunchedEffect(Unit) {
        val hasPerm = btPerms.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        }
        if (hasPerm) {
            ReceiptSharePrinterHelper.getPairedBluetoothPrinters(context).fold(
                onSuccess = { pairedDevices = it },
                onFailure = { btInfo = it.localizedMessage }
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pengaturan Printer Bluetooth", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { permLauncher.launch(btPerms) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.BluetoothSearching, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Cari Printer Bluetooth Terpasang")
                }

                if (btInfo != null) {
                    Text(btInfo ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                pairedDevices.forEach { dev ->
                    ListItem(
                        headlineContent = { Text(dev.name) },
                        supportingContent = { Text(dev.address) },
                        leadingContent = {
                            RadioButton(
                                selected = printerAddress == dev.address,
                                onClick = { printerName = dev.name; printerAddress = dev.address }
                            )
                        },
                        modifier = Modifier.clickable { printerName = dev.name; printerAddress = dev.address }
                    )
                }

                Text("Ukuran Kertas Thermal", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = paperMm == 58L, onClick = { paperMm = 58L }, label = { Text("58 mm") })
                    FilterChip(selected = paperMm == 80L, onClick = { paperMm = 80L }, label = { Text("80 mm") })
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Cetak Otomatis Setelah Bayar")
                    Switch(checked = autoPrint, onCheckedChange = { autoPrint = it })
                }

                if (printerAddress.isNotBlank()) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val sampleTx = ProductTransaction(
                                    invoiceNumber = "TEST-001",
                                    queueNumber = "A-001",
                                    totalAmount = 15000.0,
                                    paidAmount = 20000.0,
                                    changeAmount = 5000.0,
                                    items = listOf(TransactionLineItem(productName = "Tes Cetak Printer", unitPrice = 15000.0, quantity = 1, subtotal = 15000.0))
                                )
                                val text = ReceiptSharePrinterHelper.buildReceiptText(sampleTx, store)
                                ReceiptSharePrinterHelper.printEscPosReceipt(context, printerAddress, text).fold(
                                    onSuccess = { onStatus("Tes cetak berhasil dikirim") },
                                    onFailure = { onStatus(it.localizedMessage ?: "Tes cetak gagal") }
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Tes Cetak Struk") }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(printerName, printerAddress, paperMm, autoPrint) }) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun ModeSettingsDialog(
    store: StoreProfile,
    onDismiss: () -> Unit,
    onSave: (StoreProfile) -> Unit,
    onResetQueue: () -> Unit
) {
    var posMode by remember { mutableStateOf(store.posMode) }
    var themeMode by remember { mutableStateOf(store.themeMode) }
    var queueEnabled by remember { mutableStateOf(store.queueEnabled) }
    var queuePrefix by remember { mutableStateOf(store.queuePrefix) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pengaturan Mode & Antrian", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Mode Kasir", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = posMode == "RETAIL",
                        onClick = { posMode = "RETAIL" },
                        label = { Text("Kasir Cepat") },
                        modifier = Modifier.testTag("mode_chip_kasir_cepat")
                    )
                    FilterChip(
                        selected = posMode == "RESTO_ANTRIAN",
                        onClick = {
                            posMode = "RESTO_ANTRIAN"
                            queueEnabled = true
                        },
                        label = { Text("Resto & Antrian") },
                        modifier = Modifier.testTag("mode_chip_resto_antrian")
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                ) {
                    Text(
                        text = if (posMode == "RETAIL") {
                            "Mode Kasir Cepat: Nomor antrian tidak akan ditampilkan pada nota transaksi."
                        } else {
                            "Mode Resto & Antrian: Nomor antrian otomatis dibuat dan ditampilkan pada nota."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Text("Tema Tampilan", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = themeMode == "SYSTEM", onClick = { themeMode = "SYSTEM" }, label = { Text("Sistem") })
                    FilterChip(selected = themeMode == "LIGHT", onClick = { themeMode = "LIGHT" }, label = { Text("Terang") })
                    FilterChip(selected = themeMode == "DARK", onClick = { themeMode = "DARK" }, label = { Text("Gelap") })
                }
                if (posMode == "RESTO_ANTRIAN") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Nomor Antrian Otomatis")
                        Switch(checked = queueEnabled, onCheckedChange = { queueEnabled = it })
                    }
                    OutlinedTextField(
                        value = queuePrefix,
                        onValueChange = { queuePrefix = it.take(5) },
                        label = { Text("Prefix Antrian (cth: A)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(onClick = onResetQueue, modifier = Modifier.fillMaxWidth()) {
                        Text("Reset Antrian ke 001")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    store.copy(
                        posMode = posMode,
                        themeMode = themeMode,
                        queueEnabled = if (posMode == "RESTO_ANTRIAN") queueEnabled else store.queueEnabled,
                        queuePrefix = queuePrefix.ifBlank { "A" }
                    )
                )
            }) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun MenuVisibilityDialog(
    store: StoreProfile,
    onDismiss: () -> Unit,
    onSave: (Map<String, List<String>>) -> Unit
) {
    var selectedRole by remember { mutableStateOf("OWNER") }
    val roleHiddenMap = remember {
        mutableStateMapOf<String, List<String>>().apply {
            AppMenuCatalog.ROLES.forEach { role ->
                put(role, store.hiddenMenusForRole(role).toList())
            }
        }
    }

    val currentHidden = roleHiddenMap[selectedRole].orEmpty()

    fun setMenuVisible(key: String, visible: Boolean) {
        if (selectedRole == "OWNER" && key == AppMenuCatalog.KEY_PENGATURAN) return
        val updated = currentHidden.toMutableList()
        if (visible) {
            updated.remove(key)
        } else if (key !in updated) {
            updated.add(key)
        }
        roleHiddenMap[selectedRole] = updated
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pengaturan Menu per Role", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text("Pilih Role User:", style = MaterialTheme.typography.labelMedium)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppMenuCatalog.ROLES.forEach { role ->
                        FilterChip(
                            selected = selectedRole == role,
                            onClick = { selectedRole = role },
                            label = { Text(role) },
                            modifier = Modifier.testTag("menu_role_${role.lowercase()}")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))

                MenuRoleSection(
                    title = "Menu Transaksi",
                    items = AppMenuCatalog.transactionMenus,
                    selectedRole = selectedRole,
                    hiddenKeys = currentHidden,
                    onToggle = ::setMenuVisible
                )
                Spacer(modifier = Modifier.height(8.dp))
                MenuRoleSection(
                    title = "Menu Kelola",
                    items = AppMenuCatalog.manageMenus,
                    selectedRole = selectedRole,
                    hiddenKeys = currentHidden,
                    onToggle = ::setMenuVisible
                )
                Spacer(modifier = Modifier.height(8.dp))
                MenuRoleSection(
                    title = "Menu Laporan & Pengaturan",
                    items = AppMenuCatalog.reportAndSettingsMenus,
                    selectedRole = selectedRole,
                    hiddenKeys = currentHidden,
                    onToggle = ::setMenuVisible
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val result = AppMenuCatalog.ROLES.associateWith { r ->
                        roleHiddenMap[r].orEmpty().distinct()
                    }
                    onSave(result)
                },
                modifier = Modifier.testTag("save_role_menus_button")
            ) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun MenuRoleSection(
    title: String,
    items: List<Pair<String, String>>,
    selectedRole: String,
    hiddenKeys: List<String>,
    onToggle: (String, Boolean) -> Unit
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold
    )
    items.forEach { (key, label) ->
        val lockedForOwner = selectedRole == "OWNER" && key == AppMenuCatalog.KEY_PENGATURAN
        val isVisible = lockedForOwner || (key !in hiddenKeys)
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyMedium)
                if (lockedForOwner) {
                    Text(
                        "Wajib aktif untuk Owner",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Switch(
                checked = isVisible,
                enabled = !lockedForOwner,
                onCheckedChange = { checked -> onToggle(key, checked) }
            )
        }
    }
}

@Composable
private fun RegisteredDevicesDialog(
    devices: List<DeviceInfo>,
    currentDevice: DeviceInfo,
    onSyncNow: () -> Unit,
    onDeleteDevice: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Perangkat Terdaftar", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                        Text("Perangkat Saat Ini", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        Text("${currentDevice.deviceName} (${currentDevice.deviceType})", style = MaterialTheme.typography.bodyMedium)
                        Text("OS: ${currentDevice.osVersion}", style = MaterialTheme.typography.bodySmall)
                    }
                }

                if (devices.isEmpty()) {
                    Text(
                        "Belum ada perangkat tercatat di database. Tekan Sinkronkan Sekarang.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    devices.forEach { dev ->
                        Card(
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(dev.deviceName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                                    Text("Jenis: ${dev.deviceType}", style = MaterialTheme.typography.bodySmall)
                                    Text("OS: ${dev.osVersion}", style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        "Aktif: ${formatDateTime(dev.lastSeenEpochMillis)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { if (dev.id.isNotBlank()) onDeleteDevice(dev.id) }) {
                                    Icon(
                                        Icons.Filled.DeleteOutline,
                                        contentDescription = "Hapus perangkat",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = onSyncNow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Sync, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Sinkronkan Perangkat Ini")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Tutup") }
        }
    )
}

@SuppressLint("MissingPermission")
@Composable
private fun StoreLocationDialog(
    store: StoreProfile,
    onDismiss: () -> Unit,
    onSave: (String, Double, Double) -> Unit
) {
    val context = LocalContext.current
    var address by remember { mutableStateOf(store.address) }
    var lat by remember { mutableStateOf(store.latitude) }
    var lon by remember { mutableStateOf(store.longitude) }
    var statusText by remember { mutableStateOf<String?>(null) }

    val locLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val client = LocationServices.getFusedLocationProviderClient(context)
            client.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) {
                    lat = loc.latitude
                    lon = loc.longitude
                    statusText = "Koordinat GPS diperbarui"
                } else {
                    statusText = "Lokasi GPS belum tersedia, isi alamat manual"
                }
            }
        } else {
            statusText = "Izin lokasi ditolak"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Lokasi Toko") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Alamat Lengkap Toko") },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Koordinat: ${"%.5f".format(lat)}, ${"%.5f".format(lon)}",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedButton(
                    onClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                            LocationServices.getFusedLocationProviderClient(context).lastLocation.addOnSuccessListener { loc ->
                                if (loc != null) {
                                    lat = loc.latitude
                                    lon = loc.longitude
                                    statusText = "Koordinat GPS diperbarui"
                                } else {
                                    statusText = "Lokasi belum tersedia"
                                }
                            }
                        } else {
                            locLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.MyLocation, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Ambil Titik Lokasi GPS")
                }
                if (statusText != null) {
                    Text(statusText ?: "", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(address, lat, lon) }) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}
