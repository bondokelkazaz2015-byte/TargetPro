package com.targetpro.app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun parseTaskDueDate(value: String): LocalDate? {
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
    val triggerAt = date.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    if (triggerAt <= System.currentTimeMillis()) return
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val intent = Intent(context, TaskReminderReceiver::class.java).apply {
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

fun cancelTaskReminder(context: Context, id: String) {
    val intent = Intent(context, TaskReminderReceiver::class.java)
    val pending = PendingIntent.getBroadcast(
        context, id.hashCode(), intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
    (context.getSystemService(Context.ALARM_SERVICE) as AlarmManager).cancel(pending)
    pending.cancel()
}
