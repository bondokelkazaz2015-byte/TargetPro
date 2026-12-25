package com.targetpro.app

import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import kotlinx.coroutines.launch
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
import android.widget.Toast
import android.view.WindowManager

private val Blue = Color(0xFF155EEF)
private val Teal = Color(0xFF0F9D9A)
private val Orange = Color(0xFFFFB547)
private val Products = listOf("العملاء الجدد", "القروض الزراعية", "القروض متناهية الصغر", "القروض المضمنة", "القروض غير المضمنة", "الودائع والشهادات", "بطاقات الائتمان")

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        setContent { SecurityGate { TargetProApp() } }
    }

    override fun onPause() {
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}

@Composable
private fun TargetProApp() {
    val securityContext = LocalContext.current
    var lockEnabled by remember {
        mutableStateOf(securityContext.getSharedPreferences("target_pro_security", 0).getBoolean("lock_enabled", false))
    }
    val appSettings = remember { securityContext.getSharedPreferences("target_pro_settings", android.content.Context.MODE_PRIVATE) }
    var tab by remember { mutableIntStateOf(0) }
    var dark by remember { mutableStateOf(appSettings.getBoolean("dark_mode", false)) }
    var showPlanner by remember { mutableStateOf(false) }
    var showLoanCalculator by remember { mutableStateOf(false) }
    var showProducts by remember { mutableStateOf(false) }
    var showReports by remember { mutableStateOf(false) }
    var showTasks by remember { mutableStateOf(false) }
    var showAudit by remember { mutableStateOf(false) }
    var showBackup by remember { mutableStateOf(false) }
    var showExcusedCustomers by remember { mutableStateOf(false) }
    var showGlobalSearch by remember { mutableStateOf(false) }
    var globalSearchQuery by remember { mutableStateOf("") }
    var showExitConfirmation by remember { mutableStateOf(false) }
    BackHandler {
        when {
            showExitConfirmation -> showExitConfirmation = false
            showLoanCalculator -> showLoanCalculator = false
            showGlobalSearch -> showGlobalSearch = false
            showBackup -> showBackup = false
            showExcusedCustomers -> showExcusedCustomers = false
            showAudit -> showAudit = false
            showTasks -> showTasks = false
            showReports -> showReports = false
            showProducts -> showProducts = false
            showPlanner -> showPlanner = false
            tab != 0 -> tab = 0
            else -> showExitConfirmation = true
        }
    }
    MaterialTheme(
        colorScheme = if (dark) darkColorScheme(
            primary = Color(0xFF83B9FF), secondary = Color(0xFF55D6C8),
            tertiary = Color(0xFFFFA94D), surface = Color(0xFF172334), surfaceVariant = Color(0xFF26384D),
            background = Color(0xFF101A29)
        ) else lightColorScheme(
            primary = Blue, secondary = Teal, tertiary = Color(0xFFFF8A34),
            surface = Color(0xFFFFFFFF), background = Color(0xFFF1F6FF),
            surfaceVariant = Color(0xFFE2EDFF)
        ),
        shapes = Shapes(
            small = RoundedCornerShape(16.dp),
            medium = RoundedCornerShape(20.dp),
            large = RoundedCornerShape(26.dp)
        )
    ) {
        Scaffold(topBar = {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 5.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) { Text("Target Pro", fontSize = 20.sp, lineHeight = 22.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary); Text("إدارة المستهدفات والأداء", fontSize = 10.sp, lineHeight = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        showGlobalSearch = true
                        showLoanCalculator = false; showProducts = false; showPlanner = false; showReports = false; showTasks = false; showAudit = false; showBackup = false; showExcusedCustomers = false
                    }) { Icon(Icons.Default.Search, contentDescription = "البحث الشامل", tint = MaterialTheme.colorScheme.primary) }
                    IconButton(onClick = {
                    dark = !dark
                    appSettings.edit().putBoolean("dark_mode", dark).apply()
                    }) { Icon(if (dark) Icons.Default.LightMode else Icons.Default.DarkMode, "تبديل المظهر", tint = Orange, modifier = Modifier.size(20.dp)) }
                }
            }
        }, bottomBar = {
            NavigationBar { listOf("الرئيسية", "الإنجازات", "العملاء", "الأقساط", "المزيد").forEachIndexed { i, label ->
                NavigationBarItem(
                    selected = tab == i,
                    onClick = { tab = i; globalSearchQuery = ""; showGlobalSearch = false; showLoanCalculator = false; showProducts = false; showPlanner = false; showReports = false; showTasks = false; showAudit = false; showBackup = false; showExcusedCustomers = false }, 
                    icon = {
                        Box(
                            Modifier.size(width = 42.dp, height = 30.dp)
                                .background(if (tab == i) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                listOf(Icons.Default.Home, Icons.Default.EmojiEvents, Icons.Default.People, Icons.Default.Payments, Icons.Default.GridView)[i],
                                contentDescription = label,
                                modifier = Modifier.size(21.dp),
                                tint = if (tab == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    label = { Text(label, fontSize = 11.sp, maxLines = 1) }
                )
            } }
        }) { padding ->
            when {
                showLoanCalculator -> Column(Modifier.padding(padding)) {
                TextButton(onClick = { showLoanCalculator = false }) { Text("رجوع إلى المزيد") }
                LoanCalculatorScreen(Modifier.weight(1f))
            }
            showGlobalSearch -> GlobalSearchScreen(globalSearchQuery) { destination, selectedQuery ->
                    globalSearchQuery = selectedQuery
                    showGlobalSearch = false
                    showProducts = false; showPlanner = false; showReports = false; showTasks = false; showAudit = false; showBackup = false; showExcusedCustomers = false
                    when (destination) {
                        "customers" -> tab = 2
                        "achievements" -> tab = 1
                        "installments" -> tab = 3
                        "tasks" -> { tab = 4; showTasks = true }
                    }
                }
                showExcusedCustomers -> Column(Modifier.padding(padding)) {
                    TextButton(onClick = { showExcusedCustomers = false }) { Text("رجوع إلى المزيد") }
                    CustomersScreen(Modifier.weight(1f), showExcusedOnly = true)
                }
                showBackup -> Column(Modifier.padding(padding)) {
                    TextButton(onClick = { showBackup = false }) { Text("رجوع إلى المزيد") }
                    BackupRestoreScreen(Modifier.weight(1f))
                }
                showAudit -> Column(Modifier.padding(padding)) {
                    TextButton(onClick = { showAudit = false }) { Text("رجوع إلى المزيد") }
                    AuditLogScreen(Modifier.weight(1f))
                }
                showTasks -> Column(Modifier.padding(padding)) {
                    TextButton(onClick = { showTasks = false }) { Text("رجوع إلى المزيد") }
                    TasksScreen(globalSearchQuery)
                }
                showReports -> Column(Modifier.padding(padding)) {
                    TextButton(onClick = { showReports = false }) { Text("رجوع إلى المزيد") }
                    ReportsIncentivesScreen()
                }
                showProducts -> Column(Modifier.padding(padding)) {
                    TextButton(onClick = { showProducts = false }) { Text("رجوع إلى المزيد") }
                    ProductManagementScreen()
                }
                showPlanner -> Column(Modifier.padding(padding)) {
                    TextButton(onClick = { showPlanner = false }) { Text("رجوع إلى المزيد") }
                    TargetPlannerScreen()
                }
                tab == 0 -> Dashboard(Modifier.padding(padding), onOpenInstallments = { tab = 3; globalSearchQuery = "" }, onOpenTasks = { tab = 4; showTasks = true; globalSearchQuery = "" })
                tab == 1 -> AchievementsScreen(Modifier.padding(padding), globalSearchQuery)
                tab == 2 -> CustomersScreen(Modifier.padding(padding), initialSearch = globalSearchQuery)
                tab == 3 -> InstallmentsScreen(Modifier.padding(padding), globalSearchQuery)
                else -> Column(Modifier.padding(padding).padding(18.dp).fillMaxSize().verticalScroll(rememberScrollState()).imePadding()) {
                    Text("المزيد", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    OutlinedButton(onClick = { showGlobalSearch = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                        Icon(Icons.Default.Search, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("البحث الشامل في البرنامج")
                    }
                    Text("إدارة المستهدفات", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
                    Button(onClick = { showProducts = true }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp), shape = RoundedCornerShape(14.dp)) {
                        Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp)) }
                        Spacer(Modifier.width(10.dp))
                        Text("إدارة المنتجات")
                    }
                    Button(onClick = { showPlanner = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(14.dp)) {
                        Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.TrackChanges, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp)) }
                        Spacer(Modifier.width(10.dp))
                        Text("إعداد المستهدفات وتوزيع الأرباع والشهور")
                    }
                    Text("التقارير والمتابعة", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                    Button(onClick = { showReports = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(14.dp)) {
                        Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.Assessment, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp)) }
                        Spacer(Modifier.width(10.dp))
                        Text("التقارير والحوافز")
                    }
                    Button(onClick = { showTasks = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(14.dp)) {
                        Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.Checklist, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp)) }
                        Spacer(Modifier.width(10.dp))
                        Text("المهام والمتابعة")
                    }
                    Text("أدوات التمويل", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                    Button(onClick = { showLoanCalculator = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(14.dp)) {
                        Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.Calculate, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp)) }
                        Spacer(Modifier.width(10.dp))
                        Text("حاسبة القروض الشخصية")
                    }
                    Text("إدارة العملاء", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                    Button(onClick = { showExcusedCustomers = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(14.dp)) {
                        Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.People, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp)) }
                        Spacer(Modifier.width(10.dp))
                        Text("عملاء معتذرون")
                    }
                    Text("البيانات والأمان", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp))
                    Button(onClick = { showBackup = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(14.dp)) {
                        Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.Backup, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp)) }
                        Spacer(Modifier.width(10.dp))
                        Text("النسخ الاحتياطي واستعادة البيانات")
                    }
                    Button(onClick = { showAudit = true }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), shape = RoundedCornerShape(14.dp)) {
                        Box(Modifier.size(34.dp).background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp)) }
                        Spacer(Modifier.width(10.dp))
                        Text("سجل التغييرات والمراجعة")
                    }
                    Button(onClick = {
                        securityContext.getSharedPreferences("target_pro_security", 0).edit().putBoolean("lock_enabled", true).apply()
                        lockEnabled = true
                        Toast.makeText(securityContext, "تم تفعيل القفل. سيطلب البصمة أو رمز الهاتف عند فتح التطبيق مرة أخرى.", Toast.LENGTH_LONG).show()
                    }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp), enabled = !lockEnabled, shape = RoundedCornerShape(14.dp)) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("تفعيل قفل البصمة أو الوجه")
                    }
                    if (lockEnabled) {
                        OutlinedButton(onClick = {
                            securityContext.getSharedPreferences("target_pro_security", 0).edit().putBoolean("lock_enabled", false).apply()
                            lockEnabled = false
                            Toast.makeText(securityContext, "تم إيقاف قفل التطبيق.", Toast.LENGTH_SHORT).show()
                        }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(19.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("إيقاف قفل التطبيق")
                        }
                    }
                    Text("إدارة العملاء والمستهدفات والتقارير والحوافز متاحة من الشاشات المخصصة.", modifier = Modifier.padding(top = 12.dp))
                }
            }
        }
        if (showExitConfirmation) {
            AlertDialog(
                onDismissRequest = { showExitConfirmation = false },
                icon = { Icon(Icons.Default.ExitToApp, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = { Text("تأكيد الخروج", fontWeight = FontWeight.Bold) },
                text = { Text("هل تريد الخروج من برنامج Target Pro؟") },
                confirmButton = {
                    TextButton(onClick = {
                        showExitConfirmation = false
                        (securityContext as? android.app.Activity)?.finish()
                    }) { Text("خروج", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { showExitConfirmation = false }) { Text("إلغاء") }
                },
                shape = RoundedCornerShape(22.dp)
            )
        }
    }
}

@Composable
private fun Dashboard(modifier: Modifier = Modifier, onOpenInstallments: () -> Unit = {}, onOpenTasks: () -> Unit = {}) {
    val context = LocalContext.current
    val attentionInstallments = remember { dashboardInstallmentAlerts(context) }
    val attentionTasks = remember { dashboardTaskAlerts(context) }
    val prefs = remember { context.getSharedPreferences("target_pro_targets", android.content.Context.MODE_PRIVATE) }
    val dashboardProducts = remember {
        Products + (prefs.getString("custom_products", "") ?: "").split("\n", "\\n").filter { it.isNotBlank() && it !in Products }
    }
    val currentQuarter = ((java.time.LocalDate.now().monthValue - 1) / 3) + 1
    var selectedPeriod by remember { mutableIntStateOf(currentQuarter) }
    var periodMenu by remember { mutableStateOf(false) }
    var dashboardSearch by remember { mutableStateOf("") }
    var dashboardFilterExpanded by remember { mutableStateOf(false) }
    var dashboardTargetFilter by remember { mutableStateOf("الكل") }
    var dashboardSort by remember { mutableStateOf("الترتيب الحالي") }
    val dashboardListState = rememberLazyListState()
    val dashboardScrollScope = rememberCoroutineScope()
    val visibleDashboardProducts = dashboardProducts.filter { product ->
        (dashboardSearch.isBlank() || product.contains(dashboardSearch, true)) &&
        (dashboardTargetFilter == "الكل" || (dashboardTargetFilter == "مسجل" && prefs.contains("product_$product:amount")) || (dashboardTargetFilter == "غير مسجل" && !prefs.contains("product_$product:amount")))
    }.let { rows -> when(dashboardSort) { "الاسم" -> rows.sortedBy { it.lowercase() }; "المحقق الأعلى" -> rows.sortedByDescending { achievedAmountForProduct(context, it, selectedPeriod.takeIf { p -> p != 0 }) }; else -> rows } }
    val periodLabel = if (selectedPeriod == 0) "إجمالي السنة" else "الربع $selectedPeriod"
    LazyColumn(state = dashboardListState, modifier = modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.Start, verticalAlignment = Alignment.CenterVertically) {
                Box {
                    OutlinedButton(onClick = { periodMenu = true }) { Text("المحقق: $periodLabel  ▾") }
                    DropdownMenu(expanded = periodMenu, onDismissRequest = { periodMenu = false }) {
                        listOf(1, 2, 3, 4, 0).forEach { period ->
                            DropdownMenuItem(text = { Text(if (period == 0) "إجمالي السنة" else "الربع $period") }, onClick = { selectedPeriod = period; periodMenu = false })
                        }
                    }
                }
            }
            Text("لوحة الأداء", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(vertical = 12.dp))
            Text("متابعة المستهدفات والمحقق والمتبقي لكل منتج — $periodLabel ${java.time.LocalDate.now().year}", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
            TargetProListTools(dashboardSearch,{dashboardSearch=it},"ابحث باسم المنتج",onFilterClick={dashboardFilterExpanded=!dashboardFilterExpanded},sortOptions=listOf("الترتيب الحالي","الاسم","المحقق الأعلى"),onSortSelected={dashboardSort=it},onScrollToTop={dashboardScrollScope.launch{dashboardListState.animateScrollToItem(0)}},onScrollToEnd={dashboardScrollScope.launch{dashboardListState.animateScrollToItem((visibleDashboardProducts.size+1).coerceAtLeast(0))}})
            if(dashboardFilterExpanded) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(6.dp)){listOf("الكل","مسجل","غير مسجل").forEach{choice->FilterChip(selected=dashboardTargetFilter==choice,onClick={dashboardTargetFilter=choice},label={Text(choice)})}}
        }
        item {
            if (attentionInstallments.isNotEmpty() || attentionTasks.isNotEmpty()) {
                Card(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text("تنبيهات المتابعة", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Text("أقساط تحتاج متابعة: ${attentionInstallments.size} • مهام مستحقة: ${attentionTasks.size}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 3.dp))
                        attentionInstallments.take(3).forEach { row ->
                            Text("${row[0]} • ${row[4]} • ${row[3]} جنيه • ${targetProDisplayDate(row[2])}", style = MaterialTheme.typography.bodySmall, color = if (row[4] == "متأخر") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 5.dp))
                        }
                        attentionTasks.take(3).forEach { row ->
                            Text("مهمة: ${row[0]} • ${row[3]} • ${targetProDisplayDate(row[1])}", style = MaterialTheme.typography.bodySmall, color = if (row[3] == "متأخرة") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 5.dp))
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (attentionInstallments.isNotEmpty()) OutlinedButton(onClick = onOpenInstallments, modifier = Modifier.weight(1f)) { Text("متابعة الأقساط") }
                            if (attentionTasks.isNotEmpty()) OutlinedButton(onClick = onOpenTasks, modifier = Modifier.weight(1f)) { Text("متابعة المهام") }
                        }
                    }
                }
            }
        }
        items(visibleDashboardProducts.size) { index ->
            val product = visibleDashboardProducts[index]
            val key = "product_$product:"
            val countBased = product == "العملاء الجدد" || product == "بطاقات الائتمان"
            val unit = when (product) { "العملاء الجدد" -> "عميل"; "بطاقات الائتمان" -> "بطاقة"; else -> "جنيه" }
            val amount = parseLocalizedDouble(prefs.getString(key + "amount", "") ?: "") ?: 0.0
            val mode = prefs.getString(key + "mode", "الربع الأول") ?: "الربع الأول"
            val q1 = parseLocalizedDouble(prefs.getString(key + "q1", "25") ?: "25") ?: 25.0
            val q2 = parseLocalizedDouble(prefs.getString(key + "q2", "25") ?: "25") ?: 25.0
            val q3 = parseLocalizedDouble(prefs.getString(key + "q3", "25") ?: "25") ?: 25.0
            val q4 = parseLocalizedDouble(prefs.getString(key + "q4", "25") ?: "25") ?: 25.0
            val basePercent = parseLocalizedDouble(prefs.getString(key + "basePercent", "") ?: "") ?: 0.0
            val annual = if (mode == "الشهر الأول" && basePercent > 0) amount * 100.0 / basePercent else if (q1 > 0) amount * 100.0 / q1 else 0.0
            val annualTarget = if (countBased) kotlin.math.round(annual) else annual
            val quarterPercent = when (selectedPeriod) { 1 -> q1; 2 -> q2; 3 -> q3; 4 -> q4; else -> 100.0 }
            val target = if (selectedPeriod == 0) annualTarget else annualTarget * quarterPercent / 100.0
            val quarterMonths = if (selectedPeriod in 1..4) {
                val firstMonthIndex = (selectedPeriod - 1) * 3
                (0..2).map { monthOffset ->
                    val stored = prefs.getString(key + "m" + (firstMonthIndex + monthOffset + 1), null)
                    val parsed = stored?.let { parseLocalizedDouble(it) }
                    parsed ?: if (countBased) {
                        val whole = kotlin.math.round(target).toInt()
                        when (monthOffset) { 0 -> (whole / 3).toDouble(); 1 -> (whole / 3).toDouble(); else -> (whole - (whole / 3) * 2).toDouble() }
                    } else target / 3.0
                }
            } else emptyList()
            val achievedValue = achievedAmountForProduct(context, product, selectedPeriod.takeIf { it != 0 })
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
            var expanded by remember(product) { mutableStateOf(false) }
            Card(Modifier.fillMaxWidth().padding(bottom = 9.dp).clickable { expanded = !expanded },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)) {
                Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(product, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                        Text(if (target > 0) "${String.format(java.util.Locale.US, "%.1f", percent)}%" else "لم يسجل بعد",
                            color = if (percent >= 100) Color(0xFF16834A) else MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Bold)
                    }
                    Box(Modifier.fillMaxWidth().padding(top = 8.dp).height(8.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(20.dp))) {
                        Box(Modifier.fillMaxWidth(progress).height(8.dp).background(Brush.horizontalGradient(listOf(Color(0xFF39B8C5), Color(0xFF2479E8), Color(0xFF155EEF))), RoundedCornerShape(20.dp)))
                    }
                    if (expanded) {
                        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text("المستهدف", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                                Text("${englishNumber(target)} $unit", fontWeight = FontWeight.Bold)
                            }
                            Column(Modifier.weight(1f)) {
                                Text("المحقق", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                                Text("${englishNumber(achieved)} $unit", color = Color(0xFF16834A), fontWeight = FontWeight.Bold)
                            }
                        }
                        if (selectedPeriod in 1..4) {
                            Text("توزيع مستهدف الربع على الشهور:", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                            quarterMonths.forEachIndexed { monthOffset, monthTarget ->
                                Text("الشهر ${(selectedPeriod - 1) * 3 + monthOffset + 1}: ${englishNumber(monthTarget)} $unit", fontSize = 12.sp)
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("المتبقي: ${englishNumber(remaining)} $unit", fontSize = 13.sp)
                            Text("نسبة التحقيق: ${String.format(java.util.Locale.US, "%.1f", percent)}%", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (percent > 100) Text("تجاوزت المستهدف بنسبة ${String.format(java.util.Locale.US, "%.1f", percent - 100)}% 🎉", color = Color(0xFF16834A), fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 7.dp))
                        Text(milestone, color = if (percent >= 100) Color(0xFF16834A) else MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
                    }
                    Text(if (expanded) "اضغط لإخفاء التفاصيل" else "اضغط لعرض التفاصيل", fontSize = 10.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 5.dp))
                }
            }
        }
        item {
            val incentivePrefs = context.getSharedPreferences("target_pro_incentives", android.content.Context.MODE_PRIVATE)
            val salesRate = parseLocalizedDouble(incentivePrefs.getString("rewardPerMillion_المبيعات",
                incentivePrefs.getString("rewardPerMillion_القروض المضمونة", incentivePrefs.getString("rewardPerMillion_القروض غير المضمونة", incentivePrefs.getString("rewardPerMillion_القروض متناهية الصغر", "6000")))).orEmpty()) ?: 6000.0
            val depositsRate = parseLocalizedDouble(incentivePrefs.getString("rewardPerMillion_الودائع",
                incentivePrefs.getString("rewardPerMillion_الودائع والشهادات", "5000")).orEmpty()) ?: 5000.0
            val cardsRate = parseLocalizedDouble(incentivePrefs.getString("rewardPerMillion_بطاقات الائتمان", "0").orEmpty()) ?: 0.0
            val salesActual = achievedAmountForIncentiveGroupByAttribution(context, "المبيعات", "كل الموظفين", "كل الفروع", currentQuarter)
            val depositsActual = achievedAmountForIncentiveGroupByAttribution(context, "الودائع", "كل الموظفين", "كل الفروع", currentQuarter)
            val cardsActual = achievedAmountForIncentiveGroupByAttribution(context, "بطاقات الائتمان", "كل الموظفين", "كل الفروع", currentQuarter)
            val quarterIncentive = salesActual * salesRate / 1_000_000.0 + depositsActual * depositsRate / 1_000_000.0 + cardsActual * cardsRate
            Card(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 18.dp), shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.fillMaxWidth().padding(18.dp)) {
                    Text("إجمالي حافز الربع $currentQuarter", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                    Text("${englishNumber(quarterIncentive)} جنيه", fontSize = 27.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary)
                    Text("من المبيعات والودائع والبطاقات الصادرة فقط — الإنجازات الفعلية", fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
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
