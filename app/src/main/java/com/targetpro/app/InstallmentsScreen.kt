package com.targetpro.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import kotlinx.coroutines.launch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

private data class InstallmentEntry(
    val customer: String,
    val phone: String,
    val dueDate: LocalDate,
    val amount: Double,
    val number: Int,
    val total: Int,
    val paid: Double = 0.0,
    val paymentLog: String = "",
    val loanType: String = "غير محدد",
    val principalAmount: Double = 0.0,
    val interestAmount: Double = 0.0,
    val openingBalance: Double = 0.0,
    val scheduleId: String = ""
) {
    val remaining: Double get() = (amount - paid).coerceAtLeast(0.0)
    val isPaid: Boolean get() = remaining < 0.005
}

private data class InstallmentArrearsSummary(
    val dueAmount: Double,
    val overdueCount: Int,
    val daysLate: Int
)

private fun installmentArrearsFor(
    entries: List<InstallmentEntry>,
    item: InstallmentEntry,
    today: LocalDate
): InstallmentArrearsSummary {
    val sameSchedule = entries.filter {
        it.customer.trim() == item.customer.trim() &&
            phoneDigits(it.phone).takeLast(10) == phoneDigits(item.phone).takeLast(10) &&
            installmentGroupKey(it) == installmentGroupKey(item) &&
            !it.isPaid &&
            !it.dueDate.isAfter(today)
    }
    val overdue = sameSchedule.filter { it.dueDate.isBefore(today) }
    val oldestOverdue = overdue.minOfOrNull { it.dueDate }
    return InstallmentArrearsSummary(
        dueAmount = sameSchedule.sumOf { it.remaining },
        overdueCount = overdue.size,
        daysLate = oldestOverdue?.let { ChronoUnit.DAYS.between(it, today).toInt() } ?: 0
    )
}

private fun installmentGroupKey(item: InstallmentEntry): String =
    item.scheduleId.takeIf { it.isNotBlank() } ?: (phoneDigits(item.phone).takeLast(10) + "|" + item.customer.trim().lowercase())

private fun latestInstallmentPaymentDate(item: InstallmentEntry): LocalDate? =
    item.paymentLog.split(";").mapNotNull { entry ->
        runCatching { LocalDate.parse(entry.substringBefore(":").trim()) }.getOrNull()
    }.maxOrNull()

private fun displayInstallmentPhone(value: String): String {
    var digits = phoneDigits(value)
    if (digits.startsWith("0020")) digits = digits.drop(4)
    else if (digits.startsWith("20")) digits = digits.drop(2)
    if (digits.startsWith("0")) digits = digits.drop(1)
    return if (digits.length == 10 && digits.startsWith("1")) "0$digits" else phoneDigits(value)
}

private val installmentDateFormat = DateTimeFormatter.ISO_LOCAL_DATE
private val installmentCycles = listOf("شهري", "ربع سنوي", "نصف سنوي", "سنوي", "دفعة واحدة")
private val installmentLoanTypes = listOf("القروض المضمنة", "القروض غير المضمنة", "القروض الزراعية", "القروض متناهية الصغر")
private fun cycleMonths(cycle: String): Long = when (cycle) {
    "ربع سنوي" -> 3L
    "نصف سنوي" -> 6L
    "سنوي" -> 12L
    else -> 1L
}
private fun money(value: Double) = String.format(java.util.Locale("en"), "%.2f", value)

private fun phoneDigits(value: String): String = normalizeDigits(value).filter { it in '0'..'9' }

private fun egyptianInternationalPhone(value: String): String? {
    var digits = phoneDigits(value)
    if (digits.startsWith("00")) digits = digits.drop(2)
    if (digits.startsWith("0")) digits = "20" + digits.drop(1)
    else if (digits.length == 10 && digits.startsWith("1")) digits = "20" + digits
    return digits.takeIf { it.length in 10..15 }
}

private fun openPhoneDialer(context: Context, value: String) {
    val digits = phoneDigits(value)
    if (digits.length !in 10..15) {
        Toast.makeText(context, "رقم الهاتف غير صحيح. راجع الرقم أولاً.", Toast.LENGTH_LONG).show()
        return
    }
    try {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", digits, null)))
    } catch (_: Exception) {
        Toast.makeText(context, "تعذر فتح شاشة الاتصال على الجهاز.", Toast.LENGTH_LONG).show()
    }
}

private fun openWhatsApp(context: Context, value: String) {
    val international = egyptianInternationalPhone(value)
    if (international == null) {
        Toast.makeText(context, "رقم الهاتف غير صحيح. أدخل رقمًا من 10 إلى 15 رقمًا.", Toast.LENGTH_LONG).show()
        return
    }
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$international")))
    } catch (_: Exception) {
        Toast.makeText(context, "تعذر فتح واتساب أو المتصفح. تأكد من وجود تطبيق مناسب.", Toast.LENGTH_LONG).show()
    }
}

fun searchInstallmentRecords(context: Context, query: String): List<List<String>> {
    val q = query.trim()
    if (q.isBlank()) return emptyList()
    return loadInstallments(context).filter { r ->
        listOf(r.customer, r.loanType, r.scheduleId, r.dueDate.toString()).any { it.contains(q, true) } || phoneMatchesSearch(r.phone, q)
    }.sortedBy { it.dueDate }.map { r ->
        listOf(r.customer, r.loanType, r.dueDate.toString(), money(r.remaining), r.phone, r.scheduleId)
    }
}

fun dashboardInstallmentAlerts(context: Context, daysAhead: Long = 7): List<List<String>> {
    val today = LocalDate.now()
    val end = today.plusDays(daysAhead.coerceAtLeast(0))
    return loadInstallments(context).filter { !it.isPaid && !it.dueDate.isAfter(end) }
        .sortedBy { it.dueDate }.map { item ->
            val state = when { item.dueDate.isBefore(today) -> "متأخر"; item.dueDate == today -> "مستحق اليوم"; else -> "قادم" }
            listOf(item.customer, item.phone, item.dueDate.toString(), money(item.remaining), state, item.loanType)
        }
}

private fun loadInstallments(context: Context): List<InstallmentEntry> {
    val raw = context.getSharedPreferences("target_pro_installments", Context.MODE_PRIVATE).getString("entries", "") ?: ""
    return raw.lines().mapNotNull { line ->
        val p = line.split("~")
        try {
            if (p.size < 6) return@mapNotNull null
            InstallmentEntry(
                p[0], p[1], LocalDate.parse(p[2]), p[3].toDouble(), p[4].toInt(), p[5].toInt(),
                if (p.size >= 7) p[6].toDoubleOrNull() ?: 0.0 else 0.0,
                if (p.size >= 8) p[7] else "",
                if (p.size >= 9) p[8] else "غير محدد",
                if (p.size >= 10) p[9].toDoubleOrNull() ?: 0.0 else 0.0,
                if (p.size >= 11) p[10].toDoubleOrNull() ?: 0.0 else 0.0,
                if (p.size >= 12) p[11].toDoubleOrNull() ?: 0.0 else 0.0,
                if (p.size >= 13) p[12] else ""
            )
        } catch (_: Exception) { null }
    }
}

