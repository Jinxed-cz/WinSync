package com.example.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.example.data.BackupSettings
import java.util.Calendar
import java.util.concurrent.TimeUnit

object BackupScheduler {
    const val PERIODIC_WORK_NAME = "pc_zaloha_periodic_backup"
    const val IMMEDIATE_WORK_NAME = "pc_zaloha_manual_backup"
    const val NETWORK_TRIGGER_WORK_NAME = "pc_zaloha_network_backup"

    fun applySchedule(context: Context, settings: BackupSettings) {
        val workManager = WorkManager.getInstance(context)
        if (!settings.autoBackupEnabled) {
            workManager.cancelUniqueWork(PERIODIC_WORK_NAME)
            return
        }

        val initialDelayMs = computeNextDelayMillis(
            hour = settings.scheduleHour,
            minute = settings.scheduleMinute,
            allowedIsoDays = settings.scheduleDays
        )

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(
                if (settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
            )
            .setRequiresCharging(settings.chargingOnly)
            .setRequiresBatteryNotLow(settings.batteryNotLow)
            .build()

        val request = PeriodicWorkRequestBuilder<BackupWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .addTag(PERIODIC_WORK_NAME)
            .build()

        workManager.enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun enqueueManualBackup(context: Context) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setConstraints(constraints)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .addTag(IMMEDIATE_WORK_NAME)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancelActiveBackup(context: Context) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(IMMEDIATE_WORK_NAME)
        workManager.cancelUniqueWork(NETWORK_TRIGGER_WORK_NAME)
        // Stop an actively running periodic run without deleting future scheduled runs
        val future = workManager.getWorkInfosForUniqueWork(PERIODIC_WORK_NAME)
        future.addListener({
            runCatching {
                future.get()
                    .filter { it.state == WorkInfo.State.RUNNING }
                    .forEach { info -> workManager.cancelWorkById(info.id) }
            }
        }, androidx.core.content.ContextCompat.getMainExecutor(context))
    }

    fun enqueueNetworkTriggeredBackup(context: Context, settings: BackupSettings) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.UNMETERED)
            .setRequiresCharging(settings.chargingOnly)
            .setRequiresBatteryNotLow(settings.batteryNotLow)
            .build()
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setInitialDelay(15, TimeUnit.SECONDS) // Give DHCP/ARP a moment after joining LAN
            .setConstraints(constraints)
            .addTag(NETWORK_TRIGGER_WORK_NAME)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            NETWORK_TRIGGER_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun computeNextRunTimestamp(
        hour: Int,
        minute: Int,
        allowedIsoDays: Set<Int>,
        nowMs: Long = System.currentTimeMillis()
    ): Long {
        val validDays = allowedIsoDays.ifEmpty { setOf(1, 2, 3, 4, 5, 6, 7) }
        val candidate = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (candidate.timeInMillis <= nowMs + 10_000L) {
            candidate.add(Calendar.DAY_OF_YEAR, 1)
        }
        for (i in 0..7) {
            val isoDay = calendarDayToIso(candidate.get(Calendar.DAY_OF_WEEK))
            if (isoDay in validDays) {
                return candidate.timeInMillis
            }
            candidate.add(Calendar.DAY_OF_YEAR, 1)
        }
        return candidate.timeInMillis
    }

    fun computeNextDelayMillis(
        hour: Int,
        minute: Int,
        allowedIsoDays: Set<Int>,
        nowMs: Long = System.currentTimeMillis()
    ): Long {
        return (computeNextRunTimestamp(hour, minute, allowedIsoDays, nowMs) - nowMs).coerceAtLeast(60_000L)
    }

    fun isTodayAllowed(allowedIsoDays: Set<Int>, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (allowedIsoDays.isEmpty()) return true
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        return calendarDayToIso(cal.get(Calendar.DAY_OF_WEEK)) in allowedIsoDays
    }

    private fun calendarDayToIso(calendarDay: Int): Int {
        return when (calendarDay) {
            Calendar.MONDAY -> 1
            Calendar.TUESDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.THURSDAY -> 4
            Calendar.FRIDAY -> 5
            Calendar.SATURDAY -> 6
            Calendar.SUNDAY -> 7
            else -> 1
        }
    }
}
