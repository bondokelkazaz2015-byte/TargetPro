package com.targetpro.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Brush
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
    MaterialTheme(colorScheme = if (dark) darkColorScheme(primary = Color(0xFF78B7FF), secondary = Orange) else lightColorScheme(primary = Blue, secondary = Orange)) {
        Scaffold(topBar = {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column { Text("Target Pro", fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary); Text("إدارة المستهدفات والأداء", fontSize = 12.sp) }
                IconButton(onClick = { dark = !dark }) { Icon(if (dark) Icons.Default.LightMode else Icons.Default.DarkMode, "تبديل المظهر", tint = Orange) }
            }
        }, bottomBar = {
            NavigationBar { listOf("الرئيسية", "الإنجازات", "العملاء", "الفريق", "الأقساط", "المزيد").forEachIndexed { i, label ->
                NavigationBarItem(selected = tab == i, onClick = { tab = i; showProducts = false; showPlanner = false }, icon = { Icon(listOf(Icons.Default.Home, Icons.Default.EmojiEvents, Icons.Default.People, Icons.Default.Groups, Icons.Default.Payments, Icons.Default.GridView)[i], null) }, label = { Text(label) })
            } }
        }) { padding ->
            when {
                showProducts -> Column(Modifier.padding(padding)) {
                    TextButton(onClick = { showProducts = false }) { Text("رجوع إلى المزيد") }
                    ProductManagementScreen()
                }
                showPlanner -> Column(Modifier.padding(padding)) {
                    TextButton(onClick = { showPlanner = false }) { Text("رجوع إلى المزيد") }
                    TargetPlannerScreen()
                }
                tab == 0 -> Dashboard(Modifier.padding(padding))
                tab == 1 -> SimplePage("الإنجازات", "سجل الصفقات ومراحل الموافقة والصرف")
                tab == 2 -> SimplePage("العملاء", "العملاء المستهدفون والمتابعة والتحويل إلى عميل حالي")
                tab == 3 -> SimplePage("الفريق والفروع", "إدارة الموظفين ومقارنة الأداء")
                tab == 4 -> InstallmentsScreen()
                else -> Column(Modifier.padding(padding).padding(18.dp)) {
                    Text("المزيد", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Button(onClick = { showProducts = true }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                        Text("إدارة المنتجات")
                    }
                    Button(onClick = { showPlanner = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                        Text("إعداد المستهدفات وتوزيع الأرباع والشهور")
                    }
                    Text("الأوزان والحوافز والتقارير والنسخ الاحتياطي ستضاف في المراحل التالية.", modifier = Modifier.padding(top = 12.dp))
                }
            }
        }
    }
}

