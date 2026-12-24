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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
    val openingBalance: Double = 0.0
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
            it.loanType == item.loanType &&
            it.total == item.total &&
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
                if (p.size >= 12) p[11].toDoubleOrNull() ?: 0.0 else 0.0
            )
        } catch (_: Exception) { null }
    }
}

private fun saveInstallments(context: Context, entries: List<InstallmentEntry>) {
    val raw = entries.joinToString("\n") {
        "${it.customer.replace("~", " ").replace("\r", " ").replace("\n", " ")}~${it.phone.replace("~", " ").replace("\r", " ").replace("\n", " ")}~${it.dueDate.format(installmentDateFormat)}~${it.amount}~${it.number}~${it.total}~${it.paid}~${it.paymentLog.replace("~", " ").replace("\r", " ").replace("\n", " ")}~${it.loanType.replace("~", " ").replace("\r", " ").replace("\n", " ")}~${it.principalAmount}~${it.interestAmount}~${it.openingBalance}"
    }
    context.getSharedPreferences("target_pro_installments", Context.MODE_PRIVATE).edit().putString("entries", raw).apply()
    syncInstallmentReminders(context, entries)
}

fun createDisbursedInstallmentSchedule(context: Context, customer: String, phone: String, loanType: String, installmentAmount: Double, cycle: String, firstDate: LocalDate, count: Int) {
    val entries = loadInstallments(context).toMutableList()
    val months = cycleMonths(cycle)
    // A one-time payment must always create exactly one entry, regardless of a stale or invalid count.
    val effectiveCount = if (cycle == "دفعة واحدة") 1 else count.coerceAtLeast(1)
    val generated = (0 until effectiveCount).map { index ->
        val due = if (cycle == "دفعة واحدة") firstDate else firstDate.plusMonths(months * index)
        InstallmentEntry(customer, phone, due, installmentAmount, index + 1, effectiveCount, loanType = loanType)
    }
    entries.addAll(generated)
    saveInstallments(context, entries)
}

