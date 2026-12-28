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
import com.example.data.model.CashFlow
import com.example.data.model.Cashbox
import com.example.data.model.StoreProfile
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

data class CashFlowLedgerRow(
    val index: Int,
    val epochMillis: Long,
    val reference: String,
    val description: String,
    val cashboxName: String,
    val debit: Double,
    val credit: Double,
    val runningBalance: Double,
    val flow: CashFlow
)

data class CashFlowReportSummary(
    val period: String,
    val periodLabel: String,
    val cashboxFilterId: String,
    val cashboxFilterName: String,
    val generatedAtMillis: Long,
    val openingBalance: Double,
    val totalDebit: Double,
    val totalCredit: Double,
    val netChange: Double,
    val closingBalance: Double,
    val rows: List<CashFlowLedgerRow>,
    val selectedMillis: Long = generatedAtMillis
)

object CashFlowPdfHelper {
    const val A4_WIDTH_PT = 595
    const val A4_HEIGHT_PT = 842
    private const val MARGIN = 36f
    private const val FIRST_PAGE_ROWS = 16
    private const val NEXT_PAGE_ROWS = 28

    fun isDebitFlow(flowType: String): Boolean {
        return flowType == "IN" || flowType == "TRANSFER_IN"
    }

    fun summarizeCashFlow(
        flows: List<CashFlow>,
        cashboxes: List<Cashbox>,
        period: String = "BULANAN",
        cashboxId: String = "ALL",
        nowMillis: Long = System.currentTimeMillis(),
        generatedAtMillis: Long = nowMillis
    ): CashFlowReportSummary {
        val targetCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
        val targetYear = targetCal.get(Calendar.YEAR)
        val targetMonth = targetCal.get(Calendar.MONTH)
        val periodEnd = endOfPeriodMillis(period, nowMillis)

        val selectedBox = if (cashboxId == "ALL") null else cashboxes.firstOrNull { it.id == cashboxId }
        val filterName = selectedBox?.name ?: "Semua Cashbox"

        val periodLabel = when (period) {
            "HARIAN" -> "Harian (${formatDateOnly(nowMillis)})"
            "BULANAN" -> "Bulanan (${formatMonthYear(nowMillis)})"
            "TAHUNAN" -> "Tahunan ($targetYear)"
            else -> "Semua Periode"
        }

        val matchingFlows = flows
            .filter { flow ->
                val matchesBox = cashboxId == "ALL" || flow.cashboxId == cashboxId
                val matchesPeriod = when (period) {
                    "HARIAN" -> isSameDay(flow.epochMillis, targetCal)
                    "BULANAN" -> isSameMonth(flow.epochMillis, targetYear, targetMonth)
                    "TAHUNAN" -> isSameYear(flow.epochMillis, targetYear)
                    else -> true
                }
                matchesBox && matchesPeriod
            }
            .sortedBy { it.epochMillis }

        val netAfterPeriod = if (periodEnd == null) {
            0.0
        } else {
            flows
                .filter { flow ->
                    val matchesBox = cashboxId == "ALL" || flow.cashboxId == cashboxId
                    matchesBox && flow.epochMillis > periodEnd
                }
                .sumOf { flow ->
                    if (isDebitFlow(flow.flowType)) flow.amount else -flow.amount
                }
        }

        val totalDebit = matchingFlows
            .filter { isDebitFlow(it.flowType) }
            .sumOf { it.amount }
        val totalCredit = matchingFlows
            .filter { !isDebitFlow(it.flowType) }
            .sumOf { it.amount }
        val netChange = totalDebit - totalCredit

        val liveBalance = if (cashboxId == "ALL") {
            cashboxes.sumOf { it.balance }
        } else {
            selectedBox?.balance ?: (netChange + netAfterPeriod)
        }
        val closingBalance = liveBalance - netAfterPeriod
        val openingBalance = closingBalance - netChange

        var running = openingBalance
        val ledgerRows = matchingFlows.mapIndexed { idx, flow ->
            val debit = if (isDebitFlow(flow.flowType)) flow.amount else 0.0
            val credit = if (!isDebitFlow(flow.flowType)) flow.amount else 0.0
            running += (debit - credit)

            val descParts = mutableListOf<String>()
            if (flow.category.isNotBlank()) descParts.add(flow.category.trim())
            if (flow.note.isNotBlank()) descParts.add(flow.note.trim())
            val description = descParts.joinToString(" - ").ifBlank {
                when (flow.flowType) {
                    "IN" -> "Kas Masuk"
                    "OUT" -> "Kas Keluar"
                    "TRANSFER_IN" -> "Transfer Masuk"
                    "TRANSFER_OUT" -> "Transfer Keluar"
                    else -> "Mutasi Kas"
                }
            }

            CashFlowLedgerRow(
                index = idx + 1,
                epochMillis = flow.epochMillis,
                reference = flow.referenceId.ifBlank { flow.flowType },
                description = description,
                cashboxName = flow.cashboxName.ifBlank { "Kas Utama" },
                debit = debit,
                credit = credit,
                runningBalance = running,
                flow = flow
            )
        }

        return CashFlowReportSummary(
            period = period,
            periodLabel = periodLabel,
            cashboxFilterId = cashboxId,
            cashboxFilterName = filterName,
            generatedAtMillis = generatedAtMillis,
            openingBalance = openingBalance,
            totalDebit = totalDebit,
            totalCredit = totalCredit,
            netChange = netChange,
            closingBalance = closingBalance,
            rows = ledgerRows,
            selectedMillis = nowMillis
        )
    }

