package com.targetpro.app

import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.UUID

private data class Lead(val id:String,val name:String,val phone:String,val product:String,val stage:String,val note:String)
private val stages=listOf("عميل محتمل","تم التواصل","مستندات قيد التنفيذ","طلب مقدم","عميل حالي","معتذر","عميل معتذر")
private val customerStageChoices=listOf("عميل حالي","عميل معتذر")
private fun canonicalCustomerPhone(value:String):String { var d=normalizeDigits(value).filter{it.isDigit()}; if(d.startsWith("0020"))d=d.drop(4) else if(d.startsWith("20"))d=d.drop(2); if(d.startsWith("0"))d=d.drop(1); return d }
private fun displayCustomerPhone(value:String):String { val d=normalizeDigits(value).filter{it.isDigit()}; val local=canonicalCustomerPhone(d); return if(local.length==10 && local.startsWith("1")) "0"+local else d }
private fun whatsappDigits(value:String):String { val local=canonicalCustomerPhone(value); return if(local.length==10 && local.startsWith("1"))"20"+local else normalizeDigits(value).filter{it.isDigit()} }
private fun readLeads(c:Context)=c.getSharedPreferences("target_pro_crm",0).getString("leads","").orEmpty().lineSequence().mapNotNull{l->val p=l.split("~");if(p.size==6)Lead(p[0],p[1],p[2],p[3],if(p[4]=="مستندات قيد الاستكمال")"مستندات قيد التنفيذ" else p[4],p[5])else null}.toList()
private fun writeLeads(c:Context,x:List<Lead>){c.getSharedPreferences("target_pro_crm",0).edit().putString("leads",x.joinToString("\n"){listOf(it.id,it.name,it.phone,it.product,it.stage,it.note).joinToString("~"){v->v.replace("~"," ").replace("\r"," ").replace("\n"," ")}}).apply()}

private data class CustomerInteraction(val leadId:String,val customer:String,val phone:String,val date:String,val event:String,val details:String)
private fun readCustomerInteractions(c:Context,lead:Lead):List<CustomerInteraction>{
 val phone=normalizeDigits(lead.phone).filter{it.isDigit()}.takeLast(10)
 return c.getSharedPreferences("target_pro_crm",0).getString("interactions","").orEmpty().lineSequence().mapNotNull{line->
  val p=line.split("~");if(p.size<5)null else CustomerInteraction(p.getOrNull(5).orEmpty(),p[0],p[1],p[2],p[3],p[4])
 }.filter{entry->
  val entryPhone=normalizeDigits(entry.phone).filter{it.isDigit()}.takeLast(10)
  entry.leadId==lead.id || (phone.isNotBlank()&&entryPhone==phone) || entry.customer.trim().equals(lead.name.trim(),true)
 }.sortedByDescending{it.date}.toList()
}
fun recordCustomerInteraction(c:Context,name:String,phone:String,event:String,details:String){
 val prefs=c.getSharedPreferences("target_pro_crm",0)
 val safe={v:String->v.replace("~"," ").replace("\r"," ").replace("\n"," ").trim()}
 val leads=readLeads(c)
 val digits=normalizeDigits(phone).filter{it.isDigit()}.takeLast(10)
 val matched=leads.firstOrNull{lead->
  val leadDigits=normalizeDigits(lead.phone).filter{it.isDigit()}.takeLast(10)
  (digits.isNotBlank()&&leadDigits==digits)||lead.name.trim().equals(name.trim(),true)
 }
 val date=java.time.LocalDateTime.now().toString()
 val row=listOf(safe(name),safe(phone),date,safe(event),safe(details),matched?.id.orEmpty()).joinToString("~")
 val old=prefs.getString("interactions","").orEmpty()
 prefs.edit().putString("interactions",if(old.isBlank())row else old+"\n"+row).apply()
 recordAudit(c,"عميل",matched?.id ?: name,"تسجيل تعامل","$event","",details)
}

