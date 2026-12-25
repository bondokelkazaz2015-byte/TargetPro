package com.targetpro.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.launch
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.UUID

private val loanProducts = listOf("القروض الزراعية", "القروض متناهية الصغر", "القروض المضمنة", "القروض غير المضمنة")
private val directProducts = listOf("الودائع والشهادات", "العملاء الجدد")
private val approvalProducts = loanProducts + "بطاقات الائتمان"
private fun productsForAchievementFilter(records: List<AchievementRecord>) = records.map { it.product }.distinct().sorted()
private const val achievementPrefsName = "target_pro_achievements"

private data class AchievementRecord(
    val id: String,
    val product: String,
    val customer: String,
    val amount: Double,
    val status: String,
    val date: String,
    val installmentAmount: Double = 0.0,
    val installmentCycle: String = "",
    val firstInstallmentDate: String = "",
    val installmentCount: Int = 0,
    val loanDurationMonths: Int = 0,
    val phone: String = "",
    val employee: String = "",
    val branch: String = "",
    val annualInterestRate: Double = -1.0,
    val loanScheduleId: String = ""
)


private fun decliningMonthlyPayment(principal: Double, annualRatePercent: Double, months: Int): Double {
    if (principal <= 0.0 || months <= 0) return 0.0
    val monthlyRate = annualRatePercent / 1200.0
    if (monthlyRate == 0.0) return principal / months
    val factor = Math.pow(1.0 + monthlyRate, -months.toDouble())
    return principal * monthlyRate / (1.0 - factor)
}

fun searchAchievementRecords(context: Context, query: String): List<List<String>> {
    val q = query.trim()
    if (q.isBlank()) return emptyList()
    return loadAchievementRecords(context).filter { r ->
        listOf(r.customer, r.product, r.status, r.date, r.id).any { it.contains(q, true) } || phoneMatchesSearch(r.phone, q)
    }.sortedByDescending { it.date }.map { r ->
        listOf(r.customer, r.product, englishNumber(r.amount), r.status, r.date, r.phone)
    }
}

private fun loadAchievementRecords(context: Context): List<AchievementRecord> {
    val raw = context.getSharedPreferences(achievementPrefsName, Context.MODE_PRIVATE).getString("records", "") ?: ""
    return raw.lineSequence().mapNotNull { line ->
        val p = line.split("~")
        if (p.size < 6) null else try {
            AchievementRecord(p[0], p[1], p[2], p[3].toDouble(), p[4], p[5], p.getOrNull(6)?.toDoubleOrNull() ?: 0.0, p.getOrNull(7) ?: "", p.getOrNull(8) ?: "", p.getOrNull(9)?.toIntOrNull() ?: 0, p.getOrNull(10)?.toIntOrNull() ?: 0, p.getOrNull(11) ?: "", p.getOrNull(12) ?: "", p.getOrNull(13) ?: "", p.getOrNull(14)?.toDoubleOrNull() ?: -1.0, p.getOrNull(15) ?: "")
        } catch (_: Exception) { null }
    }.toList()
}

fun renameAchievementProduct(context: Context, oldName: String, newName: String) {
    val records = loadAchievementRecords(context)
    if (records.any { it.product == oldName }) {
        saveAchievementRecords(context, records.map { if (it.product == oldName) it.copy(product = newName) else it })
    }
}

fun deleteCustomerAchievementRecords(context: Context, customerName: String, customerPhone: String): Int {
    val phoneKey = normalizeDigits(customerPhone).filter { it.isDigit() }.takeLast(10)
    val current = loadAchievementRecords(context)
    val kept = current.filterNot { record ->
        val recordPhone = normalizeDigits(record.phone).filter { it.isDigit() }.takeLast(10)
        (phoneKey.isNotBlank() && (recordPhone == phoneKey || (recordPhone.isBlank() && record.customer.trim().equals(customerName.trim(), true)))) ||
            (phoneKey.isBlank() && record.customer.trim().equals(customerName.trim(), true))
    }
    val removed = current.size - kept.size
    if (removed > 0 && !saveAchievementRecords(context, kept)) return -1
    return removed
}
private fun saveAchievementRecords(context: Context, records: List<AchievementRecord>): Boolean {
    val safe: (String) -> String = { value -> value.replace("~", " ").replace("\r", " ").replace("\n", " ").trim() }
    val raw = records.joinToString("\n") {
        listOf(it.id, it.product, safe(it.customer), it.amount.toString(), safe(it.status), safe(it.date),
            it.installmentAmount.toString(), safe(it.installmentCycle), safe(it.firstInstallmentDate),
            it.installmentCount.toString(), it.loanDurationMonths.toString(), safe(it.phone),
            safe(it.employee), safe(it.branch), it.annualInterestRate.toString(), safe(it.loanScheduleId)).joinToString("~")
    }
    val prefs = context.getSharedPreferences(achievementPrefsName, Context.MODE_PRIVATE)
    val saved = prefs.edit().putString("records", raw).commit()
    return saved && prefs.getString("records", null) == raw
}

