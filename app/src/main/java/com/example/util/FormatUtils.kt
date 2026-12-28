package com.example.util

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val idLocale = Locale("id", "ID")
private val rupiahFormat: NumberFormat by lazy {
    NumberFormat.getNumberInstance(idLocale).apply {
        maximumFractionDigits = 0
        minimumFractionDigits = 0
    }
}

fun formatRupiah(amount: Double): String {
    val prefix = if (amount < 0) "-Rp " else "Rp "
    return prefix + rupiahFormat.format(kotlin.math.abs(amount).toLong())
}

fun formatNumber(value: Number): String = rupiahFormat.format(value.toLong())

fun formatDateTime(epochMillis: Long): String {
    val sdf = SimpleDateFormat("dd MMM yyyy, HH:mm", idLocale)
    return sdf.format(Date(epochMillis))
}

fun formatDateOnly(epochMillis: Long): String {
    val sdf = SimpleDateFormat("dd MMM yyyy", idLocale)
    return sdf.format(Date(epochMillis))
}

fun formatTimeOnly(epochMillis: Long): String {
    val sdf = SimpleDateFormat("HH:mm", idLocale)
    return sdf.format(Date(epochMillis))
}

fun formatPrintTimestamp(epochMillis: Long = System.currentTimeMillis()): String {
    val sdf = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US)
    return sdf.format(Date(epochMillis))
}

fun formatQueueCode(prefix: String, number: Long): String {
    val cleanPrefix = prefix.ifBlank { "A" }.uppercase(idLocale)
    return "$cleanPrefix-${number.toString().padStart(3, '0')}"
}

fun generateInvoiceNumber(txType: String): String {
    val code = when (txType) {
        "PENJUALAN" -> "INV"
        "RETUR_PENJUALAN" -> "RJL"
        "PEMBELIAN" -> "PO"
        "RETUR_PEMBELIAN" -> "RBL"
        else -> "TRX"
    }
    val sdf = SimpleDateFormat("yyMMdd-HHmmss", Locale.US)
    val suffix = (10..99).random()
    return "$code-${sdf.format(Date())}-$suffix"
}

fun isSameDay(millis: Long, targetCal: Calendar): Boolean {
    val c = Calendar.getInstance().apply { timeInMillis = millis }
    return c.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
        c.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)
}

fun isSameMonth(millis: Long, year: Int, monthZeroBased: Int): Boolean {
    val c = Calendar.getInstance().apply { timeInMillis = millis }
    return c.get(Calendar.YEAR) == year && c.get(Calendar.MONTH) == monthZeroBased
}

fun isSameYear(millis: Long, year: Int): Boolean {
    val c = Calendar.getInstance().apply { timeInMillis = millis }
    return c.get(Calendar.YEAR) == year
}

fun formatMonthYear(epochMillis: Long): String {
    val sdf = SimpleDateFormat("MMMM yyyy", idLocale)
    return sdf.format(Date(epochMillis))
}

fun endOfPeriodMillis(period: String, selectedMillis: Long): Long? {
    val c = Calendar.getInstance().apply { timeInMillis = selectedMillis }
    return when (period) {
        "HARIAN" -> {
            c.set(Calendar.HOUR_OF_DAY, 23)
            c.set(Calendar.MINUTE, 59)
            c.set(Calendar.SECOND, 59)
            c.set(Calendar.MILLISECOND, 999)
            c.timeInMillis
        }
        "BULANAN" -> {
            c.set(Calendar.DAY_OF_MONTH, c.getActualMaximum(Calendar.DAY_OF_MONTH))
            c.set(Calendar.HOUR_OF_DAY, 23)
            c.set(Calendar.MINUTE, 59)
            c.set(Calendar.SECOND, 59)
            c.set(Calendar.MILLISECOND, 999)
            c.timeInMillis
        }
        "TAHUNAN" -> {
            c.set(Calendar.MONTH, Calendar.DECEMBER)
            c.set(Calendar.DAY_OF_MONTH, 31)
            c.set(Calendar.HOUR_OF_DAY, 23)
            c.set(Calendar.MINUTE, 59)
            c.set(Calendar.SECOND, 59)
            c.set(Calendar.MILLISECOND, 999)
            c.timeInMillis
        }
        else -> null
    }
}

