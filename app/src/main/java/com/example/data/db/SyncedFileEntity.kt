package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "synced_files")
data class SyncedFileEntity(
    @PrimaryKey val fileKey: String,
    val folderId: Long,
    val fileName: String,
    val categoryId: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val remotePath: String,
    val uploadedAt: Long
)
