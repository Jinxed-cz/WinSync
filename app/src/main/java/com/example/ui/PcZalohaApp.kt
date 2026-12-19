package com.example.ui

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.GuideScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.ScheduleScreen
import com.example.ui.screens.SourcesScreen

private enum class AppTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    DASHBOARD(R.string.nav_dashboard, Icons.Rounded.Dashboard, Icons.Outlined.Dashboard, "nav_dashboard"),
    SOURCES(R.string.nav_sources, Icons.Rounded.FolderCopy, Icons.Outlined.FolderCopy, "nav_sources"),
    SCHEDULE(R.string.nav_schedule, Icons.Rounded.Schedule, Icons.Outlined.Schedule, "nav_schedule"),
    GUIDE(R.string.nav_guide, Icons.Rounded.MenuBook, Icons.Outlined.MenuBook, "nav_guide")
}

@Composable
fun PcZalohaApp(viewModel: BackupViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val progress by viewModel.activeProgress.collectAsStateWithLifecycle()
    val testResult by viewModel.testResult.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanningNetwork.collectAsStateWithLifecycle()
    val discoveredHosts by viewModel.discoveredHosts.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(AppTab.DASHBOARD) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshNetworkStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (!useRail && !showHistory) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail && !showHistory) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .windowInsetsPadding(WindowInsets(0.dp)),
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val contentModifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 760.dp)

                    if (showHistory) {
                        HistoryScreen(
                            runs = uiState.backupRuns,
                            onBack = { showHistory = false },
                            onClearHistory = viewModel::clearHistory,
                            modifier = contentModifier
                        )
                    } else {
                        Crossfade(
                            targetState = currentTab,
                            label = "tab_crossfade"
                        ) { tab ->
                            when (tab) {
                                AppTab.DASHBOARD -> DashboardScreen(
                                    state = uiState,
                                    progress = progress,
                                    onStartBackup = viewModel::startManualBackup,
                                    onCancelBackup = viewModel::cancelBackup,
                                    onNavigateToSources = { currentTab = AppTab.SOURCES },
                                    onNavigateToSchedule = { currentTab = AppTab.SCHEDULE },
                                    onNavigateToGuide = { currentTab = AppTab.GUIDE },
                                    onOpenHistory = { showHistory = true },
                                    onCopyMessage = viewModel::emitMessage,
                                    modifier = contentModifier
                                )
                                AppTab.SOURCES -> SourcesScreen(
                                    settings = uiState.settings,
                                    folders = uiState.folders,
                                    onAddFolderUri = viewModel::addSourceFolder,
                                    onToggleFolder = viewModel::setFolderEnabled,
                                    onRemoveFolder = viewModel::removeFolder,
                                    onRescanFolders = viewModel::rescanFolders,
                                    onToggleCategory = viewModel::toggleCategory,
                                    onSetSortByYearMonth = viewModel::setSortByYearMonth,
                                    onSetPreserveSubfolders = viewModel::setPreserveSubfolders,
                                    onClearSyncIndex = viewModel::clearSyncIndex,
                                    onCopyMessage = viewModel::emitMessage,
                                    modifier = contentModifier
                                )
                                AppTab.SCHEDULE -> ScheduleScreen(
                                    settings = uiState.settings,
                                    networkStatus = uiState.networkStatus,
                                    backgroundHealth = uiState.backgroundHealth,
                                    testResult = testResult,
                                    isScanning = isScanning,
                                    discoveredHosts = discoveredHosts,
                                    onScanNetwork = viewModel::scanLocalNetwork,
                                    onSaveConnection = viewModel::savePcConnection,
                                    onUpdateSchedule = viewModel::updateSchedule,
                                    onToggleKeepAlive = viewModel::setKeepAliveEnabled,
                                    onToggleBatteryEcoMode = viewModel::setBatteryEcoMode,
                                    onToggleAutoStartOnBoot = viewModel::setAutoStartOnBoot,
                                    onToggleBackupOnNetworkConnect = viewModel::setBackupOnNetworkConnect,
                                    onSelectNetworkCooldown = viewModel::setNetworkBackupCooldownMinutes,
                                    onRefreshHealth = viewModel::refreshNetworkStatus,
                                    onCopyMessage = viewModel::emitMessage,
                                    modifier = contentModifier
                                )
                                AppTab.GUIDE -> GuideScreen(
                                    completedSteps = uiState.settings.completedGuideSteps,
                                    onToggleStep = viewModel::toggleGuideStep,
                                    onCopyMessage = viewModel::emitMessage,
                                    modifier = contentModifier
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
