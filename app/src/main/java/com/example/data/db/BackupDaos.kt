package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SourceFolderDao {
    @Query("SELECT * FROM source_folders ORDER BY addedAt ASC")
    fun observeAll(): Flow<List<SourceFolderEntity>>

    @Query("SELECT * FROM source_folders WHERE isEnabled = 1 ORDER BY addedAt ASC")
    suspend fun getEnabledFolders(): List<SourceFolderEntity>

    @Query("SELECT * FROM source_folders WHERE treeUri = :uri LIMIT 1")
    suspend fun findByUri(uri: String): SourceFolderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(folder: SourceFolderEntity): Long

    @Query("UPDATE source_folders SET isEnabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE source_folders SET cachedFileCount = :count, lastScannedAt = :timestamp WHERE id = :id")
    suspend fun updateScanStats(id: Long, count: Int, timestamp: Long)

    @Query("DELETE FROM source_folders WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface SyncedFileDao {
    @Query("SELECT COUNT(*) FROM synced_files")
    fun observeTotalCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(sizeBytes), 0) FROM synced_files")
    fun observeTotalBytes(): Flow<Long>

    @Query("SELECT * FROM synced_files WHERE fileKey = :key LIMIT 1")
    suspend fun findByKey(key: String): SyncedFileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(file: SyncedFileEntity)

    @Query("DELETE FROM synced_files WHERE folderId = :folderId")
    suspend fun deleteForFolder(folderId: Long)

    @Query("DELETE FROM synced_files")
    suspend fun clearAll()
}

@Dao
interface BackupRunDao {
    @Query("SELECT * FROM backup_runs ORDER BY startedAt DESC LIMIT 100")
    fun observeAll(): Flow<List<BackupRunEntity>>

    @Query("SELECT * FROM backup_runs ORDER BY startedAt DESC LIMIT 1")
    fun observeLatest(): Flow<BackupRunEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(run: BackupRunEntity): Long

    @Query("DELETE FROM backup_runs")
    suspend fun clearAll()
}
