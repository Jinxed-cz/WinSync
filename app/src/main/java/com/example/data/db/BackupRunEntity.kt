package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "backup_runs")
data class BackupRunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAt: Long,
    val finishedAt: Long,
    val triggerType: String, // "AUTO" or "MANUAL"
    val status: String, // "SUCCESS", "PARTIAL", "ERROR", "CANCELLED"
    val uploadedCount: Int,
    val skippedCount: Int,
    val failedCount: Int,
    val bytesTransferred: Long,
    val targetPath: String,
    val message: String
)
