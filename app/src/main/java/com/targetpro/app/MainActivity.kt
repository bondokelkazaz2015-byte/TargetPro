package com.targetpro.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext

private val Blue = Color(0xFF1769D2)
private val Orange = Color(0xFFFF922E)
private val Products = listOf("العملاء الجدد", "القروض الزراعية", "القروض متناهية الصغر", "القروض المضمنة", "القروض غير المضمنة", "الودائع والشهادات", "بطاقات الائتمان")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TargetProApp() }
    }
}

@Composable
private fun TargetProApp() {
    var tab by remember { mutableIntStateOf(0) }
    var dark by remember { mutableStateOf(false) }
    var showPlanner by remember { mutableStateOf(false) }
    var showProducts by remember { mutableStateOf(false) }
    var showInstallments by remember { mutableStateOf(false) }
    MaterialTheme(colorScheme = if (dark) darkColorScheme(primary = Color(0xFF78B7FF), secondary = Orange) else lightColorScheme(primary = Blue, secondary = Orange)) {
        Scaffold(topBar = {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column { Text("Target Pro", fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary); Text("إدارة المستهدفات والأداء", fontSize = 12.sp) }
                IconButton(onClick = { dark = !dark }) { Icon(if (dark) Icons.Default.LightMode else Icons.Default.DarkMode, "تبديل المظهر", tint = Orange) }
            }
        }, bottomBar = {
            NavigationBar { listOf("الرئيسية", "الإنجازات", "العملاء", "الفريق", "المزيد").forEachIndexed { i, label ->
                NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(listOf(Icons.Default.Home, Icons.Default.EmojiEvents, Icons.Default.People, Icons.Default.Groups, Icons.Default.GridView)[i], null) }, label = { Text(label) })
            } }
        }) { padding ->
            when {
                showProducts -> Column(Modifier.padding(padding)) {
                    TextButton(onClick = { showProducts = false }) { Text("رجوع إلى المزيد") }
                    ProductManagementScreen()
                }
                showInstallments -> Column(Modifier.padding(padding)) {
                    TextButton(onClick = { showInstallments = false }) { Text("رجوع إلى المزيد") }
                    InstallmentsScreen()
                }\n                showPlanner -> Column(Modifier.padding(padding)) {
                    TextButton(onClick = { showPlanner = false }) { Text("رجوع إلى المزيد") }
                    TargetPlannerScreen()
                }
                tab == 0 -> Dashboard(Modifier.padding(padding))
                tab == 1 -> SimplePage("الإنجازات", "سجل الصفقات ومراحل الموافقة والصرف")
                tab == 2 -> SimplePage("العملاء", "العملاء المستهدفون والمتابعة والتحويل إلى عميل حالي")
                tab == 3 -> SimplePage("الفريق والفروع", "إدارة الموظفين ومقارنة الأداء")
                else -> Column(Modifier.padding(padding).padding(18.dp)) {
                    Text("المزيد", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Button(onClick = { showProducts = true }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                        Text("إدارة المنتجات")
                    }
                    Button(onClick = { showPlanner = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                        Text("إعداد المستهدفات وتوزيع الأرباع والشهور")
                    }
                    Button(onClick = { showInstallments = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                        Text("متابعة الأقساط وإضافة عميل قديم")
                    }
                    Text("الأوزان والحوافز والتقارير والنسخ الاحتياطي ستضاف في المراحل التالية.", modifier = Modifier.padding(top = 12.dp))
                }
            }
        }
    }
}

@Composable
private fun Dashboard(modifier: Modifier = Modifier) {
    var annual by remember { mutableStateOf("666667") }
    var achieved by remember { mutableStateOf("0") }
    val target = annual.toDoubleOrNull() ?: 0.0
    val actual = achieved.toDoubleOrNull() ?: 0.0
    val context = LocalContext.current
    val dashboardProducts = remember { Products + (context.getSharedPreferences("target_pro_targets", android.content.Context.MODE_PRIVATE).getString("custom_products", "") ?: "").split("\\n").filter { it.isNotBlank() && it !in Products } }
    val progress = if (target > 0) (actual / target).coerceIn(0.0, 1.0).toFloat() else 0f
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        item { Text("لوحة الأداء", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 14.dp)) }
        item { Card(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
            Text("نسبة الإنجاز الإجمالية")
            Text("${(progress * 100).toInt()}%", fontSize = 34.sp, color = Blue, fontWeight = FontWeight.Bold)
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            Text("المتبقي: ${ (target - actual).coerceAtLeast(0.0).toLong() } جنيه", modifier = Modifier.padding(top = 8.dp))
        } } }
        item { OutlinedTextField(annual, { annual = it }, label = { Text("المستهدف السنوي (جنيه)") }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) }
        item { OutlinedTextField(achieved, { achieved = it }, label = { Text("الإنجاز الفعلي (للعرض التجريبي)") }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) }
        item { Text("أداء المنتجات", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 14.dp)) }
        items(dashboardProducts.size) { index -> Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), shape = RoundedCornerShape(14.dp)) { Row(Modifier.padding(14.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(dashboardProducts[index]); Text("0%", color = Blue, fontWeight = FontWeight.Bold) } } }
    }
}

@Composable
private fun SimplePage(title: String, description: String) {
    Column(Modifier.fillMaxSize().padding(18.dp)) {
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(description, modifier = Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Card(Modifier.fillMaxWidth().padding(top = 18.dp), shape = RoundedCornerShape(16.dp)) { Text("هذه الشاشة تأسيسية، وسيتم ربط وظائفها وتخزين بياناتها في مراحل التطوير التالية.", Modifier.padding(16.dp)) }
    }
}
