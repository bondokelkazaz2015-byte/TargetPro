package com.targetpro.app

import android.content.Context
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import kotlinx.coroutines.launch
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private val reportProducts=listOf("العملاء الجدد","القروض الزراعية","القروض متناهية الصغر","القروض المضمنة","القروض غير المضمنة","الودائع والشهادات","بطاقات الائتمان")
private val incentiveGroups=listOf("المبيعات","الودائع","بطاقات الائتمان")
private fun reportRows(c:Context):List<List<String>>{
 val p=c.getSharedPreferences("target_pro_targets",Context.MODE_PRIVATE)
 val products=(reportProducts+p.getString("custom_products","").orEmpty().split("\n", "\\n")+p.getString("archived_custom_products","").orEmpty().split("\n", "\\n")).filter{it.isNotBlank()}.distinct()
 return products.map{product->
  val key="product_$product:"
  val amount=parseLocalizedDouble(p.getString(key+"amount","").orEmpty())?:0.0
  val mode=p.getString(key+"mode","الربع الأول")?:"الربع الأول"
  val q1=parseLocalizedDouble(p.getString(key+"q1","25").orEmpty())?:25.0
  val bp=parseLocalizedDouble(p.getString(key+"basePercent","").orEmpty())?:0.0
  val annual=if(mode=="الشهر الأول"&&bp>0)amount*100/bp else if(q1>0)amount*100/q1 else 0.0
  val target=if(product=="العملاء الجدد"||product=="بطاقات الائتمان")kotlin.math.round(annual) else annual
  val achieved=achievedAmountForProduct(c,product)
  listOf(product,target.toString(),achieved.toString(),(target-achieved).coerceAtLeast(0.0).toString(),if(target>0)String.format(java.util.Locale.US,"%.1f",achieved*100/target) else "0")
 }
}
private fun periodReportRows(c:Context):List<List<String>>{
 val prefs=c.getSharedPreferences("target_pro_targets",Context.MODE_PRIVATE)
 val products=(reportProducts+prefs.getString("custom_products","").orEmpty().split("\n", "\\n")+prefs.getString("archived_custom_products","").orEmpty().split("\n", "\\n")).filter{it.isNotBlank()}.distinct()
 val year=LocalDate.now().year
 val records=achievementAttributionRows(c).mapNotNull{row->
  try{val date=LocalDate.parse(row[4]);if(date.year==year)Triple(row[2],date.monthValue,row[3].toDoubleOrNull()?:0.0)else null}catch(_:Exception){null}
 }
 val output=mutableListOf<List<String>>()
 products.forEach{product->
  val key="product_$product:"
  val amount=parseLocalizedDouble(prefs.getString(key+"amount","").orEmpty())?:0.0
  val mode=prefs.getString(key+"mode","الربع الأول").orEmpty()
  val basePercent=parseLocalizedDouble(prefs.getString(key+"basePercent","").orEmpty())?:0.0
  val percentages=(1..4).map{parseLocalizedDouble(prefs.getString(key+"q$it","25").orEmpty())?:25.0}
  val annual=if(mode=="الشهر الأول"&&basePercent>0)amount*100.0/basePercent else if(percentages[0]>0)amount*100.0/percentages[0] else 0.0
  val countBased=product=="العملاء الجدد"||product=="بطاقات الائتمان"
  val annualValue=if(countBased)kotlin.math.round(annual)else annual
  val rawQuarters=percentages.map{annualValue*it/100.0}
  val quarters=if(countBased)listOf(kotlin.math.round(rawQuarters[0]),kotlin.math.round(rawQuarters[1]),kotlin.math.round(rawQuarters[2]),annualValue-kotlin.math.round(rawQuarters[0])-kotlin.math.round(rawQuarters[1])-kotlin.math.round(rawQuarters[2]))else rawQuarters
  val stored=(1..12).map{prefs.getString(key+"m$it","").orEmpty()}
  val monthTargets=if(stored.all{it.isNotBlank()})stored.map{parseLocalizedDouble(it)?:0.0}else{
   buildList{
    val first=if(mode=="الشهر الأول"){
     if(countBased){val n=quarters[0].toInt();val base=amount.toInt();val left=(n-base).coerceAtLeast(0);listOf(base,left/2,left-left/2).map{it.toDouble()}}
     else listOf(amount,(quarters[0]-amount)/2.0,(quarters[0]-amount)/2.0)
    }else if(countBased){val n=quarters[0].toInt();listOf(n/3,n/3,n-(n/3)*2).map{it.toDouble()}}else List(3){quarters[0]/3.0}
    addAll(first)
    for(q in 1..3){val v=quarters[q];if(countBased){val n=v.toInt();addAll(listOf(n/3,n/3,n-(n/3)*2).map{it.toDouble()})}else addAll(List(3){v/3.0})}
   }
  }
  for(q in 0..3){
   val target=monthTargets.drop(q*3).take(3).sum()
   val actual=records.filter{it.first==product&&it.second in (q*3+1)..(q*3+3)}.sumOf{it.third}
   output.add(listOf(product,"الربع ${q+1}",target.toString(),actual.toString(),(target-actual).coerceAtLeast(0.0).toString()))
  }
  for(month in 1..12){
   val target=monthTargets[month-1]
   val actual=records.filter{it.first==product&&it.second==month}.sumOf{it.third}
   output.add(listOf(product,"الشهر $month",target.toString(),actual.toString(),(target-actual).coerceAtLeast(0.0).toString()))
  }
 }
 return output
}
private fun reportDisplayRows(rows: List<List<String>>): List<List<String>> = rows.map { row -> if (row.size > 3) row.toMutableList().also { it[3] = targetProDisplayDate(row[3]) } else row }
private fun reportSummaryRows(rows: List<List<String>>): List<List<String>> {
 val grouped = rows.groupBy { it[0] }.toSortedMap()
 val result = mutableListOf(listOf("المنتج", "إجمالي المحقق (جنيه/عدد حسب المنتج)", "عدد العمليات"))
 grouped.forEach { (product, items) ->
  result.add(listOf(product, items.sumOf { it[2].toDoubleOrNull() ?: 0.0 }.toString(), items.size.toString()))
 }
 result.add(listOf("إجمالي العمليات", "—", rows.size.toString()))
 return result
}
private fun csvText(c:Context, selectedRows: List<List<String>>):String {
 val summary = reportSummaryRows(selectedRows)
 val details = listOf(listOf("المنتج","العميل","المبلغ بالجنيه","تاريخ الصرف","الموظف","الفرع")) + reportDisplayRows(selectedRows)
 return (listOf(listOf("ملخص التقرير")) + summary + listOf(emptyList()) + listOf(listOf("تفاصيل العمليات")) + details).joinToString("\n") { row ->
  row.joinToString(",") { v -> "\"" + v.replace("\"","\"\"") + "\"" }
 }
}
private fun xmlEscape(value: String): String = value
 .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
 .replace("\"", "&quot;").replace("'", "&apos;")

