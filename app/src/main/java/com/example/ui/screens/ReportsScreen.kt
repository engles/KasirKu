package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.StoreProfile
import com.example.ui.components.KasirTopBar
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
    val prodTxState by viewModel.productTransactionsState.collectAsStateWithLifecycle()
    val finTxState by viewModel.financialTransactionsState.collectAsStateWithLifecycle()
    val cashboxesState by viewModel.cashboxesState.collectAsStateWithLifecycle()
    val debtsState by viewModel.debtsState.collectAsStateWithLifecycle()

    val store = (storeState as? UiState.Success)?.data ?: StoreProfile()
    val prodTxs = (prodTxState as? UiState.Success)?.data.orEmpty()
    val finTxs = (finTxState as? UiState.Success)?.data.orEmpty()
    val cashboxes = (cashboxesState as? UiState.Success)?.data.orEmpty()
    val debts = (debtsState as? UiState.Success)?.data.orEmpty()

    var activeTab by remember(initialTab) { mutableStateOf(initialTab) }
    val nowCal = remember { Calendar.getInstance() }
    val curYear = nowCal.get(Calendar.YEAR)
    val curMonth = nowCal.get(Calendar.MONTH)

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

    Scaffold(
        topBar = {
            KasirTopBar(
                title = "Laporan Umum",
                subtitle = "Harian, Bulanan, Tahunan & Saldo",
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = {
                            val csv = buildString {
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
                    "HARIAN" to "Laporan Harian",
                    "BULANAN" to "Laporan Bulanan",
                    "TAHUNAN" to "Laporan Tahunan",
                    "SALDO" to "Laporan Saldo"
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = activeTab == key,
                        onClick = { activeTab = key },
                        label = { Text(label) }
                    )
                }
            }

            if (activeTab == "SALDO") {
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
            }

            Button(
                onClick = {
                    val csv = buildString {
                        appendLine("LAPORAN KASIRKU ($activeTab) - ${store.storeName}")
                        appendLine("Penjualan,${totalSales.toLong()}")
                        appendLine("Pengeluaran,${totalExpenses.toLong()}")
                        appendLine("Saldo Kas,${totalCashSaldo.toLong()}")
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

@Composable
private fun ReportRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium.merge(MonoNumberStyle), fontWeight = FontWeight.SemiBold)
    }
}
