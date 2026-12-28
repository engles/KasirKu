package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.Operator
import com.example.data.model.StoreProfile
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MenuHubTile
import com.example.ui.components.OperatorPinPromptDialog
import com.example.ui.viewmodel.PosViewModel
import com.example.ui.viewmodel.UiState

@Composable
private fun rememberRoleMenuContext(viewModel: PosViewModel): Triple<StoreProfile, Operator?, Set<String>> {
    val storeState by viewModel.storeProfileState.collectAsStateWithLifecycle()
    val operatorsState by viewModel.operatorsState.collectAsStateWithLifecycle()
    val registerState by viewModel.registerState.collectAsStateWithLifecycle()

    val store = (storeState as? UiState.Success)?.data ?: StoreProfile()
    val operators = (operatorsState as? UiState.Success)?.data.orEmpty()
    val activeOp = registerState.activeOperator?.let { sel ->
        operators.firstOrNull { it.id == sel.id } ?: sel
    } ?: operators.firstOrNull { it.active }
    val activeRole = activeOp?.role ?: "OWNER"
    val hidden = store.hiddenMenusForRole(activeRole)
    return Triple(store, activeOp, hidden)
}

@Composable
private fun ActiveRoleChipBanner(
    viewModel: PosViewModel,
    activeOperator: Operator?
) {
    val storeState by viewModel.storeProfileState.collectAsStateWithLifecycle()
    val operatorsState by viewModel.operatorsState.collectAsStateWithLifecycle()
    val store = (storeState as? UiState.Success)?.data ?: StoreProfile()
    val operators = (operatorsState as? UiState.Success)?.data.orEmpty()
    var showPicker by remember { mutableStateOf(false) }
    var pendingPinOperator by remember { mutableStateOf<Operator?>(null) }

    fun requestSelectOperator(op: Operator) {
        if (op.id == activeOperator?.id) {
            showPicker = false
            return
        }
        val requiredPin = if (op.pinCode.isNotBlank()) op.pinCode else if (store.pinEnabled) store.pinHash else ""
        if (requiredPin.isNotBlank()) {
            showPicker = false
            pendingPinOperator = op
        } else {
            viewModel.selectOperator(op)
            showPicker = false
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

    if (showPicker) {
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text("Pilih Operator & Role") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    operators.filter { it.active }.forEach { op ->
                        ListItem(
                            headlineContent = { Text(op.name, fontWeight = FontWeight.SemiBold) },
                            supportingContent = {
                                Text("Role: ${op.role}${if (op.pinCode.isNotBlank()) " • PIN User Aktif" else ""}")
                            },
                            leadingContent = {
                                RadioButton(
                                    selected = activeOperator?.id == op.id,
                                    onClick = { requestSelectOperator(op) }
                                )
                            },
                            modifier = Modifier.clickable { requestSelectOperator(op) }
                        )
                    }
                    if (operators.none { it.active }) {
                        Text("Belum ada operator aktif. Tambahkan operator di menu Kelola > Operator.")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPicker = false }) { Text("Tutup") }
            }
        )
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { showPicker = true }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Filled.Badge,
                    contentDescription = "Role Aktif",
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Column {
                    Text(
                        text = "${activeOperator?.name ?: "Owner"} • Role ${activeOperator?.role ?: "OWNER"}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Text(
                        text = "Ketuk untuk ganti operator / role",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                    )
                }
            }
            Icon(
                Icons.Filled.SwapHoriz,
                contentDescription = "Ganti Operator",
                tint = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }
}

