package com.example.backup

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.BackupApplication
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.first

/**
 * Builds and posts the silent ongoing status notification at the top of the
 * notification shade without needing a continuously running background process.
 */
object StatusNotificationHelper {
    const val NOTIFICATION_ID = 1000
    const val ACTION_TRIGGER_BACKUP = "com.example.action.TRIGGER_BACKUP_FROM_NOTIFICATION"

    suspend fun refreshFromAppState(context: Context): Notification? {
        val app = context.applicationContext as? BackupApplication ?: return null
        val settings = app.container.settingsRepository.getSnapshot()
        if (!settings.keepAliveEnabled) {
            cancel(context)
            return null
        }

        val latestRun = runCatching {
            app.container.backupRepository.latestBackupRun.first()
        }.getOrNull()

        val onLocalNetwork = NetworkScanner.isOnWifi(context)
        val title = buildString {
            append("PC Záloha • ")
            when {
                !settings.isPcConfigured -> append("Čeká na nastavení PC")
                !onLocalNetwork -> append("Čeká na domácí síť")
                settings.autoBackupEnabled -> append("Úsporně aktivní")
                else -> append("Připraveno")
            }
        }

        val parts = mutableListOf<String>()
        if (settings.autoBackupEnabled) {
            val nextMs = BackupScheduler.computeNextRunTimestamp(
                settings.scheduleHour,
                settings.scheduleMinute,
                settings.scheduleDays
            )
            parts.add("Další záloha: ${FileClassifier.formatDateTimeCs(nextMs)}")
        } else {
            parts.add("Automatická záloha vypnuta")
        }
        if (latestRun != null) {
            val statusLabel = when (latestRun.status) {
                "SUCCESS" -> "OK"
                "PARTIAL" -> "Částečně"
                "CANCELLED" -> "Přerušeno"
                else -> "Chyba"
            }
            parts.add("Poslední: ${FileClassifier.formatDateTimeCs(latestRun.finishedAt)} ($statusLabel)")
        } else if (settings.isPcConfigured) {
            parts.add("Cíl: ${settings.sanitizedDeviceFolder}")
        }

        val notification = build(
            context = context,
            title = title,
            text = parts.joinToString("\n"),
            progressCurrent = 0,
            progressMax = 0,
            isRunningBackup = false
        )
        post(context, notification)
        return notification
    }

    fun build(
        context: Context,
        title: String,
        text: String,
        progressCurrent: Int,
        progressMax: Int,
        isRunningBackup: Boolean
    ): Notification {
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val backupIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_TRIGGER_BACKUP
        }
        val backupPendingIntent = PendingIntent.getBroadcast(
            context,
            1,
            backupIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, BackupApplication.STATUS_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text.lineSequence().firstOrNull().orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(contentPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .apply {
                if (isRunningBackup) {
                    if (progressMax > 0) {
                        setProgress(progressMax, progressCurrent, false)
                    } else {
                        setProgress(0, 0, true)
                    }
                } else {
                    addAction(
                        android.R.drawable.ic_menu_upload,
                        context.getString(R.string.notification_action_backup_now),
                        backupPendingIntent
                    )
                }
            }
            .build()
    }

    fun post(context: Context, notification: Notification) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            manager.notify(NOTIFICATION_ID, notification)
        }
    }

    fun postProgress(
        context: Context,
        title: String,
        text: String,
        progressCurrent: Int,
        progressMax: Int
    ) {
        post(
            context,
            build(
                context = context,
                title = title,
                text = text,
                progressCurrent = progressCurrent,
                progressMax = progressMax,
                isRunningBackup = true
            )
        )
    }

    fun cancel(context: Context) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            manager.cancel(NOTIFICATION_ID)
        }
    }
}