    internal fun paginateLedgerRows(rows: List<CashFlowLedgerRow>): List<List<CashFlowLedgerRow>> {
        if (rows.isEmpty()) return listOf(emptyList())
        val pages = mutableListOf<List<CashFlowLedgerRow>>()
        pages.add(rows.take(FIRST_PAGE_ROWS))
        var offset = FIRST_PAGE_ROWS
        while (offset < rows.size) {
            val end = (offset + NEXT_PAGE_ROWS).coerceAtMost(rows.size)
            pages.add(rows.subList(offset, end))
            offset = end
        }
        return pages
    }

    fun renderCashFlowA4PreviewBitmaps(
        summary: CashFlowReportSummary,
        store: StoreProfile,
        scale: Float = 1.5f
    ): List<Bitmap> {
        val pages = paginateLedgerRows(summary.rows)
        val totalPages = pages.size
        val bmpW = (A4_WIDTH_PT * scale).roundToInt()
        val bmpH = (A4_HEIGHT_PT * scale).roundToInt()

        return pages.mapIndexed { idx, pageRows ->
            val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            drawLedgerPageToCanvas(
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

    fun generateCashFlowA4PdfFile(
        context: Context,
        summary: CashFlowReportSummary,
        store: StoreProfile
    ): File {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val dateSlug = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(summary.selectedMillis))
        val outFile = File(dir, "laporan_arus_kas_${summary.period.lowercase()}_${dateSlug}_${System.currentTimeMillis()}.pdf")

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
        summary: CashFlowReportSummary,
        store: StoreProfile
    ) {
        val pages = paginateLedgerRows(summary.rows)
        val totalPages = pages.size
        pages.forEachIndexed { idx, pageRows ->
            val pageInfo = PdfDocument.PageInfo.Builder(
                A4_WIDTH_PT,
                A4_HEIGHT_PT,
                idx + 1
            ).create()
            val page = pdfDocument.startPage(pageInfo)
            drawLedgerPageToCanvas(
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

    fun shareCashFlowA4Pdf(
        context: Context,
        summary: CashFlowReportSummary,
        store: StoreProfile
    ): Result<Unit> {
        return try {
            val file = generateCashFlowA4PdfFile(context, summary, store)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Laporan Arus Kas - ${summary.periodLabel}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Bagikan Laporan Arus Kas PDF A4").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("CashFlowPdf", "Failed sharing cash flow A4 PDF", e)
            Result.failure(e)
        }
    }

    fun printCashFlowA4Pdf(
        context: Context,
        summary: CashFlowReportSummary,
        store: StoreProfile
    ): Result<Unit> {
        return try {
            val activity = context.findActivity()
                ?: return Result.failure(IllegalStateException("Halaman cetak sistem tidak tersedia."))
            val printManager = activity.getSystemService(Context.PRINT_SERVICE) as? PrintManager
                ?: return Result.failure(IllegalStateException("Layanan Print Android tidak tersedia."))

            val dateLabel = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(summary.selectedMillis))
            val jobName = "KasirKu_Arus_Kas_${summary.period}_$dateLabel"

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
                    val pageCount = paginateLedgerRows(summary.rows).size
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
                        callback.onWriteFailed(e.localizedMessage ?: "Gagal menulis dokumen PDF Arus Kas")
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
            Log.e("CashFlowPrint", "Failed printing cash flow A4 PDF", e)
            Result.failure(e)
        }
    }

    fun buildCashFlowCsv(summary: CashFlowReportSummary, store: StoreProfile): String {
        val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("id-ID"))
        return buildString {
            appendLine("LAPORAN ARUS KAS - ${store.storeName}")
            appendLine("Periode,${summary.periodLabel}")
            appendLine("Akun / Cashbox,${summary.cashboxFilterName}")
            appendLine("Saldo Awal,${summary.openingBalance.toLong()}")
            appendLine("Total Debet (Masuk),${summary.totalDebit.toLong()}")
            appendLine("Total Kredit (Keluar),${summary.totalCredit.toLong()}")
            appendLine("Saldo Akhir,${summary.closingBalance.toLong()}")
            appendLine()
            appendLine("No,Tanggal,Cashbox,Referensi,Keterangan,Debet,Kredit,Saldo")
            summary.rows.forEach { row ->
                val escDesc = row.description.replace("\"", "\"\"")
                val escBox = row.cashboxName.replace("\"", "\"\"")
                val escRef = row.reference.replace("\"", "\"\"")
                appendLine(
                    "${row.index},${dateFmt.format(Date(row.epochMillis))},\"$escBox\",\"$escRef\",\"$escDesc\",${row.debit.toLong()},${row.credit.toLong()},${row.runningBalance.toLong()}"
                )
            }
        }
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

    private fun drawLedgerPageToCanvas(
        canvas: Canvas,
        pageIndex: Int,
        totalPages: Int,
        pageRows: List<CashFlowLedgerRow>,
        summary: CashFlowReportSummary,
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
            color = Color.parseColor("#CBD6D0")
            style = Paint.Style.STROKE
            strokeWidth = 0.9f
        }
        val cardLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#4A5C55")
            textSize = 7.8f
        }
        val debitValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0E6B47")
            textSize = 10.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val creditValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#B3261E")
            textSize = 10.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val balanceValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
            textSize = 10.2f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
        }
        val headerTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 8f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val headerRightPaint = Paint(headerTextPaint).apply {
            textAlign = Paint.Align.RIGHT
        }
        val openingRowBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EAF2EE")
        }
        val totalRowBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E3EFE9")
        }
        val zebraBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F8FBFA")
        }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C18")
            textSize = 7.8f
        }
        val cellBoldPaint = Paint(cellPaint).apply {
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val cellSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#5A6B64")
            textSize = 6.8f
        }
        val numRightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C18")
            textSize = 7.6f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val numDebitRightPaint = Paint(numRightPaint).apply {
            color = Color.parseColor("#0E6B47")
        }
        val numCreditRightPaint = Paint(numRightPaint).apply {
            color = Color.parseColor("#B3261E")
        }
        val numBoldRightPaint = Paint(numRightPaint).apply {
            color = Color.parseColor("#0B4F3F")
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#CFD9D3")
            strokeWidth = 0.7f
        }
        val doubleLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
            strokeWidth = 1.2f
        }

        // Column X boundaries (accounting grid)
        val xLeft = MARGIN
        val xNoEnd = MARGIN + 24f
        val xDateEnd = MARGIN + 86f
        val xDescEnd = MARGIN + 286f
        val xDebitEnd = MARGIN + 365f
        val xCreditEnd = MARGIN + 444f
        val xRight = pageW - MARGIN // MARGIN + 523f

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

            canvas.drawText("LAPORAN KEUANGAN & ARUS KAS", xLeft, y, titlePaint)
            canvas.drawText("Periode: ${summary.periodLabel}", xRight, y, metaRightPaint)
            y += 12f
            canvas.drawText("Akun / Cashbox: ${summary.cashboxFilterName}", xLeft, y, metaPaint)
            canvas.drawText("Dicetak: ${formatDateTime(summary.generatedAtMillis)}", xRight, y, metaRightPaint)
            y += 14f

            // 4 Summary Cards: Saldo Awal | Total Debet | Total Kredit | Saldo Akhir
            val gap = 8f
            val boxW = (contentW - gap * 3f) / 4f
            val boxH = 44f
            val cards = listOf(
                Triple("SALDO AWAL", formatRupiah(summary.openingBalance), balanceValPaint),
                Triple("TOTAL DEBET (MASUK)", formatRupiah(summary.totalDebit), debitValPaint),
                Triple("TOTAL KREDIT (KELUAR)", formatRupiah(summary.totalCredit), creditValPaint),
                Triple("SALDO AKHIR", formatRupiah(summary.closingBalance), balanceValPaint)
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
                "${store.storeName.ifBlank { "KasirKu Store" }.uppercase()} — Lanjutan Laporan Arus Kas (${summary.periodLabel})",
                xLeft,
                y + 10f,
                metaPaint
            )
            canvas.drawText("Akun: ${summary.cashboxFilterName}", xRight, y + 10f, metaRightPaint)
            y += 18f
        }

        val headerH = 24f
        val tableTopY = y
        canvas.drawRect(xLeft, y, xRight, y + headerH, headerBgPaint)

        val hTextY = y + 15.5f
        canvas.drawText("No", xLeft + 5f, hTextY, headerTextPaint)
        canvas.drawText("Tanggal", xNoEnd + 4f, hTextY, headerTextPaint)
        canvas.drawText("Keterangan / Akun", xDateEnd + 5f, hTextY, headerTextPaint)
        canvas.drawText("Debet (Rp)", xDebitEnd - 5f, hTextY, headerRightPaint)
        canvas.drawText("Kredit (Rp)", xCreditEnd - 5f, hTextY, headerRightPaint)
        canvas.drawText("Saldo (Rp)", xRight - 5f, hTextY, headerRightPaint)
        y += headerH

        // Opening Balance Row on Page 1
        if (pageIndex == 0) {
            val openH = 21f
            canvas.drawRect(xLeft, y, xRight, y + openH, openingRowBgPaint)
            val oTextY = y + 13.5f
            canvas.drawText("-", xLeft + 8f, oTextY, cellBoldPaint)
            canvas.drawText("Awal", xNoEnd + 4f, oTextY, cellBoldPaint)
            canvas.drawText("Saldo Awal Periode (${summary.cashboxFilterName})", xDateEnd + 5f, oTextY, cellBoldPaint)
            canvas.drawText("-", xDebitEnd - 5f, oTextY, numRightPaint)
            canvas.drawText("-", xCreditEnd - 5f, oTextY, numRightPaint)
            canvas.drawText(formatNumberPlain(summary.openingBalance), xRight - 5f, oTextY, numBoldRightPaint)
            y += openH
            canvas.drawLine(xLeft, y, xRight, y, gridPaint)
        }

        val shortDateFmt = SimpleDateFormat("dd/MM HH:mm", Locale.forLanguageTag("id-ID"))
        val rowH = 24f

        if (pageRows.isEmpty()) {
            val emptyH = 34f
            canvas.drawText(
                "Belum ada mutasi arus kas pada periode ${summary.periodLabel}.",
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
                canvas.drawText(ellipsize(row.cashboxName, cellSubPaint, 58f), xNoEnd + 4f, subY, cellSubPaint)

                canvas.drawText(ellipsize(row.description, cellPaint, (xDescEnd - xDateEnd) - 10f), xDateEnd + 5f, mainY, cellPaint)
                canvas.drawText(
                    ellipsize("Ref: ${row.reference} • ${row.flow.operatorName.ifBlank { "Sistem" }}", cellSubPaint, (xDescEnd - xDateEnd) - 10f),
                    xDateEnd + 5f,
                    subY,
                    cellSubPaint
                )

                val debitText = if (row.debit > 0.0) formatNumberPlain(row.debit) else "-"
                val creditText = if (row.credit > 0.0) formatNumberPlain(row.credit) else "-"
                canvas.drawText(debitText, xDebitEnd - 5f, mainY + 2.5f, if (row.debit > 0.0) numDebitRightPaint else numRightPaint)
                canvas.drawText(creditText, xCreditEnd - 5f, mainY + 2.5f, if (row.credit > 0.0) numCreditRightPaint else numRightPaint)
                canvas.drawText(formatNumberPlain(row.runningBalance), xRight - 5f, mainY + 2.5f, numRightPaint)

                y += rowH
                canvas.drawLine(xLeft, y, xRight, y, gridPaint)
            }
        }

        // Total Row on the Last Page
        if (pageIndex == totalPages - 1) {
            val totH = 26f
            canvas.drawRect(xLeft, y, xRight, y + totH, totalRowBgPaint)
            canvas.drawLine(xLeft, y, xRight, y, doubleLinePaint)
            val tTextY = y + 16.5f
            canvas.drawText("TOTAL MUTASI & SALDO AKHIR", xDateEnd + 5f, tTextY, cellBoldPaint)
            canvas.drawText(formatNumberPlain(summary.totalDebit), xDebitEnd - 5f, tTextY, Paint(numDebitRightPaint).apply {
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            })
            canvas.drawText(formatNumberPlain(summary.totalCredit), xCreditEnd - 5f, tTextY, Paint(numCreditRightPaint).apply {
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            })
            canvas.drawText(formatNumberPlain(summary.closingBalance), xRight - 5f, tTextY, numBoldRightPaint)
            y += totH
            canvas.drawLine(xLeft, y, xRight, y, doubleLinePaint)
            canvas.drawLine(xLeft, y + 2.5f, xRight, y + 2.5f, doubleLinePaint)
        }

        val tableBottomY = y
        // Draw crisp vertical accounting grid lines
        listOf(xLeft, xNoEnd, xDateEnd, xDescEnd, xDebitEnd, xCreditEnd, xRight).forEach { colX ->
            canvas.drawLine(colX, tableTopY, colX, tableBottomY, gridPaint)
        }

        if (pageIndex == totalPages - 1) {
            val noteY = (tableBottomY + 20f).coerceAtMost(pageH - 72f)
            val statusStr = if (summary.netChange >= 0) "Surplus Arus Kas" else "Defisit Arus Kas"
            canvas.drawText(
                "Selisih Bersih (Debet - Kredit): ${formatRupiah(summary.netChange)} ($statusStr) • Total Entri: ${summary.rows.size} baris",
                xLeft,
                noteY,
                metaPaint
            )

            // Signature block at bottom right if space permits
            if (noteY + 52f < pageH - 36f) {
                val sigY = noteY + 18f
                canvas.drawText("Dibuat oleh,", xRight - 140f, sigY, metaPaint)
                canvas.drawLine(xRight - 140f, sigY + 30f, xRight - 10f, sigY + 30f, gridPaint)
                canvas.drawText(store.storeName.ifBlank { "Pemilik / Admin" }, xRight - 140f, sigY + 41f, cellSubPaint)
            }
        }

        // Footer on every page
        val footerY = pageH - 22f
        canvas.drawLine(xLeft, footerY - 12f, xRight, footerY - 12f, gridPaint)
        canvas.drawText("KasirKu • Laporan Keuangan & Arus Kas (Debet / Kredit)", xLeft, footerY, metaPaint)
        canvas.drawText("Halaman ${pageIndex + 1} dari $totalPages", xRight, footerY, metaRightPaint)
    }

    private fun formatNumberPlain(amount: Double): String {
        val isNeg = amount < 0.0
        val absRounded = kotlin.math.round(kotlin.math.abs(amount)).toLong()
        val formatted = String.format(Locale.US, "%,d", absRounded).replace(',', '.')
        return if (isNeg) "-$formatted" else formatted
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        val ellipsis = "..."
        val targetW = (maxWidth - paint.measureText(ellipsis)).coerceAtLeast(10f)
        val count = paint.breakText(text, true, targetW, null).coerceAtLeast(1)
        return text.substring(0, count).trimEnd() + ellipsis
    }
}