@Composable
private fun Dashboard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("target_pro_targets", android.content.Context.MODE_PRIVATE) }
    val dashboardProducts = remember {
        Products + (prefs.getString("custom_products", "") ?: "").split("\n").filter { it.isNotBlank() && it !in Products }
    }
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        item {
            Text("لوحة الأداء", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 14.dp))
            Text("متابعة المستهدفات والمحقق والمتبقي لكل منتج", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 10.dp))
        }
        items(dashboardProducts.size) { index ->
            val product = dashboardProducts[index]
            val key = "product_$product:"
            val countBased = product == "العملاء الجدد" || product == "بطاقات الائتمان"
            val unit = when (product) { "العملاء الجدد" -> "عميل"; "بطاقات الائتمان" -> "بطاقة"; else -> "جنيه" }
            val amount = parseLocalizedDouble(prefs.getString(key + "amount", "") ?: "") ?: 0.0
            val mode = prefs.getString(key + "mode", "الربع الأول") ?: "الربع الأول"
            val q1 = parseLocalizedDouble(prefs.getString(key + "q1", "25") ?: "25") ?: 25.0
            val basePercent = parseLocalizedDouble(prefs.getString(key + "basePercent", "") ?: "") ?: 0.0
            val annual = if (mode == "الشهر الأول" && basePercent > 0) amount * 100.0 / basePercent
                else if (q1 > 0) amount * 100.0 / q1 else 0.0
            val target = if (countBased) kotlin.math.round(annual).toInt().toDouble() else annual
            var achievedText by remember(product) { mutableStateOf(prefs.getString("achieved_$product", "0") ?: "0") }
            val achievedValue = parseLocalizedDouble(achievedText) ?: 0.0
            val achieved = if (countBased) achievedValue.toInt().coerceAtLeast(0).toDouble() else achievedValue.coerceAtLeast(0.0)
            val ratio = if (target > 0) achieved / target else 0.0
            val percent = if (target > 0) ratio * 100.0 else 0.0
            val remaining = (target - achieved).coerceAtLeast(0.0)
            val progress = ratio.coerceIn(0.0, 1.0).toFloat()
            val milestone = when {
                percent >= 200 -> "🚀 إنجاز أسطوري"
                percent >= 150 -> "👑 بطل التميز"
                percent >= 125 -> "🥇 إنجاز استثنائي"
                percent >= 100 -> "🏆 حققت المستهدف"
                percent >= 75 -> "🔥 اقتربت"
                percent >= 50 -> "⭐ نصف الطريق"
                percent >= 25 -> "🌱 بداية قوية"
                else -> "واصل التقدم"
            }
            Card(Modifier.fillMaxWidth().padding(bottom = 10.dp), shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(product, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(if (target > 0) "${String.format(java.util.Locale.US, "%.1f", percent)}%" else "لم يسجل بعد",
                            color = if (percent >= 100) Color(0xFF16834A) else MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text("المستهدف", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            Text("${englishNumber(target)} $unit", fontWeight = FontWeight.Bold)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("المحقق", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            Text("${englishNumber(achieved)} $unit", color = Color(0xFF16834A), fontWeight = FontWeight.Bold)
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("المتبقي: ${englishNumber(remaining)} $unit", fontSize = 13.sp)
                        Text("نسبة التحقيق: ${String.format(java.util.Locale.US, "%.1f", percent)}%", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(Modifier.fillMaxWidth().padding(top = 10.dp).height(13.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(20.dp))) {
                        Box(Modifier.fillMaxWidth(progress).height(13.dp).background(
                            Brush.horizontalGradient(listOf(Color(0xFFF8B4B4), Color(0xFFEF4444), Color(0xFF7F1D1D))),
                            RoundedCornerShape(20.dp)
                        ))
                    }
                    if (percent > 100) {
                        Text("تجاوزت المستهدف بنسبة ${String.format(java.util.Locale.US, "%.1f", percent - 100)}% 🎉",
                            color = Color(0xFF16834A), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 7.dp))
                        Box(Modifier.fillMaxWidth().padding(top = 5.dp).height(8.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(20.dp))) {
                            Box(Modifier.fillMaxWidth(((percent - 100.0) / 100.0).coerceIn(0.0, 1.0).toFloat()).height(8.dp).background(
                                Brush.horizontalGradient(listOf(Color(0xFFEF4444), Color(0xFF7F1D1D))), RoundedCornerShape(20.dp)))
                        }
                        Text("شريط التجاوز بعد 100%", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(milestone, color = if (percent >= 100) Color(0xFF16834A) else MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                    OutlinedTextField(
                        value = achievedText,
                        onValueChange = { raw ->
                            val normalized = if (countBased) normalizeDigits(raw).substringBefore('.').filter { it in '0'..'9' } else normalizeDigits(raw)
                            achievedText = normalized
                            prefs.edit().putString("achieved_$product", normalized).apply()
                        },
                        label = { Text(if (countBased) "تحديث عدد المحقق ($unit)" else "تحديث المحقق (جنيه)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    )
                    if (countBased) Text("يتم احتساب الأفراد والبطاقات بأعداد صحيحة فقط.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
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
