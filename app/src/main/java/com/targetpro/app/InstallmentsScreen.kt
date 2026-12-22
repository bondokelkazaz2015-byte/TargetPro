package com.targetpro.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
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
    val paymentLog: String = ""
) {
    val remaining: Double get() = (amount - paid).coerceAtLeast(0.0)
    val isPaid: Boolean get() = remaining < 0.005
}

private val installmentDateFormat = DateTimeFormatter.ISO_LOCAL_DATE
private val installmentCycles = listOf("شهري", "ربع سنوي", "نصف سنوي", "سنوي", "دفعة واحدة")
private fun cycleMonths(cycle: String): Long = when (cycle) {
    "ربع سنوي" -> 3L
    "نصف سنوي" -> 6L
    "سنوي" -> 12L
    else -> 1L
}
private fun money(value: Double) = String.format(java.util.Locale("en"), "%.2f", value)

private fun loadInstallments(context: Context): List<InstallmentEntry> {
    val raw = context.getSharedPreferences("target_pro_installments", Context.MODE_PRIVATE).getString("entries", "") ?: ""
    return raw.lines().mapNotNull { line ->
        val p = line.split("~")
        try {
            if (p.size < 6) return@mapNotNull null
            InstallmentEntry(
                p[0], p[1], LocalDate.parse(p[2]), p[3].toDouble(), p[4].toInt(), p[5].toInt(),
                if (p.size >= 7) p[6].toDoubleOrNull() ?: 0.0 else 0.0,
                if (p.size >= 8) p[7] else ""
            )
        } catch (_: Exception) { null }
    }
}

private fun saveInstallments(context: Context, entries: List<InstallmentEntry>) {
    val raw = entries.joinToString("\n") {
        "${it.customer.replace("~", " ")}~${it.phone.replace("~", " ")}~${it.dueDate.format(installmentDateFormat)}~${it.amount}~${it.number}~${it.total}~${it.paid}~${it.paymentLog.replace("~", " ").replace("\n", " ")}"
    }
    context.getSharedPreferences("target_pro_installments", Context.MODE_PRIVATE).edit().putString("entries", raw).apply()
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
fun InstallmentsScreen() {
    val context = LocalContext.current
    val entries = remember { mutableStateListOf<InstallmentEntry>().apply { addAll(loadInstallments(context)) } }
    val today = LocalDate.now()
    var selectedMonth by remember { mutableStateOf(YearMonth.now().toString()) }
    var showAdd by remember { mutableStateOf(false) }
    var partialIndex by remember { mutableIntStateOf(-1) }
    val month = try { YearMonth.parse(selectedMonth) } catch (_: Exception) { YearMonth.now() }
    // Paid installments remain in local history, but disappear from the active follow-up list.
    val visible = entries.withIndex().filter { YearMonth.from(it.value.dueDate) == month && !it.value.isPaid }.sortedBy { it.value.dueDate }
    val overdueCount = visible.count { it.value.dueDate.isBefore(today) }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("متابعة الأقساط", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("تظهر هنا الأقساط التي ما زال عليها مبالغ فقط.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 5.dp))
        OutlinedTextField(selectedMonth, { selectedMonth = it }, label = { Text("الشهر (YYYY-MM)") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("الأقساط المتبقية: ${visible.size}", fontWeight = FontWeight.SemiBold)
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
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(item.customer, fontWeight = FontWeight.Bold)
                                Text("${money(item.remaining)} جنيه متبقي", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                            }
                            Text("الهاتف: ${item.phone}")
                            Text("الاستحقاق: ${item.dueDate.format(installmentDateFormat)}")
                            Text("القسط ${item.number} من ${item.total}")
                            Text("مبلغ القسط: ${money(item.amount)} جنيه")
                            Text("المسدد: ${money(item.paid)} جنيه", color = MaterialTheme.colorScheme.primary)
                            Text("المتبقي: ${money(item.remaining)} جنيه", fontWeight = FontWeight.Bold)
                            Text(if (late > 0) "متأخر $late يوم" else if (item.dueDate == today) "مستحق اليوم" else "لم يحن موعده",
                                color = if (late > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = {
                                    entries[indexed.index] = item.copy(paid = item.amount, paymentLog = item.paymentLog + "${LocalDate.now()}:سداد كلي;")
                                    saveInstallments(context, entries)
                                    Toast.makeText(context, "تم تسجيل السداد بالكامل", Toast.LENGTH_SHORT).show()
                                }, modifier = Modifier.weight(1f)) { Text("تم السداد كليًا") }
                                OutlinedButton(onClick = { partialIndex = indexed.index }, modifier = Modifier.weight(1f)) { Text("سداد جزئي") }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    if (item.phone.isNotBlank()) context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${item.phone}")))
                                }, modifier = Modifier.weight(1f)) { Text("اتصال") }
                                OutlinedButton(onClick = {
                                    val digits = item.phone.filter { it.isDigit() }.let { if (it.startsWith("00")) it.drop(2) else it }
                                    if (digits.isNotBlank()) {
                                        val international = if (digits.startsWith("0")) "2" + digits else digits
                                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$international"))
                                        try { context.startActivity(intent) } catch (_: Exception) { Toast.makeText(context, "واتساب غير متاح على الجهاز", Toast.LENGTH_SHORT).show() }
                                    }
                                }, modifier = Modifier.weight(1f)) { Text("واتساب") }
                            }
                        }
                    }
                }
            }
        }
    }

    if (partialIndex >= 0 && partialIndex < entries.size) {
        val item = entries[partialIndex]
        PartialPaymentDialog(item = item, onDismiss = { partialIndex = -1 }, onConfirm = { amount ->
            val updated = item.copy(paid = (item.paid + amount).coerceAtMost(item.amount),
                paymentLog = item.paymentLog + "${LocalDate.now()}:${money(amount)};")
            entries[partialIndex] = updated
            saveInstallments(context, entries)
            partialIndex = -1
            Toast.makeText(context, if (updated.isPaid) "تم استكمال سداد القسط" else "تم تسجيل السداد الجزئي", Toast.LENGTH_SHORT).show()
        })
    }

    if (showAdd) {
        AddInstallmentScheduleDialog(onDismiss = { showAdd = false }, onSave = { customer, phone, amount, cycle, firstDate, count ->
            val generated = (0 until count).map { index ->
                val due = if (cycle == "دفعة واحدة") firstDate else firstDate.plusMonths(cycleMonths(cycle) * index)
                InstallmentEntry(customer, phone, due, amount, index + 1, count)
            }
            entries.addAll(generated)
            saveInstallments(context, entries)
            Toast.makeText(context, "تم إنشاء جدول من ${generated.size} قسط", Toast.LENGTH_LONG).show()
            showAdd = false
        })
    }
}