private fun excelColumn(index: Int): String {
 var n = index + 1
 var result = ""
 while (n > 0) {
  val remainder = (n - 1) % 26
  result = ('A'.code + remainder).toChar() + result
  n = (n - 1) / 26
 }
 return result
}

private fun worksheetXml(rows: List<List<String>>): String {
 val body = rows.mapIndexed { rowIndex, row ->
  val cells = row.mapIndexed { columnIndex, value ->
   val ref = "${excelColumn(columnIndex)}${rowIndex + 1}"
   val number = value.toDoubleOrNull()
   if (number != null && number.isFinite()) {
    "<c r=\"$ref\"><v>$number</v></c>"
   } else {
    "<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${xmlEscape(value)}</t></is></c>"
   }
  }.joinToString("")
  "<row r=\"${rowIndex + 1}\">$cells</row>"
 }.joinToString("")
 return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>$body</sheetData></worksheet>"""
}

private fun writeXlsx(c: Context, uri: Uri, selectedRows: List<List<String>>) {
 val summary = reportSummaryRows(selectedRows)
 val details = listOf(listOf("المنتج","العميل","المبلغ بالجنيه","تاريخ الصرف","الموظف","الفرع")) + selectedRows
 val periods = listOf(listOf("المنتج","الفترة","المستهدف","المحقق","المتبقي")) + periodReportRows(c)
 val entries = linkedMapOf(
  "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
<Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
<Override PartName="/xl/worksheets/sheet3.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
</Types>""",
  "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>""",
  "xl/workbook.xml" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
<sheets><sheet name="ملخص التقرير" sheetId="1" r:id="rId1"/><sheet name="تفاصيل العمليات" sheetId="2" r:id="rId2"/><sheet name="الأرباع والشهور" sheetId="3" r:id="rId3"/></sheets></workbook>""",
  "xl/_rels/workbook.xml.rels" to """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet3.xml"/>
</Relationships>""",
  "xl/worksheets/sheet1.xml" to worksheetXml(summary),
  "xl/worksheets/sheet2.xml" to worksheetXml(details),
  "xl/worksheets/sheet3.xml" to worksheetXml(periods)
 )
 c.contentResolver.openOutputStream(uri)?.use { output ->
  ZipOutputStream(output).use { zip ->
   entries.forEach { (name, content) ->
    zip.putNextEntry(ZipEntry(name))
    zip.write(content.toByteArray(Charsets.UTF_8))
    zip.closeEntry()
   }
  }
 } ?: throw IllegalStateException("تعذر فتح ملف التصدير")
}

private fun writePdf(c:Context,uri:Uri, selectedRows: List<List<String>>) {
 val doc=PdfDocument()
 try {
  val summary=reportSummaryRows(selectedRows)
  val details=listOf(listOf("المنتج","العميل","المبلغ بالجنيه","تاريخ الصرف","الموظف","الفرع"))+reportDisplayRows(selectedRows)
  val paint=android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply{textSize=13f}
  var pageNumber=0
  var page:PdfDocument.Page?=null
  var y=0f
  fun finishPage(){page?.let{doc.finishPage(it)};page=null}
  fun startPage(){
   pageNumber++
   page=doc.startPage(PdfDocument.PageInfo.Builder(595,842,pageNumber).create())
   y=42f
   val heading=Paint(Paint.ANTI_ALIAS_FLAG).apply{textSize=17f;typeface=android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.BOLD)}
   page!!.canvas.drawText("Target Pro - Filtered Business Report",32f,y,heading);y+=28f
  }
  fun drawArabicParagraph(text:String,margin:Float=7f){
   val layout=android.text.StaticLayout.Builder.obtain(text,0,text.length,paint,531)
    .setAlignment(android.text.Layout.Alignment.ALIGN_NORMAL)
    .setTextDirection(android.text.TextDirectionHeuristics.FIRSTSTRONG_RTL)
    .setIncludePad(false).setLineSpacing(2f,1f).build()
   if(page==null)startPage()
   if(y+layout.height>792f){finishPage();startPage()}
   val canvas=page!!.canvas
   canvas.save();canvas.translate(32f,y);layout.draw(canvas);canvas.restore()
   y+=layout.height+margin
  }
  startPage()
  drawArabicParagraph("ملخص التقرير حسب المنتج")
  summary.forEach { row -> drawArabicParagraph(row.joinToString(" — "),5f) }
  drawArabicParagraph("تفاصيل العمليات وتواريخ الصرف",12f)
  details.drop(1).forEach { row ->
   drawArabicParagraph("المنتج: ${row[0]} — العميل: ${row[1]} — المبلغ: ${row[2]} جنيه — تاريخ الصرف: ${row[3]} — الموظف: ${row[4]} — الفرع: ${row[5]}",5f)
  }
  finishPage()
  val output=c.contentResolver.openOutputStream(uri) ?: throw IllegalStateException("تعذر فتح ملف PDF")
  output.use{doc.writeTo(it)}
 } finally { doc.close() }
}
@Composable fun ReportsIncentivesScreen(){
 val c=LocalContext.current;val prefs=remember{c.getSharedPreferences("target_pro_incentives",Context.MODE_PRIVATE)}
 var reportScope by remember{mutableStateOf("كل الأعمال")}
 var reportProduct by remember{mutableStateOf("كل المنتجات")}
 var reportFromDate by remember{mutableStateOf(LocalDate.now().withDayOfYear(1).toString())}
 var reportToDate by remember{mutableStateOf(LocalDate.now().toString())}
 var reportScopeMenu by remember{mutableStateOf(false)}
 var reportProductMenu by remember{mutableStateOf(false)}
 var reportSearchQuery by remember{mutableStateOf("")};var reportFiltersExpanded by remember{mutableStateOf(false)};var reportSortOrder by remember{mutableStateOf("الأحدث")}
 val reportScrollState=rememberScrollState();val reportScrollScope=rememberCoroutineScope()

 var group by remember{mutableStateOf(incentiveGroups[0])};var amount by remember{mutableStateOf("")};val defaultPerMillion=if(group=="الودائع")5000.0 else if(group=="بطاقات الائتمان")0.0 else 6000.0;val legacyRate=when(group){"الودائع"->prefs.getString("rewardPerMillion_الودائع والشهادات",null);"بطاقات الائتمان"->prefs.getString("rewardPerMillion_بطاقات الائتمان",null);else->prefs.getString("rewardPerMillion_القروض المضمونة",null)?:prefs.getString("rewardPerMillion_القروض غير المضمونة",null)?:prefs.getString("rewardPerMillion_القروض متناهية الصغر",null)};var rate by remember(group){mutableStateOf(prefs.getString("rewardPerMillion_$group",legacyRate?:defaultPerMillion.toString()).orEmpty())};var menu by remember{mutableStateOf(false)}
 var selectedEmployee by remember{mutableStateOf("كل الموظفين")};var selectedBranch by remember{mutableStateOf("كل الفروع")}
 val currentQuarter=((LocalDate.now().monthValue-1)/3)+1
 var selectedPeriod by remember{mutableIntStateOf(currentQuarter)};var periodMenu by remember{mutableStateOf(false)}
 val quarterFilter=selectedPeriod.takeIf{it!=0};val periodLabel=if(selectedPeriod==0)"إجمالي السنة" else "الربع $selectedPeriod"
 var employeeMenu by remember{mutableStateOf(false)};var branchMenu by remember{mutableStateOf(false)}
 val employeeOptions=listOf("كل الموظفين")+teamStaffNames(c)
 val branchOptions=listOf("كل الفروع")+teamBranchNames(c)
 val availableIncentiveGroups=incentiveGroups
 val salesReportProducts=listOf("القروض متناهية الصغر","القروض المضمنة","القروض غير المضمنة")
 val allReportProducts=(reportProducts+prefs.getString("custom_products","").orEmpty().split("\\n","\\\\n")+prefs.getString("archived_custom_products","").orEmpty().split("\\n","\\\\n")).filter{it.isNotBlank()}.distinct()
 val reportProductOptions=when(reportScope){"المبيعات"->listOf("كل المنتجات")+salesReportProducts;"الودائع"->listOf("كل المنتجات","الودائع والشهادات");else->listOf("كل المنتجات")+allReportProducts}
 val parsedReportFrom=runCatching{LocalDate.parse(reportFromDate)}.getOrNull()
 val parsedReportTo=runCatching{LocalDate.parse(reportToDate)}.getOrNull()
 val reportRangeValid=parsedReportFrom!=null&&parsedReportTo!=null&&!parsedReportFrom.isAfter(parsedReportTo)
 val allSelectedReportRows=if(reportRangeValid) achievementReportRows(c,reportScope,reportProduct,reportFromDate,reportToDate) else emptyList()
 val selectedReportRows=allSelectedReportRows.filter{row->reportSearchQuery.isBlank()||row[0].contains(reportSearchQuery,true)||row[1].contains(reportSearchQuery,true)||row[4].contains(reportSearchQuery,true)||row[5].contains(reportSearchQuery,true)}.let{rows->when(reportSortOrder){"الأقدم"->rows.sortedBy{it[3]};"المنتج"->rows.sortedBy{it[0]};else->rows.sortedByDescending{it[3]}}}
 val csvLauncher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")){uri->if(uri!=null){c.contentResolver.openOutputStream(uri)?.use{it.write(byteArrayOf(0xEF.toByte(),0xBB.toByte(),0xBF.toByte()));it.write(csvText(c,selectedReportRows).toByteArray(Charsets.UTF_8))};recordAudit(c,"تقرير","CSV","تصدير","الملف","", "TargetPro-Report.csv");Toast.makeText(c,"تم تصدير تقرير Excel بصيغة CSV",Toast.LENGTH_LONG).show()}}
 val pdfLauncher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")){uri->if(uri!=null)try{writePdf(c,uri,selectedReportRows);recordAudit(c,"تقرير","PDF","تصدير","الملف","","TargetPro-Report.pdf");Toast.makeText(c,"تم إنشاء تقرير PDF",Toast.LENGTH_LONG).show()}catch(e:Exception){Toast.makeText(c,"تعذر إنشاء ملف PDF",Toast.LENGTH_LONG).show()}}
 val xlsxLauncher=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")){uri->if(uri!=null)try{writeXlsx(c,uri,selectedReportRows);recordAudit(c,"تقرير","XLSX","تصدير","الملف","","TargetPro-Report.xlsx");Toast.makeText(c,"تم إنشاء ملف Excel XLSX",Toast.LENGTH_LONG).show()}catch(e:Exception){Toast.makeText(c,"تعذر إنشاء ملف Excel",Toast.LENGTH_LONG).show()}}
 val principal=parseLocalizedDouble(amount)?:0.0;val rateValue=parseLocalizedDouble(rate)?:0.0
 val actualAmount=achievedAmountForIncentiveGroupByAttribution(c,group,selectedEmployee,selectedBranch,quarterFilter)
 val pendingAmount=pendingAmountForIncentiveGroupByAttribution(c,group,selectedEmployee,selectedBranch,quarterFilter)
 val pendingIncentive=if(group=="بطاقات الائتمان")pendingAmount*rateValue else pendingAmount*rateValue/1_000_000.0
 val actualIncentive=if(group=="بطاقات الائتمان")actualAmount*rateValue else actualAmount*rateValue/1_000_000.0
 val totalActualIncentive=availableIncentiveGroups.sumOf { g -> val fallback=when(g){"الودائع"->prefs.getString("rewardPerMillion_الودائع والشهادات","5000");"بطاقات الائتمان"->"0";else->prefs.getString("rewardPerMillion_القروض المضمونة",prefs.getString("rewardPerMillion_القروض غير المضمونة",prefs.getString("rewardPerMillion_القروض متناهية الصغر","6000")))};achievedAmountForIncentiveGroupByAttribution(c,g,selectedEmployee,selectedBranch,quarterFilter) * ((parseLocalizedDouble(prefs.getString("rewardPerMillion_$g",fallback).orEmpty()) ?: 0.0) / (if(g=="بطاقات الائتمان")1.0 else 1_000_000.0)) }
 val totalPendingIncentive=availableIncentiveGroups.sumOf { g -> val fallback=when(g){"الودائع"->prefs.getString("rewardPerMillion_الودائع والشهادات","5000");"بطاقات الائتمان"->"0";else->prefs.getString("rewardPerMillion_القروض المضمونة",prefs.getString("rewardPerMillion_القروض غير المضمونة",prefs.getString("rewardPerMillion_القروض متناهية الصغر","6000")))};pendingAmountForIncentiveGroupByAttribution(c,g,selectedEmployee,selectedBranch,quarterFilter) * ((parseLocalizedDouble(prefs.getString("rewardPerMillion_$g",fallback).orEmpty()) ?: 0.0) / (if(g=="بطاقات الائتمان")1.0 else 1_000_000.0)) }
 Column(Modifier.fillMaxSize().verticalScroll(reportScrollState).padding(16.dp)){
  Text("التقارير والحوافز",style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
  Text("تصدير ملخص الأداء السنوي وضبط قيمة الحافز لكل مليون جنيه محقق.",color=MaterialTheme.colorScheme.onSurfaceVariant)
  if(reportFiltersExpanded){
  Text("إعداد التقرير",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=18.dp))
  Box{OutlinedButton(onClick={reportScopeMenu=true},Modifier.fillMaxWidth()){Text("نوع التقرير: $reportScope")};DropdownMenu(reportScopeMenu,{reportScopeMenu=false}){listOf("المبيعات","الودائع","كل الأعمال").forEach{option->DropdownMenuItem(text={Text(option)},onClick={reportScope=option;reportProduct="كل المنتجات";reportScopeMenu=false})}}}
  Box{OutlinedButton(onClick={reportProductMenu=true},Modifier.fillMaxWidth()){Text("المنتج: $reportProduct")};DropdownMenu(reportProductMenu,{reportProductMenu=false}){reportProductOptions.forEach{option->DropdownMenuItem(text={Text(option)},onClick={reportProduct=option;reportProductMenu=false})}}}
  TargetProDatePickerField(reportFromDate,{reportFromDate=it},"من تاريخ الصرف")
  TargetProDatePickerField(reportToDate,{reportToDate=it},"إلى تاريخ الصرف")
  Text(if(reportRangeValid) "عدد العمليات المطابقة: ${selectedReportRows.size} — إجمالي المحقق: ${englishNumber(selectedReportRows.sumOf{it[2].toDoubleOrNull()?:0.0})} جنيه" else "اختر تاريخي بداية ونهاية صحيحين، ويجب ألا يكون تاريخ البداية بعد النهاية.",style=MaterialTheme.typography.bodySmall,color=if(reportRangeValid)MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
  TargetProListTools(reportSearchQuery,{reportSearchQuery=it},"ابحث في نتائج التقرير بالمنتج أو العميل",onFilterClick={reportFiltersExpanded=!reportFiltersExpanded},sortOptions=listOf("الأحدث","الأقدم","المنتج"),onSortSelected={reportSortOrder=it},onScrollToTop={reportScrollScope.launch{reportScrollState.animateScrollTo(0)}},onScrollToEnd={reportScrollScope.launch{reportScrollState.animateScrollTo(reportScrollState.maxValue)}})
  }
  Text("تصدير التقارير",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=18.dp))
  Button(onClick={if(reportRangeValid)xlsxLauncher.launch("TargetPro-Report.xlsx")else Toast.makeText(c,"راجع فترة البحث وتأكد من صحة التاريخين",Toast.LENGTH_LONG).show()},Modifier.fillMaxWidth().padding(top=8.dp)){Text("تصدير Excel XLSX")}
  OutlinedButton(onClick={if(reportRangeValid)csvLauncher.launch("TargetPro-Report.csv")else Toast.makeText(c,"راجع فترة البحث وتأكد من صحة التاريخين",Toast.LENGTH_LONG).show()},Modifier.fillMaxWidth()){Text("تصدير CSV")}
  OutlinedButton(onClick={if(reportRangeValid)pdfLauncher.launch("TargetPro-Report.pdf")else Toast.makeText(c,"راجع فترة البحث وتأكد من صحة التاريخين",Toast.LENGTH_LONG).show()},Modifier.fillMaxWidth()){Text("تصدير تقرير PDF")}
  Text("يشمل التقرير المستهدف السنوي والمحقق والمتبقي ونسبة الإنجاز لكل منتج.",style=MaterialTheme.typography.bodySmall)
  HorizontalDivider(Modifier.padding(vertical=18.dp))
  Text("تصفية الحوافز حسب الموظف والفرع",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
  Box{OutlinedButton(onClick={employeeMenu=true},Modifier.fillMaxWidth()){Text("الموظف: $selectedEmployee")};DropdownMenu(employeeMenu,{employeeMenu=false}){employeeOptions.forEach{option->DropdownMenuItem(text={Text(option)},onClick={selectedEmployee=option;employeeMenu=false})}}}
  Box{OutlinedButton(onClick={branchMenu=true},Modifier.fillMaxWidth()){Text("الفرع: $selectedBranch")};DropdownMenu(branchMenu,{branchMenu=false}){branchOptions.forEach{option->DropdownMenuItem(text={Text(option)},onClick={selectedBranch=option;branchMenu=false})}}}
  Box{OutlinedButton(onClick={periodMenu=true},Modifier.fillMaxWidth()){Text("الفترة: $periodLabel ▾")};DropdownMenu(periodMenu,{periodMenu=false}){listOf(1,2,3,4,0).forEach{period->DropdownMenuItem(text={Text(if(period==0)"إجمالي السنة" else "الربع $period")},onClick={selectedPeriod=period;periodMenu=false})}}}
  Text("الحافز المعروض أدناه للفترة المحددة، وفق الموظف والفرع المختارين أو إجمالي الجميع.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
  HorizontalDivider(Modifier.padding(vertical=18.dp))
  Text("قيمة الحافز بالجنيه مقابل قيمة المحقق بالجنيه",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){availableIncentiveGroups.forEach{g->Button(onClick={group=g;val fallback=when(g){"الودائع"->prefs.getString("rewardPerMillion_الودائع والشهادات","5000");"بطاقات الائتمان"->prefs.getString("rewardPerMillion_بطاقات الائتمان","0");else->prefs.getString("rewardPerMillion_القروض المضمونة",prefs.getString("rewardPerMillion_القروض غير المضمونة",prefs.getString("rewardPerMillion_القروض متناهية الصغر","6000")))};rate=prefs.getString("rewardPerMillion_$g",fallback).orEmpty()},modifier=Modifier.weight(1f),colors=ButtonDefaults.buttonColors(containerColor=if(group==g)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer,contentColor=if(group==g)MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer)){Text(g)}}}
  OutlinedTextField(rate,{rate=normalizeDigits(it)},label={Text(if(group=="بطاقات الائتمان")"قيمة الحافز بالجنيه مقابل كل بطاقة" else "قيمة الحافز بالجنيه مقابل كل مليون جنيه محقق")},modifier=Modifier.fillMaxWidth())
  Text("مثال: 5,000 جنيه لكل مليون ودائع، و6,000 جنيه لكل مليون قروض.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
  Button(onClick={val r=parseLocalizedDouble(rate);if(r==null||r<0)Toast.makeText(c,"أدخل قيمة حافز صحيحة",Toast.LENGTH_SHORT).show()else{val previous=prefs.getString("rewardPerMillion_$group","").orEmpty();prefs.edit().putString("rewardPerMillion_$group",r.toString()).apply();recordAudit(c,"حوافز",group,"تعديل قيمة الحافز","قيمة الحافز",previous,r.toString());Toast.makeText(c,"تم حفظ قيمة حافز $group",Toast.LENGTH_SHORT).show()}},Modifier.fillMaxWidth()){Text("حفظ قيمة الحافز")}
  HorizontalDivider(Modifier.padding(vertical=18.dp))
  Text("محاكي الحوافز",style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
  OutlinedTextField(amount,{amount=normalizeDigits(it)},label={Text("قيمة المحقق بالجنيه")},modifier=Modifier.fillMaxWidth())
  Card(Modifier.fillMaxWidth().padding(top=10.dp)){Column(Modifier.padding(14.dp)){
   Text("الحافز المتوقع",style=MaterialTheme.typography.labelLarge)
   Text("${englishNumber((principal*rateValue/(if(group=="بطاقات الائتمان")1.0 else 1_000_000.0)).coerceAtLeast(0.0))} جنيه",style=MaterialTheme.typography.headlineSmall,color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.Bold)
   Text(if(group=="بطاقات الائتمان")"على أساس ${englishNumber(rateValue)} جنيه حافز لكل بطاقة." else "المعادلة: (قيمة المحقق بالجنيه ÷ 1,000,000) × قيمة الحافز بالجنيه (${englishNumber(rateValue)} لكل مليون). ")
  }}
  Card(Modifier.fillMaxWidth().padding(top=12.dp)){Column(Modifier.padding(14.dp)){
   Text("الحافز المحسوب من المحققات المسجلة فعليًا",fontWeight=FontWeight.Bold)
   Text("محقق فئة $group: ${englishNumber(actualAmount)}")
   Text("النطاق: $selectedEmployee • $selectedBranch • $periodLabel",style=MaterialTheme.typography.bodySmall)
   Text("الحافز التقديري لهذه الفئة: ${englishNumber(actualIncentive)} جنيه",style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.Bold)
   Text("يُحتسب فقط ما حالته «تم الصرف» أو «محقق» خلال الفترة المحددة.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
  }}
  Card(Modifier.fillMaxWidth().padding(top=10.dp)){Column(Modifier.padding(14.dp)){
   Text("الحافز المتوقع من العمليات قيد الإجراء",fontWeight=FontWeight.Bold)
   Text("قيمة العمليات قيد الإجراء: ${englishNumber(pendingAmount)} ${if(group=="بطاقات الائتمان")"بطاقة" else "جنيه"}")
   Text("الحافز المتوقع: ${englishNumber(pendingIncentive)} جنيه — منفصل عن الحافز الفعلي.",style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.tertiary,fontWeight=FontWeight.Bold)
  }}
  Card(Modifier.fillMaxWidth().padding(top=10.dp)){Column(Modifier.padding(14.dp)){
   Text("إجمالي الحوافز الفعلية لكل الفئات — $periodLabel",fontWeight=FontWeight.Bold)
   Text("النطاق: $selectedEmployee • $selectedBranch",style=MaterialTheme.typography.bodySmall)
   Text("${englishNumber(totalActualIncentive)} جنيه",style=MaterialTheme.typography.headlineSmall,color=MaterialTheme.colorScheme.primary,fontWeight=FontWeight.Bold)
  }}
  Card(Modifier.fillMaxWidth().padding(top=10.dp)){Column(Modifier.padding(14.dp)){
   Text("إجمالي الحوافز المتوقعة من العمليات قيد الإجراء — $periodLabel",fontWeight=FontWeight.Bold)
   Text("${englishNumber(totalPendingIncentive)} جنيه",style=MaterialTheme.typography.headlineSmall,color=MaterialTheme.colorScheme.tertiary,fontWeight=FontWeight.Bold)
  }}
  Text("المحاكي تقديري، ويعتمد على قيمة الحافز لكل مليون التي تدخلها يدويًا؛ لا يمثل لائحة حوافز رسمية.",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(top=8.dp))
 }
}
