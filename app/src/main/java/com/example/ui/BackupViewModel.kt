package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.backup.BackupScheduler
import com.example.backup.BackgroundHealthStatus
import com.example.backup.BatteryOptimizationHelper
import com.example.backup.DiscoveredHost
import com.example.backup.FileClassifier
import com.example.backup.HomeNetworkMonitor
import com.example.backup.KeepAliveService
import com.example.backup.NetworkScanner
import com.example.backup.StatusNotificationHelper
import com.example.data.ActiveBackupProgress
import com.example.data.BackupSettings
import com.example.data.ConnectionTestResult
import com.example.data.db.BackupRunEntity
import com.example.data.db.SourceFolderEntity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class NetworkStatus(
    val isWifi: Boolean = false,
    val localIp: String? = null,
    val localNetworkGranted: Boolean = true
)

data class BackupDashboardUiState(
    val settings: BackupSettings = BackupSettings(),
    val folders: List<SourceFolderEntity> = emptyList(),
    val backupRuns: List<BackupRunEntity> = emptyList(),
    val latestRun: BackupRunEntity? = null,
    val syncedFileCount: Int = 0,
    val syncedTotalBytes: Long = 0L,
    val networkStatus: NetworkStatus = NetworkStatus(),
    val backgroundHealth: BackgroundHealthStatus = BackgroundHealthStatus()
)