fun syncCustomerFromAchievement(c:Context,name:String,phone:String,product:String,status:String){
 val leads=readLeads(c).toMutableList()
 val digits=canonicalCustomerPhone(phone)
 val phoneMatch=if(digits.isBlank())-1 else leads.indexOfFirst{canonicalCustomerPhone(it.phone)==digits}
 val index=if(phoneMatch>=0)phoneMatch else leads.indexOfFirst{it.name.equals(name.trim(),ignoreCase=true)}
 if(status=="تم الصرف"||status=="محقق"){
  if(index>=0)leads.removeAt(index)
  writeLeads(c,leads)
  recordCustomerInteraction(c,name,phone,"تحويل العميل إلى الإنجازات",product+" • "+status)
  return
 }
 val requestedStage=if(status=="مرفوض")"عميل معتذر" else "طلب مقدم"
 if(index>=0){
  val old=leads[index]
  leads[index]=old.copy(name=name.trim().ifBlank{old.name},phone=phone.ifBlank{old.phone},product=product,stage=requestedStage)
 }else if(status!="مرفوض"){
  leads.add(Lead(UUID.randomUUID().toString(),name.trim(),phone.trim(),product,requestedStage,"تمت الإضافة تلقائيًا من شاشة الإنجازات"))
 }
 writeLeads(c,leads)
 recordCustomerInteraction(c,name,phone,"تحديث حالة العميل",product+" • "+status)
}
fun deleteCustomerCrmRecords(context: Context, customerId: String, customerName: String, customerPhone: String): Int {
 val prefs=context.getSharedPreferences("target_pro_crm",Context.MODE_PRIVATE)
 val phoneKey=normalizeDigits(customerPhone).filter{it.isDigit()}.takeLast(10)
 val oldLeads=prefs.getString("leads","").orEmpty()
 val oldInteractions=prefs.getString("interactions","").orEmpty()
 val leads=readLeads(context)
 val keptLeads=leads.filterNot { lead -> lead.id==customerId || (phoneKey.isNotBlank() && (normalizeDigits(lead.phone).filter{it.isDigit()}.takeLast(10)==phoneKey || (normalizeDigits(lead.phone).filter{it.isDigit()}.isBlank() && lead.name.trim().equals(customerName.trim(),true)))) || (phoneKey.isBlank() && lead.name.trim().equals(customerName.trim(),true)) }
 val keptInteractions=oldInteractions.lineSequence().filter { line ->
  if(line.isBlank()) false else {
   val p=line.split("~"); val rowName=p.getOrNull(0).orEmpty(); val rowPhone=normalizeDigits(p.getOrNull(1).orEmpty()).filter{it.isDigit()}.takeLast(10); val rowId=p.getOrNull(5).orEmpty()
   !(rowId==customerId || (phoneKey.isNotBlank() && (rowPhone==phoneKey || (rowPhone.isBlank() && rowName.trim().equals(customerName.trim(),true)))) || (phoneKey.isBlank() && rowName.trim().equals(customerName.trim(),true)))
  }
 }.joinToString("\n")
 val safeLeads=keptLeads.joinToString("\n"){listOf(it.id,it.name,it.phone,it.product,it.stage,it.note).joinToString("~"){v->v.replace("~"," ").replace("\r"," ").replace("\n"," ")}}
 val saved=prefs.edit().putString("leads",safeLeads).putString("interactions",keptInteractions).commit()
 if(!saved || prefs.getString("leads",null)!=safeLeads || prefs.getString("interactions",null)!=keptInteractions){ prefs.edit().putString("leads",oldLeads).putString("interactions",oldInteractions).commit(); return -1 }
 return leads.size-keptLeads.size
}
fun deleteCustomerDataEverywhere(context: Context, customerId: String, customerName: String, customerPhone: String): List<Int>? {
 val crm=context.getSharedPreferences("target_pro_crm",Context.MODE_PRIVATE)
 val installments=context.getSharedPreferences("target_pro_installments",Context.MODE_PRIVATE)
 val achievements=context.getSharedPreferences("target_pro_achievements",Context.MODE_PRIVATE)
 val tasks=context.getSharedPreferences("target_pro_tasks",Context.MODE_PRIVATE)
 val snapshots=listOf(crm to listOf("leads","interactions"),installments to listOf("entries"),achievements to listOf("records"),tasks to listOf("items")).map { (prefs,keys) -> prefs to keys.associateWith { key -> prefs.getString(key,null) } }
 val crmCount=deleteCustomerCrmRecords(context,customerId,customerName,customerPhone)
 val achievementCount=deleteCustomerAchievementRecords(context,customerName,customerPhone)
 val installmentCount=deleteCustomerInstallmentRecords(context,customerName,customerPhone)
 val taskCount=deleteCustomerRelatedTasks(context,customerName,customerPhone)
 if(listOf(crmCount,achievementCount,installmentCount,taskCount).any { it < 0 }) {
  snapshots.forEach { (prefs,values) -> val editor=prefs.edit(); values.forEach { (key,value) -> if(value==null) editor.remove(key) else editor.putString(key,value) }; editor.commit() }
  rescheduleOpenInstallmentReminders(context)
  rescheduleOpenTaskReminders(context)
  return null
 }
 return listOf(crmCount,achievementCount,installmentCount,taskCount)
}
fun searchCustomerRecords(context: Context, query: String): List<List<String>> {
 val q=query.trim()
 if(q.isBlank()) return emptyList()
 return readLeads(context).filter { lead ->
  listOf(lead.name,lead.product,lead.stage,lead.note).any { it.contains(q,true) } || phoneMatchesSearch(lead.phone,q)
 }.map { listOf(it.name,it.phone,it.product,it.stage,it.note) }
}

