package com.example.backup

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Optional foreground service used only when the user explicitly disables eco mode
 * (useful on phones with aggressive OEM background killers).
 * Contains zero polling loops, zero timers, and zero wake locks.
 */
class KeepAliveService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf()
            return START_NOT_STICKY
        }

        val initialNotification = StatusNotificationHelper.build(
            context = this,
            title = getString(R.string.notification_keepalive_title),
            text = getString(R.string.notification_keepalive_loading),
            progressCurrent = 0,
            progressMax = 0,
            isRunningBackup = false
        )
        startAsForeground(initialNotification)

        val overrideTitle = intent?.getStringExtra(EXTRA_TITLE)
        val overrideText = intent?.getStringExtra(EXTRA_TEXT)
        val progressCurrent = intent?.getIntExtra(EXTRA_PROGRESS, 0) ?: 0
        val progressMax = intent?.getIntExtra(EXTRA_MAX, 0) ?: 0
        val isSyncing = intent?.getBooleanExtra(EXTRA_IS_SYNCING, false) ?: false

        if (overrideTitle != null && overrideText != null) {
            StatusNotificationHelper.post(
                this,
                StatusNotificationHelper.build(this, overrideTitle, overrideText, progressCurrent, progressMax, isSyncing)
            )
        } else {
            serviceScope.launch {
                val notification = StatusNotificationHelper.refreshFromAppState(applicationContext)
                if (notification == null) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }

        return START_STICKY
    }

    private fun startAsForeground(notification: Notification) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    StatusNotificationHelper.NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                )
            } else {
                startForeground(StatusNotificationHelper.NOTIFICATION_ID, notification)
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_START = "com.example.action.KEEPALIVE_START"
        private const val ACTION_STOP = "com.example.action.KEEPALIVE_STOP"

        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_TEXT = "extra_text"
        private const val EXTRA_PROGRESS = "extra_progress"
        private const val EXTRA_MAX = "extra_max"
        private const val EXTRA_IS_SYNCING = "extra_is_syncing"

        fun startOrRefresh(context: Context) {
            val intent = Intent(context, KeepAliveService::class.java).apply {
                action = ACTION_START
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }
        }

        fun updateProgress(
            context: Context,
            title: String,
            text: String,
            progressCurrent: Int,
            progressMax: Int,
            isSyncing: Boolean
        ) {
            StatusNotificationHelper.post(
                context,
                StatusNotificationHelper.build(
                    context = context,
                    title = title,
                    text = text,
                    progressCurrent = progressCurrent,
                    progressMax = progressMax,
                    isRunningBackup = isSyncing
                )
            )
        }

        fun stopKeepNotification(context: Context) {
            val intent = Intent(context, KeepAliveService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching {
                context.startService(intent)
            }
        }
    }
}
