package com.example.util

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import com.example.data.model.ProductTransaction
import com.example.data.model.StoreProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.nio.charset.Charset
import java.util.UUID
import kotlin.math.roundToInt

data class PairedPrinterDevice(
    val name: String,
    val address: String
)

object ReceiptSharePrinterHelper {
    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    private const val RECEIPT_CANVAS_WIDTH = 540f
    private const val RECEIPT_PADDING = 28f

    fun shouldShowQueueNumber(tx: ProductTransaction, store: StoreProfile): Boolean {
        return store.posMode == "RESTO_ANTRIAN" && tx.queueNumber.isNotBlank()
    }

    fun buildReceiptText(
        tx: ProductTransaction,
        store: StoreProfile,
        widthChars: Int = if (store.printerPaperMm == 80L) 42 else 32
    ): String {
        val line = "-".repeat(widthChars)
        val sb = StringBuilder()
        sb.appendLine(store.storeName.ifBlank { "KasirKu Store" }.uppercase())
        if (store.tagline.isNotBlank()) sb.appendLine(store.tagline)
        if (store.address.isNotBlank()) sb.appendLine(store.address)
        if (store.phone.isNotBlank()) sb.appendLine("Telp: ${store.phone}")
        sb.appendLine(line)
        sb.appendLine("No. Nota : ${tx.invoiceNumber}")
        if (shouldShowQueueNumber(tx, store)) {
            sb.appendLine("Antrian  : ${tx.queueNumber}")
        }
        sb.appendLine("Tanggal  : ${formatDateTime(tx.epochMillis)}")
        sb.appendLine("Kasir    : ${tx.operatorName}")
        sb.appendLine("Pelanggan: ${tx.contactName}")
        sb.appendLine("Metode   : ${tx.paymentMethod}")
        sb.appendLine(line)
        tx.items.forEach { item ->
            sb.appendLine(item.productName)
            val qtyLine = "  ${item.quantity} x ${formatRupiah(item.unitPrice)}"
            val subStr = formatRupiah(item.subtotal)
            val spaces = (widthChars - qtyLine.length - subStr.length).coerceAtLeast(1)
            sb.appendLine(qtyLine + " ".repeat(spaces) + subStr)
        }
        sb.appendLine(line)
        sb.appendLine(alignTwoCols("Subtotal", formatRupiah(tx.subtotal), widthChars))
        if (tx.discountAmount > 0) {
            sb.appendLine(alignTwoCols("Diskon", "-${formatRupiah(tx.discountAmount)}", widthChars))
        }
        if (tx.taxAmount > 0) {
            sb.appendLine(alignTwoCols("Pajak", formatRupiah(tx.taxAmount), widthChars))
        }
        sb.appendLine(alignTwoCols("TOTAL", formatRupiah(tx.totalAmount), widthChars))
        sb.appendLine(alignTwoCols("Bayar", formatRupiah(tx.paidAmount), widthChars))
        sb.appendLine(alignTwoCols("Kembali", formatRupiah(tx.changeAmount), widthChars))
        sb.appendLine(line)
        if (store.receiptFooter.isNotBlank()) {
            sb.appendLine(store.receiptFooter)
        }
        return sb.toString()
    }

    private fun alignTwoCols(left: String, right: String, width: Int): String {
        val spaces = (width - left.length - right.length).coerceAtLeast(1)
        return left + " ".repeat(spaces) + right
    }

