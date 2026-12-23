package com.example.data.telegram

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.data.local.SecureCredentialStore
import com.example.data.local.TeleVaultDatabase
import com.example.data.model.SplitPartMeta
import com.example.data.model.UploadStatus
import com.example.data.model.UploadTask
import com.example.util.FileHelpers
import com.example.util.Formatters
import com.example.util.NetworkUtils
import com.example.util.VaultCrypto
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class DuplicateCheckResult(
    val uniqueUris: List<Uri>,
    val duplicateUris: List<Uri>,
    val duplicateNames: List<String>
)

data class LargeFileInfo(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val partCount: Int
)

/**
 * Manages a strictly sequential background upload queue backed by TDLib with:
 * - Lazy single-file staging & free-space checks (prevents multi-GB cache exhaustion)
 * - Streaming chunk-by-chunk splitting for files exceeding Telegram's 2 GB / 4 GB limits
 * - Proper waiting for TDLib send completion before staging the next file/part
 * - Guaranteed temp-file cleanup on success, failure, and cancellation
 */
class UploadQueueManager(
    private val context: Context,
    private val tdLibManager: TdLibManager,
    private val credentialStore: SecureCredentialStore,
    private val database: TeleVaultDatabase
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueChannel = Channel<String>(Channel.UNLIMITED)
    private val cancelledIds = ConcurrentHashMap.newKeySet<String>()
    private val activeWaiters = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val speedTrackers = ConcurrentHashMap<String, Pair<Long, Long>>() // taskId -> (lastTimeMs, lastBytes)

    private val _isPaused = MutableStateFlow(false)
    val isPaused: StateFlow<Boolean> = _isPaused.asStateFlow()

    private val _tasks = MutableStateFlow<List<UploadTask>>(emptyList())
    val tasks: StateFlow<List<UploadTask>> = _tasks.asStateFlow()

    private val _errors = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val errors: SharedFlow<String> = _errors.asSharedFlow()

    init {
        scope.launch {
            tdLibManager.fileUpdates.collect { file ->
                onTdFileProgress(file)
            }
        }
        scope.launch {
            tdLibManager.messageSendSucceeded.collect { update ->
                onMessageSucceeded(update.oldMessageId, update.message)
            }
        }
        scope.launch {
            tdLibManager.messageSendFailed.collect { update ->
                onMessageFailed(update.oldMessageId, update.error?.message ?: "Upload failed.")
            }
        }
        scope.launch {
            for (taskId in queueChannel) {
                processTask(taskId)
            }
        }
    }

    fun getMaxUploadBytes(): Long {
        return if (tdLibManager.currentUser.value?.isPremium == true) {
            TdLibManager.MAX_UPLOAD_BYTES_PREMIUM
        } else {
            TdLibManager.MAX_UPLOAD_BYTES_STANDARD
        }
    }

    suspend fun findOversizedFiles(uris: List<Uri>): List<LargeFileInfo> {
        val maxBytes = getMaxUploadBytes()
        val partSize = TdLibManager.SPLIT_PART_SIZE_BYTES
        return uris.mapNotNull { uri ->
            val meta = FileHelpers.queryUriMetadata(context, uri)
            if (meta.sizeBytes > maxBytes) {
                val parts = ((meta.sizeBytes + partSize - 1L) / partSize).toInt().coerceAtLeast(2)
                LargeFileInfo(
                    uri = uri,
                    displayName = meta.displayName,
                    mimeType = meta.mimeType,
                    sizeBytes = meta.sizeBytes,
                    partCount = parts
                )
            } else null
        }
    }

    suspend fun checkDuplicates(uris: List<Uri>, targetChatId: Long): DuplicateCheckResult {
        val unique = mutableListOf<Uri>()
        val dupUris = mutableListOf<Uri>()
        val dupNames = mutableListOf<String>()

        for (uri in uris) {
            val meta = FileHelpers.queryUriMetadata(context, uri)
            val existing = if (meta.displayName.isNotBlank() && meta.sizeBytes > 0L) {
                database.mediaItemDao().findDuplicate(targetChatId, meta.displayName, meta.sizeBytes)
            } else null

            if (existing != null) {
                dupUris += uri
                dupNames += meta.displayName
            } else {
                unique += uri
            }
        }
        return DuplicateCheckResult(unique, dupUris, dupNames)
    }

    fun enqueueUris(
        uris: List<Uri>,
        targetChatId: Long,
        targetFolderName: String,
        forceDocument: Boolean = false
    ) {
        if (uris.isEmpty() || targetChatId == 0L) return
        val asOriginal = forceDocument || credentialStore.uploadAsOriginalDocument.value

        scope.launch {
            val newTasks = uris.map { uri ->
                val meta = FileHelpers.queryUriMetadata(context, uri)
                UploadTask(
                    id = UUID.randomUUID().toString(),
                    sourceUri = uri,
                    displayName = meta.displayName,
                    mimeType = meta.mimeType,
                    targetChatId = targetChatId,
                    targetFolderName = targetFolderName,
                    asOriginalDocument = asOriginal,
                    totalBytes = meta.sizeBytes,
                    status = UploadStatus.QUEUED
                )
            }

            if (newTasks.isNotEmpty()) {
                _tasks.update { it + newTasks }
                syncForegroundService()
                newTasks.forEach { queueChannel.trySend(it.id) }
            }
        }
    }

    /**
     * Queues a large file (>2 GB / >4 GB) as sequential compressed-free binary parts
     * named "<filename>.part001", "<filename>.part002", etc. Each part is staged right
     * before upload and deleted immediately after completion.
     */
    fun enqueueSplitFile(
        info: LargeFileInfo,
        targetChatId: Long,
        targetFolderName: String
    ) {
        if (targetChatId == 0L || info.sizeBytes <= 0L) return
        val partSize = TdLibManager.SPLIT_PART_SIZE_BYTES
        val partCount = ((info.sizeBytes + partSize - 1L) / partSize).toInt().coerceAtLeast(2)
        val groupId = UUID.randomUUID().toString().replace("-", "").take(10)

        scope.launch {
            val isOrigVideo = FileHelpers.isVideoMime(info.mimeType, info.displayName)
            val isOrigImage = FileHelpers.isImageMime(info.mimeType, info.displayName)
            val thumbDir = File(context.filesDir, "tdlib/thumbnails").apply { mkdirs() }
            val previewThumbFile = File(thumbDir, "split_${groupId}.jpg")
            val preview = if (isOrigVideo || isOrigImage) {
                FileHelpers.extractMediaPreviewFromUri(
                    context = context,
                    uri = info.uri,
                    isVideo = isOrigVideo,
                    isImage = isOrigImage,
                    outputFile = previewThumbFile
                )
            } else {
                FileHelpers.UriMediaPreview()
            }

            val newTasks = (0 until partCount).map { idx ->
                val offset = idx.toLong() * partSize
                val length = minOf(partSize, info.sizeBytes - offset)
                val partNum = idx + 1
                val partSuffix = String.format(Locale.US, ".part%03d", partNum)
                val partDisplayName = "${info.displayName}$partSuffix"
                val taggedCaption = SplitPartMeta.formatCaption(
                    partDisplayName = partDisplayName,
                    groupId = groupId,
                    originalName = info.displayName,
                    originalMime = info.mimeType,
                    partIndex = partNum,
                    partCount = partCount,
                    totalBytes = info.sizeBytes,
                    durationSec = preview.durationSec,
                    width = preview.width,
                    height = preview.height
                )
                UploadTask(
                    id = UUID.randomUUID().toString(),
                    sourceUri = info.uri,
                    displayName = partDisplayName,
                    mimeType = "application/octet-stream",
                    targetChatId = targetChatId,
                    targetFolderName = targetFolderName,
                    asOriginalDocument = true,
                    width = preview.width,
                    height = preview.height,
                    durationSec = preview.durationSec,
                    totalBytes = length,
                    status = UploadStatus.QUEUED,
                    partOffset = offset,
                    partLength = length,
                    partIndex = partNum,
                    partCount = partCount,
                    splitGroupId = groupId,
                    splitOriginalName = info.displayName,
                    splitOriginalMime = info.mimeType,
                    splitTotalBytes = info.sizeBytes,
                    captionOverride = taggedCaption,
                    thumbnailPathOverride = if (idx == 0) preview.thumbnail?.path else null
                )
            }
            _tasks.update { it + newTasks }
            syncForegroundService()
            newTasks.forEach { queueChannel.trySend(it.id) }
        }
    }

    fun cancelTask(taskId: String) {
        cancelledIds.add(taskId)
        val task = _tasks.value.firstOrNull { it.id == taskId }
        if (task != null) {
            deleteTempFile(task.stagedFilePath)
            if (task.status == UploadStatus.UPLOADING && task.messageId != 0L) {
                scope.launch {
                    tdLibManager.cancelMessageSend(task.targetChatId, task.messageId)
                }
            }
        }
        activeWaiters.remove(taskId)?.complete(Unit)
        _tasks.update { list -> list.filterNot { it.id == taskId } }
        syncForegroundService()
    }

    fun retryTask(taskId: String) {
        cancelledIds.remove(taskId)
        _tasks.update { list ->
            list.map { task ->
                if (task.id == taskId && task.status == UploadStatus.FAILED) {
                    task.copy(
                        status = UploadStatus.QUEUED,
                        stagedFilePath = null,
                        isStaging = false,
                        errorMessage = null,
                        bytesUploaded = 0L,
                        messageId = 0L,
                        telegramFileId = 0
                    )
                } else task
            }
        }
        syncForegroundService()
        queueChannel.trySend(taskId)
    }

    fun dismissTask(taskId: String) {
        cancelTask(taskId)
    }

    fun clearCompleted() {
        _tasks.update { list -> list.filterNot { it.status == UploadStatus.COMPLETED } }
        syncForegroundService()
    }

    fun pauseAll() {
        _isPaused.value = true
        _tasks.update { list ->
            list.map { if (it.status == UploadStatus.QUEUED) it.copy(isPaused = true) else it }
        }
    }

    fun resumeAll() {
        _isPaused.value = false
        _tasks.update { list ->
            list.map {
                if (it.status == UploadStatus.QUEUED) it.copy(isPaused = false, waitingForWifi = false) else it
            }
        }
    }

    private suspend fun processTask(taskId: String) {
        if (cancelledIds.contains(taskId)) return
        val initialTask = _tasks.value.firstOrNull { it.id == taskId } ?: return
        if (initialTask.status != UploadStatus.QUEUED) return

        // Wait while paused or on cellular when Wi-Fi-only uploads are enabled
        while (!cancelledIds.contains(taskId)) {
            val paused = _isPaused.value
            val needsWifi = credentialStore.wifiOnlyUploads.value && !NetworkUtils.isOnUnmeteredWifi(context)
            if (!paused && !needsWifi) break
            updateTask(taskId) { it.copy(isPaused = paused, waitingForWifi = needsWifi) }
            delay(2000L)
        }
        if (cancelledIds.contains(taskId)) return
        val task = _tasks.value.firstOrNull { it.id == taskId } ?: return
        if (task.status != UploadStatus.QUEUED) return

        updateTask(taskId) {
            it.copy(
                status = UploadStatus.UPLOADING,
                isStaging = true,
                isPaused = false,
                waitingForWifi = false,
                errorMessage = null
            )
        }
        syncForegroundService()

        var stagedPath: String? = null
        var uploadDisplayName = task.displayName
        var encryptedFlag = false
        try {
            var isImage: Boolean
            var isVideo: Boolean
            val width: Int
            val height: Int
            val durationSec: Int
            var totalSize: Long

            if (task.isSplitPart) {
                val chunkFile = FileHelpers.stageUriChunkToCache(
                    context = context,
                    uri = task.sourceUri,
                    partDisplayName = task.displayName,
                    partOffset = task.partOffset,
                    partLength = task.partLength,
                    onCancelled = { cancelledIds.contains(taskId) }
                )
                stagedPath = chunkFile.absolutePath
                isImage = false
                isVideo = false
                width = 0
                height = 0
                durationSec = 0
                totalSize = chunkFile.length()
            } else {
                val existingPath = task.stagedFilePath?.takeIf { File(it).exists() }
                if (existingPath != null) {
                    val file = File(existingPath)
                    stagedPath = existingPath
                    isImage = FileHelpers.isImageMime(task.mimeType, task.displayName)
                    isVideo = FileHelpers.isVideoMime(task.mimeType, task.displayName)
                    width = task.width
                    height = task.height
                    durationSec = task.durationSec
                    totalSize = file.length().coerceAtLeast(task.totalBytes)
                } else {
                    val staged = FileHelpers.stageUriToCache(context, task.sourceUri)
                    stagedPath = staged.file.absolutePath
                    isImage = staged.isImage
                    isVideo = staged.isVideo
                    width = staged.width
                    height = staged.height
                    durationSec = staged.durationSec
                    totalSize = staged.sizeBytes
                }
            }

            if (cancelledIds.remove(taskId)) {
                deleteTempFile(stagedPath)
                syncForegroundService()
                return
            }

            // Optional client-side E2EE encryption before upload (non-split files)
            if (!task.isSplitPart && credentialStore.e2eeEnabled.value) {
                val passphrase = credentialStore.getE2eePassphrase()
                if (!passphrase.isNullOrBlank() && stagedPath != null) {
                    val srcFile = File(stagedPath)
                    val encFile = File(srcFile.parentFile, "${srcFile.name}.tvenc")
                    VaultCrypto.encryptFile(srcFile, encFile, passphrase)
                    runCatching { srcFile.delete() }
                    stagedPath = encFile.absolutePath
                    uploadDisplayName = VaultCrypto.toEncryptedFileName(task.displayName)
                    totalSize = encFile.length()
                    isImage = false
                    isVideo = false
                    encryptedFlag = true
                }
            }

            // Catch files whose true size was unknown via OpenableColumns.SIZE until staged
            val maxAllowed = getMaxUploadBytes()
            if (totalSize > maxAllowed) {
                deleteTempFile(stagedPath)
                val limitLabel = if (tdLibManager.currentUser.value?.isPremium == true) "4 GB" else "2 GB"
                val msg = "\"${task.displayName}\" (${Formatters.formatBytes(totalSize)}) exceeds Telegram's $limitLabel limit."
                updateTask(taskId) {
                    it.copy(
                        stagedFilePath = null,
                        isStaging = false,
                        totalBytes = totalSize,
                        status = UploadStatus.FAILED,
                        errorMessage = msg
                    )
                }
                _errors.tryEmit(msg)
                syncForegroundService()
                return
            }

            updateTask(taskId) {
                it.copy(
                    displayName = uploadDisplayName,
                    stagedFilePath = stagedPath,
                    isStaging = false,
                    width = width,
                    height = height,
                    durationSec = durationSec,
                    totalBytes = totalSize,
                    isEncryptedUpload = encryptedFlag
                )
            }
            speedTrackers[taskId] = System.currentTimeMillis() to 0L

            val completion = CompletableDeferred<Unit>()
            activeWaiters[taskId] = completion

            val sentMsg = tdLibManager.sendFileMessage(
                chatId = task.targetChatId,
                localFilePath = stagedPath,
                displayName = uploadDisplayName,
                isImage = isImage,
                isVideo = isVideo,
                width = width,
                height = height,
                durationSec = durationSec,
                asOriginalDocument = task.asOriginalDocument || task.isSplitPart || encryptedFlag,
                captionOverride = task.captionOverride,
                thumbnailPathOverride = if (encryptedFlag) null else task.thumbnailPathOverride
            )

            if (cancelledIds.remove(taskId)) {
                activeWaiters.remove(taskId)
                tdLibManager.cancelMessageSend(task.targetChatId, sentMsg.id)
                deleteTempFile(stagedPath)
                syncForegroundService()
                return
            }

            val tdFileId = extractFileId(sentMsg.content)
            updateTask(taskId) {
                it.copy(
                    messageId = sentMsg.id,
                    telegramFileId = tdFileId,
                    totalBytes = totalSize,
                    status = if (sentMsg.sendingState == null) UploadStatus.COMPLETED else UploadStatus.UPLOADING
                )
            }
            syncForegroundService()

            if (sentMsg.sendingState == null) {
                activeWaiters.remove(taskId)
                cleanupAndAutoClear(taskId, stagedPath)
            } else {
                // Hold the sequential queue until TDLib confirms success, failure, or cancellation
                completion.await()
            }
        } catch (t: Throwable) {
            activeWaiters.remove(taskId)
            deleteTempFile(stagedPath)
            if (!cancelledIds.remove(taskId)) {
                Log.e(TAG, "Upload failed for ${task.displayName}", t)
                val friendly = friendlyUploadError(t.message)
                updateTask(taskId) {
                    it.copy(
                        stagedFilePath = null,
                        isStaging = false,
                        status = UploadStatus.FAILED,
                        errorMessage = friendly
                    )
                }
                _errors.tryEmit("${task.displayName}: $friendly")
            }
            syncForegroundService()
        }
    }

    private fun onTdFileProgress(file: TdApi.File) {
        val uploaded = file.remote?.uploadedSize ?: 0L
        val isDone = file.remote?.isUploadingCompleted == true
        val expected = if (file.expectedSize > 0) file.expectedSize else file.size
        val nowMs = System.currentTimeMillis()

        var updatedAny = false
        _tasks.update { list ->
            list.map { task ->
                if (task.telegramFileId == file.id && task.status == UploadStatus.UPLOADING) {
                    updatedAny = true
                    val newBytes = if (isDone) expected else uploaded.coerceAtLeast(task.bytesUploaded)
                    val newTotal = expected.coerceAtLeast(task.totalBytes)
                    val tracker = speedTrackers[task.id]
                    var speed = task.speedBytesPerSec
                    if (tracker != null && nowMs - tracker.first >= 500L) {
                        val deltaBytes = (newBytes - tracker.second).coerceAtLeast(0L)
                        val deltaMs = (nowMs - tracker.first).coerceAtLeast(1L)
                        val sample = (deltaBytes * 1000L) / deltaMs
                        speed = if (speed <= 0L) sample else (speed * 7L + sample * 3L) / 10L
                        speedTrackers[task.id] = nowMs to newBytes
                    } else if (tracker == null) {
                        speedTrackers[task.id] = nowMs to newBytes
                    }
                    val eta = if (speed > 0L && newTotal > newBytes) {
                        (newTotal - newBytes) / speed
                    } else -1L
                    task.copy(
                        bytesUploaded = newBytes,
                        totalBytes = newTotal,
                        speedBytesPerSec = speed,
                        etaSeconds = eta
                    )
                } else task
            }
        }
        if (updatedAny) {
            syncForegroundService()
        }
    }

    private fun onMessageSucceeded(oldMessageId: Long, message: TdApi.Message) {
        val matched = _tasks.value.firstOrNull { it.messageId == oldMessageId } ?: return
        speedTrackers.remove(matched.id)
        updateTask(matched.id) {
            it.copy(
                messageId = message.id,
                stagedFilePath = null,
                isStaging = false,
                bytesUploaded = it.totalBytes,
                speedBytesPerSec = 0L,
                etaSeconds = -1L,
                status = UploadStatus.COMPLETED
            )
        }
        cleanupAndAutoClear(matched.id, matched.stagedFilePath)
        activeWaiters.remove(matched.id)?.complete(Unit)
        syncForegroundService()
    }

    private fun onMessageFailed(oldMessageId: Long, errorMsg: String) {
        val matched = _tasks.value.firstOrNull { it.messageId == oldMessageId } ?: return
        deleteTempFile(matched.stagedFilePath)
        val friendly = friendlyUploadError(errorMsg)
        updateTask(matched.id) {
            it.copy(
                stagedFilePath = null,
                isStaging = false,
                status = UploadStatus.FAILED,
                errorMessage = friendly
            )
        }
        _errors.tryEmit("${matched.displayName}: $friendly")
        activeWaiters.remove(matched.id)?.complete(Unit)
        syncForegroundService()
    }

    private fun friendlyUploadError(raw: String?): String {
        val msg = raw.orEmpty()
        val isPremium = tdLibManager.currentUser.value?.isPremium == true
        val limitLabel = if (isPremium) "4 GB" else "2 GB"
        return when {
            msg.contains("FILE_TOO_BIG", ignoreCase = true) ||
                msg.contains("DOCUMENT_TOO_BIG", ignoreCase = true) ||
                msg.contains("size exceeds", ignoreCase = true) ||
                msg.contains("too big", ignoreCase = true) ||
                msg.contains("too large", ignoreCase = true) ||
                msg.contains("FILE_PARTS_INVALID", ignoreCase = true) ->
                "Exceeds Telegram's $limitLabel per-file limit."
            msg.contains("ENOSPC", ignoreCase = true) ||
                msg.contains("No space left", ignoreCase = true) ||
                msg.contains("Not enough free storage", ignoreCase = true) ->
                msg.ifBlank { "Not enough free storage on device." }
            msg.isBlank() -> "Upload failed."
            else -> msg
        }
    }

    private fun deleteTempFile(path: String?) {
        if (!path.isNullOrBlank()) {
            runCatching { File(path).delete() }
        }
    }

    private fun cleanupAndAutoClear(taskId: String, stagedPath: String?) {
        deleteTempFile(stagedPath)
        scope.launch {
            delay(4000L)
            _tasks.update { list ->
                list.filterNot { it.id == taskId && it.status == UploadStatus.COMPLETED }
            }
            syncForegroundService()
        }
    }

    private fun syncForegroundService() {
        val activeTasks = _tasks.value.filter {
            it.status == UploadStatus.QUEUED || it.status == UploadStatus.UPLOADING
        }
        if (activeTasks.isEmpty()) {
            UploadForegroundService.stop(context)
        } else {
            val current = activeTasks.firstOrNull { it.status == UploadStatus.UPLOADING } ?: activeTasks.first()
            val avgProgress = ((activeTasks.sumOf { it.progress.toDouble() } / activeTasks.size) * 100.0).toInt()
            UploadForegroundService.updateProgress(
                context = context,
                activeCount = activeTasks.size,
                fileName = if (current.isStaging) "Preparing ${current.displayName}" else current.displayName,
                progressPct = avgProgress
            )
        }
    }

    private fun extractFileId(content: TdApi.MessageContent): Int {
        return when (content) {
            is TdApi.MessageDocument -> content.document.document.id
            is TdApi.MessageVideo -> content.video.video.id
            is TdApi.MessagePhoto -> content.photo.sizes.maxByOrNull { it.width * it.height }?.photo?.id ?: 0
            else -> 0
        }
    }

    private fun updateTask(taskId: String, transform: (UploadTask) -> UploadTask) {
        _tasks.update { list ->
            list.map { if (it.id == taskId) transform(it) else it }
        }
    }

    companion object {
        private const val TAG = "UploadQueueManager"
    }
}