fun addAchievementFromCustomer(
    context: Context, product: String, customer: String, phone: String, amount: Double,
    status: String, operationDate: String, durationMonths: Int, cycle: String, installmentAmount: Double,
    employee: String = "", branch: String = "", annualRate: Double = -1.0
): Boolean {
    val records = loadAchievementRecords(context).toMutableList()
    val normalizedPhone = normalizeDigits(phone).filter { it.isDigit() }.takeLast(10)
    val sameCustomerAndProduct = records.withIndex().filter { (_, old) ->
        old.product == product && old.status != "مرفوض" &&
            ((normalizedPhone.isNotBlank() && normalizeDigits(old.phone).filter { it.isDigit() }.takeLast(10) == normalizedPhone) ||
                old.customer.trim().equals(customer.trim(), ignoreCase = true))
    }
    val exactMatch = sameCustomerAndProduct.firstOrNull { (_, old) -> old.date == operationDate && old.amount == amount }
    val pendingMatches = sameCustomerAndProduct.filter { it.value.status == "قيد الإجراء" }
    val existingIndex = exactMatch?.index ?: pendingMatches.singleOrNull()?.index ?: -1
    if (existingIndex >= 0) {
        val old = records[existingIndex]
        if (old.status == "محقق" || old.status == "تم الصرف") return false
        val updated = old.copy(
            customer = customer.trim(),
            amount = amount,
            date = operationDate,
            status = if (status == "محقق") "محقق" else old.status,
            phone = phone.trim(),
            installmentAmount = installmentAmount,
            installmentCycle = cycle,
            loanDurationMonths = durationMonths,
            annualInterestRate = if (annualRate >= 0.0) annualRate else old.annualInterestRate,
            employee = employee.ifBlank { old.employee },
            branch = branch.ifBlank { old.branch }
        )
        records[existingIndex] = updated
        if (!saveAchievementRecords(context, records)) return false
        syncCustomerFromAchievement(context, customer.trim(), phone.trim(), product, updated.status)
        return true
    }
    records.add(AchievementRecord(UUID.randomUUID().toString(), product, customer.trim(), amount, status, operationDate,
        installmentAmount, cycle, "", 0, durationMonths, phone.trim(), employee, branch, annualRate))
    if (!saveAchievementRecords(context, records)) return false
    syncCustomerFromAchievement(context, customer.trim(), phone.trim(), product, status)
    return true
}

fun achievedAmountForProduct(context: Context, product: String, quarter: Int? = null): Double {
    val year = LocalDate.now().year
    return loadAchievementRecords(context).filter {
        if (it.product != product || (it.status != "تم الصرف" && it.status != "محقق")) false
        else {
            val date = try { LocalDate.parse(it.date) } catch (_: Exception) { null }
            date != null && date.year == year && (quarter == null || date.monthValue in ((quarter - 1) * 3 + 1)..(quarter * 3))
        }
    }.sumOf { it.amount }
}


fun achievementAttributionRows(context: Context): List<List<String>> {
    val year = LocalDate.now().year
    return loadAchievementRecords(context).filter { record ->
        (record.status == "تم الصرف" || record.status == "محقق") &&
            (try { LocalDate.parse(record.date).year == year } catch (_: Exception) { false })
    }.sortedWith(compareBy<AchievementRecord> { it.branch }.thenBy { it.employee }.thenBy { it.product }.thenBy { it.date })
        .map { record -> listOf(record.employee.ifBlank { "غير محدد" }, record.branch.ifBlank { "غير محدد" }, record.product, record.amount.toString(), record.date) }
}

fun customerAchievementProfileRows(context: Context, customer: String, phone: String): List<List<String>> {
    val phoneKey = normalizeDigits(phone).filter { it.isDigit() }.takeLast(10)
    return loadAchievementRecords(context).filter { record ->
        if (phoneKey.isNotBlank()) normalizeDigits(record.phone).filter { it.isDigit() }.takeLast(10) == phoneKey
        else record.customer.trim().equals(customer.trim(), ignoreCase = true)
    }.sortedByDescending { it.date }.map { record ->
        listOf(record.id, record.product, englishNumber(record.amount), record.status, record.date, record.loanScheduleId)
    }
}

fun achievedByProductForStaff(context: Context, employee: String, branch: String): Map<String, Double> {
    val currentYear = LocalDate.now().year
    return loadAchievementRecords(context).filter { record ->
        record.employee == employee && record.branch == branch &&
            (record.status == "تم الصرف" || record.status == "محقق") &&
            (try { LocalDate.parse(record.date).year == currentYear } catch (_: Exception) { false })
    }.groupBy { it.product }.mapValues { (_, records) -> records.sumOf { it.amount } }
}

fun achievedAmountForIncentiveGroupByAttribution(context: Context, group: String, employee: String, branch: String, quarter: Int? = null): Double {
    val products = when (group) {
        "الودائع" -> listOf("الودائع والشهادات")
        "المبيعات" -> listOf("القروض المضمنة", "القروض غير المضمنة", "القروض متناهية الصغر")
        "بطاقات الائتمان" -> listOf("بطاقات الائتمان")
        "الودائع والشهادات" -> listOf("الودائع والشهادات")
        "القروض المضمونة" -> listOf("القروض المضمنة")
        "القروض غير المضمونة" -> listOf("القروض غير المضمنة")
        "القروض متناهية الصغر" -> listOf("القروض متناهية الصغر")
        else -> emptyList()
    }
    val year = LocalDate.now().year
    return loadAchievementRecords(context).filter { record ->
        record.product in products && (record.status == "تم الصرف" || record.status == "محقق") &&
            (employee == "كل الموظفين" || record.employee == employee) &&
            (branch == "كل الفروع" || record.branch == branch) &&
            (try {
                val date = LocalDate.parse(record.date)
                date.year == year && (quarter == null || date.monthValue in ((quarter - 1) * 3 + 1)..(quarter * 3))
            } catch (_: Exception) { false })
    }.sumOf { it.amount }
}

fun pendingAmountForIncentiveGroupByAttribution(context: Context, group: String, employee: String, branch: String, quarter: Int? = null): Double {
    val products = when (group) {
        "الودائع" -> listOf("الودائع والشهادات")
        "المبيعات" -> listOf("القروض المضمنة", "القروض غير المضمنة", "القروض متناهية الصغر")
        "بطاقات الائتمان" -> listOf("بطاقات الائتمان")
        "الودائع والشهادات" -> listOf("الودائع والشهادات")
        "القروض المضمونة" -> listOf("القروض المضمنة")
        "القروض غير المضمونة" -> listOf("القروض غير المضمنة")
        "القروض متناهية الصغر" -> listOf("القروض متناهية الصغر")
        else -> emptyList()
    }
    val year = LocalDate.now().year
    return loadAchievementRecords(context).filter { record ->
        record.product in products && record.status == "قيد الإجراء" &&
            (employee == "كل الموظفين" || record.employee == employee) &&
            (branch == "كل الفروع" || record.branch == branch) &&
            (try {
                val date = LocalDate.parse(record.date)
                date.year == year && (quarter == null || date.monthValue in ((quarter - 1) * 3 + 1)..(quarter * 3))
            } catch (_: Exception) { false })
    }.sumOf { it.amount }
}