    fun sendReceiptViaWhatsApp(context: Context, phoneRaw: String, receiptText: String): Boolean {
        return try {
            val cleanPhone = normalizeIndonesianPhone(phoneRaw)
            val encoded = URLEncoder.encode(receiptText, "UTF-8")
            val intent = if (cleanPhone.isNotBlank()) {
                Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$cleanPhone?text=$encoded"))
            } else {
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, receiptText)
                    setPackage("com.whatsapp")
                }
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w("Share", "WhatsApp intent failed, falling back to chooser", e)
            sharePlainText(context, receiptText, "Kirim Nota via WhatsApp / Aplikasi")
            false
        }
    }

    fun shareReceiptAsPdf(
        context: Context,
        tx: ProductTransaction,
        store: StoreProfile
    ): Result<Unit> {
        return try {
            val file = generateReceiptPdfFile(context, tx, store)
            shareFile(context, file, "application/pdf", "Bagikan Nota PDF")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("ReceiptPdf", "Failed sharing PDF receipt", e)
            Result.failure(e)
        }
    }

    fun shareReceiptAsImage(
        context: Context,
        tx: ProductTransaction,
        store: StoreProfile
    ): Result<Unit> {
        return try {
            val file = generateReceiptImageFile(context, tx, store)
            shareFile(context, file, "image/png", "Kirim Nota Gambar")
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e("ReceiptImg", "Failed sharing image receipt", e)
            Result.failure(e)
        }
    }

    fun generateReceiptPdfFile(
        context: Context,
        tx: ProductTransaction,
        store: StoreProfile
    ): File {
        val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
        val safeName = tx.invoiceNumber.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "nota" }
        val outFile = File(dir, "nota_${safeName}_${System.currentTimeMillis()}.pdf")

        val logoBitmap = loadReceiptLogoBitmap(context)
        val signatureBitmap = loadSignatureBitmap(context)
        val totalHeight = drawReceipt(
            canvas = null,
            tx = tx,
            store = store,
            logoBitmap = logoBitmap,
            signatureBitmap = signatureBitmap
        ).roundToInt().coerceAtLeast(360)

        val pdfDocument = PdfDocument()
        try {
            val pageInfo = PdfDocument.PageInfo.Builder(
                RECEIPT_CANVAS_WIDTH.roundToInt(),
                totalHeight,
                1
            ).create()
            val page = pdfDocument.startPage(pageInfo)
            drawReceipt(
                canvas = page.canvas,
                tx = tx,
                store = store,
                logoBitmap = logoBitmap,
                signatureBitmap = signatureBitmap
            )
            pdfDocument.finishPage(page)
            FileOutputStream(outFile).use { out ->
                pdfDocument.writeTo(out)
            }
        } finally {
            pdfDocument.close()
            logoBitmap?.recycle()
            signatureBitmap?.recycle()
        }
        return outFile
    }

    fun generateReceiptImageFile(
        context: Context,
        tx: ProductTransaction,
        store: StoreProfile
    ): File {
        val dir = File(context.cacheDir, "receipts").apply { mkdirs() }
        val safeName = tx.invoiceNumber.replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "nota" }
        val outFile = File(dir, "nota_${safeName}_${System.currentTimeMillis()}.png")

        val logoBitmap = loadReceiptLogoBitmap(context)
        val signatureBitmap = loadSignatureBitmap(context)
        val scale = 1.5f
        val contentHeight = drawReceipt(
            canvas = null,
            tx = tx,
            store = store,
            logoBitmap = logoBitmap,
            signatureBitmap = signatureBitmap
        )
        val bitmapWidth = (RECEIPT_CANVAS_WIDTH * scale).roundToInt()
        val bitmapHeight = (contentHeight * scale).roundToInt().coerceAtLeast(480)
        val bitmap = Bitmap.createBitmap(bitmapWidth, bitmapHeight, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.scale(scale, scale)
            drawReceipt(
                canvas = canvas,
                tx = tx,
                store = store,
                logoBitmap = logoBitmap,
                signatureBitmap = signatureBitmap
            )
            FileOutputStream(outFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } finally {
            bitmap.recycle()
            logoBitmap?.recycle()
            signatureBitmap?.recycle()
        }
        return outFile
    }

    internal fun measureReceiptHeight(
        tx: ProductTransaction,
        store: StoreProfile,
        logoBitmap: Bitmap? = null,
        signatureBitmap: Bitmap? = null
    ): Float = drawReceipt(
        canvas = null,
        tx = tx,
        store = store,
        logoBitmap = logoBitmap,
        signatureBitmap = signatureBitmap
    )

    private fun loadReceiptLogoBitmap(context: Context): Bitmap? {
        val file = loadInternalAssetFile(context, "receipt_logo.jpg")
            ?: loadInternalAssetFile(context, "store_logo.jpg")
            ?: return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    private fun drawReceipt(
        canvas: Canvas?,
        tx: ProductTransaction,
        store: StoreProfile,
        logoBitmap: Bitmap?,
        signatureBitmap: Bitmap?
    ): Float {
        val width = RECEIPT_CANVAS_WIDTH
        val contentWidth = width - (RECEIPT_PADDING * 2)
        val centerX = width / 2f

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFFEFA")
        }
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C18")
            textSize = 21f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val subHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#41544C")
            textSize = 13f
            textAlign = Paint.Align.CENTER
        }
        val queueBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D6EFE6")
        }
        val queueTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
            textSize = 17f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#D5DFD9")
            strokeWidth = 1.5f
        }
        val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#41544C")
            textSize = 13.5f
            textAlign = Paint.Align.LEFT
        }
        val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C18")
            textSize = 13.5f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.RIGHT
        }
        val itemTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C18")
            textSize = 14.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        val itemQtyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#41544C")
            textSize = 13f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            textAlign = Paint.Align.LEFT
        }
        val totalLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#111C18")
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.LEFT
        }
        val totalValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0B4F3F")
            textSize = 18f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }

        // Pre-pass / single-pass Y calculation
        if (canvas != null) {
            canvas.drawRect(0f, 0f, width, 10000f, bgPaint)
        }

        var y = RECEIPT_PADDING

        if (logoBitmap != null) {
            val logoSize = 68f
            if (canvas != null) {
                val dest = RectF(centerX - logoSize / 2f, y, centerX + logoSize / 2f, y + logoSize)
                canvas.drawBitmap(logoBitmap, null, dest, null)
            }
            y += logoSize + 14f
        }

        val storeTitleLines = wrapText(store.storeName.ifBlank { "KasirKu Store" }.uppercase(), titlePaint, contentWidth)
        storeTitleLines.forEach { line ->
            y += 22f
            canvas?.drawText(line, centerX, y, titlePaint)
        }

        if (store.tagline.isNotBlank()) {
            wrapText(store.tagline, subHeaderPaint, contentWidth).forEach { line ->
                y += 17f
                canvas?.drawText(line, centerX, y, subHeaderPaint)
            }
        }
        if (store.address.isNotBlank()) {
            wrapText(store.address, subHeaderPaint, contentWidth).forEach { line ->
                y += 17f
                canvas?.drawText(line, centerX, y, subHeaderPaint)
            }
        }
        if (store.phone.isNotBlank()) {
            y += 17f
            canvas?.drawText("Telp: ${store.phone}", centerX, y, subHeaderPaint)
        }

        if (shouldShowQueueNumber(tx, store)) {
            y += 14f
            val qText = "NO. ANTRIAN: ${tx.queueNumber}"
            val textW = queueTextPaint.measureText(qText)
            val boxW = (textW + 36f).coerceAtMost(contentWidth)
            val boxH = 34f
            if (canvas != null) {
                val rect = RectF(centerX - boxW / 2f, y, centerX + boxW / 2f, y + boxH)
                canvas.drawRoundRect(rect, 10f, 10f, queueBgPaint)
                canvas.drawText(qText, centerX, y + 23f, queueTextPaint)
            }
            y += boxH
        }

        y += 16f
        canvas?.drawLine(RECEIPT_PADDING, y, width - RECEIPT_PADDING, y, dividerPaint)
        y += 14f

        val metaRows = listOf(
            "No. Nota" to tx.invoiceNumber,
            "Waktu" to formatDateTime(tx.epochMillis),
            "Kasir" to tx.operatorName,
            "Pelanggan" to tx.contactName,
            "Bayar" to tx.paymentMethod
        )
        metaRows.forEach { (k, v) ->
            y += 18f
            canvas?.drawText(k, RECEIPT_PADDING, y, labelPaint)
            canvas?.drawText(v, width - RECEIPT_PADDING, y, valuePaint)
        }

        y += 14f
        canvas?.drawLine(RECEIPT_PADDING, y, width - RECEIPT_PADDING, y, dividerPaint)
        y += 14f

        tx.items.forEach { item ->
            wrapText(item.productName, itemTitlePaint, contentWidth).forEach { line ->
                y += 18f
                canvas?.drawText(line, RECEIPT_PADDING, y, itemTitlePaint)
            }
            y += 17f
            canvas?.drawText("${item.quantity} x ${formatRupiah(item.unitPrice)}", RECEIPT_PADDING, y, itemQtyPaint)
            canvas?.drawText(formatRupiah(item.subtotal), width - RECEIPT_PADDING, y, valuePaint)
            y += 8f
        }

        y += 8f
        canvas?.drawLine(RECEIPT_PADDING, y, width - RECEIPT_PADDING, y, dividerPaint)
        y += 14f

        y += 18f
        canvas?.drawText("Subtotal", RECEIPT_PADDING, y, labelPaint)
        canvas?.drawText(formatRupiah(tx.subtotal), width - RECEIPT_PADDING, y, valuePaint)

        if (tx.discountAmount > 0) {
            y += 18f
            canvas?.drawText("Diskon", RECEIPT_PADDING, y, labelPaint)
            canvas?.drawText("-${formatRupiah(tx.discountAmount)}", width - RECEIPT_PADDING, y, valuePaint)
        }
        if (tx.taxAmount > 0) {
            y += 18f
            canvas?.drawText("Pajak", RECEIPT_PADDING, y, labelPaint)
            canvas?.drawText(formatRupiah(tx.taxAmount), width - RECEIPT_PADDING, y, valuePaint)
        }

        y += 26f
        canvas?.drawText("TOTAL", RECEIPT_PADDING, y, totalLabelPaint)
        canvas?.drawText(formatRupiah(tx.totalAmount), width - RECEIPT_PADDING, y, totalValuePaint)

        y += 20f
        canvas?.drawText("Dibayar", RECEIPT_PADDING, y, labelPaint)
        canvas?.drawText(formatRupiah(tx.paidAmount), width - RECEIPT_PADDING, y, valuePaint)

        y += 18f
        canvas?.drawText("Kembalian", RECEIPT_PADDING, y, labelPaint)
        canvas?.drawText(formatRupiah(tx.changeAmount), width - RECEIPT_PADDING, y, valuePaint)

        if (signatureBitmap != null) {
            y += 16f
            val sigH = 56f
            val aspect = if (signatureBitmap.height > 0) signatureBitmap.width.toFloat() / signatureBitmap.height.toFloat() else 2.2f
            val sigW = (sigH * aspect).coerceIn(80f, 180f)
            if (canvas != null) {
                val dest = RectF(centerX - sigW / 2f, y, centerX + sigW / 2f, y + sigH)
                canvas.drawBitmap(signatureBitmap, null, dest, null)
            }
            y += sigH
        }

        if (store.receiptFooter.isNotBlank()) {
            y += 16f
            canvas?.drawLine(RECEIPT_PADDING, y, width - RECEIPT_PADDING, y, dividerPaint)
            y += 12f
            wrapText(store.receiptFooter, subHeaderPaint, contentWidth).forEach { line ->
                y += 17f
                canvas?.drawText(line, centerX, y, subHeaderPaint)
            }
        }

        y += RECEIPT_PADDING
        return y
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        if (text.isBlank()) return emptyList()
        val result = mutableListOf<String>()
        text.split('\n').forEach { paragraph ->
            var remaining = paragraph.trim()
            if (remaining.isEmpty()) return@forEach
            while (remaining.isNotEmpty()) {
                val count = paint.breakText(remaining, true, maxWidth, null).coerceAtLeast(1)
                if (count >= remaining.length) {
                    result.add(remaining)
                    break
                }
                val slice = remaining.substring(0, count)
                val lastSpace = slice.lastIndexOf(' ')
                val splitAt = if (lastSpace > 0) lastSpace else count
                result.add(remaining.substring(0, splitAt).trimEnd())
                remaining = remaining.substring(splitAt).trimStart()
            }
        }
        return result
    }

    private fun shareFile(
        context: Context,
        file: File,
        mimeType: String,
        chooserTitle: String
    ) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    }

    fun sharePlainText(context: Context, text: String, title: String = "Bagikan Nota") {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(sendIntent, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun shareCacheFile(
        context: Context,
        subFolder: String,
        fileName: String,
        mimeType: String,
        content: String,
        chooserTitle: String,
        targetPackage: String? = null
    ): Result<Unit> {
        return try {
            val dir = File(context.cacheDir, subFolder).apply { mkdirs() }
            val file = File(dir, fileName)
            file.writeText(content, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, fileName)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (!targetPackage.isNullOrBlank()) {
                    setPackage(targetPackage)
                }
            }
            val finalIntent = if (targetPackage == null) {
                Intent.createChooser(intent, chooserTitle)
            } else {
                intent
            }.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(finalIntent)
            } catch (_: Exception) {
                val fallback = Intent.createChooser(
                    Intent(Intent.ACTION_SEND).apply {
                        type = mimeType
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, fileName)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    },
                    chooserTitle
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(fallback)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun normalizeIndonesianPhone(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        if (digits.isBlank()) return ""
        return when {
            digits.startsWith("0") -> "62" + digits.drop(1)
            digits.startsWith("62") -> digits
            else -> "62$digits"
        }
    }

    @SuppressLint("MissingPermission")
    fun getPairedBluetoothPrinters(context: Context): Result<List<PairedPrinterDevice>> {
        return try {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter: BluetoothAdapter? = manager?.adapter
            if (adapter == null) {
                return Result.failure(IllegalStateException("Perangkat tidak mendukung Bluetooth"))
            }
            if (!adapter.isEnabled) {
                return Result.failure(IllegalStateException("Bluetooth belum aktif. Aktifkan Bluetooth di perangkat."))
            }
            val devices: Set<BluetoothDevice> = adapter.bondedDevices ?: emptySet()
            val mapped = devices.map { device ->
                PairedPrinterDevice(
                    name = device.name ?: "Perangkat Bluetooth",
                    address = device.address
                )
            }.sortedBy { it.name }
            Result.success(mapped)
        } catch (e: SecurityException) {
            Result.failure(IllegalStateException("Izin Bluetooth diperlukan untuk melihat printer terpasang."))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun printEscPosReceipt(
        context: Context,
        printerAddress: String,
        receiptText: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (printerAddress.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Printer Bluetooth belum dipilih di Pengaturan Printer."))
        }
        try {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            val adapter = manager?.adapter
                ?: return@withContext Result.failure(IllegalStateException("Bluetooth tidak tersedia"))
            if (!adapter.isEnabled) {
                return@withContext Result.failure(IllegalStateException("Bluetooth tidak aktif"))
            }
            val device = adapter.getRemoteDevice(printerAddress)
            adapter.cancelDiscovery()
            val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
            socket.use { s ->
                s.connect()
                val out = s.outputStream
                out.write(byteArrayOf(0x1B, 0x40))
                out.write(byteArrayOf(0x1B, 0x61, 0x00))
                out.write(receiptText.toByteArray(Charset.forName("UTF-8")))
                out.write(byteArrayOf(0x0A, 0x0A, 0x0A))
                out.write(byteArrayOf(0x1D, 0x56, 0x01))
                out.flush()
            }
            Result.success(Unit)
        } catch (e: SecurityException) {
            Result.failure(IllegalStateException("Izin Bluetooth belum diberikan."))
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Gagal mencetak ke printer Bluetooth: ${e.localizedMessage ?: "koneksi terputus"}"))
        }
    }

    fun savePickedImageToInternal(context: Context, sourceUri: Uri, fileName: String): File? {
        return try {
            val dir = File(context.filesDir, "assets").apply { mkdirs() }
            val dest = File(dir, fileName)
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output)
                }
            }
            dest
        } catch (e: Exception) {
            Log.e("ImageSave", "Failed saving picked image", e)
            null
        }
    }

    fun saveBitmapToInternal(context: Context, bitmap: Bitmap, fileName: String): File? {
        return try {
            val dir = File(context.filesDir, "assets").apply { mkdirs() }
            val dest = File(dir, fileName)
            FileOutputStream(dest).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            dest
        } catch (e: Exception) {
            Log.e("BitmapSave", "Failed saving signature bitmap", e)
            null
        }
    }

    fun loadInternalAssetFile(context: Context, fileName: String): File? {
        val file = File(File(context.filesDir, "assets"), fileName)
        return if (file.exists()) file else null
    }

    fun loadSignatureBitmap(context: Context): Bitmap? {
        val file = loadInternalAssetFile(context, "signature.png") ?: return null
        return BitmapFactory.decodeFile(file.absolutePath)
    }
}
