package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.StoreProfile
import com.example.ui.components.KasirTopBar
import com.example.ui.components.MenuHubTile
import com.example.ui.viewmodel.PosViewModel
import com.example.ui.viewmodel.UiState

@Composable
fun TransactionsHubScreen(
    viewModel: PosViewModel,
    onOpenPenjualan: () -> Unit,
    onOpenProductTx: (String) -> Unit,
    onOpenFinancialTx: (String) -> Unit
) {
    val storeState by viewModel.storeProfileState.collectAsStateWithLifecycle()
    val hidden = (storeState as? UiState.Success)?.data?.hiddenMenus.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Transaksi Produk", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        MenuHubTile("Penjualan", "Buka layar kasir & scan barcode", Icons.Filled.PointOfSale, onClick = onOpenPenjualan)
        if ("RETUR_PENJUALAN" !in hidden) {
            MenuHubTile("Retur Penjualan", "Pengembalian barang dari pelanggan", Icons.Filled.AssignmentReturn, onClick = { onOpenProductTx("RETUR_PENJUALAN") })
        }
        if ("PEMBELIAN" !in hidden) {
            MenuHubTile("Pembelian", "Kulakan / pembelian stok dari supplier", Icons.Filled.AddShoppingCart, onClick = { onOpenProductTx("PEMBELIAN") })
        }
        if ("RETUR_PEMBELIAN" !in hidden) {
            MenuHubTile("Retur Pembelian", "Pengembalian barang ke supplier", Icons.Filled.Replay, onClick = { onOpenProductTx("RETUR_PEMBELIAN") })
        }

        Spacer(modifier = Modifier.height(8.dp))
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

@Composable
fun ManageHubScreen(
    viewModel: PosViewModel,
    onOpenProductCatalog: (String) -> Unit,
    onOpenContacts: (String) -> Unit,
    onOpenFinance: (String) -> Unit
) {
    val storeState by viewModel.storeProfileState.collectAsStateWithLifecycle()
    val hidden = (storeState as? UiState.Success)?.data?.hiddenMenus.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Produk & Harga", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        MenuHubTile("Kategori Produk", "Kelola kelompok kategori barang", Icons.Filled.Category, onClick = { onOpenProductCatalog("KATEGORI") })
        MenuHubTile("Data Produk", "Katalog barang, barcode, harga & stok", Icons.Filled.Inventory2, onClick = { onOpenProductCatalog("PRODUK") })
        MenuHubTile("Data Stok", "Stock opname & penyesuaian jumlah", Icons.Filled.Warehouse, onClick = { onOpenProductCatalog("STOK") })
        if ("PAKET_DISKON" !in hidden) {
            MenuHubTile("Paket Diskon", "Promo potongan persen atau nominal", Icons.Filled.LocalOffer, onClick = { onOpenProductCatalog("DISKON") })
        }
        if ("LEVEL_HARGA" !in hidden) {
            MenuHubTile("Level Harga", "Harga grosir, reseller & member", Icons.Filled.PriceChange, onClick = { onOpenProductCatalog("LEVEL_HARGA") })
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text("Kontak & User", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        MenuHubTile("Data Customer", "Pelanggan, level harga & no. WhatsApp", Icons.Filled.People, onClick = { onOpenContacts("CUSTOMER") })
        MenuHubTile("Data Supplier", "Pemasok & mitra pengadaan stok", Icons.Filled.Store, onClick = { onOpenContacts("SUPPLIER") })
        MenuHubTile("Operator (User)", "Petugas kasir, gudang & PIN akses", Icons.Filled.Badge, onClick = { onOpenContacts("OPERATOR") })

        Spacer(modifier = Modifier.height(6.dp))
        Text("Keuangan & Cashbox", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        MenuHubTile("Cashbox", "Kelola laci kas tunai, bank & e-wallet", Icons.Filled.AccountBalance, onClick = { onOpenFinance("CASHBOX") })
        MenuHubTile("Arus Uang", "Mutasi masuk, keluar & pemindahan saldo", Icons.Filled.SwapVert, onClick = { onOpenFinance("ARUS_UANG") })
    }
}

@Composable
fun ReportsAndSettingsHubScreen(
    viewModel: PosViewModel,
    onOpenReports: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val storeState by viewModel.storeProfileState.collectAsStateWithLifecycle()
    val store = (storeState as? UiState.Success)?.data ?: StoreProfile()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Laporan Umum", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        MenuHubTile("Laporan Harian", "Ringkasan penjualan & biaya hari ini", Icons.Filled.Today, onClick = { onOpenReports("HARIAN") })
        MenuHubTile("Laporan Bulanan", "Performa omzet & pengeluaran bulan ini", Icons.Filled.DateRange, onClick = { onOpenReports("BULANAN") })
        MenuHubTile("Laporan Tahunan", "Rekapitulasi kinerja toko tahun ini", Icons.Filled.Assessment, onClick = { onOpenReports("TAHUNAN") })
        MenuHubTile("Laporan Saldo", "Posisi saldo kas, piutang & hutang", Icons.Filled.AccountBalanceWallet, onClick = { onOpenReports("SALDO") })

        Spacer(modifier = Modifier.height(8.dp))
        Text("Pengaturan & Cadangan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        MenuHubTile(
            title = "Semua Pengaturan Toko",
            subtitle = "${store.storeName} • Printer, Logo, Backup, PIN & Logout",
            icon = Icons.Filled.Settings,
            onClick = onOpenSettings
        )
    }
}
