package com.example.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.File
import java.io.FileOutputStream
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class StagedFileInfo(
    val file: File,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val durationSec: Int,
    val isImage: Boolean,
    val isVideo: Boolean
)

object Formatters {

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unitIdx = 0
        while (value >= 1024.0 && unitIdx < units.lastIndex) {
            value /= 1024.0
            unitIdx++
        }
        val pattern = if (unitIdx <= 1) "#,##0" else "#,##0.#"
        return "${DecimalFormat(pattern).format(value)} ${units[unitIdx]}"
    }

    fun formatDuration(durationSec: Int): String {
        if (durationSec <= 0) return "0:00"
        val hours = durationSec / 3600
        val minutes = (durationSec % 3600) / 60
        val seconds = durationSec % 60
        return if (hours > 0) {
            String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
        }
    }

    fun formatDateHeader(epochSec: Long): String {
        val itemCal = Calendar.getInstance().apply { timeInMillis = epochSec * 1000L }
        val todayCal = Calendar.getInstance()
        val yesterdayCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }

        return when {
            sameDay(itemCal, todayCal) -> "Today"
            sameDay(itemCal, yesterdayCal) -> "Yesterday"
            itemCal.get(Calendar.YEAR) == todayCal.get(Calendar.YEAR) -> {
                SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(epochSec * 1000L))
            }
            else -> {
                SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date(epochSec * 1000L))
            }
        }
    }

    fun formatFullDateTime(epochSec: Long): String {
        return SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault())
            .format(Date(epochSec * 1000L))
    }

    private fun sameDay(a: Calendar, b: Calendar): Boolean {
        return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) &&
            a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
    }

    fun maskApiId(apiId: Int?): String {
        if (apiId == null || apiId <= 0) return "Not configured"
        val raw = apiId.toString()
        if (raw.length <= 3) return "***"
        return "•".repeat(raw.length - 3) + raw.takeLast(3)
    }
}

object FileHelpers {

    fun isImageMime(mimeType: String, fileName: String = ""): Boolean {
        if (mimeType.startsWith("image/", ignoreCase = true)) return true
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "gif", "bmp", "dng", "raw")
    }

    fun isVideoMime(mimeType: String, fileName: String = ""): Boolean {
        if (mimeType.startsWith("video/", ignoreCase = true)) return true
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return ext in setOf("mp4", "mov", "mkv", "avi", "webm", "3gp", "m4v")
    }

    fun stageUriToCache(context: Context, uri: Uri): StagedFileInfo {
        val resolver = context.contentResolver
        var displayName = "file_${System.currentTimeMillis()}"
        var sizeBytes = 0L

        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                    displayName = cursor.getString(nameIdx)
                }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    sizeBytes = cursor.getLong(sizeIdx)
                }
            }
        }

        val mimeType = resolver.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            )
            ?: "application/octet-stream"

        val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val stagingDir = File(context.cacheDir, "upload_staging").apply { mkdirs() }
        val targetFile = File(stagingDir, "${System.currentTimeMillis()}_$safeName")

        resolver.openInputStream(uri)?.use { input ->
            FileOutputStream(targetFile).use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        } ?: error("Unable to read selected file.")

        val actualSize = if (targetFile.length() > 0L) targetFile.length() else sizeBytes
        val isImage = isImageMime(mimeType, displayName)
        val isVideo = isVideoMime(mimeType, displayName)

        var width = 0
        var height = 0
        var durationSec = 0

        if (isImage) {
            runCatching {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(targetFile.absolutePath, opts)
                width = opts.outWidth.coerceAtLeast(0)
                height = opts.outHeight.coerceAtLeast(0)
            }
        } else if (isVideo) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(targetFile.absolutePath)
                    width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    durationSec = (durMs / 1000L).toInt().coerceAtLeast(0)
                } finally {
                    retriever.release()
                }
            }
        }

        return StagedFileInfo(
            file = targetFile,
            displayName = displayName,
            mimeType = mimeType,
            sizeBytes = actualSize,
            width = width,
            height = height,
            durationSec = durationSec,
            isImage = isImage,
            isVideo = isVideo
        )
    }

    fun prepareShareUri(context: Context, sourcePath: String, displayName: String): Uri? {
        val src = File(sourcePath)
        if (!src.exists()) return null
        val shareDir = File(context.cacheDir, "shared").apply { mkdirs() }
        val safeName = displayName.replace(Regex("[^a-zA-Z0-9._ -]"), "_")
        val dest = File(shareDir, safeName.ifBlank { src.name })
        if (src.absolutePath != dest.absolutePath) {
            src.copyTo(dest, overwrite = true)
        }
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            dest
        )
    }

    fun shareFile(context: Context, sourcePath: String, displayName: String, mimeType: String): Boolean {
        val uri = prepareShareUri(context, sourcePath, displayName) ?: return false
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, displayName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, "Share $displayName").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(chooser)
            true
        }.getOrDefault(false)
    }

    fun copyToSafUri(context: Context, sourcePath: String, destinationUri: Uri): Boolean {
        val src = File(sourcePath)
        if (!src.exists()) return false
        return runCatching {
            context.contentResolver.openOutputStream(destinationUri)?.use { output ->
                src.inputStream().use { input ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } != null
        }.getOrDefault(false)
    }

    fun openUrlInCustomTab(context: Context, url: String, toolbarColorArgb: Int) {
        val uri = url.toUri()
        try {
            val params = CustomTabColorSchemeParams.Builder()
                .setToolbarColor(toolbarColorArgb)
                .build()
            val customTabsIntent = CustomTabsIntent.Builder()
                .setDefaultColorSchemeParams(params)
                .setShowTitle(true)
                .build()
            customTabsIntent.launchUrl(context, uri)
        } catch (_: ActivityNotFoundException) {
            runCatching {
                val browserIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(browserIntent)
            }
        }
    }

    fun calculateDirectorySizeBytes(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length()
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun deleteDirectoryContents(dir: File?) {
        if (dir == null || !dir.exists()) return
        dir.listFiles()?.forEach { child ->
            runCatching { child.deleteRecursively() }
        }
    }
}
