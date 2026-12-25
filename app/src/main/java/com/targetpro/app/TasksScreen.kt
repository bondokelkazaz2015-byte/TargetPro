package com.targetpro.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.UUID

private data class WorkTask(val id:String,val title:String,val due:String,val note:String,val done:Boolean)
private fun readTasks(c:Context):List<WorkTask> = c.getSharedPreferences("target_pro_tasks",0).getString("items","").orEmpty().lineSequence().mapNotNull { line ->
 val p=line.split("~"); if(p.size==5) WorkTask(p[0],p[1],p[2],p[3],p[4]=="1") else null
}.toList()
fun rescheduleOpenTaskReminders(context: Context) {
    readTasks(context).filter { !it.done && it.due.isNotBlank() }.forEach { task ->
        scheduleTaskReminder(context, task.id, task.title, task.due)
    }
}

private fun saveTasks(c:Context,tasks:List<WorkTask>) {
 c.getSharedPreferences("target_pro_tasks",0).edit().putString("items",tasks.joinToString("\n"){listOf(it.id,it.title.replace("~"," ").replace("\r"," ").replace("\n"," "),it.due.replace("~"," ").replace("\r"," ").replace("\n"," "),it.note.replace("~"," ").replace("\r"," ").replace("\n"," "),if(it.done)"1" else "0").joinToString("~")}).apply()
}
fun deleteCustomerRelatedTasks(context: Context, customerName: String, customerPhone: String): Int {
    val prefs = context.getSharedPreferences("target_pro_tasks", Context.MODE_PRIVATE)
    val current = readTasks(context)
    val name = customerName.trim()
    val phone = normalizeDigits(customerPhone).filter { it.isDigit() }
    val kept = current.filterNot { task ->
        (name.isNotBlank() && (task.title.contains(name, true) || task.note.contains(name, true))) ||
            (phone.length >= 7 && (normalizeDigits(task.title).filter { it.isDigit() }.contains(phone) ||
                normalizeDigits(task.note).filter { it.isDigit() }.contains(phone)))
    }
    val removed = current.size - kept.size
    if (removed > 0) {
        val raw = kept.joinToString("\n") { listOf(it.id,it.title.replace("~"," ").replace("\r"," ").replace("\n"," "),it.due.replace("~"," ").replace("\r"," ").replace("\n"," "),it.note.replace("~"," ").replace("\r"," ").replace("\n"," "),if(it.done)"1" else "0").joinToString("~") }
        val saved = prefs.edit().putString("items", raw).commit()
        if (!saved || prefs.getString("items", null) != raw) return -1
        current.filterNot { it in kept }.forEach { cancelTaskReminder(context, it.id) }
    }
    return removed
}
fun searchTaskRecords(context: Context, query: String): List<List<String>> {
 val q=query.trim()
 if(q.isBlank()) return emptyList()
 return readTasks(context).filter { listOf(it.title,it.note,it.due).any { v -> v.contains(q,true) } }
  .map { listOf(it.title,it.due,it.note,if(it.done)"منتهية" else "مفتوحة") }
}

fun dashboardTaskAlerts(context: Context, daysAhead: Long = 7): List<List<String>> {
    val today = java.time.LocalDate.now()
    val end = today.plusDays(daysAhead.coerceAtLeast(0))
    return readTasks(context).filter { task ->
        if (task.done || task.due.isBlank()) false
        else runCatching { !java.time.LocalDate.parse(task.due).isAfter(end) }.getOrDefault(false)
    }.sortedBy { it.due }.map { task ->
        val due = runCatching { java.time.LocalDate.parse(task.due) }.getOrNull()
        val state = when { due == null -> "موعد غير محدد"; due.isBefore(today) -> "متأخرة"; due == today -> "اليوم"; else -> "قريبًا" }
        listOf(task.title, task.due, task.note, state)
    }
}

