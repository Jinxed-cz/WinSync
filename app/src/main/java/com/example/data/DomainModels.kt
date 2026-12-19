package com.example.data

import android.os.Build

enum class FileCategory(
    val id: String,
    val labelCs: String,
    val folderName: String,
    val extensionsLabel: String,
    val extensions: Set<String>
) {
    PHOTOS(
        id = "photos",
        labelCs = "Fotky a obrázky",
        folderName = "Fotky",
        extensionsLabel = "JPG, PNG, HEIC, WEBP, RAW, DNG",
        extensions = setOf("jpg", "jpeg", "png", "heic", "heif", "webp", "gif", "bmp", "raw", "dng", "cr2", "nef", "arw")
    ),
    VIDEOS(
        id = "videos",
        labelCs = "Videa",
        folderName = "Videa",
        extensionsLabel = "MP4, MOV, MKV, AVI, 3GP, WEBM",
        extensions = setOf("mp4", "mov", "mkv", "avi", "3gp", "webm", "m4v", "wmv")
    ),
    DOCUMENTS(
        id = "documents",
        labelCs = "Dokumenty",
        folderName = "Dokumenty",
        extensionsLabel = "PDF, DOCX, XLSX, PPTX, TXT, CSV",
        extensions = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "rtf", "odt", "ods", "md")
    ),
    AUDIO(
        id = "audio",
        labelCs = "Hudba a nahrávky",
        folderName = "Audio",
        extensionsLabel = "MP3, M4A, WAV, FLAC, OGG, AAC",
        extensions = setOf("mp3", "m4a", "wav", "flac", "ogg", "aac", "wma", "opus")
    ),
    ARCHIVES(
        id = "archives",
        labelCs = "Archivy a instalace",
        folderName = "Archivy",
        extensionsLabel = "ZIP, RAR, 7Z, TAR, GZ, APK",
        extensions = setOf("zip", "rar", "7z", "tar", "gz", "bz2", "apk")
    ),
    OTHER(
        id = "other",
        labelCs = "Ostatní soubory",
        folderName = "Ostatni",
        extensionsLabel = "Všechny ostatní přípony",
        extensions = emptySet()
    );

    companion object {
        fun fromId(id: String): FileCategory = entries.firstOrNull { it.id == id } ?: OTHER
    }
}

enum class SchedulePreset(val labelCs: String, val days: Set<Int>) {
    DAILY("Denně", setOf(1, 2, 3, 4, 5, 6, 7)),
    WEEKDAYS("Pracovní dny", setOf(1, 2, 3, 4, 5)),
    WEEKEND("Víkend", setOf(6, 7)),
    WEEKLY("Jednou týdně (Ne)", setOf(7))
}

data class BackupSettings(
    val pcHost: String = "",
    val shareName: String = "ZalohyTelefonu",
    val username: String = "",
    val password: String = "",
    val domain: String = "",
    val port: Int = 445,
    val deviceFolderName: String = defaultDeviceFolderName(),
    val sortByYearMonth: Boolean = true,
    val preserveSubfolders: Boolean = false,
    val requireSmbSigning: Boolean = false,
    val enabledCategories: Set<String> = setOf(
        FileCategory.PHOTOS.id,
        FileCategory.VIDEOS.id,
        FileCategory.DOCUMENTS.id
    ),
    val autoBackupEnabled: Boolean = false,
    val scheduleHour: Int = 2,
    val scheduleMinute: Int = 30,
    // 1 = Monday ... 7 = Sunday (ISO day of week)
    val scheduleDays: Set<Int> = setOf(1, 2, 3, 4, 5, 6, 7),
    val wifiOnly: Boolean = true,
    val chargingOnly: Boolean = false,
    val batteryNotLow: Boolean = true,
    val keepAliveEnabled: Boolean = true,
    val batteryEcoMode: Boolean = true,
    val autoStartOnBoot: Boolean = true,
    val backupOnNetworkConnect: Boolean = false,
    val networkBackupCooldownMinutes: Int = 60,
    val lastNetworkTriggerAt: Long = 0L,
    val completedGuideSteps: Set<String> = emptySet(),
    val lastTestTimestamp: Long = 0L,
    val lastTestSuccess: Boolean = false,
    val lastTestMessage: String = ""
) {
    val isPcConfigured: Boolean
        get() = pcHost.isNotBlank() && shareName.isNotBlank()

    val sanitizedDeviceFolder: String
        get() = sanitizeWindowsSegment(deviceFolderName).ifBlank { "Telefon" }

    val sanitizedShareName: String
        get() = shareName.trim().trim('\\', '/')

    fun buildUncPreview(sampleCategory: FileCategory = FileCategory.PHOTOS): String {
        val host = pcHost.trim().ifBlank { "192.168.1.XX" }
        val share = sanitizedShareName.ifBlank { "ZalohyTelefonu" }
        val sub = if (sortByYearMonth) "\\2026\\12" else ""
        return "\\\\$host\\$share\\$sanitizedDeviceFolder\\${sampleCategory.folderName}$sub"
    }

    companion object {
        fun defaultDeviceFolderName(): String {
            val manufacturer = Build.MANUFACTURER.orEmpty().trim()
                .replaceFirstChar { it.uppercase() }
            val model = Build.MODEL.orEmpty().trim()
            val raw = if (model.startsWith(manufacturer, ignoreCase = true)) model else "${manufacturer}_${model}"
            return sanitizeWindowsSegment(raw).ifBlank { "Muj_Telefon" }
        }

        fun sanitizeWindowsSegment(raw: String): String {
            return raw.trim()
                .replace(Regex("[\\\\/:*?\"<>|]+"), "_")
                .replace(Regex("\\s+"), "_")
                .trim('_', '.')
                .take(48)
        }
    }
}

sealed interface ConnectionTestResult {
    data object Idle : ConnectionTestResult
    data object Testing : ConnectionTestResult
    data class Success(val message: String, val targetPath: String) : ConnectionTestResult
    data class Error(val message: String, val hint: String? = null) : ConnectionTestResult
}

data class ActiveBackupProgress(
    val isRunning: Boolean = false,
    val phaseText: String = "",
    val currentFileName: String = "",
    val processedCount: Int = 0,
    val totalCount: Int = 0,
    val uploadedCount: Int = 0,
    val skippedCount: Int = 0,
    val bytesTransferred: Long = 0L,
    val totalBytesToUpload: Long = 0L,
    val percent: Int = 0,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long? = null
)
