package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.util.formatDateOnly
import com.example.util.formatMonthYear
import com.example.util.isSameDay
import com.example.util.isSameMonth
import com.example.util.isSameYear
import java.util.Calendar
import java.util.TimeZone

private val INDONESIAN_MONTHS_SHORT = listOf(
    "Jan", "Feb", "Mar", "Apr", "Mei", "Jun",
    "Jul", "Agu", "Sep", "Okt", "Nov", "Des"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportPeriodDateSelector(
    period: String,
    selectedMillis: Long,
    onSelectedMillisChange: (Long) -> Unit,
    subtitle: String? = null,
    testTagPrefix: String
) {
    if (period == "SEMUA") return

    var showDayPicker by remember { mutableStateOf(false) }
    var showMonthPicker by remember { mutableStateOf(false) }
    var showYearPicker by remember { mutableStateOf(false) }

    val nowCal = remember { Calendar.getInstance() }
    val curYear = nowCal.get(Calendar.YEAR)
    val curMonth = nowCal.get(Calendar.MONTH)

    val selCal = remember(selectedMillis) {
        Calendar.getInstance().apply { timeInMillis = selectedMillis }
    }
    val selYear = selCal.get(Calendar.YEAR)
    val selMonth = selCal.get(Calendar.MONTH)

    val isCurrentPeriod = when (period) {
        "HARIAN" -> isSameDay(selectedMillis, nowCal)
        "BULANAN" -> isSameMonth(selectedMillis, curYear, curMonth)
        "TAHUNAN" -> isSameYear(selectedMillis, curYear)
        else -> true
    }

    val titleText = when (period) {
        "HARIAN" -> formatDateOnly(selectedMillis)
        "BULANAN" -> formatMonthYear(selectedMillis)
        "TAHUNAN" -> "Tahun $selYear"
        else -> ""
    }

    val resetLabel = when (period) {
        "HARIAN" -> "Hari Ini"
        "BULANAN" -> "Bulan Ini"
        "TAHUNAN" -> "Tahun Ini"
        else -> "Sekarang"
    }

    val defaultBadge = when (period) {
        "HARIAN" -> "Hari Ini"
        "BULANAN" -> "Bulan Ini"
        "TAHUNAN" -> "Tahun Ini"
        else -> ""
    }

    val displaySubtitle = buildString {
        if (isCurrentPeriod && defaultBadge.isNotBlank()) append(defaultBadge)
        if (!subtitle.isNullOrBlank()) {
            if (isNotEmpty()) append(" • ")
            append(subtitle)
        }
        if (isEmpty()) {
            append(
                when (period) {
                    "HARIAN" -> "Ketuk untuk pilih tanggal"
                    "BULANAN" -> "Ketuk untuk pilih bulan"
                    "TAHUNAN" -> "Ketuk untuk pilih tahun"
                    else -> ""
                }
            )
        }
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = { onSelectedMillisChange(shiftPeriodMillis(period, selectedMillis, -1)) },
                modifier = Modifier.testTag("${testTagPrefix}_prev")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = when (period) {
                        "HARIAN" -> "Tanggal Sebelumnya"
                        "BULANAN" -> "Bulan Sebelumnya"
                        "TAHUNAN" -> "Tahun Sebelumnya"
                        else -> "Sebelumnya"
                    }
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clickable {
                        when (period) {
                            "HARIAN" -> showDayPicker = true
                            "BULANAN" -> showMonthPicker = true
                            "TAHUNAN" -> showYearPicker = true
                        }
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .testTag("${testTagPrefix}_open_picker")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.CalendarMonth,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = displaySubtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isCurrentPeriod) {
                    TextButton(
                        onClick = { onSelectedMillisChange(System.currentTimeMillis()) },
                        contentPadding = PaddingValues(horizontal = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("${testTagPrefix}_reset_today")
                    ) {
                        Text(resetLabel, style = MaterialTheme.typography.labelMedium)
                    }
                }
                IconButton(
                    onClick = { onSelectedMillisChange(shiftPeriodMillis(period, selectedMillis, 1)) },
                    modifier = Modifier.testTag("${testTagPrefix}_next")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = when (period) {
                            "HARIAN" -> "Tanggal Berikutnya"
                            "BULANAN" -> "Bulan Berikutnya"
                            "TAHUNAN" -> "Tahun Berikutnya"
                            else -> "Berikutnya"
                        }
                    )
                }
            }
        }
    }

    if (showDayPicker) {
        val initialUtc = remember(selectedMillis) { localDateToUtcMillis(selectedMillis) }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtc)
        DatePickerDialog(
            onDismissRequest = { showDayPicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { utcMillis ->
                            onSelectedMillisChange(utcDateToLocalMillis(utcMillis))
                        }
                        showDayPicker = false
                    },
                    modifier = Modifier.testTag("${testTagPrefix}_day_confirm")
                ) {
                    Text("Pilih")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDayPicker = false }) {
                    Text("Batal")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showMonthPicker) {
        MonthYearPickerDialog(
            initialYear = selYear,
            initialMonthZeroBased = selMonth,
            testTagPrefix = testTagPrefix,
            onDismiss = { showMonthPicker = false },
            onSelect = { year, monthZeroBased ->
                val cal = Calendar.getInstance().apply {
                    set(year, monthZeroBased, 1, 12, 0, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                onSelectedMillisChange(cal.timeInMillis)
                showMonthPicker = false
            }
        )
    }

    if (showYearPicker) {
        YearPickerDialog(
            initialYear = selYear,
            testTagPrefix = testTagPrefix,
            onDismiss = { showYearPicker = false },
            onSelect = { year ->
                val cal = Calendar.getInstance().apply {
                    set(year, Calendar.JANUARY, 1, 12, 0, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                onSelectedMillisChange(cal.timeInMillis)
                showYearPicker = false
            }
        )
    }
}

@Composable
private fun MonthYearPickerDialog(
    initialYear: Int,
    initialMonthZeroBased: Int,
    testTagPrefix: String,
    onDismiss: () -> Unit,
    onSelect: (year: Int, monthZeroBased: Int) -> Unit
) {
    var dialogYear by remember { mutableIntStateOf(initialYear) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pilih Bulan", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = { dialogYear -= 1 },
                        modifier = Modifier.testTag("${testTagPrefix}_month_year_prev")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Tahun Sebelumnya"
                        )
                    }
                    Text(
                        text = "$dialogYear",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = { dialogYear += 1 },
                        modifier = Modifier.testTag("${testTagPrefix}_month_year_next")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Tahun Berikutnya"
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (row in 0 until 4) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (col in 0 until 3) {
                                val monthIdx = row * 3 + col
                                val isSelected = dialogYear == initialYear && monthIdx == initialMonthZeroBased
                                if (isSelected) {
                                    Button(
                                        onClick = { onSelect(dialogYear, monthIdx) },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("${testTagPrefix}_month_${monthIdx + 1}")
                                    ) {
                                        Text(INDONESIAN_MONTHS_SHORT[monthIdx], fontWeight = FontWeight.Bold)
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = { onSelect(dialogYear, monthIdx) },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(0.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = MaterialTheme.colorScheme.onSurface
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("${testTagPrefix}_month_${monthIdx + 1}")
                                    ) {
                                        Text(INDONESIAN_MONTHS_SHORT[monthIdx])
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup")
            }
        }
    )
}

@Composable
private fun YearPickerDialog(
    initialYear: Int,
    testTagPrefix: String,
    onDismiss: () -> Unit,
    onSelect: (year: Int) -> Unit
) {
    var pageStartYear by remember { mutableIntStateOf(initialYear - 5) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pilih Tahun", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = { pageStartYear -= 12 },
                        modifier = Modifier.testTag("${testTagPrefix}_year_page_prev")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = "Rentang Tahun Sebelumnya"
                        )
                    }
                    Text(
                        text = "$pageStartYear - ${pageStartYear + 11}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = { pageStartYear += 12 },
                        modifier = Modifier.testTag("${testTagPrefix}_year_page_next")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = "Rentang Tahun Berikutnya"
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (row in 0 until 4) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (col in 0 until 3) {
                                val year = pageStartYear + row * 3 + col
                                val isSelected = year == initialYear
                                if (isSelected) {
                                    Button(
                                        onClick = { onSelect(year) },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(0.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("${testTagPrefix}_year_$year")
                                    ) {
                                        Text("$year", fontWeight = FontWeight.Bold)
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = { onSelect(year) },
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(0.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = MaterialTheme.colorScheme.onSurface
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("${testTagPrefix}_year_$year")
                                    ) {
                                        Text("$year")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Tutup")
            }
        }
    )
}

private fun shiftPeriodMillis(period: String, millis: Long, delta: Int): Long {
    val cal = Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 12)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    when (period) {
        "HARIAN" -> cal.add(Calendar.DAY_OF_MONTH, delta)
        "BULANAN" -> {
            cal.set(Calendar.DAY_OF_MONTH, 1)
            cal.add(Calendar.MONTH, delta)
        }
        "TAHUNAN" -> {
            cal.set(Calendar.DAY_OF_YEAR, 1)
            cal.add(Calendar.YEAR, delta)
        }
    }
    return cal.timeInMillis
}

private fun localDateToUtcMillis(localMillis: Long): Long {
    val localCal = Calendar.getInstance().apply { timeInMillis = localMillis }
    val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        clear()
        set(
            localCal.get(Calendar.YEAR),
            localCal.get(Calendar.MONTH),
            localCal.get(Calendar.DAY_OF_MONTH),
            0, 0, 0
        )
    }
    return utcCal.timeInMillis
}

private fun utcDateToLocalMillis(utcMillis: Long): Long {
    val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMillis }
    val localCal = Calendar.getInstance().apply {
        set(
            utcCal.get(Calendar.YEAR),
            utcCal.get(Calendar.MONTH),
            utcCal.get(Calendar.DAY_OF_MONTH),
            12, 0, 0
        )
        set(Calendar.MILLISECOND, 0)
    }
    return localCal.timeInMillis
}
