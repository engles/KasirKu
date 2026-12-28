package com.example.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.util.Log
import androidx.core.content.FileProvider
import com.example.data.model.Product
import com.example.data.model.ProductTransaction
import com.example.data.model.StoreProfile
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class StockMutationRow(
    val index: Int,
    val epochMillis: Long,
    val invoiceNumber: String,
    val txType: String,
    val typeLabel: String,
    val productId: String,
    val productName: String,
    val unit: String,
    val qtyIn: Long,
    val qtyOut: Long,
    val netDelta: Long,
    val runningStock: Long,
    val contactName: String,
    val operatorName: String
)

data class ProductStockMutationSummary(
    val productId: String,
    val productName: String,
    val unit: String,
    val openingStock: Long,
    val totalIn: Long,
    val totalOut: Long,
    val netDelta: Long,
    val currentStock: Long,
    val movementCount: Int,
    val closingStock: Long = currentStock
)

data class ProductStockJournal(
    val productId: String,
    val productName: String,
    val unit: String,
    val openingStock: Long,
    val totalIn: Long,
    val totalOut: Long,
    val netDelta: Long,
    val closingStock: Long,
    val rows: List<StockMutationRow>
)

data class StockMutationReportSummary(
    val period: String,
    val periodLabel: String,
    val productFilterId: String,
    val productFilterName: String,
    val generatedAtMillis: Long,
    val openingStock: Long,
    val totalIn: Long,
    val totalOut: Long,
    val netChange: Long,
    val totalCurrentStock: Long,
    val rows: List<StockMutationRow>,
    val productSummaries: List<ProductStockMutationSummary>,
    val productJournals: List<ProductStockJournal> = emptyList(),
    val selectedMillis: Long = generatedAtMillis
)

object StockMutationPdfHelper {
    const val A4_WIDTH_PT = 595
    const val A4_HEIGHT_PT = 842
    private const val MARGIN = 36f
    private const val TABLE_HEADER_H = 24f
    private const val FIRST_PAGE_TABLE_TOP = 195f
    private const val NEXT_PAGE_TABLE_TOP = 54f
    private const val PAGE_BODY_BOTTOM_NORMAL = 790f
    private const val PAGE_BODY_BOTTOM_LAST_RESERVE = 46f

    private const val JOURNAL_HEADER_H = 19f
    private const val JOURNAL_OPENING_H = 18f
    private const val JOURNAL_ROW_H = 21f
    private const val JOURNAL_EMPTY_H = 18f
    private const val JOURNAL_CLOSING_H = 19f
    private const val JOURNAL_GAP_H = 7f
    private const val SUMMARY_FIRST_PAGE_ROWS = 22
    private const val SUMMARY_NEXT_PAGE_ROWS = 32
    private const val SUMMARY_ROW_H = 22f

    internal sealed class JournalPdfLine(val height: Float) {
        data class ProductHeader(val journal: ProductStockJournal) : JournalPdfLine(JOURNAL_HEADER_H)
        data class OpeningRow(val journal: ProductStockJournal) : JournalPdfLine(JOURNAL_OPENING_H)
        data class MutationRow(val row: StockMutationRow) : JournalPdfLine(JOURNAL_ROW_H)
        data class EmptyMutationRow(val periodLabel: String) : JournalPdfLine(JOURNAL_EMPTY_H)
        data class ClosingRow(val journal: ProductStockJournal) : JournalPdfLine(JOURNAL_CLOSING_H)
        data object ProductGap : JournalPdfLine(JOURNAL_GAP_H)
    }

    fun txTypeLabel(tx: ProductTransaction): String = when (tx.txType) {
        "PENJUALAN" -> "Penjualan"
        "PEMBELIAN" -> "Pembelian"
        "RETUR_PEMBELIAN" -> "Retur Beli"
        "RETUR_PENJUALAN" -> if (SalesReturnHelper.isGoodsReturn(tx)) "Retur Jual (Barang)" else "Retur Jual (Uang)"
        else -> tx.txType
    }