@Composable fun CustomersScreen(modifier: Modifier = Modifier, showExcusedOnly:Boolean = false, initialSearch:String = ""){
 val c=LocalContext.current;val data=remember{mutableStateListOf<Lead>().apply{addAll(readLeads(c))}}
 var add by remember{mutableStateOf(false)};var editingLead by remember{mutableStateOf<Lead?>(null)};var search by remember(initialSearch){mutableStateOf(initialSearch)};var filter by remember{mutableStateOf("الكل")};var menu by remember{mutableStateOf(false)};var expanded by remember{mutableStateOf("")};var pendingDeleteLead by remember{mutableStateOf<Lead?>(null)}
 var conversionLead by remember{mutableStateOf<Lead?>(null)};var conversionStage by remember{mutableStateOf("")}
 var filterExpanded by remember{mutableStateOf(false)};var sortOrder by remember{mutableStateOf("الأحدث")}
 val listState=rememberLazyListState();val scrollScope=rememberCoroutineScope()
 val shown=data.filter{(if(showExcusedOnly)it.stage in listOf("معتذر","عميل معتذر") else it.stage !in listOf("معتذر","عميل معتذر"))&&(filter=="الكل"||it.stage==filter)&&(search.isBlank()||it.name.contains(search,true)||phoneMatchesSearch(it.phone,search))}.let{rows->when(sortOrder){"الاسم"->rows.sortedBy{it.name.lowercase()};"المرحلة"->rows.sortedBy{it.stage};else->rows.reversed()}}
 Column(modifier.fillMaxSize().padding(horizontal=16.dp).padding(top=24.dp,bottom=12.dp)){
  Text(if(showExcusedOnly)"عملاء معتذرون" else "إدارة العملاء والفرص",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
  Text(if(showExcusedOnly)"قائمة العملاء الذين اعتذروا، محفوظة للرجوع إليها." else "متابعة العميل من أول فرصة وحتى تحويله إلى الإنجازات.")
  if(!showExcusedOnly)Button(onClick={add=true},Modifier.fillMaxWidth().padding(top=10.dp)){Text("＋ إضافة عميل / فرصة")}
  TargetProListTools(search,{search=it},"ابحث بالاسم أو الهاتف أو المنتج",onFilterClick={filterExpanded=!filterExpanded},sortOptions=listOf("الأحدث","الاسم","المرحلة"),onSortSelected={sortOrder=it},onScrollToTop={scrollScope.launch{listState.animateScrollToItem(0)}},onScrollToEnd={if(shown.isNotEmpty())scrollScope.launch{listState.animateScrollToItem(shown.lastIndex)}},addAction=if(showExcusedOnly)null else ({add=true}))
  if(filterExpanded) Box{OutlinedButton(onClick={menu=true}){Text("المرحلة: $filter ▾")};DropdownMenu(menu,{menu=false}){(listOf("الكل")+stages).forEach{s->DropdownMenuItem(text={Text(s)},onClick={filter=s;menu=false})}}}
  Text(if(showExcusedOnly)"عدد العملاء المعتذرين: "+shown.size else "إجمالي العملاء: "+data.count{it.stage !in listOf("معتذر","عميل معتذر")}+"   •   العملاء الحاليون: "+data.count{it.stage=="عميل حالي"},Modifier.padding(vertical=8.dp))
  LazyColumn(state=listState,verticalArrangement=Arrangement.spacedBy(8.dp)){items(shown,key={it.id}){lead->
   Card(Modifier.fillMaxWidth().clickable{expanded=if(expanded==lead.id)"" else lead.id}){Column(Modifier.padding(12.dp)){
    Text(lead.name,fontWeight=FontWeight.Bold);Text("${lead.product} • ${lead.stage}")
    if(expanded==lead.id){
     Text("الهاتف: "+displayCustomerPhone(lead.phone))
     Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
      OutlinedButton(enabled=lead.phone.isNotBlank(),onClick={runCatching{c.startActivity(Intent(Intent.ACTION_DIAL,android.net.Uri.parse("tel:"+normalizeDigits(lead.phone).filter{it.isDigit()})))}},modifier=Modifier.weight(1f)){Text("اتصال")}
      OutlinedButton(enabled=whatsappDigits(lead.phone).length>=10,onClick={runCatching{c.startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse("https://wa.me/"+whatsappDigits(lead.phone))))}},modifier=Modifier.weight(1f)){Text("واتساب")}
     }
     if(lead.note.isNotBlank())Text("ملاحظات: "+lead.note)
     val history=remember(lead.id){mutableStateListOf<CustomerInteraction>().apply{addAll(readCustomerInteractions(c,lead))}}
     Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
      Text("سجل تعاملات العميل",fontWeight=FontWeight.Bold)
      TextButton(onClick={history.clear();history.addAll(readCustomerInteractions(c,lead))}){Text("تحديث")}
     }
     if(history.isEmpty())Text("لا توجد تعاملات مسجلة بعد.",style=MaterialTheme.typography.bodySmall)
     else history.take(8).forEach{entry->
      Text("• ${targetProDisplayDate(entry.date) + entry.date.substringAfter('T', "").let { if (it.isNotBlank()) " $it" else "" }} — ${entry.event}",style=MaterialTheme.typography.bodySmall,fontWeight=FontWeight.SemiBold)
      if(entry.details.isNotBlank())Text(entry.details,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
     }

     val profileKey = "${lead.id}|${lead.phone}|${lead.name}"
     val achievementRows = remember(profileKey) { customerAchievementProfileRows(c, lead.name, lead.phone) }
     val installmentRows = remember(profileKey) { customerInstallmentProfileRows(c, lead.name, lead.phone) }
     HorizontalDivider(Modifier.padding(vertical=8.dp))
     Text("ملف العمليات والتمويل",fontWeight=FontWeight.Bold)
     if(achievementRows.isEmpty()) Text("لا توجد عمليات أو طلبات مسجلة لهذا العميل.",style=MaterialTheme.typography.bodySmall)
     else achievementRows.forEach { row ->
      Text("${row[1]} • ${row[2]} • ${row[3]} • ${targetProDisplayDate(row[4])}",style=MaterialTheme.typography.bodySmall,fontWeight=FontWeight.SemiBold)
      if(row[5].isNotBlank()) Text("رقم ربط القرض: ${row[5].take(8)}",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
     }
     Text("جداول الأقساط",fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=6.dp))
     if(installmentRows.isEmpty()) Text("لا يوجد جدول أقساط مسجل لهذا العميل.",style=MaterialTheme.typography.bodySmall)
     else installmentRows.forEach { row ->
      val linked = row[0].isNotBlank() && achievementRows.any { it[0] == row[0] }
      Text("${row[1]} • ${row[2]} قسط • المسدد ${row[3]} • المدفوع ${row[4]} ج • المتبقي ${row[5]} ج",style=MaterialTheme.typography.bodySmall,fontWeight=FontWeight.SemiBold)
      Text(if(row[6].isBlank()) "اكتمل السداد" else "القسط القادم: ${row[7]} ج • ${targetProDisplayDate(row[6])}",style=MaterialTheme.typography.bodySmall)
      Text(if(linked) "مرتبط بطلب القرض المسجل" else "جدول مستقل / سجل قديم غير مربوط بمعرّف قرض",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
     }
     var sm by remember(lead.id){mutableStateOf(false)}
     OutlinedButton(onClick={sm=true},Modifier.fillMaxWidth()){Text("تحديث مرحلة العميل")}
     DropdownMenu(sm,{sm=false}){customerStageChoices.forEach{stage->DropdownMenuItem(text={Text(stage)},onClick={
      val i=data.indexOfFirst{it.id==lead.id}
      if(stage=="عميل حالي"){conversionLead=lead;conversionStage=stage}
      else if(i>=0){data[i]=lead.copy(stage="عميل معتذر");writeLeads(c,data);recordCustomerInteraction(c,lead.name,lead.phone,"نقل إلى قائمة العملاء المعتذرين","تم نقل العميل إلى قائمة المعتذرين")}
      sm=false
     })}}
     TextButton(onClick={editingLead=lead}){Text("تعديل البيانات")}
     TextButton(onClick={pendingDeleteLead=lead}){Text("حذف العميل")}
    }else Text("اضغط لعرض التفاصيل",style=MaterialTheme.typography.labelSmall)
   }}
  }}
 }
 if(add) LeadDialog(null,{add=false}){n,p,pr,no->data.add(Lead(UUID.randomUUID().toString(),n,p,pr,stages[0],no));writeLeads(c,data);recordCustomerInteraction(c,n,p,"إضافة عميل محتمل","تم إنشاء سجل العميل.");add=false;Toast.makeText(c,"تم حفظ العميل",Toast.LENGTH_SHORT).show()}
 editingLead?.let{lead->LeadDialog(lead,{editingLead=null}){n,p,pr,no->val i=data.indexOfFirst{it.id==lead.id};if(i>=0){data[i]=lead.copy(name=n,phone=p,product=pr,note=no);writeLeads(c,data);recordCustomerInteraction(c,n,p,"تعديل بيانات العميل","تم تحديث بيانات العميل أو المنتج أو الملاحظات.")};editingLead=null;Toast.makeText(c,"تم تحديث بيانات العميل",Toast.LENGTH_SHORT).show()}}
 conversionLead?.let{lead->
  LeadConversionDialog(lead,conversionStage,{conversionLead=null}){product,phone,amount,date,duration,cycle,installment,annualRate,employee,branch->
   val loan=product in listOf("القروض الزراعية","القروض متناهية الصغر","القروض المضمنة","القروض غير المضمنة")
   val card=product=="بطاقات الائتمان"
   val status=if(conversionStage=="عميل حالي"&&!loan&&!card)"محقق" else "قيد الإجراء"
   val ok=addAchievementFromCustomer(c,product,lead.name,phone,amount,status,date,duration,cycle,installment,employee,branch,annualRate)
   if(ok){
    recordCustomerInteraction(c,lead.name,phone,"تسجيل عملية من العميل","$product • القيمة/العدد: ${englishNumber(amount)} • تاريخ العملية: $date • المرحلة: $conversionStage")
    val index=data.indexOfFirst{it.id==lead.id}
    if(index>=0){data.removeAll{it.id==lead.id || (lead.phone.isNotBlank() && normalizeDigits(it.phone).filter{ch->ch.isDigit()}.takeLast(10)==normalizeDigits(lead.phone).filter{ch->ch.isDigit()}.takeLast(10)) || (lead.phone.isBlank() && it.name.equals(lead.name,true))};writeLeads(c,data)}
    Toast.makeText(c,if(loan||card)"تم تسجيل الطلب في الإنجازات، وسيصبح العميل حاليًا بعد تأكيد الصرف/الإصدار." else if(status=="محقق")"تم تسجيل الإنجاز وتحويل العميل إلى عميل حالي." else "تم تسجيل العملية كقيد الإجراء في الإنجازات.",Toast.LENGTH_LONG).show()
    conversionLead=null
   }else Toast.makeText(c,"توجد عملية مسجلة بالفعل لهذا العميل والمنتج؛ لم يتم إنشاء إنجاز مكرر.",Toast.LENGTH_LONG).show()
  }
 }
 pendingDeleteLead?.let { lead ->
  AlertDialog(
   onDismissRequest={pendingDeleteLead=null},
   title={Text("تأكيد حذف العميل نهائيًا")},
   text={Text("سيتم حذف ${lead.name} من سجل العملاء والإنجازات وطلبات التمويل وجداول الأقساط وسجلات السداد وسجل التعاملات، وكذلك المهام التي تحمل اسم العميل أو رقم هاتفه. سيظل سجل التغييرات محتفظًا بأثر الحذف. هل تؤكد؟")},
   confirmButton={
    TextButton(onClick={
     val counts=deleteCustomerDataEverywhere(c,lead.id,lead.name,lead.phone)
     if(counts==null){
      Toast.makeText(c,"تعذر إتمام الحذف بالكامل؛ تمت استعادة البيانات المحفوظة. حاول مرة أخرى.",Toast.LENGTH_LONG).show()
     }else{
      recordAudit(c,"عميل",lead.id,"حذف شامل","الاسم / الهاتف / المنتج",lead.name+" / "+lead.phone+" / "+lead.product,"حذف من جميع الأقسام")
      data.removeAll { it.id==lead.id || (lead.phone.isNotBlank() && (normalizeDigits(it.phone).filter{ch->ch.isDigit()}.takeLast(10)==normalizeDigits(lead.phone).filter{ch->ch.isDigit()}.takeLast(10) || (normalizeDigits(it.phone).filter{ch->ch.isDigit()}.isBlank() && it.name.equals(lead.name,true)))) || (lead.phone.isBlank() && it.name.equals(lead.name,true)) }
      Toast.makeText(c,"تم حذف العميل وبياناته المرتبطة: ${counts[1]} إنجاز، ${counts[2]} قسط، ${counts[3]} مهمة.",Toast.LENGTH_LONG).show()
      pendingDeleteLead=null
     }
    }){Text("تأكيد الحذف الشامل")}
   },
   dismissButton={TextButton(onClick={pendingDeleteLead=null}){Text("إلغاء")}}
  )
 }
}
@Composable private fun LeadDialog(initial:Lead?,close:()->Unit,save:(String,String,String,String)->Unit){
 var n by rememberSaveable(initial?.id){mutableStateOf(initial?.name.orEmpty())};var p by rememberSaveable(initial?.id){mutableStateOf(initial?.phone.orEmpty())};var pr by rememberSaveable(initial?.id){mutableStateOf(initial?.product ?: "القروض الزراعية")};var no by rememberSaveable(initial?.id){mutableStateOf(initial?.note.orEmpty())};var menu by remember{mutableStateOf(false)};var err by remember{mutableStateOf("")}
 val context=LocalContext.current
 val contactPicker=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){result->
  if(result.resultCode==android.app.Activity.RESULT_OK){
   val uri=result.data?.data
   if(uri!=null) try {
    context.contentResolver.query(uri,arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER),null,null,null)?.use{cursor->
     if(cursor.moveToFirst()){
      val ni=cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
      val pi=cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
      if(ni>=0)n=cursor.getString(ni).orEmpty()
      if(pi>=0)p=normalizeDigits(cursor.getString(pi).orEmpty())
      err=""
     } else err="جهة الاتصال لا تحتوي على رقم هاتف."
    } ?: run { err="تعذر قراءة رقم جهة الاتصال." }
   } catch(_:Exception){err="تعذر قراءة جهة الاتصال. أدخل الرقم يدويًا."}
  }
 }
 val customProducts=context.getSharedPreferences("target_pro_targets",Context.MODE_PRIVATE).getString("custom_products","").orEmpty().split("\n","\\n").filter{it.isNotBlank()}
 val products=(listOf("القروض الزراعية","القروض متناهية الصغر","القروض المضمنة","القروض غير المضمنة","الودائع والشهادات","بطاقات الائتمان","العملاء الجدد")+customProducts+pr).distinct()
 AlertDialog(onDismissRequest=close,title={Text(if(initial==null)"إضافة عميل محتمل" else "تعديل بيانات العميل")},text={Column(Modifier.heightIn(max=450.dp).verticalScroll(rememberScrollState()).imePadding()){
  OutlinedTextField(n,{n=it;err=""},label={Text("اسم العميل")})
  OutlinedTextField(p,{p=normalizeDigits(it)},label={Text("رقم الهاتف")},keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.Phone))
  TextButton(onClick={contactPicker.launch(Intent(Intent.ACTION_PICK,ContactsContract.CommonDataKinds.Phone.CONTENT_URI))},modifier=Modifier.fillMaxWidth()){Text("اختيار الاسم ورقم الهاتف من جهات الاتصال")}
  Box{OutlinedButton(onClick={menu=true}){Text("المنتج: $pr")};DropdownMenu(menu,{menu=false}){products.forEach{x->DropdownMenuItem(text={Text(x)},onClick={pr=x;menu=false})}}}
  OutlinedTextField(no,{no=it},label={Text("ملاحظات / الخطوة القادمة")},minLines=2);if(err.isNotBlank())Text(err,color=MaterialTheme.colorScheme.error)
 }},confirmButton={TextButton(onClick={if(n.isBlank())err="اكتب اسم العميل." else save(n.trim(),p.trim(),pr,no.trim())}){Text("حفظ")}},dismissButton={TextButton(onClick=close){Text("إلغاء")}})
}

