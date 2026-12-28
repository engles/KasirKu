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
import com.example.data.model.ProductTransaction
import com.example.data.model.StoreProfile
import com.example.data.model.TransactionLineItem
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class DailySalesSummary(
    val dateMillis: Long,
    val sales: List<ProductTransaction>,
    val totalTransactions: Int,
    val totalItems: Long,
    val totalSubtotal: Double,
    val totalDiscount: Double,
    val totalTax: Double,
    val totalSales: Double,
    val totalCost: Double,
    val estimatedGrossProfit: Double,
    val paymentBreakdown: Map<String, Pair<Int, Double>>,
    val itemSales: List<BestSellingProductStat> = emptyList(),
    val period: String = "HARIAN",
    val periodLabel: String = formatDateOnly(dateMillis)
)

data class BestSellingProductStat(
    val productKey: String,
    val productId: String,
    val productName: String,
    val transactionCount: Int,
    val totalQuantity: Long,
    val totalRevenue: Double,
    val totalCost: Double,
    val estimatedProfit: Double
)

object DailySalesPdfHelper {
    const val A4_WIDTH_PT = 595
    const val A4_HEIGHT_PT = 842
    private const val MARGIN = 36f
    private const val PAGE_BOTTOM_Y = A4_HEIGHT_PT - 42f
    private const val FIRST_PAGE_START_Y = 238f
    private const val NEXT_PAGE_START_Y = 78f
    private const val NOTA_HEADER_ROW_H = 22f
    private const val NOTA_ITEM_ROW_H = 15f
    private const val NOTA_BLOCK_BOTTOM_PAD = 4f
    private const val ITEM_ROW_H = 22f
    private const val NEXT_PAGE_ITEM_ROWS = 28

    fun summarizeDailySales(
        transactions: List<ProductTransaction>,
        targetDateMillis: Long,
        period: String = "HARIAN"
    ): DailySalesSummary {
        val targetCal = Calendar.getInstance().apply { timeInMillis = targetDateMillis }
        val targetYear = targetCal.get(Calendar.YEAR)
        val targetMonth = targetCal.get(Calendar.MONTH)
        val periodLabel = when (period) {
            "HARIAN" -> formatDateOnly(targetDateMillis)
            "BULANAN" -> formatMonthYear(targetDateMillis)
            "TAHUNAN" -> "Tahun $targetYear"
            else -> "Semua Periode"
        }

        val dailySales = transactions
            .filter { tx ->
                if (tx.txType != "PENJUALAN") return@filter false
                when (period) {
                    "HARIAN" -> isSameDay(tx.epochMillis, targetCal)
                    "BULANAN" -> isSameMonth(tx.epochMillis, targetYear, targetMonth)
                    "TAHUNAN" -> isSameYear(tx.epochMillis, targetYear)
                    else -> true
                }
            }
            .sortedBy { it.epochMillis }

        val totalTransactions = dailySales.size
        val totalItems = dailySales.sumOf { tx -> tx.items.sumOf { it.quantity } }
        val totalSubtotal = dailySales.sumOf { it.subtotal }
        val totalDiscount = dailySales.sumOf { it.discountAmount }
        val totalTax = dailySales.sumOf { it.taxAmount }
        val totalSales = dailySales.sumOf { it.totalAmount }
        val totalCost = dailySales.sumOf { tx ->
            tx.items.sumOf { it.costPrice * it.quantity }
        }
        val estimatedGrossProfit = (totalSubtotal - totalDiscount) - totalCost

        val breakdown = linkedMapOf<String, Pair<Int, Double>>()
        dailySales.forEach { tx ->
            val key = tx.paymentMethod.ifBlank { "TUNAI" }
            val current = breakdown[key] ?: (0 to 0.0)
            breakdown[key] = (current.first + 1) to (current.second + tx.totalAmount)
        }

        val itemSales = aggregateItemStats(dailySales)

        return DailySalesSummary(
            dateMillis = targetDateMillis,
            sales = dailySales,
            totalTransactions = totalTransactions,
            totalItems = totalItems,
            totalSubtotal = totalSubtotal,
            totalDiscount = totalDiscount,
            totalTax = totalTax,
            totalSales = totalSales,
            totalCost = totalCost,
            estimatedGrossProfit = estimatedGrossProfit,
            paymentBreakdown = breakdown,
            itemSales = itemSales,
            period = period,
            periodLabel = periodLabel
        )
    }