    fun summarizeStockMutations(
        transactions: List<ProductTransaction>,
        products: List<Product>,
        period: String = "BULANAN",
        productId: String = "ALL",
        nowMillis: Long = System.currentTimeMillis(),
        generatedAtMillis: Long = nowMillis
    ): StockMutationReportSummary {
        val targetCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val targetYear = targetCal.get(Calendar.YEAR)
        val targetMonth = targetCal.get(Calendar.MONTH)
        val periodEnd = endOfPeriodMillis(period, nowMillis)

        val productById = products.associateBy { it.id }
        val selectedProduct = if (productId == "ALL") null else productById[productId]
        val filterName = selectedProduct?.name ?: "Semua Produk"

        val periodLabel = when (period) {
            "HARIAN" -> "Harian (${formatDateOnly(nowMillis)})"
            "BULANAN" -> "Bulanan (${formatMonthYear(nowMillis)})"
            "TAHUNAN" -> "Tahunan ($targetYear)"
            else -> "Semua Periode"
        }

        val matchingTxs = transactions
            .filter { tx ->
                when (period) {
                    "HARIAN" -> isSameDay(tx.epochMillis, targetCal)
                    "BULANAN" -> isSameMonth(tx.epochMillis, targetYear, targetMonth)
                    "TAHUNAN" -> isSameYear(tx.epochMillis, targetYear)
                    else -> true
                }
            }
            .sortedBy { it.epochMillis }

        data class RawLine(
            val tx: ProductTransaction,
            val key: String,
            val productId: String,
            val productName: String,
            val unit: String,
            val qtyIn: Long,
            val qtyOut: Long,
            val delta: Long
        )

        val rawLines = mutableListOf<RawLine>()
        val netPeriodDeltaByKey = mutableMapOf<String, Long>()
        val netAfterDeltaByKey = mutableMapOf<String, Long>()
        val inByKey = mutableMapOf<String, Long>()
        val outByKey = mutableMapOf<String, Long>()
        val countByKey = mutableMapOf<String, Int>()
        val metaByKey = linkedMapOf<String, Triple<String, String, String>>() // id, name, unit

        products.forEach { p ->
            metaByKey[p.id] = Triple(p.id, p.name, p.unit.ifBlank { "Pcs" })
        }

        // Compute deltas after selected period end so historical dates show accurate opening/closing stock
        if (periodEnd != null) {
            transactions.forEach { tx ->
                if (tx.epochMillis <= periodEnd) return@forEach
                tx.items.forEach { line ->
                    if (productId != "ALL" && line.productId != productId) return@forEach
                    val lineKey = line.productId.ifBlank { line.productName.trim().lowercase(Locale.getDefault()) }
                    val prod = productById[line.productId]
                    val prodName = prod?.name ?: line.productName
                    val unit = prod?.unit?.ifBlank { "Pcs" } ?: "Pcs"
                    metaByKey.putIfAbsent(lineKey, Triple(line.productId, prodName, unit))
                    val delta = SalesReturnHelper.stockDeltaForLine(tx, line.quantity)
                    netAfterDeltaByKey[lineKey] = (netAfterDeltaByKey[lineKey] ?: 0L) + delta
                }
            }
        }

        matchingTxs.forEach { tx ->
            tx.items.forEach { line ->
                val lineKey = line.productId.ifBlank { line.productName.trim().lowercase(Locale.getDefault()) }
                if (productId != "ALL" && line.productId != productId) return@forEach

                val delta = SalesReturnHelper.stockDeltaForLine(tx, line.quantity)
                val qtyIn = if (delta > 0L) delta else 0L
                val qtyOut = if (delta < 0L) -delta else 0L
                val prod = productById[line.productId]
                val prodName = prod?.name ?: line.productName
                val unit = prod?.unit?.ifBlank { "Pcs" } ?: "Pcs"

                metaByKey.putIfAbsent(lineKey, Triple(line.productId, prodName, unit))
                netPeriodDeltaByKey[lineKey] = (netPeriodDeltaByKey[lineKey] ?: 0L) + delta
                inByKey[lineKey] = (inByKey[lineKey] ?: 0L) + qtyIn
                outByKey[lineKey] = (outByKey[lineKey] ?: 0L) + qtyOut
                countByKey[lineKey] = (countByKey[lineKey] ?: 0) + 1

                rawLines.add(
                    RawLine(
                        tx = tx,
                        key = lineKey,
                        productId = line.productId,
                        productName = prodName,
                        unit = unit,
                        qtyIn = qtyIn,
                        qtyOut = qtyOut,
                        delta = delta
                    )
                )
            }
        }

        val closingStockByKey = mutableMapOf<String, Long>()
        val openingStockByKey = mutableMapOf<String, Long>()
        metaByKey.forEach { (key, triple) ->
            val live = productById[triple.first]?.stock ?: 0L
            val netAfter = netAfterDeltaByKey[key] ?: 0L
            val closing = (live - netAfter).coerceAtLeast(0L)
            val netPeriod = netPeriodDeltaByKey[key] ?: 0L
            closingStockByKey[key] = closing
            openingStockByKey[key] = (closing - netPeriod).coerceAtLeast(0L)
        }

        val runningByKey = openingStockByKey.toMutableMap()
        val rowsByKey = mutableMapOf<String, MutableList<StockMutationRow>>()
        val rows = rawLines.mapIndexed { idx, raw ->
            val nextRunning = (runningByKey[raw.key] ?: 0L) + raw.delta
            runningByKey[raw.key] = nextRunning
            val row = StockMutationRow(
                index = idx + 1,
                epochMillis = raw.tx.epochMillis,
                invoiceNumber = raw.tx.invoiceNumber.ifBlank { raw.tx.txType },
                txType = raw.tx.txType,
                typeLabel = txTypeLabel(raw.tx),
                productId = raw.productId,
                productName = raw.productName,
                unit = raw.unit,
                qtyIn = raw.qtyIn,
                qtyOut = raw.qtyOut,
                netDelta = raw.delta,
                runningStock = nextRunning,
                contactName = raw.tx.contactName.ifBlank { "Umum" },
                operatorName = raw.tx.operatorName.ifBlank { "Owner" }
            )
            rowsByKey.getOrPut(raw.key) { mutableListOf() }.add(row)
            row
        }

        val productSummaries = metaByKey.entries
            .mapNotNull { (key, triple) ->
                val totalIn = inByKey[key] ?: 0L
                val totalOut = outByKey[key] ?: 0L
                val movCount = countByKey[key] ?: 0
                val closing = closingStockByKey[key] ?: 0L
                val opening = openingStockByKey[key] ?: 0L
                if (productId != "ALL" && triple.first != productId) return@mapNotNull null
                if (productId == "ALL" && movCount == 0 && opening == 0L && closing == 0L) return@mapNotNull null
                ProductStockMutationSummary(
                    productId = triple.first,
                    productName = triple.second,
                    unit = triple.third,
                    openingStock = opening,
                    totalIn = totalIn,
                    totalOut = totalOut,
                    netDelta = netPeriodDeltaByKey[key] ?: 0L,
                    currentStock = closing,
                    movementCount = movCount,
                    closingStock = closing
                )
            }
            .sortedWith(
                compareByDescending<ProductStockMutationSummary> { it.totalIn + it.totalOut }
                    .thenByDescending { it.closingStock }
                    .thenBy { it.productName.lowercase(Locale.getDefault()) }
            )

        val productJournals = productSummaries.map { ps ->
            val key = ps.productId.ifBlank { ps.productName.trim().lowercase(Locale.getDefault()) }
            val journalRows = rowsByKey[key].orEmpty().mapIndexed { idx, row ->
                row.copy(index = idx + 1)
            }
            ProductStockJournal(
                productId = ps.productId,
                productName = ps.productName,
                unit = ps.unit,
                openingStock = ps.openingStock,
                totalIn = ps.totalIn,
                totalOut = ps.totalOut,
                netDelta = ps.netDelta,
                closingStock = ps.closingStock,
                rows = journalRows
            )
        }

        val totalIn = rows.sumOf { it.qtyIn }
        val totalOut = rows.sumOf { it.qtyOut }
        val netChange = totalIn - totalOut
        val totalAfterDelta = netAfterDeltaByKey.values.sum()
        val liveTotalStock = if (selectedProduct != null) {
            selectedProduct.stock
        } else {
            products.sumOf { it.stock }
        }
        val totalClosingStock = (liveTotalStock - totalAfterDelta).coerceAtLeast(0L)
        val openingStock = (totalClosingStock - netChange).coerceAtLeast(0L)

        return StockMutationReportSummary(
            period = period,
            periodLabel = periodLabel,
            productFilterId = productId,
            productFilterName = filterName,
            generatedAtMillis = generatedAtMillis,
            openingStock = openingStock,
            totalIn = totalIn,
            totalOut = totalOut,
            netChange = netChange,
            totalCurrentStock = totalClosingStock,
            rows = rows,
            productSummaries = productSummaries,
            productJournals = productJournals,
            selectedMillis = nowMillis
        )
    }

