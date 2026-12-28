package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Inventory
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PointOfSale
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.*
import androidx.compose.foundation.background
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ProductTransaction
import com.example.data.model.StoreProfile
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.KasirTopBar
import com.example.ui.components.ReceiptDialog
import com.example.ui.components.ReportPeriodDateSelector
import com.example.ui.components.SummaryMetricCard
import com.example.ui.theme.LossRed
import com.example.ui.theme.MonoNumberStyle
import com.example.ui.theme.ProfitGreen
import com.example.ui.theme.WarningAmber
import com.example.ui.viewmodel.PosViewModel
import com.example.ui.viewmodel.UiState
import com.example.util.*
import java.util.Calendar

@Composable
fun ReportsScreen(
    initialTab: String,
    viewModel: PosViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val storeState by viewModel.storeProfileState.collectAsStateWithLifecycle()
    val productsState by viewModel.productsState.collectAsStateWithLifecycle()
    val prodTxState by viewModel.productTransactionsState.collectAsStateWithLifecycle()
    val finTxState by viewModel.financialTransactionsState.collectAsStateWithLifecycle()
    val cashboxesState by viewModel.cashboxesState.collectAsStateWithLifecycle()
    val cashFlowsState by viewModel.cashFlowsState.collectAsStateWithLifecycle()
    val debtsState by viewModel.debtsState.collectAsStateWithLifecycle()

    val store = (storeState as? UiState.Success)?.data ?: StoreProfile()
    val products = (productsState as? UiState.Success)?.data.orEmpty()
    val prodTxs = (prodTxState as? UiState.Success)?.data.orEmpty()
    val finTxs = (finTxState as? UiState.Success)?.data.orEmpty()
    val cashboxes = (cashboxesState as? UiState.Success)?.data.orEmpty()
    val cashFlows = (cashFlowsState as? UiState.Success)?.data.orEmpty()
    val debts = (debtsState as? UiState.Success)?.data.orEmpty()

    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    var bestSellerPeriod by remember { mutableStateOf("SEMUA") }
    var dailyDetailMode by remember { mutableStateOf("SEMUA") }
    var salesPeriod by remember { mutableStateOf("HARIAN") }
    var selectedDateMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var cashFlowPeriod by remember { mutableStateOf("BULANAN") }
    var cashFlowDateMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var selectedCashboxId by remember { mutableStateOf("ALL") }
    var stockMutationPeriod by remember { mutableStateOf("BULANAN") }
    var stockMutationDateMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var selectedStockProductId by remember { mutableStateOf("ALL") }
    var stockMutationViewMode by remember { mutableStateOf("JURNAL") }
    var showA4Preview by remember { mutableStateOf(false) }
    var showCashFlowA4Preview by remember { mutableStateOf(false) }
    var showStockMutationA4Preview by remember { mutableStateOf(false) }
    var previewTx by remember { mutableStateOf<ProductTransaction?>(null) }

    val nowCal = remember { Calendar.getInstance() }
    val curYear = nowCal.get(Calendar.YEAR)
    val curMonth = nowCal.get(Calendar.MONTH)

    val dailySalesSummary = remember(prodTxs, selectedDateMillis, salesPeriod) {
        DailySalesPdfHelper.summarizeDailySales(prodTxs, selectedDateMillis, period = salesPeriod)
    }
    val todaySalesSummary = remember(prodTxs) {
        DailySalesPdfHelper.summarizeDailySales(prodTxs, System.currentTimeMillis())
    }
    val bestSellers = remember(prodTxs, bestSellerPeriod) {
        DailySalesPdfHelper.summarizeBestSellingProducts(prodTxs, bestSellerPeriod)
    }
    val cashFlowSummary = remember(cashFlows, cashboxes, cashFlowPeriod, cashFlowDateMillis, selectedCashboxId) {
        CashFlowPdfHelper.summarizeCashFlow(
            flows = cashFlows,
            cashboxes = cashboxes,
            period = cashFlowPeriod,
            cashboxId = selectedCashboxId,
            nowMillis = cashFlowDateMillis,
            generatedAtMillis = System.currentTimeMillis()
        )
    }
    val stockMutationSummary = remember(prodTxs, products, stockMutationPeriod, stockMutationDateMillis, selectedStockProductId) {
        StockMutationPdfHelper.summarizeStockMutations(
            transactions = prodTxs,
            products = products,
            period = stockMutationPeriod,
            productId = selectedStockProductId,
            nowMillis = stockMutationDateMillis,
            generatedAtMillis = System.currentTimeMillis()
        )
    }

    val filteredProd = remember(prodTxs, activeTab) {
        when (activeTab) {
            "HARIAN" -> prodTxs.filter { isSameDay(it.epochMillis, nowCal) }
            "BULANAN" -> prodTxs.filter { isSameMonth(it.epochMillis, curYear, curMonth) }
            "TAHUNAN" -> prodTxs.filter { isSameYear(it.epochMillis, curYear) }
            else -> prodTxs
        }
    }
    val filteredFin = remember(finTxs, activeTab) {
        when (activeTab) {
            "HARIAN" -> finTxs.filter { isSameDay(it.epochMillis, nowCal) }
            "BULANAN" -> finTxs.filter { isSameMonth(it.epochMillis, curYear, curMonth) }
            "TAHUNAN" -> finTxs.filter { isSameYear(it.epochMillis, curYear) }
            else -> finTxs
        }
    }

    val totalSales = filteredProd.filter { it.txType == "PENJUALAN" }.sumOf { it.totalAmount }
    val totalSalesReturn = filteredProd.filter { it.txType == "RETUR_PENJUALAN" }.sumOf { it.totalAmount }
    val totalPurchase = filteredProd.filter { it.txType == "PEMBELIAN" }.sumOf { it.totalAmount }
    val totalOtherIncome = filteredFin.filter { it.txType == "PEMASUKAN_LAIN" }.sumOf { it.amount }
    val totalExpenses = filteredFin.filter { it.txType != "PEMASUKAN_LAIN" }.sumOf { it.amount }
    val netProfitEstimate = (totalSales - totalSalesReturn + totalOtherIncome) - (totalPurchase + totalExpenses)

    val totalCashSaldo = cashboxes.sumOf { it.balance }
    val totalPiutang = debts.filter { it.kind == "PIUTANG" }.sumOf { it.remainingAmount }
    val totalHutang = debts.filter { it.kind == "HUTANG" }.sumOf { it.remainingAmount }

    previewTx?.let { tx ->
        ReceiptDialog(
            transaction = tx,
            storeProfile = store,
            onDismiss = { previewTx = null },
            onStatusMessage = { viewModel.showMessage(it) }
        )
    }

    if (showA4Preview) {
        DailySalesA4PreviewDialog(
            summary = dailySalesSummary,
            store = store,
            onDismiss = { showA4Preview = false },
            onPrintA4 = {
                DailySalesPdfHelper.printDailySalesA4Pdf(context, dailySalesSummary, store)
                    .onFailure { viewModel.showMessage(it.localizedMessage ?: "Gagal membuka dialog cetak A4") }
            },
            onSharePdfA4 = {
                DailySalesPdfHelper.shareDailySalesA4Pdf(context, dailySalesSummary, store)
                    .onFailure { viewModel.showMessage(it.localizedMessage ?: "Gagal membagikan PDF A4") }
            }
        )
    }

    if (showCashFlowA4Preview) {
        CashFlowA4PreviewDialog(
            summary = cashFlowSummary,
            store = store,
            onDismiss = { showCashFlowA4Preview = false },
            onPrintA4 = {
                CashFlowPdfHelper.printCashFlowA4Pdf(context, cashFlowSummary, store)
                    .onFailure { viewModel.showMessage(it.localizedMessage ?: "Gagal membuka dialog cetak A4") }
            },
            onSharePdfA4 = {
                CashFlowPdfHelper.shareCashFlowA4Pdf(context, cashFlowSummary, store)
                    .onFailure { viewModel.showMessage(it.localizedMessage ?: "Gagal membagikan PDF A4") }
            }
        )
    }

    if (showStockMutationA4Preview) {
        StockMutationA4PreviewDialog(
            summary = stockMutationSummary,
            store = store,
            viewMode = stockMutationViewMode,
            onDismiss = { showStockMutationA4Preview = false },
            onPrintA4 = {
                StockMutationPdfHelper.printStockMutationA4Pdf(
                    context = context,
                    summary = stockMutationSummary,
                    store = store,
                    viewMode = stockMutationViewMode
                ).onFailure { viewModel.showMessage(it.localizedMessage ?: "Gagal membuka dialog cetak A4") }
            },
            onSharePdfA4 = {
                StockMutationPdfHelper.shareStockMutationA4Pdf(
                    context = context,
                    summary = stockMutationSummary,
                    store = store,
                    viewMode = stockMutationViewMode
                ).onFailure { viewModel.showMessage(it.localizedMessage ?: "Gagal membagikan PDF A4") }
            }
        )
    }

    Scaffold(
        topBar = {
            KasirTopBar(
                title = when (activeTab) {
                    "PENJUALAN_HARIAN" -> "Laporan Penjualan"
                    "ARUS_KAS" -> "Laporan Arus Kas"
                    "MUTASI_STOK" -> "Laporan Mutasi Stok"
                    "PRODUK_TERLARIS" -> "Produk Terlaris"
                    else -> "Laporan Umum"
                },
                subtitle = when (activeTab) {
                    "PENJUALAN_HARIAN" -> "${dailySalesSummary.periodLabel} • Cetak PDF A4"
                    "ARUS_KAS" -> "${cashFlowSummary.periodLabel} • Debet, Kredit & Saldo"
                    "MUTASI_STOK" -> "${stockMutationSummary.periodLabel} • Masuk, Keluar & Saldo"
                    "PRODUK_TERLARIS" -> "Peringkat item berdasarkan jumlah & frekuensi terjual"
                    else -> "Penjualan, Harian, Bulanan, Tahunan & Saldo"
                },
                onBack = onBack,
                actions = {
                    if (activeTab == "PENJUALAN_HARIAN") {
                        IconButton(
                            onClick = { showA4Preview = true },
                            modifier = Modifier.testTag("top_bar_preview_a4")
                        ) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = "Preview PDF A4")
                        }
                    } else if (activeTab == "ARUS_KAS") {
                        IconButton(
                            onClick = { showCashFlowA4Preview = true },
                            modifier = Modifier.testTag("top_bar_cashflow_preview_a4")
                        ) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = "Preview PDF Arus Kas A4")
                        }
                    } else if (activeTab == "MUTASI_STOK") {
                        IconButton(
                            onClick = { showStockMutationA4Preview = true },
                            modifier = Modifier.testTag("top_bar_stock_mutation_preview_a4")
                        ) {
                            Icon(Icons.Filled.PictureAsPdf, contentDescription = "Preview PDF Mutasi Stok A4")
                        }
                    }
                    IconButton(
                        onClick = {
                            val csv = when (activeTab) {
                                "ARUS_KAS" -> CashFlowPdfHelper.buildCashFlowCsv(cashFlowSummary, store)
                                "MUTASI_STOK" -> StockMutationPdfHelper.buildStockMutationCsv(stockMutationSummary, store, viewMode = stockMutationViewMode)
                                "PENJUALAN_HARIAN" -> buildString {
                                    appendLine("LAPORAN PENJUALAN (${dailySalesSummary.periodLabel}) - ${store.storeName}")
                                    appendLine("Periode,${dailySalesSummary.periodLabel}")
                                    appendLine("Omzet Penjualan,${dailySalesSummary.totalSales.toLong()}")
                                    appendLine("Jumlah Transaksi,${dailySalesSummary.totalTransactions}")
                                    appendLine()
                                    appendLine("LAPORAN PER NOTA")
                                    appendLine("No Nota,Waktu,Pelanggan,Kasir,Metode,Item,Total")
                                    dailySalesSummary.sales.forEach { tx ->
                                        val qty = tx.items.sumOf { it.quantity }
                                        val waktu = if (salesPeriod == "HARIAN") formatTimeOnly(tx.epochMillis) else formatDateTime(tx.epochMillis)
                                        appendLine("${tx.invoiceNumber},\"$waktu\",${tx.contactName},${tx.operatorName},${tx.paymentMethod},$qty,${tx.totalAmount.toLong()}")
                                    }
                                    appendLine()
                                    appendLine("LAPORAN PER ITEM")
                                    appendLine("No,Nama Produk,Jumlah Nota,Qty Terjual,Total Omzet,Estimasi Laba")
                                    dailySalesSummary.itemSales.forEachIndexed { idx, item ->
                                        appendLine("${idx + 1},\"${item.productName.replace("\"", "\"\"")}\",${item.transactionCount},${item.totalQuantity},${item.totalRevenue.toLong()},${item.estimatedProfit.toLong()}")
                                    }
                                }
                                "PRODUK_TERLARIS" -> buildString {
                                    appendLine("LAPORAN PRODUK TERLARIS ($bestSellerPeriod) - ${store.storeName}")
                                    appendLine("Tanggal Cetak,${formatDateTime(System.currentTimeMillis())}")
                                    appendLine()
                                    appendLine("Peringkat,Nama Produk,Frekuensi Transaksi,Total Terjual,Total Omzet,Estimasi Laba")
                                    bestSellers.forEachIndexed { idx, stat ->
                                        appendLine("${idx + 1},\"${stat.productName.replace("\"", "\"\"")}\",${stat.transactionCount},${stat.totalQuantity},${stat.totalRevenue.toLong()},${stat.estimatedProfit.toLong()}")
                                    }
                                }
                                else -> buildString {
                                    appendLine("LAPORAN KASIRKU ($activeTab) - ${store.storeName}")
                                    appendLine("Tanggal Cetak,${formatDateTime(System.currentTimeMillis())}")
                                    appendLine()
                                    appendLine("Ringkasan,Nominal")
                                    appendLine("Penjualan,${totalSales.toLong()}")
                                    appendLine("Retur Penjualan,${totalSalesReturn.toLong()}")
                                    appendLine("Pembelian,${totalPurchase.toLong()}")
                                    appendLine("Pemasukan Lain,${totalOtherIncome.toLong()}")
                                    appendLine("Pengeluaran,${totalExpenses.toLong()}")
                                    appendLine("Selisih Bersih,${netProfitEstimate.toLong()}")
                                    appendLine("Saldo Seluruh Cashbox,${totalCashSaldo.toLong()}")
                                    appendLine("Total Piutang,${totalPiutang.toLong()}")
                                    appendLine("Total Hutang,${totalHutang.toLong()}")
                                    appendLine()
                                    appendLine("No Nota,Tipe,Kontak,Metode,Total")
                                    filteredProd.forEach { tx ->
                                        appendLine("${tx.invoiceNumber},${tx.txType},${tx.contactName},${tx.paymentMethod},${tx.totalAmount.toLong()}")
                                    }
                                }
                            }
                            val res = ReceiptSharePrinterHelper.shareCacheFile(
                                context = context,
                                subFolder = "reports",
                                fileName = "laporan_${activeTab.lowercase()}_${System.currentTimeMillis()}.csv",
                                mimeType = "text/csv",
                                content = csv,
                                chooserTitle = "Upload / Bagikan Laporan"
                            )
                            res.onFailure { viewModel.showMessage("Gagal membuat file laporan") }
                        }
                    ) {
                        Icon(Icons.Filled.CloudUpload, contentDescription = "Upload Laporan")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "ARUS_KAS" to "Arus Kas",
                    "MUTASI_STOK" to "Mutasi Stok",
                    "PENJUALAN_HARIAN" to "Laporan Penjualan",
                    "PRODUK_TERLARIS" to "Produk Terlaris",
                    "HARIAN" to "Laporan Harian",
                    "BULANAN" to "Laporan Bulanan",
                    "TAHUNAN" to "Laporan Tahunan",
                    "SALDO" to "Laporan Saldo"
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = activeTab == key,
                        onClick = { activeTab = key },
                        label = { Text(label) },
                        modifier = Modifier.testTag("report_tab_${key.lowercase()}")
                    )
                }
            }

            if (activeTab == "PENJUALAN_HARIAN") {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "HARIAN" to "Harian",
                        "BULANAN" to "Bulanan",
                        "TAHUNAN" to "Tahunan",
                        "SEMUA" to "Semua"
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = salesPeriod == key,
                            onClick = { salesPeriod = key },
                            label = { Text(label) },
                            modifier = Modifier.testTag("sales_period_${key.lowercase()}")
                        )
                    }
                }

                ReportPeriodDateSelector(
                    period = salesPeriod,
                    selectedMillis = selectedDateMillis,
                    onSelectedMillisChange = { selectedDateMillis = it },
                    subtitle = "${dailySalesSummary.totalTransactions} transaksi",
                    testTagPrefix = "sales_date"
                )

                // Preview A4 & Print A4 buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { showA4Preview = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("daily_sales_preview_a4_button")
                    ) {
                        Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Preview A4")
                    }
                    Button(
                        onClick = {
                            DailySalesPdfHelper.printDailySalesA4Pdf(context, dailySalesSummary, store)
                                .onFailure { viewModel.showMessage(it.localizedMessage ?: "Gagal membuka dialog cetak A4") }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("daily_sales_print_a4_button")
                    ) {
                        Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Print PDF A4")
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SummaryMetricCard(
                        label = "Omzet Penjualan",
                        value = formatRupiah(dailySalesSummary.totalSales),
                        accentColor = ProfitGreen,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricCard(
                        label = "Transaksi & Item",
                        value = "${dailySalesSummary.totalTransactions} trx (${dailySalesSummary.totalItems} item)",
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SummaryMetricCard(
                        label = "Estimasi Laba Kotor",
                        value = formatRupiah(dailySalesSummary.estimatedGrossProfit),
                        accentColor = if (dailySalesSummary.estimatedGrossProfit >= 0) ProfitGreen else LossRed,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricCard(
                        label = "Diskon / Pajak",
                        value = "${formatRupiah(dailySalesSummary.totalDiscount)} / ${formatRupiah(dailySalesSummary.totalTax)}",
                        accentColor = WarningAmber,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (dailySalesSummary.paymentBreakdown.isNotEmpty()) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Ringkasan Metode Pembayaran", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            dailySalesSummary.paymentBreakdown.forEach { (method, pair) ->
                                ReportRow("$method (${pair.first} trx)", formatRupiah(pair.second))
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "SEMUA" to "Nota & Item",
                        "PER_NOTA" to "Per Nota (${dailySalesSummary.sales.size})",
                        "PER_ITEM" to "Per Item (${dailySalesSummary.itemSales.size})"
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = dailyDetailMode == key,
                            onClick = { dailyDetailMode = key },
                            label = { Text(label) },
                            modifier = Modifier.testTag("daily_detail_mode_${key.lowercase()}")
                        )
                    }
                }

                if (dailySalesSummary.sales.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Filled.PointOfSale,
                        title = "Belum Ada Transaksi Penjualan",
                        description = "Belum ada transaksi penjualan pada periode ${dailySalesSummary.periodLabel}."
                    )
                } else {
                    if (dailyDetailMode == "SEMUA" || dailyDetailMode == "PER_NOTA") {
                        Text(
                            text = "Laporan Per Nota (${dailySalesSummary.sales.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        dailySalesSummary.sales.forEach { tx ->
                            val itemQty = tx.items.sumOf { it.quantity }
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { previewTx = tx },
                                shape = RoundedCornerShape(14.dp),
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
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                text = if (salesPeriod == "HARIAN") {
                                                    "${formatTimeOnly(tx.epochMillis)} • ${tx.paymentMethod}"
                                                } else {
                                                    "${formatDateOnly(tx.epochMillis)} • ${formatTimeOnly(tx.epochMillis)} • ${tx.paymentMethod}"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "${tx.contactName.ifBlank { "Umum" }} • Kasir: ${tx.operatorName.ifBlank { "Owner" }} • $itemQty item",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (ReceiptSharePrinterHelper.shouldShowQueueNumber(tx, store)) {
                                        Text(
                                            text = "No. Antrian: ${tx.queueNumber}",
                                            style = MaterialTheme.typography.labelSmall.merge(MonoNumberStyle),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Ketuk untuk lihat nota",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = formatRupiah(tx.totalAmount),
                                            style = MaterialTheme.typography.titleMedium.merge(MonoNumberStyle),
                                            color = ProfitGreen,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (dailyDetailMode == "SEMUA" || dailyDetailMode == "PER_ITEM") {
                        Text(
                            text = "Laporan Per Item (${dailySalesSummary.itemSales.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        dailySalesSummary.itemSales.forEachIndexed { idx, item ->
                            DailyItemSaleCard(index = idx, item = item)
                        }
                    }
                }
            } else if (activeTab == "PRODUK_TERLARIS") {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "SEMUA" to "Semua Waktu",
                        "HARIAN" to "Hari Ini",
                        "BULANAN" to "Bulan Ini",
                        "TAHUNAN" to "Tahun Ini"
                    ).forEach { (periodKey, label) ->
                        FilterChip(
                            selected = bestSellerPeriod == periodKey,
                            onClick = { bestSellerPeriod = periodKey },
                            label = { Text(label) },
                            modifier = Modifier.testTag("best_seller_period_${periodKey.lowercase()}")
                        )
                    }
                }

                val totalUnitsSold = bestSellers.sumOf { it.totalQuantity }
                val totalBestRevenue = bestSellers.sumOf { it.totalRevenue }
                val topProduct = bestSellers.firstOrNull()

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SummaryMetricCard(
                        label = "Total Unit Terjual",
                        value = "$totalUnitsSold unit",
                        accentColor = ProfitGreen,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricCard(
                        label = "Produk Terjual",
                        value = "${bestSellers.size} varian",
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (topProduct != null) {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Produk Terlaris #1",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = topProduct.productName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "${topProduct.totalQuantity} unit terjual • Muncul di ${topProduct.transactionCount} transaksi",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = formatRupiah(topProduct.totalRevenue),
                                    style = MaterialTheme.typography.titleMedium.merge(MonoNumberStyle),
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = "Total omzet item",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Peringkat Penjualan Produk",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = formatRupiah(totalBestRevenue),
                        style = MaterialTheme.typography.labelLarge.merge(MonoNumberStyle),
                        color = ProfitGreen,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (bestSellers.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.AutoMirrored.Filled.TrendingUp,
                        title = "Belum Ada Data Item Terjual",
                        description = "Belum ada transaksi penjualan pada periode ini untuk diurutkan."
                    )
                } else {
                    val maxQty = bestSellers.maxOf { it.totalQuantity }.coerceAtLeast(1L)
                    bestSellers.forEachIndexed { index, stat ->
                        val ratio = (stat.totalQuantity.toFloat() / maxQty.toFloat()).coerceIn(0.05f, 1f)
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("best_seller_item_${index + 1}")
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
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
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = when (index) {
                                                0 -> MaterialTheme.colorScheme.primary
                                                1 -> MaterialTheme.colorScheme.secondary
                                                2 -> MaterialTheme.colorScheme.tertiary
                                                else -> MaterialTheme.colorScheme.surfaceVariant
                                            }
                                        ) {
                                            Text(
                                                text = "#${index + 1}",
                                                style = MaterialTheme.typography.labelLarge.merge(MonoNumberStyle),
                                                fontWeight = FontWeight.Bold,
                                                color = when (index) {
                                                    0 -> MaterialTheme.colorScheme.onPrimary
                                                    1 -> MaterialTheme.colorScheme.onSecondary
                                                    2 -> MaterialTheme.colorScheme.onTertiary
                                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                                },
                                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = stat.productName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "Terjual ${stat.totalQuantity} unit • ${stat.transactionCount} transaksi",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = formatRupiah(stat.totalRevenue),
                                            style = MaterialTheme.typography.titleSmall.merge(MonoNumberStyle),
                                            color = ProfitGreen,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Laba ${formatRupiah(stat.estimatedProfit)}",
                                            style = MaterialTheme.typography.labelSmall.merge(MonoNumberStyle),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    progress = { ratio },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp),
                                    color = if (index == 0) MaterialTheme.colorScheme.primary else ProfitGreen,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                )
                            }
                        }
                    }
                }
            } else if (activeTab == "SALDO") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SummaryMetricCard(
                        label = "Total Saldo Kas",
                        value = formatRupiah(totalCashSaldo),
                        accentColor = ProfitGreen,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricCard(
                        label = "Total Piutang",
                        value = formatRupiah(totalPiutang),
                        accentColor = WarningAmber,
                        modifier = Modifier.weight(1f)
                    )
                }
                SummaryMetricCard(
                    label = "Total Hutang",
                    value = formatRupiah(totalHutang),
                    accentColor = LossRed,
                    modifier = Modifier.fillMaxWidth()
                )

                Text("Rincian Saldo Cashbox", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                cashboxes.forEach { box ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(box.name, fontWeight = FontWeight.SemiBold)
                                Text(box.boxType, style = MaterialTheme.typography.labelSmall)
                            }
                            Text(formatRupiah(box.balance), style = MaterialTheme.typography.titleSmall.merge(MonoNumberStyle))
                        }
                    }
                }
            } else if (activeTab == "ARUS_KAS") {
                // Period filter chips
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "HARIAN" to "Harian",
                        "BULANAN" to "Bulanan",
                        "TAHUNAN" to "Tahunan",
                        "SEMUA" to "Semua"
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = cashFlowPeriod == key,
                            onClick = { cashFlowPeriod = key },
                            label = { Text(label) },
                            modifier = Modifier.testTag("cashflow_period_${key.lowercase()}")
                        )
                    }
                }

                ReportPeriodDateSelector(
                    period = cashFlowPeriod,
                    selectedMillis = cashFlowDateMillis,
                    onSelectedMillisChange = { cashFlowDateMillis = it },
                    subtitle = "${cashFlowSummary.rows.size} mutasi kas",
                    testTagPrefix = "cashflow_date"
                )

                // Cashbox filter chips
                if (cashboxes.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedCashboxId == "ALL",
                            onClick = { selectedCashboxId = "ALL" },
                            label = { Text("Semua Cashbox") },
                            modifier = Modifier.testTag("cashflow_box_all")
                        )
                        cashboxes.forEach { box ->
                            FilterChip(
                                selected = selectedCashboxId == box.id,
                                onClick = { selectedCashboxId = box.id },
                                label = { Text(box.name) },
                                modifier = Modifier.testTag("cashflow_box_${box.id}")
                            )
                        }
                    }
                }

                // Preview A4 & Print A4 buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { showCashFlowA4Preview = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("cashflow_preview_a4_button")
                    ) {
                        Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Preview A4")
                    }
                    Button(
                        onClick = {
                            CashFlowPdfHelper.printCashFlowA4Pdf(context, cashFlowSummary, store)
                                .onFailure { viewModel.showMessage(it.localizedMessage ?: "Gagal membuka dialog cetak A4") }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("cashflow_print_a4_button")
                    ) {
                        Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Print PDF A4")
                    }
                }

                // Accounting summary cards
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SummaryMetricCard(
                        label = "Total Debet (Masuk)",
                        value = formatRupiah(cashFlowSummary.totalDebit),
                        accentColor = ProfitGreen,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricCard(
                        label = "Total Kredit (Keluar)",
                        value = formatRupiah(cashFlowSummary.totalCredit),
                        accentColor = LossRed,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SummaryMetricCard(
                        label = "Saldo Awal",
                        value = formatRupiah(cashFlowSummary.openingBalance),
                        accentColor = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricCard(
                        label = "Saldo Akhir",
                        value = formatRupiah(cashFlowSummary.closingBalance),
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                }

                Text(
                    text = "Jurnal Arus Kas (Debet / Kredit)",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                if (cashFlowSummary.rows.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Filled.AccountBalance,
                        title = "Belum Ada Mutasi Arus Kas",
                        description = "Belum ada transaksi arus kas pada periode ${cashFlowSummary.periodLabel}."
                    )
                } else {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                            // Header Row
                            Row(
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.primary)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Tanggal", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.width(86.dp))
                                Text("Keterangan", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.width(175.dp))
                                Text("Debet", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(96.dp))
                                Text("Kredit", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(96.dp))
                                Text("Saldo", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(104.dp))
                            }

                            // Saldo Awal Row
                            Row(
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Awal", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.width(86.dp))
                                Text("Saldo Awal (${cashFlowSummary.cashboxFilterName})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(175.dp))
                                Text("-", style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle), textAlign = TextAlign.End, modifier = Modifier.width(96.dp))
                                Text("-", style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle), textAlign = TextAlign.End, modifier = Modifier.width(96.dp))
                                Text(formatRupiah(cashFlowSummary.openingBalance), style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle), fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(104.dp))
                            }
                            HorizontalDivider()

                            // Ledger Rows
                            cashFlowSummary.rows.forEachIndexed { idx, row ->
                                val bgColor = if (idx % 2 == 1) {
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                } else {
                                    MaterialTheme.colorScheme.surface
                                }
                                Row(
                                    modifier = Modifier
                                        .background(bgColor)
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.width(86.dp)) {
                                        Text(formatDateOnly(row.epochMillis), style = MaterialTheme.typography.labelSmall)
                                        Text(formatTimeOnly(row.epochMillis), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Column(modifier = Modifier.width(175.dp).padding(end = 8.dp)) {
                                        Text(row.description, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text("${row.cashboxName} • ${row.reference}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Text(
                                        text = if (row.debit > 0.0) formatRupiah(row.debit) else "-",
                                        style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle),
                                        color = if (row.debit > 0.0) ProfitGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.width(96.dp)
                                    )
                                    Text(
                                        text = if (row.credit > 0.0) formatRupiah(row.credit) else "-",
                                        style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle),
                                        color = if (row.credit > 0.0) LossRed else MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.width(96.dp)
                                    )
                                    Text(
                                        text = formatRupiah(row.runningBalance),
                                        style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle),
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier.width(104.dp)
                                    )
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            }

                            // Totals Footer Row
                            Row(
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f))
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("TOTAL", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.width(86.dp))
                                Text("Mutasi & Saldo Akhir", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, modifier = Modifier.width(175.dp))
                                Text(formatRupiah(cashFlowSummary.totalDebit), style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle), color = ProfitGreen, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(96.dp))
                                Text(formatRupiah(cashFlowSummary.totalCredit), style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle), color = LossRed, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(96.dp))
                                Text(formatRupiah(cashFlowSummary.closingBalance), style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(104.dp))
                            }
                        }
                    }
                }
            } else if (activeTab == "MUTASI_STOK") {
                // Period filter chips
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "HARIAN" to "Harian",
                        "BULANAN" to "Bulanan",
                        "TAHUNAN" to "Tahunan",
                        "SEMUA" to "Semua"
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = stockMutationPeriod == key,
                            onClick = { stockMutationPeriod = key },
                            label = { Text(label) },
                            modifier = Modifier.testTag("stock_mutation_period_${key.lowercase()}")
                        )
                    }
                }

                ReportPeriodDateSelector(
                    period = stockMutationPeriod,
                    selectedMillis = stockMutationDateMillis,
                    onSelectedMillisChange = { stockMutationDateMillis = it },
                    subtitle = "${stockMutationSummary.rows.size} mutasi • ${stockMutationSummary.productJournals.size} barang",
                    testTagPrefix = "stock_mutation_date"
                )

                // Product filter chips
                if (products.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedStockProductId == "ALL",
                            onClick = { selectedStockProductId = "ALL" },
                            label = { Text("Semua Produk") },
                            modifier = Modifier.testTag("stock_mutation_product_all")
                        )
                        products.forEach { prod ->
                            FilterChip(
                                selected = selectedStockProductId == prod.id,
                                onClick = { selectedStockProductId = prod.id },
                                label = { Text(prod.name) },
                                modifier = Modifier.testTag("stock_mutation_product_${prod.id}")
                            )
                        }
                    }
                }

                // Preview A4 & Print A4 buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { showStockMutationA4Preview = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("stock_mutation_preview_a4_button")
                    ) {
                        Icon(Icons.Filled.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Preview A4")
                    }
                    Button(
                        onClick = {
                            StockMutationPdfHelper.printStockMutationA4Pdf(
                                context = context,
                                summary = stockMutationSummary,
                                store = store,
                                viewMode = stockMutationViewMode
                            ).onFailure { viewModel.showMessage(it.localizedMessage ?: "Gagal membuka dialog cetak A4") }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("stock_mutation_print_a4_button")
                    ) {
                        Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Print PDF A4")
                    }
                }

                // Summary cards
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SummaryMetricCard(
                        label = "Stok Masuk (+)",
                        value = "+${stockMutationSummary.totalIn} unit",
                        accentColor = ProfitGreen,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricCard(
                        label = "Stok Keluar (-)",
                        value = "-${stockMutationSummary.totalOut} unit",
                        accentColor = LossRed,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SummaryMetricCard(
                        label = "Saldo Awal Periode",
                        value = "${stockMutationSummary.openingStock} unit",
                        accentColor = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricCard(
                        label = "Saldo Akhir Periode",
                        value = "${stockMutationSummary.totalCurrentStock} unit",
                        accentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                }

                // View mode chips: Jurnal Per Barang vs Rekap Ringkas
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "JURNAL" to "Jurnal Per Barang (${stockMutationSummary.productJournals.size})",
                        "REKAP_PRODUK" to "Rekap Ringkas (${stockMutationSummary.productSummaries.size})"
                    ).forEach { (modeKey, modeLabel) ->
                        FilterChip(
                            selected = stockMutationViewMode == modeKey,
                            onClick = { stockMutationViewMode = modeKey },
                            label = { Text(modeLabel) },
                            modifier = Modifier.testTag("stock_mutation_mode_${modeKey.lowercase()}")
                        )
                    }
                }

                if (stockMutationViewMode == "REKAP_PRODUK") {
                    if (stockMutationSummary.productSummaries.isEmpty()) {
                        EmptyStateCard(
                            icon = Icons.Filled.Inventory,
                            title = "Belum Ada Data Produk",
                            description = "Tambahkan produk atau catat transaksi untuk melihat rekap mutasi stok."
                        )
                    } else {
                        stockMutationSummary.productSummaries.forEachIndexed { idx, ps ->
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("stock_mutation_product_summary_${idx + 1}")
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = ps.productName,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = "${ps.movementCount} mutasi • Satuan: ${ps.unit}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer
                                        ) {
                                            Text(
                                                text = "Akhir: ${ps.closingStock} ${ps.unit}",
                                                style = MaterialTheme.typography.labelMedium.merge(MonoNumberStyle),
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Awal: ${ps.openingStock}",
                                            style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "Masuk: +${ps.totalIn}",
                                            style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle),
                                            color = ProfitGreen,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            text = "Keluar: -${ps.totalOut}",
                                            style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle),
                                            color = LossRed,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (stockMutationSummary.productJournals.isEmpty()) {
                    EmptyStateCard(
                        icon = Icons.Filled.Inventory,
                        title = "Belum Ada Mutasi Stok",
                        description = "Belum ada data stok atau transaksi pada periode ${stockMutationSummary.periodLabel}."
                    )
                } else {
                    Text(
                        text = "Jurnal Mutasi Stok Per Barang",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    stockMutationSummary.productJournals.forEachIndexed { jIdx, journal ->
                        Card(
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("stock_journal_card_${jIdx + 1}")
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                // Product Header Banner
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f))
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = journal.productName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Satuan: ${journal.unit} • ${journal.rows.size} mutasi",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surface
                                    ) {
                                        Text(
                                            text = "${journal.openingStock} → ${journal.closingStock}",
                                            style = MaterialTheme.typography.labelMedium.merge(MonoNumberStyle),
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }

                                // Scrollable Journal Ledger Table
                                Column(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                                    Row(
                                        modifier = Modifier
                                            .background(MaterialTheme.colorScheme.primary)
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Tanggal", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.width(86.dp))
                                        Text("Keterangan / No Nota", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.width(185.dp))
                                        Text("Masuk", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(68.dp))
                                        Text("Keluar", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(68.dp))
                                        Text("Saldo", color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(76.dp))
                                    }

                                    // Saldo Awal Row
                                    Row(
                                        modifier = Modifier
                                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Awal", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.width(86.dp))
                                        Text("Saldo Awal (${journal.unit})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(185.dp))
                                        Text("-", style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle), textAlign = TextAlign.End, modifier = Modifier.width(68.dp))
                                        Text("-", style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle), textAlign = TextAlign.End, modifier = Modifier.width(68.dp))
                                        Text("${journal.openingStock}", style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle), fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(76.dp))
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                                    if (journal.rows.isEmpty()) {
                                        Row(
                                            modifier = Modifier
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Tidak ada mutasi barang pada periode ${stockMutationSummary.periodLabel}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.width(483.dp)
                                            )
                                        }
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                    } else {
                                        journal.rows.forEachIndexed { idx, row ->
                                            val bgColor = if (idx % 2 == 1) {
                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.32f)
                                            } else {
                                                MaterialTheme.colorScheme.surface
                                            }
                                            Row(
                                                modifier = Modifier
                                                    .background(bgColor)
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column(modifier = Modifier.width(86.dp)) {
                                                    Text(formatDateOnly(row.epochMillis), style = MaterialTheme.typography.labelSmall)
                                                    Text(formatTimeOnly(row.epochMillis), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                Column(modifier = Modifier.width(185.dp).padding(end = 8.dp)) {
                                                    Text("${row.typeLabel} • ${row.invoiceNumber}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text("Kontak: ${row.contactName}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                                Text(
                                                    text = if (row.qtyIn > 0L) "+${row.qtyIn}" else "-",
                                                    style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle),
                                                    color = if (row.qtyIn > 0L) ProfitGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    textAlign = TextAlign.End,
                                                    modifier = Modifier.width(68.dp)
                                                )
                                                Text(
                                                    text = if (row.qtyOut > 0L) "-${row.qtyOut}" else "-",
                                                    style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle),
                                                    color = if (row.qtyOut > 0L) LossRed else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    textAlign = TextAlign.End,
                                                    modifier = Modifier.width(68.dp)
                                                )
                                                Text(
                                                    text = "${row.runningStock}",
                                                    style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle),
                                                    fontWeight = FontWeight.SemiBold,
                                                    textAlign = TextAlign.End,
                                                    modifier = Modifier.width(76.dp)
                                                )
                                            }
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                        }
                                    }

                                    // Saldo Akhir Row
                                    Row(
                                        modifier = Modifier
                                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.58f))
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Akhir", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, modifier = Modifier.width(86.dp))
                                        Text("Saldo Akhir (${journal.unit})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, modifier = Modifier.width(185.dp))
                                        Text("+${journal.totalIn}", style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle), color = ProfitGreen, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(68.dp))
                                        Text("-${journal.totalOut}", style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle), color = LossRed, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(68.dp))
                                        Text("${journal.closingStock}", style = MaterialTheme.typography.bodySmall.merge(MonoNumberStyle), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.width(76.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SummaryMetricCard(
                        label = "Omzet Penjualan",
                        value = formatRupiah(totalSales),
                        accentColor = ProfitGreen,
                        modifier = Modifier.weight(1f)
                    )
                    SummaryMetricCard(
                        label = "Total Pengeluaran",
                        value = formatRupiah(totalExpenses + totalPurchase),
                        accentColor = LossRed,
                        modifier = Modifier.weight(1f)
                    )
                }

                SummaryMetricCard(
                    label = "Arus Bersih Periode Ini",
                    value = formatRupiah(netProfitEstimate),
                    accentColor = if (netProfitEstimate >= 0) ProfitGreen else LossRed,
                    modifier = Modifier.fillMaxWidth()
                )

                // Custom Compose Canvas Bar Chart
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Grafik Ringkas Keuangan", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(12.dp))
                        val bars = listOf(
                            "Jual" to totalSales,
                            "Lain+" to totalOtherIncome,
                            "Beli" to totalPurchase,
                            "Biaya" to totalExpenses
                        )
                        val maxVal = (bars.maxOfOrNull { it.second } ?: 1.0).coerceAtLeast(1.0)
                        val colors = listOf(ProfitGreen, MaterialTheme.colorScheme.tertiary, WarningAmber, LossRed)
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(130.dp)
                        ) {
                            val barWidth = size.width / (bars.size * 2f)
                            bars.forEachIndexed { idx, (_, value) ->
                                val ratio = (value / maxVal).toFloat().coerceIn(0f, 1f)
                                val barHeight = (size.height - 16f) * ratio
                                val x = barWidth * (idx * 2f + 0.5f)
                                val y = size.height - barHeight
                                drawRoundRect(
                                    color = colors[idx],
                                    topLeft = Offset(x, y),
                                    size = Size(barWidth, barHeight.coerceAtLeast(6f)),
                                    cornerRadius = CornerRadius(12f, 12f)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                            bars.forEach { (label, valAmt) ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(label, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                                    Text(formatRupiah(valAmt), style = MaterialTheme.typography.labelSmall.merge(MonoNumberStyle))
                                }
                            }
                        }
                    }
                }

                // Detailed Breakdown
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Detail Performa", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        ReportRow("Penjualan (${filteredProd.count { it.txType == "PENJUALAN" }} trx)", formatRupiah(totalSales))
                        ReportRow("Retur Penjualan", formatRupiah(totalSalesReturn))
                        ReportRow("Pembelian Stok", formatRupiah(totalPurchase))
                        ReportRow("Pemasukan Lain-lain", formatRupiah(totalOtherIncome))
                        ReportRow("Pengeluaran Umum & Kirim", formatRupiah(totalExpenses))
                    }
                }

                if (activeTab == "HARIAN" && todaySalesSummary.sales.isNotEmpty()) {
                    Text(
                        text = "Penjualan Hari Ini Per Nota (${todaySalesSummary.sales.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    todaySalesSummary.sales.forEach { tx ->
                        val itemQty = tx.items.sumOf { it.quantity }
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { previewTx = tx },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = tx.invoiceNumber,
                                        style = MaterialTheme.typography.titleSmall.merge(MonoNumberStyle),
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${formatTimeOnly(tx.epochMillis)} • ${tx.contactName.ifBlank { "Umum" }} • $itemQty item",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = formatRupiah(tx.totalAmount),
                                    style = MaterialTheme.typography.titleSmall.merge(MonoNumberStyle),
                                    color = ProfitGreen,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }

                    Text(
                        text = "Penjualan Hari Ini Per Item (${todaySalesSummary.itemSales.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    todaySalesSummary.itemSales.forEachIndexed { idx, item ->
                        DailyItemSaleCard(index = idx, item = item)
                    }
                }
            }

            if (activeTab == "PENJUALAN_HARIAN") {
                OutlinedButton(
                    onClick = {
                        DailySalesPdfHelper.shareDailySalesA4Pdf(context, dailySalesSummary, store)
                            .onFailure { viewModel.showMessage(it.localizedMessage ?: "Gagal membagikan PDF A4") }
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("daily_sales_share_a4_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Bagikan File PDF A4")
                }
            } else if (activeTab == "ARUS_KAS") {
                OutlinedButton(
                    onClick = {
                        CashFlowPdfHelper.shareCashFlowA4Pdf(context, cashFlowSummary, store)
                            .onFailure { viewModel.showMessage(it.localizedMessage ?: "Gagal membagikan PDF A4") }
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("cashflow_share_a4_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Bagikan File PDF A4")
                }
                Button(
                    onClick = {
                        val csv = CashFlowPdfHelper.buildCashFlowCsv(cashFlowSummary, store)
                        ReceiptSharePrinterHelper.shareCacheFile(
                            context = context,
                            subFolder = "reports",
                            fileName = "laporan_arus_kas_${cashFlowPeriod.lowercase()}.csv",
                            mimeType = "text/csv",
                            content = csv,
                            chooserTitle = "Ekspor Laporan Arus Kas (CSV)"
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("cashflow_export_csv_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.CloudUpload, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Ekspor Arus Kas (CSV)")
                }
            } else if (activeTab == "MUTASI_STOK") {
                val isSummaryMode = stockMutationViewMode == "REKAP_PRODUK"
                OutlinedButton(
                    onClick = {
                        StockMutationPdfHelper.shareStockMutationA4Pdf(
                            context = context,
                            summary = stockMutationSummary,
                            store = store,
                            viewMode = stockMutationViewMode
                        ).onFailure { viewModel.showMessage(it.localizedMessage ?: "Gagal membagikan PDF A4") }
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("stock_mutation_share_a4_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isSummaryMode) "Bagikan PDF Rekap Ringkas A4" else "Bagikan PDF Jurnal A4")
                }
                Button(
                    onClick = {
                        val csv = StockMutationPdfHelper.buildStockMutationCsv(
                            summary = stockMutationSummary,
                            store = store,
                            viewMode = stockMutationViewMode
                        )
                        val filePrefix = if (isSummaryMode) "rekap_mutasi_stok" else "jurnal_mutasi_stok"
                        ReceiptSharePrinterHelper.shareCacheFile(
                            context = context,
                            subFolder = "reports",
                            fileName = "${filePrefix}_${stockMutationPeriod.lowercase()}.csv",
                            mimeType = "text/csv",
                            content = csv,
                            chooserTitle = if (isSummaryMode) "Ekspor Rekap Mutasi Stok (CSV)" else "Ekspor Jurnal Mutasi Stok (CSV)"
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("stock_mutation_export_csv_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.CloudUpload, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isSummaryMode) "Ekspor Rekap Ringkas (CSV)" else "Ekspor Jurnal Mutasi Stok (CSV)")
                }
            } else {
                Button(
                    onClick = {
                        val csv = if (activeTab == "PRODUK_TERLARIS") {
                            buildString {
                                appendLine("LAPORAN PRODUK TERLARIS ($bestSellerPeriod) - ${store.storeName}")
                                appendLine("Peringkat,Nama Produk,Frekuensi Transaksi,Total Terjual,Total Omzet,Estimasi Laba")
                                bestSellers.forEachIndexed { idx, stat ->
                                    appendLine("${idx + 1},\"${stat.productName.replace("\"", "\"\"")}\",${stat.transactionCount},${stat.totalQuantity},${stat.totalRevenue.toLong()},${stat.estimatedProfit.toLong()}")
                                }
                            }
                        } else {
                            buildString {
                                appendLine("LAPORAN KASIRKU ($activeTab) - ${store.storeName}")
                                appendLine("Penjualan,${totalSales.toLong()}")
                                appendLine("Pengeluaran,${totalExpenses.toLong()}")
                                appendLine("Saldo Kas,${totalCashSaldo.toLong()}")
                            }
                        }
                        ReceiptSharePrinterHelper.shareCacheFile(
                            context = context,
                            subFolder = "reports",
                            fileName = "upload_laporan_${activeTab.lowercase()}.csv",
                            mimeType = "text/csv",
                            content = csv,
                            chooserTitle = "Upload Laporan ke Cloud / Email"
                        )
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Filled.CloudUpload, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Upload / Ekspor Laporan (CSV)")
                }
            }
        }
    }
}

@Composable
private fun DailySalesA4PreviewDialog(
    summary: DailySalesSummary,
    store: StoreProfile,
    onDismiss: () -> Unit,
    onPrintA4: () -> Unit,
    onSharePdfA4: () -> Unit
) {
    val pageBitmaps = remember(summary, store) {
        DailySalesPdfHelper.renderDailySalesA4PreviewBitmaps(summary, store, scale = 1.5f)
    }
    A4PdfPreviewDialog(
        title = "Preview PDF A4",
        pageBitmaps = pageBitmaps,
        shareTestTag = "a4_preview_share_button",
        printTestTag = "a4_preview_print_button",
        onDismiss = onDismiss,
        onPrintA4 = onPrintA4,
        onSharePdfA4 = onSharePdfA4
    )
}

@Composable
private fun CashFlowA4PreviewDialog(
    summary: CashFlowReportSummary,
    store: StoreProfile,
    onDismiss: () -> Unit,
    onPrintA4: () -> Unit,
    onSharePdfA4: () -> Unit
) {
    val pageBitmaps = remember(summary, store) {
        CashFlowPdfHelper.renderCashFlowA4PreviewBitmaps(summary, store, scale = 1.5f)
    }
    A4PdfPreviewDialog(
        title = "Preview Arus Kas A4",
        pageBitmaps = pageBitmaps,
        shareTestTag = "cashflow_a4_preview_share_button",
        printTestTag = "cashflow_a4_preview_print_button",
        onDismiss = onDismiss,
        onPrintA4 = onPrintA4,
        onSharePdfA4 = onSharePdfA4
    )
}

@Composable
private fun StockMutationA4PreviewDialog(
    summary: StockMutationReportSummary,
    store: StoreProfile,
    viewMode: String,
    onDismiss: () -> Unit,
    onPrintA4: () -> Unit,
    onSharePdfA4: () -> Unit
) {
    val pageBitmaps = remember(summary, store, viewMode) {
        StockMutationPdfHelper.renderStockMutationA4PreviewBitmaps(
            summary = summary,
            store = store,
            scale = 1.5f,
            viewMode = viewMode
        )
    }
    A4PdfPreviewDialog(
        title = if (viewMode == "REKAP_PRODUK") "Preview Rekap Mutasi Stok A4" else "Preview Jurnal Mutasi Stok A4",
        pageBitmaps = pageBitmaps,
        shareTestTag = "stock_mutation_a4_preview_share_button",
        printTestTag = "stock_mutation_a4_preview_print_button",
        onDismiss = onDismiss,
        onPrintA4 = onPrintA4,
        onSharePdfA4 = onSharePdfA4
    )
}

@Composable
private fun A4PdfPreviewDialog(
    title: String,
    pageBitmaps: List<android.graphics.Bitmap>,
    shareTestTag: String,
    printTestTag: String,
    onDismiss: () -> Unit,
    onPrintA4: () -> Unit,
    onSharePdfA4: () -> Unit
) {
    DisposableEffect(pageBitmaps) {
        onDispose {
            pageBitmaps.forEach { bmp ->
                if (!bmp.isRecycled) bmp.recycle()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.background),
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
                .heightIn(max = 760.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Kertas A4 (210 × 297 mm) • ${pageBitmaps.size} Halaman",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Tutup Preview")
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pageBitmaps.forEachIndexed { idx, bmp ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.White,
                            shadowElevation = 4.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(
                                    DailySalesPdfHelper.A4_WIDTH_PT.toFloat() /
                                        DailySalesPdfHelper.A4_HEIGHT_PT.toFloat()
                                )
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Halaman A4 ${idx + 1}",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onSharePdfA4,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag(shareTestTag)
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Bagikan PDF")
                    }
                    Button(
                        onClick = onPrintA4,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag(printTestTag)
                    ) {
                        Icon(Icons.Filled.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Print A4")
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyItemSaleCard(index: Int, item: BestSellingProductStat) {
    val avgUnitPrice = if (item.totalQuantity > 0L) item.totalRevenue / item.totalQuantity else 0.0
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("daily_item_sale_${index + 1}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = "#${index + 1}",
                        style = MaterialTheme.typography.labelLarge.merge(MonoNumberStyle),
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.productName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Terjual ${item.totalQuantity} unit • ${item.transactionCount} nota • @ ${formatRupiah(avgUnitPrice)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = formatRupiah(item.totalRevenue),
                    style = MaterialTheme.typography.titleSmall.merge(MonoNumberStyle),
                    color = ProfitGreen,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Laba ${formatRupiah(item.estimatedProfit)}",
                    style = MaterialTheme.typography.labelSmall.merge(MonoNumberStyle),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ReportRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium.merge(MonoNumberStyle), fontWeight = FontWeight.SemiBold)
    }
}
