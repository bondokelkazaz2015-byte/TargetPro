package com.targetpro.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
fun GlobalSearchScreen(initialQuery: String = "", onOpen: (String, String) -> Unit) {
    val context = LocalContext.current
    var query by remember(initialQuery) { mutableStateOf(initialQuery) }
    val customers = remember(query) { searchCustomerRecords(context, query) }
    val achievements = remember(query) { searchAchievementRecords(context, query) }
    val installments = remember(query) { searchInstallmentRecords(context, query) }
    val tasks = remember(query) { searchTaskRecords(context, query) }
    val total = customers.size + achievements.size + installments.size + tasks.size
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Text("البحث الشامل", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("ابحث مرة واحدة في العملاء والطلبات والأقساط والمهام.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp, bottom = 10.dp))
        OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text("اسم أو هاتف أو منتج أو رقم قرض أو مهمة") }, trailingIcon = { if (query.isNotBlank()) IconButton(onClick = { query = "" }) { Text("×") } })
        if (query.isBlank()) {
            Text("اكتب كلمة البحث لعرض النتائج من جميع الأقسام.", modifier = Modifier.padding(top = 18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text("عدد النتائج: $total", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 8.dp))
            if (total == 0) Text("لا توجد نتائج مطابقة. جرّب الاسم أو رقم الهاتف أو جزءًا من اسم المنتج.", modifier = Modifier.padding(top = 12.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 18.dp)) {
                if (customers.isNotEmpty()) {
                    item { SearchSectionTitle("العملاء", customers.size) }
                    items(customers.take(8)) { row ->
                        SearchResultCard(row[0], listOf(row[1], row[2], row[3]).filter { it.isNotBlank() }.joinToString(" • ")) { onOpen("customers", row[1].ifBlank { query }) }
                    }
                    item { TextButton(onClick = { onOpen("customers", query) }) { Text("عرض نتائج العملاء كلها") } }
                }
                if (achievements.isNotEmpty()) {
                    item { SearchSectionTitle("الإنجازات وطلبات التمويل", achievements.size) }
                    items(achievements.take(8)) { row ->
                        SearchResultCard(row[0], listOf(row[1], row[2] + " جنيه", row[3], targetProDisplayDate(row[4])).joinToString(" • ")) { onOpen("achievements", row[5].ifBlank { query }) }
                    }
                    item { TextButton(onClick = { onOpen("achievements", query) }) { Text("عرض نتائج الإنجازات كلها") } }
                }
                if (installments.isNotEmpty()) {
                    item { SearchSectionTitle("الأقساط", installments.size) }
                    items(installments.take(8)) { row ->
                        SearchResultCard(row[0], listOf(row[1], targetProDisplayDate(row[2]), "المتبقي " + row[3] + " جنيه").joinToString(" • ")) { onOpen("installments", row[4].ifBlank { query }) }
                    }
                    item { TextButton(onClick = { onOpen("installments", query) }) { Text("عرض نتائج الأقساط كلها") } }
                }
                if (tasks.isNotEmpty()) {
                    item { SearchSectionTitle("المهام", tasks.size) }
                    items(tasks.take(8)) { row ->
                        SearchResultCard(row[0], listOf(row[1], row[3], row[2]).filter { it.isNotBlank() }.joinToString(" • ")) { onOpen("tasks", row[0].ifBlank { query }) }
                    }
                    item { TextButton(onClick = { onOpen("tasks", query) }) { Text("عرض نتائج المهام كلها") } }
                }
            }
        }
    }
}

@Composable
private fun SearchSectionTitle(title: String, count: Int) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        Text("$count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SearchResultCard(title: String, subtitle: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
        }
    }
}
