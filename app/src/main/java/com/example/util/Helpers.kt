package com.example.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.StatFs
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class UriFileMetadata(
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String
)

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

data class ThumbnailResult(
    val path: String,
    val width: Int,
    val height: Int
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

    fun queryUriMetadata(context: Context, uri: Uri): UriFileMetadata {
        val resolver = context.contentResolver
        var displayName = "file_${System.currentTimeMillis()}"
        var sizeBytes = 0L

        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        displayName = cursor.getString(nameIdx)
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                }
            }
        }

        if (sizeBytes <= 0L) {
            runCatching {
                resolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                    if (afd.length > 0L) sizeBytes = afd.length
                }
            }
        }

        val mimeType = resolver.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(
                displayName.substringAfterLast('.', "").lowercase(Locale.ROOT)
            )
            ?: "application/octet-stream"

        return UriFileMetadata(
            displayName = displayName,
            sizeBytes = sizeBytes,
            mimeType = mimeType
        )
    }

    fun getAvailableBytes(dir: File): Long {
        return runCatching {
            dir.mkdirs()
            StatFs(dir.absolutePath).availableBytes
        }.getOrDefault(Long.MAX_VALUE)
    }

    private fun checkFreeSpaceOrThrow(stagingDir: File, requiredBytes: Long) {
        if (requiredBytes <= 0L) return
        val safetyBuffer = 64L * 1024L * 1024L
        val available = getAvailableBytes(stagingDir)
        if (available < requiredBytes + safetyBuffer) {
            throw IOException(
                "Not enough free storage to stage ${Formatters.formatBytes(requiredBytes)} " +
                    "(${Formatters.formatBytes(available)} available)."
            )
        }
    }

    fun stageUriToCache(context: Context, uri: Uri): StagedFileInfo {
        val resolver = context.contentResolver
        val meta = queryUriMetadata(context, uri)
        val displayName = meta.displayName
        val sizeBytes = meta.sizeBytes
        val mimeType = meta.mimeType

        val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val stagingDir = File(context.cacheDir, "upload_staging").apply { mkdirs() }
        checkFreeSpaceOrThrow(stagingDir, sizeBytes)
        val targetFile = File(stagingDir, "${System.currentTimeMillis()}_$safeName")

        try {
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output, bufferSize = 256 * 1024)
                }
            } ?: throw IOException("Unable to read selected file.")
        } catch (t: Throwable) {
            runCatching { targetFile.delete() }
            throw t
        }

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

    /**
     * Stages a single byte range [partOffset, partOffset + partLength) from a content URI
     * to a temporary cache file using O(1) FileChannel seek when supported, or loop-skipping otherwise.
     */
    fun stageUriChunkToCache(
        context: Context,
        uri: Uri,
        partDisplayName: String,
        partOffset: Long,
        partLength: Long,
        onCancelled: () -> Boolean = { false }
    ): File {
        val resolver = context.contentResolver
        val stagingDir = File(context.cacheDir, "upload_staging").apply { mkdirs() }
        checkFreeSpaceOrThrow(stagingDir, partLength)

        val safeName = partDisplayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val targetFile = File(stagingDir, "${System.currentTimeMillis()}_$safeName")
        val buffer = ByteArray(256 * 1024)

        try {
            val copied = trySeekableChunkCopy(resolver, uri, targetFile, partOffset, partLength, buffer, onCancelled)
            if (!copied) {
                streamSkipChunkCopy(resolver, uri, targetFile, partOffset, partLength, buffer, onCancelled)
            }
            if (onCancelled()) {
                runCatching { targetFile.delete() }
                throw IOException("Upload cancelled.")
            }
            if (targetFile.length() == 0L) {
                runCatching { targetFile.delete() }
                throw IOException("Chunk file is empty.")
            }
            return targetFile
        } catch (t: Throwable) {
            runCatching { targetFile.delete() }
            throw t
        }
    }

    private fun trySeekableChunkCopy(
        resolver: android.content.ContentResolver,
        uri: Uri,
        targetFile: File,
        partOffset: Long,
        partLength: Long,
        buffer: ByteArray,
        onCancelled: () -> Boolean
    ): Boolean {
        return try {
            resolver.openFileDescriptor(uri, "r")?.use { pfd ->
                FileInputStream(pfd.fileDescriptor).use { input ->
                    val channel = input.channel
                    channel.position(partOffset)
                    FileOutputStream(targetFile).use { output ->
                        var remaining = partLength
                        while (remaining > 0L && !onCancelled()) {
                            val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                            val read = input.read(buffer, 0, toRead)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            remaining -= read
                        }
                    }
                }
                true
            } ?: false
        } catch (_: Throwable) {
            runCatching { targetFile.delete() }
            false
        }
    }

    private fun streamSkipChunkCopy(
        resolver: android.content.ContentResolver,
        uri: Uri,
        targetFile: File,
        partOffset: Long,
        partLength: Long,
        buffer: ByteArray,
        onCancelled: () -> Boolean
    ) {
        resolver.openInputStream(uri)?.use { input ->
            // Skip reliably (InputStream.skip may return fewer bytes than requested)
            var toSkip = partOffset
            while (toSkip > 0L && !onCancelled()) {
                val skipped = input.skip(toSkip)
                if (skipped > 0L) {
                    toSkip -= skipped
                } else {
                    val read = input.read(buffer, 0, minOf(buffer.size.toLong(), toSkip).toInt())
                    if (read <= 0) throw IOException("Unexpected end of file while seeking to part.")
                    toSkip -= read
                }
            }
            FileOutputStream(targetFile).use { output ->
                var remaining = partLength
                while (remaining > 0L && !onCancelled()) {
                    val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                    val read = input.read(buffer, 0, toRead)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    remaining -= read
                }
            }
        } ?: throw IOException("Unable to open selected file.")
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

    fun generateVideoThumbnail(
        videoPath: String,
        outputFile: File,
        maxDimension: Int = 320
    ): ThumbnailResult? {
        val source = File(videoPath)
        if (!source.exists()) return null
        return runCatching {
            val retriever = MediaMetadataRetriever()
            val frame = try {
                retriever.setDataSource(source.absolutePath)
                retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.frameAtTime
            } finally {
                runCatching { retriever.release() }
            } ?: return@runCatching null

            val scaled = scaleBitmapDown(frame, maxDimension)
            outputFile.parentFile?.mkdirs()
            FileOutputStream(outputFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            val result = ThumbnailResult(
                path = outputFile.absolutePath,
                width = scaled.width,
                height = scaled.height
            )
            if (scaled !== frame) scaled.recycle()
            frame.recycle()
            result
        }.getOrNull()
    }

    fun generateImageThumbnail(
        imagePath: String,
        outputFile: File,
        maxDimension: Int = 320
    ): ThumbnailResult? {
        val source = File(imagePath)
        if (!source.exists()) return null
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(source.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDimension * 2 ||
                bounds.outHeight / sampleSize > maxDimension * 2
            ) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeFile(source.absolutePath, decodeOpts)
                ?: return@runCatching null
            val scaled = scaleBitmapDown(bitmap, maxDimension)
            outputFile.parentFile?.mkdirs()
            FileOutputStream(outputFile).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
            }
            val result = ThumbnailResult(
                path = outputFile.absolutePath,
                width = scaled.width,
                height = scaled.height
            )
            if (scaled !== bitmap) scaled.recycle()
            bitmap.recycle()
            result
        }.getOrNull()
    }

    data class UriMediaPreview(
        val width: Int = 0,
        val height: Int = 0,
        val durationSec: Int = 0,
        val thumbnail: ThumbnailResult? = null
    )

    /**
     * Reads video dimensions, duration, and a preview thumbnail directly from a content URI
     * without copying the multi-GB source file into cache.
     */
    fun extractMediaPreviewFromUri(
        context: Context,
        uri: Uri,
        isVideo: Boolean,
        isImage: Boolean,
        outputFile: File,
        maxDimension: Int = 320
    ): UriMediaPreview {
        if (isVideo) {
            return runCatching {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(context, uri)
                    val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    val durSec = (durMs / 1000L).toInt().coerceAtLeast(0)
                    val frame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: retriever.frameAtTime
                    val thumb = frame?.let { bmp ->
                        val scaled = scaleBitmapDown(bmp, maxDimension)
                        outputFile.parentFile?.mkdirs()
                        FileOutputStream(outputFile).use { out ->
                            scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
                        }
                        val res = ThumbnailResult(outputFile.absolutePath, scaled.width, scaled.height)
                        if (scaled !== bmp) scaled.recycle()
                        bmp.recycle()
                        res
                    }
                    UriMediaPreview(width = w, height = h, durationSec = durSec, thumbnail = thumb)
                } finally {
                    runCatching { retriever.release() }
                }
            }.getOrDefault(UriMediaPreview())
        }
        if (isImage) {
            return runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                val w = bounds.outWidth.coerceAtLeast(0)
                val h = bounds.outHeight.coerceAtLeast(0)
                var sampleSize = 1
                while (w / sampleSize > maxDimension * 2 || h / sampleSize > maxDimension * 2) {
                    sampleSize *= 2
                }
                val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val bmp = context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, decodeOpts)
                }
                val thumb = bmp?.let {
                    val scaled = scaleBitmapDown(it, maxDimension)
                    outputFile.parentFile?.mkdirs()
                    FileOutputStream(outputFile).use { out ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
                    }
                    val res = ThumbnailResult(outputFile.absolutePath, scaled.width, scaled.height)
                    if (scaled !== it) scaled.recycle()
                    it.recycle()
                    res
                }
                UriMediaPreview(width = w, height = h, thumbnail = thumb)
            }.getOrDefault(UriMediaPreview())
        }
        return UriMediaPreview()
    }

    private fun scaleBitmapDown(bitmap: Bitmap, maxDimension: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDimension && h <= maxDimension) return bitmap
        val ratio = maxDimension.toFloat() / maxOf(w, h).toFloat()
        val newW = (w * ratio).toInt().coerceAtLeast(1)
        val newH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, newW, newH, true)
    }
}
