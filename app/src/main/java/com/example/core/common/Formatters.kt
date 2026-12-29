package com.example.core.common

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Android
import androidx.compose.material.icons.outlined.AudioFile
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.VideoFile
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.FileProvider
import com.example.ui.theme.FormatApps
import com.example.ui.theme.FormatArchive
import com.example.ui.theme.FormatAudio
import com.example.ui.theme.FormatDocs
import com.example.ui.theme.FormatDownloads
import com.example.ui.theme.FormatExcel
import com.example.ui.theme.FormatImage
import com.example.ui.theme.FormatPdf
import com.example.ui.theme.FormatPowerPoint
import com.example.ui.theme.FormatText
import com.example.ui.theme.FormatTrash
import com.example.ui.theme.FormatVideo
import com.example.ui.theme.FormatWord
import com.example.ui.theme.SoftPurpleBright
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.log10
import kotlin.math.pow

object Formatters {

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        return if (digitGroups == 0) {
            "$bytes B"
        } else {
            String.format(Locale.getDefault(), "%.1f %s", value, units[digitGroups])
        }
    }

    fun formatDate(timestamp: Long): String {
        if (timestamp <= 0L) return "—"
        val now = System.currentTimeMillis()
        val diff = now - timestamp
        return when {
            diff < 60_000L -> "Just now"
            diff < 3_600_000L -> "${diff / 60_000L}m ago"
            diff < 86_400_000L -> "${diff / 3_600_000L}h ago"
            diff < 604_800_000L -> "${diff / 86_400_000L}d ago"
            else -> SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(timestamp))
        }
    }

    fun formatFullDate(timestamp: Long): String {
        if (timestamp <= 0L) return "Unknown"
        return SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.getDefault()).format(Date(timestamp))
    }

    fun extensionOf(name: String): String {
        val idx = name.lastIndexOf('.')
        return if (idx in 1 until name.lastIndex) {
            name.substring(idx + 1).lowercase(Locale.ROOT)
        } else {
            ""
        }
    }

    fun mimeTypeFor(fileName: String): String {
        val ext = extensionOf(fileName)
        return when (ext) {
            "pdf" -> "application/pdf"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "docm" -> "application/vnd.ms-word.document.macroEnabled.12"
            "doc" -> "application/msword"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "xlsm" -> "application/vnd.ms-excel.sheet.macroEnabled.12"
            "xls" -> "application/vnd.ms-excel"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            "ppsx" -> "application/vnd.openxmlformats-officedocument.presentationml.slideshow"
            "ppt" -> "application/vnd.ms-powerpoint"
            "csv" -> "text/csv"
            "txt", "md", "log", "json", "xml" -> "text/plain"
            "rtf" -> "application/rtf"
            "odt" -> "application/vnd.oasis.opendocument.text"
            "ods" -> "application/vnd.oasis.opendocument.spreadsheet"
            "odp" -> "application/vnd.oasis.opendocument.presentation"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "svg" -> "image/svg+xml"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "aac" -> "audio/aac"
            "m4a" -> "audio/mp4"
            "mp4" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "avi" -> "video/x-msvideo"
            "zip" -> "application/zip"
            "rar" -> "application/x-rar-compressed"
            "7z" -> "application/x-7z-compressed"
            "apk" -> "application/vnd.android.package-archive"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    fun categoryFor(extension: String, mimeType: String): FileCategory {
        val ext = extension.lowercase(Locale.ROOT)
        return when {
            ext == "pdf" || mimeType == "application/pdf" -> FileCategory.PDFS
            ext in setOf("docx", "docm", "doc", "rtf", "odt") -> FileCategory.WORD
            ext in setOf("xlsx", "xlsm", "xls", "ods") -> FileCategory.SPREADSHEETS
            ext in setOf("pptx", "ppsx", "ppt", "pps", "potx", "odp") -> FileCategory.PRESENTATIONS
            ext in setOf("txt", "md", "csv", "json", "xml", "log") || mimeType.startsWith("text/") -> FileCategory.DOCUMENTS
            ext in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "svg", "heic") || mimeType.startsWith("image/") -> FileCategory.IMAGES
            ext in setOf("mp4", "mkv", "webm", "mov", "avi", "3gp") || mimeType.startsWith("video/") -> FileCategory.VIDEOS
            ext in setOf("mp3", "wav", "m4a", "aac", "ogg", "flac", "opus") || mimeType.startsWith("audio/") -> FileCategory.AUDIO
            ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2") || mimeType.contains("zip") || mimeType.contains("rar") -> FileCategory.ARCHIVES
            ext in setOf("apk", "xapk", "apks") || mimeType == "application/vnd.android.package-archive" -> FileCategory.APPS
            else -> FileCategory.OTHER
        }
    }

    fun iconFor(item: FileItem): ImageVector {
        if (item.isDirectory) return Icons.Outlined.Folder
        return iconForCategory(item.category)
    }

    fun iconForCategory(category: FileCategory): ImageVector = when (category) {
        FileCategory.ALL -> Icons.Outlined.InsertDriveFile
        FileCategory.RECENT -> Icons.Outlined.History
        FileCategory.DOCUMENTS -> Icons.Outlined.Description
        FileCategory.WORD -> Icons.Outlined.Description
        FileCategory.SPREADSHEETS -> Icons.Outlined.TableChart
        FileCategory.PRESENTATIONS -> Icons.Outlined.Slideshow
        FileCategory.PDFS -> Icons.Outlined.PictureAsPdf
        FileCategory.IMAGES -> Icons.Outlined.Image
        FileCategory.VIDEOS -> Icons.Outlined.VideoFile
        FileCategory.AUDIO -> Icons.Outlined.AudioFile
        FileCategory.DOWNLOADS -> Icons.Outlined.Download
        FileCategory.ARCHIVES -> Icons.Outlined.FolderZip
        FileCategory.APPS -> Icons.Outlined.Android
        FileCategory.FAVORITES -> Icons.Outlined.FavoriteBorder
        FileCategory.TRASH -> Icons.Outlined.DeleteOutline
        FileCategory.OTHER -> Icons.Outlined.InsertDriveFile
    }

    fun accentColorFor(category: FileCategory): Color = when (category) {
        FileCategory.PDFS -> FormatPdf
        FileCategory.WORD -> FormatWord
        FileCategory.SPREADSHEETS -> FormatExcel
        FileCategory.PRESENTATIONS -> FormatPowerPoint
        FileCategory.IMAGES -> FormatImage
        FileCategory.VIDEOS -> FormatVideo
        FileCategory.AUDIO -> FormatAudio
        FileCategory.ARCHIVES -> FormatArchive
        FileCategory.APPS -> FormatApps
        FileCategory.DOCUMENTS -> FormatDocs
        FileCategory.DOWNLOADS -> FormatDownloads
        FileCategory.FAVORITES -> FormatImage
        FileCategory.TRASH -> FormatTrash
        FileCategory.RECENT -> SoftPurpleBright
        FileCategory.ALL -> SoftPurpleBright
        FileCategory.OTHER -> FormatText
    }

    fun badgeLabelFor(extension: String, isDirectory: Boolean): String {
        if (isDirectory) return "DIR"
        return extension.ifBlank { "FILE" }.take(4).uppercase(Locale.ROOT)
    }

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_")
        return cleaned.ifBlank { "Untitled" }.take(120)
    }

    fun columnLetter(index: Int): String {
        var n = index
        val sb = StringBuilder()
        while (n >= 0) {
            sb.insert(0, ('A'.code + (n % 26)).toChar())
            n = (n / 26) - 1
        }
        return sb.toString()
    }

    fun cellKey(row: Int, col: Int): String = "${columnLetter(col)}${row + 1}"

    fun shareFile(context: Context, uriString: String, mimeType: String, title: String = "Share file"): Result<Unit> {
        return runCatching {
            val shareUri = toShareableUri(context, uriString)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, shareUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun openWithExternalApp(context: Context, uriString: String, mimeType: String): Result<Unit> {
        return runCatching {
            val viewUri = toShareableUri(context, uriString)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(viewUri, mimeType.ifBlank { "*/*" })
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Open with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    fun parseColorSafe(hex: String?, fallback: Color = Color(0xFF111827)): Color {
        if (hex.isNullOrBlank()) return fallback
        val clean = hex.trim().removePrefix("#")
        return runCatching {
            val parsed = when (clean.length) {
                6 -> android.graphics.Color.parseColor("#$clean")
                8 -> android.graphics.Color.parseColor("#$clean")
                3 -> {
                    val expanded = "${clean[0]}${clean[0]}${clean[1]}${clean[1]}${clean[2]}${clean[2]}"
                    android.graphics.Color.parseColor("#$expanded")
                }
                else -> return@runCatching fallback
            }
            Color(parsed)
        }.getOrDefault(fallback)
    }

    private fun toShareableUri(context: Context, uriString: String): Uri {
        val parsed = Uri.parse(uriString)
        if (parsed.scheme == "content") return parsed
        val file = if (parsed.scheme == "file") File(parsed.path.orEmpty()) else File(uriString)
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }
}
