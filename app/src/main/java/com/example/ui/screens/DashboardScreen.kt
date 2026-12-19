package com.example.ui.screens

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.backup.BackupScheduler
import com.example.backup.FileClassifier
import com.example.data.ActiveBackupProgress
import com.example.data.db.BackupRunEntity
import com.example.ui.BackupDashboardUiState
import com.example.ui.components.MonospacePathBox
import com.example.ui.components.SectionCard
import com.example.ui.components.StatTile
import com.example.ui.components.StatusPill
import com.example.ui.theme.DeepHeroEnd
import com.example.ui.theme.DeepHeroStart
import com.example.ui.theme.SuccessEmerald
import com.example.ui.theme.WarningAmber

@Composable
fun DashboardScreen(
    state: BackupDashboardUiState,
    progress: ActiveBackupProgress,
    onStartBackup: () -> Unit,
    onCancelBackup: () -> Unit,
    onNavigateToSources: () -> Unit,
    onNavigateToSchedule: () -> Unit,
    onNavigateToGuide: () -> Unit,
    onOpenHistory: () -> Unit,
    onCopyMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = state.settings
    val enabledFoldersCount = remember(state.folders) { state.folders.count { it.isEnabled } }
    val localNetworkLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartBackup()
    }
    val nextRunMs = remember(settings.autoBackupEnabled, settings.scheduleHour, settings.scheduleMinute, settings.scheduleDays) {
        if (settings.autoBackupEnabled) {
            BackupScheduler.computeNextRunTimestamp(
                settings.scheduleHour,
                settings.scheduleMinute,
                settings.scheduleDays
            )
        } else {
            0L
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Live background protection & top notification status strip
        item {
            val allGood = settings.keepAliveEnabled &&
                state.backgroundHealth.batteryUnrestricted &&
                state.backgroundHealth.notificationsEnabled
            val stripColor = when {
                allGood -> SuccessEmerald.copy(alpha = 0.12f)
                settings.keepAliveEnabled -> WarningAmber.copy(alpha = 0.14f)
                else -> MaterialTheme.colorScheme.surfaceVariant
            }
            val iconTint = when {
                allGood -> SuccessEmerald
                settings.keepAliveEnabled -> WarningAmber
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            val statusHeadline = when {
                allGood && settings.batteryEcoMode -> "Úsporný běh aktivní • Stav v liště"
                allGood -> "Běh na pozadí aktivní • Stav v liště"
                !settings.keepAliveEnabled -> "Stálý stav v liště je vypnutý"
                !state.backgroundHealth.notificationsEnabled -> "Povolte oznámení pro stav v liště"
                else -> "Nastavte baterii na „Bez omezení“"
            }
            val statusSub = when {
                allGood && settings.batteryEcoMode -> "Žádný trvalý proces (téměř 0 % baterie) • Obnoví se po restartu"
                allGood -> "Po restartu se automaticky obnoví • Bez omezení baterie"
                !settings.keepAliveEnabled -> "Klepněte pro zapnutí tichého stavu v liště"
                !state.backgroundHealth.notificationsEnabled -> "Klepněte pro otevření nastavení oznámení"
                else -> "Systém by mohl naplánovanou zálohu odkládat"
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        width = 1.dp,
                        color = iconTint.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onNavigateToSchedule() }
                    .testTag("background_status_banner"),
                shape = RoundedCornerShape(16.dp),
                color = stripColor
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (allGood) Icons.Rounded.NotificationsActive else Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = statusHeadline,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = statusSub,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        // Hero card with generated illustration & primary action
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        Brush.linearGradient(listOf(DeepHeroStart, DeepHeroEnd))
                    )
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_backup_hero_1797614245003),
                    contentDescription = stringResource(R.string.cd_hero_banner),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .matchParentSize(),
                    alpha = 0.72f
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    DeepHeroStart.copy(alpha = 0.94f),
                                    DeepHeroStart.copy(alpha = 0.62f),
                                    Color.Transparent
                                )
                            )
                        )
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill(
                            text = if (state.networkStatus.isWifi) "Domácí síť" else "Mimo domácí síť",
                            dotColor = if (state.networkStatus.isWifi) Color(0xFF34D399) else Color(0xFFFBBF24),
                            containerColor = Color.White.copy(alpha = 0.16f),
                            contentColor = Color.White
                        )
                        if (settings.isPcConfigured) {
                            StatusPill(
                                text = settings.sanitizedDeviceFolder,
                                dotColor = Color(0xFF93C5FD),
                                containerColor = Color.White.copy(alpha = 0.16f),
                                contentColor = Color.White
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = if (progress.isRunning) "Probíhá záloha…" else "Záloha na Windows 11",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )

                    Text(
                        text = when {
                            progress.isRunning -> progress.phaseText
                            !settings.isPcConfigured -> "Propojte telefon s PC, které běží 24/7, a začněte zálohovat soubory automaticky."
                            enabledFoldersCount == 0 -> "Vyberte složky, které chcete pravidelně ukládat do vašeho PC."
                            state.latestRun != null -> "Poslední záloha: ${FileClassifier.formatDateTimeCs(state.latestRun.finishedAt)}"
                            else -> "Vše připraveno pro první zálohu přes lokální síť."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.88f)
                    )

                    AnimatedVisibility(visible = progress.isRunning) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val hasBytePlan = progress.totalBytesToUpload > 0L
                            val fraction = when {
                                hasBytePlan -> (progress.percent / 100f).coerceIn(0f, 1f)
                                progress.totalCount > 0 -> (progress.processedCount.toFloat() / progress.totalCount).coerceIn(0f, 1f)
                                else -> 0f
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (hasBytePlan) {
                                        FileClassifier.formatEtaCs(progress.etaSeconds)
                                    } else {
                                        progress.phaseText.ifBlank { "Připravuji soubory…" }
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (hasBytePlan || progress.totalCount > 0) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${progress.percent} %",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color(0xFFBAE6FD),
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            if (hasBytePlan || progress.totalCount > 0) {
                                LinearProgressIndicator(
                                    progress = { fraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(6.dp)),
                                    color = Color(0xFF7DD3FC),
                                    trackColor = Color.White.copy(alpha = 0.25f)
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(6.dp)),
                                    color = Color(0xFF7DD3FC),
                                    trackColor = Color.White.copy(alpha = 0.25f)
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = progress.currentFileName.ifBlank { "Připravuji soubory…" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (progress.totalCount > 0) {
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${progress.processedCount}/${progress.totalCount}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White
                                    )
                                }
                            }
                            if (hasBytePlan) {
                                val speedLabel = FileClassifier.formatSpeed(progress.speedBytesPerSec)
                                val transferredLabel = "${FileClassifier.formatBytes(progress.bytesTransferred)} / ${FileClassifier.formatBytes(progress.totalBytesToUpload)}"
                                Text(
                                    text = if (speedLabel.isNotEmpty()) "$transferredLabel • $speedLabel" else transferredLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.82f)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (progress.isRunning) {
                            OutlinedButton(
                                onClick = onCancelBackup,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.6f)),
                                modifier = Modifier.testTag("cancel_backup_button")
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Zastavit")
                            }
                        } else {
                            Button(
                                onClick = {
                                    if (!settings.isPcConfigured) {
                                        onNavigateToSchedule()
                                    } else if (enabledFoldersCount == 0) {
                                        onNavigateToSources()
                                    } else if (Build.VERSION.SDK_INT >= 37 && !state.networkStatus.localNetworkGranted) {
                                        localNetworkLauncher.launch(com.example.backup.NetworkScanner.PERMISSION_ACCESS_LOCAL_NETWORK)
                                    } else {
                                        onStartBackup()
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.White,
                                    contentColor = DeepHeroStart
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("primary_backup_button")
                            ) {
                                Icon(
                                    imageVector = when {
                                        !settings.isPcConfigured -> Icons.Rounded.Computer
                                        enabledFoldersCount == 0 -> Icons.Rounded.FolderOpen
                                        else -> Icons.Rounded.Backup
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = when {
                                        !settings.isPcConfigured -> "Nastavit PC"
                                        enabledFoldersCount == 0 -> "Vybrat složky"
                                        else -> "Zálohovat nyní"
                                    },
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
            }
        }

        // Quick stats row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatTile(
                    label = "Zálohované soubory",
                    value = state.syncedFileCount.toString(),
                    icon = Icons.Rounded.CheckCircle,
                    tint = SuccessEmerald,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = "Přeneseno celkem",
                    value = FileClassifier.formatBytes(state.syncedTotalBytes),
                    icon = Icons.Rounded.Storage,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                StatTile(
                    label = "Aktivní složky",
                    value = enabledFoldersCount.toString(),
                    icon = Icons.Rounded.FolderOpen,
                    tint = WarningAmber,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // First-run setup checklist card (only while incomplete)
        if (!settings.isPcConfigured || enabledFoldersCount == 0 || !settings.autoBackupEnabled) {
            item {
                SectionCard {
                    Text(
                        text = "Rychlé zprovoznění",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "3 kroky pro bezstarostnou automatickou zálohu na domácí PC",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    SetupChecklistRow(
                        title = "1. Připravit sdílenou složku ve Windows 11",
                        subtitle = "Jednorázové nastavení pro libovolný počet telefonů",
                        done = settings.completedGuideSteps.size >= 3 || settings.lastTestSuccess,
                        onClick = onNavigateToGuide
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SetupChecklistRow(
                        title = "2. Připojit PC a zvolit název telefonu",
                        subtitle = if (settings.isPcConfigured) settings.pcHost else "Zadejte IP adresu nebo PC vyhledejte v síti",
                        done = settings.isPcConfigured,
                        onClick = onNavigateToSchedule
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SetupChecklistRow(
                        title = "3. Vybrat složky a druhy souborů",
                        subtitle = if (enabledFoldersCount > 0) "Vybráno složek: $enabledFoldersCount" else "Fotky, videa, dokumenty i vlastní složky",
                        done = enabledFoldersCount > 0,
                        onClick = onNavigateToSources
                    )
                }
            }
        }

        // Multi-phone target & schedule overview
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
                                imageVector = Icons.Rounded.Smartphone,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Cílová složka pro tento telefon",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Více telefonů sdílí jedno PC, ale ukládají se odděleně",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                MonospacePathBox(
                    label = "Cesta na Windows 11 PC",
                    path = settings.buildUncPreview(),
                    onCopied = onCopyMessage
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable { onNavigateToSchedule() }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = if (settings.autoBackupEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Column {
                            Text(
                                text = if (settings.autoBackupEnabled) {
                                    "Automatická záloha v ${FileClassifier.formatShortTime(settings.scheduleHour, settings.scheduleMinute)}"
                                } else {
                                    "Automatická záloha je vypnutá"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (settings.autoBackupEnabled) {
                                    "${FileClassifier.formatDaysSummaryCs(settings.scheduleDays)} • Příště ${FileClassifier.formatDateTimeCs(nextRunMs)}"
                                } else {
                                    "Klepněte pro nastavení pravidelného času (např. 02:30)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Recent backup runs header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Poslední přenosy",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (state.backupRuns.isNotEmpty()) {
                    TextButton(
                        onClick = onOpenHistory,
                        modifier = Modifier.testTag("open_history_button")
                    ) {
                        Text("Celá historie")
                    }
                }
            }
        }

        if (state.backupRuns.isEmpty()) {
            item {
                SectionCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Text(
                            text = "Zatím neproběhla žádná záloha",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Jakmile nastavíte Windows 11 PC a přidáte složky, přehled přenesených souborů se zobrazí zde.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(state.backupRuns.take(4), key = { it.id }) { run ->
                BackupRunRowCard(run = run)
            }
        }
    }
}

@Composable
private fun SetupChecklistRow(
    title: String,
    subtitle: String,
    done: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (done) SuccessEmerald.copy(alpha = 0.08f) else MaterialTheme.colorScheme.surfaceVariant
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = if (done) Icons.Rounded.CheckCircle else Icons.Rounded.Sync,
            contentDescription = null,
            tint = if (done) SuccessEmerald else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.Rounded.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
fun BackupRunRowCard(
    run: BackupRunEntity,
    modifier: Modifier = Modifier
) {
    val (icon, tint, label) = when (run.status) {
        "SUCCESS" -> Triple(Icons.Rounded.CheckCircle, SuccessEmerald, "Úspěch")
        "PARTIAL" -> Triple(Icons.Rounded.WarningAmber, WarningAmber, "Částečný")
        "CANCELLED" -> Triple(Icons.Rounded.Close, MaterialTheme.colorScheme.onSurfaceVariant, "Přerušeno")
        else -> Triple(Icons.Rounded.ErrorOutline, MaterialTheme.colorScheme.error, "Chyba")
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp)),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val triggerLabel = when (run.triggerType) {
                        "AUTO" -> "Automatická"
                        "NETWORK" -> "Při připojení"
                        else -> "Ruční"
                    }
                    Text(
                        text = "$label • $triggerLabel",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = FileClassifier.formatBytes(run.bytesTransferred),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = run.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = FileClassifier.formatDateTimeCs(run.finishedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                )
            }
        }
    }
}