class BackupViewModel(
    application: Application,
    private val container: AppContainer
) : AndroidViewModel(application) {

    private val _networkStatus = MutableStateFlow(readNetworkStatus())
    private val _backgroundHealth = MutableStateFlow(readBackgroundHealth())
    val activeProgress: StateFlow<ActiveBackupProgress> = container.activeBackupProgress.asStateFlow()

    private val _testResult = MutableStateFlow<ConnectionTestResult>(ConnectionTestResult.Idle)
    val testResult: StateFlow<ConnectionTestResult> = _testResult.asStateFlow()

    private val _isScanningNetwork = MutableStateFlow(false)
    val isScanningNetwork: StateFlow<Boolean> = _isScanningNetwork.asStateFlow()

    private val _discoveredHosts = MutableStateFlow<List<DiscoveredHost>>(emptyList())
    val discoveredHosts: StateFlow<List<DiscoveredHost>> = _discoveredHosts.asStateFlow()

    private val _snackbarMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarMessage = _snackbarMessage.asSharedFlow()

    init {
        viewModelScope.launch {
            container.backupCompletionEvents.collect { result ->
                emitMessage(
                    when (result.status) {
                        "SUCCESS" -> "Záloha dokončena: ${result.message}"
                        "PARTIAL" -> "Částečně dokončeno: ${result.message}"
                        "CANCELLED" -> "Záloha byla zastavena."
                        else -> "Záloha selhala: ${result.message}"
                    }
                )
            }
        }
    }

    val uiState: StateFlow<BackupDashboardUiState> = combine(
        container.settingsRepository.settingsFlow,
        container.backupRepository.sourceFolders,
        container.backupRepository.backupRuns,
        container.backupRepository.syncedFileCount,
        container.backupRepository.syncedTotalBytes
    ) { settings, folders, runs, syncedCount, syncedBytes ->
        BackupDashboardUiState(
            settings = settings,
            folders = folders,
            backupRuns = runs,
            latestRun = runs.firstOrNull(),
            syncedFileCount = syncedCount,
            syncedTotalBytes = syncedBytes,
            networkStatus = _networkStatus.value
        )
    }.combine(_networkStatus) { state, net ->
        state.copy(networkStatus = net)
    }.combine(_backgroundHealth) { state, health ->
        state.copy(backgroundHealth = health)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = BackupDashboardUiState(
            networkStatus = readNetworkStatus(),
            backgroundHealth = readBackgroundHealth()
        )
    )

    fun refreshNetworkStatus() {
        _networkStatus.value = readNetworkStatus()
        _backgroundHealth.value = readBackgroundHealth()
    }

    fun refreshKeepAliveIfEnabled() {
        viewModelScope.launch {
            val health = readBackgroundHealth()
            _backgroundHealth.value = health
            val settings = container.settingsRepository.getSnapshot()
            HomeNetworkMonitor.sync(getApplication(), settings.backupOnNetworkConnect)
            if (settings.keepAliveEnabled && health.notificationsEnabled) {
                syncStatusNotification(settings)
            }
        }
    }

    private suspend fun syncStatusNotification(settings: BackupSettings) {
        val ctx = getApplication<Application>()
        if (!settings.keepAliveEnabled) {
            KeepAliveService.stopKeepNotification(ctx)
            StatusNotificationHelper.cancel(ctx)
            return
        }
        if (settings.batteryEcoMode) {
            KeepAliveService.stopKeepNotification(ctx)
            StatusNotificationHelper.refreshFromAppState(ctx)
        } else {
            KeepAliveService.startOrRefresh(ctx)
        }
    }

    private fun readBackgroundHealth(): BackgroundHealthStatus {
        return BatteryOptimizationHelper.checkHealth(getApplication())
    }

    private fun readNetworkStatus(): NetworkStatus {
        val ctx = getApplication<Application>()
        return NetworkStatus(
            isWifi = NetworkScanner.isOnWifi(ctx),
            localIp = NetworkScanner.getLocalIpv4(ctx),
            localNetworkGranted = NetworkScanner.hasLocalNetworkPermission(ctx)
        )
    }

    fun scanLocalNetwork() {
        if (_isScanningNetwork.value) return
        refreshNetworkStatus()
        if (!_networkStatus.value.isWifi) {
            emitMessage("Pro vyhledání PC se nejprve připojte k domácí síti (Wi-Fi nebo LAN).")
            return
        }
        viewModelScope.launch {
            _isScanningNetwork.value = true
            _discoveredHosts.value = emptyList()
            val outcome = NetworkScanner.scanForSmbHosts(getApplication())
            _discoveredHosts.value = outcome.hosts
            _isScanningNetwork.value = false
            when {
                outcome.missingLocalNetworkPermission -> emitMessage(
                    "Chybí oprávnění Přístup k lokální síti (Android 17). Povolte ho v dialogu."
                )
                outcome.isEmulatorSubnet -> emitMessage(
                    "Emulátor (${outcome.localIp}) nemá přístup do vaší domácí sítě. Nainstalujte APK do skutečného telefonu."
                )
                outcome.hosts.isEmpty() -> {
                    val detail = outcome.sampleError?.let { " ($it)" }.orEmpty()
                    emitMessage(
                        "V síti ${outcome.scannedSubnet ?: "LAN"} nenalezeno žádné PC na portu 445$detail."
                    )
                }
                else -> emitMessage("Nalezeno zařízení se sdílením SMB: ${outcome.hosts.size}")
            }
        }
    }

    fun addSourceFolder(treeUri: Uri) {
        viewModelScope.launch {
            val (displayName, hint) = FileClassifier.extractFolderLabel(treeUri)
            val count = container.smbBackupEngine.countFilesInFolder(treeUri.toString())
            val added = container.backupRepository.addSourceFolder(
                treeUri = treeUri.toString(),
                displayName = displayName,
                relativeHint = hint,
                fileCount = count
            )
            if (added) {
                emitMessage("Přidána složka „$displayName“ ($count souborů).")
            } else {
                emitMessage("Tato složka už je v seznamu zálohování.")
            }
        }
    }

    fun setFolderEnabled(id: Long, enabled: Boolean) {
        viewModelScope.launch {
            container.backupRepository.setFolderEnabled(id, enabled)
        }
    }

    fun removeFolder(id: Long, name: String) {
        viewModelScope.launch {
            container.backupRepository.removeFolder(id)
            emitMessage("Složka „$name“ byla odebrána ze záloh.")
        }
    }

    fun rescanFolders() {
        viewModelScope.launch {
            val folders = uiState.value.folders
            folders.forEach { folder ->
                val count = container.smbBackupEngine.countFilesInFolder(folder.treeUri)
                container.backupRepository.updateFolderStats(folder.id, count)
            }
            emitMessage("Počty souborů ve složkách byly aktualizovány.")
        }
    }

    fun toggleCategory(categoryId: String, enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.toggleCategory(categoryId, enabled)
        }
    }

    fun setSortByYearMonth(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setSortByYearMonth(enabled)
        }
    }

    fun setPreserveSubfolders(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setPreserveSubfolders(enabled)
        }
    }

    fun savePcConnection(
        pcHost: String,
        shareName: String,
        username: String,
        password: String,
        domain: String,
        portText: String,
        deviceFolderName: String,
        requireSmbSigning: Boolean,
        runTestAfter: Boolean = false
    ) {
        viewModelScope.launch {
            val port = portText.trim().toIntOrNull()?.coerceIn(1, 65535) ?: 445
            container.settingsRepository.savePcConnection(
                pcHost = pcHost,
                shareName = shareName,
                username = username,
                password = password,
                domain = domain,
                port = port,
                deviceFolderName = deviceFolderName,
                requireSmbSigning = requireSmbSigning
            )
            val saved = container.settingsRepository.getSnapshot()
            syncStatusNotification(saved)
            if (runTestAfter) {
                runConnectionTest(saved)
            } else {
                emitMessage("Nastavení PC bylo uloženo.")
            }
        }
    }

    fun testConnection(settingsOverride: BackupSettings? = null) {
        viewModelScope.launch {
            val settings = settingsOverride ?: container.settingsRepository.getSnapshot()
            runConnectionTest(settings)
        }
    }

    private suspend fun runConnectionTest(settings: BackupSettings) {
        refreshNetworkStatus()
        _testResult.value = ConnectionTestResult.Testing
        val result = container.smbBackupEngine.testConnection(settings)
        _testResult.value = result
        when (result) {
            is ConnectionTestResult.Success -> {
                container.settingsRepository.updateConnectionTestResult(true, result.message)
                emitMessage("Připojení k Windows 11 PC je funkční!")
            }
            is ConnectionTestResult.Error -> {
                container.settingsRepository.updateConnectionTestResult(false, result.message)
            }
            else -> Unit
        }
    }

    fun resetTestResult() {
        _testResult.value = ConnectionTestResult.Idle
    }

    fun updateSchedule(
        enabled: Boolean,
        hour: Int,
        minute: Int,
        days: Set<Int>,
        wifiOnly: Boolean,
        chargingOnly: Boolean,
        batteryNotLow: Boolean
    ) {
        viewModelScope.launch {
            val safeDays = days.ifEmpty { setOf(1, 2, 3, 4, 5, 6, 7) }
            container.settingsRepository.updateSchedule(
                enabled = enabled,
                hour = hour,
                minute = minute,
                days = safeDays,
                wifiOnly = wifiOnly,
                chargingOnly = chargingOnly,
                batteryNotLow = batteryNotLow
            )
            val snapshot = container.settingsRepository.getSnapshot()
            BackupScheduler.applySchedule(getApplication(), snapshot)
            syncStatusNotification(snapshot)
            if (enabled) {
                val timeStr = FileClassifier.formatShortTime(hour, minute)
                emitMessage("Automatická záloha naplánována na $timeStr.")
            } else {
                emitMessage("Automatická záloha byla vypnuta.")
            }
        }
    }

    fun setKeepAliveEnabled(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setKeepAliveEnabled(enabled)
            _backgroundHealth.value = readBackgroundHealth()
            val snapshot = container.settingsRepository.getSnapshot()
            syncStatusNotification(snapshot)
            if (enabled) {
                emitMessage(
                    if (snapshot.batteryEcoMode) "Úsporný stav nahoře v liště zapnut (téměř 0 % baterie)."
                    else "Stálá služba na pozadí zapnuta – stav je zobrazen nahoře v liště."
                )
            } else {
                emitMessage("Stavová lišta na pozadí byla vypnuta.")
            }
        }
    }

    fun setBatteryEcoMode(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setBatteryEcoMode(enabled)
            val snapshot = container.settingsRepository.getSnapshot()
            syncStatusNotification(snapshot)
            emitMessage(
                if (enabled) "Úsporný režim zapnut: žádný trvalý proces na pozadí, jen tichý stav."
                else "Aktivní ochrana zapnuta: běží lehká služba proti ukončení systémem."
            )
        }
    }

    fun setAutoStartOnBoot(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setAutoStartOnBoot(enabled)
            emitMessage(
                if (enabled) "Aplikace se po restartu telefonu obnoví automaticky."
                else "Automatické spuštění po restartu vypnuto."
            )
        }
    }

    fun setBackupOnNetworkConnect(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsRepository.setBackupOnNetworkConnect(enabled)
            HomeNetworkMonitor.sync(getApplication(), enabled)
            emitMessage(
                if (enabled) "Při připojení k domácí síti se automaticky zkontrolují a zálohují nové soubory."
                else "Záloha při připojení k domácí síti byla vypnuta."
            )
        }
    }

    fun setNetworkBackupCooldownMinutes(minutes: Int) {
        viewModelScope.launch {
            container.settingsRepository.setNetworkBackupCooldownMinutes(minutes)
        }
    }

    fun startManualBackup() {
        if (activeProgress.value.isRunning) return
        refreshNetworkStatus()
        container.activeBackupProgress.value = ActiveBackupProgress(
            isRunning = true,
            phaseText = "Připravuji zálohu…"
        )
        BackupScheduler.enqueueManualBackup(getApplication())
    }

    fun cancelBackup() {
        BackupScheduler.cancelActiveBackup(getApplication())
        container.activeBackupProgress.value = ActiveBackupProgress(isRunning = false)
        emitMessage("Záloha byla zastavena.")
    }

    fun clearSyncIndex() {
        viewModelScope.launch {
            container.backupRepository.clearSyncIndex()
            emitMessage("Index zálohovaných souborů byl vyčištěn. Příští záloha nahraje vše znovu.")
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            container.backupRepository.clearHistory()
            emitMessage("Historie záloh byla vymazána.")
        }
    }

    fun toggleGuideStep(stepId: String) {
        viewModelScope.launch {
            container.settingsRepository.toggleGuideStep(stepId)
        }
    }

    fun emitMessage(message: String) {
        _snackbarMessage.tryEmit(message)
    }

    class Factory(
        private val application: Application,
        private val container: AppContainer
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BackupViewModel(application, container) as T
        }
    }
}