    fun summarizeBestSellingProducts(
        transactions: List<ProductTransaction>,
        period: String = "SEMUA",
        nowMillis: Long = System.currentTimeMillis()
    ): List<BestSellingProductStat> {
        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val curYear = nowCal.get(Calendar.YEAR)
        val curMonth = nowCal.get(Calendar.MONTH)

        val sales = transactions.filter { tx ->
            if (tx.txType != "PENJUALAN") return@filter false
            when (period) {
                "HARIAN" -> isSameDay(tx.epochMillis, nowCal)
                "BULANAN" -> isSameMonth(tx.epochMillis, curYear, curMonth)
                "TAHUNAN" -> isSameYear(tx.epochMillis, curYear)
                else -> true
            }
        }
        return aggregateItemStats(sales)
    }

    private fun aggregateItemStats(sales: List<ProductTransaction>): List<BestSellingProductStat> {
        data class MutableAgg(
            val productKey: String,
            val productId: String,
            var productName: String,
            val txKeys: MutableSet<String> = mutableSetOf(),
            var totalQty: Long = 0L,
            var totalRevenue: Double = 0.0,
            var totalCost: Double = 0.0
        )

        val grouped = linkedMapOf<String, MutableAgg>()
        sales.forEachIndexed { idx, tx ->
            val txKey = tx.id.ifBlank { tx.invoiceNumber.ifBlank { "tx_${tx.epochMillis}_$idx" } }
            tx.items.forEach { item ->
                if (item.quantity <= 0L) return@forEach
                val cleanName = item.productName.ifBlank { "Produk" }.trim()
                val key = item.productId.ifBlank { cleanName.lowercase(Locale.getDefault()) }
                val agg = grouped.getOrPut(key) {
                    MutableAgg(
                        productKey = key,
                        productId = item.productId,
                        productName = cleanName
                    )
                }
                if (cleanName.isNotBlank()) {
                    agg.productName = cleanName
                }
                agg.txKeys.add(txKey)
                agg.totalQty += item.quantity
                val lineRevenue = if (item.subtotal > 0.0) item.subtotal else item.unitPrice * item.quantity
                agg.totalRevenue += lineRevenue
                agg.totalCost += item.costPrice * item.quantity
            }
        }

        return grouped.values
            .map { agg ->
                BestSellingProductStat(
                    productKey = agg.productKey,
                    productId = agg.productId,
                    productName = agg.productName,
                    transactionCount = agg.txKeys.size,
                    totalQuantity = agg.totalQty,
                    totalRevenue = agg.totalRevenue,
                    totalCost = agg.totalCost,
                    estimatedProfit = agg.totalRevenue - agg.totalCost
                )
            }
            .sortedWith(
                compareByDescending<BestSellingProductStat> { it.totalQuantity }
                    .thenByDescending { it.transactionCount }
                    .thenByDescending { it.totalRevenue }
                    .thenBy { it.productName.lowercase(Locale.getDefault()) }
            )
    }

    private data class NotaPageEntry(
        val tx: ProductTransaction,
        val notaNumber: Int,
        val isContinuation: Boolean,
        val itemsSlice: List<TransactionLineItem>
    )

    private data class A4PagePlan(
        val showNotaSection: Boolean,
        val notaEntries: List<NotaPageEntry>,
        val showGrandTotal: Boolean,
        val itemRows: List<BestSellingProductStat>,
        val itemStartNumber: Int,
        val showItemHeader: Boolean
    )

    internal fun buildA4PagePlansForTest(summary: DailySalesSummary): Int = buildA4PagePlans(summary).size

