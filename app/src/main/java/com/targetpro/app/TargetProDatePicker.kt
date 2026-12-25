package com.targetpro.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

private val targetProArabicDateFormatter = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale("ar", "EG"))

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
            ?: runCatching { LocalDate.parse(value, DateTimeFormatter.ofPattern("dd/MM/yyyy")) }.getOrNull()
    }
    val initialDate = selectedDate ?: LocalDate.now()
    val initialMillis = initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    LaunchedEffect(showPicker, initialMillis) {
        if (showPicker) datePickerState.selectedDateMillis = initialMillis
    }
    var monthMenuExpanded by remember { mutableStateOf(false) }
    var dayMenuExpanded by remember { mutableStateOf(false) }
    val pickerDate = datePickerState.selectedDateMillis?.let {
        Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()
    } ?: initialDate
    val pickerYearMonth = YearMonth.from(pickerDate)
    val arabicMonths = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")
    OutlinedButton(onClick = { showPicker = true }, modifier = modifier.fillMaxWidth()) {
        Text("$label: ${selectedDate?.format(targetProArabicDateFormatter) ?: "اختر التاريخ"}")
    }
    if (showPicker) {
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text("اختيار التاريخ") },
            text = {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
                        Text("حدد الشهر واليوم مباشرة أو استخدم التقويم.", style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.weight(1f)) {
                                OutlinedButton(onClick = { monthMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("الشهر: ${arabicMonths[pickerDate.monthValue - 1]}")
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
                            }
                            Box(Modifier.weight(1f)) {
                                OutlinedButton(onClick = { dayMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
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
                            }
                        }
                        Text("السنة: ${pickerDate.year}", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 6.dp))
                        DatePicker(state = datePickerState, showModeToggle = false)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                        onValueChange(picked.format(storageFormat))
                    }
                    showPicker = false
                }, enabled = datePickerState.selectedDateMillis != null) { Text("تأكيد") }
            },
            dismissButton = {
                Row {
                    if (allowClear && value.isNotBlank()) TextButton(onClick = { onValueChange(""); showPicker = false }) { Text("مسح") }
                    TextButton(onClick = { showPicker = false }) { Text("إلغاء") }
                }
            }
        )
    }
}
