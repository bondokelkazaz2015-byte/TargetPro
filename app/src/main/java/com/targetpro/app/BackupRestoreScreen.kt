package com.targetpro.app

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val backupPreferenceFiles = listOf(
    "target_pro_targets",
    "target_pro_achievements",
    "target_pro_incentives",
    "target_pro_crm",
    "target_pro_team",
    "target_pro_installments",
    "target_pro_tasks",
    "target_pro_audit",
    "target_pro_settings",
    "target_pro_security"
)

private fun buildBackup(context: Context): String {
    val root = JSONObject()
    root.put("format", "target-pro-backup")
    root.put("version", 1)
    root.put("createdAt", System.currentTimeMillis())
    val all = JSONObject()
    backupPreferenceFiles.forEach { fileName ->
        val values = context.getSharedPreferences(fileName, Context.MODE_PRIVATE).all
        val file = JSONObject()
        values.forEach { (key, value) ->
            val item = JSONObject()
            when (value) {
                is String -> item.put("type", "string").put("value", value)
                is Boolean -> item.put("type", "boolean").put("value", value)
                is Int -> item.put("type", "int").put("value", value)
                is Long -> item.put("type", "long").put("value", value)
                is Float -> item.put("type", "float").put("value", value.toDouble())
                is Set<*> -> {
                    item.put("type", "string_set")
                    item.put("value", JSONArray(value.filterIsInstance<String>()))
                }
                else -> return@forEach
            }
            file.put(key, item)
        }
        all.put(fileName, file)
    }
    root.put("preferences", all)
    return root.toString(2)
}

private fun restoreBackupData(context: Context, raw: String): Int {
    val root = JSONObject(raw)
    require(root.optString("format") == "target-pro-backup") { "ملف النسخة الاحتياطية غير صالح." }
    require(root.optInt("version") == 1) { "إصدار النسخة الاحتياطية غير مدعوم." }
    val all = root.optJSONObject("preferences") ?: error("ملف النسخة لا يحتوي على بيانات.")
    backupPreferenceFiles.forEach { name ->
        require(all.has(name)) { "النسخة غير مكتملة: $name" }
        val file = all.getJSONObject(name)
        file.keys().forEach { key ->
            val item = file.getJSONObject(key)
            require(item.has("type") && item.has("value")) { "بيانات غير صالحة داخل النسخة." }
            require(item.getString("type") in setOf("string", "boolean", "int", "long", "float", "string_set")) {
                "نوع بيانات غير مدعوم."
            }
        }
    }
    var restoredKeys = 0
    backupPreferenceFiles.forEach { name ->
        val file = all.getJSONObject(name)
        val editor = context.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear()
        file.keys().forEach { key ->
            val item = file.getJSONObject(key)
            when (item.getString("type")) {
                "string" -> editor.putString(key, item.getString("value"))
                "boolean" -> editor.putBoolean(key, item.getBoolean("value"))
                "int" -> editor.putInt(key, item.getInt("value"))
                "long" -> editor.putLong(key, item.getLong("value"))
                "float" -> editor.putFloat(key, item.getDouble("value").toFloat())
                "string_set" -> {
                    val array = item.getJSONArray("value")
                    val values = buildSet { for (i in 0 until array.length()) add(array.getString(i)) }
                    editor.putStringSet(key, values)
                }
            }
            restoredKeys++
        }
        check(editor.commit()) { "تعذر حفظ بيانات $name." }
    }
    return restoredKeys
}

private fun restoreBackup(context: Context, raw: String): Int {
    val root = JSONObject(raw)
    require(root.optString("format") == "target-pro-backup" && root.optInt("version") == 1) {
        "ملف النسخة الاحتياطية غير صالح أو غير مدعوم."
    }
    // Keep a complete snapshot so a failed restore never leaves half-restored data.
    val snapshot = buildBackup(context)
    return try {
        restoreBackupData(context, raw)
    } catch (restoreError: Exception) {
        try {
            restoreBackupData(context, snapshot)
        } catch (rollbackError: Exception) {
            throw IllegalStateException(
                "فشلت الاستعادة وتعذر إرجاع البيانات تلقائيًا. احتفظ بملف النسخة الأصلي ولا تغلق التطبيق.",
                rollbackError
            )
        }
        throw IllegalStateException(
            "لم تكتمل الاستعادة. تم إرجاع بيانات الهاتف إلى حالتها السابقة.",
            restoreError
        )
    }
}