@Composable
private fun PartialPaymentDialog(item: InstallmentEntry, onDismiss: () -> Unit, onConfirm: (Double) -> Unit) {
    var amountText by remember(item) { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("تسجيل سداد جزئي - ${item.customer}") },
        text = {
            Column {
                Text("مبلغ القسط: ${money(item.amount)} جنيه")
                Text("المسدد سابقًا: ${money(item.paid)} جنيه")
                Text("المتبقي: ${money(item.remaining)} جنيه", fontWeight = FontWeight.Bold)
                OutlinedTextField(amountText, { amountText = it; error = "" }, label = { Text("مبلغ السداد الحالي") }, singleLine = true)
                val newAmount = amountText.toDoubleOrNull()
                if (newAmount != null && newAmount > 0) Text("المتبقي بعد السداد: ${money((item.remaining - newAmount).coerceAtLeast(0.0))} جنيه")
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val amount = amountText.toDoubleOrNull()
                when {
                    amount == null || amount <= 0 -> error = "أدخل مبلغًا صحيحًا أكبر من صفر."
                    amount > item.remaining + 0.0001 -> error = "المبلغ أكبر من المتبقي على القسط."
                    else -> onConfirm(amount)
                }
            }) { Text("تأكيد السداد") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

@Composable
private fun AddInstallmentScheduleDialog(onDismiss: () -> Unit, onSave: (String, String, Double, String, LocalDate, Int) -> Unit) {
    val context = LocalContext.current
    var customer by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var cycle by remember { mutableStateOf("شهري") }
    var cycleMenu by remember { mutableStateOf(false) }
    var firstDate by remember { mutableStateOf(LocalDate.now().format(installmentDateFormat)) }
    var count by remember { mutableStateOf("12") }
    var error by remember { mutableStateOf("") }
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
                OutlinedTextField(phone, { phone = it; error = "" }, label = { Text("رقم الهاتف") }, singleLine = true)
                TextButton(onClick = { contactPicker.launch(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI)) }) { Text("اختيار رقم من جهات الاتصال") }
                OutlinedTextField(amount, { amount = it; error = "" }, label = { Text("مبلغ كل قسط (جنيه)") }, singleLine = true)
                Box {
                    OutlinedButton(onClick = { cycleMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("دورية القسط: $cycle") }
                    DropdownMenu(expanded = cycleMenu, onDismissRequest = { cycleMenu = false }) {
                        installmentCycles.forEach { option -> DropdownMenuItem(text = { Text(option) }, onClick = { cycle = option; if (option == "دفعة واحدة") count = "1"; cycleMenu = false }) }
                    }
                }
                OutlinedTextField(firstDate, { firstDate = it; error = "" }, label = { Text("تاريخ أول قسط (YYYY-MM-DD)") }, singleLine = true)
                if (cycle != "دفعة واحدة") OutlinedTextField(count, { count = it; error = "" }, label = { Text("عدد الأقساط") }, singleLine = true)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                Text("يمكن إضافة العملاء الحاليين أو القدامى، واختيار رقمهم مباشرة من جهات الاتصال.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parsedAmount = amount.toDoubleOrNull()
                val parsedDate = try { LocalDate.parse(firstDate, installmentDateFormat) } catch (_: Exception) { null }
                val parsedCount = if (cycle == "دفعة واحدة") 1 else count.toIntOrNull()
                when {
                    customer.isBlank() -> error = "اكتب اسم العميل."
                    phone.isBlank() -> error = "اختر رقم الهاتف أو اكتبه."
                    parsedAmount == null || parsedAmount <= 0 -> error = "أدخل مبلغ قسط صحيحًا."
                    parsedDate == null -> error = "اكتب التاريخ بصيغة YYYY-MM-DD."
                    parsedCount == null || parsedCount !in 1..600 -> error = "عدد الأقساط يجب أن يكون من 1 إلى 600."
                    else -> onSave(customer.trim(), phone.trim(), parsedAmount, cycle, parsedDate, parsedCount)
                }
            }) { Text("حفظ وإنشاء الأقساط") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}
