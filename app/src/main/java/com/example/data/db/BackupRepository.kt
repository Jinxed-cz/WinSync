package com.example.data.db

import kotlinx.coroutines.flow.Flow

class BackupRepository(
    private val sourceFolderDao: SourceFolderDao,
    private val syncedFileDao: SyncedFileDao,
    private val backupRunDao: BackupRunDao
) {
    val sourceFolders: Flow<List<SourceFolderEntity>> = sourceFolderDao.observeAll()
    val syncedFileCount: Flow<Int> = syncedFileDao.observeTotalCount()
    val syncedTotalBytes: Flow<Long> = syncedFileDao.observeTotalBytes()
    val backupRuns: Flow<List<BackupRunEntity>> = backupRunDao.observeAll()
    val latestBackupRun: Flow<BackupRunEntity?> = backupRunDao.observeLatest()

    suspend fun getEnabledFolders(): List<SourceFolderEntity> = sourceFolderDao.getEnabledFolders()

    suspend fun addSourceFolder(
        treeUri: String,
        displayName: String,
        relativeHint: String,
        fileCount: Int
    ): Boolean {
        if (sourceFolderDao.findByUri(treeUri) != null) return false
        sourceFolderDao.insert(
            SourceFolderEntity(
                treeUri = treeUri,
                displayName = displayName,
                relativeHint = relativeHint,
                isEnabled = true,
                cachedFileCount = fileCount,
                lastScannedAt = System.currentTimeMillis()
            )
        )
        return true
    }

    suspend fun setFolderEnabled(id: Long, enabled: Boolean) = sourceFolderDao.setEnabled(id, enabled)

    suspend fun updateFolderStats(id: Long, count: Int) {
        sourceFolderDao.updateScanStats(id, count, System.currentTimeMillis())
    }

    suspend fun removeFolder(id: Long) {
        syncedFileDao.deleteForFolder(id)
        sourceFolderDao.deleteById(id)
    }

    suspend fun isAlreadySynced(fileKey: String, sizeBytes: Long, lastModifiedMs: Long): Boolean {
        val existing = syncedFileDao.findByKey(fileKey) ?: return false
        return existing.sizeBytes == sizeBytes && existing.lastModifiedMs == lastModifiedMs
    }

    suspend fun markSynced(entity: SyncedFileEntity) = syncedFileDao.upsert(entity)

    suspend fun clearSyncIndex() = syncedFileDao.clearAll()

    suspend fun recordRun(run: BackupRunEntity): Long = backupRunDao.insert(run)

    suspend fun clearHistory() = backupRunDao.clearAll()
}