@Composable
fun TransactionsHubScreen(
    viewModel: PosViewModel,
    onOpenPenjualan: () -> Unit,
    onOpenProductTx: (String) -> Unit,
    onOpenFinancialTx: (String) -> Unit
) {
    val (_, activeOp, hidden) = rememberRoleMenuContext(viewModel)
    val activeRole = activeOp?.role ?: "OWNER"

    val hasProductMenus = listOf("PENJUALAN", "RETUR_PENJUALAN", "PEMBELIAN", "RETUR_PEMBELIAN").any { it !in hidden }
    val hasFinanceMenus = listOf(
        "PENGELUARAN_UMUM",
        "PENGELUARAN_PENGIRIMAN",
        "PEMASUKAN_LAIN",
        "HUTANG",
        "PIUTANG"
    ).any { it !in hidden }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ActiveRoleChipBanner(viewModel = viewModel, activeOperator = activeOp)

        if (!hasProductMenus && !hasFinanceMenus) {
            EmptyStateCard(
                icon = Icons.Filled.Lock,
                title = "Menu Transaksi Disembunyikan",
                description = "Semua menu transaksi dinonaktifkan untuk role $activeRole. Hubungi Owner atau ubah di Pengaturan Menu."
            )
            return@Column
        }

        if (hasProductMenus) {
            Text("Transaksi Produk", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if ("PENJUALAN" !in hidden) {
                MenuHubTile("Penjualan", "Buka layar kasir & scan barcode", Icons.Filled.PointOfSale, onClick = onOpenPenjualan)
            }
            if ("RETUR_PENJUALAN" !in hidden) {
                MenuHubTile("Retur Penjualan", "Pengembalian barang dari pelanggan", Icons.Filled.AssignmentReturn, onClick = { onOpenProductTx("RETUR_PENJUALAN") })
            }
            if ("PEMBELIAN" !in hidden) {
                MenuHubTile("Pembelian", "Kulakan / pembelian stok dari supplier", Icons.Filled.AddShoppingCart, onClick = { onOpenProductTx("PEMBELIAN") })
            }
            if ("RETUR_PEMBELIAN" !in hidden) {
                MenuHubTile("Retur Pembelian", "Pengembalian barang ke supplier", Icons.Filled.Replay, onClick = { onOpenProductTx("RETUR_PEMBELIAN") })
            }
        }

        if (hasFinanceMenus) {
            Spacer(modifier = Modifier.height(6.dp))
            Text("Transaksi Keuangan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if ("PENGELUARAN_UMUM" !in hidden) {
                MenuHubTile("Pengeluaran Umum", "Biaya listrik, gaji, sewa & operasional", Icons.Filled.ReceiptLong, onClick = { onOpenFinancialTx("PENGELUARAN_UMUM") })
            }
            if ("PENGELUARAN_PENGIRIMAN" !in hidden) {
                MenuHubTile("Pengeluaran Pengiriman", "Ongkos kirim & ekspedisi", Icons.Filled.LocalShipping, onClick = { onOpenFinancialTx("PENGELUARAN_PENGIRIMAN") })
            }
            if ("PEMASUKAN_LAIN" !in hidden) {
                MenuHubTile("Pemasukan Lain-lain", "Pendapatan non-penjualan produk", Icons.Filled.Savings, onClick = { onOpenFinancialTx("PEMASUKAN_LAIN") })
            }
            if ("HUTANG" !in hidden) {
                MenuHubTile("Hutang", "Catatan hutang ke supplier & cicilan", Icons.Filled.MoneyOff, onClick = { onOpenFinancialTx("HUTANG") })
            }
            if ("PIUTANG" !in hidden) {
                MenuHubTile("Piutang", "Catatan piutang pelanggan & tagihan", Icons.Filled.AccountBalanceWallet, onClick = { onOpenFinancialTx("PIUTANG") })
            }
        }
    }
}

