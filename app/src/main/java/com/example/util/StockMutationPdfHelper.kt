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
    val movementCount: Int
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
    val productSummaries: List<ProductStockMutationSummary>
)

object StockMutationPdfHelper {
    const val A4_WIDTH_PT = 595
    const val A4_HEIGHT_PT = 842
    private const val MARGIN = 36f
    private const val FIRST_PAGE_ROWS = 16
    private const val NEXT_PAGE_ROWS = 28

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
        nowMillis: Long = System.currentTimeMillis()
    ): StockMutationReportSummary {
        val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val curYear = nowCal.get(Calendar.YEAR)
        val curMonth = nowCal.get(Calendar.MONTH)

        val productById = products.associateBy { it.id }
        val selectedProduct = if (productId == "ALL") null else productById[productId]
        val filterName = selectedProduct?.name ?: "Semua Produk"

        val periodLabel = when (period) {
            "HARIAN" -> "Harian (${formatDateOnly(nowMillis)})"
            "BULANAN" -> "Bulanan (${SimpleDateFormat("MMMM yyyy", Locale.forLanguageTag("id-ID")).format(Date(nowMillis))})"
            "TAHUNAN" -> "Tahunan ($curYear)"
            else -> "Semua Periode"
        }

        val matchingTxs = transactions
            .filter { tx ->
                when (period) {
                    "HARIAN" -> isSameDay(tx.epochMillis, nowCal)
                    "BULANAN" -> isSameMonth(tx.epochMillis, curYear, curMonth)
                    "TAHUNAN" -> isSameYear(tx.epochMillis, curYear)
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
        val inByKey = mutableMapOf<String, Long>()
        val outByKey = mutableMapOf<String, Long>()
        val countByKey = mutableMapOf<String, Int>()
        val metaByKey = linkedMapOf<String, Triple<String, String, String>>() // id, name, unit

        products.forEach { p ->
            metaByKey[p.id] = Triple(p.id, p.name, p.unit.ifBlank { "Pcs" })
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

        val currentStockByKey = mutableMapOf<String, Long>()
        val openingStockByKey = mutableMapOf<String, Long>()
        metaByKey.forEach { (key, triple) ->
            val curr = productById[triple.first]?.stock ?: 0L
            val net = netPeriodDeltaByKey[key] ?: 0L
            currentStockByKey[key] = curr
            openingStockByKey[key] = (curr - net).coerceAtLeast(0L)
        }

        val runningByKey = openingStockByKey.toMutableMap()
        val rows = rawLines.mapIndexed { idx, raw ->
            val nextRunning = (runningByKey[raw.key] ?: 0L) + raw.delta
            runningByKey[raw.key] = nextRunning
            StockMutationRow(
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
        }

        val productSummaries = metaByKey.entries
            .mapNotNull { (key, triple) ->
                val totalIn = inByKey[key] ?: 0L
                val totalOut = outByKey[key] ?: 0L
                val movCount = countByKey[key] ?: 0
                val curr = currentStockByKey[key] ?: 0L
                if (productId != "ALL" && triple.first != productId) return@mapNotNull null
                if (productId == "ALL" && movCount == 0 && curr == 0L) return@mapNotNull null
                ProductStockMutationSummary(
                    productId = triple.first,
                    productName = triple.second,
                    unit = triple.third,
                    openingStock = openingStockByKey[key] ?: 0L,
                    totalIn = totalIn,
                    totalOut = totalOut,
                    netDelta = netPeriodDeltaByKey[key] ?: 0L,
                    currentStock = curr,
                    movementCount = movCount
                )
            }
            .sortedWith(
                compareByDescending<ProductStockMutationSummary> { it.totalIn + it.totalOut }
                    .thenByDescending { it.currentStock }
                    .thenBy { it.productName.lowercase(Locale.getDefault()) }
            )

        val totalIn = rows.sumOf { it.qtyIn }
        val totalOut = rows.sumOf { it.qtyOut }
        val netChange = totalIn - totalOut
        val totalCurrentStock = if (selectedProduct != null) {
            selectedProduct.stock
        } else {
            products.sumOf { it.stock }
        }
        val openingStock = (totalCurrentStock - netChange).coerceAtLeast(0L)

        return StockMutationReportSummary(
            period = period,
            periodLabel = periodLabel,
            productFilterId = productId,
            productFilterName = filterName,
            generatedAtMillis = nowMillis,
            openingStock = openingStock,
            totalIn = totalIn,
            totalOut = totalOut,
            netChange = netChange,
            totalCurrentStock = totalCurrentStock,
            rows = rows,
            productSummaries = productSummaries
        )
    }

    internal fun paginateMutationRows(rows: List<StockMutationRow>): List<List<StockMutationRow>> {
        if (rows.isEmpty()) return listOf(emptyList())
        val pages = mutableListOf<List<StockMutationRow>>()
        pages.add(rows.take(FIRST_PAGE_ROWS))
        var offset = FIRST_PAGE_ROWS
        while (offset < rows.size) {
            val end = (offset + NEXT_PAGE_ROWS).coerceAtMost(rows.size)
            pages.add(rows.subList(offset, end))
            offset = end
        }
        return pages
    }

    fun renderStockMutationA4PreviewBitmaps(
        summary: StockMutationReportSummary,
        store: StoreProfile,
        scale: Float = 1.5f
    ): List<Bitmap> {
        val pages = paginateMutationRows(summary.rows)
        val totalPages = pages.size
        val bmpW = (A4_WIDTH_PT * scale).roundToInt()
        val bmpH = (A4_HEIGHT_PT * scale).roundToInt()

        return pages.mapIndexed { idx, pageRows ->
            val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            drawMutationPageToCanvas(
                canvas = canvas,
                pageIndex = idx,
                totalPages = totalPages,
                pageRows = pageRows,
                summary = summary,
                store = store
            )
            bitmap
        }
    }

    fun generateStockMutationA4PdfFile(
        context: Context,
        summary: StockMutationReportSummary,
        store: StoreProfile
    ): File {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val dateSlug = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(summary.generatedAtMillis))
        val outFile = File(dir, "laporan_mutasi_stok_${summary.period.lowercase()}_${dateSlug}_${System.currentTimeMillis()}.pdf")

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
        summary: StockMutationReportSummary,
        store: StoreProfile
    ) {
        val pages = paginateMutationRows(summary.rows)
        val totalPages = pages.size
        pages.forEachIndexed { idx, pageRows ->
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
                pageRows = pageRows,
                summary = summary,
                store = store
            )
            pdfDocument.finishPage(page)
        }
    }

    fun shareStockMutationA4Pdf(
        context: Context,
        summary: StockMutationReportSummary,
        store: StoreProfile
    ): Result<Unit> {
        return try {
            val file = generateStockMutationA4PdfFile(context, summary, store)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Laporan Mutasi Stok - ${summary.periodLabel}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Bagikan Laporan Mutasi Stok PDF A4").apply {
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
        store: StoreProfile
    ): Result<Unit> {
        return try {
            val activity = context.findActivity()
                ?: return Result.failure(IllegalStateException("Halaman cetak sistem tidak tersedia."))
            val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                ?: return Result.failure(IllegalStateException("Layanan Print Android tidak tersedia."))

            val dateLabel = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(summary.generatedAtMillis))
            val jobName = "KasirKu_Mutasi_Stok_${summary.period}_$dateLabel"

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
                    val pageCount = paginateMutationRows(summary.rows).size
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

    fun buildStockMutationCsv(summary: StockMutationReportSummary, store: StoreProfile): String {
        val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("id-ID"))
        return buildString {
            appendLine("LAPORAN MUTASI STOK - ${store.storeName}")
            appendLine("Periode,${summary.periodLabel}")
            appendLine("Filter Produk,${summary.productFilterName}")
            appendLine("Stok Awal,${summary.openingStock}")
            appendLine("Stok Masuk,${summary.totalIn}")
            appendLine("Stok Keluar,${summary.totalOut}")
            appendLine("Stok Akhir,${summary.totalCurrentStock}")
            appendLine()
            appendLine("RIWAYAT MUTASI STOK")
            appendLine("No,Tanggal,No Nota,Jenis Transaksi,Nama Produk,Satuan,Masuk,Keluar,Saldo Stok Produk,Kontak")
            summary.rows.forEach { row ->
                val escProd = row.productName.replace("\"", "\"\"")
                val escContact = row.contactName.replace("\"", "\"\"")
                val escInv = row.invoiceNumber.replace("\"", "\"\"")
                appendLine(
                    "${row.index},${dateFmt.format(Date(row.epochMillis))},\"$escInv\",\"${row.typeLabel}\",\"$escProd\",\"${row.unit}\",${row.qtyIn},${row.qtyOut},${row.runningStock},\"$escContact\""
                )
            }
            appendLine()
            appendLine("REKAP PER PRODUK")
            appendLine("Nama Produk,Satuan,Stok Awal,Masuk,Keluar,Net,Stok Akhir,Jumlah Transaksi")
            summary.productSummaries.forEach { ps ->
                val escProd = ps.productName.replace("\"", "\"\"")
                appendLine(
                    "\"$escProd\",\"${ps.unit}\",${ps.openingStock},${ps.totalIn},${ps.totalOut},${ps.netDelta},${ps.currentStock},${ps.movementCount}"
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
        pageRows: List<StockMutationRow>,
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
            textSize = 8.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerRightPaint = Paint(headerTextPaint).apply {
            textAlign = Paint.Align.RIGHT
        }
        val zebraBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F9FBFA")
        }
        val totalRowBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E6F2ED")
        }
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#C7D3CC")
            strokeWidth = 0.7f
        }
        val doubleLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
            strokeWidth = 1.4f
        }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C18")
            textSize = 8.4f
        }
        val cellBoldPaint = Paint(cellPaint).apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cellSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#556960")
            textSize = 7.3f
        }
        val numRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C18")
            textSize = 8.4f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val numBoldRightPaint = Paint(numRightPaint).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val numInRightPaint = Paint(numRightPaint).apply {
            color = Color.parseColor("#15803D")
        }
        val numOutRightPaint = Paint(numRightPaint).apply {
            color = Color.parseColor("#DC2626")
        }

        val xLeft = MARGIN
        val xNoEnd = MARGIN + 24f
        val xDateEnd = MARGIN + 90f
        val xProdEnd = MARGIN + 336f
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

            canvas.drawText("LAPORAN MUTASI STOK", xLeft, y, titlePaint)
            canvas.drawText("Periode: ${summary.periodLabel}", xRight, y, metaRightPaint)
            y += 12f
            canvas.drawText("Filter Produk: ${summary.productFilterName}", xLeft, y, metaPaint)
            canvas.drawText("Dicetak: ${formatDateTime(summary.generatedAtMillis)}", xRight, y, metaRightPaint)
            y += 14f

            val gap = 8f
            val boxW = (contentW - gap * 3f) / 4f
            val boxH = 44f
            val cards = listOf(
                Triple("STOK AWAL", "${summary.openingStock} unit", balValPaint),
                Triple("STOK MASUK (+)", "+${summary.totalIn} unit", inValPaint),
                Triple("STOK KELUAR (-)", "-${summary.totalOut} unit", outValPaint),
                Triple("STOK AKHIR", "${summary.totalCurrentStock} unit", balValPaint)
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
                "${store.storeName.ifBlank { "KasirKu Store" }.uppercase()} — Lanjutan Laporan Mutasi Stok (${summary.periodLabel})",
                xLeft,
                y + 10f,
                metaPaint
            )
            canvas.drawText("Produk: ${summary.productFilterName}", xRight, y + 10f, metaRightPaint)
            y += 18f
        }

        val headerH = 24f
        val tableTopY = y
        canvas.drawRect(xLeft, y, xRight, y + headerH, headerBgPaint)

        val hTextY = y + 15.5f
        canvas.drawText("No", xLeft + 5f, hTextY, headerTextPaint)
        canvas.drawText("Tanggal", xNoEnd + 4f, hTextY, headerTextPaint)
        canvas.drawText("Produk / Transaksi", xDateEnd + 5f, hTextY, headerTextPaint)
        canvas.drawText("Masuk", xInEnd - 5f, hTextY, headerRightPaint)
        canvas.drawText("Keluar", xOutEnd - 5f, hTextY, headerRightPaint)
        canvas.drawText("Saldo", xRight - 5f, hTextY, headerRightPaint)
        y += headerH

        val shortDateFmt = SimpleDateFormat("dd/MM HH:mm", Locale.forLanguageTag("id-ID"))
        val rowH = 24f

        if (pageRows.isEmpty()) {
            val emptyH = 34f
            canvas.drawText(
                "Belum ada mutasi stok pada periode ${summary.periodLabel}.",
                xDateEnd + 5f,
                y + 20f,
                metaPaint
            )
            y += emptyH
            canvas.drawLine(xLeft, y, xRight, y, gridPaint)
        } else {
            pageRows.forEachIndexed { idx, row ->
                if (idx % 2 == 1) {
                    canvas.drawRect(xLeft, y, xRight, y + rowH, zebraBgPaint)
                }
                val mainY = y + 11.5f
                val subY = y + 20f

                canvas.drawText("${row.index}", xLeft + 5f, mainY, cellPaint)
                canvas.drawText(shortDateFmt.format(Date(row.epochMillis)), xNoEnd + 4f, mainY, cellPaint)
                canvas.drawText(ellipsize(row.typeLabel, cellSubPaint, 62f), xNoEnd + 4f, subY, cellSubPaint)

                canvas.drawText(ellipsize(row.productName, cellPaint, (xProdEnd - xDateEnd) - 10f), xDateEnd + 5f, mainY, cellPaint)
                canvas.drawText(
                    ellipsize("${row.invoiceNumber} • ${row.contactName}", cellSubPaint, (xProdEnd - xDateEnd) - 10f),
                    xDateEnd + 5f,
                    subY,
                    cellSubPaint
                )

                val inText = if (row.qtyIn > 0L) "+${row.qtyIn}" else "-"
                val outText = if (row.qtyOut > 0L) "-${row.qtyOut}" else "-"
                canvas.drawText(inText, xInEnd - 5f, mainY + 2.5f, if (row.qtyIn > 0L) numInRightPaint else numRightPaint)
                canvas.drawText(outText, xOutEnd - 5f, mainY + 2.5f, if (row.qtyOut > 0L) numOutRightPaint else numRightPaint)
                canvas.drawText("${row.runningStock}", xRight - 5f, mainY + 2.5f, numRightPaint)

                y += rowH
                canvas.drawLine(xLeft, y, xRight, y, gridPaint)
            }
        }

        if (pageIndex == totalPages - 1) {
            val totH = 26f
            canvas.drawRect(xLeft, y, xRight, y + totH, totalRowBgPaint)
            canvas.drawLine(xLeft, y, xRight, y, doubleLinePaint)
            val tTextY = y + 16.5f
            canvas.drawText("TOTAL MUTASI & STOK SAAT INI", xDateEnd + 5f, tTextY, cellBoldPaint)
            canvas.drawText("+${summary.totalIn}", xInEnd - 5f, tTextY, Paint(numInRightPaint).apply {
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            })
            canvas.drawText("-${summary.totalOut}", xOutEnd - 5f, tTextY, Paint(numOutRightPaint).apply {
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            })
            canvas.drawText("${summary.totalCurrentStock}", xRight - 5f, tTextY, numBoldRightPaint)
            y += totH
            canvas.drawLine(xLeft, y, xRight, y, doubleLinePaint)
            canvas.drawLine(xLeft, y + 2.5f, xRight, y + 2.5f, doubleLinePaint)
        }

        val tableBottomY = y
        listOf(xLeft, xNoEnd, xDateEnd, xProdEnd, xInEnd, xOutEnd, xRight).forEach { colX ->
            canvas.drawLine(colX, tableTopY, colX, tableBottomY, gridPaint)
        }

        if (pageIndex == totalPages - 1) {
            val noteY = (tableBottomY + 20f).coerceAtMost(pageH - 60f)
            val netPrefix = if (summary.netChange >= 0L) "+${summary.netChange}" else "${summary.netChange}"
            canvas.drawText(
                "Selisih Bersih (Masuk - Keluar): $netPrefix unit • Total Entri: ${summary.rows.size} baris • Varian Aktif: ${summary.productSummaries.size}",
                xLeft,
                noteY,
                metaPaint
            )
        }

        val footerY = pageH - 22f
        canvas.drawLine(xLeft, footerY - 12f, xRight, footerY - 12f, gridPaint)
        canvas.drawText("KasirKu • Laporan Mutasi Stok", xLeft, footerY, metaPaint)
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
