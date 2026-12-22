package com.targetpro.app

import android.content.Context
import android.widget.Toast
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
    val total: Int
)

private val installmentDateFormat = DateTimeFormatter.ISO_LOCAL_DATE
private val installmentCycles = listOf("شهري", "ربع سنوي", "نصف سنوي", "سنوي", "دفعة واحدة")

private fun cycleMonths(cycle: String): Long = when (cycle) {
    "ربع سنوي" -> 3L
    "نصف سنوي" -> 6L
    "سنوي" -> 12L
    else -> 1L
}

private fun loadInstallments(context: Context): List<InstallmentEntry> {
    val raw = context.getSharedPreferences("target_pro_installments", Context.MODE_PRIVATE)
        .getString("entries", "") ?: ""
    return raw.lines().mapNotNull { line ->
        val p = line.split("~")
        if (p.size != 6) return@mapNotNull null
        try {
            InstallmentEntry(p[0], p[1], LocalDate.parse(p[2]), p[3].toDouble(), p[4].toInt(), p[5].toInt())
        } catch (_: Exception) { null }
    }
}

private fun saveInstallments(context: Context, entries: List<InstallmentEntry>) {
    val raw = entries.joinToString("\n") {
        "${it.customer.replace("~", " ")}~${it.phone.replace("~", " ")}~${it.dueDate.format(installmentDateFormat)}~${it.amount}~${it.number}~${it.total}"
    }
    context.getSharedPreferences("target_pro_installments", Context.MODE_PRIVATE)
        .edit().putString("entries", raw).apply()
}

@Composable
fun InstallmentsScreen() {
    val context = LocalContext.current
    val entries = remember { mutableStateListOf<InstallmentEntry>().apply { addAll(loadInstallments(context)) } }
    val today = LocalDate.now()
    var selectedMonth by remember { mutableStateOf(YearMonth.now().toString()) }
    var showAdd by remember { mutableStateOf(false) }
    val month = try { YearMonth.parse(selectedMonth) } catch (_: Exception) { YearMonth.now() }
    val visible = entries.filter { YearMonth.from(it.dueDate) == month }.sortedBy { it.dueDate }
    val overdueCount = visible.count { it.dueDate.isBefore(today) }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("متابعة الأقساط", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("الأقساط المستحقة خلال الشهر المحدد مرتبة حسب تاريخ الاستحقاق.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 5.dp))
        OutlinedTextField(
            value = selectedMonth,
            onValueChange = { selectedMonth = it },
            label = { Text("الشهر (YYYY-MM)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp)
        )
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("عدد الأقساط: ${visible.size}", fontWeight = FontWeight.SemiBold)
            Text("المتأخر: $overdueCount", color = if (overdueCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        }
        Button(onClick = { showAdd = true }, modifier = Modifier.fillMaxWidth()) { Text("＋ إضافة عميل / جدول أقساط") }
        if (visible.isEmpty()) {
            Text("لا توجد أقساط مسجلة لهذا الشهر.", modifier = Modifier.padding(top = 24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            LazyColumn(Modifier.weight(1f).padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(visible) { item ->
                    val late = if (item.dueDate.isBefore(today)) ChronoUnit.DAYS.between(item.dueDate, today).toInt() else 0
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(item.customer, fontWeight = FontWeight.Bold)
                                Text("${item.amount} جنيه", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                            }
                            Text("الهاتف: ${item.phone}")
                            Text("الاستحقاق: ${item.dueDate.format(installmentDateFormat)}")
                            Text("القسط ${item.number} من ${item.total}")
                            Text(if (late > 0) "متأخر $late يوم" else if (item.dueDate == today) "مستحق اليوم" else "لم يحن موعده",
                                color = if (late > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddInstallmentScheduleDialog(
            onDismiss = { showAdd = false },
            onSave = { customer, phone, amount, cycle, firstDate, count ->
                val generated = (0 until count).map { index ->
                    val due = if (cycle == "دفعة واحدة") firstDate else firstDate.plusMonths(cycleMonths(cycle) * index)
                    InstallmentEntry(customer, phone, due, amount, index + 1, count)
                }
                entries.addAll(generated)
                saveInstallments(context, entries)
                Toast.makeText(context, "تم إنشاء جدول من ${generated.size} قسط", Toast.LENGTH_LONG).show()
                showAdd = false
            }
        )
    }
}

@Composable
private fun AddInstallmentScheduleDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, Double, String, LocalDate, Int) -> Unit
) {
    var customer by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var cycle by remember { mutableStateOf("شهري") }
    var cycleMenu by remember { mutableStateOf(false) }
    var firstDate by remember { mutableStateOf(LocalDate.now().format(installmentDateFormat)) }
    var count by remember { mutableStateOf("12") }
    var error by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("إضافة جدول أقساط") },
        text = {
            Column(Modifier.heightIn(max = 520.dp)) {
                OutlinedTextField(customer, { customer = it; error = "" }, label = { Text("اسم العميل") }, singleLine = true)
                OutlinedTextField(phone, { phone = it; error = "" }, label = { Text("رقم الهاتف") }, singleLine = true)
                OutlinedTextField(amount, { amount = it; error = "" }, label = { Text("مبلغ كل قسط (جنيه)") }, singleLine = true)
                Box {
                    OutlinedButton(onClick = { cycleMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("دورية القسط: $cycle") }
                    DropdownMenu(expanded = cycleMenu, onDismissRequest = { cycleMenu = false }) {
                        installmentCycles.forEach { option ->
                            DropdownMenuItem(text = { Text(option) }, onClick = { cycle = option; if (option == "دفعة واحدة") count = "1"; cycleMenu = false })
                        }
                    }
                }
                OutlinedTextField(firstDate, { firstDate = it; error = "" }, label = { Text("تاريخ أول قسط (YYYY-MM-DD)") }, singleLine = true)
                if (cycle != "دفعة واحدة") OutlinedTextField(count, { count = it; error = "" }, label = { Text("عدد الأقساط") }, singleLine = true)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
                Text("يمكن استخدام هذه الشاشة لإضافة العملاء الحاليين أو العملاء القدامى يدويًا.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val parsedAmount = amount.toDoubleOrNull()
                val parsedDate = try { LocalDate.parse(firstDate, installmentDateFormat) } catch (_: Exception) { null }
                val parsedCount = if (cycle == "دفعة واحدة") 1 else count.toIntOrNull()
                when {
                    customer.isBlank() -> error = "اكتب اسم العميل."
                    phone.isBlank() -> error = "اكتب رقم الهاتف."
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