    private fun buildA4PagePlans(summary: DailySalesSummary): List<A4PagePlan> {
        val plans = mutableListOf<A4PagePlan>()
        var currentEntries = mutableListOf<NotaPageEntry>()
        var y = FIRST_PAGE_START_Y

        if (summary.sales.isEmpty()) {
            plans.add(
                A4PagePlan(
                    showNotaSection = true,
                    notaEntries = emptyList(),
                    showGrandTotal = false,
                    itemRows = emptyList(),
                    itemStartNumber = 1,
                    showItemHeader = false
                )
            )
            y = FIRST_PAGE_START_Y + 28f
        } else {
            summary.sales.forEachIndexed { idx, tx ->
                val notaNumber = idx + 1
                val items = tx.items
                if (items.isEmpty()) {
                    if (y + NOTA_HEADER_ROW_H > PAGE_BOTTOM_Y && currentEntries.isNotEmpty()) {
                        plans.add(
                            A4PagePlan(
                                showNotaSection = true,
                                notaEntries = currentEntries,
                                showGrandTotal = false,
                                itemRows = emptyList(),
                                itemStartNumber = 1,
                                showItemHeader = false
                            )
                        )
                        currentEntries = mutableListOf()
                        y = NEXT_PAGE_START_Y
                    }
                    currentEntries.add(NotaPageEntry(tx, notaNumber, false, emptyList()))
                    y += NOTA_HEADER_ROW_H
                } else {
                    var itemOffset = 0
                    var isContinuation = false
                    while (itemOffset < items.size) {
                        val minRequired = NOTA_HEADER_ROW_H + NOTA_ITEM_ROW_H + NOTA_BLOCK_BOTTOM_PAD
                        if (PAGE_BOTTOM_Y - y < minRequired && currentEntries.isNotEmpty()) {
                            plans.add(
                                A4PagePlan(
                                    showNotaSection = true,
                                    notaEntries = currentEntries,
                                    showGrandTotal = false,
                                    itemRows = emptyList(),
                                    itemStartNumber = 1,
                                    showItemHeader = false
                                )
                            )
                            currentEntries = mutableListOf()
                            y = NEXT_PAGE_START_Y
                        }
                        val avail = PAGE_BOTTOM_Y - y
                        val maxItemsHere = ((avail - NOTA_HEADER_ROW_H - NOTA_BLOCK_BOTTOM_PAD) / NOTA_ITEM_ROW_H)
                            .toInt()
                            .coerceAtLeast(1)
                        val end = (itemOffset + maxItemsHere).coerceAtMost(items.size)
                        val slice = items.subList(itemOffset, end)
                        currentEntries.add(NotaPageEntry(tx, notaNumber, isContinuation, slice))
                        y += NOTA_HEADER_ROW_H + slice.size * NOTA_ITEM_ROW_H + NOTA_BLOCK_BOTTOM_PAD
                        itemOffset = end
                        isContinuation = true
                    }
                }
            }

            val grandTotalHeight = 90f
            if (y + grandTotalHeight <= PAGE_BOTTOM_Y) {
                plans.add(
                    A4PagePlan(
                        showNotaSection = true,
                        notaEntries = currentEntries,
                        showGrandTotal = true,
                        itemRows = emptyList(),
                        itemStartNumber = 1,
                        showItemHeader = false
                    )
                )
                y += grandTotalHeight
            } else {
                plans.add(
                    A4PagePlan(
                        showNotaSection = true,
                        notaEntries = currentEntries,
                        showGrandTotal = false,
                        itemRows = emptyList(),
                        itemStartNumber = 1,
                        showItemHeader = false
                    )
                )
                plans.add(
                    A4PagePlan(
                        showNotaSection = false,
                        notaEntries = emptyList(),
                        showGrandTotal = true,
                        itemRows = emptyList(),
                        itemStartNumber = 1,
                        showItemHeader = false
                    )
                )
                y = MARGIN + 20f + grandTotalHeight
            }
        }

        val items = summary.itemSales
        if (items.isNotEmpty()) {
            val lastIdx = plans.lastIndex
            val lastPlan = plans[lastIdx]
            val availableForItems = PAGE_BOTTOM_Y - y
            val maxInlineItems = ((availableForItems - 42f) / ITEM_ROW_H).toInt().coerceAtLeast(0)

            var offset = 0
            if (maxInlineItems > 0) {
                val inlineItems = items.take(maxInlineItems)
                plans[lastIdx] = lastPlan.copy(
                    itemRows = inlineItems,
                    itemStartNumber = 1,
                    showItemHeader = true
                )
                offset = inlineItems.size
            }
            while (offset < items.size) {
                val end = (offset + NEXT_PAGE_ITEM_ROWS).coerceAtMost(items.size)
                plans.add(
                    A4PagePlan(
                        showNotaSection = false,
                        notaEntries = emptyList(),
                        showGrandTotal = false,
                        itemRows = items.subList(offset, end),
                        itemStartNumber = offset + 1,
                        showItemHeader = true
                    )
                )
                offset = end
            }
        }
        return plans
    }