    internal fun buildJournalPdfLines(summary: StockMutationReportSummary): List<JournalPdfLine> {
        val journals = summary.productJournals
        if (journals.isEmpty()) return emptyList()

        val lines = mutableListOf<JournalPdfLine>()
        journals.forEachIndexed { idx, journal ->
            if (idx > 0) {
                lines.add(JournalPdfLine.ProductGap)
            }
            lines.add(JournalPdfLine.ProductHeader(journal))
            lines.add(JournalPdfLine.OpeningRow(journal))
            if (journal.rows.isEmpty()) {
                lines.add(JournalPdfLine.EmptyMutationRow(summary.periodLabel))
            } else {
                journal.rows.forEach { row ->
                    lines.add(JournalPdfLine.MutationRow(row))
                }
            }
            lines.add(JournalPdfLine.ClosingRow(journal))
        }
        return lines
    }

    internal fun paginateJournalLines(lines: List<JournalPdfLine>): List<List<JournalPdfLine>> {
        if (lines.isEmpty()) return listOf(emptyList())

        val pages = mutableListOf<List<JournalPdfLine>>()
        var current = mutableListOf<JournalPdfLine>()
        var y = FIRST_PAGE_TABLE_TOP + TABLE_HEADER_H
        var isFirstPage = true

        fun flushPage() {
            while (current.isNotEmpty() && current.last() is JournalPdfLine.ProductGap) {
                current.removeAt(current.lastIndex)
            }
            if (current.isNotEmpty()) {
                pages.add(current)
            }
            current = mutableListOf()
            isFirstPage = false
            y = NEXT_PAGE_TABLE_TOP + TABLE_HEADER_H
        }

        lines.forEachIndexed { idx, line ->
            if (current.isEmpty() && line is JournalPdfLine.ProductGap) return@forEachIndexed

            val maxBottom = if (idx == lines.lastIndex) {
                PAGE_BODY_BOTTOM_NORMAL - PAGE_BODY_BOTTOM_LAST_RESERVE
            } else {
                PAGE_BODY_BOTTOM_NORMAL
            }

            // Avoid orphaning a ProductHeader without its Saldo Awal row
            val requiredHeight = if (line is JournalPdfLine.ProductHeader && idx + 1 < lines.size) {
                line.height + lines[idx + 1].height
            } else {
                line.height
            }

            if (current.isNotEmpty() && y + requiredHeight > maxBottom) {
                flushPage()
                if (line is JournalPdfLine.ProductGap) return@forEachIndexed
            }

            current.add(line)
            y += line.height
        }

        if (current.isNotEmpty()) {
            flushPage()
        }

        // Check if the grand total footer fits cleanly on the last page
        if (pages.isNotEmpty() && pages.size == 1 && isFirstPage) {
            return pages
        }
        return if (pages.isEmpty()) listOf(emptyList()) else pages
    }

    internal fun paginateSummaryRows(
        rows: List<ProductStockMutationSummary>
    ): List<List<ProductStockMutationSummary>> {
        if (rows.isEmpty()) return listOf(emptyList())
        val pages = mutableListOf<List<ProductStockMutationSummary>>()
        pages.add(rows.take(SUMMARY_FIRST_PAGE_ROWS))
        var offset = SUMMARY_FIRST_PAGE_ROWS
        while (offset < rows.size) {
            val end = (offset + SUMMARY_NEXT_PAGE_ROWS).coerceAtMost(rows.size)
            pages.add(rows.subList(offset, end))
            offset = end
        }
        return pages
    }

    fun renderStockMutationA4PreviewBitmaps(
        summary: StockMutationReportSummary,
        store: StoreProfile,
        scale: Float = 1.5f,
        viewMode: String = "JURNAL"
    ): List<Bitmap> {
        val bmpW = (A4_WIDTH_PT * scale).roundToInt()
        val bmpH = (A4_HEIGHT_PT * scale).roundToInt()

        if (viewMode == "REKAP_PRODUK") {
            val pages = paginateSummaryRows(summary.productSummaries)
            val totalPages = pages.size
            var runningStart = 1
            return pages.mapIndexed { idx, pageRows ->
                val startNum = runningStart
                runningStart += pageRows.size
                val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                canvas.scale(scale, scale)
                drawSummaryPageToCanvas(
                    canvas = canvas,
                    pageIndex = idx,
                    totalPages = totalPages,
                    startIndex = startNum,
                    pageRows = pageRows,
                    summary = summary,
                    store = store
                )
                bitmap
            }
        }

        val pages = paginateJournalLines(buildJournalPdfLines(summary))
        val totalPages = pages.size

        return pages.mapIndexed { idx, pageLines ->
            val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            drawMutationPageToCanvas(
                canvas = canvas,
                pageIndex = idx,
                totalPages = totalPages,
                pageLines = pageLines,
                summary = summary,
                store = store
            )
            bitmap
        }
    }

    fun generateStockMutationA4PdfFile(
        context: Context,
        summary: StockMutationReportSummary,
        store: StoreProfile,
        viewMode: String = "JURNAL"
    ): File {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val dateSlug = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(summary.selectedMillis))
        val prefix = if (viewMode == "REKAP_PRODUK") "rekap_mutasi_stok" else "jurnal_mutasi_stok"
        val outFile = File(dir, "${prefix}_${summary.period.lowercase()}_${dateSlug}_${System.currentTimeMillis()}.pdf")