fun createDisbursedAmortizingInstallmentSchedule(
    context: Context, customer: String, phone: String, loanType: String,
    principal: Double, annualRatePercent: Double, firstDate: LocalDate, months: Int
) {
    if (principal <= 0.0 || months !in 1..600 || annualRatePercent !in 0.0..100.0) return
    val rate = annualRatePercent / 1200.0
    val payment = if (rate == 0.0) principal / months else {
        val factor = Math.pow(1.0 + rate, -months.toDouble())
        principal * rate / (1.0 - factor)
    }
    var balance = principal
    val generated = (0 until months).map { index ->
        val interest = balance * rate
        val principalPart = if (index == months - 1) balance else (payment - interest).coerceAtMost(balance)
        val actualPayment = principalPart + interest
        val entry = InstallmentEntry(
            customer = customer, phone = phone,
            dueDate = firstDate.plusMonths(index.toLong()),
            amount = actualPayment, number = index + 1, total = months,
            loanType = loanType, principalAmount = principalPart,
            interestAmount = interest, openingBalance = balance
        )
        balance = (balance - principalPart).coerceAtLeast(0.0)
        entry
    }
    val entries = loadInstallments(context).toMutableList()
    entries.addAll(generated)
    saveInstallments(context, entries)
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
fun InstallmentsScreen(modifier: Modifier = Modifier) {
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
    var editPhoneIndex by remember { mutableIntStateOf(-1) }
    var statusFilter by remember { mutableStateOf("الكل") }
    var loanFilter by remember { mutableStateOf("كل أنواع القروض") }
    var sortOrder by remember { mutableStateOf("المتأخرون أولًا") }
    var statusMenu by remember { mutableStateOf(false) }
    var loanMenu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    val month = try { YearMonth.parse(selectedMonth) } catch (_: Exception) { YearMonth.now() }
    // Paid installments remain in local history, but disappear from the active follow-up list.
    val visible = entries.withIndex().filter { indexed ->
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
    }.let { list ->
        when (sortOrder) {
            "أكبر مبلغ متبقٍ" -> list.sortedByDescending { installmentArrearsFor(entries, it.value, today).dueAmount }
            "نوع القرض" -> list.sortedWith(compareBy<IndexedValue<InstallmentEntry>> { it.value.loanType }.thenBy { it.value.dueDate })
            "الأقدم استحقاقًا" -> list.sortedBy { it.value.dueDate }
            else -> list.sortedWith(
                compareByDescending<IndexedValue<InstallmentEntry>> { installmentArrearsFor(entries, it.value, today).overdueCount > 0 }
                    .thenByDescending { installmentArrearsFor(entries, it.value, today).daysLate }
                    .thenBy { it.value.dueDate }
            )
        }
    }
    val overdueCount = visible.count { it.value.dueDate.isBefore(today) }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 24.dp, bottom = 12.dp)) {
        Text("متابعة الأقساط", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("يعرض كل العملاء وجداولهم افتراضيًا، مع تقديم المتأخرين وإظهار إجمالي المستحقات المتراكمة.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 5.dp))
        if (Build.VERSION.SDK_INT >= 33 && !notificationsAllowed) {
            OutlinedButton(onClick = { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("تفعيل تنبيهات الأقساط المستحقة والمتأخرة")
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { allMonths = !allMonths }, modifier = Modifier.fillMaxWidth()) {
                Text(if (allMonths) "عرض كل الشهور والعملاء" else "تصفية حسب الشهر المحدد")
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1.4f)) {
                OutlinedButton(onClick = { monthMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("الشهر: " + monthNames[selectedMonthNumber - 1]) }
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
            }, label = { Text("السنة الميلادية") }, singleLine = true, modifier = Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f)) {
                OutlinedButton(onClick = { statusMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(statusFilter) }
                DropdownMenu(expanded = statusMenu, onDismissRequest = { statusMenu = false }) {
                    listOf("الكل", "لم يتم السداد", "تم السداد جزئيًا", "تم السداد كليًا").forEach { option ->
                        DropdownMenuItem(text = { Text(option) }, onClick = { statusFilter = option; statusMenu = false })
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                OutlinedButton(onClick = { loanMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(loanFilter) }
                DropdownMenu(expanded = loanMenu, onDismissRequest = { loanMenu = false }) {
                    (listOf("كل أنواع القروض") + installmentLoanTypes).forEach { option ->
                        DropdownMenuItem(text = { Text(option) }, onClick = { loanFilter = option; loanMenu = false })
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { sortMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("ترتيب: $sortOrder") }
            DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                listOf("المتأخرون أولًا", "الأقدم استحقاقًا", "أكبر مبلغ متبقٍ", "نوع القرض").forEach { option ->
                    DropdownMenuItem(text = { Text(option) }, onClick = { sortOrder = option; sortMenu = false })
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("النتائج: ${visible.size}", fontWeight = FontWeight.SemiBold)
            Text("المتأخر: $overdueCount", color = if (overdueCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }
        Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) { Text("＋ إضافة عميل / جدول أقساط") }
        if (visible.isEmpty()) {
            Text("لا توجد أقساط عليها مبالغ لهذا الشهر.", modifier = Modifier.padding(top = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(Modifier.weight(1f).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(visible, key = { it.index }) { indexed ->
                    val item = indexed.value
                    val late = if (item.dueDate.isBefore(today)) ChronoUnit.DAYS.between(item.dueDate, today).toInt() else 0
                    var expanded by remember(item.customer, item.dueDate, item.number) { mutableStateOf(false) }
                    Card(Modifier.fillMaxWidth().clickable { expanded = !expanded }) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(item.customer, fontWeight = FontWeight.Bold)
                                    Text("الهاتف: ${displayInstallmentPhone(item.phone)}", style = MaterialTheme.typography.bodySmall)
                                    Text("القسط: ${money(item.amount)} جنيه", style = MaterialTheme.typography.bodySmall)
                                    val arrears = installmentArrearsFor(entries, item, today)
                                    if (arrears.dueAmount > 0.004) {
                                        Text("إجمالي المستحق حتى اليوم: ${money(arrears.dueAmount)} جنيه", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodySmall)
                                        if (arrears.overdueCount > 0) {
                                            Text("متأخر في ${arrears.overdueCount} قسط • ${arrears.daysLate} يوم", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                        } else {
                                            Text("مستحق اليوم", color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                }
                                Column(horizontalAlignment = androidx.compose.ui.Alignment.End) {
                                    Text("${money(item.remaining)} جنيه", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                                    Text(targetProDisplayDate(item.dueDate.toString()), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                            if (expanded) {
                                HorizontalDivider(Modifier.padding(vertical = 7.dp))
                                Text("الهاتف: ${displayInstallmentPhone(item.phone)}")
                                Text("نوع القرض: ${item.loanType}")
                                Text("القسط ${item.number} من ${item.total}")
                                Text("المسدد: ${money(item.paid)} جنيه", color = MaterialTheme.colorScheme.primary)
                                if (item.principalAmount > 0.0 || item.interestAmount > 0.0) {
                                    Text("أصل القسط: ${money(item.principalAmount)} جنيه • الفائدة: ${money(item.interestAmount)} جنيه")
                                    Text("رصيد الأصل قبل القسط: ${money(item.openingBalance)} جنيه", style = MaterialTheme.typography.bodySmall)
                                }
                                Text("المتبقي: ${money(item.remaining)} جنيه", fontWeight = FontWeight.Bold)
                                Text(if (late > 0) "متأخر $late يوم" else if (item.dueDate == today) "مستحق اليوم" else "لم يحن موعده",
                                    color = if (late > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { fullPaymentIndex = indexed.index }, modifier = Modifier.weight(1f)) { Text("تم السداد كليًا") }
                                    OutlinedButton(onClick = { partialIndex = indexed.index }, modifier = Modifier.weight(1f)) { Text("سداد جزئي") }
                                }
                                OutlinedButton(onClick = { editPhoneIndex = indexed.index }, modifier = Modifier.fillMaxWidth()) { Text(if (item.phone.isBlank()) "＋ إضافة رقم الهاتف" else "تعديل رقم الهاتف") }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = {
                                        if (item.phone.isBlank()) {
                                            Toast.makeText(context, "أضف رقم هاتف العميل أولاً من بيانات العميل", Toast.LENGTH_LONG).show()
                                        } else {
                                            openPhoneDialer(context, item.phone)
                                        }
                                    }, modifier = Modifier.weight(1f)) { Text("اتصال") }
                                    OutlinedButton(onClick = {
                                        if (item.phone.isBlank()) {
                                            Toast.makeText(context, "أضف رقم هاتف العميل أولاً من بيانات العميل", Toast.LENGTH_LONG).show()
                                        } else {
                                            openWhatsApp(context, item.phone)
                                        }
                                    }, modifier = Modifier.weight(1f)) { Text("واتساب") }
                                }
                            } else {
                                Text("اضغط لعرض التفاصيل", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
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
        AddInstallmentScheduleDialog(onDismiss = { showAdd = false }, onSave = { customer, phone, loanType, amount, cycle, firstDate, count ->
            // Manual one-time schedules also produce exactly one installment.
            val effectiveCount = if (cycle == "دفعة واحدة") 1 else count.coerceAtLeast(1)
            val generated = (0 until effectiveCount).map { index ->
                val due = if (cycle == "دفعة واحدة") firstDate else firstDate.plusMonths(cycleMonths(cycle) * index)
                InstallmentEntry(customer, phone, due, amount, index + 1, effectiveCount, loanType = loanType)
            }
            entries.addAll(generated)
            saveInstallments(context, entries)
            recordAudit(context,"جدول أقساط",customer,"إضافة","نوع القرض / المبلغ / الدورية / عدد الأقساط","",loanType+" / "+money(amount)+" / "+cycle+" / "+count)
            recordCustomerInteraction(context,customer,phone,"إضافة جدول أقساط يدوي","$loanType • مبلغ القسط: ${money(amount)} جنيه • الدورية: $cycle • أول استحقاق: $firstDate • عدد الأقساط: $count")
            Toast.makeText(context, "تم إنشاء جدول من ${generated.size} قسط", Toast.LENGTH_LONG).show()
            showAdd = false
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
private fun AddInstallmentScheduleDialog(onDismiss: () -> Unit, onSave: (String, String, String, Double, String, LocalDate, Int) -> Unit) {
    val context = LocalContext.current
    var customer by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var loanType by remember { mutableStateOf("القروض الزراعية") }
    var loanMenu by remember { mutableStateOf(false) }
    var amount by remember { mutableStateOf("") }
    var cycle by remember { mutableStateOf("شهري") }
    var cycleMenu by remember { mutableStateOf(false) }
    var firstDate by remember { mutableStateOf(LocalDate.now().format(installmentDateFormat)) }
    var count by remember { mutableStateOf("12") }
    var error by remember { mutableStateOf("") }
    var confirmSave by remember { mutableStateOf(false) }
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة جدول أقساط") },
        text = {
            Column(Modifier.heightIn(max = 520.dp)) {
                OutlinedTextField(customer, { customer = it; error = "" }, label = { Text("اسم العميل") }, singleLine = true)
                OutlinedTextField(phone, { phone = normalizeDigits(it); error = "" }, label = { Text("رقم الهاتف") }, singleLine = true)
                TextButton(onClick = { contactPicker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) }) { Text("اختيار رقم من جهات الاتصال") }
                Box {
                    OutlinedButton(onClick = { loanMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("نوع القرض: $loanType") }
                    DropdownMenu(expanded = loanMenu, onDismissRequest = { loanMenu = false }) {
                        installmentLoanTypes.forEach { option ->
                            DropdownMenuItem(text = { Text(option) }, onClick = { loanType = option; loanMenu = false })
                        }
                    }
                }
                OutlinedTextField(amount, { amount = normalizeDigits(it); error = "" }, label = { Text("مبلغ كل قسط (جنيه)") }, singleLine = true)
                Box {
                    OutlinedButton(onClick = { cycleMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("دورية القسط: $cycle") }
                    DropdownMenu(expanded = cycleMenu, onDismissRequest = { cycleMenu = false }) {
                        installmentCycles.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { cycle = option; if (option == "دفعة واحدة") count = "1"; cycleMenu = false }) }
                    }
                }
                TargetProDatePickerField(firstDate, { firstDate = it; error = "" }, "تاريخ أول قسط")
                if (cycle != "دفعة واحدة") OutlinedTextField(count, { count = normalizeDigits(it); error = "" }, label = { Text("عدد الأقساط") }, singleLine = true)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                Text("يمكن إضافة العملاء الحاليين أو القدامى، واختيار رقمهم مباشرة من جهات الاتصال.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parsedAmount = parseLocalizedDouble(amount)
                val parsedDate = try { LocalDate.parse(firstDate, installmentDateFormat) } catch (_: Exception) { null }
                val parsedCount = if (cycle == "دفعة واحدة") 1 else parseLocalizedInt(count)
                when {
                    customer.isBlank() -> error = "اكتب اسم العميل."
                    phone.isBlank() -> error = "اختر رقم الهاتف أو اكتبه."
                    parsedAmount == null || parsedAmount <= 0 -> error = "أدخل مبلغ قسط صحيحًا."
                    parsedDate == null -> error = "اختر تاريخ أول قسط من التقويم."
                    parsedCount == null || parsedCount !in 1..600 -> error = "عدد الأقساط يجب أن يكون من 1 إلى 600."
                    else -> confirmSave = true
                }
            }) { Text("حفظ وإنشاء الأقساط") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
    if (confirmSave) {
        val confirmedAmount = parseLocalizedDouble(amount) ?: 0.0
        val confirmedDate = try { LocalDate.parse(firstDate, installmentDateFormat) } catch (_: Exception) { LocalDate.now() }
        val confirmedCount = if (cycle == "دفعة واحدة") 1 else (parseLocalizedInt(count) ?: 1)
        AlertDialog(
            onDismissRequest = { confirmSave = false },
            title = { Text("تأكيد إنشاء جدول الأقساط") },
            text = {
                Column {
                    Text("اسم العميل: $customer", fontWeight = FontWeight.Bold)
                    Text("نوع القرض: $loanType")
                    Text("مبلغ كل قسط: ${money(confirmedAmount)} جنيه")
                    Text("عدد الأقساط: $confirmedCount")
                    Text("إجمالي الجدول: ${money(confirmedAmount * confirmedCount)} جنيه")
                    Text("الدورية: $cycle")
                    Text("أول استحقاق: ${targetProDisplayDate(confirmedDate.toString())}")
                    Text("هل تؤكد إنشاء جدول الأقساط؟", modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmSave = false
                    onSave(customer.trim(), phone.trim(), loanType, confirmedAmount, cycle, confirmedDate, confirmedCount)
                }) { Text("تأكيد وإنشاء") }
            },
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
