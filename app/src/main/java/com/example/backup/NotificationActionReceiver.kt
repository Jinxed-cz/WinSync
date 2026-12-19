package com.example.backup

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Handles the quick "Zálohovat nyní" action button directly from the top status notification
 * without starting a permanent foreground service.
 */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == StatusNotificationHelper.ACTION_TRIGGER_BACKUP) {
            BackupScheduler.enqueueManualBackup(context.applicationContext)
        }
    }
}