        val pdfDocument = PdfDocument()
        try {
            writePagesToPdfDocument(pdfDocument, summary, store, viewMode)
            FileOutputStream(outFile).use { out ->
                pdfDocument.writeTo(out)
            }
        } finally {
            pdfDocument.close()
        }
        return outFile
    }

    private fun writePagesToPdfDocument(
        pdfDocument: PdfDocument,
        summary: StockMutationReportSummary,
        store: StoreProfile,
        viewMode: String = "JURNAL"
    ) {
        if (viewMode == "REKAP_PRODUK") {
            val pages = paginateSummaryRows(summary.productSummaries)
            val totalPages = pages.size
            var runningStart = 1
            pages.forEachIndexed { idx, pageRows ->
                val startNum = runningStart
                runningStart += pageRows.size
                val pageInfo = PdfDocument.PageInfo.Builder(
                    A4_WIDTH_PT,
                    A4_HEIGHT_PT,
                    idx + 1
                ).create()
                val page = pdfDocument.startPage(pageInfo)
                drawSummaryPageToCanvas(
                    canvas = page.canvas,
                    pageIndex = idx,
                    totalPages = totalPages,
                    startIndex = startNum,
                    pageRows = pageRows,
                    summary = summary,
                    store = store
                )
                pdfDocument.finishPage(page)
            }
            return
        }

        val pages = paginateJournalLines(buildJournalPdfLines(summary))
        val totalPages = pages.size
        pages.forEachIndexed { idx, pageLines ->
            val pageInfo = PdfDocument.PageInfo.Builder(
                A4_WIDTH_PT,
                A4_HEIGHT_PT,
                idx + 1
            ).create()
            val page = pdfDocument.startPage(pageInfo)
            drawMutationPageToCanvas(
                canvas = page.canvas,
                pageIndex = idx,
                totalPages = totalPages,
                pageLines = pageLines,
                summary = summary,
                store = store
            )
            pdfDocument.finishPage(page)
        }
    }

    fun shareStockMutationA4Pdf(
        context: Context,
        summary: StockMutationReportSummary,
        store: StoreProfile,
        viewMode: String = "JURNAL"
    ): Result<Unit> {
        return try {
            val file = generateStockMutationA4PdfFile(context, summary, store, viewMode)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val docTitle = if (viewMode == "REKAP_PRODUK") "Rekap Ringkas Mutasi Stok" else "Jurnal Mutasi Stok"
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "$docTitle - ${summary.periodLabel}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Bagikan $docTitle PDF A4").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("StockMutationPdf", "Failed sharing stock mutation A4 PDF", e)
            Result.failure(e)
        }
    }

    fun printStockMutationA4Pdf(
        context: Context,
        summary: StockMutationReportSummary,
        store: StoreProfile,
        viewMode: String = "JURNAL"
    ): Result<Unit> {
        return try {
            val activity = context.findActivity()
                ?: return Result.failure(IllegalStateException("Halaman cetak sistem tidak tersedia."))
            val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                ?: return Result.failure(IllegalStateException("Layanan Print Android tidak tersedia."))

            val dateLabel = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(summary.selectedMillis))
            val modePrefix = if (viewMode == "REKAP_PRODUK") "KasirKu_Rekap_Mutasi_Stok" else "KasirKu_Mutasi_Stok"
            val jobName = "${modePrefix}_${summary.period}_$dateLabel"

            val adapter = object : PrintDocumentAdapter() {
                override fun onLayout(
                    oldAttributes: PrintAttributes?,
                    newAttributes: PrintAttributes?,
                    cancellationSignal: CancellationSignal?,
                    callback: LayoutResultCallback,
                    extras: Bundle?
                ) {
                    if (cancellationSignal?.isCanceled == true) {
                        callback.onLayoutCancelled()
                        return
                    }
                    val pageCount = if (viewMode == "REKAP_PRODUK") {
                        paginateSummaryRows(summary.productSummaries).size
                    } else {
                        paginateJournalLines(buildJournalPdfLines(summary)).size
                    }
                    val info = PrintDocumentInfo.Builder("$jobName.pdf")
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(pageCount)
                        .build()
                    callback.onLayoutFinished(info, true)
                }

                override fun onWrite(
                    pages: Array<out PageRange>?,
                    destination: ParcelFileDescriptor?,
                    cancellationSignal: CancellationSignal?,
                    callback: WriteResultCallback
                ) {
                    if (destination == null) {
                        callback.onWriteFailed("Tujuan cetak tidak valid")
                        return
                    }
                    if (cancellationSignal?.isCanceled == true) {
                        callback.onWriteCancelled()
                        return
                    }
                    val pdfDocument = PdfDocument()
                    try {
                        writePagesToPdfDocument(pdfDocument, summary, store, viewMode)
                        FileOutputStream(destination.fileDescriptor).use { out ->
                            pdfDocument.writeTo(out)
                        }
                        callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    } catch (e: Exception) {
                        callback.onWriteFailed(e.localizedMessage ?: "Gagal menulis dokumen PDF Mutasi Stok")
                    } finally {
                        pdfDocument.close()
                    }
                }
            }

            val attributes = PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setColorMode(PrintAttributes.COLOR_MODE_COLOR)
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build()

            printManager.print(jobName, adapter, attributes)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("StockMutationPrint", "Failed printing stock mutation A4 PDF", e)
            Result.failure(e)
        }
    }

    fun buildStockMutationCsv(
        summary: StockMutationReportSummary,
        store: StoreProfile,
        viewMode: String = "JURNAL"
    ): String {
        val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("id-ID"))
        return buildString {
            val headerTitle = if (viewMode == "REKAP_PRODUK") {
                "REKAP RINGKAS MUTASI STOK - ${store.storeName}"
            } else {
                "LAPORAN MUTASI STOK - ${store.storeName}"
            }
            appendLine(headerTitle)
            appendLine("Periode,${summary.periodLabel}")
            appendLine("Filter Produk,${summary.productFilterName}")
            appendLine("Stok Awal,${summary.openingStock}")
            appendLine("Stok Masuk,${summary.totalIn}")
            appendLine("Stok Keluar,${summary.totalOut}")
            appendLine("Stok Akhir,${summary.totalCurrentStock}")
            appendLine()
            if (viewMode != "REKAP_PRODUK") {
                appendLine("JURNAL MUTASI STOK PER BARANG")
                summary.productJournals.forEach { journal ->
                    val escProd = journal.productName.replace("\"", "\"\"")
                    appendLine("Produk,\"$escProd\",\"${journal.unit}\"")
                    appendLine("No,Tanggal,No Nota,Jenis Transaksi,Masuk,Keluar,Saldo Stok,Kontak")
                    appendLine("-,Awal,,\"Saldo Awal\",,,${journal.openingStock},")
                    journal.rows.forEach { row ->
                        val escContact = row.contactName.replace("\"", "\"\"")
                        val escInv = row.invoiceNumber.replace("\"", "\"\"")
                        appendLine(
                            "${row.index},${dateFmt.format(Date(row.epochMillis))},\"$escInv\",\"${row.typeLabel}\",${row.qtyIn},${row.qtyOut},${row.runningStock},\"$escContact\""
                        )
                    }
                    appendLine("-,Akhir,,\"Saldo Akhir\",${journal.totalIn},${journal.totalOut},${journal.closingStock},")
                    appendLine()
                }
            }
            appendLine("REKAP PER PRODUK")
            appendLine("Nama Produk,Satuan,Stok Awal,Masuk,Keluar,Net,Stok Akhir,Jumlah Transaksi")
            summary.productSummaries.forEach { ps ->
                val escProd = ps.productName.replace("\"", "\"\"")
                appendLine(
                    "\"$escProd\",\"${ps.unit}\",${ps.openingStock},${ps.totalIn},${ps.totalOut},${ps.netDelta},${ps.closingStock},${ps.movementCount}"
                )
            }
        }
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    private fun drawMutationPageToCanvas(
        canvas: Canvas,
        pageIndex: Int,
        totalPages: Int,
        pageLines: List<JournalPdfLine>,
        summary: StockMutationReportSummary,
        store: StoreProfile
    ) {
        val pageW = A4_WIDTH_PT.toFloat()
        val pageH = A4_HEIGHT_PT.toFloat()
        val contentW = pageW - MARGIN * 2

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawRect(0f, 0f, pageW, pageH, bgPaint)

        val primaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
            textSize = 15.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C18")
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#41544C")
            textSize = 9f
        }
        val metaRightPaint = Paint(metaPaint).apply {
            textAlign = Paint.Align.RIGHT
        }
        val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F4F8F6")
        }
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C4D3CB")
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val cardLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#41544C")
            textSize = 7.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val inValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#16A34A")
            textSize = 11f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val outValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DC2626")
            textSize = 11f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val balValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
            textSize = 11f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        val headerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
        }
        val productHeaderBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DCEAE3")
        }
        val openingRowBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EFF6F3")
        }
        val closingRowBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E3EFE9")
        }
        val headerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerRightPaint = Paint(headerTextPaint).apply {
            textAlign = Paint.Align.RIGHT
        }
        val zebraBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F9FBFA")
        }
        val totalRowBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D5E7DF")
        }
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C7D3CC")
            strokeWidth = 0.7f
        }
        val doubleLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
            strokeWidth = 1.3f
        }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C18")
            textSize = 7.9f
        }
        val cellBoldPaint = Paint(cellPaint).apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val productTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
            textSize = 8.6f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val productMetaRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#355046")
            textSize = 7.6f
            textAlign = Paint.Align.RIGHT
        }
        val cellSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#556960")
            textSize = 6.9f
        }
        val numRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C18")
            textSize = 7.9f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val numBoldRightPaint = Paint(numRightPaint).apply {
            color = Color.parseColor("#0B4F3F")
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val numInRightPaint = Paint(numRightPaint).apply {
            color = Color.parseColor("#15803D")
        }
        val numOutRightPaint = Paint(numRightPaint).apply {
            color = Color.parseColor("#DC2626")
        }
        val numInBoldRightPaint = Paint(numInRightPaint).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val numOutBoldRightPaint = Paint(numOutRightPaint).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        val xLeft = MARGIN
        val xNoEnd = MARGIN + 24f
        val xDateEnd = MARGIN + 92f
        val xDescEnd = MARGIN + 336f
        val xInEnd = MARGIN + 398f
        val xOutEnd = MARGIN + 460f
        val xRight = pageW - MARGIN

        var y = MARGIN

        if (pageIndex == 0) {
            canvas.drawText(store.storeName.ifBlank { "KasirKu Store" }.uppercase(), xLeft, y + 13f, primaryPaint)
            canvas.drawText("A4 (210 x 297 mm)", xRight, y + 12f, metaRightPaint)
            y += 19f

            val subLine = listOfNotNull(
                store.address.takeIf { it.isNotBlank() },
                store.phone.takeIf { it.isNotBlank() }?.let { "Telp: $it" }
            ).joinToString(" • ")
            if (subLine.isNotBlank()) {
                canvas.drawText(ellipsize(subLine, metaPaint, contentW), xLeft, y + 8f, metaPaint)
                y += 13f
            }

            y += 3f
            canvas.drawLine(xLeft, y, xRight, y, doubleLinePaint)
            y += 16f

            canvas.drawText("JURNAL MUTASI STOK PER BARANG", xLeft, y, titlePaint)
            canvas.drawText("Periode: ${summary.periodLabel}", xRight, y, metaRightPaint)
            y += 12f
            canvas.drawText("Filter Produk: ${summary.productFilterName}", xLeft, y, metaPaint)
            canvas.drawText("Dicetak: ${formatDateTime(summary.generatedAtMillis)}", xRight, y, metaRightPaint)
            y += 14f

            val gap = 8f
            val boxW = (contentW - gap * 3f) / 4f
            val boxH = 44f
            val cards = listOf(
                Triple("SALDO AWAL TOTAL", "${summary.openingStock} unit", balValPaint),
                Triple("STOK MASUK (+)", "+${summary.totalIn} unit", inValPaint),
                Triple("STOK KELUAR (-)", "-${summary.totalOut} unit", outValPaint),
                Triple("SALDO AKHIR TOTAL", "${summary.totalCurrentStock} unit", balValPaint)
            )
            cards.forEachIndexed { idx, (lbl, v, paint) ->
                val x = xLeft + idx * (boxW + gap)
                val rect = RectF(x, y, x + boxW, y + boxH)
                canvas.drawRoundRect(rect, 5f, 5f, cardBgPaint)
                canvas.drawRoundRect(rect, 5f, 5f, cardBorderPaint)
                canvas.drawText(lbl, x + 8f, y + 14f, cardLabelPaint)
                canvas.drawText(ellipsize(v, paint, boxW - 16f), x + 8f, y + 32f, paint)
            }
            y += boxH + 14f
        } else {
            canvas.drawText(
                "${store.storeName.ifBlank { "KasirKu Store" }.uppercase()} — Lanjutan Jurnal Mutasi Stok (${summary.periodLabel})",
                xLeft,
                y + 10f,
                metaPaint
            )
            canvas.drawText("Produk: ${summary.productFilterName}", xRight, y + 10f, metaRightPaint)
            y += 18f
        }

        val tableTopY = y
        canvas.drawRect(xLeft, y, xRight, y + TABLE_HEADER_H, headerBgPaint)

        val hTextY = y + 15.5f
        canvas.drawText("No", xLeft + 5f, hTextY, headerTextPaint)
        canvas.drawText("Tanggal", xNoEnd + 4f, hTextY, headerTextPaint)
        canvas.drawText("Keterangan / No Nota", xDateEnd + 5f, hTextY, headerTextPaint)
        canvas.drawText("Masuk", xInEnd - 5f, hTextY, headerRightPaint)
        canvas.drawText("Keluar", xOutEnd - 5f, hTextY, headerRightPaint)
        canvas.drawText("Saldo", xRight - 5f, hTextY, headerRightPaint)
        y += TABLE_HEADER_H

        val shortDateFmt = SimpleDateFormat("dd/MM HH:mm", Locale.forLanguageTag("id-ID"))

        if (pageLines.isEmpty()) {
            val emptyH = 34f
            canvas.drawText(
                "Belum ada data stok atau mutasi pada periode ${summary.periodLabel}.",
                xDateEnd + 5f,
                y + 20f,
                metaPaint
            )
            y += emptyH
            canvas.drawLine(xLeft, y, xRight, y, gridPaint)
            listOf(xLeft, xNoEnd, xDateEnd, xDescEnd, xInEnd, xOutEnd, xRight).forEach { colX ->
                canvas.drawLine(colX, tableTopY, colX, y, gridPaint)
            }
        } else {
            var blockStartY: Float? = null
            var rowInBlock = 0
            pageLines.forEach { line ->
                when (line) {
                    is JournalPdfLine.ProductGap -> {
                        if (blockStartY != null) {
                            listOf(xLeft, xNoEnd, xDateEnd, xDescEnd, xInEnd, xOutEnd, xRight).forEach { colX ->
                                canvas.drawLine(colX, blockStartY!!, colX, y, gridPaint)
                            }
                            blockStartY = null
                        }
                        y += line.height
                    }
                    is JournalPdfLine.ProductHeader -> {
                        val j = line.journal
                        canvas.drawRect(xLeft, y, xRight, y + line.height, productHeaderBgPaint)
                        canvas.drawLine(xLeft, y, xRight, y, doubleLinePaint)
                        canvas.drawText(
                            ellipsize("${j.productName} (${j.unit})", productTitlePaint, contentW - 110f),
                            xLeft + 6f,
                            y + 13f,
                            productTitlePaint
                        )
                        canvas.drawText(
                            "${j.rows.size} mutasi",
                            xRight - 6f,
                            y + 12.5f,
                            productMetaRightPaint
                        )
                        canvas.drawLine(xLeft, y, xLeft, y + line.height, gridPaint)
                        canvas.drawLine(xRight, y, xRight, y + line.height, gridPaint)
                        y += line.height
                        canvas.drawLine(xLeft, y, xRight, y, gridPaint)
                        blockStartY = y
                        rowInBlock = 0
                    }
                    is JournalPdfLine.OpeningRow -> {
                        if (blockStartY == null) blockStartY = y
                        val j = line.journal
                        canvas.drawRect(xLeft, y, xRight, y + line.height, openingRowBgPaint)
                        val ty = y + 12f
                        canvas.drawText("-", xLeft + 8f, ty, cellBoldPaint)
                        canvas.drawText("Awal", xNoEnd + 4f, ty, cellBoldPaint)
                        canvas.drawText("Saldo Awal (${j.unit})", xDateEnd + 5f, ty, cellBoldPaint)
                        canvas.drawText("-", xInEnd - 5f, ty, numRightPaint)
                        canvas.drawText("-", xOutEnd - 5f, ty, numRightPaint)
                        canvas.drawText("${j.openingStock}", xRight - 5f, ty, numBoldRightPaint)
                        y += line.height
                        canvas.drawLine(xLeft, y, xRight, y, gridPaint)
                    }
                    is JournalPdfLine.EmptyMutationRow -> {
                        if (blockStartY == null) blockStartY = y
                        val ty = y + 12f
                        canvas.drawText(
                            "Tidak ada mutasi barang pada periode ${line.periodLabel}",
                            xDateEnd + 5f,
                            ty,
                            cellSubPaint
                        )
                        y += line.height
                        canvas.drawLine(xLeft, y, xRight, y, gridPaint)
                    }
                    is JournalPdfLine.MutationRow -> {
                        if (blockStartY == null) blockStartY = y
                        val row = line.row
                        if (rowInBlock % 2 == 1) {
                            canvas.drawRect(xLeft, y, xRight, y + line.height, zebraBgPaint)
                        }
                        val mainY = y + 10f
                        val subY = y + 17.5f

                        canvas.drawText("${row.index}", xLeft + 5f, mainY, cellPaint)
                        canvas.drawText(shortDateFmt.format(Date(row.epochMillis)), xNoEnd + 4f, mainY, cellPaint)
                        canvas.drawText(ellipsize(row.typeLabel, cellSubPaint, 64f), xNoEnd + 4f, subY, cellSubPaint)

                        canvas.drawText(
                            ellipsize("${row.invoiceNumber} • ${row.contactName}", cellPaint, (xDescEnd - xDateEnd) - 10f),
                            xDateEnd + 5f,
                            mainY,
                            cellPaint
                        )
                        canvas.drawText(
                            ellipsize("Kasir: ${row.operatorName}", cellSubPaint, (xDescEnd - xDateEnd) - 10f),
                            xDateEnd + 5f,
                            subY,
                            cellSubPaint
                        )

                        val inText = if (row.qtyIn > 0L) "+${row.qtyIn}" else "-"
                        val outText = if (row.qtyOut > 0L) "-${row.qtyOut}" else "-"
                        canvas.drawText(inText, xInEnd - 5f, mainY + 2.5f, if (row.qtyIn > 0L) numInRightPaint else numRightPaint)
                        canvas.drawText(outText, xOutEnd - 5f, mainY + 2.5f, if (row.qtyOut > 0L) numOutRightPaint else numRightPaint)
                        canvas.drawText("${row.runningStock}", xRight - 5f, mainY + 2.5f, numRightPaint)

                        y += line.height
                        canvas.drawLine(xLeft, y, xRight, y, gridPaint)
                        rowInBlock++
                    }
                    is JournalPdfLine.ClosingRow -> {
                        if (blockStartY == null) blockStartY = y
                        val j = line.journal
                        canvas.drawRect(xLeft, y, xRight, y + line.height, closingRowBgPaint)
                        val ty = y + 12.5f
                        canvas.drawText("-", xLeft + 8f, ty, cellBoldPaint)
                        canvas.drawText("Akhir", xNoEnd + 4f, ty, cellBoldPaint)
                        canvas.drawText("Saldo Akhir (${j.unit})", xDateEnd + 5f, ty, cellBoldPaint)
                        canvas.drawText("+${j.totalIn}", xInEnd - 5f, ty, numInBoldRightPaint)
                        canvas.drawText("-${j.totalOut}", xOutEnd - 5f, ty, numOutBoldRightPaint)
                        canvas.drawText("${j.closingStock}", xRight - 5f, ty, numBoldRightPaint)
                        y += line.height
                        canvas.drawLine(xLeft, y, xRight, y, doubleLinePaint)
                        listOf(xLeft, xNoEnd, xDateEnd, xDescEnd, xInEnd, xOutEnd, xRight).forEach { colX ->
                            canvas.drawLine(colX, blockStartY!!, colX, y, gridPaint)
                        }
                        blockStartY = null
                    }
                }
            }
            if (blockStartY != null) {
                listOf(xLeft, xNoEnd, xDateEnd, xDescEnd, xInEnd, xOutEnd, xRight).forEach { colX ->
                    canvas.drawLine(colX, blockStartY!!, colX, y, gridPaint)
                }
            }
        }

        if (pageIndex == totalPages - 1) {
            y += 4f
            val totH = 24f
            canvas.drawRect(xLeft, y, xRight, y + totH, totalRowBgPaint)
            canvas.drawLine(xLeft, y, xRight, y, doubleLinePaint)
            val tTextY = y + 15f
            canvas.drawText("TOTAL KESELURUHAN MUTASI & SALDO AKHIR", xDateEnd + 5f, tTextY, cellBoldPaint)
            canvas.drawText("+${summary.totalIn}", xInEnd - 5f, tTextY, numInBoldRightPaint)
            canvas.drawText("-${summary.totalOut}", xOutEnd - 5f, tTextY, numOutBoldRightPaint)
            canvas.drawText("${summary.totalCurrentStock}", xRight - 5f, tTextY, numBoldRightPaint)
            val totBottom = y + totH
            listOf(xLeft, xDescEnd, xInEnd, xOutEnd, xRight).forEach { colX ->
                canvas.drawLine(colX, y, colX, totBottom, gridPaint)
            }
            canvas.drawLine(xLeft, totBottom, xRight, totBottom, doubleLinePaint)
            canvas.drawLine(xLeft, totBottom + 2f, xRight, totBottom + 2f, doubleLinePaint)
            y = totBottom
        }

        if (pageIndex == totalPages - 1) {
            val noteY = (y + 18f).coerceAtMost(pageH - 42f)
            val netPrefix = if (summary.netChange >= 0L) "+${summary.netChange}" else "${summary.netChange}"
            canvas.drawText(
                "Selisih Bersih: $netPrefix unit • Total Mutasi: ${summary.rows.size} baris • Barang: ${summary.productJournals.size}",
                xLeft,
                noteY,
                metaPaint
            )
        }

        val footerY = pageH - 22f
        canvas.drawLine(xLeft, footerY - 12f, xRight, footerY - 12f, gridPaint)
        canvas.drawText("KasirKu • Jurnal Mutasi Stok Per Barang", xLeft, footerY, metaPaint)
        canvas.drawText("Halaman ${pageIndex + 1} dari $totalPages", xRight, footerY, metaRightPaint)
    }

    private fun drawSummaryPageToCanvas(
        canvas: Canvas,
        pageIndex: Int,
        totalPages: Int,
        startIndex: Int,
        pageRows: List<ProductStockMutationSummary>,
        summary: StockMutationReportSummary,
        store: StoreProfile
    ) {
        val pageW = A4_WIDTH_PT.toFloat()
        val pageH = A4_HEIGHT_PT.toFloat()
        val contentW = pageW - MARGIN * 2

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawRect(0f, 0f, pageW, pageH, bgPaint)

        val primaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
            textSize = 15.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C18")
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#41544C")
            textSize = 9f
        }
        val metaRightPaint = Paint(metaPaint).apply {
            textAlign = Paint.Align.RIGHT
        }
        val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F4F8F6")
        }
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C4D3CB")
            style = Paint.Style.STROKE
            strokeWidth = 0.8f
        }
        val cardLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#41544C")
            textSize = 7.8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val inValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#16A34A")
            textSize = 11f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val outValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#DC2626")
            textSize = 11f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val balValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
            textSize = 11f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val headerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
        }
        val headerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerRightPaint = Paint(headerTextPaint).apply {
            textAlign = Paint.Align.RIGHT
        }
        val zebraBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F9FBFA")
        }
        val totalRowBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D5E7DF")
        }
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C7D3CC")
            strokeWidth = 0.7f
        }
        val doubleLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
            strokeWidth = 1.3f
        }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C18")
            textSize = 8.1f
        }
        val cellBoldPaint = Paint(cellPaint).apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cellSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#556960")
            textSize = 6.9f
        }
        val numRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C18")
            textSize = 8.1f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val numBoldRightPaint = Paint(numRightPaint).apply {
            color = Color.parseColor("#0B4F3F")
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val numInRightPaint = Paint(numRightPaint).apply {
            color = Color.parseColor("#15803D")
        }
        val numOutRightPaint = Paint(numRightPaint).apply {
            color = Color.parseColor("#DC2626")
        }
        val numInBoldRightPaint = Paint(numInRightPaint).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val numOutBoldRightPaint = Paint(numOutRightPaint).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }

        val xLeft = MARGIN
        val xNoEnd = MARGIN + 26f
        val xProdEnd = MARGIN + 256f
        val xOpenEnd = MARGIN + 309f
        val xInEnd = MARGIN + 362f
        val xOutEnd = MARGIN + 415f
        val xNetEnd = MARGIN + 468f
        val xRight = pageW - MARGIN

        var y = MARGIN

        if (pageIndex == 0) {
            canvas.drawText(store.storeName.ifBlank { "KasirKu Store" }.uppercase(), xLeft, y + 13f, primaryPaint)
            canvas.drawText("A4 (210 x 297 mm)", xRight, y + 12f, metaRightPaint)
            y += 19f

            val subLine = listOfNotNull(
                store.address.takeIf { it.isNotBlank() },
                store.phone.takeIf { it.isNotBlank() }?.let { "Telp: $it" }
            ).joinToString(" • ")
            if (subLine.isNotBlank()) {
                canvas.drawText(ellipsize(subLine, metaPaint, contentW), xLeft, y + 8f, metaPaint)
                y += 13f
            }

            y += 3f
            canvas.drawLine(xLeft, y, xRight, y, doubleLinePaint)
            y += 16f

            canvas.drawText("REKAP RINGKAS MUTASI STOK PER PRODUK", xLeft, y, titlePaint)
            canvas.drawText("Periode: ${summary.periodLabel}", xRight, y, metaRightPaint)
            y += 12f
            canvas.drawText("Filter Produk: ${summary.productFilterName}", xLeft, y, metaPaint)
            canvas.drawText("Dicetak: ${formatDateTime(summary.generatedAtMillis)}", xRight, y, metaRightPaint)
            y += 14f

            val gap = 8f
            val boxW = (contentW - gap * 3f) / 4f
            val boxH = 44f
            val cards = listOf(
                Triple("SALDO AWAL TOTAL", "${summary.openingStock} unit", balValPaint),
                Triple("STOK MASUK (+)", "+${summary.totalIn} unit", inValPaint),
                Triple("STOK KELUAR (-)", "-${summary.totalOut} unit", outValPaint),
                Triple("SALDO AKHIR TOTAL", "${summary.totalCurrentStock} unit", balValPaint)
            )
            cards.forEachIndexed { idx, (lbl, v, paint) ->
                val x = xLeft + idx * (boxW + gap)
                val rect = RectF(x, y, x + boxW, y + boxH)
                canvas.drawRoundRect(rect, 5f, 5f, cardBgPaint)
                canvas.drawRoundRect(rect, 5f, 5f, cardBorderPaint)
                canvas.drawText(lbl, x + 8f, y + 14f, cardLabelPaint)
                canvas.drawText(ellipsize(v, paint, boxW - 16f), x + 8f, y + 32f, paint)
            }
            y += boxH + 14f
        } else {
            canvas.drawText(
                "${store.storeName.ifBlank { "KasirKu Store" }.uppercase()} — Lanjutan Rekap Mutasi Stok (${summary.periodLabel})",
                xLeft,
                y + 10f,
                metaPaint
            )
            canvas.drawText("Produk: ${summary.productFilterName}", xRight, y + 10f, metaRightPaint)
            y += 18f
        }

        val tableTopY = y
        canvas.drawRect(xLeft, y, xRight, y + TABLE_HEADER_H, headerBgPaint)

        val hTextY = y + 15.5f
        canvas.drawText("No", xLeft + 5f, hTextY, headerTextPaint)
        canvas.drawText("Nama Produk / Satuan", xNoEnd + 5f, hTextY, headerTextPaint)
        canvas.drawText("Awal", xOpenEnd - 5f, hTextY, headerRightPaint)
        canvas.drawText("Masuk", xInEnd - 5f, hTextY, headerRightPaint)
        canvas.drawText("Keluar", xOutEnd - 5f, hTextY, headerRightPaint)
        canvas.drawText("Net", xNetEnd - 5f, hTextY, headerRightPaint)
        canvas.drawText("Akhir", xRight - 5f, hTextY, headerRightPaint)
        y += TABLE_HEADER_H

        if (pageRows.isEmpty()) {
            val emptyH = 34f
            canvas.drawText(
                "Belum ada data produk atau mutasi stok pada periode ${summary.periodLabel}.",
                xNoEnd + 5f,
                y + 20f,
                metaPaint
            )
            y += emptyH
            canvas.drawLine(xLeft, y, xRight, y, gridPaint)
        } else {
            pageRows.forEachIndexed { idx, ps ->
                if (idx % 2 == 1) {
                    canvas.drawRect(xLeft, y, xRight, y + SUMMARY_ROW_H, zebraBgPaint)
                }
                val mainY = y + 10.5f
                val subY = y + 18.5f
                val netStr = if (ps.netDelta > 0L) "+${ps.netDelta}" else "${ps.netDelta}"

                canvas.drawText("${startIndex + idx}", xLeft + 5f, mainY + 2f, cellPaint)
                canvas.drawText(
                    ellipsize(ps.productName, cellBoldPaint, (xProdEnd - xNoEnd) - 10f),
                    xNoEnd + 5f,
                    mainY,
                    cellBoldPaint
                )
                canvas.drawText(
                    ellipsize("Satuan: ${ps.unit} • ${ps.movementCount} mutasi", cellSubPaint, (xProdEnd - xNoEnd) - 10f),
                    xNoEnd + 5f,
                    subY,
                    cellSubPaint
                )
                canvas.drawText("${ps.openingStock}", xOpenEnd - 5f, mainY + 2f, numRightPaint)
                canvas.drawText(
                    if (ps.totalIn > 0L) "+${ps.totalIn}" else "0",
                    xInEnd - 5f,
                    mainY + 2f,
                    if (ps.totalIn > 0L) numInRightPaint else numRightPaint
                )
                canvas.drawText(
                    if (ps.totalOut > 0L) "-${ps.totalOut}" else "0",
                    xOutEnd - 5f,
                    mainY + 2f,
                    if (ps.totalOut > 0L) numOutRightPaint else numRightPaint
                )
                canvas.drawText(
                    netStr,
                    xNetEnd - 5f,
                    mainY + 2f,
                    when {
                        ps.netDelta > 0L -> numInRightPaint
                        ps.netDelta < 0L -> numOutRightPaint
                        else -> numRightPaint
                    }
                )
                canvas.drawText("${ps.closingStock}", xRight - 5f, mainY + 2f, numBoldRightPaint)

                y += SUMMARY_ROW_H
                canvas.drawLine(xLeft, y, xRight, y, gridPaint)
            }
        }

        if (pageIndex == totalPages - 1) {
            val totH = 24f
            val totalNetStr = if (summary.netChange > 0L) "+${summary.netChange}" else "${summary.netChange}"
            canvas.drawRect(xLeft, y, xRight, y + totH, totalRowBgPaint)
            canvas.drawLine(xLeft, y, xRight, y, doubleLinePaint)
            val tTextY = y + 15f
            canvas.drawText("TOTAL KESELURUHAN (${summary.productSummaries.size} PRODUK)", xNoEnd + 5f, tTextY, cellBoldPaint)
            canvas.drawText("${summary.openingStock}", xOpenEnd - 5f, tTextY, numBoldRightPaint)
            canvas.drawText("+${summary.totalIn}", xInEnd - 5f, tTextY, numInBoldRightPaint)
            canvas.drawText("-${summary.totalOut}", xOutEnd - 5f, tTextY, numOutBoldRightPaint)
            canvas.drawText(
                totalNetStr,
                xNetEnd - 5f,
                tTextY,
                when {
                    summary.netChange > 0L -> numInBoldRightPaint
                    summary.netChange < 0L -> numOutBoldRightPaint
                    else -> numBoldRightPaint
                }
            )
            canvas.drawText("${summary.totalCurrentStock}", xRight - 5f, tTextY, numBoldRightPaint)
            y += totH
            canvas.drawLine(xLeft, y, xRight, y, doubleLinePaint)
            canvas.drawLine(xLeft, y + 2f, xRight, y + 2f, doubleLinePaint)
        }

        val tableBottomY = y
        listOf(xLeft, xNoEnd, xProdEnd, xOpenEnd, xInEnd, xOutEnd, xNetEnd, xRight).forEach { colX ->
            canvas.drawLine(colX, tableTopY, colX, tableBottomY, gridPaint)
        }

        if (pageIndex == totalPages - 1) {
            val noteY = (tableBottomY + 20f).coerceAtMost(pageH - 42f)
            val netPrefix = if (summary.netChange >= 0L) "+${summary.netChange}" else "${summary.netChange}"
            canvas.drawText(
                "Selisih Bersih: $netPrefix unit • Jumlah Produk: ${summary.productSummaries.size} • Total Transaksi Mutasi: ${summary.rows.size}",
                xLeft,
                noteY,
                metaPaint
            )
        }

        val footerY = pageH - 22f
        canvas.drawLine(xLeft, footerY - 12f, xRight, footerY - 12f, gridPaint)
        canvas.drawText("KasirKu • Rekap Ringkas Mutasi Stok", xLeft, footerY, metaPaint)
        canvas.drawText("Halaman ${pageIndex + 1} dari $totalPages", xRight, footerY, metaRightPaint)
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "..."
        val targetW = (maxWidth - paint.measureText(ellipsis)).coerceAtLeast(10f)
        val count = paint.breakText(text, true, targetW, null).coerceAtLeast(1)
        return text.substring(0, count).trimEnd() + ellipsis
    }
}