fun deleteCustomerInstallmentRecords(context: Context, customerName: String, customerPhone: String): Int {
    val phoneKey = phoneDigits(customerPhone).takeLast(10)
    val current = loadInstallments(context)
    val kept = current.filterNot { item ->
        val itemPhone = phoneDigits(item.phone).takeLast(10)
        (phoneKey.isNotBlank() && (itemPhone == phoneKey || (itemPhone.isBlank() && item.customer.trim().equals(customerName.trim(), true)))) ||
            (phoneKey.isBlank() && item.customer.trim().equals(customerName.trim(), true))
    }
    val removed = current.size - kept.size
    if (removed > 0) {
        current.forEachIndexed { index, item -> cancelInstallmentReminder(context, installmentReminderId(index, item)) }
        if (!saveInstallments(context, kept)) {
            rescheduleOpenInstallmentReminders(context)
            return -1
        }
    }
    return removed
}
private fun saveInstallments(context: Context, entries: List<InstallmentEntry>): Boolean {
    val raw = entries.joinToString("\n") {
        "${it.customer.replace("~", " ").replace("\r", " ").replace("\n", " ")}~${it.phone.replace("~", " ").replace("\r", " ").replace("\n", " ")}~${it.dueDate.format(installmentDateFormat)}~${it.amount}~${it.number}~${it.total}~${it.paid}~${it.paymentLog.replace("~", " ").replace("\r", " ").replace("\n", " ")}~${it.loanType.replace("~", " ").replace("\r", " ").replace("\n", " ")}~${it.principalAmount}~${it.interestAmount}~${it.openingBalance}~${it.scheduleId.replace("~", " ").replace("\r", " ").replace("\n", " ")}"
    }
    val saved = context.getSharedPreferences("target_pro_installments", Context.MODE_PRIVATE).edit().putString("entries", raw).commit()
    if (saved) syncInstallmentReminders(context, entries)
    return saved
}

fun createDisbursedInstallmentSchedule(context: Context, customer: String, phone: String, loanType: String, installmentAmount: Double, cycle: String, firstDate: LocalDate, count: Int) {
    val entries = loadInstallments(context).toMutableList()
    val months = cycleMonths(cycle)
    // A one-time payment must always create exactly one entry, regardless of a stale or invalid count.
    val effectiveCount = if (cycle == "دفعة واحدة") 1 else count.coerceAtLeast(1)
    val scheduleId = UUID.randomUUID().toString()
    val generated = (0 until effectiveCount).map { index ->
        val due = if (cycle == "دفعة واحدة") firstDate else firstDate.plusMonths(months * index)
        InstallmentEntry(customer, phone, due, installmentAmount, index + 1, effectiveCount, loanType = loanType, scheduleId = scheduleId)
    }
    entries.addAll(generated)
    saveInstallments(context, entries)
}


data class LoanScheduleLine(
    val number: Int,
    val dueDate: LocalDate,
    val installment: Double,
    val principal: Double,
    val interest: Double,
    val openingBalance: Double,
    val remainingBalance: Double
)

data class LoanScheduleCalculation(
    val principal: Double,
    val annualRatePercent: Double,
    val durationMonths: Int,
    val cycle: String,
    val periodMonths: Int,
    val startDate: LocalDate,
    val firstInstallmentDate: LocalDate,
    val installmentAmount: Double,
    val totalInterest: Double,
    val totalPaid: Double,
    val rows: List<LoanScheduleLine>
)

fun calculateLoanSchedule(
    principal: Double,
    annualRatePercent: Double,
    durationMonths: Int,
    cycle: String,
    startDate: LocalDate,
    firstInstallmentDate: LocalDate
): LoanScheduleCalculation? {
    val periodMonths = when (cycle) {
        "شهري" -> 1
        "ربع سنوي" -> 3
        "نصف سنوي" -> 6
        "سنوي" -> 12
        else -> return null
    }
    if (principal <= 0.0 || annualRatePercent !in 0.0..100.0 ||
        durationMonths !in 1..600 || durationMonths % periodMonths != 0 ||
        firstInstallmentDate.isBefore(startDate)) return null
    val periods = durationMonths / periodMonths
    if (periods !in 1..600) return null
    val rate = (annualRatePercent / 100.0) * (periodMonths / 12.0)
    val payment = if (rate == 0.0) principal / periods else {
        val factor = Math.pow(1.0 + rate, -periods.toDouble())
        principal * rate / (1.0 - factor)
    }
    if (!payment.isFinite() || payment <= 0.0) return null
    var balance = principal
    val rows = (0 until periods).map { index ->
        val opening = balance
        val interest = opening * rate
        val principalPart = if (index == periods - 1) opening else (payment - interest).coerceIn(0.0, opening)
        val actualPayment = principalPart + interest
        balance = (opening - principalPart).coerceAtLeast(0.0)
        LoanScheduleLine(
            number = index + 1,
            dueDate = firstInstallmentDate.plusMonths(periodMonths.toLong() * index),
            installment = actualPayment,
            principal = principalPart,
            interest = interest,
            openingBalance = opening,
            remainingBalance = balance
        )
    }
    val totalInterest = rows.sumOf { it.interest }
    return LoanScheduleCalculation(
        principal, annualRatePercent, durationMonths, cycle, periodMonths,
        startDate, firstInstallmentDate, payment, totalInterest,
        principal + totalInterest, rows
    )
}

