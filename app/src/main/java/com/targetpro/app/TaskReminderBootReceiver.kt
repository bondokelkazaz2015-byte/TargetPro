package com.targetpro.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class TaskReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            rescheduleOpenTaskReminders(context)
            rescheduleOpenInstallmentReminders(context)
        }
    }
}
