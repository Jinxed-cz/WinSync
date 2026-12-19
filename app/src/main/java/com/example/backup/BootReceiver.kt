package com.example.backup

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.BackupApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Restores scheduled WorkManager backups and the persistent status notification
 * after device reboot or app update.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val app = appContext as? BackupApplication ?: return@launch
                val settings = app.container.settingsRepository.getSnapshot()
                if (settings.autoStartOnBoot && settings.autoBackupEnabled) {
                    BackupScheduler.applySchedule(appContext, settings)
                }
                if (settings.autoStartOnBoot && settings.keepAliveEnabled) {
                    if (settings.batteryEcoMode) {
                        StatusNotificationHelper.refreshFromAppState(appContext)
                    } else {
                        KeepAliveService.startOrRefresh(appContext)
                    }
                }
                if (settings.backupOnNetworkConnect) {
                    HomeNetworkMonitor.sync(appContext, true)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
