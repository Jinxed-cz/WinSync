package com.example.backup

import android.net.Uri
import com.example.data.FileCategory
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object FileClassifier {

    fun classify(fileName: String, mimeType: String? = null): FileCategory {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isNotEmpty()) {
            FileCategory.entries.forEach { category ->
                if (category != FileCategory.OTHER && ext in category.extensions) {
                    return category
                }
            }
        }
        val mime = mimeType?.lowercase(Locale.ROOT).orEmpty()
        return when {
            mime.startsWith("image/") -> FileCategory.PHOTOS
            mime.startsWith("video/") -> FileCategory.VIDEOS
            mime.startsWith("audio/") -> FileCategory.AUDIO
            mime.startsWith("text/") || mime.contains("pdf") || mime.contains("word") ||
                mime.contains("excel") || mime.contains("spreadsheet") ||
                mime.contains("presentation") || mime.contains("opendocument") -> FileCategory.DOCUMENTS
            mime.contains("zip") || mime.contains("rar") || mime.contains("7z") ||
                mime.contains("tar") || mime.contains("gzip") ||
                mime.contains("android.package-archive") -> FileCategory.ARCHIVES
            else -> FileCategory.OTHER
        }
    }

    fun extractFolderLabel(treeUri: Uri): Pair<String, String> {
        val decoded = Uri.decode(treeUri.lastPathSegment ?: treeUri.toString())
        val afterColon = decoded.substringAfter(':', decoded).trim('/')
        val displayName = afterColon.substringAfterLast('/', afterColon).ifBlank { "Vybraná složka" }
        val relativeHint = if (afterColon.isBlank()) "Interní úložiště" else "Úložiště/$afterColon"
        return displayName to relativeHint
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var idx = 0
        while (value >= 1024.0 && idx < units.lastIndex) {
            value /= 1024.0
            idx++
        }
        val df = if (idx <= 1) DecimalFormat("#,##0") else DecimalFormat("#,##0.0")
        return "${df.format(value)} ${units[idx]}"
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return ""
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEtaCs(etaSeconds: Long?): String {
        if (etaSeconds == null) return "Počítám zbývající čas…"
        if (etaSeconds <= 1L) return "Zbývá méně než 1 s"
        val hours = etaSeconds / 3600
        val minutes = (etaSeconds % 3600) / 60
        val seconds = etaSeconds % 60
        return when {
            hours > 0 -> "Zbývá ~$hours hod ${minutes.toString().padStart(2, '0')} min"
            minutes > 0 -> "Zbývá ~$minutes min ${seconds.toString().padStart(2, '0')} s"
            else -> "Zbývá ~$seconds s"
        }
    }

    fun formatDateTimeCs(timestampMs: Long): String {
        if (timestampMs <= 0L) return "Nikdy"
        val formatter = SimpleDateFormat("d. M. yyyy HH:mm", Locale.forLanguageTag("cs-CZ"))
        return formatter.format(Date(timestampMs))
    }

    fun formatShortTime(hour: Int, minute: Int): String {
        return String.format(Locale.ROOT, "%02d:%02d", hour, minute)
    }

    fun formatDaysSummaryCs(days: Set<Int>): String {
        val sorted = days.sorted()
        return when (sorted) {
            listOf(1, 2, 3, 4, 5, 6, 7) -> "Každý den"
            listOf(1, 2, 3, 4, 5) -> "Pracovní dny (Po–Pá)"
            listOf(6, 7) -> "Víkend (So–Ne)"
            listOf(7) -> "Jednou týdně (Ne)"
            else -> {
                val labels = mapOf(
                    1 to "Po", 2 to "Út", 3 to "St", 4 to "Čt",
                    5 to "Pá", 6 to "So", 7 to "Ne"
                )
                sorted.mapNotNull { labels[it] }.joinToString(", ")
            }
        }
    }
}
