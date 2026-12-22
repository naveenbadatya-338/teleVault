package com.example.data.telegram

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicBoolean

data class SplitPartSource(
    val telegramFileId: Int,
    val offset: Long,
    val length: Long,
    val localPath: String? = null
)

/**
 * Media3 ExoPlayer DataSource that presents a multi-part Telegram file (e.g., .part001 + .part002)
 * as a single contiguous, seekable byte stream. Reads directly from disk for already-downloaded
 * parts and uses TDLib byte-range streaming (DownloadFile offset/limit) for remote parts.
 */
@OptIn(UnstableApi::class)
class TelegramSplitDataSource(
    private val parts: List<SplitPartSource>,
    private val totalSize: Long,
    private val readRange: suspend (fileId: Int, offset: Long, length: Int, isCancelled: () -> Boolean) -> ByteArray?
) : BaseDataSource(/* isNetwork = */ true) {

    private var activeUri: Uri? = null
    private var currentPosition: Long = 0L
    private var bytesRemaining: Long = C.LENGTH_UNSET.toLong()
    private val closed = AtomicBoolean(false)

    // Small internal read buffer to avoid hitting TDLib on every tiny MP4 atom read
    private var bufferPartIndex: Int = -1
    private var bufferStartOffsetInPart: Long = 0L
    private var bufferBytes: ByteArray = ByteArray(0)

    private var openLocalFile: RandomAccessFile? = null
    private var openLocalPartIndex: Int = -1

    override fun open(dataSpec: DataSpec): Long {
        closed.set(false)
        activeUri = dataSpec.uri
        transferInitializing(dataSpec)

        currentPosition = dataSpec.position.coerceAtLeast(0L)
        if (currentPosition >= totalSize) {
            bytesRemaining = 0L
            transferStarted(dataSpec)
            return 0L
        }

        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            minOf(dataSpec.length, totalSize - currentPosition)
        } else {
            totalSize - currentPosition
        }

        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(target: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (closed.get()) return C.RESULT_END_OF_INPUT
        if (bytesRemaining == 0L || currentPosition >= totalSize) return C.RESULT_END_OF_INPUT

        val maxToRead = if (bytesRemaining == C.LENGTH_UNSET.toLong()) {
            length
        } else {
            minOf(length.toLong(), bytesRemaining).toInt()
        }

        val partIndex = findPartIndex(currentPosition)
        if (partIndex < 0) return C.RESULT_END_OF_INPUT

        val part = parts[partIndex]
        val offsetInPart = currentPosition - part.offset
        val remainingInPart = part.length - offsetInPart
        val readLimit = minOf(maxToRead.toLong(), remainingInPart).toInt()
        if (readLimit <= 0) return C.RESULT_END_OF_INPUT

        val localPath = part.localPath?.takeIf { File(it).exists() && File(it).length() >= part.length }
        val bytesRead = if (localPath != null) {
            readFromLocalFile(partIndex, localPath, offsetInPart, target, offset, readLimit)
        } else {
            readFromTelegramBuffer(partIndex, part, offsetInPart, target, offset, readLimit)
        }

        if (bytesRead <= 0) {
            if (closed.get()) return C.RESULT_END_OF_INPUT
            throw IOException("Failed to stream part ${partIndex + 1}/${parts.size} from Telegram.")
        }

        currentPosition += bytesRead
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
            bytesRemaining -= bytesRead
        }
        bytesTransferred(bytesRead)
        return bytesRead
    }

    private fun readFromLocalFile(
        partIndex: Int,
        localPath: String,
        offsetInPart: Long,
        target: ByteArray,
        targetOffset: Int,
        length: Int
    ): Int {
        if (openLocalPartIndex != partIndex || openLocalFile == null) {
            closeLocalFile()
            openLocalFile = RandomAccessFile(localPath, "r")
            openLocalPartIndex = partIndex
        }
        val raf = openLocalFile ?: return -1
        raf.seek(offsetInPart)
        return raf.read(target, targetOffset, length)
    }

    private fun readFromTelegramBuffer(
        partIndex: Int,
        part: SplitPartSource,
        offsetInPart: Long,
        target: ByteArray,
        targetOffset: Int,
        length: Int
    ): Int {
        val bufferEnd = bufferStartOffsetInPart + bufferBytes.size
        val cacheHit = bufferPartIndex == partIndex &&
            offsetInPart >= bufferStartOffsetInPart &&
            offsetInPart < bufferEnd

        if (!cacheHit) {
            val remainingInPart = part.length - offsetInPart
            val fetchSize = minOf(STREAM_BUFFER_BYTES.toLong(), remainingInPart).toInt()
            val fetched = runBlocking {
                readRange(part.telegramFileId, offsetInPart, fetchSize) { closed.get() }
            } ?: return -1

            if (fetched.isEmpty()) return -1
            bufferPartIndex = partIndex
            bufferStartOffsetInPart = offsetInPart
            bufferBytes = fetched
        }

        val innerOffset = (offsetInPart - bufferStartOffsetInPart).toInt()
        val available = bufferBytes.size - innerOffset
        val count = minOf(length, available)
        if (count <= 0) return -1
        System.arraycopy(bufferBytes, innerOffset, target, targetOffset, count)
        return count
    }

    private fun findPartIndex(position: Long): Int {
        for (i in parts.indices) {
            val p = parts[i]
            if (position >= p.offset && position < p.offset + p.length) {
                return i
            }
        }
        return -1
    }

    private fun closeLocalFile() {
        runCatching { openLocalFile?.close() }
        openLocalFile = null
        openLocalPartIndex = -1
    }

    override fun getUri(): Uri? = activeUri

    override fun close() {
        closed.set(true)
        closeLocalFile()
        bufferBytes = ByteArray(0)
        bufferPartIndex = -1
        if (activeUri != null) {
            activeUri = null
            transferEnded()
        }
    }

    class Factory(
        private val parts: List<SplitPartSource>,
        private val totalSize: Long,
        private val readRange: suspend (fileId: Int, offset: Long, length: Int, isCancelled: () -> Boolean) -> ByteArray?
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            TelegramSplitDataSource(parts, totalSize, readRange)
    }

    companion object {
        // 1 MB read buffer balances fast seeks (moov atom) with smooth streaming throughput
        private const val STREAM_BUFFER_BYTES = 1 * 1024 * 1024

        fun buildParts(rawParts: List<com.example.data.local.MediaItemEntity>): Pair<List<SplitPartSource>, Long> {
            var cursor = 0L
            val sources = rawParts.map { item ->
                val len = item.fileSizeBytes.coerceAtLeast(0L)
                val src = SplitPartSource(
                    telegramFileId = item.telegramFileId,
                    offset = cursor,
                    length = len,
                    localPath = item.localFilePath
                )
                cursor += len
                src
            }
            return sources to cursor
        }
    }
}
