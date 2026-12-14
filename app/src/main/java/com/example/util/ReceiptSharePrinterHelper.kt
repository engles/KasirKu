package com.example.util

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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

data class PairedPrinterDevice(
    val name: String,
    val address: String
)

object ReceiptSharePrinterHelper {
    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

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
        if (tx.queueNumber.isNotBlank()) {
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

    fun sendReceiptViaSms(context: Context, phoneRaw: String, receiptText: String): Boolean {
        return try {
            val smsUri = Uri.parse("smsto:${phoneRaw.trim()}")
            val intent = Intent(Intent.ACTION_SENDTO, smsUri).apply {
                putExtra("sms_body", receiptText)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w("Share", "SMS intent failed", e)
            sharePlainText(context, receiptText, "Kirim Nota via SMS")
            false
        }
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
                // ESC/POS Initialize printer
                out.write(byteArrayOf(0x1B, 0x40))
                // Align left & normal font
                out.write(byteArrayOf(0x1B, 0x61, 0x00))
                out.write(receiptText.toByteArray(Charset.forName("UTF-8")))
                // Feed 3 lines & partial cut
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