@Composable
fun LoanCalculatorScreen(modifier: Modifier = Modifier) {
    var principalText by remember { mutableStateOf("") }
    var durationText by remember { mutableStateOf("12") }
    var rateText by remember { mutableStateOf("0") }
    var cycle by remember { mutableStateOf("شهري") }
    var cycleMenu by remember { mutableStateOf(false) }
    var startDate by remember { mutableStateOf(LocalDate.now().format(installmentDateFormat)) }
    var firstDate by remember { mutableStateOf(LocalDate.now().plusMonths(1).format(installmentDateFormat)) }
    var showSchedule by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val principal = parseLocalizedDouble(principalText) ?: 0.0
    val duration = parseLocalizedInt(durationText) ?: 0
    val rate = parseLocalizedDouble(rateText) ?: -1.0
    val start = runCatching { LocalDate.parse(startDate, installmentDateFormat) }.getOrNull()
    val first = runCatching { LocalDate.parse(firstDate, installmentDateFormat) }.getOrNull()
    val calculation = if (start != null && first != null) calculateLoanSchedule(principal, rate, duration, cycle, start, first) else null
    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(16.dp)) {
        Text("حاسبة القروض الشخصية", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("أدخل بيانات القرض لتحصل على القسط وجدول السداد وإجمالي الفوائد والمبلغ المسدد.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(principalText, { principalText = normalizeDigits(it); error = "" }, label = { Text("مبلغ القرض / أصل التمويل (جنيه)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(durationText, { durationText = normalizeDigits(it).filter { ch -> ch.isDigit() }; error = "" }, label = { Text("مدة القرض بالشهور") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(rateText, { rateText = normalizeDigits(it); error = "" }, label = { Text("معدل الفائدة السنوي المتناقص (%)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Box {
            OutlinedButton(onClick = { cycleMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("دورية السداد: $cycle") }
            DropdownMenu(expanded = cycleMenu, onDismissRequest = { cycleMenu = false }) {
                listOf("شهري", "ربع سنوي", "نصف سنوي", "سنوي").forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { cycle = option; val months = when (option) { "ربع سنوي" -> 3L; "نصف سنوي" -> 6L; "سنوي" -> 12L; else -> 1L }; val base = runCatching { LocalDate.parse(startDate, installmentDateFormat) }.getOrDefault(LocalDate.now()); firstDate = base.plusMonths(months).format(installmentDateFormat); cycleMenu = false; error = "" }) }
            }
        }
        TargetProDatePickerField(startDate, { startDate = it; error = "" }, "تاريخ بداية القرض")
        TargetProDatePickerField(firstDate, { firstDate = it; error = "" }, "تاريخ أول قسط")
        if (calculation != null) {
            Text("نتيجة الحساب", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 12.dp))
            Text("قيمة القسط $cycle", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("${money(calculation.installmentAmount)} جنيه", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text("عدد الأقساط: ${calculation.rows.size}")
            Text("إجمالي أصل القرض: ${money(calculation.principal)} جنيه")
            Text("إجمالي الفوائد المضافة: ${money(calculation.totalInterest)} جنيه")
            Text("إجمالي السداد المتوقع: ${money(calculation.totalPaid)} جنيه", fontWeight = FontWeight.Bold)
            Button(onClick = { showSchedule = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) { Text("عرض جدول الأقساط") }
        } else if (principalText.isNotBlank() || durationText.isNotBlank() || rateText.isNotBlank()) {
            Text("راجع البيانات: المدة يجب أن تكون متوافقة مع دورية السداد، وتاريخ أول قسط لا يسبق بداية القرض.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        Text("طريقة الحساب: فائدة سنوية متناقصة على الرصيد المتبقي، مع قسط دوري ثابت. لا تشمل الرسوم الإدارية أو التأمين.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
    }
    if (showSchedule && calculation != null) {
        AlertDialog(onDismissRequest = { showSchedule = false }, title = { Text("جدول سداد القرض") },
            text = { Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())) { LoanScheduleTable(calculation) } },
            confirmButton = { TextButton(onClick = { showSchedule = false }) { Text("إغلاق") } })
    }
}
@Composable
fun LoanScheduleTable(calculation: LoanScheduleCalculation, modifier: Modifier = Modifier) {
    val widths = listOf(64.dp, 124.dp, 104.dp, 104.dp, 104.dp, 112.dp)
    Column(modifier.fillMaxWidth()) {
        Text("جدول السداد التفصيلي", fontWeight = FontWeight.Bold)
        Text("القسط الدوري المحسوب: ${money(calculation.installmentAmount)} جنيه", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
        Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            Row(Modifier.padding(vertical = 8.dp)) {
                listOf("رقم القسط", "تاريخ الاستحقاق", "قيمة القسط", "أصل القرض", "الفائدة", "الرصيد المتبقي").forEachIndexed { index, title ->
                    Text(title, Modifier.width(widths[index]).padding(4.dp), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelSmall)
                }
            }
            HorizontalDivider()
            Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState())) {
                calculation.rows.forEach { row ->
                    Row(Modifier.padding(vertical = 5.dp)) {
                        listOf(row.number.toString(), targetProDisplayDate(row.dueDate.toString()), money(row.installment), money(row.principal), money(row.interest), money(row.remainingBalance)).forEachIndexed { index, value ->
                            Text(value, Modifier.width(widths[index]).padding(4.dp), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
        Text("إجمالي أصل القرض: ${money(calculation.principal)} جنيه")
        Text("إجمالي الفوائد: ${money(calculation.totalInterest)} جنيه")
        Text("إجمالي السداد المتوقع: ${money(calculation.totalPaid)} جنيه", fontWeight = FontWeight.Bold)
    }
}

fun createDisbursedAmortizingInstallmentSchedule(
    context: Context, customer: String, phone: String, loanType: String,
    principal: Double, annualRatePercent: Double, firstDate: LocalDate, months: Int,
    scheduleId: String = UUID.randomUUID().toString(), cycle: String = "شهري", startDate: LocalDate = firstDate
): Boolean {
    val periodMonths = cycleMonths(cycle).toInt()
    val durationMonths = months * periodMonths
    val calculation = calculateLoanSchedule(
        principal, annualRatePercent, durationMonths, cycle, startDate, firstDate
    ) ?: return false
    val generated = calculation.rows.map { row ->
        InstallmentEntry(
            customer = customer, phone = phone, dueDate = row.dueDate,
            amount = row.installment, number = row.number, total = calculation.rows.size,
            loanType = loanType, principalAmount = row.principal,
            interestAmount = row.interest, openingBalance = row.openingBalance,
            scheduleId = scheduleId
        )
    }
    val entries = loadInstallments(context).toMutableList()
    val existingSchedule = entries.filter { it.scheduleId == scheduleId }
    if (existingSchedule.isNotEmpty()) {
        if (existingSchedule.size == generated.size) return true
        if (existingSchedule.any { it.paid > 0.004 }) return false
        entries.removeAll { it.scheduleId == scheduleId }
    }
    entries.addAll(generated)
    return saveInstallments(context, entries)
}
fun customerInstallmentProfileRows(context: Context, customer: String, phone: String): List<List<String>> {
    val phoneKey = phoneDigits(phone).takeLast(10)
    val matched = loadInstallments(context).filter { item ->
        if (phoneKey.isNotBlank()) phoneDigits(item.phone).takeLast(10) == phoneKey
        else item.customer.trim().equals(customer.trim(), ignoreCase = true)
    }
    return matched.groupBy { installmentGroupKey(it) }.map { (scheduleId, rows) ->
        val next = rows.filter { !it.isPaid }.minByOrNull { it.dueDate }
        listOf(
            scheduleId, rows.first().loanType, rows.size.toString(),
            rows.count { it.isPaid }.toString(),
            money(rows.sumOf { it.paid }), money(rows.sumOf { it.remaining }),
            next?.dueDate?.toString().orEmpty(), next?.let { money(it.remaining) }.orEmpty()
        )
    }.sortedBy { it.getOrNull(6).orEmpty().ifBlank { "9999-12-31" } }
}

private fun installmentReminderId(index: Int, item: InstallmentEntry): String =
    "$index|${item.customer}|${item.dueDate}|${item.number}|${item.loanType}"

private fun syncInstallmentReminders(context: Context, entries: List<InstallmentEntry>) {
    entries.forEachIndexed { index, item ->
        val id = installmentReminderId(index, item)
        if (item.isPaid) cancelInstallmentReminder(context, id)
        else scheduleInstallmentReminder(context, id, item.customer, item.dueDate, item.remaining)
    }
}

fun rescheduleOpenInstallmentReminders(context: Context) {
    // Keep the original list indices so PendingIntent IDs remain identical after reboot.
    syncInstallmentReminders(context, loadInstallments(context))
}

private fun pickPhone(context: Context, uri: Uri): Pair<String, String>? {
    return try {
        context.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val name = cursor.getString(0) ?: ""
                val number = cursor.getString(1) ?: ""
                name to number
            } else null
        }
    } catch (_: Exception) { null }
}

@Composable
fun InstallmentsScreen(modifier: Modifier = Modifier, initialSearch: String = "") {
    val context = LocalContext.current
    val entries = remember { mutableStateListOf<InstallmentEntry>().apply { addAll(loadInstallments(context)) } }
    var notificationsAllowed by remember { mutableStateOf(Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notificationsAllowed = granted
        if (granted) rescheduleOpenInstallmentReminders(context)
    }
    LaunchedEffect(Unit) { rescheduleOpenInstallmentReminders(context) }
    val today = LocalDate.now()
    var selectedMonth by remember { mutableStateOf(YearMonth.now().toString()) }
    var allMonths by remember { mutableStateOf(true) }
    var selectedYearText by remember { mutableStateOf(YearMonth.now().year.toString()) }
    var selectedMonthNumber by remember { mutableIntStateOf(YearMonth.now().monthValue) }
    var monthMenu by remember { mutableStateOf(false) }
    val monthNames = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")
    var showAdd by remember { mutableStateOf(false) }
    var partialIndex by remember { mutableIntStateOf(-1) }
    var fullPaymentIndex by remember { mutableIntStateOf(-1) }
    val bulkSelectedIndices = remember { mutableStateListOf<Int>() }
    var showBulkPayment by remember { mutableStateOf(false) }
    var pendingCustomerDelete by remember { mutableStateOf<Pair<String, String>?>(null) }
    var bulkPaymentDate by remember { mutableStateOf(LocalDate.now().format(installmentDateFormat)) }
    var editPhoneIndex by remember { mutableIntStateOf(-1) }
    var statusFilter by remember { mutableStateOf("الكل") }
    var loanFilter by remember { mutableStateOf("كل أنواع القروض") }
    var sortOrder by remember { mutableStateOf("المتأخرون أولًا") }
    var statusMenu by remember { mutableStateOf(false) }
    var loanMenu by remember { mutableStateOf(false) }


    val month = try { YearMonth.parse(selectedMonth) } catch (_: Exception) { YearMonth.now() }

    var searchQuery by remember(initialSearch) { mutableStateOf(initialSearch) }
    var filterExpanded by remember { mutableStateOf(false) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scrollScope = rememberCoroutineScope()
    val alphabet = listOf("ا","أ","إ","آ","ب","ت","ث","ج","ح","خ","د","ذ","ر","ز","س","ش","ص","ض","ط","ظ","ع","غ","ف","ق","ك","ل","م","ن","ه","و","ي")
    val filteredGroups = entries.withIndex()
        .filter { indexed ->
            val item = indexed.value
            item.loanType in installmentLoanTypes &&
                (allMonths || YearMonth.from(item.dueDate) == month) &&
                when (statusFilter) {
                    "لم يتم السداد" -> item.paid <= 0.004
                    "تم السداد جزئيًا" -> item.paid > 0.004 && !item.isPaid
                    "تم السداد كليًا" -> item.isPaid
                    else -> true
                } &&
                (loanFilter == "كل أنواع القروض" || item.loanType == loanFilter)
        }
        .groupBy { indexed ->
            installmentGroupKey(indexed.value)
        }
        .values
        .map { group -> group.sortedBy { it.value.dueDate } }
        .filter { group ->
            searchQuery.isBlank() || group.any { indexed ->
                val item = indexed.value
                item.customer.contains(searchQuery.trim(), ignoreCase = true) ||
                    phoneMatchesSearch(item.phone, searchQuery) ||
                    item.loanType.contains(searchQuery.trim(), ignoreCase = true)
            }
        }
        .let { groups ->
            when (sortOrder) {
                "أكبر مبلغ متبقٍ" -> groups.sortedByDescending { g -> g.sumOf { it.value.remaining } }
                "نوع القرض" -> groups.sortedBy { g -> g.first().value.loanType }
                "الأقدم استحقاقًا" -> groups.sortedBy { g -> g.minOfOrNull { it.value.dueDate } ?: LocalDate.MAX }
                else -> groups.sortedWith(
                    compareByDescending<List<IndexedValue<InstallmentEntry>>> { g ->
                        g.any { !it.value.isPaid && it.value.dueDate.isBefore(today) }
                    }.thenBy { g -> g.filter { !it.value.isPaid }.minOfOrNull { it.value.dueDate } ?: LocalDate.MAX }
                )
            }
        }
    val overdueCount = filteredGroups.sumOf { group -> group.count { !it.value.isPaid && it.value.dueDate.isBefore(today) } }
    val alphabetTargets = filteredGroups.map { it.first().value.customer.trim() }
    val alphabetIndex = alphabetTargets.mapIndexedNotNull { index, name ->
        val first = name.firstOrNull()?.toString()
        if (first != null) first to index else null
    }.toMap()

    Column(modifier.fillMaxSize().padding(horizontal = 10.dp).padding(top = 8.dp, bottom = 8.dp)) {
        TargetProListTools(
            searchQuery = searchQuery,
            onSearchQueryChange = { searchQuery = it },
            searchHint = "ابحث بالاسم أو الهاتف أو نوع القرض",
            onFilterClick = { filterExpanded = !filterExpanded },
            sortOptions = listOf("المتأخرون أولًا", "الأقدم استحقاقًا", "أكبر مبلغ متبقٍ", "نوع القرض"),
            onSortSelected = { sortOrder = it },
            onScrollToTop = { scrollScope.launch { listState.animateScrollToItem(0) } },
            onScrollToEnd = { if (filteredGroups.isNotEmpty()) scrollScope.launch { listState.animateScrollToItem(filteredGroups.lastIndex) } },
            addAction = { showAdd = true }
        )
        if (filterExpanded) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.weight(1f)) {
                    OutlinedButton(onClick = { statusMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(statusFilter, style = MaterialTheme.typography.labelSmall) }
                    DropdownMenu(expanded = statusMenu, onDismissRequest = { statusMenu = false }) {
                        listOf("الكل", "لم يتم السداد", "تم السداد جزئيًا", "تم السداد كليًا").forEach { option ->
                            DropdownMenuItem(text = { Text(option) }, onClick = { statusFilter = option; statusMenu = false })
                        }
                    }
                }
                Box(Modifier.weight(1f)) {
                    OutlinedButton(onClick = { loanMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(loanFilter, style = MaterialTheme.typography.labelSmall) }
                    DropdownMenu(expanded = loanMenu, onDismissRequest = { loanMenu = false }) {
                        (listOf("كل أنواع القروض") + installmentLoanTypes).forEach { option ->
                            DropdownMenuItem(text = { Text(option) }, onClick = { loanFilter = option; loanMenu = false })
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                OutlinedButton(onClick = { allMonths = !allMonths }, modifier = Modifier.weight(1f)) {
                    Text(if (allMonths) "كل الشهور" else "الشهر المحدد", style = MaterialTheme.typography.labelSmall)
                }
                Box(Modifier.weight(1f)) {
                    OutlinedButton(onClick = { monthMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(monthNames[selectedMonthNumber - 1], style = MaterialTheme.typography.labelSmall) }
                    DropdownMenu(expanded = monthMenu, onDismissRequest = { monthMenu = false }) {
                        monthNames.forEachIndexed { index, name ->
                            DropdownMenuItem(text = { Text(name) }, onClick = {
                                selectedMonthNumber = index + 1
                                val year = selectedYearText.toIntOrNull() ?: YearMonth.now().year
                                selectedMonth = YearMonth.of(year, selectedMonthNumber).toString()
                                monthMenu = false
                            })
                        }
                    }
                }
                OutlinedTextField(selectedYearText, { value ->
                    selectedYearText = normalizeDigits(value).filter { it.isDigit() }
                    val year = selectedYearText.toIntOrNull()
                    if (year != null && year in 2000..2100) selectedMonth = YearMonth.of(year, selectedMonthNumber).toString()
                }, modifier = Modifier.weight(0.8f), label = { Text("السنة") }, singleLine = true)
            }
        }
        if (Build.VERSION.SDK_INT >= 33 && !notificationsAllowed) {
            TextButton(onClick = { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                Text("تفعيل تنبيهات الأقساط")
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("العملاء: ${filteredGroups.size}", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
            Text("الأقساط المتأخرة: $overdueCount", color = if (overdueCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
        }
        if (filteredGroups.isEmpty()) {
            Text("لا توجد نتائج مطابقة للبحث أو الفلاتر.", modifier = Modifier.padding(top = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(state = listState, modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(filteredGroups, key = { group -> group.first().index }) { group ->
                        val customer = group.first().value.customer
                        val activeScheduleKey = installmentGroupKey(group.first().value)
                        val allCustomerIndexed = entries.withIndex().filter { indexed -> installmentGroupKey(indexed.value) == activeScheduleKey }
                        val allCustomerEntries = allCustomerIndexed.map { it.value }
                        val dueNow = allCustomerEntries.filter { !it.isPaid && !it.dueDate.isAfter(today) }
                        val overdue = dueNow.filter { it.dueDate.isBefore(today) }
                        val paidEntries = allCustomerEntries.filter { it.paid > 0.004 }
                        val totalPaid = allCustomerEntries.sumOf { it.paid }
                        val totalRemaining = allCustomerEntries.sumOf { it.remaining }
                        val lastPaidDate = paidEntries.mapNotNull { latestInstallmentPaymentDate(it) }.maxOrNull()
                        val nextDue = allCustomerEntries.filter { !it.isPaid }.minByOrNull { it.dueDate }
                        var expanded by remember(activeScheduleKey) { mutableStateOf(false) }
                        Card(Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
                            Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(customer, fontWeight = FontWeight.Bold)
                                        Text(if (nextDue != null) "القسط القادم: ${money(nextDue.amount)} جنيه" else "اكتمل سداد جميع الأقساط", style = MaterialTheme.typography.bodySmall)
                                    }
                                    Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                                        Text(if (nextDue != null) targetProDisplayDate(nextDue.dueDate.toString()) else "مكتمل", fontWeight = FontWeight.SemiBold, color = if (dueNow.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                                        Text(if (expanded) "إخفاء التفاصيل ▲" else "عرض التفاصيل ▼", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                if (expanded) {
                                    Text("نوع القرض: ${group.first().value.loanType} • الهاتف: ${displayInstallmentPhone(group.first().value.phone)}", style = MaterialTheme.typography.bodySmall)
                                    Text("إجمالي الأقساط: ${allCustomerEntries.size} • المسدد بالكامل: ${allCustomerEntries.count { it.isPaid }} • المسدد جزئيًا: ${allCustomerEntries.count { it.paid > 0.004 && !it.isPaid }}", style = MaterialTheme.typography.bodySmall)
                                    Text("إجمالي المدفوع: ${money(totalPaid)} ج • المتبقي: ${money(totalRemaining)} ج", style = MaterialTheme.typography.bodySmall)
                                    Text("المتأخر: ${overdue.size} قسط • ${money(overdue.sumOf { it.remaining })} ج • المستحق الآن: ${money(dueNow.sumOf { it.remaining })} ج", color = if (overdue.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                                    Text("آخر سداد فعلي: " + (lastPaidDate?.let { targetProDisplayDate(it.toString()) } ?: "لا يوجد سجل سداد"), style = MaterialTheme.typography.bodySmall)
                                    Text("مدة التأخير: ${overdue.maxOfOrNull { ChronoUnit.DAYS.between(it.dueDate, today).toInt() } ?: 0} يوم", style = MaterialTheme.typography.bodySmall)
                                    TextButton(onClick = { pendingCustomerDelete = customer to group.first().value.phone }) { Text("حذف بيانات العميل بالكامل") }
                                    val openScheduleIndices = allCustomerIndexed.filter { !it.value.isPaid && !it.value.dueDate.isAfter(today) }.map { it.index }
                                    val selectedScheduleIndices = openScheduleIndices.filter { it in bulkSelectedIndices }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                        Text("تحديد الأقساط المستحقة غير المسددة (${openScheduleIndices.size})", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                        TextButton(onClick = {
                                            if (selectedScheduleIndices.size == openScheduleIndices.size) {
                                                bulkSelectedIndices.removeAll(openScheduleIndices.toSet())
                                            } else {
                                                // Bulk selection is scoped to one customer/schedule at a time.
                                                bulkSelectedIndices.clear()
                                                bulkSelectedIndices.addAll(openScheduleIndices)
                                            }
                                        }, enabled = openScheduleIndices.isNotEmpty()) { Text(if (selectedScheduleIndices.size == openScheduleIndices.size) "إلغاء التحديد" else "تحديد الكل") }
                                    }
                                    if (selectedScheduleIndices.isNotEmpty()) {
                                        val selectedTotal = selectedScheduleIndices.sumOf { entries[it].remaining }
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                            Text("${selectedScheduleIndices.size} قسط محدد • ${money(selectedTotal)} جنيه", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                            Button(onClick = { bulkPaymentDate = LocalDate.now().format(installmentDateFormat); showBulkPayment = true }) { Text("سداد المحدد") }
                                        }
                                    }
                                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                                    allCustomerIndexed.sortedBy { it.value.dueDate }.forEach { indexedItem ->
                                        val originalIndex = indexedItem.index
                                        val item = indexedItem.value
                                        val isNext = nextDue != null && item.dueDate == nextDue.dueDate && item.number == nextDue.number && item.loanType == nextDue.loanType
                                        val isLastPaid = paidEntries.maxByOrNull { latestInstallmentPaymentDate(it) ?: LocalDate.MIN }?.let { it.dueDate == item.dueDate && it.number == item.number && it.scheduleId == item.scheduleId } == true
                                        val rowColor = when {
                                            isNext -> MaterialTheme.colorScheme.tertiaryContainer
                                            isLastPaid -> MaterialTheme.colorScheme.secondaryContainer
                                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                        }
                                        Card(colors = CardDefaults.cardColors(containerColor = rowColor), modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                            Column(Modifier.padding(8.dp)) {
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                                        if (!item.isPaid && !item.dueDate.isAfter(today)) androidx.compose.material3.Checkbox(checked = originalIndex in bulkSelectedIndices, onCheckedChange = { checked -> if (checked) {
                                                            // Never combine installments from different customers or schedules.
                                                            bulkSelectedIndices.removeAll { it !in allCustomerIndexed.map { row -> row.index }.toSet() }
                                                            if (originalIndex !in bulkSelectedIndices) bulkSelectedIndices.add(originalIndex)
                                                        } else bulkSelectedIndices.remove(originalIndex) })
                                                        else if (!item.isPaid) Text("قسط قادم — غير قابل للتحديد الآن", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        Text("قسط ${item.number} من ${item.total}", fontWeight = FontWeight.SemiBold)
                                                    }
                                                    Text(targetProDisplayDate(item.dueDate.toString()), style = MaterialTheme.typography.bodySmall)
                                                }
                                                Text("القسط: ${money(item.amount)} ج • أصل: ${money(item.principalAmount)} ج • فائدة: ${money(item.interestAmount)} ج")
                                                Text("المسدد: ${money(item.paid)} ج • المتبقي: ${money(item.remaining)} ج")
                                                Text(when {
                                                    item.isPaid -> if (isLastPaid) "آخر قسط تم سداده" else "تم السداد"
                                                    item.dueDate.isBefore(today) -> "متأخر ${ChronoUnit.DAYS.between(item.dueDate, today)} يوم"
                                                    item.dueDate == today -> "مستحق اليوم"
                                                    else -> "لم يحن موعده"
                                                }, color = when { isNext -> MaterialTheme.colorScheme.tertiary; isLastPaid -> MaterialTheme.colorScheme.secondary; item.dueDate.isBefore(today) && !item.isPaid -> MaterialTheme.colorScheme.error; else -> MaterialTheme.colorScheme.onSurfaceVariant })
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Button(onClick = { fullPaymentIndex = originalIndex }, modifier = Modifier.weight(1f), enabled = !item.isPaid) { Text("سداد كلي") }
                                                    OutlinedButton(onClick = { partialIndex = originalIndex }, modifier = Modifier.weight(1f), enabled = !item.isPaid) { Text("سداد جزئي") }
                                                }
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    OutlinedButton(onClick = { editPhoneIndex = originalIndex }, modifier = Modifier.weight(1f)) { Text("الهاتف") }
                                                    OutlinedButton(onClick = { if (item.phone.isBlank()) Toast.makeText(context, "أضف رقم الهاتف أولاً", Toast.LENGTH_LONG).show() else openPhoneDialer(context, item.phone) }, modifier = Modifier.weight(1f)) { Text("اتصال") }
                                                    OutlinedButton(onClick = { if (item.phone.isBlank()) Toast.makeText(context, "أضف رقم الهاتف أولاً", Toast.LENGTH_LONG).show() else openWhatsApp(context, item.phone) }, modifier = Modifier.weight(1f)) { Text("واتساب") }
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Text("اضغط لعرض تفاصيل كل الأقساط والسداد", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.width(18.dp).fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceEvenly,
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
                ) {
                    alphabet.forEach { letter ->
                        val target = alphabetIndex[letter]
                        if (target != null) {
                            Text(letter, modifier = Modifier.clickable { scrollScope.launch { listState.animateScrollToItem(target) } }, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }

    pendingCustomerDelete?.let { (customerName, customerPhone) ->
        AlertDialog(
            onDismissRequest = { pendingCustomerDelete = null },
            title = { Text("حذف بيانات العميل بالكامل؟") },
            text = { Text("سيتم حذف $customerName من العملاء والإنجازات وطلبات التمويل والأقساط وسجلات السداد والمهام المرتبطة. سيظل سجل التغييرات محتفظًا بأثر الحذف.") },
            confirmButton = { TextButton(onClick = {
                val counts = deleteCustomerDataEverywhere(context, "", customerName, customerPhone)
                if (counts == null) Toast.makeText(context, "تعذر إتمام الحذف بالكامل؛ تمت استعادة البيانات المحفوظة.", Toast.LENGTH_LONG).show()
                else {
                    val phoneKey = phoneDigits(customerPhone).takeLast(10)
                    entries.removeAll { item -> (phoneKey.isNotBlank() && (phoneDigits(item.phone).takeLast(10) == phoneKey || (phoneDigits(item.phone).isBlank() && item.customer.equals(customerName, true)))) || (phoneKey.isBlank() && item.customer.equals(customerName, true)) }
                    bulkSelectedIndices.clear()
                    recordAudit(context, "عميل", phoneKey.ifBlank { customerName }, "حذف شامل", "الاسم / الهاتف", customerName + " / " + customerPhone, "حذف من جميع الأقسام")
                    Toast.makeText(context, "تم حذف بيانات العميل من جميع الأقسام.", Toast.LENGTH_LONG).show()
                    pendingCustomerDelete = null
                }
            }) { Text("تأكيد الحذف") } },
            dismissButton = { TextButton(onClick = { pendingCustomerDelete = null }) { Text("إلغاء") } }
        )
    }
    if (editPhoneIndex >= 0 && editPhoneIndex < entries.size) {
        val item = entries[editPhoneIndex]
        EditInstallmentPhoneDialog(item = item, onDismiss = { editPhoneIndex = -1 }, onSave = { phone ->
            val index = editPhoneIndex
            if (index in entries.indices) {
                entries[index] = entries[index].copy(phone = phone)
                saveInstallments(context, entries)
                recordCustomerInteraction(context,item.customer,phone,"تعديل رقم هاتف في الأقساط","تم تحديث رقم الهاتف إلى $phone")
                Toast.makeText(context, "تم حفظ رقم الهاتف", Toast.LENGTH_SHORT).show()
            }
            editPhoneIndex = -1
        })
    }

    if (showBulkPayment && bulkSelectedIndices.isNotEmpty()) {
        val validIndices = bulkSelectedIndices.filter { it in entries.indices && !entries[it].isPaid && !entries[it].dueDate.isAfter(LocalDate.now()) }
        val totalRemaining = validIndices.sumOf { entries[it].remaining }
        AlertDialog(
            onDismissRequest = { showBulkPayment = false },
            title = { Text("تأكيد السداد الجماعي") },
            text = {
                Column {
                    Text("العميل: ${validIndices.firstOrNull()?.let { entries[it].customer }.orEmpty()}", fontWeight = FontWeight.Bold)
                    Text("عدد الأقساط: ${validIndices.size}")
                    Text("إجمالي المتبقي المطلوب سداده: ${money(totalRemaining)} جنيه")
                    TargetProDatePickerField(bulkPaymentDate, { bulkPaymentDate = it }, "تاريخ السداد الفعلي")
                    Text("سيتم سداد المتبقي بالكامل من الأقساط المستحقة أو المتأخرة المحددة فقط. الأقساط المستقبلية مستبعدة، مع الاحتفاظ بسجلات السداد السابقة.", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val paymentDate = runCatching { LocalDate.parse(bulkPaymentDate, installmentDateFormat) }.getOrNull()
                    if (paymentDate == null || validIndices.isEmpty()) {
                        Toast.makeText(context, "راجع تاريخ السداد والأقساط المحددة", Toast.LENGTH_LONG).show()
                    } else {
                        val updatedEntries = entries.toMutableList()
                        val auditRows = mutableListOf<InstallmentEntry>()
                        validIndices.forEach { index ->
                            val current = updatedEntries[index]
                            val remainingNow = current.remaining
                            if (remainingNow > 0.004) {
                                updatedEntries[index] = current.copy(paid = current.amount, paymentLog = current.paymentLog + "${paymentDate}:سداد كلي ${money(remainingNow)};")
                                auditRows.add(current)
                            }
                        }
                        val saved = saveInstallments(context, updatedEntries)
                        if (saved) {
                            entries.clear()
                            entries.addAll(updatedEntries)
                            auditRows.forEach { current ->
                                recordAudit(context, "قسط", "${current.customer} • ${current.dueDate}", "سداد جماعي", "المتبقي قبل السداد", money(current.remaining), "0")
                                recordCustomerInteraction(context, current.customer, current.phone, "سداد قسط جماعي", "${current.loanType} • القسط ${current.number} من ${current.total} • تاريخ السداد $paymentDate • المبلغ ${money(current.remaining)} جنيه")
                            }
                            Toast.makeText(context, "تم تسجيل سداد ${auditRows.size} قسط بتاريخ $paymentDate", Toast.LENGTH_LONG).show()
                            bulkSelectedIndices.clear()
                            showBulkPayment = false
                        } else {
                            Toast.makeText(context, "تعذر حفظ السداد؛ لم يتم اعتماد أي تغيير. حاول مرة أخرى", Toast.LENGTH_LONG).show()
                        }
                    }
                }) { Text("تأكيد السداد الجماعي") }
            },
            dismissButton = { TextButton(onClick = { showBulkPayment = false }) { Text("إلغاء") } }
        )
    }

    if (fullPaymentIndex >= 0 && fullPaymentIndex < entries.size) {
        val item = entries[fullPaymentIndex]
        AlertDialog(
            onDismissRequest = { fullPaymentIndex = -1 },
            title = { Text("تأكيد السداد الكلي") },
            text = {
                Column {
                    Text("اسم العميل: ${item.customer}", fontWeight = FontWeight.Bold)
                    Text("مبلغ السداد: ${money(item.remaining)} جنيه")
                    Text("نوع العملية: سداد كلي")
                    Text("هل تريد تأكيد تسجيل السداد؟", modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val currentIndex = fullPaymentIndex
                    if (currentIndex in entries.indices) {
                        val current = entries[currentIndex]
                        entries[currentIndex] = current.copy(
                            paid = current.amount,
                            paymentLog = current.paymentLog + "${LocalDate.now()}:سداد كلي ${money(current.remaining)};"
                        )
                        saveInstallments(context, entries)
                        recordAudit(context,"قسط", "${current.customer} • ${current.dueDate}", "سداد كلي", "المبلغ المسدد", money(current.paid), money(current.amount))
                        recordCustomerInteraction(context,current.customer,current.phone,"سداد قسط كلي","${current.loanType} • القسط ${current.number} من ${current.total} • تاريخ الاستحقاق ${current.dueDate} • المبلغ ${money(current.remaining)} جنيه")
                        Toast.makeText(context, "تم تسجيل السداد بالكامل", Toast.LENGTH_SHORT).show()
                    }
                    fullPaymentIndex = -1
                }) { Text("تأكيد السداد") }
            },
            dismissButton = { TextButton(onClick = { fullPaymentIndex = -1 }) { Text("إلغاء") } }
        )
    }

    if (partialIndex >= 0 && partialIndex < entries.size) {
        val item = entries[partialIndex]
        PartialPaymentDialog(item = item, onDismiss = { partialIndex = -1 }, onConfirm = { amount ->
            val currentIndex = partialIndex
            if (currentIndex in entries.indices) {
                val current = entries[currentIndex]
                val updated = current.copy(paid = (current.paid + amount).coerceAtMost(current.amount),
                    paymentLog = current.paymentLog + "${LocalDate.now()}:${money(amount)};")
                entries[currentIndex] = updated
                saveInstallments(context, entries)
                recordAudit(context,"قسط","${current.customer} • ${current.dueDate}","سداد جزئي","المبلغ المدفوع / المتبقي",money(current.paid),money(updated.paid)+" / "+money(updated.remaining))
                recordCustomerInteraction(context,current.customer,current.phone,"سداد قسط جزئي","${current.loanType} • القسط ${current.number} من ${current.total} • تاريخ الاستحقاق ${current.dueDate} • المبلغ المدفوع ${money(amount)} جنيه • المتبقي ${money(updated.remaining)} جنيه")
                Toast.makeText(context, if (updated.isPaid) "تم استكمال سداد القسط" else "تم تسجيل السداد الجزئي", Toast.LENGTH_SHORT).show()
            }
            partialIndex = -1
        })
    }

    if (showAdd) {
        AddInstallmentScheduleDialog(onDismiss = { showAdd = false }, onSave = { customer, phone, loanType, calculation ->
            val scheduleId = UUID.randomUUID().toString()
            val generated = calculation.rows.map { row ->
                InstallmentEntry(customer, phone, row.dueDate, row.installment, row.number, calculation.rows.size,
                    loanType = loanType, principalAmount = row.principal, interestAmount = row.interest,
                    openingBalance = row.openingBalance, scheduleId = scheduleId)
            }
            val candidate = entries.toList() + generated
            if (saveInstallments(context, candidate)) {
                entries.clear(); entries.addAll(candidate)
                recordAudit(context, "جدول أقساط", customer, "إضافة قرض بجدول محسوب", "أصل القرض / الفائدة / الدورية / عدد الأقساط",
                    money(calculation.principal), money(calculation.totalPaid) + " / " + calculation.cycle + " / " + calculation.rows.size)
                recordCustomerInteraction(context, customer, phone, "إضافة قرض بجدول محسوب",
                    "$loanType • أصل القرض: ${money(calculation.principal)} جنيه • القسط: ${money(calculation.installmentAmount)} جنيه • الفائدة: ${money(calculation.totalInterest)} جنيه • إجمالي السداد: ${money(calculation.totalPaid)} جنيه")
                Toast.makeText(context, "تم إنشاء جدول من ${generated.size} قسط محسوب", Toast.LENGTH_LONG).show()
                showAdd = false
            } else Toast.makeText(context, "تعذر حفظ جدول القرض. لم يتم تغيير البيانات.", Toast.LENGTH_LONG).show()
        })
    }
}

@Composable
private fun PartialPaymentDialog(item: InstallmentEntry, onDismiss: () -> Unit, onConfirm: (Double) -> Unit) {
    var amountText by remember(item) { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var pendingAmount by remember { mutableStateOf<Double?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تسجيل سداد جزئي - ${item.customer}") },
        text = {
            Column {
                Text("مبلغ القسط: ${money(item.amount)} جنيه")
                Text("المسدد سابقًا: ${money(item.paid)} جنيه")
                Text("المتبقي: ${money(item.remaining)} جنيه", fontWeight = FontWeight.Bold)
                OutlinedTextField(amountText, { amountText = normalizeDigits(it); error = "" }, label = { Text("مبلغ السداد الحالي") }, singleLine = true)
                val newAmount = parseLocalizedDouble(amountText)
                if (newAmount != null && newAmount > 0) Text("المتبقي بعد السداد: ${money((item.remaining - newAmount).coerceAtLeast(0.0))} جنيه")
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val amount = parseLocalizedDouble(amountText)
                when {
                    amount == null || amount <= 0 -> error = "أدخل مبلغًا صحيحًا أكبر من صفر."
                    amount > item.remaining + 0.0001 -> error = "المبلغ أكبر من المتبقي على القسط."
                    else -> pendingAmount = amount
                }
            }) { Text("متابعة") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
    pendingAmount?.let { amount ->
        AlertDialog(
            onDismissRequest = { pendingAmount = null },
            title = { Text("تأكيد السداد الجزئي") },
            text = {
                Column {
                    Text("اسم العميل: ${item.customer}", fontWeight = FontWeight.Bold)
                    Text("مبلغ السداد: ${money(amount)} جنيه")
                    Text("نوع العملية: سداد جزئي")
                    Text("المتبقي بعد السداد: ${money((item.remaining - amount).coerceAtLeast(0.0))} جنيه")
                    Text("هل تريد تأكيد تسجيل السداد؟", modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingAmount = null
                    onConfirm(amount)
                }) { Text("تأكيد السداد") }
            },
            dismissButton = { TextButton(onClick = { pendingAmount = null }) { Text("إلغاء") } }
        )
    }
}

@Composable
private fun AddInstallmentScheduleDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, LoanScheduleCalculation) -> Unit
) {
    val context = LocalContext.current
    var customer by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var loanType by remember { mutableStateOf("القروض المضمنة") }
    var loanMenu by remember { mutableStateOf(false) }
    var principalText by remember { mutableStateOf("") }
    var durationText by remember { mutableStateOf("12") }
    var rateText by remember { mutableStateOf("0") }
    var cycle by remember { mutableStateOf("شهري") }
    var cycleMenu by remember { mutableStateOf(false) }
    var startDate by remember { mutableStateOf(LocalDate.now().format(installmentDateFormat)) }
    var firstDate by remember { mutableStateOf(LocalDate.now().plusMonths(1).format(installmentDateFormat)) }
    var error by remember { mutableStateOf("") }
    var confirmSave by remember { mutableStateOf(false) }
    var showSchedule by remember { mutableStateOf(false) }
    val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val uri = result.data?.data
            if (uri != null) {
                val selected = pickPhone(context, uri)
                if (selected != null) {
                    if (customer.isBlank()) customer = selected.first
                    phone = selected.second
                }
            }
        }
    }
    val principal = parseLocalizedDouble(principalText) ?: 0.0
    val duration = parseLocalizedInt(durationText) ?: 0
    val annualRate = parseLocalizedDouble(rateText) ?: -1.0
    val start = runCatching { LocalDate.parse(startDate, installmentDateFormat) }.getOrNull()
    val first = runCatching { LocalDate.parse(firstDate, installmentDateFormat) }.getOrNull()
    val calculation = if (start != null && first != null) {
        calculateLoanSchedule(principal, annualRate, duration, cycle, start, first)
    } else null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة قرض وإنشاء جدول الأقساط") },
        text = {
            Column(Modifier.heightIn(max = 600.dp).verticalScroll(rememberScrollState()).imePadding()) {
                OutlinedTextField(customer, { customer = it; error = "" }, label = { Text("اسم العميل") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(phone, { phone = normalizeDigits(it); error = "" }, label = { Text("رقم الهاتف") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                TextButton(onClick = { contactPicker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) }) { Text("اختيار العميل من جهات الاتصال") }
                Box {
                    OutlinedButton(onClick = { loanMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("نوع القرض: $loanType") }
                    DropdownMenu(expanded = loanMenu, onDismissRequest = { loanMenu = false }) {
                        installmentLoanTypes.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { loanType = option; loanMenu = false }) }
                    }
                }
                OutlinedTextField(principalText, { principalText = normalizeDigits(it); error = "" }, label = { Text("مبلغ القرض / أصل التمويل (جنيه)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(durationText, { durationText = normalizeDigits(it).filter { ch -> ch.isDigit() }; error = "" }, label = { Text("مدة القرض بالشهور") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(rateText, { rateText = normalizeDigits(it); error = "" }, label = { Text("معدل الفائدة السنوي المتناقص (%)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Box {
                    OutlinedButton(onClick = { cycleMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("دورية السداد: $cycle") }
                    DropdownMenu(expanded = cycleMenu, onDismissRequest = { cycleMenu = false }) {
                        listOf("شهري", "ربع سنوي", "نصف سنوي", "سنوي").forEach { option ->
                            DropdownMenuItem(text = { Text(option) }, onClick = { cycle = option; val months = when (option) { "ربع سنوي" -> 3L; "نصف سنوي" -> 6L; "سنوي" -> 12L; else -> 1L }; val base = runCatching { LocalDate.parse(startDate, installmentDateFormat) }.getOrDefault(LocalDate.now()); firstDate = base.plusMonths(months).format(installmentDateFormat); cycleMenu = false; error = "" })
                        }
                    }
                }
                TargetProDatePickerField(startDate, { startDate = it; error = "" }, "تاريخ بداية القرض")
                TargetProDatePickerField(firstDate, { firstDate = it; error = "" }, "تاريخ أول قسط")
                if (calculation != null) {
                    Text("القسط $cycle: ${money(calculation.installmentAmount)} جنيه", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    Text("عدد الأقساط: ${calculation.rows.size} • إجمالي الفوائد: ${money(calculation.totalInterest)} ج")
                    Text("إجمالي السداد: ${money(calculation.totalPaid)} جنيه")
                    OutlinedButton(onClick = { showSchedule = true }, modifier = Modifier.fillMaxWidth()) { Text("عرض جدول الأقساط") }
                } else if (principalText.isNotBlank() || durationText.isNotBlank() || rateText.isNotBlank()) {
                    Text("أكمل البيانات الصحيحة. يجب أن تكون المدة متوافقة مع دورية السداد، وأن يكون أول قسط في تاريخ بداية القرض أو بعده.", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    customer.isBlank() -> error = "اكتب اسم العميل."
                    phoneDigits(phone).length !in 10..15 -> error = "أدخل رقم هاتف صحيحًا."
                    principal <= 0.0 -> error = "أدخل مبلغ قرض صحيحًا أكبر من صفر."
                    duration !in 1..600 -> error = "مدة القرض يجب أن تكون من شهر إلى 600 شهر."
                    annualRate !in 0.0..100.0 -> error = "معدل الفائدة يجب أن يكون من 0 إلى 100%."
                    start == null || first == null -> error = "اختر تاريخ البداية وأول قسط."
                    first.isBefore(start) -> error = "تاريخ أول قسط لا يمكن أن يسبق بداية القرض."
                    calculation == null -> error = "المدة يجب أن تقبل القسمة على دورية السداد؛ مثال: 12 شهرًا للسداد ربع السنوي = 4 أقساط."
                    else -> confirmSave = true
                }
            }) { Text("مراجعة القرض") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
    if (showSchedule && calculation != null) {
        AlertDialog(
            onDismissRequest = { showSchedule = false },
            title = { Text("جدول الأقساط المحسوب") },
            text = { Column(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())) { LoanScheduleTable(calculation) } },
            confirmButton = { TextButton(onClick = { showSchedule = false }) { Text("إغلاق") } }
        )
    }
    if (confirmSave && calculation != null) {
        AlertDialog(
            onDismissRequest = { confirmSave = false },
            title = { Text("تأكيد إنشاء جدول القرض") },
            text = {
                Column {
                    Text("العميل: $customer")
                    Text("أصل القرض: ${money(calculation.principal)} جنيه")
                    Text("الفائدة السنوية المتناقصة: ${calculation.annualRatePercent}%")
                    Text("المدة: ${calculation.durationMonths} شهر")
                    Text("تاريخ بداية القرض: ${targetProDisplayDate(calculation.startDate.toString())}")
                    Text("تاريخ أول قسط: ${targetProDisplayDate(calculation.firstInstallmentDate.toString())}")
                    Text("الدورية: $cycle • عدد الأقساط: ${calculation.rows.size}")
                    Text("قيمة القسط: ${money(calculation.installmentAmount)} جنيه")
                    Text("إجمالي الفوائد: ${money(calculation.totalInterest)} جنيه")
                    Text("إجمالي السداد: ${money(calculation.totalPaid)} جنيه")
                    Text("هل تؤكد إنشاء الجدول؟")
                }
            },
            confirmButton = { TextButton(onClick = { confirmSave = false; onSave(customer.trim(), phone.trim(), loanType, calculation) }) { Text("تأكيد وإنشاء") } },
            dismissButton = { TextButton(onClick = { confirmSave = false }) { Text("رجوع للتعديل") } }
        )
    }
}

@Composable
private fun EditInstallmentPhoneDialog(item: InstallmentEntry, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var phone by remember(item.customer, item.dueDate, item.number) { mutableStateOf(item.phone) }
    var error by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("رقم هاتف العميل") },
        text = {
            Column {
                Text(item.customer, fontWeight = FontWeight.Bold)
                OutlinedTextField(phone, { phone = normalizeDigits(it).filter { ch -> ch.isDigit() || ch == '+' || ch == ' ' || ch == '-' }; error = "" }, label = { Text("رقم الهاتف مع مفتاح الدولة عند الحاجة") }, singleLine = true)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = { TextButton(onClick = {
            val digits = phone.filter { it.isDigit() }
            if (digits.length !in 10..15) error = "أدخل رقم هاتف صحيحًا من 10 إلى 15 رقمًا."
            else onSave(phone.trim())
        }) { Text("حفظ الرقم") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}
