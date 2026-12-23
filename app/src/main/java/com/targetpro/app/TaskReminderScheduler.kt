package com.targetpro.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

fun parseTaskDueDate(value: String): LocalDate? {
    val clean = value.trim()
    val formats = listOf(
        DateTimeFormatter.ofPattern("d/M/yyyy"),
        DateTimeFormatter.ofPattern("dd/MM/yyyy"),
        DateTimeFormatter.ISO_LOCAL_DATE
    )
    return formats.firstNotNullOfOrNull { format ->
        try { LocalDate.parse(clean, format) } catch (_: Exception) { null }
    }
}

fun scheduleTaskReminder(context: Context, id: String, title: String, due: String) {
    val date = parseTaskDueDate(due) ?: return
    val dueAt = date.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val triggerAt = if (dueAt > System.currentTimeMillis()) dueAt else
        LocalDate.now().plusDays(1).atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val intent = Intent(context, TaskReminderReceiver::class.java).apply {
        putExtra("reminder_type", "task")
        putExtra("reminder_id", id)
        putExtra("task_id", id.hashCode())
        putExtra("task_title", title)
        putExtra("task_due", due)
    }
    val pending = PendingIntent.getBroadcast(
        context, id.hashCode(), intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
}

fun scheduleInstallmentReminder(context: Context, id: String, customer: String, dueDate: LocalDate, remaining: Double) {
    if (remaining <= 0.004) {
        cancelInstallmentReminder(context, id)
        return
    }
    val dueAt = dueDate.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val triggerAt = if (dueAt > System.currentTimeMillis()) dueAt else
        LocalDate.now().plusDays(1).atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val intent = Intent(context, TaskReminderReceiver::class.java).apply {
        putExtra("reminder_type", "installment")
        putExtra("reminder_id", id)
        putExtra("task_id", ("installment:$id").hashCode())
        putExtra("task_title", customer)
        putExtra("task_due", dueDate.toString())
        putExtra("installment_remaining", remaining)
    }
    val pending = PendingIntent.getBroadcast(
        context, ("installment:$id").hashCode(), intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
}

fun cancelInstallmentReminder(context: Context, id: String) {
    val intent = Intent(context, TaskReminderReceiver::class.java).apply {
        putExtra("reminder_type", "installment")
    }
    val pending = PendingIntent.getBroadcast(
        context, ("installment:$id").hashCode(), intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
    pending.cancel()
}

fun cancelTaskReminder(context: Context, id: String) {
    val intent = Intent(context, TaskReminderReceiver::class.java)
    val pending = PendingIntent.getBroadcast(
        context, id.hashCode(), intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
    pending.cancel()
}
