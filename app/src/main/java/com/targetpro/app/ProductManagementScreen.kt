package com.targetpro.app

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight

private val fixedProducts = listOf("العملاء الجدد", "القروض الزراعية", "القروض متناهية الصغر", "القروض المضمنة", "القروض غير المضمنة", "الودائع والشهادات", "بطاقات الائتمان")

@Composable
fun ProductManagementScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("target_pro_targets", Context.MODE_PRIVATE) }
    var refresh by remember { mutableIntStateOf(0) }
    val customProducts = remember(refresh) {
        prefs.getString("custom_products", "").orEmpty().split("\n", "\\n").filter { it.isNotBlank() && it !in fixedProducts }
    }
    var showEditor by remember { mutableStateOf(false) }
    var editingName by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var archiveName by remember { mutableStateOf<String?>(null) }
    val archivedProducts = remember(refresh) { prefs.getString("archived_custom_products", "").orEmpty().split("\n", "\\n").filter { it.isNotBlank() && it !in fixedProducts } }
    var restoreName by remember { mutableStateOf<String?>(null) }
    var pendingName by remember { mutableStateOf<String?>(null) }
    var confirmEditorSave by remember { mutableStateOf(false) }
    var productSearch by remember { mutableStateOf("") }
    var filterExpanded by remember { mutableStateOf(false) }
    var productFilter by remember { mutableStateOf("الكل") }
    var sortOrder by remember { mutableStateOf("الاسم") }
    val listState = rememberLazyListState()
    val scrollScope = rememberCoroutineScope()
    val visibleCustomProducts = customProducts.filter { productFilter != "المخفية فقط" && (productSearch.isBlank() || it.contains(productSearch, true)) }.let { if (sortOrder == "الاسم") it.sortedBy { value -> value.lowercase() } else it }
    val visibleArchivedProducts = archivedProducts.filter { productFilter != "النشطة فقط" && (productSearch.isBlank() || it.contains(productSearch, true)) }.let { if (sortOrder == "الاسم") it.sortedBy { value -> value.lowercase() } else it }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("إدارة المنتجات", fontSize = 23.sp, fontWeight = FontWeight.Bold)
        Text("أضف منتجاتك الخاصة أو عدّل أسماءها. إخفاء المنتج لا يمسح إعدادات مستهدفاته المحفوظة.", modifier = Modifier.padding(top = 6.dp, bottom = 14.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(onClick = { editingName = null; name = ""; error = ""; showEditor = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("إضافة منتج جديد")
        }
        Text("المنتجات الأساسية", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
        fixedProducts.forEach { Text("• $it", modifier = Modifier.padding(vertical = 3.dp)) }
        TargetProListTools(productSearch,{productSearch=it},"ابحث باسم المنتج",onFilterClick={filterExpanded=!filterExpanded},sortOptions=listOf("الاسم","الترتيب الحالي"),onSortSelected={sortOrder=it},onScrollToTop={scrollScope.launch{listState.animateScrollToItem(0)}},onScrollToEnd={scrollScope.launch{listState.animateScrollToItem((visibleCustomProducts.size+visibleArchivedProducts.size-(if(visibleArchivedProducts.isEmpty())1 else 0)).coerceAtLeast(0))}})
        if(filterExpanded) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){listOf("الكل","النشطة فقط","المخفية فقط").forEach{choice->FilterChip(selected=productFilter==choice,onClick={productFilter=choice},label={Text(choice)})}}
        Text("المنتجات المخصصة", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
        if (visibleCustomProducts.isEmpty() && visibleArchivedProducts.isEmpty()) Text("لا توجد منتجات مطابقة للبحث أو الفلتر.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(state=listState,verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(visibleCustomProducts, key = { it }) { item ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(item, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                        IconButton(onClick = { editingName = item; name = item; error = ""; showEditor = true }) {
                            Icon(Icons.Default.Edit, contentDescription = "تعديل")
                        }
                        IconButton(onClick = { archiveName = item }) {
                            Icon(Icons.Default.Archive, contentDescription = "إخفاء")
                        }
                    }
                }
            }
            if (visibleArchivedProducts.isNotEmpty()) {
                item { Text("المنتجات المخفية (بياناتها وتقاريرها محفوظة)", fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp)) }
                items(visibleArchivedProducts, key = { "archived_$it" }) { item ->
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(item, modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = { restoreName = item }) { Text("استعادة") }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) AlertDialog(
        onDismissRequest = { showEditor = false },
        title = { Text(if (editingName == null) "إضافة منتج" else "تعديل اسم المنتج") },
        text = {
            Column {
                OutlinedTextField(value = name, onValueChange = { name = it; error = "" }, label = { Text("اسم المنتج") }, singleLine = true)
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val clean = name.trim()
                when {
                    clean.isBlank() -> error = "اكتب اسم المنتج."
                    clean.length > 45 -> error = "الاسم يجب ألا يزيد عن 45 حرفًا."
                    clean in fixedProducts -> error = "هذا الاسم مستخدم ضمن المنتجات الأساسية."
                    customProducts.any { it.equals(clean, true) && it != editingName } -> error = "هذا المنتج موجود بالفعل."
                    archivedProducts.any { it.equals(clean, true) } -> error = "هذا المنتج مؤرشف بالفعل. استعده من قائمة المنتجات المخفية بدلًا من إضافته مرة أخرى."
                    else -> {
                        pendingName = clean
                        confirmEditorSave = true
                        showEditor = false
                    }
                }
            }) { Text("حفظ") }
        },
        dismissButton = { TextButton(onClick = { showEditor = false }) { Text("إلغاء") } }
    )

    if (confirmEditorSave) {
        val newName = pendingName.orEmpty()
        val oldName = editingName
        AlertDialog(
            onDismissRequest = { confirmEditorSave = false; pendingName = null },
            title = { Text(if (oldName == null) "تأكيد إضافة المنتج" else "تأكيد تعديل المنتج") },
            text = {
                Column {
                    if (oldName != null) Text("الاسم الحالي: $oldName")
                    Text("الاسم الجديد: $newName", fontWeight = FontWeight.Bold)
                    Text("هل تؤكد تنفيذ العملية؟", modifier = Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val updated = customProducts.toMutableList()
                    if (oldName == null) updated.add(newName) else {
                        val index = updated.indexOf(oldName)
                        if (index >= 0) updated[index] = newName
                        if (oldName != newName) {
                            migrateProductSettings(context, prefs, oldName, newName)
                            renameAchievementProduct(context, oldName, newName)
                        }
                    }
                    prefs.edit().putString("custom_products", updated.joinToString("\n")).apply()
                    recordAudit(context,"منتج",oldName ?: newName,if(oldName==null)"إضافة" else "تعديل اسم","الاسم",oldName.orEmpty(),newName)
                    refresh++
                    confirmEditorSave = false
                    pendingName = null
                    Toast.makeText(context, if (oldName == null) "تمت إضافة المنتج" else "تم تعديل اسم المنتج", Toast.LENGTH_SHORT).show()
                }) { Text("تأكيد") }
            },
            dismissButton = { TextButton(onClick = { confirmEditorSave = false; pendingName = null }) { Text("إلغاء") } }
        )
    }

    archiveName?.let { item ->
        AlertDialog(
            onDismissRequest = { archiveName = null },
            title = { Text("إخفاء المنتج؟") },
            text = { Text("سيختفي «$item» من قائمة المنتجات الجديدة، لكن إعدادات المستهدفات المحفوظة لن تُحذف.") },
            confirmButton = {
                TextButton(onClick = {
                    val updated = customProducts.filterNot { it == item }
                    val archived = (archivedProducts + item).distinct()
                    prefs.edit().putString("custom_products", updated.joinToString("\n")).putString("archived_custom_products", archived.joinToString("\n")).apply()
                    recordAudit(context,"منتج",item,"إخفاء","الحالة","ظاهر","مخفي")
                    refresh++
                    archiveName = null
                    Toast.makeText(context, "تم إخفاء المنتج مع الاحتفاظ ببياناته", Toast.LENGTH_SHORT).show()
                }) { Text("إخفاء") }
            },
            dismissButton = { TextButton(onClick = { archiveName = null }) { Text("إلغاء") } }
        )
    }
    restoreName?.let { item ->
        AlertDialog(
            onDismissRequest = { restoreName = null },
            title = { Text("استعادة المنتج؟") },
            text = { Text("سيعود «$item» إلى قوائم إضافة المستهدفات والإنجازات والعملاء، مع الاحتفاظ بكل بياناته السابقة.") },
            confirmButton = {
                TextButton(onClick = {
                    val active = (customProducts + item).distinct()
                    val archived = archivedProducts.filterNot { it == item }
                    prefs.edit().putString("custom_products", active.joinToString("\n")).putString("archived_custom_products", archived.joinToString("\n")).apply()
                    recordAudit(context, "منتج", item, "استعادة", "الحالة", "مخفي", "ظاهر")
                    refresh++
                    restoreName = null
                    Toast.makeText(context, "تمت استعادة المنتج", Toast.LENGTH_SHORT).show()
                }) { Text("استعادة") }
            },
            dismissButton = { TextButton(onClick = { restoreName = null }) { Text("إلغاء") } }
        )
    }
}

private fun migrateProductSettings(context: Context, prefs: android.content.SharedPreferences, oldName: String, newName: String) {
    val oldPrefix = "product_$oldName:"
    val newPrefix = "product_$newName:"
    val editor = prefs.edit()
    prefs.all.filterKeys { it.startsWith(oldPrefix) }.forEach { (key, value) ->
        val newKey = newPrefix + key.removePrefix(oldPrefix)
        when (value) {
            is String -> editor.putString(newKey, value)
            is Int -> editor.putInt(newKey, value)
            is Long -> editor.putLong(newKey, value)
            is Float -> editor.putFloat(newKey, value)
            is Boolean -> editor.putBoolean(newKey, value)
            is Set<*> -> editor.putStringSet(newKey, value.filterIsInstance<String>().toSet())
        }
        editor.remove(key)
    }
    editor.apply()
    val incentivePrefs = context.getSharedPreferences("target_pro_incentives", Context.MODE_PRIVATE)
    val oldRate = incentivePrefs.getString("rewardPerMillion_$oldName", null)
    if (oldRate != null) {
        incentivePrefs.edit().putString("rewardPerMillion_$newName", oldRate).remove("rewardPerMillion_$oldName").apply()
    }
}