    fun renderDailySalesA4PreviewBitmaps(
        summary: DailySalesSummary,
        store: StoreProfile,
        scale: Float = 1.5f
    ): List<Bitmap> {
        val plans = buildA4PagePlans(summary)
        val totalPages = plans.size
        val bmpW = (A4_WIDTH_PT * scale).roundToInt()
        val bmpH = (A4_HEIGHT_PT * scale).roundToInt()
        return plans.mapIndexed { idx, plan ->
            val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            drawDailySalesPageToCanvas(
                canvas = canvas,
                pageIndex = idx,
                totalPages = totalPages,
                plan = plan,
                summary = summary,
                store = store
            )
            bitmap
        }
    }

    fun generateDailySalesA4PdfFile(
        context: Context,
        summary: DailySalesSummary,
        store: StoreProfile
    ): File {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val dateSlug = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(summary.dateMillis))
        val outFile = File(dir, "laporan_penjualan_${summary.period.lowercase()}_${dateSlug}_${System.currentTimeMillis()}.pdf")

        val pdfDocument = PdfDocument()
        try {
            writePagesToPdfDocument(pdfDocument, summary, store)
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
        summary: DailySalesSummary,
        store: StoreProfile
    ) {
        val plans = buildA4PagePlans(summary)
        val totalPages = plans.size
        plans.forEachIndexed { idx, plan ->
            val pageInfo = PdfDocument.PageInfo.Builder(
                A4_WIDTH_PT,
                A4_HEIGHT_PT,
                idx + 1
            ).create()
            val page = pdfDocument.startPage(pageInfo)
            drawDailySalesPageToCanvas(
                canvas = page.canvas,
                pageIndex = idx,
                totalPages = totalPages,
                plan = plan,
                summary = summary,
                store = store
            )
            pdfDocument.finishPage(page)
        }
    }

    fun shareDailySalesA4Pdf(
        context: Context,
        summary: DailySalesSummary,
        store: StoreProfile
    ): Result<Unit> {
        return try {
            val file = generateDailySalesA4PdfFile(context, summary, store)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Laporan Penjualan - ${summary.periodLabel}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Bagikan Laporan PDF A4").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("DailySalesPdf", "Failed sharing A4 PDF", e)
            Result.failure(e)
        }
    }

