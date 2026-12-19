package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.backupSettingsStore: DataStore<Preferences> by preferencesDataStore(name = "pc_zaloha_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val PC_HOST = stringPreferencesKey("pc_host")
        val SHARE_NAME = stringPreferencesKey("share_name")
        val USERNAME = stringPreferencesKey("username")
        val PASSWORD_ENC = stringPreferencesKey("password_enc")
        val DOMAIN = stringPreferencesKey("domain")
        val PORT = intPreferencesKey("port")
        val DEVICE_FOLDER = stringPreferencesKey("device_folder")
        val SORT_YEAR_MONTH = booleanPreferencesKey("sort_year_month")
        val PRESERVE_SUBFOLDERS = booleanPreferencesKey("preserve_subfolders")
        val REQUIRE_SIGNING = booleanPreferencesKey("require_signing")
        val ENABLED_CATEGORIES = stringSetPreferencesKey("enabled_categories")
        val AUTO_BACKUP_ENABLED = booleanPreferencesKey("auto_backup_enabled")
        val SCHEDULE_HOUR = intPreferencesKey("schedule_hour")
        val SCHEDULE_MINUTE = intPreferencesKey("schedule_minute")
        val SCHEDULE_DAYS = stringSetPreferencesKey("schedule_days")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val CHARGING_ONLY = booleanPreferencesKey("charging_only")
        val BATTERY_NOT_LOW = booleanPreferencesKey("battery_not_low")
        val KEEP_ALIVE_ENABLED = booleanPreferencesKey("keep_alive_enabled")
        val BATTERY_ECO_MODE = booleanPreferencesKey("battery_eco_mode")
        val AUTO_START_ON_BOOT = booleanPreferencesKey("auto_start_on_boot")
        val BACKUP_ON_NETWORK_CONNECT = booleanPreferencesKey("backup_on_network_connect")
        val NETWORK_BACKUP_COOLDOWN_MIN = intPreferencesKey("network_backup_cooldown_min")
        val LAST_NETWORK_TRIGGER_AT = longPreferencesKey("last_network_trigger_at")
        val GUIDE_STEPS = stringSetPreferencesKey("guide_steps")
        val LAST_TEST_TS = longPreferencesKey("last_test_ts")
        val LAST_TEST_OK = booleanPreferencesKey("last_test_ok")
        val LAST_TEST_MSG = stringPreferencesKey("last_test_msg")
    }

    val settingsFlow: Flow<BackupSettings> = context.backupSettingsStore.data.map { prefs ->
        val encPass = prefs[Keys.PASSWORD_ENC].orEmpty()
        val daysRaw = prefs[Keys.SCHEDULE_DAYS]
        val parsedDays = daysRaw?.mapNotNull { it.toIntOrNull() }?.toSet()
            ?.takeIf { it.isNotEmpty() }
            ?: setOf(1, 2, 3, 4, 5, 6, 7)

        BackupSettings(
            pcHost = prefs[Keys.PC_HOST].orEmpty(),
            shareName = prefs[Keys.SHARE_NAME] ?: "ZalohyTelefonu",
            username = prefs[Keys.USERNAME].orEmpty(),
            password = if (encPass.isNotEmpty()) CryptoHelper.decrypt(encPass) else "",
            domain = prefs[Keys.DOMAIN].orEmpty(),
            port = prefs[Keys.PORT] ?: 445,
            deviceFolderName = prefs[Keys.DEVICE_FOLDER] ?: BackupSettings.defaultDeviceFolderName(),
            sortByYearMonth = prefs[Keys.SORT_YEAR_MONTH] ?: true,
            preserveSubfolders = prefs[Keys.PRESERVE_SUBFOLDERS] ?: false,
            requireSmbSigning = prefs[Keys.REQUIRE_SIGNING] ?: false,
            enabledCategories = prefs[Keys.ENABLED_CATEGORIES] ?: setOf(
                FileCategory.PHOTOS.id,
                FileCategory.VIDEOS.id,
                FileCategory.DOCUMENTS.id
            ),
            autoBackupEnabled = prefs[Keys.AUTO_BACKUP_ENABLED] ?: false,
            scheduleHour = prefs[Keys.SCHEDULE_HOUR] ?: 2,
            scheduleMinute = prefs[Keys.SCHEDULE_MINUTE] ?: 30,
            scheduleDays = parsedDays,
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: true,
            chargingOnly = prefs[Keys.CHARGING_ONLY] ?: false,
            batteryNotLow = prefs[Keys.BATTERY_NOT_LOW] ?: true,
            keepAliveEnabled = prefs[Keys.KEEP_ALIVE_ENABLED] ?: true,
            batteryEcoMode = prefs[Keys.BATTERY_ECO_MODE] ?: true,
            autoStartOnBoot = prefs[Keys.AUTO_START_ON_BOOT] ?: true,
            backupOnNetworkConnect = prefs[Keys.BACKUP_ON_NETWORK_CONNECT] ?: false,
            networkBackupCooldownMinutes = prefs[Keys.NETWORK_BACKUP_COOLDOWN_MIN] ?: 60,
            lastNetworkTriggerAt = prefs[Keys.LAST_NETWORK_TRIGGER_AT] ?: 0L,
            completedGuideSteps = prefs[Keys.GUIDE_STEPS] ?: emptySet(),
            lastTestTimestamp = prefs[Keys.LAST_TEST_TS] ?: 0L,
            lastTestSuccess = prefs[Keys.LAST_TEST_OK] ?: false,
            lastTestMessage = prefs[Keys.LAST_TEST_MSG].orEmpty()
        )
    }

    suspend fun getSnapshot(): BackupSettings = settingsFlow.first()

    suspend fun savePcConnection(
        pcHost: String,
        shareName: String,
        username: String,
        password: String,
        domain: String,
        port: Int,
        deviceFolderName: String,
        requireSmbSigning: Boolean
    ) {
        val encryptedPassword = if (password.isNotEmpty()) CryptoHelper.encrypt(password) else ""
        context.backupSettingsStore.edit { prefs ->
            prefs[Keys.PC_HOST] = pcHost.trim()
            prefs[Keys.SHARE_NAME] = shareName.trim().trim('\\', '/')
            prefs[Keys.USERNAME] = username.trim()
            prefs[Keys.PASSWORD_ENC] = encryptedPassword
            prefs[Keys.DOMAIN] = domain.trim()
            prefs[Keys.PORT] = port.coerceIn(1, 65535)
            prefs[Keys.DEVICE_FOLDER] = BackupSettings.sanitizeWindowsSegment(deviceFolderName)
                .ifBlank { BackupSettings.defaultDeviceFolderName() }
            prefs[Keys.REQUIRE_SIGNING] = requireSmbSigning
        }
    }

    suspend fun updateConnectionTestResult(success: Boolean, message: String) {
        context.backupSettingsStore.edit { prefs ->
            prefs[Keys.LAST_TEST_TS] = System.currentTimeMillis()
            prefs[Keys.LAST_TEST_OK] = success
            prefs[Keys.LAST_TEST_MSG] = message
        }
    }

    suspend fun toggleCategory(categoryId: String, enabled: Boolean) {
        context.backupSettingsStore.edit { prefs ->
            val current = (prefs[Keys.ENABLED_CATEGORIES] ?: setOf(
                FileCategory.PHOTOS.id,
                FileCategory.VIDEOS.id,
                FileCategory.DOCUMENTS.id
            )).toMutableSet()
            if (enabled) current.add(categoryId) else current.remove(categoryId)
            prefs[Keys.ENABLED_CATEGORIES] = current
        }
    }

    suspend fun setSortByYearMonth(enabled: Boolean) {
        context.backupSettingsStore.edit { prefs ->
            prefs[Keys.SORT_YEAR_MONTH] = enabled
        }
    }

    suspend fun setPreserveSubfolders(enabled: Boolean) {
        context.backupSettingsStore.edit { prefs ->
            prefs[Keys.PRESERVE_SUBFOLDERS] = enabled
        }
    }

    suspend fun updateSchedule(
        enabled: Boolean,
        hour: Int,
        minute: Int,
        days: Set<Int>,
        wifiOnly: Boolean,
        chargingOnly: Boolean,
        batteryNotLow: Boolean
    ) {
        context.backupSettingsStore.edit { prefs ->
            prefs[Keys.AUTO_BACKUP_ENABLED] = enabled
            prefs[Keys.SCHEDULE_HOUR] = hour.coerceIn(0, 23)
            prefs[Keys.SCHEDULE_MINUTE] = minute.coerceIn(0, 59)
            prefs[Keys.SCHEDULE_DAYS] = days.ifEmpty { setOf(1, 2, 3, 4, 5, 6, 7) }
                .map { it.toString() }.toSet()
            prefs[Keys.WIFI_ONLY] = wifiOnly
            prefs[Keys.CHARGING_ONLY] = chargingOnly
            prefs[Keys.BATTERY_NOT_LOW] = batteryNotLow
        }
    }

    suspend fun toggleGuideStep(stepId: String) {
        context.backupSettingsStore.edit { prefs ->
            val current = (prefs[Keys.GUIDE_STEPS] ?: emptySet()).toMutableSet()
            if (!current.add(stepId)) current.remove(stepId)
            prefs[Keys.GUIDE_STEPS] = current
        }
    }

    suspend fun setKeepAliveEnabled(enabled: Boolean) {
        context.backupSettingsStore.edit { prefs ->
            prefs[Keys.KEEP_ALIVE_ENABLED] = enabled
        }
    }

    suspend fun setBatteryEcoMode(enabled: Boolean) {
        context.backupSettingsStore.edit { prefs ->
            prefs[Keys.BATTERY_ECO_MODE] = enabled
        }
    }

    suspend fun setAutoStartOnBoot(enabled: Boolean) {
        context.backupSettingsStore.edit { prefs ->
            prefs[Keys.AUTO_START_ON_BOOT] = enabled
        }
    }

    suspend fun setBackupOnNetworkConnect(enabled: Boolean) {
        context.backupSettingsStore.edit { prefs ->
            prefs[Keys.BACKUP_ON_NETWORK_CONNECT] = enabled
        }
    }

    suspend fun setNetworkBackupCooldownMinutes(minutes: Int) {
        context.backupSettingsStore.edit { prefs ->
            prefs[Keys.NETWORK_BACKUP_COOLDOWN_MIN] = minutes.coerceIn(15, 720)
        }
    }

    suspend fun markNetworkTriggerNow(timestampMs: Long = System.currentTimeMillis()) {
        context.backupSettingsStore.edit { prefs ->
            prefs[Keys.LAST_NETWORK_TRIGGER_AT] = timestampMs
        }
    }
}
