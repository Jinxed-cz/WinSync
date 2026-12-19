package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.example.ui.AppContainer
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.security.Security

class BackupApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        registerBouncyCastle()
        createNotificationChannel()
        container = AppContainer(this)
    }

    private fun registerBouncyCastle() {
        runCatching {
            val existing = Security.getProvider(BouncyCastleProvider.PROVIDER_NAME)
            if (existing != null) {
                Security.removeProvider(BouncyCastleProvider.PROVIDER_NAME)
            }
            Security.insertProviderAt(BouncyCastleProvider(), 1)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                BACKUP_CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_channel_desc)
            }
            val statusChannel = NotificationChannel(
                STATUS_CHANNEL_ID,
                getString(R.string.notification_status_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notification_status_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
            manager.createNotificationChannel(statusChannel)
        }
    }

    companion object {
        const val BACKUP_CHANNEL_ID = "pc_zaloha_channel"
        const val STATUS_CHANNEL_ID = "pc_zaloha_status_channel"
    }
}