@Composable private fun LeadConversionDialog(lead:Lead,stage:String,close:()->Unit,save:(String,String,Double,String,Int,String,Double,Double,String,String)->Unit){
 val context=LocalContext.current
 val prefs=remember{context.getSharedPreferences("target_pro_targets",Context.MODE_PRIVATE)}
 val custom=(prefs.getString("custom_products","").orEmpty().split("\n","\\n").filter{it.isNotBlank()})
 val products=(listOf("القروض الزراعية","القروض متناهية الصغر","القروض المضمنة","القروض غير المضمنة","الودائع والشهادات","بطاقات الائتمان","العملاء الجدد")+custom).distinct()
 var product by rememberSaveable(lead.id){mutableStateOf(lead.product)}
 var phone by rememberSaveable(lead.id){mutableStateOf(lead.phone)}
 val employee = ""
 val branch = ""
 var amountText by rememberSaveable(lead.id){mutableStateOf("")}
 var date by rememberSaveable(lead.id){mutableStateOf(java.time.LocalDate.now().toString())}
 var duration by rememberSaveable(lead.id){mutableStateOf("12")}
 var annualRateText by rememberSaveable(lead.id){mutableStateOf("0")}
 var showScheduleQuestion by remember{mutableStateOf(false)}
 var showScheduleTable by remember{mutableStateOf(false)}
 var productMenu by remember{mutableStateOf(false)}
 var error by remember{mutableStateOf("")}
 var confirm by remember{mutableStateOf(false)}
 val contactPicker=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){result->
  if(result.resultCode==android.app.Activity.RESULT_OK){
   val uri=result.data?.data
   if(uri!=null)try{
    context.contentResolver.query(uri,arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER),null,null,null)?.use{cursor->
     if(cursor.moveToFirst()){phone=normalizeDigits(cursor.getString(1).orEmpty());error=""}
    }
   }catch(_:Exception){error="تعذر قراءة رقم جهة الاتصال. أدخل الرقم يدويًا."}
  }
 }
 val loans=listOf("القروض الزراعية","القروض متناهية الصغر","القروض المضمنة","القروض غير المضمنة")
 val isLoan=product in loans
 val isCount=product=="العملاء الجدد"||product=="بطاقات الائتمان"
 val loanPrincipal=parseLocalizedDouble(amountText)?:0.0
 val loanMonths=parseLocalizedInt(duration)?:0
 val annualRateValue=parseLocalizedDouble(annualRateText)?:-1.0
 val monthlyRate=annualRateValue/1200.0
 val calculatedInstallment=if(isLoan&&loanPrincipal>0&&loanMonths>0&&annualRateValue in 0.0..100.0){if(monthlyRate==0.0)loanPrincipal/loanMonths else loanPrincipal*monthlyRate/(1.0-Math.pow(1.0+monthlyRate,-loanMonths.toDouble()))}else 0.0
 var previewBalance=loanPrincipal
 val previewSchedule=(0 until loanMonths.coerceIn(0,600)).map{index->val interest=previewBalance*monthlyRate;val principalPart=if(index==loanMonths-1)previewBalance else (calculatedInstallment-interest).coerceAtMost(previewBalance);previewBalance=(previewBalance-principalPart).coerceAtLeast(0.0);Triple(principalPart,interest,previewBalance)}
 val previewInterest=previewSchedule.sumOf{it.second}
 AlertDialog(onDismissRequest=close,title={Text("استكمال بيانات الإنجاز — ${lead.name}")},text={Column(Modifier.heightIn(max=520.dp).verticalScroll(rememberScrollState()).imePadding()){
  Text("لن يتم تحويل المرحلة أو تسجيل الإنجاز قبل استكمال البيانات الإلزامية.")
  Box{OutlinedButton(onClick={productMenu=true},modifier=Modifier.fillMaxWidth()){Text("المنتج: $product")};DropdownMenu(productMenu,{productMenu=false}){products.forEach{p->DropdownMenuItem(text={Text(p)},onClick={product=p;productMenu=false;amountText="";})}}}
  OutlinedTextField(phone,{phone=normalizeDigits(it);error=""},label={Text("رقم هاتف العميل (إجباري)")},singleLine=true,modifier=Modifier.fillMaxWidth())
  TextButton(onClick={contactPicker.launch(Intent(Intent.ACTION_PICK,ContactsContract.CommonDataKinds.Phone.CONTENT_URI))},modifier=Modifier.fillMaxWidth()){Text("اختيار رقم الهاتف من جهات الاتصال")}

  OutlinedTextField(amountText,{amountText=normalizeDigits(it);error=""},label={Text(if(isCount)"عدد الحسابات / البطاقات" else "قيمة المحقق بالجنيه")},singleLine=true,modifier=Modifier.fillMaxWidth())
  TargetProDatePickerField(date,{date=it;error=""},"تاريخ العملية")
  if(isLoan){
   OutlinedTextField(duration,{duration=normalizeDigits(it).filter{ch->ch.isDigit()};error=""},label={Text("مدة القرض بالشهور")},singleLine=true,modifier=Modifier.fillMaxWidth())
   OutlinedTextField(annualRateText,{annualRateText=normalizeDigits(it);error=""},label={Text("معدل الفائدة السنوي المتناقص (%)")},singleLine=true,modifier=Modifier.fillMaxWidth())
   Text("القسط الشهري الثابت المحسوب: ${englishNumber(calculatedInstallment)} جنيه",fontWeight=FontWeight.Bold,color=MaterialTheme.colorScheme.primary,modifier=Modifier.fillMaxWidth().clickable{showScheduleQuestion=true}.padding(vertical=8.dp))
   Text("اضغط على مبلغ القسط لعرض جدول الأقساط التقديري بالتواريخ وأصل القرض والفائدة والرصيد المتبقي.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
  }
  if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
 }},confirmButton={TextButton(onClick={
  val a=parseLocalizedDouble(amountText);val d=parseLocalizedInt(duration)
  val digits=phone.filter{it.isDigit()}
  when{
   phone.isBlank()||digits.length !in 10..15->error="أدخل رقم هاتف صحيحًا للعميل."
   a==null||a<=0->error="أدخل قيمة محقق صحيحة أكبر من صفر."
   isCount&&a%1.0!=0.0->error="العدد يجب أن يكون صحيحًا بدون كسور."
   runCatching{java.time.LocalDate.parse(date)}.isFailure->error="اختر تاريخ العملية من التقويم."
   isLoan&&(d==null||d !in 1..600)->error="أدخل مدة قرض صحيحة من شهر إلى 600 شهر."
   isLoan&&(annualRateValue !in 0.0..100.0)->error="أدخل معدل فائدة سنوي صحيحًا من 0 إلى 100%."
   isLoan&&calculatedInstallment<=0.0->error="تعذر حساب القسط؛ راجع مبلغ القرض والفائدة والمدة."
   else->confirm=true
  }
 }){Text("مراجعة وتأكيد البيانات")}},dismissButton={TextButton(onClick=close){Text("إلغاء")}})
 if(confirm){
  val confirmedAmount=parseLocalizedDouble(amountText)?:0.0
  val confirmedDuration=parseLocalizedInt(duration)?:0
  AlertDialog(onDismissRequest={confirm=false},title={Text("تأكيد تحويل العميل وتسجيل الإنجاز")},text={Column{
   Text("العميل: ${lead.name}")
   Text("المرحلة المطلوبة: $stage")
   Text("المنتج: $product")
   Text("المحقق: ${englishNumber(confirmedAmount)} ${if(isCount)"عدد" else "جنيه"}")
   Text("الهاتف: $phone")
   Text("تاريخ العملية: ${targetProDisplayDate(date)}")
   if(isLoan){Text("مدة القرض: $confirmedDuration شهر");Text("الفائدة السنوية المتناقصة: ${englishNumber(annualRateValue)}%");Text("القسط الشهري الثابت: ${englishNumber(calculatedInstallment)} جنيه")}
   Text("هل تؤكد تسجيل العملية في شاشة الإنجازات؟",modifier=Modifier.padding(top=8.dp))
  }},confirmButton={TextButton(onClick={confirm=false;save(product,phone.trim(),confirmedAmount,date.trim(),if(isLoan)confirmedDuration else 0,if(isLoan)"شهري" else "",if(isLoan)calculatedInstallment else 0.0,if(isLoan)annualRateValue else -1.0,employee,branch)}){Text("تأكيد التسجيل")}},dismissButton={TextButton(onClick={confirm=false}){Text("رجوع للتعديل")}})
 }

 if(showScheduleQuestion)AlertDialog(onDismissRequest={showScheduleQuestion=false},title={Text("عرض جدول الأقساط؟")},text={Text("هل تريد عرض جدول السداد التقديري بالتواريخ مع أصل القرض والفائدة المتناقصة والرصيد المتبقي؟")},confirmButton={TextButton(onClick={showScheduleQuestion=false;showScheduleTable=true}){Text("عرض الجدول")}},dismissButton={TextButton(onClick={showScheduleQuestion=false}){Text("لاحقًا")}})
 if(showScheduleTable)AlertDialog(onDismissRequest={showScheduleTable=false},title={Text("جدول السداد التقديري")},text={Column(Modifier.heightIn(max=500.dp).verticalScroll(rememberScrollState())){
  val firstDue=runCatching{java.time.LocalDate.parse(date).plusMonths(1)}.getOrDefault(java.time.LocalDate.now().plusMonths(1))
  Text("القرض: ${englishNumber(loanPrincipal)} جنيه • الفائدة: ${englishNumber(annualRateValue)}%")
  Text("القسط الشهري: ${englishNumber(calculatedInstallment)} جنيه",fontWeight=FontWeight.Bold)
  previewSchedule.forEachIndexed{index,row->
   Text("القسط ${index+1} — ${targetProDisplayDate(firstDue.plusMonths(index.toLong()).toString())}",fontWeight=FontWeight.SemiBold)
   Text("أصل: ${englishNumber(row.first)} ج • فائدة: ${englishNumber(row.second)} ج")
   Text("القسط: ${englishNumber(row.first+row.second)} ج • الرصيد المتبقي: ${englishNumber(row.third)} ج")
   HorizontalDivider()
  }
  Text("إجمالي الفائدة: ${englishNumber(previewInterest)} جنيه • إجمالي السداد: ${englishNumber(loanPrincipal+previewInterest)} جنيه",fontWeight=FontWeight.Bold)
 }},confirmButton={TextButton(onClick={showScheduleTable=false}){Text("إغلاق")}})
}
private data class Staff(val id:String,val name:String,val branch:String,val title:String,val target:String,val done:String)
private fun readStaff(c:Context)=c.getSharedPreferences("target_pro_team",0).getString("staff","").orEmpty().lineSequence().mapNotNull{l->val p=l.split("~");if(p.size==6)Staff(p[0],p[1],p[2],p[3],p[4],p[5])else null}.toList()
fun teamStaffNames(c:Context):List<String> = readStaff(c).map{it.name}.filter{it.isNotBlank()}.distinct()
fun teamBranchNames(c:Context):List<String> = readStaff(c).map{it.branch}.filter{it.isNotBlank()}.distinct()
fun teamBranchForStaff(c:Context,name:String):String = readStaff(c).firstOrNull{it.name==name}?.branch.orEmpty()
private fun writeStaff(c:Context,x:List<Staff>){c.getSharedPreferences("target_pro_team",0).edit().putString("staff",x.joinToString("\n"){listOf(it.id,it.name,it.branch,it.title,it.target,it.done).joinToString("~"){v->v.replace("~"," ").replace("\r"," ").replace("\n"," ")}}).apply()}
@Composable fun TeamScreen(){
 val c=LocalContext.current;val data=remember{mutableStateListOf<Staff>().apply{addAll(readStaff(c))}};var add by remember{mutableStateOf(false)};var editingStaff by remember{mutableStateOf<Staff?>(null)};var searchStaff by remember{mutableStateOf("")};var branch by remember{mutableStateOf("كل الفروع")};var menu by remember{mutableStateOf(false)};var pendingDeleteStaff by remember{mutableStateOf<Staff?>(null)}
 val branches=listOf("كل الفروع")+data.map{it.branch}.distinct();val shown=data.filter{(branch=="كل الفروع"||it.branch==branch)&&(searchStaff.isBlank()||it.name.contains(searchStaff,true)||it.title.contains(searchStaff,true))}
 Column(Modifier.fillMaxSize().padding(16.dp)){
  Text("إدارة الفريق والفروع",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
  Text("سجل الموظفين والفروع وقارن المستهدف بالمحقق.")
  Button(onClick={add=true},Modifier.fillMaxWidth().padding(top=10.dp)){Text("＋ إضافة موظف")}
  OutlinedTextField(searchStaff,{searchStaff=it},label={Text("بحث بالاسم أو الوظيفة")},modifier=Modifier.fillMaxWidth(),singleLine=true)
  Box{OutlinedButton(onClick={menu=true}){Text("الفرع: $branch")};DropdownMenu(menu,{menu=false}){branches.forEach{b->DropdownMenuItem(text={Text(b)},onClick={branch=b;menu=false})}}}
  Text("الموظفون: ${data.size}  •  الفروع: ${(branches.size-1)}",Modifier.padding(vertical=8.dp))
  LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)){items(shown,key={it.id}){s->
   var open by remember(s.id){mutableStateOf(false)}
   Card(Modifier.fillMaxWidth().clickable{open=!open}){Column(Modifier.padding(12.dp)){
    Text(s.name,fontWeight=FontWeight.Bold);Text("الفرع: ${s.branch} • ${s.title}")
    if(open){val t=s.target.toDoubleOrNull()?:0.0;val a=s.done.toDoubleOrNull()?:0.0
     val attributed=achievedByProductForStaff(c,s.name,s.branch)
     Text("المستهدف: ${englishNumber(t)} جنيه");Text("المحقق المدخل يدويًا: ${englishNumber(a)} جنيه");Text("نسبة الإنجاز اليدوية: ${if(t>0)String.format(java.util.Locale.US,"%.1f",a*100/t) else "0.0"}%")
     Text("الإنجازات المسجلة باسم الموظف:",fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(top=8.dp))
     if(attributed.isEmpty())Text("لا توجد إنجازات مرتبطة بهذا الموظف حتى الآن.",style=MaterialTheme.typography.bodySmall)
     else attributed.toSortedMap().forEach{(product,value)->Text("$product: ${englishNumber(value)} ${if(product=="بطاقات الائتمان"||product=="العملاء الجدد")"عدد" else "جنيه"}",style=MaterialTheme.typography.bodySmall)}
     TextButton(onClick={editingStaff=s}){Text("تعديل البيانات")}
     TextButton(onClick={pendingDeleteStaff=s}){Text("حذف الموظف")}
    }
   }}
  }}
 }
 if(add) StaffDialog(null,{add=false}){n,b,t,tar,done->val created=Staff(UUID.randomUUID().toString(),n,b,t,tar,done);data.add(created);writeStaff(c,data);recordAudit(c,"موظف",created.id,"إضافة","الاسم / الفرع / الوظيفة","",n+" / "+b+" / "+t,n,b);add=false;Toast.makeText(c,"تم حفظ الموظف",Toast.LENGTH_SHORT).show()}
 editingStaff?.let{staff->StaffDialog(staff,{editingStaff=null}){n,b,t,tar,done->val i=data.indexOfFirst{it.id==staff.id};if(i>=0){data[i]=staff.copy(name=n,branch=b,title=t,target=tar,done=done);writeStaff(c,data);recordAudit(c,"موظف",staff.id,"تعديل","الاسم / الفرع / الوظيفة / المستهدف / المحقق",staff.name+" / "+staff.branch+" / "+staff.title+" / "+staff.target+" / "+staff.done,n+" / "+b+" / "+t+" / "+tar+" / "+done,n,b)};editingStaff=null;Toast.makeText(c,"تم تحديث بيانات الموظف",Toast.LENGTH_SHORT).show()}}
 pendingDeleteStaff?.let { staff -> AlertDialog(onDismissRequest={pendingDeleteStaff=null},title={Text("تأكيد حذف الموظف")},text={Text("هل تؤكد حذف ${staff.name}؟")},confirmButton={TextButton(onClick={data.removeAll{it.id==staff.id};writeStaff(c,data);recordAudit(c,"موظف",staff.id,"حذف","الاسم / الفرع",staff.name, "",staff.name,staff.branch);pendingDeleteStaff=null}){Text("تأكيد الحذف")}},dismissButton={TextButton(onClick={pendingDeleteStaff=null}){Text("إلغاء")}}) }
}
@Composable private fun StaffDialog(initial:Staff?,close:()->Unit,save:(String,String,String,String,String)->Unit){
 var n by remember(initial?.id){mutableStateOf(initial?.name.orEmpty())};var b by remember(initial?.id){mutableStateOf(initial?.branch.orEmpty())};var t by remember(initial?.id){mutableStateOf(initial?.title ?: "موظف")};var tar by remember(initial?.id){mutableStateOf(initial?.target.orEmpty())};var done by remember(initial?.id){mutableStateOf(initial?.done.orEmpty())};var err by remember{mutableStateOf("")}
 AlertDialog(onDismissRequest=close,title={Text(if(initial==null)"إضافة موظف" else "تعديل بيانات الموظف")},text={Column(Modifier.heightIn(max=450.dp).verticalScroll(rememberScrollState()).imePadding()){
  OutlinedTextField(n,{n=it},label={Text("اسم الموظف")});OutlinedTextField(b,{b=it},label={Text("الفرع")});OutlinedTextField(t,{t=it},label={Text("الوظيفة / الدور")})
  OutlinedTextField(tar,{tar=normalizeDigits(it)},label={Text("المستهدف بالجنيه")});OutlinedTextField(done,{done=normalizeDigits(it)},label={Text("المحقق بالجنيه")});if(err.isNotBlank())Text(err,color=MaterialTheme.colorScheme.error)
 }},confirmButton={TextButton(onClick={val x=tar.toDoubleOrNull()?:0.0;val y=done.toDoubleOrNull()?:0.0;if(n.isBlank()||b.isBlank())err="أدخل اسم الموظف والفرع." else if(x<0||y<0)err="المبالغ غير صحيحة." else save(n.trim(),b.trim(),t.trim(),x.toString(),y.toString())}){Text("حفظ")}},dismissButton={TextButton(onClick=close){Text("إلغاء")}})
}
