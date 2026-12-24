package com.targetpro.app

import android.content.Context
import android.content.Intent
import android.util.Base64
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class AuditEntry(
    val id:String, val timestamp:Long, val entity:String, val entityId:String,
    val action:String, val field:String, val oldValue:String, val newValue:String,
    val actor:String, val branch:String
)

private fun enc(value:String)=Base64.encodeToString(value.toByteArray(Charsets.UTF_8),Base64.NO_WRAP)
private fun dec(value:String)=try{String(Base64.decode(value,Base64.NO_WRAP),Charsets.UTF_8)}catch(_:Exception){""}

fun recordAudit(
    context:Context, entity:String, entityId:String="", action:String,
    field:String="", oldValue:String="", newValue:String="",
    actor:String="", branch:String=""
): Boolean {
    val prefs=context.getSharedPreferences("target_pro_audit",Context.MODE_PRIVATE)
    val entry=AuditEntry(UUID.randomUUID().toString(),System.currentTimeMillis(),entity,entityId,action,field,oldValue,newValue,actor,branch)
    val row=listOf(entry.id,entry.timestamp.toString(),entry.entity,entry.entityId,entry.action,entry.field,entry.oldValue,entry.newValue,entry.actor,entry.branch).joinToString("|"){enc(it)}
    val rows=prefs.getString("entries","").orEmpty().lineSequence().filter{it.isNotBlank()}.toMutableList()
    rows.add(0,row)
    val serialized=rows.take(2000).joinToString("\n")
    return prefs.edit().putString("entries",serialized).commit() &&
        prefs.getString("entries",null)==serialized
}

private fun readAudit(context:Context):List<AuditEntry> =
    context.getSharedPreferences("target_pro_audit",Context.MODE_PRIVATE).getString("entries","").orEmpty()
        .lineSequence().mapNotNull { row ->
            val p=row.split("|")
            if(p.size!=10)null else try {
                AuditEntry(dec(p[0]),dec(p[1]).toLong(),dec(p[2]),dec(p[3]),dec(p[4]),dec(p[5]),dec(p[6]),dec(p[7]),dec(p[8]),dec(p[9]))
            } catch(_:Exception){null}
        }.toList()

private fun csvCell(value:String):String = "\"" + value.replace("\"", "\"\"") + "\""

private fun shareAuditCsv(context:Context, entries:List<AuditEntry>) {
    val header=listOf("التاريخ","القسم","المعرف","الإجراء","الحقل","القيمة السابقة","القيمة الجديدة","الموظف","الفرع")
    val rows=entries.map { e -> listOf(
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss",Locale.US).format(Date(e.timestamp)),
        e.entity,e.entityId,e.action,e.field,e.oldValue,e.newValue,e.actor,e.branch
    ) }
    val csv=(listOf(header)+rows).joinToString("\n") { row -> row.joinToString(",") { csvCell(it) } }
    val send=Intent(Intent.ACTION_SEND).apply {
        type="text/csv"
        putExtra(Intent.EXTRA_SUBJECT,"سجل تغييرات Target Pro")
        putExtra(Intent.EXTRA_TEXT,csv)
    }
    context.startActivity(Intent.createChooser(send,"مشاركة سجل التغييرات"))
}

@Composable
fun AuditLogScreen(modifier: Modifier = Modifier) {
    val context=LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var filterExpanded by remember { mutableStateOf(false) }
    var entityFilter by remember { mutableStateOf("الكل") }
    var entityMenu by remember { mutableStateOf(false) }
    var sortOrder by remember { mutableStateOf("الأحدث") }
    val listState=rememberLazyListState();val scrollScope=rememberCoroutineScope()
    val entries=remember(refresh){readAudit(context)}
    val filtered=entries.filter { (entityFilter=="الكل" || it.entity==entityFilter) && (query.isBlank() || listOf(it.entity,it.entityId,it.action,it.field,it.oldValue,it.newValue,it.actor,it.branch).any{v->v.contains(query,true)}) }.let{rows->if(sortOrder=="الأقدم")rows.sortedBy{it.timestamp}else rows.sortedByDescending{it.timestamp}}
    Column(modifier.fillMaxSize().padding(16.dp)) {
        Text("سجل التغييرات",style=MaterialTheme.typography.headlineSmall)
        Text("يسجل العمليات والتعديلات التي تم ربطها بالسجل داخل التطبيق.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
        TargetProListTools(query,{query=it},"ابحث في السجل أو اسم العميل أو نوع التغيير",onFilterClick={filterExpanded=!filterExpanded},sortOptions=listOf("الأحدث","الأقدم"),onSortSelected={sortOrder=it},onScrollToTop={scrollScope.launch{listState.animateScrollToItem(0)}},onScrollToEnd={if(filtered.isNotEmpty())scrollScope.launch{listState.animateScrollToItem(filtered.lastIndex)}})
        if(filterExpanded) Box { OutlinedButton(onClick={entityMenu=true}){Text("نوع السجل: $entityFilter")}; DropdownMenu(expanded=entityMenu,onDismissRequest={entityMenu=false}){(listOf("الكل")+entries.map{it.entity}.distinct().sorted()).forEach{choice->DropdownMenuItem(text={Text(choice)},onClick={entityFilter=choice;entityMenu=false})}} }
        Row(Modifier.fillMaxWidth().padding(vertical=8.dp),horizontalArrangement=Arrangement.SpaceBetween) {
            Text("عدد السجلات: ${filtered.size}")
            Row {
                TextButton(onClick={refresh++}){Text("تحديث")}
                TextButton(onClick={ shareAuditCsv(context,filtered) },enabled=filtered.isNotEmpty()){Text("تصدير CSV")}
            }
        }
        if(filtered.isEmpty()) Text("لا توجد تغييرات مسجلة حتى الآن.",modifier=Modifier.padding(top=16.dp))
        LazyColumn(state=listState,verticalArrangement=Arrangement.spacedBy(8.dp)) {
            items(filtered,key={it.id}) { e ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text("${e.entity} • ${e.action}",style=MaterialTheme.typography.titleMedium)
                        if(e.entityId.isNotBlank()) Text("المعرف: ${e.entityId}")
                        if(e.field.isNotBlank()) Text("الحقل: ${e.field}")
                        if(e.oldValue.isNotBlank() || e.newValue.isNotBlank()) Text("من: ${e.oldValue.ifBlank{"—"}}  ←  إلى: ${e.newValue.ifBlank{"—"}}")
                        if(e.actor.isNotBlank() || e.branch.isNotBlank()) Text("الموظف: ${e.actor.ifBlank{"غير محدد"}} • الفرع: ${e.branch.ifBlank{"غير محدد"}}")
                        Text(SimpleDateFormat("d MMMM yyyy  hh:mm a",Locale("ar","EG")).format(Date(e.timestamp)),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
