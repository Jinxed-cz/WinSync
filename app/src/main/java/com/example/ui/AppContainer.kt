package com.example.ui

import android.content.Context
import com.example.backup.SmbBackupEngine
import com.example.data.ActiveBackupProgress
import com.example.data.SettingsRepository
import com.example.data.db.AppDatabase
import com.example.data.db.BackupRepository
import com.example.data.db.BackupRunEntity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val database = AppDatabase.getInstance(appContext)

    val backupRepository = BackupRepository(
        sourceFolderDao = database.sourceFolderDao(),
        syncedFileDao = database.syncedFileDao(),
        backupRunDao = database.backupRunDao()
    )

    val settingsRepository = SettingsRepository(appContext)

    val smbBackupEngine = SmbBackupEngine(
        context = appContext,
        repository = backupRepository
    )

    val activeBackupProgress = MutableStateFlow(ActiveBackupProgress())
    val backupCompletionEvents = MutableSharedFlow<BackupRunEntity>(extraBufferCapacity = 4)
}