@Composable fun TasksScreen(initialSearch:String = "") {
 val c= LocalContext.current
 val tasks= remember { mutableStateListOf<WorkTask>().apply{addAll(readTasks(c))} }
 var notificationsEnabled by remember { mutableStateOf(Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) }
 val notificationPermissionLauncher=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
  notificationsEnabled=granted
  if(granted)tasks.filter{!it.done}.forEach{scheduleTaskReminder(c,it.id,it.title,it.due)}
 }
 LaunchedEffect(tasks.size,notificationsEnabled){
  if(notificationsEnabled)tasks.filter{!it.done}.forEach{scheduleTaskReminder(c,it.id,it.title,it.due)}
 }
 var editing by remember{mutableStateOf<WorkTask?>(null)}
 var adding by remember{mutableStateOf(false)}
 var showDone by remember{mutableStateOf(false)}
 var searchQuery by remember(initialSearch){mutableStateOf(initialSearch)};var filterExpanded by remember{mutableStateOf(false)};var statusFilter by remember{mutableStateOf("الكل")};var sortOrder by remember{mutableStateOf("الأقرب موعدًا")}
 val listState=rememberLazyListState();val scrollScope=rememberCoroutineScope()
 var pendingDelete by remember{mutableStateOf<WorkTask?>(null)}
 val shown=tasks.filter{(statusFilter=="الكل" || (statusFilter=="مفتوحة" && !it.done) || (statusFilter=="منتهية" && it.done)) && (searchQuery.isBlank() || it.title.contains(searchQuery,true) || it.note.contains(searchQuery,true))}.let{rows->when(sortOrder){"العنوان"->rows.sortedBy{it.title.lowercase()};"الأحدث"->rows.reversed();else->rows.sortedBy{it.due.ifBlank{"9999-12-31"}}}}
 Column(Modifier.fillMaxSize().padding(16.dp)) {
  Text("المهام والمتابعة",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
  Text("سجل مواعيد المتابعة والطلبات المطلوب استكمالها.")
  if(Build.VERSION.SDK_INT>=33&&!notificationsEnabled){
   OutlinedButton(onClick={notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)},modifier=Modifier.fillMaxWidth().padding(top=8.dp)){Text("تفعيل تنبيهات مواعيد المهام")}
  }
  Button(onClick={adding=true},modifier=Modifier.fillMaxWidth().padding(top=8.dp)){Text("＋ مهمة جديدة")}
  TargetProListTools(searchQuery,{searchQuery=it},"ابحث بعنوان المهمة أو الملاحظات",onFilterClick={filterExpanded=!filterExpanded},sortOptions=listOf("الأقرب موعدًا","الأحدث","العنوان"),onSortSelected={sortOrder=it},onScrollToTop={scrollScope.launch{listState.animateScrollToItem(0)}},onScrollToEnd={if(shown.isNotEmpty())scrollScope.launch{listState.animateScrollToItem(shown.lastIndex)}})
  if(filterExpanded) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)) { listOf("الكل","مفتوحة","منتهية").forEach{choice->FilterChip(selected=statusFilter==choice,onClick={statusFilter=choice;showDone=choice!="مفتوحة"},label={Text(choice)})} }
  Text("المفتوحة: ${tasks.count{!it.done}} • المنتهية: ${tasks.count{it.done}}",modifier=Modifier.padding(vertical=8.dp))
  if(shown.isEmpty()) Text("لا توجد مهام في هذا العرض.",color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(12.dp))
  LazyColumn(state=listState,verticalArrangement=Arrangement.spacedBy(8.dp)) {
   items(shown,key={it.id}) { task ->
    Card(Modifier.fillMaxWidth()) { Column(Modifier.padding(12.dp)) {
     Text(task.title,fontWeight=FontWeight.Bold)
     if(task.due.isNotBlank()) Text("موعد المتابعة: ${targetProDisplayDate(task.due)}")
     if(task.note.isNotBlank()) Text(task.note)
     Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
      TextButton(onClick={val i=tasks.indexOfFirst{it.id==task.id};if(i>=0){tasks[i]=task.copy(done=!task.done);saveTasks(c,tasks);recordAudit(c,"مهمة",task.id,if(task.done)"إعادة فتح" else "إتمام", "الحالة",if(task.done)"مكتملة" else "مفتوحة",if(task.done)"مفتوحة" else "مكتملة");if(task.done)scheduleTaskReminder(c,task.id,task.title,task.due)else cancelTaskReminder(c,task.id)}}){Text(if(task.done)"إعادة فتح" else "تمت")}
      TextButton(onClick={editing=task},enabled=!task.done){Text("تعديل")}
      TextButton(onClick={pendingDelete=task}){Text("حذف")}
     }
    }}
   }
  }
 }
 if(adding) TaskDialog(null,onClose={adding=false}) { title,due,note ->
  val newTask=WorkTask(UUID.randomUUID().toString(),title,due,note,false);tasks.add(newTask);saveTasks(c,tasks);recordAudit(c,"مهمة",newTask.id,"إضافة","العنوان","",title);scheduleTaskReminder(c,newTask.id,newTask.title,newTask.due);adding=false
  Toast.makeText(c,"تم حفظ المهمة",Toast.LENGTH_SHORT).show()
 }
 editing?.let { task ->
  TaskDialog(task,onClose={editing=null}) { title,due,note ->
   val i=tasks.indexOfFirst{it.id==task.id}
   if(i>=0){tasks[i]=task.copy(title=title,due=due,note=note);saveTasks(c,tasks);recordAudit(c,"مهمة",task.id,"تعديل","العنوان / الموعد / الملاحظات",task.title+" / "+task.due,title+" / "+due);cancelTaskReminder(c,task.id);scheduleTaskReminder(c,task.id,title,due)}
   editing=null
   Toast.makeText(c,"تم تحديث المهمة",Toast.LENGTH_SHORT).show()
  }
 }
 pendingDelete?.let { task -> AlertDialog(onDismissRequest={pendingDelete=null},title={Text("تأكيد حذف المهمة")},text={Text("هل تؤكد حذف «${task.title}»؟")},confirmButton={TextButton(onClick={tasks.removeAll{it.id==task.id};saveTasks(c,tasks);recordAudit(c,"مهمة",task.id,"حذف","العنوان",task.title,"");cancelTaskReminder(c,task.id);pendingDelete=null}){Text("تأكيد الحذف")}},dismissButton={TextButton(onClick={pendingDelete=null}){Text("إلغاء")}}) }
}
@Composable private fun TaskDialog(initial:WorkTask?,onClose:()->Unit,onSave:(String,String,String)->Unit) {
 var title by remember(initial?.id){mutableStateOf(initial?.title.orEmpty())}
 var due by remember(initial?.id){mutableStateOf(initial?.due.orEmpty())}
 var note by remember(initial?.id){mutableStateOf(initial?.note.orEmpty())}
 var error by remember(initial?.id){mutableStateOf("")}
 AlertDialog(onDismissRequest=onClose,title={Text(if(initial==null)"إضافة مهمة" else "تعديل المهمة")},text={Column(Modifier.heightIn(max=420.dp)) {
  OutlinedTextField(title,{title=it;error=""},label={Text("عنوان المهمة")},singleLine=true)
  TargetProDatePickerField(due,{due=it},"موعد المتابعة",storageFormat=java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy"),allowClear=true)
  OutlinedTextField(note,{note=it},label={Text("ملاحظات")},minLines=2)
  if(error.isNotBlank()) Text(error,color=MaterialTheme.colorScheme.error)
 }},confirmButton={TextButton(onClick={
  when {
   title.isBlank() -> error="اكتب عنوان المهمة"
   due.isNotBlank() && parseTaskDueDate(due)==null -> error="اختر موعد المتابعة من التقويم أو امسح التاريخ إذا لم يكن مطلوبًا."
   else -> onSave(title.trim(),due.trim(),note.trim())
  }
 }){Text("حفظ")}},dismissButton={TextButton(onClick=onClose){Text("إلغاء")}})
}
