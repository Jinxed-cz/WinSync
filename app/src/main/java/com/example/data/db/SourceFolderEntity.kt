package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "source_folders")
data class SourceFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val treeUri: String,
    val displayName: String,
    val relativeHint: String,
    val isEnabled: Boolean = true,
    val cachedFileCount: Int = 0,
    val lastScannedAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis()
)
