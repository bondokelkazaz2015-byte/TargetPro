package com.targetpro.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

class TaskReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "target_pro_task_reminders"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "تنبيهات المهام", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "تذكير بمواعيد متابعة المهام"
                }
            )
        }
        val title = intent.getStringExtra("task_title").orEmpty().ifBlank { "مهمة متابعة" }
        val due = intent.getStringExtra("task_due").orEmpty()
        val isInstallment = intent.getStringExtra("reminder_type") == "installment"
        val installmentOverdue = isInstallment && (try { java.time.LocalDate.parse(due).isBefore(java.time.LocalDate.now()) } catch (_: Exception) { false })
        val taskOverdue = !isInstallment && (parseTaskDueDate(due)?.isBefore(java.time.LocalDate.now()) == true)
        val contentTitle = if (installmentOverdue) "قسط متأخر: $title" else if (isInstallment) "قسط مستحق: $title" else if (taskOverdue) "مهمة متأخرة: $title" else "موعد متابعة: $title"
        val contentText = if (isInstallment) {
            val remaining = intent.getDoubleExtra("installment_remaining", 0.0)
            "قسط مستحق بتاريخ ${targetProDisplayDate(due)} • المتبقي: ${String.format(java.util.Locale.US, "%.2f", remaining)} جنيه"
        } else if (due.isBlank()) "لديك مهمة مستحقة اليوم." else "موعد المهمة اليوم: ${targetProDisplayDate(due)}"
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(context, channelId)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(context)
        }.setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(contentTitle)
            .setContentText(contentText)
            .setAutoCancel(true)
            .build()
        manager.notify(intent.getIntExtra("task_id", title.hashCode()), notification)
        val reminderId = intent.getStringExtra("reminder_id").orEmpty()
        if (isInstallment) {
            val remaining = intent.getDoubleExtra("installment_remaining", 0.0)
            val dueDate = try { java.time.LocalDate.parse(due) } catch (_: Exception) { null }
            if (reminderId.isNotBlank() && dueDate != null && remaining > 0.004) {
                scheduleInstallmentReminder(context, reminderId, title, dueDate, remaining)
            }
        } else if (reminderId.isNotBlank()) {
            scheduleTaskReminder(context, reminderId, title, due)
        }
    }
}
