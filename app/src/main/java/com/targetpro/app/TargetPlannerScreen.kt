package com.targetpro.app

import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import java.text.DecimalFormat

private val moneyFormat = DecimalFormat("#,##0.##")
private fun displayNumber(value: Double) = String.format(java.util.Locale.US, "%,.2f", value)
private val builtInProducts = listOf("العملاء الجدد", "القروض الزراعية", "القروض متناهية الصغر", "القروض المضمنة", "القروض غير المضمنة", "الودائع والشهادات", "بطاقات الائتمان")

@Composable
fun TargetPlannerScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("target_pro_targets", android.content.Context.MODE_PRIVATE) }
    val products = remember {
        mutableStateListOf<String>().apply {
            addAll(builtInProducts)
            addAll(prefs.getString("custom_products", "")!!.split("\n", "\\n").filter { it.isNotBlank() && it !in builtInProducts })
        }
    }
    var product by remember { mutableStateOf(products.first()) }
    var productMenu by remember { mutableStateOf(false) }
    var showAddProduct by remember { mutableStateOf(false) }
    var newProductName by remember { mutableStateOf("") }
    var addProductError by remember { mutableStateOf("") }
    var pendingProductName by remember { mutableStateOf<String?>(null) }
    var confirmAddProduct by remember { mutableStateOf(false) }
    var baselineMode by remember { mutableStateOf("الربع الأول") }
    var modeMenu by remember { mutableStateOf(false) }
    var baselineAmount by remember { mutableStateOf("100000") }
    var baselinePercent by remember { mutableStateOf("15") }
    var q1 by remember { mutableStateOf("15") }
    var q2 by remember { mutableStateOf("25") }
    var q3 by remember { mutableStateOf("25") }
    var q4 by remember { mutableStateOf("35") }
    var hasSaved by remember { mutableStateOf(false) }
    var monthlyOverrides by remember { mutableStateOf<List<String>?>(null) }
    var statusRefresh by remember { mutableIntStateOf(0) }
    var pendingSaveAction by remember { mutableStateOf("") }
    var productSearch by remember { mutableStateOf("") }
    var productFilterExpanded by remember { mutableStateOf(false) }
    var productStatusFilter by remember { mutableStateOf("الكل") }
    var productSortOrder by remember { mutableStateOf("الترتيب الحالي") }
    val plannerScrollState = rememberScrollState()
    val plannerScrollScope = rememberCoroutineScope()

    LaunchedEffect(product) {
        val p = "product_$product:"
        hasSaved = prefs.contains(p + "amount")
        baselineMode = prefs.getString(p + "mode", "الربع الأول") ?: "الربع الأول"
        baselineAmount = prefs.getString(p + "amount", "") ?: ""
        baselinePercent = prefs.getString(p + "basePercent", "") ?: ""
        q1 = prefs.getString(p + "q1", "25") ?: "25"
        q2 = prefs.getString(p + "q2", "25") ?: "25"
        q3 = prefs.getString(p + "q3", "25") ?: "25"
        q4 = prefs.getString(p + "q4", "25") ?: "25"
        val storedMonths = (1..12).map { prefs.getString(p + "m$it", "") ?: "" }
        monthlyOverrides = storedMonths.takeIf { values -> values.all { it.isNotBlank() } }
    }

    val countBased = product == "العملاء الجدد" || product == "بطاقات الائتمان"
    val unit = when (product) { "العملاء الجدد" -> "عميل"; "بطاقات الائتمان" -> "بطاقة"; else -> "جنيه" }
    val amount = parseLocalizedDouble(baselineAmount) ?: 0.0
    val basePct = parseLocalizedDouble(baselinePercent) ?: 0.0
    val annual = if (baselineMode == "الربع الأول") {
        val p = parseLocalizedDouble(q1) ?: 0.0
        if (p > 0) amount * 100.0 / p else 0.0
    } else if (basePct > 0) amount * 100.0 / basePct else 0.0
    val percentages = listOf(q1, q2, q3, q4).map { parseLocalizedDouble(it) ?: 0.0 }
    val totalPct = percentages.sum()
    val annualValue = if (countBased) kotlin.math.round(annual) else annual
    val rawQuarters = percentages.map { annualValue * it / 100.0 }
    val quarters = if (countBased) listOf(kotlin.math.round(rawQuarters[0]), kotlin.math.round(rawQuarters[1]), kotlin.math.round(rawQuarters[2]), annualValue - kotlin.math.round(rawQuarters[0]) - kotlin.math.round(rawQuarters[1]) - kotlin.math.round(rawQuarters[2])) else rawQuarters
    val firstMonthFits = baselineMode != "الشهر الأول" || amount <= quarters[0] + 0.009
    val baseValid = annual > 0 && amount > 0 && (!countBased || amount % 1.0 == 0.0) && percentages.all { it >= 0 } && kotlin.math.abs(totalPct - 100.0) < 0.01 && firstMonthFits
    val firstQuarterMonths = if (countBased) { val n = quarters[0].toInt(); if (baselineMode == "الشهر الأول") { val left = (n - amount.toInt()).coerceAtLeast(0); listOf(amount.toInt(), left / 2, left - left / 2).map { it.toDouble() } } else listOf(n / 3, n / 3, n - (n / 3) * 2).map { it.toDouble() } } else if (baselineMode == "الشهر الأول") listOf(amount, (quarters[0] - amount) / 2.0, (quarters[0] - amount) / 2.0) else List(3) { quarters[0] / 3.0 }
    val monthlyDefaults = buildList {
        addAll(firstQuarterMonths)
        for (quarterIndex in 1..3) {
            val quarterValue = quarters[quarterIndex]
            if (countBased) {
                val n = quarterValue.toInt()
                addAll(listOf(n / 3, n / 3, n - (n / 3) * 2).map { it.toDouble() })
            } else {
                addAll(List(3) { quarterValue / 3.0 })
            }
        }
    }
    val monthlyValues = monthlyOverrides ?: monthlyDefaults.map {
        if (countBased) it.toInt().toString() else String.format(java.util.Locale.US, "%.2f", it)
    }
    val monthlyAmounts = monthlyValues.map { parseLocalizedDouble(it) ?: Double.NaN }
    val monthlyTotals = (0..3).map { quarterIndex -> monthlyAmounts.drop(quarterIndex * 3).take(3).sum() }
    val monthlyValid = monthlyAmounts.all { it.isFinite() && it >= 0.0 && (!countBased || it % 1.0 == 0.0) } &&
        monthlyTotals.indices.all { kotlin.math.abs(monthlyTotals[it] - quarters[it]) < if (countBased) 0.001 else 0.011 }
    val valid = baseValid && monthlyValid

    val savedStatuses = remember(products.toList(), statusRefresh) {
        products.map { item -> item to prefs.contains("product_$item:amount") }
    }
    val visibleProducts = products.filter { item ->
        (productSearch.isBlank() || item.contains(productSearch, true)) &&
        (productStatusFilter == "الكل" || (productStatusFilter == "مسجل" && prefs.contains("product_$item:amount")) || (productStatusFilter == "غير مسجل" && !prefs.contains("product_$item:amount")))
    }.let { rows -> when(productSortOrder) { "الاسم" -> rows.sortedBy { it.lowercase() }; "المسجل أولًا" -> rows.sortedByDescending { prefs.contains("product_$it:amount") }; else -> rows } }

    Column(Modifier.fillMaxSize().verticalScroll(plannerScrollState).padding(16.dp)) {
        Text("إعداد المستهدفات", fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Text("حدد نقطة البداية لكل منتج، وسنحسب السنوي والأرباع والشهور تلقائيًا.", modifier = Modifier.padding(top = 6.dp, bottom = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        TargetProListTools(productSearch, { productSearch = it }, "ابحث باسم المنتج", onFilterClick = { productFilterExpanded = !productFilterExpanded }, sortOptions = listOf("الترتيب الحالي", "الاسم", "المسجل أولًا"), onSortSelected = { productSortOrder = it }, onScrollToTop = { plannerScrollScope.launch { plannerScrollState.animateScrollTo(0) } }, onScrollToEnd = { plannerScrollScope.launch { plannerScrollState.animateScrollTo(plannerScrollState.maxValue) } })
        if (productFilterExpanded) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("الكل", "مسجل", "غير مسجل").forEach { choice -> FilterChip(selected = productStatusFilter == choice, onClick = { productStatusFilter = choice }, label = { Text(choice) }) } }
        Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("حالة تسجيل المستهدفات: ${savedStatuses.count { it.second }} من ${savedStatuses.size}", fontWeight = FontWeight.Bold)
                savedStatuses.filter { it.first in visibleProducts }.forEach { (item, saved) ->
                    Row(Modifier.fillMaxWidth().padding(top = 7.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(item, modifier = Modifier.weight(1f))
                        if (saved) {
                            Text("✓ تم التسجيل", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        } else {
                            Text("○ لم يتم التسجيل", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("اختر المنتج لتسجيل مستهدفه", fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
        visibleProducts.chunked(2).forEach { rowProducts ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                rowProducts.forEach { item ->
                    Button(onClick = { product = item }, modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = if (product == item) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = if (product == item) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer)) {
                        Text(item)
                    }
                }
                if (rowProducts.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        OutlinedButton(onClick = { newProductName = ""; addProductError = ""; showAddProduct = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("＋ إضافة منتج مخصص") }
        if (product !in builtInProducts) Text("منتج مخصص — إعداداته مستقلة عن باقي المنتجات", color = MaterialTheme.colorScheme.tertiary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        if (hasSaved) Text("يوجد مستهدف محفوظ لهذا المنتج", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, modifier = Modifier.padding(top = 5.dp))
        Spacer(Modifier.height(10.dp))
        Box {
            OutlinedButton(onClick = { modeMenu = true }, modifier = Modifier.fillMaxWidth()) { Text("طريقة إدخال الأساس: $baselineMode") }
            DropdownMenu(expanded = modeMenu, onDismissRequest = { modeMenu = false }) {
                listOf("الربع الأول", "الشهر الأول").forEach { item -> DropdownMenuItem(text = { Text(item) }, onClick = { baselineMode = item; modeMenu = false }) }
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(value = baselineAmount, onValueChange = { baselineAmount = if (countBased) normalizeDigits(it).substringBefore('.').filter { ch -> ch in '0'..'9' } else normalizeDigits(it) }, label = { Text(if (baselineMode == "الربع الأول") "مستهدف الربع الأول ($unit)" else "مستهدف الشهر الأول ($unit)") }, modifier = Modifier.fillMaxWidth())
        if (baselineMode == "الشهر الأول") {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(value = baselinePercent, onValueChange = { baselinePercent = normalizeDigits(it) }, label = { Text("نسبة الشهر الأول من المستهدف السنوي (%)") }, modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(16.dp))
        Text("نسب توزيع الأرباع", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text("يجب أن يكون مجموع نسب الأرباع الأربعة 100%.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
        listOf("الربع الأول" to q1, "الربع الثاني" to q2, "الربع الثالث" to q3, "الربع الرابع" to q4).forEachIndexed { i, pair ->
            OutlinedTextField(value = pair.second, onValueChange = { raw -> val v = normalizeDigits(raw); when (i) { 0 -> q1 = v; 1 -> q2 = v; 2 -> q3 = v; else -> q4 = v } }, label = { Text("نسبة ${pair.first} (%)") }, modifier = Modifier.fillMaxWidth().padding(top = 7.dp))
        }
        Text("إجمالي النسب: ${displayNumber(totalPct)}%", modifier = Modifier.padding(top = 8.dp), color = if (kotlin.math.abs(totalPct - 100.0) < 0.01) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(16.dp))
        Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("نتيجة التوزيع — $product", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                Text("المستهدف السنوي: ${if (countBased) englishNumber(annualValue) else displayNumber(annualValue)} $unit", modifier = Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                if (!valid) Text(if (!firstMonthFits) "مبلغ الشهر الأول أكبر من مستهدف الربع الأول؛ راجع النسب أو المبلغ." else "راجع المبالغ والنسب؛ يجب أن يكون مجموع نسب الأرباع 100% وأن تكون نسبة الأساس أكبر من صفر.", color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
                quarters.forEachIndexed { i, value ->
                    Text("الربع ${i + 1}: ${if (countBased) englishNumber(value) else displayNumber(value)} $unit", modifier = Modifier.padding(top = 9.dp), fontWeight = FontWeight.SemiBold)
                    (0..2).forEach { m ->
                        val monthIndex = i * 3 + m
                        OutlinedTextField(
                            value = monthlyValues[monthIndex],
                            onValueChange = { raw ->
                                val updated = monthlyValues.toMutableList()
                                updated[monthIndex] = if (countBased) normalizeDigits(raw).filter { it in '0'..'9' } else normalizeDigits(raw)
                                monthlyOverrides = updated
                            },
                            label = { Text("الشهر ${i * 3 + m + 1} ($unit)") },
                            modifier = Modifier.fillMaxWidth().padding(top = 5.dp),
                            singleLine = true
                        )
                    }
                    Text("إجمالي شهور الربع: ${if (countBased) englishNumber(monthlyTotals[i]) else displayNumber(monthlyTotals[i])} $unit", fontSize = 12.sp, color = if (kotlin.math.abs(monthlyTotals[i] - value) < if (countBased) 0.001 else 0.011) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                }
                OutlinedButton(onClick = { monthlyOverrides = null }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    Text("إعادة التوزيع الشهري تلقائيًا")
                }
                if (!monthlyValid) Text("مجموع الشهور الثلاثة في كل ربع يجب أن يساوي مستهدف الربع نفسه، مع أعداد صحيحة للمنتجات العددية.", color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        Button(onClick = { pendingSaveAction = "save" }, enabled = valid, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
            Text(if (hasSaved) "حفظ التعديلات" else "حفظ واعتماد المستهدف")
        }
        OutlinedButton(onClick = { pendingSaveAction = "save_next" }, enabled = valid, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text("حفظ وإضافة مستهدف منتج آخر")
        }
        Text("يتم حفظ إعدادات كل منتج بشكل مستقل على هذا الجهاز.", modifier = Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
    }

    if (pendingSaveAction.isNotBlank()) {
        AlertDialog(
            onDismissRequest = { pendingSaveAction = "" },
            title = { Text("تأكيد حفظ المستهدف") },
            text = {
                Column {
                    Text("المنتج: $product", fontWeight = FontWeight.Bold)
                    Text("المستهدف السنوي: ${if (countBased) englishNumber(annualValue) else displayNumber(annualValue)} $unit")
                    Text("الأساس: $baselineMode — ${if (countBased) englishNumber(amount) else displayNumber(amount)} $unit")
                    Text("توزيع الأرباع: $q1% / $q2% / $q3% / $q4%")
                    Text("هل تؤكد حفظ هذه الإعدادات؟", modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val action = pendingSaveAction
                    pendingSaveAction = ""
                    val p = "product_$product:"
                    val previousAmount = prefs.getString(p + "amount", "").orEmpty()
                    val editor = prefs.edit().putString(p + "mode", baselineMode).putString(p + "amount", normalizeDigits(baselineAmount))
                        .putString(p + "basePercent", normalizeDigits(baselinePercent)).putString(p + "q1", normalizeDigits(q1))
                        .putString(p + "q2", normalizeDigits(q2)).putString(p + "q3", normalizeDigits(q3)).putString(p + "q4", normalizeDigits(q4))
                    monthlyValues.forEachIndexed { index, monthValue -> editor.putString(p + "m${index + 1}", normalizeDigits(monthValue)) }
                    editor.apply()
                    recordAudit(context,"مستهدف",product,"حفظ / تعديل","المستهدف الأساسي",previousAmount,baselineAmount)
                    hasSaved = true
                    statusRefresh++
                    if (action == "save_next") {
                        val next = products.firstOrNull { candidate -> !prefs.contains("product_$candidate:amount") }
                        if (next != null) {
                            product = next
                            baselineMode = "الربع الأول"
                            baselineAmount = ""
                            baselinePercent = ""
                            q1 = "25"
                            q2 = "25"
                            q3 = "25"
                            q4 = "25"
                            hasSaved = false
                            Toast.makeText(context, "تم الحفظ. تم اختيار المنتج التالي غير المسجل: $next", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "تم تسجيل جميع المنتجات الحالية. أضف منتجًا جديدًا أو اختر منتجًا للتعديل.", Toast.LENGTH_LONG).show()
                        }
                    } else {
                        Toast.makeText(context, "تم حفظ مستهدف $product على الجهاز", Toast.LENGTH_SHORT).show()
                    }
                }) { Text("تأكيد الحفظ") }
            },
            dismissButton = { TextButton(onClick = { pendingSaveAction = "" }) { Text("إلغاء") } }
        )
    }

    if (showAddProduct) {
        AlertDialog(
            onDismissRequest = { showAddProduct = false },
            title = { Text("إضافة منتج جديد") },
            text = {
                Column {
                    OutlinedTextField(value = newProductName, onValueChange = { newProductName = it; addProductError = "" }, label = { Text("اسم المنتج") }, singleLine = true)
                    if (addProductError.isNotBlank()) Text(addProductError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    Text("سيظهر المنتج في قائمة المستهدفات، ويمكن إعداد مستهدف مستقل له.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = newProductName.trim()
                    when {
                        name.isBlank() -> addProductError = "اكتب اسم المنتج أولًا."
                        name.length > 45 -> addProductError = "اسم المنتج يجب ألا يزيد عن 45 حرفًا."
                        products.any { it.equals(name, ignoreCase = true) } -> addProductError = "هذا المنتج موجود بالفعل."
                        else -> {
                            pendingProductName = name
                            confirmAddProduct = true
                            showAddProduct = false
                        }
                    }
                }) { Text("إضافة") }
            },
            dismissButton = { TextButton(onClick = { showAddProduct = false }) { Text("إلغاء") } }
        )
    }

    if (confirmAddProduct) {
        val name = pendingProductName.orEmpty()
        AlertDialog(
            onDismissRequest = { confirmAddProduct = false; pendingProductName = null },
            title = { Text("تأكيد إضافة المنتج") },
            text = { Text("هل تؤكد إضافة المنتج «$name» إلى قائمة المستهدفات؟") },
            confirmButton = {
                TextButton(onClick = {
                    products.add(name)
                    prefs.edit().putString("custom_products", products.filter { it !in builtInProducts }.joinToString("\n")).apply()
                    statusRefresh++
                    product = name
                    confirmAddProduct = false
                    pendingProductName = null
                    Toast.makeText(context, "تمت إضافة المنتج. اضبط مستهدفه ثم احفظه.", Toast.LENGTH_SHORT).show()
                }) { Text("تأكيد الإضافة") }
            },
            dismissButton = { TextButton(onClick = { confirmAddProduct = false; pendingProductName = null }) { Text("إلغاء") } }
        )
    }
}