    fun printDailySalesA4Pdf(
        context: Context,
        summary: DailySalesSummary,
        store: StoreProfile
    ): Result<Unit> {
        return try {
            val activity = context.findActivity()
                ?: return Result.failure(IllegalStateException("Halaman cetak sistem tidak tersedia."))
            val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                ?: return Result.failure(IllegalStateException("Layanan Print Android tidak tersedia."))

            val dateLabel = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(summary.dateMillis))
            val jobName = "KasirKu_Laporan_Penjualan_${summary.period}_$dateLabel"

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
                    val pageCount = buildA4PagePlans(summary).size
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
                        writePagesToPdfDocument(pdfDocument, summary, store)
                        FileOutputStream(destination.fileDescriptor).use { out ->
                            pdfDocument.writeTo(out)
                        }
                        callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    } catch (e: Exception) {
                        callback.onWriteFailed(e.localizedMessage ?: "Gagal menulis dokumen PDF A4")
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
            Log.e("DailySalesPrint", "Failed printing A4 PDF", e)
            Result.failure(e)
        }
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    private fun drawDailySalesPageToCanvas(
        canvas: Canvas,
        pageIndex: Int,
        totalPages: Int,
        plan: A4PagePlan,
        summary: DailySalesSummary,
        store: StoreProfile
    ) {
        val pageW = A4_WIDTH_PT.toFloat()
        val pageH = A4_HEIGHT_PT.toFloat()
        val contentW = pageW - MARGIN * 2

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        canvas.drawRect(0f, 0f, pageW, pageH, bgPaint)

        val primaryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C18")
            textSize = 13.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val metaPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#41544C")
            textSize = 9.5f
        }
        val metaRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#41544C")
            textSize = 9.5f
            textAlign = Paint.Align.RIGHT
        }
        val cardBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F4F8F6")
        }
        val cardBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D5DFD9")
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val cardLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#41544C")
            textSize = 8.5f
        }
        val cardValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val tableHeaderBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
        }
        val tableHeaderTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val tableHeaderRightPaint = Paint(tableHeaderTextPaint).apply {
            textAlign = Paint.Align.RIGHT
        }
        val zebraBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F8FBFA")
        }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C18")
            textSize = 8.5f
        }
        val cellRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C18")
            textSize = 8.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D5DFD9")
            strokeWidth = 1f
        }

        var y = MARGIN

        if (pageIndex == 0) {
            canvas.drawText(store.storeName.ifBlank { "KasirKu Store" }.uppercase(), MARGIN, y + 14f, primaryPaint)
            canvas.drawText("Ukuran A4 (210 x 297 mm)", pageW - MARGIN, y + 12f, metaRightPaint)
            y += 20f

            val subLine = listOfNotNull(
                store.address.takeIf { it.isNotBlank() },
                store.phone.takeIf { it.isNotBlank() }?.let { "Telp: $it" }
            ).joinToString(" • ")
            if (subLine.isNotBlank()) {
                canvas.drawText(ellipsize(subLine, metaPaint, contentW), MARGIN, y + 8f, metaPaint)
                y += 14f
            }

            y += 4f
            canvas.drawLine(MARGIN, y, pageW - MARGIN, y, dividerPaint)
            y += 16f

            canvas.drawText("LAPORAN PENJUALAN", MARGIN, y, titlePaint)
            canvas.drawText("Periode: ${summary.periodLabel}", pageW - MARGIN, y, metaRightPaint)
            y += 13f
            canvas.drawText("Dicetak: ${formatDateTime(System.currentTimeMillis())}", MARGIN, y, metaPaint)
            y += 14f

            val gap = 10f
            val boxW = (contentW - gap * 2f) / 3f
            val boxH = 48f
            val cards = listOf(
                "Omzet Penjualan" to formatRupiah(summary.totalSales),
                "Jumlah Transaksi" to "${summary.totalTransactions} trx (${summary.totalItems} item)",
                "Estimasi Laba Kotor" to formatRupiah(summary.estimatedGrossProfit)
            )
            cards.forEachIndexed { idx, (lbl, v) ->
                val x = MARGIN + idx * (boxW + gap)
                val rect = RectF(x, y, x + boxW, y + boxH)
                canvas.drawRoundRect(rect, 6f, 6f, cardBgPaint)
                canvas.drawRoundRect(rect, 6f, 6f, cardBorderPaint)
                canvas.drawText(lbl, x + 10f, y + 16f, cardLabelPaint)
                canvas.drawText(ellipsize(v, cardValPaint, boxW - 20f), x + 10f, y + 36f, cardValPaint)
            }
            y += boxH + 10f

            val methodSummary = if (summary.paymentBreakdown.isEmpty()) {
                "Metode Bayar: Belum ada transaksi"
            } else {
                "Metode Bayar: " + summary.paymentBreakdown.entries.joinToString("  |  ") { (m, pair) ->
                    "$m: ${pair.first}x (${formatRupiah(pair.second)})"
                }
            }
            canvas.drawText(ellipsize(methodSummary, metaPaint, contentW), MARGIN, y + 9f, metaPaint)
            y += 18f
        } else {
            canvas.drawText(
                "${store.storeName.ifBlank { "KasirKu Store" }.uppercase()} — Lanjutan Laporan Penjualan (${summary.periodLabel})",
                MARGIN,
                y + 10f,
                metaPaint
            )
            y += 20f
        }

        val rowH = NOTA_HEADER_ROW_H
        val notaHeaderBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EEF5F1")
        }
        val cellBoldPaint = Paint(cellPaint).apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val itemSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#354740")
            textSize = 7.8f
        }
        val itemSubRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#354740")
            textSize = 7.8f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }

        if (plan.showNotaSection) {
            val headerRect = RectF(MARGIN, y, pageW - MARGIN, y + rowH)
            canvas.drawRoundRect(headerRect, 4f, 4f, tableHeaderBgPaint)

            val colNo = MARGIN + 6f
            val colTime = MARGIN + 30f
            val colInv = MARGIN + 68f
            val colCust = MARGIN + 178f
            val colKasir = MARGIN + 268f
            val colMethod = MARGIN + 344f
            val colQty = MARGIN + 422f
            val colTotalRight = pageW - MARGIN - 8f

            val headerTextY = y + 14.5f
            canvas.drawText("No", colNo, headerTextY, tableHeaderTextPaint)
            canvas.drawText(if (summary.period == "HARIAN") "Jam" else "Tgl", colTime, headerTextY, tableHeaderTextPaint)
            canvas.drawText("No. Nota", colInv, headerTextY, tableHeaderTextPaint)
            canvas.drawText("Pelanggan", colCust, headerTextY, tableHeaderTextPaint)
            canvas.drawText("Kasir", colKasir, headerTextY, tableHeaderTextPaint)
            canvas.drawText("Metode", colMethod, headerTextY, tableHeaderTextPaint)
            canvas.drawText("Item", colQty, headerTextY, tableHeaderRightPaint)
            canvas.drawText("Total", colTotalRight, headerTextY, tableHeaderRightPaint)
            y += rowH

            if (plan.notaEntries.isEmpty()) {
                y += 24f
                canvas.drawText(
                    "Tidak ada transaksi penjualan tercatat pada periode ${summary.periodLabel}.",
                    MARGIN + 6f,
                    y,
                    metaPaint
                )
            } else {
                val shortDateFmt = SimpleDateFormat("dd/MM", Locale.forLanguageTag("id-ID"))
                plan.notaEntries.forEach { entry ->
                    val tx = entry.tx
                    canvas.drawRect(MARGIN, y, pageW - MARGIN, y + rowH, notaHeaderBgPaint)
                    val rowTextY = y + 14.5f
                    val itemQty = tx.items.sumOf { it.quantity }
                    val invLabel = if (entry.isContinuation) "${tx.invoiceNumber} (lanj.)" else tx.invoiceNumber
                    val timeOrDate = if (summary.period == "HARIAN") formatTimeOnly(tx.epochMillis) else shortDateFmt.format(Date(tx.epochMillis))
                    canvas.drawText("${entry.notaNumber}", colNo, rowTextY, cellBoldPaint)
                    canvas.drawText(timeOrDate, colTime, rowTextY, cellPaint)
                    canvas.drawText(ellipsize(invLabel, cellBoldPaint, 104f), colInv, rowTextY, cellBoldPaint)
                    canvas.drawText(ellipsize(tx.contactName.ifBlank { "Umum" }, cellPaint, 84f), colCust, rowTextY, cellPaint)
                    canvas.drawText(ellipsize(tx.operatorName.ifBlank { "Owner" }, cellPaint, 70f), colKasir, rowTextY, cellPaint)
                    canvas.drawText(ellipsize(tx.paymentMethod, cellPaint, 54f), colMethod, rowTextY, cellPaint)
                    canvas.drawText(if (entry.isContinuation) "-" else "$itemQty", colQty, rowTextY, cellRightPaint)
                    canvas.drawText(
                        if (entry.isContinuation) "-" else formatRupiah(tx.totalAmount),
                        colTotalRight,
                        rowTextY,
                        cellRightPaint
                    )
                    y += rowH

                    if (entry.itemsSlice.isNotEmpty()) {
                        val itemBulletX = MARGIN + 34f
                        val itemQtyPriceRight = MARGIN + 432f
                        entry.itemsSlice.forEach { lineItem ->
                            val subTextY = y + 11f
                            val lineSub = if (lineItem.subtotal > 0.0) lineItem.subtotal else lineItem.unitPrice * lineItem.quantity
                            canvas.drawText(
                                ellipsize("• ${lineItem.productName.ifBlank { "Produk" }}", itemSubPaint, 265f),
                                itemBulletX,
                                subTextY,
                                itemSubPaint
                            )
                            canvas.drawText(
                                "${lineItem.quantity} x ${formatRupiah(lineItem.unitPrice)}",
                                itemQtyPriceRight,
                                subTextY,
                                itemSubRightPaint
                            )
                            canvas.drawText(
                                formatRupiah(lineSub),
                                colTotalRight,
                                subTextY,
                                itemSubRightPaint
                            )
                            y += NOTA_ITEM_ROW_H
                        }
                        y += NOTA_BLOCK_BOTTOM_PAD
                    }
                    canvas.drawLine(MARGIN, y, pageW - MARGIN, y, dividerPaint)
                }
            }
        }

        if (plan.showGrandTotal) {
            y += 12f
            val totalBoxRect = RectF(pageW - MARGIN - 245f, y, pageW - MARGIN, y + 66f)
            canvas.drawRoundRect(totalBoxRect, 6f, 6f, cardBgPaint)
            canvas.drawRoundRect(totalBoxRect, 6f, 6f, cardBorderPaint)
            val labelX = totalBoxRect.left + 12f
            val valX = totalBoxRect.right - 12f
            canvas.drawText("Subtotal Penjualan", labelX, y + 18f, metaPaint)
            canvas.drawText(formatRupiah(summary.totalSubtotal), valX, y + 18f, cellRightPaint)
            canvas.drawText("Diskon & Pajak", labelX, y + 34f, metaPaint)
            canvas.drawText(
                "-${formatRupiah(summary.totalDiscount)} / +${formatRupiah(summary.totalTax)}",
                valX,
                y + 34f,
                cellRightPaint
            )
            val boldTotalPaint = Paint(titlePaint).apply {
                color = Color.parseColor("#0B4F3F")
                textSize = 11f
            }
            val boldTotalValPaint = Paint(cellRightPaint).apply {
                color = Color.parseColor("#0B4F3F")
                textSize = 11f
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            }
            canvas.drawText("TOTAL PENJUALAN", labelX, y + 54f, boldTotalPaint)
            canvas.drawText(formatRupiah(summary.totalSales), valX, y + 54f, boldTotalValPaint)
            y += 78f
        }

        if (plan.itemRows.isNotEmpty()) {
            if (plan.showItemHeader) {
                canvas.drawText("RINCIAN PENJUALAN PER ITEM", MARGIN, y + 10f, sectionPaint)
                y += 18f
            }
            val itemHeaderRect = RectF(MARGIN, y, pageW - MARGIN, y + rowH)
            canvas.drawRoundRect(itemHeaderRect, 4f, 4f, tableHeaderBgPaint)

            val colNo = MARGIN + 6f
            val colName = MARGIN + 34f
            val colTxCount = MARGIN + 286f
            val colQty = MARGIN + 344f
            val colOmzet = MARGIN + 436f
            val colProfitRight = pageW - MARGIN - 8f

            val headerTextY = y + 14.5f
            canvas.drawText("No", colNo, headerTextY, tableHeaderTextPaint)
            canvas.drawText("Nama Item / Produk", colName, headerTextY, tableHeaderTextPaint)
            canvas.drawText("Nota", colTxCount, headerTextY, tableHeaderRightPaint)
            canvas.drawText("Qty", colQty, headerTextY, tableHeaderRightPaint)
            canvas.drawText("Omzet", colOmzet, headerTextY, tableHeaderRightPaint)
            canvas.drawText("Est. Laba", colProfitRight, headerTextY, tableHeaderRightPaint)
            y += rowH

            plan.itemRows.forEachIndexed { idx, item ->
                if (idx % 2 == 1) {
                    canvas.drawRect(MARGIN, y, pageW - MARGIN, y + rowH, zebraBgPaint)
                }
                val rowTextY = y + 14.5f
                canvas.drawText("${plan.itemStartNumber + idx}", colNo, rowTextY, cellPaint)
                canvas.drawText(ellipsize(item.productName, cellPaint, 224f), colName, rowTextY, cellPaint)
                canvas.drawText("${item.transactionCount}", colTxCount, rowTextY, cellRightPaint)
                canvas.drawText("${item.totalQuantity}", colQty, rowTextY, cellRightPaint)
                canvas.drawText(formatRupiah(item.totalRevenue), colOmzet, rowTextY, cellRightPaint)
                canvas.drawText(formatRupiah(item.estimatedProfit), colProfitRight, rowTextY, cellRightPaint)
                y += rowH
                canvas.drawLine(MARGIN, y, pageW - MARGIN, y, dividerPaint)
            }
        }

        // Footer on every page
        val footerY = pageH - 22f
        canvas.drawLine(MARGIN, footerY - 12f, pageW - MARGIN, footerY - 12f, dividerPaint)
        canvas.drawText("KasirKu • Laporan Penjualan (A4)", MARGIN, footerY, metaPaint)
        canvas.drawText("Halaman ${pageIndex + 1} dari $totalPages", pageW - MARGIN, footerY, metaRightPaint)
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "..."
        val targetW = (maxWidth - paint.measureText(ellipsis)).coerceAtLeast(10f)
        val count = paint.breakText(text, true, targetW, null).coerceAtLeast(1)
        return text.substring(0, count).trimEnd() + ellipsis
    }
}
