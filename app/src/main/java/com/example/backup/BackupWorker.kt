package com.example.backup

import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.example.BackupApplication
import com.example.R
import com.example.data.ActiveBackupProgress

class BackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo {
        return createForegroundInfo(applicationContext.getString(R.string.notification_backup_running), 0, 0)
    }

    override suspend fun doWork(): Result {
        val app = applicationContext as BackupApplication
        val settings = app.container.settingsRepository.getSnapshot()

        val isPeriodic = tags.contains(BackupScheduler.PERIODIC_WORK_NAME)
        val isNetworkTrigger = tags.contains(BackupScheduler.NETWORK_TRIGGER_WORK_NAME)
        if (isPeriodic && !BackupScheduler.isTodayAllowed(settings.scheduleDays)) {
            return Result.success()
        }

        if (isNetworkTrigger) {
            if (!settings.backupOnNetworkConnect || !settings.isPcConfigured) {
                return Result.success()
            }
            // Silently verify that this Wi-Fi/Ethernet actually reaches our home PC
            val reachable = NetworkScanner.probeHostPort(
                context = applicationContext,
                host = settings.pcHost.trim(),
                port = settings.port,
                timeoutMs = 1500
            )
            if (!reachable) {
                return Result.success()
            }
            app.container.settingsRepository.markNetworkTriggerNow()
        }

        runCatching { setForeground(createForegroundInfo(applicationContext.getString(R.string.notification_backup_running), 0, 0)) }

        val triggerType = when {
            isPeriodic -> "AUTO"
            isNetworkTrigger -> "NETWORK"
            else -> "MANUAL"
        }

        app.container.activeBackupProgress.value = ActiveBackupProgress(
            isRunning = true,
            phaseText = "Připravuji zálohu…"
        )

        return try {
            val result = app.container.smbBackupEngine.runBackup(
                settings = settings,
                triggerType = triggerType
            ) { progress ->
                app.container.activeBackupProgress.value = progress
                val hasBytes = progress.totalBytesToUpload > 0L
                val speedText = FileClassifier.formatSpeed(progress.speedBytesPerSec)
                val etaText = if (hasBytes) FileClassifier.formatEtaCs(progress.etaSeconds) else progress.phaseText
                val noteTitle = if (hasBytes) "PC Záloha • ${progress.percent} %" else "PC Záloha • Probíhá záloha"
                val noteText = buildList {
                    add(etaText)
                    if (speedText.isNotEmpty()) add(speedText)
                    if (progress.currentFileName.isNotBlank()) add(progress.currentFileName)
                }.joinToString(" • ")

                val barMax = if (hasBytes) 100 else progress.totalCount
                val barCur = if (hasBytes) progress.percent else progress.processedCount

                updateProgressNotification(noteText, barCur, barMax)
                if (settings.keepAliveEnabled) {
                    StatusNotificationHelper.postProgress(
                        context = applicationContext,
                        title = noteTitle,
                        text = noteText,
                        progressCurrent = barCur,
                        progressMax = barMax
                    )
                }
            }

            app.container.backupCompletionEvents.tryEmit(result)

            val shouldShowResult = !isNetworkTrigger || result.uploadedCount > 0 || result.status == "ERROR"
            if (shouldShowResult) {
                showCompletionNotification(
                    isError = result.status == "ERROR",
                    body = result.message
                )
            }

            if (result.status == "ERROR" && isPeriodic && runAttemptCount < 2) {
                Result.retry()
            } else {
                Result.success()
            }
        } finally {
            app.container.activeBackupProgress.value = ActiveBackupProgress(isRunning = false)
            if (settings.keepAliveEnabled) {
                if (settings.batteryEcoMode) {
                    StatusNotificationHelper.refreshFromAppState(applicationContext)
                } else {
                    KeepAliveService.startOrRefresh(applicationContext)
                }
            }
        }
    }

    private fun createForegroundInfo(text: String, progress: Int, max: Int): ForegroundInfo {
        val notification = buildProgressNotification(text, progress, max)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID_PROGRESS,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID_PROGRESS, notification)
        }
    }

    private fun buildProgressNotification(text: String, progress: Int, max: Int) =
        NotificationCompat.Builder(applicationContext, BackupApplication.BACKUP_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(applicationContext.getString(R.string.notification_backup_running))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply {
                if (max > 0) {
                    setProgress(max, progress, false)
                } else {
                    setProgress(0, 0, true)
                }
            }
            .build()

    private fun updateProgressNotification(text: String, progress: Int, max: Int) {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            manager.notify(NOTIFICATION_ID_PROGRESS, buildProgressNotification(text, progress, max))
        }
    }

    private fun showCompletionNotification(isError: Boolean, body: String) {
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val title = applicationContext.getString(
            if (isError) R.string.notification_backup_failed else R.string.notification_backup_done
        )
        val notification = NotificationCompat.Builder(applicationContext, BackupApplication.BACKUP_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .build()
        runCatching {
            manager.cancel(NOTIFICATION_ID_PROGRESS)
            manager.notify(NOTIFICATION_ID_RESULT, notification)
        }
    }

    companion object {
        private const val NOTIFICATION_ID_PROGRESS = 1001
        private const val NOTIFICATION_ID_RESULT = 1002
    }
}
