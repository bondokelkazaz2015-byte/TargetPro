package com.targetpro.app

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val targetProArabicDateFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("ar", "EG"))

/** Formats stored dates for every user-facing date label without changing persisted values. */
fun targetProDisplayDate(value: String, storageFormat: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE): String {
    val clean = value.trim()
    if (clean.isBlank()) return ""
    val date = runCatching { LocalDate.parse(clean, storageFormat) }.getOrNull()
        ?: runCatching { LocalDate.parse(clean) }.getOrNull()
        ?: runCatching { LocalDate.parse(clean, DateTimeFormatter.ofPattern("dd/MM/yyyy")) }.getOrNull()
        ?: runCatching { LocalDate.parse(clean, DateTimeFormatter.ofPattern("d/M/yyyy")) }.getOrNull()
        ?: runCatching { LocalDateTime.parse(clean).toLocalDate() }.getOrNull()
    return date?.format(targetProArabicDateFormatter) ?: clean
}

/**
 * Shared calendar date field. Values stay in the app's existing storage format;
 * only the user-facing label is localized with the Arabic month name.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TargetProDatePickerField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    storageFormat: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE,
    allowClear: Boolean = false
) {
    var showPicker by remember { mutableStateOf(false) }
    val selectedDate = remember(value, storageFormat) {
        runCatching { LocalDate.parse(value, storageFormat) }.getOrNull()
            ?: runCatching { LocalDate.parse(value) }.getOrNull()
    }
    val initialMillis = (selectedDate ?: LocalDate.now())
        .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    androidx.compose.runtime.LaunchedEffect(initialMillis) { datePickerState.selectedDateMillis = initialMillis }
    val displayDate = selectedDate?.format(targetProArabicDateFormatter) ?: "اختر التاريخ"
    var monthMenuExpanded by remember { mutableStateOf(false) }
    var dayMenuExpanded by remember { mutableStateOf(false) }
    val pickerDate = datePickerState.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() } ?: (selectedDate ?: LocalDate.now())
    val pickerYearMonth = YearMonth.from(pickerDate)
    val arabicMonths = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")

    OutlinedButton(onClick = { showPicker = true }, modifier = modifier.fillMaxWidth()) {
        Text("$label: $displayDate")
    }

    if (showPicker) {
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        onValueChange(picked.format(storageFormat))
                    }
                    showPicker = false
                }, enabled = datePickerState.selectedDateMillis != null) {
                    Text("تأكيد")
                }
            },
            dismissButton = {
                androidx.compose.foundation.layout.Row {
                    if (allowClear && value.isNotBlank()) {
                        TextButton(onClick = { onValueChange(""); showPicker = false }) { Text("مسح") }
                    }
                    TextButton(onClick = { showPicker = false }) { Text("إلغاء") }
                }
            }
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                androidx.compose.foundation.layout.Column {
                    androidx.compose.material3.OutlinedButton(onClick = { monthMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("الشهر: ${arabicMonths[pickerDate.monthValue - 1]} ${pickerDate.year}")
                    }
                    DropdownMenu(expanded = monthMenuExpanded, onDismissRequest = { monthMenuExpanded = false }) {
                        arabicMonths.forEachIndexed { index, monthName ->
                            DropdownMenuItem(text = { Text(monthName) }, onClick = {
                                val targetMonth = YearMonth.of(pickerDate.year, index + 1)
                                val targetDate = targetMonth.atDay(pickerDate.dayOfMonth.coerceAtMost(targetMonth.lengthOfMonth()))
                                datePickerState.selectedDateMillis = targetDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                                monthMenuExpanded = false
                            })
                        }
                    }
                    androidx.compose.material3.OutlinedButton(onClick = { dayMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("اليوم: ${pickerDate.dayOfMonth}")
                    }
                    DropdownMenu(expanded = dayMenuExpanded, onDismissRequest = { dayMenuExpanded = false }) {
                        (1..pickerYearMonth.lengthOfMonth()).forEach { day ->
                            DropdownMenuItem(text = { Text(day.toString()) }, onClick = {
                                val targetDate = pickerYearMonth.atDay(day)
                                datePickerState.selectedDateMillis = targetDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                                dayMenuExpanded = false
                            })
                        }
                    }
                    DatePicker(state = datePickerState, showModeToggle = false)
                }
            }
        }
    }
}