fun achievedAmountForIncentiveGroup(context: Context, group: String): Double {
    val products = when (group) {
        "الودائع" -> listOf("الودائع والشهادات")
        "المبيعات" -> listOf("القروض المضمنة", "القروض غير المضمنة", "القروض متناهية الصغر")
        "بطاقات الائتمان" -> listOf("بطاقات الائتمان")
        else -> emptyList()
    }
    val year = LocalDate.now().year
    return loadAchievementRecords(context).filter { record ->
        record.product in products && (record.status == "تم الصرف" || record.status == "محقق") &&
            (try { LocalDate.parse(record.date).year == year } catch (_: Exception) { false })
    }.sumOf { it.amount }
}

@Composable
fun AchievementsScreen(modifier: Modifier = Modifier, initialSearch: String = "") {
    val context = LocalContext.current
    val records = remember { mutableStateListOf<AchievementRecord>().apply { addAll(loadAchievementRecords(context)) } }
    var showAdd by remember { mutableStateOf(false) }
    var pendingCustomerDelete by remember { mutableStateOf<AchievementRecord?>(null) }
    var pendingStatus by remember { mutableStateOf<String?>(null) }
    var selectedRecord by remember { mutableStateOf<String?>(null) }
    var showDisbursementForm by remember { mutableStateOf(false) }
    var searchQuery by remember(initialSearch) { mutableStateOf(initialSearch) }
    var filterExpanded by remember { mutableStateOf(false) }
    var statusFilter by remember { mutableStateOf("الكل") }
    var productFilter by remember { mutableStateOf("كل المنتجات") }
    var productFilterMenu by remember { mutableStateOf(false) }
    var statusFilterMenu by remember { mutableStateOf(false) }
    var sortOrder by remember { mutableStateOf("الأحدث") }
    val listState = rememberLazyListState()
    val scrollScope = rememberCoroutineScope()
    val visibleRecords = records.filter { record ->
        (statusFilter == "الكل" || record.status == statusFilter) &&
        (productFilter == "كل المنتجات" || record.product == productFilter) &&
        (searchQuery.isBlank() || record.customer.contains(searchQuery, true) || phoneMatchesSearch(record.phone, searchQuery) || record.product.contains(searchQuery, true))
    }.let { rows -> when (sortOrder) { "الأقدم" -> rows.sortedBy { it.date }; "العميل" -> rows.sortedBy { it.customer.lowercase() }; else -> rows.sortedByDescending { it.date } } }

    Column(modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 24.dp, bottom = 12.dp)) {
        Text("تسجيل الإنجازات والعمليات", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("سجّل العملية مرة واحدة، وسيُضاف المحقق تلقائيًا عند استيفاء شروط المنتج.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 5.dp))
        Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("＋ إضافة قرض أو وديعة أو عميل أو بطاقة") }
        val loanRecords = records.count { it.product in loanProducts }
        val disbursedLoans = records.filter { it.product in loanProducts && it.status == "تم الصرف" }.sumOf { it.amount }
        Card(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Column { Text("طلبات القروض", style = MaterialTheme.typography.labelMedium); Text("$loanRecords", fontWeight = FontWeight.Bold) }
                Column { Text("قروض تم صرفها", style = MaterialTheme.typography.labelMedium); Text(englishNumber(disbursedLoans) + " جنيه", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
            }
        }
        TargetProListTools(searchQuery, { searchQuery = it }, "ابحث باسم العميل أو الهاتف أو المنتج", onFilterClick = { filterExpanded = !filterExpanded }, sortOptions = listOf("الأحدث", "الأقدم", "العميل"), onSortSelected = { sortOrder = it }, onScrollToTop = { scrollScope.launch { listState.animateScrollToItem(0) } }, onScrollToEnd = { if (visibleRecords.isNotEmpty()) scrollScope.launch { listState.animateScrollToItem(visibleRecords.lastIndex) } })
        if (filterExpanded) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box { OutlinedButton(onClick = { productFilterMenu = true }) { Text("المنتج: $productFilter", style = MaterialTheme.typography.labelSmall) }; DropdownMenu(expanded = productFilterMenu, onDismissRequest = { productFilterMenu = false }) { (listOf("كل المنتجات") + productsForAchievementFilter(records)).forEach { choice -> DropdownMenuItem(text = { Text(choice) }, onClick = { productFilter = choice; productFilterMenu = false }) } } }
            Box { OutlinedButton(onClick = { statusFilterMenu = true }) { Text("الحالة: $statusFilter", style = MaterialTheme.typography.labelSmall) }; DropdownMenu(expanded = statusFilterMenu, onDismissRequest = { statusFilterMenu = false }) { listOf("الكل", "قيد الإجراء", "تم الصرف", "محقق", "مرفوض").forEach { choice -> DropdownMenuItem(text = { Text(choice) }, onClick = { statusFilter = choice; statusFilterMenu = false }) } } }
        }
        if (visibleRecords.isEmpty()) {
            Text("لا توجد عمليات مسجلة حتى الآن.", modifier = Modifier.padding(top = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(state = listState, modifier = Modifier.weight(1f).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(visibleRecords, key = { it.id }) { record ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(record.product, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                Text(record.status, color = if (record.status == "تم الصرف" || record.status == "محقق") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                            }
                            Text(record.customer)
                            Text(if (record.product == "العملاء الجدد") "عدد العملاء: ${englishNumber(record.amount)}" else if (record.product == "بطاقات الائتمان") "عدد البطاقات: ${englishNumber(record.amount)}" else "المبلغ: ${englishNumber(record.amount)} جنيه")
                            Text("التاريخ: ${targetProDisplayDate(record.date)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = { pendingCustomerDelete = record }) { Text("حذف بيانات العميل بالكامل") }
                            if (record.product in approvalProducts && record.status != "تم الصرف" && record.status != "مرفوض") {
                                OutlinedButton(onClick = { selectedRecord = record.id; if (record.product in loanProducts) showDisbursementForm = true else pendingStatus = "تم الصرف" }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text(if (record.product == "بطاقات الائتمان") "تأكيد إصدار البطاقة" else "تسجيل تم الصرف") }
                            }
                            if (record.product in approvalProducts && record.status != "مرفوض" && record.status != "تم الصرف") {
                                TextButton(onClick = { selectedRecord = record.id; pendingStatus = "مرفوض" }) { Text(if (record.product == "بطاقات الائتمان") "رفض البطاقة" else "رفض الطلب") }
                            }
                            if (record.product !in approvalProducts && record.status == "قيد الإجراء") {
                                OutlinedButton(onClick = { selectedRecord = record.id; pendingStatus = "محقق" }, modifier = Modifier.fillMaxWidth()) { Text("تأكيد تنفيذ العملية") }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingCustomerDelete?.let { record ->
        AlertDialog(
            onDismissRequest = { pendingCustomerDelete = null },
            title = { Text("حذف بيانات العميل بالكامل؟") },
            text = { Text("سيتم حذف ${record.customer} من الإنجازات وطلبات التمويل والأقساط وسجلات السداد وسجل العملاء والمهام المرتبطة. سيظل سجل التغييرات محتفظًا بأثر الحذف.") },
            confirmButton = { TextButton(onClick = {
                val counts = deleteCustomerDataEverywhere(context, record.id, record.customer, record.phone)
                if (counts == null) Toast.makeText(context, "تعذر إتمام الحذف بالكامل؛ تمت استعادة البيانات المحفوظة.", Toast.LENGTH_LONG).show()
                else {
                    records.removeAll { it.phone == record.phone || (record.phone.isBlank() && it.customer.equals(record.customer, true)) }
                    recordAudit(context, "عميل", record.id, "حذف شامل", "الاسم / الهاتف", record.customer + " / " + record.phone, "حذف من جميع الأقسام")
                    Toast.makeText(context, "تم حذف بيانات العميل من جميع الأقسام.", Toast.LENGTH_LONG).show()
                    pendingCustomerDelete = null
                }
            }) { Text("تأكيد الحذف") } },
            dismissButton = { TextButton(onClick = { pendingCustomerDelete = null }) { Text("إلغاء") } }
        )
    }
    if (showAdd) {
        AddAchievementDialog(
            onDismiss = { showAdd = false },
            onSave = { product, customer, phone, amount, status, durationMonths, cycle, installmentAmount, annualRate, operationDate, employee, branch ->
                val record = AchievementRecord(UUID.randomUUID().toString(), product, customer, amount, status, operationDate, installmentAmount, cycle, "", 0, durationMonths, phone, employee, branch, annualRate)
                records.add(record)
                if (!saveAchievementRecords(context, records)) {
                    records.removeAll { it.id == record.id }
                    Toast.makeText(context, "تعذر حفظ الإنجاز على الجهاز. لم يتم إغلاق الشاشة؛ حاول مرة أخرى.", Toast.LENGTH_LONG).show()
                } else {
                    recordAudit(context,"إنجاز / طلب",record.id,"إضافة", "المنتج / العميل / المبلغ / الحالة", "", product+" / "+customer+" / "+englishNumber(amount)+" / "+status, employee, branch)
                    syncCustomerFromAchievement(context, customer.trim(), phone.trim(), product, status)
                    recordCustomerInteraction(context, customer.trim(), phone.trim(), "تسجيل عملية جديدة", product + " • الحالة: " + status + " • المبلغ/العدد: " + englishNumber(amount) + " • التاريخ: " + operationDate)
                    Toast.makeText(context, if (status == "محقق") "تم حفظ الإنجاز وإضافته للمحقق" else if (product == "بطاقات الائتمان") "تم حفظ طلب البطاقة، ولن يحتسب إلا بعد الإصدار" else "تم حفظ طلب القرض، ولن يحتسب إلا بعد الصرف", Toast.LENGTH_LONG).show()
                    showAdd = false
                }
            }
        )
    }

    val recordId = selectedRecord
    val newStatus = pendingStatus
    if (showDisbursementForm && recordId != null) {
        val record = records.firstOrNull { it.id == recordId }
        if (record != null) DisbursementScheduleDialog(record = record, onDismiss = { showDisbursementForm = false; selectedRecord = null }, onConfirm = { installmentAmount, cycle, firstDate, count, phone, durationMonths, disbursementDate, principalAmount, annualRate ->
            val index = records.indexOfFirst { it.id == recordId }
            if (index >= 0) {
                val previous = records[index]
                val updated = previous.copy(status = "تم الصرف", amount = principalAmount, annualInterestRate = annualRate, date = disbursementDate.toString(), installmentAmount = installmentAmount, installmentCycle = "شهري", firstInstallmentDate = firstDate.toString(), installmentCount = count, loanDurationMonths = durationMonths, loanScheduleId = record.id, phone = phone)
                records[index] = updated
                if (!saveAchievementRecords(context, records)) {
                    records[index] = previous
                    Toast.makeText(context, "تعذر حفظ بيانات الصرف؛ لم يتم اعتماد العملية.", Toast.LENGTH_LONG).show()
                } else {
                    val scheduleSaved = createDisbursedAmortizingInstallmentSchedule(context, record.customer, phone, record.product, principalAmount, annualRate, firstDate, durationMonths, record.id)
                    if (!scheduleSaved) {
                        records[index] = previous
                        saveAchievementRecords(context, records)
                        Toast.makeText(context, "تعذر حفظ جدول الأقساط؛ تم إلغاء اعتماد الصرف.", Toast.LENGTH_LONG).show()
                    } else {
                        recordAudit(context,"إنجاز / طلب",record.id,"صرف قرض","مبلغ القرض / الفائدة / المدة / القسط / عدد الأقساط",previous.amount.toString()+" / "+previous.annualInterestRate.toString(), "تم الصرف / "+englishNumber(principalAmount)+" / "+englishNumber(annualRate)+"% / "+durationMonths+" شهر / "+englishNumber(installmentAmount)+" / "+count, record.employee, record.branch)
                        syncCustomerFromAchievement(context, record.customer, phone, record.product, "تم الصرف")
                        recordCustomerInteraction(context,record.customer,phone,"صرف القرض وإنشاء جدول الأقساط","${record.product} • مبلغ القرض: ${englishNumber(principalAmount)} جنيه • الفائدة السنوية المتناقصة: ${englishNumber(annualRate)}% • تاريخ الصرف: ${disbursementDate} • مدة القرض: ${durationMonths} شهر • القسط الشهري: ${englishNumber(installmentAmount)} جنيه • عدد الأقساط: ${count} • أول استحقاق: ${firstDate}")
                        Toast.makeText(context, "تم تأكيد الصرف وإنشاء جدول الأقساط بنجاح", Toast.LENGTH_LONG).show()
                        showDisbursementForm = false
                        selectedRecord = null
                    }
                }
            }
        })
    }
    if (recordId != null && newStatus != null) {
        val record = records.firstOrNull { it.id == recordId }
        if (record != null) AlertDialog(
            onDismissRequest = { selectedRecord = null; pendingStatus = null },
            title = { Text(when { newStatus == "محقق" -> "تأكيد تحقيق العملية"; record.product == "بطاقات الائتمان" && newStatus == "تم الصرف" -> "تأكيد إصدار بطاقة الائتمان"; record.product == "بطاقات الائتمان" -> "تأكيد رفض البطاقة"; newStatus == "تم الصرف" -> "تأكيد صرف القرض"; else -> "تأكيد رفض الطلب" }) },
            text = {
                Column {
                    Text("العميل: ${record.customer}", fontWeight = FontWeight.Bold)
                    Text(if (record.product == "بطاقات الائتمان") "المنتج: ${record.product}" else "نوع القرض: ${record.product}")
                    Text(if (record.product == "بطاقات الائتمان") "عدد البطاقات: ${englishNumber(record.amount)}" else "المبلغ: ${englishNumber(record.amount)} جنيه")
                    Text(when (newStatus) { "محقق" -> "سيُضاف الإنجاز إلى المحقق بعد التأكيد."; "تم الصرف" -> if (record.product == "بطاقات الائتمان") "سيُضاف عدد البطاقات للمحقق تلقائيًا بعد تأكيد الإصدار." else "سيُضاف المبلغ للمحقق تلقائيًا على الشاشة الرئيسية."; else -> "لن يُضاف هذا الطلب إلى المحقق." })
                    Text("هل تؤكد؟", modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val index = records.indexOfFirst { it.id == recordId }
                    if (index >= 0) {
                        val previous = records[index]
                        records[index] = previous.copy(status = newStatus)
                        if (!saveAchievementRecords(context, records)) {
                            records[index] = previous
                            Toast.makeText(context, "تعذر حفظ تغيير الحالة؛ لم يتم اعتماد العملية.", Toast.LENGTH_LONG).show()
                        } else {
                            recordAudit(context,"إنجاز / طلب",record.id,"تغيير الحالة","الحالة",previous.status,newStatus,record.employee,record.branch)
                            syncCustomerFromAchievement(context, record.customer, record.phone, record.product, newStatus)
                            recordCustomerInteraction(context, record.customer, record.phone, "تعديل حالة العملية", record.product + " • من الحالة «" + previous.status + "» إلى «" + newStatus + "» • المبلغ/العدد: " + englishNumber(record.amount))
                            Toast.makeText(context, when (newStatus) { "محقق" -> "تم تأكيد الإنجاز"; "تم الصرف" -> "تم الصرف وإضافة الإنجاز تلقائيًا"; else -> "تم رفض الطلب" }, Toast.LENGTH_SHORT).show()
                        }
                    }
                    selectedRecord = null
                    pendingStatus = null
                }) { Text("تأكيد") }
            },
            dismissButton = { TextButton(onClick = { selectedRecord = null; pendingStatus = null }) { Text("إلغاء") } }
        )
    }
}

@Composable
private fun AddAchievementDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, Double, String, Int, String, Double, Double, String, String, String) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("target_pro_targets", Context.MODE_PRIVATE) }
    val customProducts = remember { (prefs.getString("custom_products", "") ?: "").split("\n", "\\n").filter { it.isNotBlank() } }
    val products = loanProducts + directProducts + "بطاقات الائتمان" + customProducts.filter { it !in loanProducts && it !in directProducts && it != "بطاقات الائتمان" }
    var product by remember { mutableStateOf(loanProducts.first()) }
    var customer by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var employee by remember { mutableStateOf("غير محدد") }
    var branch by remember { mutableStateOf("غير محدد") }
    var employeeMenu by remember { mutableStateOf(false) }
    var branchMenu by remember { mutableStateOf(false) }
    val employees = listOf("غير محدد")
    val branches = listOf("غير محدد")
    var amountText by remember { mutableStateOf("") }
    var durationText by remember { mutableStateOf("12") }
    var installmentText by remember { mutableStateOf("") }
    var annualRateText by remember { mutableStateOf("") }
    var cycle by remember { mutableStateOf("شهري") }
    var operationDate by remember { mutableStateOf(LocalDate.now().toString()) }
    var cycleMenu by remember { mutableStateOf(false) }
    var productMenu by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val contactPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val uri = result.data?.data
            if (uri != null) {
                try {
                    context.contentResolver.query(uri, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                            val numberIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                            if (nameIndex >= 0) customer = cursor.getString(nameIndex).orEmpty()
                            if (numberIndex >= 0) phone = normalizeDigits(cursor.getString(numberIndex).orEmpty())
                            error = ""
                        }
                    }
                } catch (_: Exception) {
                    error = "تعذر قراءة بيانات جهة الاتصال. حاول مرة أخرى."
                }
            }
        }
    }
    val isLoan = product in loanProducts
    val requiresApproval = product in approvalProducts
    val isCount = product == "العملاء الجدد" || product == "بطاقات الائتمان"
    val unit = if (product == "العملاء الجدد") "عدد الحسابات المفتوحة" else if (product == "بطاقات الائتمان") "عدد البطاقات" else "المبلغ بالجنيه"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة عملية جديدة") },
        text = {
            Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState()).imePadding()) {
                Box {
                    OutlinedButton(onClick = { productMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("المنتج: $product") }
                    DropdownMenu(expanded = productMenu, onDismissRequest = { productMenu = false }) {
                        products.forEach { p -> DropdownMenuItem(text = { Text(p) }, onClick = { product = p; productMenu = false; amountText = ""; durationText = "12"; installmentText = ""; annualRateText = ""; cycle = "شهري"; error = "" }) }
                    }
                }
                OutlinedTextField(customer, { customer = it; error = "" }, label = { Text(if (product == "العملاء الجدد") "اسم العميل / صاحب الحساب" else "اسم العميل أو وصف العملية") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(phone, { phone = normalizeDigits(it).filter { ch -> ch.isDigit() || ch == '+' || ch == ' ' || ch == '-' }; error = "" }, label = { Text("رقم موبايل العميل") }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone))
                TextButton(onClick = { contactPicker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) }, modifier = Modifier.fillMaxWidth()) { Text("اختيار الاسم ورقم الموبايل من جهات الاتصال") }
                TargetProDatePickerField(operationDate, { operationDate = it; error = "" }, "تاريخ تحقيق العملية")
                OutlinedTextField(amountText, { raw ->
                    val normalized = normalizeDigits(raw)
                    amountText = if (isCount) normalized.substringBefore('.').filter { it in '0'..'9' } else normalized
                    error = ""
                }, label = { Text(unit) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (isLoan) {
                    OutlinedTextField(durationText, { durationText = normalizeDigits(it).filter { ch -> ch.isDigit() }; error = "" }, label = { Text("مدة القرض بالشهور") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Box {
                        OutlinedButton(onClick = { cycleMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("دورية القسط: $cycle") }
                        DropdownMenu(expanded = cycleMenu, onDismissRequest = { cycleMenu = false }) {
                            listOf("شهري", "ربع سنوي", "نصف سنوي", "سنوي", "دفعة واحدة").forEach { option ->
                                DropdownMenuItem(text = { Text(option) }, onClick = { cycle = option; cycleMenu = false })
                            }
                        }
                    }
                    OutlinedTextField(annualRateText, { annualRateText = normalizeDigits(it); error = "" }, label = { Text("معدل الفائدة السنوي المتناقص (%)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    val previewPrincipal = parseLocalizedDouble(amountText) ?: 0.0
                    val previewMonths = parseLocalizedInt(durationText) ?: 0
                    val previewRate = parseLocalizedDouble(annualRateText) ?: 0.0
                    val previewPayment = if (previewPrincipal > 0 && previewMonths > 0) decliningMonthlyPayment(previewPrincipal, previewRate, previewMonths) else 0.0
                    if (previewPayment > 0) Text("القسط الشهري الثابت المتوقع: ${englishNumber(previewPayment)} جنيه", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    Text("سيتم إنشاء جدول شهري يوضح أصل القسط والفائدة المتناقصة والرصيد بعد تسجيل الصرف.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (requiresApproval) Text(if (product == "بطاقات الائتمان") "طلب البطاقة سيظل غير محتسب حتى تأكيد إصدارها، وقد يتم رفضه." else "طلب القرض سيظل غير محتسب حتى تغيّر حالته إلى «تم الصرف».", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                else Text("سيُسجل الإنجاز مباشرة بمجرد الحفظ.", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val amount = parseLocalizedDouble(amountText)
                when {
                    customer.isBlank() -> error = "اكتب اسم العميل أو وصف العملية."
                    amount == null || amount <= 0 -> error = "أدخل قيمة صحيحة أكبر من صفر."
                    runCatching { LocalDate.parse(operationDate) }.isFailure -> error = "اختر تاريخ تحقيق العملية من التقويم."
                    isCount && amount % 1.0 != 0.0 -> error = "العدد يجب أن يكون رقمًا صحيحًا بدون كسور."
                    isLoan && (parseLocalizedInt(durationText) == null || (parseLocalizedInt(durationText) ?: 0) !in 1..600) -> error = "أدخل مدة قرض صحيحة من شهر إلى 600 شهر."
                    isLoan && (parseLocalizedDouble(annualRateText) == null || (parseLocalizedDouble(annualRateText) ?: -1.0) < 0 || (parseLocalizedDouble(annualRateText) ?: 101.0) > 100) -> error = "أدخل معدل فائدة سنوي من 0 إلى 100%."
                    isLoan && cycle != "شهري" -> error = "جدول الفائدة المتناقصة يعتمد السداد الشهري فقط."
                     else -> onSave(product, customer.trim(), phone.trim(), amount, if (requiresApproval) "قيد الإجراء" else "محقق", if (isLoan) parseLocalizedInt(durationText) ?: 0 else 0, if (isLoan) "شهري" else "", 0.0, if (isLoan) parseLocalizedDouble(annualRateText) ?: 0.0 else 0.0, operationDate, "", "")
                }
            }) { Text("حفظ العملية") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}


@Composable
private fun LoanScheduleTableRow(cells: List<String>, header: Boolean) {
    val widths = listOf(64.dp, 142.dp, 132.dp, 126.dp, 116.dp, 104.dp, 132.dp)
    Row(
        Modifier.width(816.dp).background(
            if (header) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            RoundedCornerShape(if (header) 8.dp else 0.dp)
        ).padding(vertical = 9.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        cells.forEachIndexed { index, value ->
            Text(
                value,
                modifier = Modifier.width(widths[index]).padding(horizontal = 5.dp),
                style = if (header) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodySmall,
                fontWeight = if (header) FontWeight.Bold else FontWeight.Normal,
                color = if (header) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 2
            )
        }
    }
    if (!header) HorizontalDivider()
}

@Composable
private fun DisbursementScheduleDialog(
    record: AchievementRecord,
    onDismiss: () -> Unit,
    onConfirm: (Double, String, LocalDate, Int, String, Int, LocalDate, Double, Double) -> Unit
) {
    var principalText by remember(record.id) { mutableStateOf(record.amount.toString()) }
    var annualRateText by remember(record.id) { mutableStateOf(record.annualInterestRate.coerceAtLeast(0.0).toString()) }
    var phoneText by remember(record.id) { mutableStateOf(record.phone) }
    var durationText by remember(record.id) { mutableStateOf((record.loanDurationMonths.takeIf { it > 0 } ?: 12).toString()) }
    var cycle by remember(record.id) { mutableStateOf("شهري") }
    val monthsPerInstallment = 1
    val suggestedDisbursementDate = runCatching { LocalDate.parse(record.date) }.getOrDefault(LocalDate.now())
    var disbursementDate by remember(record.id) { mutableStateOf(suggestedDisbursementDate.toString()) }
    var firstDate by remember(record.id) { mutableStateOf(suggestedDisbursementDate.plusMonths(1).toString()) }
    val principalAmount = parseLocalizedDouble(principalText) ?: 0.0
    val annualRate = parseLocalizedDouble(annualRateText) ?: -1.0
    val durationMonths = parseLocalizedInt(durationText) ?: 0
    val count = durationMonths
    val calculatedPayment = if (principalAmount > 0.0 && annualRate in 0.0..100.0 && durationMonths > 0) decliningMonthlyPayment(principalAmount, annualRate, durationMonths) else 0.0
    var previewBalance = principalAmount
    val monthlyRate = annualRate.coerceAtLeast(0.0) / 1200.0
    val schedulePreview = (0 until count.coerceIn(0, 600)).map { index ->
        val opening = previewBalance
        val interestPart = opening * monthlyRate
        val principalPart = if (index == count - 1) opening else (calculatedPayment - interestPart).coerceAtMost(opening)
        previewBalance = (previewBalance - principalPart).coerceAtLeast(0.0)
        Triple(principalPart, interestPart, previewBalance)
    }
    val totalInterestPreview = schedulePreview.sumOf { it.second }
    var error by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    var showScheduleQuestion by remember { mutableStateOf(false) }
    var showScheduleTable by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("بيانات الصرف وجدول الأقساط") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()).imePadding()) {
                Text("العميل: ${record.customer}", fontWeight = FontWeight.Bold)
                Text("نوع القرض: ${record.product}")
                OutlinedTextField(principalText, { principalText = normalizeDigits(it); error = "" }, label = { Text("مبلغ القرض بالجنيه — قابل للتعديل") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(annualRateText, { annualRateText = normalizeDigits(it); error = "" }, label = { Text("معدل الفائدة السنوي المتناقص (%)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(phoneText, { phoneText = normalizeDigits(it).filter { ch -> ch.isDigit() || ch == '+' || ch == ' ' || ch == '-' }; error = "" }, label = { Text("رقم هاتف العميل للاتصال والواتساب") }, singleLine = true)
                OutlinedTextField(durationText, { durationText = normalizeDigits(it).filter { ch -> ch.isDigit() }; error = "" }, label = { Text("مدة القرض بالشهور") }, singleLine = true)
                Text("الفائدة السنوية المتناقصة: ${englishNumber(annualRate)}%")
                Text("القسط الشهري الثابت المحسوب: ${englishNumber(calculatedPayment)} جنيه", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth().clickable { showScheduleQuestion = true }.padding(vertical = 8.dp))
                Text("اضغط على مبلغ القسط لعرض جدول الأقساط بالتواريخ.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TargetProDatePickerField(disbursementDate, { disbursementDate = it; error = "" }, "تاريخ الصرف الفعلي — يمكن اختيار تاريخ سابق")
                TargetProDatePickerField(firstDate, { firstDate = it; error = "" }, "تاريخ بداية أول قسط")
                Text(
                    if (cycle == "دفعة واحدة") "عدد الأقساط: 1 فقط (دفعة واحدة)"
                    else "عدد الأقساط المحسوب تلقائيًا: ${if (count > 0) count else "—"}",
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                if (cycle == "دفعة واحدة") {
                    Text("سيتم إنشاء قسط واحد بتاريخ الاستحقاق المحدد، ولن تُنشأ أي أقساط شهرية أو دورية إضافية.", style = MaterialTheme.typography.bodySmall)
                }
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val amount = calculatedPayment.takeIf { it > 0.0 }
                val date = try { LocalDate.parse(firstDate) } catch (_: Exception) { null }
                val actualDisbursementDate = try { LocalDate.parse(disbursementDate) } catch (_: Exception) { null }
                when {
                    phoneText.filter { it.isDigit() }.length !in 10..15 -> error = "أدخل رقم هاتف صحيحًا للاتصال والواتساب."
                    principalAmount <= 0.0 -> error = "أدخل مبلغ قرض صحيحًا أكبر من صفر."
                    annualRate !in 0.0..100.0 -> error = "أدخل معدل فائدة سنوي من 0 إلى 100%."
                    durationMonths !in 1..600 -> error = "أدخل مدة صحيحة من شهر إلى 600 شهر."
                    amount == null || amount <= 0 -> error = "تعذر حساب القسط؛ راجع مبلغ القرض والفائدة والمدة."
                    date == null -> error = "اختر تاريخ أول قسط من التقويم."
                    actualDisbursementDate == null -> error = "اختر تاريخ الصرف من التقويم."
                    date.isBefore(actualDisbursementDate) -> error = "تاريخ أول قسط لا يمكن أن يسبق تاريخ الصرف الفعلي."
                    count !in 1..600 -> error = "عدد الأقساط غير صحيح."
                    else -> confirm = true
                }
            }) { Text("مراجعة وتأكيد") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
    if (showScheduleQuestion) AlertDialog(
        onDismissRequest = { showScheduleQuestion = false },
        title = { Text("عرض جدول الأقساط؟") },
        text = { Text("هل تريد عرض جدول الأقساط كاملًا بالتواريخ، مع أصل القرض والفائدة المتناقصة والرصيد المتبقي بعد كل قسط؟") },
        confirmButton = { TextButton(onClick = { showScheduleQuestion = false; showScheduleTable = true }) { Text("عرض الجدول") } },
        dismissButton = { TextButton(onClick = { showScheduleQuestion = false }) { Text("لاحقًا") } }
    )
    if (showScheduleTable) AlertDialog(
        onDismissRequest = { showScheduleTable = false },
        title = { Text("جدول السداد التفصيلي") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                Text("ملخص التمويل", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                Text("أصل القرض: ${englishNumber(principalAmount)} جنيه")
                Text("الفائدة السنوية المتناقصة: ${englishNumber(annualRate)}%")
                Text("مدة السداد: ${durationMonths} شهر • القسط الشهري: ${englishNumber(calculatedPayment)} جنيه", fontWeight = FontWeight.Bold)
                Text("إجمالي الفوائد: ${englishNumber(totalInterestPreview)} جنيه • إجمالي السداد: ${englishNumber(principalAmount + totalInterestPreview)} جنيه")
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text("جدول السداد — اسحب أفقيًا لرؤية باقي الأعمدة ورأسيًا للوصول لكل الأقساط", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    LoanScheduleTableRow(
                        listOf("القسط", "تاريخ الاستحقاق", "الرصيد الافتتاحي", "القسط الشهري", "أصل القسط", "الفائدة", "الرصيد المتبقي"),
                        header = true
                    )
                    schedulePreview.forEachIndexed { index, row ->
                        val dueDate = runCatching { LocalDate.parse(firstDate).plusMonths(index.toLong()) }.getOrNull()
                        val openingBalance = if (index == 0) principalAmount else schedulePreview[index - 1].third
                        LoanScheduleTableRow(
                            listOf(
                                (index + 1).toString(),
                                dueDate?.let { targetProDisplayDate(it.toString()) } ?: "—",
                                englishNumber(openingBalance),
                                englishNumber(row.first + row.second),
                                englishNumber(row.first),
                                englishNumber(row.second),
                                englishNumber(row.third)
                            ),
                            header = false
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showScheduleTable = false }) { Text("إغلاق") } }
    )
    if (confirm) {
        val amount = calculatedPayment
        val date = try { LocalDate.parse(firstDate) } catch (_: Exception) { LocalDate.now() }
        val paidDate = try { LocalDate.parse(disbursementDate) } catch (_: Exception) { LocalDate.now() }
        val count = durationMonths
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("تأكيد بيانات صرف القرض") },
            text = { Column {
                Text("العميل: ${record.customer}")
                Text("مبلغ القرض: ${englishNumber(principalAmount)} جنيه")
                Text("رقم الهاتف: ${phoneText.ifBlank { "لم يُسجل" }}")
                Text("مدة القرض: $durationMonths شهر")
                Text("مبلغ القسط الشهري الثابت: ${englishNumber(amount)} جنيه")
                Text("الفائدة السنوية المتناقصة: ${englishNumber(annualRate)}%")
                Text("الدورية: شهري")
                Text("تاريخ الصرف الفعلي: ${targetProDisplayDate(paidDate.toString())}")
                Text("بداية أول قسط: ${targetProDisplayDate(date.toString())}")
                Text("عدد الأقساط: $count${if (cycle == "دفعة واحدة") " (قسط واحد فقط)" else ""}")
                Text("إجمالي أصل القرض: ${englishNumber(principalAmount)} جنيه")
                if (true) {
                    Text("إجمالي الفائدة المتوقعة: ${englishNumber(totalInterestPreview)} جنيه")
                    Text("إجمالي المبلغ المستحق: ${englishNumber(principalAmount + totalInterestPreview)} جنيه")
                    Text("تفاصيل جدول السداد (أصل + فائدة + الرصيد المتبقي):", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                    schedulePreview.forEachIndexed { index, row ->
                        val dueDate = date.plusMonths(index.toLong())
                        Text("قسط ${index + 1} • ${targetProDisplayDate(dueDate.toString())}")
                        Text("أصل: ${englishNumber(row.first)} ج • فائدة: ${englishNumber(row.second)} ج • القسط: ${englishNumber(row.first + row.second)} ج")
                        Text("الرصيد المتبقي: ${englishNumber(row.third)} ج", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                } else {
                    Text("إجمالي الأقساط: ${englishNumber(amount * count)} جنيه")
                    (0 until count).forEach { n -> Text("القسط ${n + 1}: ${targetProDisplayDate(date.plusMonths(n.toLong()).toString())} — ${englishNumber(amount)} جنيه") }
                }
                if (date.isBefore(paidDate)) Text("تنبيه: تاريخ أول قسط يسبق تاريخ الصرف المختار؛ راجع التاريخين قبل التأكيد.", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                Text("راجع مبلغ القرض والمدة والفائدة والتواريخ، ولن يتم اعتماد الصرف إلا بعد التأكيد النهائي.", modifier = Modifier.padding(top = 8.dp))
                Text("هل تؤكد الصرف وإنشاء جدول المتابعة؟", modifier = Modifier.padding(top = 8.dp))
            } },
            confirmButton = { TextButton(onClick = { confirm = false; onConfirm(amount, "شهري", date, count, phoneText.trim(), durationMonths, paidDate, principalAmount, annualRate) }) { Text("تأكيد الصرف والحفظ") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("رجوع للتعديل") } }
        )
    }
}


/** Rows for user-selected reports. The stored operation date is the effective disbursement/achievement date. */
fun achievementReportRows(
    context: Context,
    scope: String,
    selectedProduct: String,
    fromDate: String,
    toDate: String
): List<List<String>> {
    val salesProducts = setOf("القروض متناهية الصغر", "القروض المضمنة", "القروض غير المضمنة")
    val depositProducts = setOf("الودائع والشهادات")
    val from = LocalDate.parse(fromDate)
    val to = LocalDate.parse(toDate)
    return loadAchievementRecords(context)
        .filter { record ->
            if (record.status != "تم الصرف" && record.status != "محقق") return@filter false
            val date = try { LocalDate.parse(record.date) } catch (_: Exception) { return@filter false }
            if (date.isBefore(from) || date.isAfter(to)) return@filter false
            val inScope = when (scope) {
                "المبيعات" -> record.product in salesProducts
                "الودائع" -> record.product in depositProducts
                else -> true
            }
            inScope && (selectedProduct == "كل المنتجات" || record.product == selectedProduct)
        }
        .sortedWith(compareBy<AchievementRecord> { it.date }.thenBy { it.product }.thenBy { it.customer })
        .map { record ->
            listOf(
                record.product,
                record.customer,
                record.amount.toString(),
                record.date,
                record.employee.ifBlank { "غير محدد" },
                record.branch.ifBlank { "غير محدد" }
            )
        }
}
