package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.backup.BackgroundHealthStatus
import com.example.backup.BackupScheduler
import com.example.backup.BatteryOptimizationHelper
import com.example.backup.DiscoveredHost
import com.example.backup.FileClassifier
import com.example.data.BackupSettings
import com.example.data.ConnectionTestResult
import com.example.data.SchedulePreset
import com.example.ui.NetworkStatus
import com.example.ui.components.MonospacePathBox
import com.example.ui.components.SectionCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.SuccessEmerald
import com.example.ui.theme.WarningAmber

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ScheduleScreen(
    settings: BackupSettings,
    networkStatus: NetworkStatus,
    backgroundHealth: BackgroundHealthStatus,
    testResult: ConnectionTestResult,
    isScanning: Boolean,
    discoveredHosts: List<DiscoveredHost>,
    onScanNetwork: () -> Unit,
    onSaveConnection: (
        pcHost: String,
        shareName: String,
        username: String,
        password: String,
        domain: String,
        portText: String,
        deviceFolderName: String,
        requireSmbSigning: Boolean,
        runTestAfter: Boolean
    ) -> Unit,
    onUpdateSchedule: (
        enabled: Boolean,
        hour: Int,
        minute: Int,
        days: Set<Int>,
        wifiOnly: Boolean,
        chargingOnly: Boolean,
        batteryNotLow: Boolean
    ) -> Unit,
    onToggleKeepAlive: (Boolean) -> Unit,
    onToggleBatteryEcoMode: (Boolean) -> Unit,
    onToggleAutoStartOnBoot: (Boolean) -> Unit,
    onToggleBackupOnNetworkConnect: (Boolean) -> Unit,
    onSelectNetworkCooldown: (Int) -> Unit,
    onRefreshHealth: () -> Unit,
    onCopyMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    // Editable connection form state synced when DataStore emits initial values
    var pcHost by remember { mutableStateOf(settings.pcHost) }
    var shareName by remember { mutableStateOf(settings.shareName) }
    var username by remember { mutableStateOf(settings.username) }
    var password by remember { mutableStateOf(settings.password) }
    var domain by remember { mutableStateOf(settings.domain) }
    var portText by remember { mutableStateOf(settings.port.toString()) }
    var deviceFolder by remember { mutableStateOf(settings.deviceFolderName) }
    var requireSigning by remember { mutableStateOf(settings.requireSmbSigning) }
    var showPassword by remember { mutableStateOf(false) }
    var showAdvanced by remember { mutableStateOf(false) }
    var initializedForm by remember { mutableStateOf(false) }

    LaunchedEffect(settings.pcHost, settings.shareName, settings.username, settings.deviceFolderName) {
        if (!initializedForm && (settings.pcHost.isNotEmpty() || settings.username.isNotEmpty() || settings.deviceFolderName.isNotEmpty())) {
            pcHost = settings.pcHost
            shareName = settings.shareName
            username = settings.username
            password = settings.password
            domain = settings.domain
            portText = settings.port.toString()
            deviceFolder = settings.deviceFolderName
            requireSigning = settings.requireSmbSigning
            initializedForm = true
        }
    }

    // Schedule state
    var showTimePicker by remember { mutableStateOf(false) }
    var pendingHour by remember(settings.scheduleHour) { mutableIntStateOf(settings.scheduleHour) }
    var pendingMinute by remember(settings.scheduleMinute) { mutableIntStateOf(settings.scheduleMinute) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* User may allow or deny notifications; scheduling proceeds either way */ }

    var pendingLocalAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val localNetworkPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onRefreshHealth()
        if (granted) {
            pendingLocalAction?.invoke()
        } else {
            onCopyMessage("Bez oprávnění k lokální síti Android 17 blokuje spojení s PC v domácí síti.")
        }
        pendingLocalAction = null
    }

    val runWithLocalNetwork: (() -> Unit) -> Unit = { action ->
        if (Build.VERSION.SDK_INT >= 37 && !networkStatus.localNetworkGranted) {
            pendingLocalAction = action
            localNetworkPermissionLauncher.launch(com.example.backup.NetworkScanner.PERMISSION_ACCESS_LOCAL_NETWORK)
        } else {
            action()
        }
    }

    val previewUnc = remember(pcHost, shareName, deviceFolder, settings.sortByYearMonth) {
        val host = pcHost.trim().ifBlank { "192.168.1.XX" }
        val share = shareName.trim().trim('\\', '/').ifBlank { "ZalohyTelefonu" }
        val phone = BackupSettings.sanitizeWindowsSegment(deviceFolder).ifBlank { "Telefon" }
        val ym = if (settings.sortByYearMonth) "\\2026\\12" else ""
        "\\\\$host\\$share\\$phone\\Fotky$ym"
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Plán a Windows 11 PC",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Nastavte připojení na vaše PC běžící 24/7, název tohoto telefonu a čas automatické zálohy.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Background keep-alive & persistent top status bar card
        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(
                                    if (settings.keepAliveEnabled) SuccessEmerald.copy(alpha = 0.14f)
                                    else MaterialTheme.colorScheme.surfaceVariant
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = if (settings.keepAliveEnabled) SuccessEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Běh na pozadí a stav v liště",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Zobrazuje tichý stav nahoře a chrání před vypnutím",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = onRefreshHealth) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = stringResource(R.string.cd_refresh),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                ConditionSwitchRow(
                    title = "Stav nahoře v oznamovací liště",
                    subtitle = "Ukazuje příští čas zálohy, výsledek a tlačítko „Zálohovat nyní“",
                    checked = settings.keepAliveEnabled,
                    onCheckedChange = { enabled ->
                        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        onToggleKeepAlive(enabled)
                    }
                )

                Spacer(modifier = Modifier.height(8.dp))

                ConditionSwitchRow(
                    title = "Úsporný režim baterie (doporučeno)",
                    subtitle = "Žádný trvalý proces, žádné smyčky ani wake-locky — systém aplikaci probudí jen v čas zálohy (~0 % odběru)",
                    checked = settings.batteryEcoMode,
                    onCheckedChange = onToggleBatteryEcoMode
                )

                Spacer(modifier = Modifier.height(8.dp))

                ConditionSwitchRow(
                    title = "Automaticky obnovit po restartu telefonu",
                    subtitle = "Po zapnutí telefonu obnoví plán záloh i stavovou lištu",
                    checked = settings.autoStartOnBoot,
                    onCheckedChange = onToggleAutoStartOnBoot
                )

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                // Live Battery Optimization Status
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BatterySaver,
                            contentDescription = null,
                            tint = if (backgroundHealth.batteryUnrestricted) SuccessEmerald else WarningAmber,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Optimalizace baterie",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    StatusPill(
                        text = if (backgroundHealth.batteryUnrestricted) "Bez omezení" else "Omezeno",
                        dotColor = if (backgroundHealth.batteryUnrestricted) SuccessEmerald else WarningAmber,
                        containerColor = if (backgroundHealth.batteryUnrestricted) {
                            SuccessEmerald.copy(alpha = 0.14f)
                        } else {
                            WarningAmber.copy(alpha = 0.16f)
                        },
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (backgroundHealth.batteryUnrestricted) {
                        "Skvělé! Android neuspává aplikaci a noční zálohy proběhnou včas."
                    } else {
                        "Aby systém aplikaci na pozadí nevypínal, vyhledejte „PC Záloha“ a nastavte Bez omezení."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { BatteryOptimizationHelper.openBatteryOptimizationSettings(context) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("battery_optimization_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (backgroundHealth.batteryUnrestricted) "Otevřít nastavení baterie"
                        else "Vypnout optimalizaci baterie (doporučeno)"
                    )
                }

                // Live Notification permission status
                if (!backgroundHealth.notificationsEnabled) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                BatteryOptimizationHelper.openNotificationSettings(context)
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("enable_notifications_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Povolit oznámení pro stav v liště")
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        TextButton(
                            onClick = { BatteryOptimizationHelper.openNotificationSettings(context) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Otevřít nastavení oznámení systému")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        text = "Tip pro Samsung / Xiaomi / OnePlus: v přehledu nedávných aplikací klepněte na ikonu PC Záloha a zvolte „Zamknout“, aby ji systém nezavíral ani při čištění paměti.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        // Automatic schedule card
        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                        Text(
                            text = "Automatická záloha",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (settings.autoBackupEnabled) {
                                "Aktivní • ${FileClassifier.formatDaysSummaryCs(settings.scheduleDays)}"
                            } else {
                                "Vypnuto — zálohování jen ručně"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (settings.autoBackupEnabled) SuccessEmerald else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.autoBackupEnabled,
                        onCheckedChange = { enabled ->
                            if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            onUpdateSchedule(
                                enabled,
                                settings.scheduleHour,
                                settings.scheduleMinute,
                                settings.scheduleDays,
                                settings.wifiOnly,
                                settings.chargingOnly,
                                settings.batteryNotLow
                            )
                        },
                        modifier = Modifier.testTag("auto_backup_switch")
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Time picker button
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { showTimePicker = true }
                        .testTag("time_picker_row"),
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccessTime,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(24.dp)
                            )
                            Column {
                                Text(
                                    text = "Čas spuštění zálohy",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                                Text(
                                    text = if (settings.autoBackupEnabled) {
                                        "Příští běh: ${
                                            FileClassifier.formatDateTimeCs(
                                                BackupScheduler.computeNextRunTimestamp(
                                                    settings.scheduleHour,
                                                    settings.scheduleMinute,
                                                    settings.scheduleDays
                                                )
                                            )
                                        }"
                                    } else {
                                        "Klepněte pro změnu času"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                                )
                            }
                        }
                        Text(
                            text = FileClassifier.formatShortTime(settings.scheduleHour, settings.scheduleMinute),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "Opakování",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))

                // Quick presets
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SchedulePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = settings.scheduleDays == preset.days,
                            onClick = {
                                onUpdateSchedule(
                                    settings.autoBackupEnabled,
                                    settings.scheduleHour,
                                    settings.scheduleMinute,
                                    preset.days,
                                    settings.wifiOnly,
                                    settings.chargingOnly,
                                    settings.batteryNotLow
                                )
                            },
                            label = { Text(preset.labelCs) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Day-of-week pills
                val dayLabels = listOf(
                    1 to "Po", 2 to "Út", 3 to "St", 4 to "Čt",
                    5 to "Pá", 6 to "So", 7 to "Ne"
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    dayLabels.forEach { (isoDay, label) ->
                        val selected = isoDay in settings.scheduleDays
                        FilterChip(
                            selected = selected,
                            onClick = {
                                val nextDays = settings.scheduleDays.toMutableSet()
                                if (selected && nextDays.size > 1) {
                                    nextDays.remove(isoDay)
                                } else {
                                    nextDays.add(isoDay)
                                }
                                onUpdateSchedule(
                                    settings.autoBackupEnabled,
                                    settings.scheduleHour,
                                    settings.scheduleMinute,
                                    nextDays,
                                    settings.wifiOnly,
                                    settings.chargingOnly,
                                    settings.batteryNotLow
                                )
                            },
                            label = { Text(label) }
                        )
                    }
                }

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                ConditionSwitchRow(
                    title = "Pouze v domácí síti (Wi-Fi / LAN)",
                    subtitle = "Nezálohuje přes mobilní data — PC může být i na kabelu",
                    checked = settings.wifiOnly,
                    onCheckedChange = {
                        onUpdateSchedule(
                            settings.autoBackupEnabled,
                            settings.scheduleHour,
                            settings.scheduleMinute,
                            settings.scheduleDays,
                            it,
                            settings.chargingOnly,
                            settings.batteryNotLow
                        )
                    }
                )
                Spacer(modifier = Modifier.height(6.dp))
                ConditionSwitchRow(
                    title = "Pouze při nabíjení",
                    subtitle = "Ideální pro noční zálohu videí a velkých fotek",
                    checked = settings.chargingOnly,
                    onCheckedChange = {
                        onUpdateSchedule(
                            settings.autoBackupEnabled,
                            settings.scheduleHour,
                            settings.scheduleMinute,
                            settings.scheduleDays,
                            settings.wifiOnly,
                            it,
                            settings.batteryNotLow
                        )
                    }
                )
                Spacer(modifier = Modifier.height(6.dp))
                ConditionSwitchRow(
                    title = "Nespouštět při slabé baterii",
                    subtitle = "Chrání telefon, když má méně než 20 % energie",
                    checked = settings.batteryNotLow,
                    onCheckedChange = {
                        onUpdateSchedule(
                            settings.autoBackupEnabled,
                            settings.scheduleHour,
                            settings.scheduleMinute,
                            settings.scheduleDays,
                            settings.wifiOnly,
                            settings.chargingOnly,
                            it
                        )
                    }
                )

                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )

                ConditionSwitchRow(
                    title = "Zálohovat při připojení k domácí síti",
                    subtitle = "Po návratu domů potichu ověří dostupnost PC a nahraje jen nové či změněné soubory (nulová spotřeba v klidu)",
                    checked = settings.backupOnNetworkConnect,
                    onCheckedChange = onToggleBackupOnNetworkConnect
                )

                AnimatedVisibility(visible = settings.backupOnNetworkConnect) {
                    Column(
                        modifier = Modifier.padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Minimální rozestup mezi automatickými kontrolami",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val options = listOf(15 to "15 min", 30 to "30 min", 60 to "1 hod", 180 to "3 hod")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            options.forEach { (minutes, label) ->
                                FilterChip(
                                    selected = settings.networkBackupCooldownMinutes == minutes,
                                    onClick = { onSelectNetworkCooldown(minutes) },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Windows 11 PC connection & multi-phone sorting card
        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Computer,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Připojení k PC (SMB)",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (networkStatus.localIp != null) {
                                    "Tento telefon: ${networkStatus.localIp}"
                                } else {
                                    "Nepřipojeno k domácí síti (Wi-Fi / LAN)"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (!networkStatus.localNetworkGranted && Build.VERSION.SDK_INT >= 37) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Chybí oprávnění Přístup k lokální síti (Android 17)",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = "Android 17 bez tohoto oprávnění blokuje všechna spojení na 192.168.x.x (port 445). Proto aplikaci PC nevidí, i když ho NetScanner najde.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.9f)
                            )
                            Button(
                                onClick = {
                                    localNetworkPermissionLauncher.launch(
                                        com.example.backup.NetworkScanner.PERMISSION_ACCESS_LOCAL_NETWORK
                                    )
                                },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("Povolit přístup k domácí síti")
                            }
                        }
                    }
                }

                // LAN SMB scanner button
                OutlinedButton(
                    onClick = { runWithLocalNetwork { onScanNetwork() } },
                    enabled = !isScanning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scan_network_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Hledám PC v domácí síti (Wi-Fi / LAN)…")
                    } else {
                        Icon(Icons.Rounded.Radar, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Najít PC v domácí síti (Wi-Fi / LAN)")
                    }
                }

                AnimatedVisibility(visible = discoveredHosts.isNotEmpty()) {
                    Column(
                        modifier = Modifier.padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Nalezená zařízení (klepnutím vyberte):",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        discoveredHosts.forEach { host ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { pcHost = host.ip },
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.WifiFind,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = host.ip,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = host.hostname,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = "Použít",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = pcHost,
                    onValueChange = { pcHost = it },
                    label = { Text("IP adresa nebo název PC") },
                    placeholder = { Text("např. 192.168.1.50") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pc_host_input"),
                    shape = RoundedCornerShape(14.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = shareName,
                    onValueChange = { shareName = it },
                    label = { Text("Název sdílené složky na PC") },
                    placeholder = { Text("ZalohyTelefonu") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("share_name_input"),
                    shape = RoundedCornerShape(14.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = deviceFolder,
                    onValueChange = { deviceFolder = it },
                    label = { Text("Název tohoto telefonu (podsložka na PC)") },
                    supportingText = { Text("Pro třídění více telefonů do jedné sdílené složky (např. Jan_S24, Petra_Pixel9)") },
                    leadingIcon = { Icon(Icons.Rounded.Smartphone, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("device_folder_input"),
                    shape = RoundedCornerShape(14.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text("Uživatelské jméno Windows") },
                    placeholder = { Text("např. zaloha") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("username_input"),
                    shape = RoundedCornerShape(14.dp)
                )
                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Heslo (šifrovaně uloženo v Android Keystore)") },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = stringResource(R.string.cd_toggle_password)
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("password_input"),
                    shape = RoundedCornerShape(14.dp)
                )

                TextButton(
                    onClick = { showAdvanced = !showAdvanced },
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Text(if (showAdvanced) "Skrýt pokročilé volby" else "Pokročilé volby (port, doména, podepisování SMB)")
                }

                AnimatedVisibility(visible = showAdvanced) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = domain,
                                onValueChange = { domain = it },
                                label = { Text("Doména / Workgroup") },
                                singleLine = true,
                                modifier = Modifier.weight(1.4f),
                                shape = RoundedCornerShape(14.dp)
                            )
                            OutlinedTextField(
                                value = portText,
                                onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                                label = { Text("Port") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(0.7f),
                                shape = RoundedCornerShape(14.dp)
                            )
                        }
                        ConditionSwitchRow(
                            title = "Vynutit podepisování SMB",
                            subtitle = "Užitečné pro Windows 11 24H2 (pouze s přihlášením jménem a heslem)",
                            checked = requireSigning,
                            onCheckedChange = { requireSigning = it }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                MonospacePathBox(
                    label = "Náhled ukládání pro tento telefon",
                    path = previewUnc,
                    onCopied = onCopyMessage
                )

                // Connection test result feedback
                AnimatedVisibility(visible = testResult !is ConnectionTestResult.Idle) {
                    Spacer(modifier = Modifier.height(10.dp))
                    when (testResult) {
                        is ConnectionTestResult.Testing -> {
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text("Ověřuji spojení i oprávnění zápisu…", style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                        is ConnectionTestResult.Success -> {
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                                shape = RoundedCornerShape(14.dp),
                                color = SuccessEmerald.copy(alpha = 0.12f)
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = SuccessEmerald, modifier = Modifier.size(20.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(testResult.message, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                                        Text(
                                            text = testResult.targetPath,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                        is ConnectionTestResult.Error -> {
                            Surface(
                                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = testResult.message,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        if (!testResult.hint.isNullOrBlank()) {
                                            Text(
                                                text = testResult.hint,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        ConnectionTestResult.Idle -> Unit
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onSaveConnection(
                                pcHost, shareName, username, password,
                                domain, portText, deviceFolder, requireSigning, false
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("save_connection_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Uložit")
                    }
                    Button(
                        onClick = {
                            runWithLocalNetwork {
                                onSaveConnection(
                                    pcHost, shareName, username, password,
                                    domain, portText, deviceFolder, requireSigning, true
                                )
                            }
                        },
                        enabled = testResult !is ConnectionTestResult.Testing,
                        modifier = Modifier
                            .weight(1.3f)
                            .testTag("test_connection_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Uložit a otestovat")
                    }
                }
            }
        }
    }

    if (showTimePicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = pendingHour,
            initialMinute = pendingMinute,
            is24Hour = true
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Vyberte čas zálohy") },
            text = {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TimePicker(state = timePickerState)
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingHour = timePickerState.hour
                        pendingMinute = timePickerState.minute
                        showTimePicker = false
                        onUpdateSchedule(
                            settings.autoBackupEnabled,
                            timePickerState.hour,
                            timePickerState.minute,
                            settings.scheduleDays,
                            settings.wifiOnly,
                            settings.chargingOnly,
                            settings.batteryNotLow
                        )
                    }
                ) {
                    Text("Potvrdit")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) {
                    Text("Zrušit")
                }
            }
        )
    }
}

@Composable
private fun ConditionSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
