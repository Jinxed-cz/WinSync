package com.example.backup

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import com.example.BackupApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Event-driven ConnectivityManager callback that watches for Wi-Fi or Ethernet
 * connection events with zero polling and zero idle battery consumption.
 */
object HomeNetworkMonitor {

    private var callback: ConnectivityManager.NetworkCallback? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Synchronized
    fun sync(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return

        if (!enabled) {
            callback?.let { existing ->
                runCatching { cm.unregisterNetworkCallback(existing) }
            }
            callback = null
            return
        }

        if (callback != null) return

        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()

        val newCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                scope.launch {
                    handleNetworkConnected(appContext)
                }
            }
        }

        val registered = runCatching {
            cm.registerNetworkCallback(request, newCallback)
            true
        }.getOrDefault(false)

        if (registered) {
            callback = newCallback
        }
    }

    private suspend fun handleNetworkConnected(context: Context) {
        val app = context.applicationContext as? BackupApplication ?: return
        val settings = app.container.settingsRepository.getSnapshot()
        if (!settings.backupOnNetworkConnect || !settings.isPcConfigured) return

        val now = System.currentTimeMillis()
        val cooldownMs = settings.networkBackupCooldownMinutes * 60_000L
        if (settings.lastNetworkTriggerAt > 0L && (now - settings.lastNetworkTriggerAt) < cooldownMs) {
            return
        }

        BackupScheduler.enqueueNetworkTriggeredBackup(context, settings)
    }
}