@Composable
fun BackupRestoreScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var pendingBackup by remember { mutableStateOf<String?>(null) }
    var lastMessage by remember { mutableStateOf("احفظ نسخة احتياطية قبل تغيير الهاتف أو إعادة تثبيت التطبيق.") }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(buildBackup(context).toByteArray(Charsets.UTF_8))
                } ?: error("تعذر إنشاء ملف النسخة الاحتياطية.")
                lastMessage = "تم إنشاء النسخة الاحتياطية بنجاح."
                Toast.makeText(context, lastMessage, Toast.LENGTH_LONG).show()
            } catch (e: Exception) {
                lastMessage = "فشل إنشاء النسخة: ${e.message ?: "خطأ غير معروف"}"
                Toast.makeText(context, lastMessage, Toast.LENGTH_LONG).show()
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                    ?: error("تعذر قراءة الملف.")
                val root = JSONObject(raw)
                require(root.optString("format") == "target-pro-backup" && root.optInt("version") == 1) {
                    "هذا ليس ملف نسخة احتياطية صالحًا من Target Pro."
                }
                pendingBackup = raw
                showRestoreConfirm = true
            } catch (e: Exception) {
                lastMessage = "تعذر قراءة النسخة: ${e.message ?: "ملف غير صالح"}"
                Toast.makeText(context, lastMessage, Toast.LENGTH_LONG).show()
            }
        }
    }

    Column(modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("النسخ الاحتياطي والاستعادة", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            "تُحفظ بيانات البرنامج محليًا على الهاتف. أنشئ ملفًا خارجيًا واحتفظ به في مكان آمن.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("إنشاء نسخة احتياطية", style = MaterialTheme.typography.titleMedium)
                Text("تشمل المستهدفات والإنجازات والعملاء والأقساط والمهام والمنتجات والإعدادات وسجل التغييرات.")
                Button(
                    onClick = {
                        val name = "TargetPro-Backup-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json"
                        exportLauncher.launch(name)
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("إنشاء وحفظ نسخة احتياطية") }
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("استعادة نسخة احتياطية", style = MaterialTheme.typography.titleMedium)
                Text("الاستعادة تستبدل البيانات الحالية ببيانات الملف المختار. لا تنفذها إلا إذا كنت متأكدًا من الملف.")
                OutlinedButton(
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("اختيار ملف للاستعادة") }
            }
        }
        Text(lastMessage, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }

    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = { showRestoreConfirm = false; pendingBackup = null },
            title = { Text("تأكيد استعادة البيانات") },
            text = { Text("سيتم استبدال البيانات الحالية في Target Pro بالبيانات الموجودة في النسخة الاحتياطية. يفضّل إنشاء نسخة من بياناتك الحالية أولًا. هل تريد المتابعة؟") },
            confirmButton = {
                TextButton(onClick = {
                    val raw = pendingBackup
                    showRestoreConfirm = false
                    pendingBackup = null
                    if (raw != null) {
                        try {
                            val count = restoreBackup(context, raw)
                            lastMessage = "تمت استعادة البيانات. عدد الحقول المستعادة: $count. أعد فتح التطبيق لتحديث جميع الشاشات."
                            Toast.makeText(context, lastMessage, Toast.LENGTH_LONG).show()
                        } catch (e: Exception) {
                            lastMessage = "حدث خطأ أثناء الاستعادة: ${e.message ?: "خطأ غير معروف"}"
                            Toast.makeText(context, lastMessage, Toast.LENGTH_LONG).show()
                        }
                    }
                }) { Text("استعادة البيانات") }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirm = false; pendingBackup = null }) { Text("إلغاء") }
            }
        )
    }
}