@Composable
fun ManageHubScreen(
    viewModel: PosViewModel,
    onOpenProductCatalog: (String) -> Unit,
    onOpenContacts: (String) -> Unit,
    onOpenFinance: (String) -> Unit
) {
    val (_, activeOp, hidden) = rememberRoleMenuContext(viewModel)
    val activeRole = activeOp?.role ?: "OWNER"

    val hasProductMenus = listOf("KATEGORI", "PRODUK", "STOK", "PAKET_DISKON", "LEVEL_HARGA").any { it !in hidden }
    val hasContactMenus = listOf("CUSTOMER", "SUPPLIER", "OPERATOR").any { it !in hidden }
    val hasFinanceMenus = listOf("CASHBOX", "ARUS_UANG").any { it !in hidden }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ActiveRoleChipBanner(viewModel = viewModel, activeOperator = activeOp)

        if (!hasProductMenus && !hasContactMenus && !hasFinanceMenus) {
            EmptyStateCard(
                icon = Icons.Filled.Lock,
                title = "Menu Kelola Disembunyikan",
                description = "Semua menu kelola dinonaktifkan untuk role $activeRole."
            )
            return@Column
        }

        if (hasProductMenus) {
            Text("Produk & Harga", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if ("KATEGORI" !in hidden) {
                MenuHubTile("Kategori Produk", "Kelola kelompok kategori barang", Icons.Filled.Category, onClick = { onOpenProductCatalog("KATEGORI") })
            }
            if ("PRODUK" !in hidden) {
                MenuHubTile("Data Produk", "Katalog barang, barcode, harga & stok", Icons.Filled.Inventory2, onClick = { onOpenProductCatalog("PRODUK") })
            }
            if ("STOK" !in hidden) {
                MenuHubTile("Data Stok", "Stock opname & penyesuaian jumlah", Icons.Filled.Warehouse, onClick = { onOpenProductCatalog("STOK") })
            }
            if ("PAKET_DISKON" !in hidden) {
                MenuHubTile("Paket Diskon", "Promo potongan persen atau nominal", Icons.Filled.LocalOffer, onClick = { onOpenProductCatalog("DISKON") })
            }
            if ("LEVEL_HARGA" !in hidden) {
                MenuHubTile("Level Harga", "Harga grosir, reseller & member", Icons.Filled.PriceChange, onClick = { onOpenProductCatalog("LEVEL_HARGA") })
            }
        }

        if (hasContactMenus) {
            Spacer(modifier = Modifier.height(6.dp))
            Text("Kontak & User", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if ("CUSTOMER" !in hidden) {
                MenuHubTile("Data Customer", "Pelanggan, level harga & no. WhatsApp", Icons.Filled.People, onClick = { onOpenContacts("CUSTOMER") })
            }
            if ("SUPPLIER" !in hidden) {
                MenuHubTile("Data Supplier", "Pemasok & mitra pengadaan stok", Icons.Filled.Store, onClick = { onOpenContacts("SUPPLIER") })
            }
            if ("OPERATOR" !in hidden) {
                MenuHubTile("Operator (User)", "Petugas kasir, gudang & PIN akses", Icons.Filled.Badge, onClick = { onOpenContacts("OPERATOR") })
            }
        }

        if (hasFinanceMenus) {
            Spacer(modifier = Modifier.height(6.dp))
            Text("Keuangan & Cashbox", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if ("CASHBOX" !in hidden) {
                MenuHubTile("Cashbox", "Kelola laci kas tunai, bank & e-wallet", Icons.Filled.AccountBalance, onClick = { onOpenFinance("CASHBOX") })
            }
            if ("ARUS_UANG" !in hidden) {
                MenuHubTile("Arus Uang", "Mutasi masuk, keluar & pemindahan saldo", Icons.Filled.SwapVert, onClick = { onOpenFinance("ARUS_UANG") })
            }
        }
    }
}

@Composable
fun ReportsAndSettingsHubScreen(
    viewModel: PosViewModel,
    onOpenReports: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBackupRestore: () -> Unit = {}
) {
    val (store, activeOp, hidden) = rememberRoleMenuContext(viewModel)
    val activeRole = activeOp?.role ?: "OWNER"

    val hasReportMenus = listOf(
        "LAPORAN_HARIAN",
        "LAPORAN_BULANAN",
        "LAPORAN_TAHUNAN",
        "LAPORAN_SALDO",
        "LAPORAN_MUTASI_STOK"
    ).any { it !in hidden }
    val showSettings = "PENGATURAN" !in hidden

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ActiveRoleChipBanner(viewModel = viewModel, activeOperator = activeOp)

        if (!hasReportMenus && !showSettings) {
            EmptyStateCard(
                icon = Icons.Filled.Lock,
                title = "Laporan & Pengaturan Terbatas",
                description = "Akses laporan dan pengaturan dinonaktifkan untuk role $activeRole."
            )
            return@Column
        }

        if (hasReportMenus) {
            Text("Laporan Umum", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if ("LAPORAN_HARIAN" !in hidden) {
                MenuHubTile(
                    "Laporan Penjualan",
                    "Rincian penjualan harian, bulanan, tahunan & cetak PDF A4",
                    Icons.Filled.PointOfSale,
                    onClick = { onOpenReports("PENJUALAN_HARIAN") }
                )
                MenuHubTile("Laporan Harian", "Ringkasan penjualan & biaya hari ini", Icons.Filled.Today, onClick = { onOpenReports("HARIAN") })
            }
            MenuHubTile(
                "Produk Terlaris",
                "Peringkat produk terlaris berdasarkan jumlah & frekuensi transaksi",
                Icons.AutoMirrored.Filled.TrendingUp,
                onClick = { onOpenReports("PRODUK_TERLARIS") }
            )
            if ("LAPORAN_BULANAN" !in hidden) {
                MenuHubTile("Laporan Bulanan", "Performa omzet & pengeluaran bulan ini", Icons.Filled.DateRange, onClick = { onOpenReports("BULANAN") })
            }
            if ("LAPORAN_TAHUNAN" !in hidden) {
                MenuHubTile("Laporan Tahunan", "Rekapitulasi kinerja toko tahun ini", Icons.Filled.Assessment, onClick = { onOpenReports("TAHUNAN") })
            }
            if ("LAPORAN_SALDO" !in hidden) {
                MenuHubTile("Laporan Saldo", "Posisi saldo kas, piutang & hutang", Icons.Filled.AccountBalanceWallet, onClick = { onOpenReports("SALDO") })
            }
            if ("LAPORAN_MUTASI_STOK" !in hidden) {
                MenuHubTile(
                    "Laporan Mutasi Stok",
                    "Riwayat stok masuk, keluar, retur & rekap per produk (PDF A4)",
                    Icons.Filled.Inventory,
                    onClick = { onOpenReports("MUTASI_STOK") }
                )
            }
            MenuHubTile(
                "Laporan Arus Kas",
                "Laporan keuangan (Debet, Kredit & Saldo)",
                Icons.Filled.AccountBalance,
                onClick = { onOpenReports("ARUS_KAS") }
            )
        }

        if (showSettings) {
            Spacer(modifier = Modifier.height(8.dp))
            Text("Pengaturan & Cadangan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            MenuHubTile(
                title = "Backup & Restore Database",
                subtitle = "Cadangkan & pulihkan penuh seluruh produk, stok, kas & transaksi",
                icon = Icons.Filled.Backup,
                onClick = onOpenBackupRestore
            )
            MenuHubTile(
                title = "Semua Pengaturan Toko",
                subtitle = "${store.storeName} • Menu Role, Printer, Perangkat, Backup & Logout",
                icon = Icons.Filled.Settings,
                onClick = onOpenSettings
            )
        }
    }
}
