package com.example.data.telegram

import android.content.Context
import android.net.Uri
import android.util.Log
import com.example.data.local.SecureCredentialStore
import com.example.data.model.UploadStatus
import com.example.data.model.UploadTask
import com.example.util.FileHelpers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.drinkless.tdlib.TdApi
import java.io.File
import java.util.UUID

/**
 * Manages a sequential background upload queue backed by TDLib with real-time byte progress updates.
 */
class UploadQueueManager(
    private val context: Context,
    private val tdLibManager: TdLibManager,
    private val credentialStore: SecureCredentialStore
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queueChannel = Channel<String>(Channel.UNLIMITED)

    private val _tasks = MutableStateFlow<List<UploadTask>>(emptyList())
    val tasks: StateFlow<List<UploadTask>> = _tasks.asStateFlow()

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

    fun enqueueUris(
        uris: List<Uri>,
        targetChatId: Long,
        targetFolderName: String,
        forceDocument: Boolean = false
    ) {
        if (uris.isEmpty() || targetChatId == 0L) return
        val asOriginal = forceDocument || credentialStore.uploadAsOriginalDocument.value

        scope.launch {
            val newTasks = uris.mapNotNull { uri ->
                runCatching {
                    val staged = FileHelpers.stageUriToCache(context, uri)
                    UploadTask(
                        id = UUID.randomUUID().toString(),
                        sourceUri = uri,
                        displayName = staged.displayName,
                        mimeType = staged.mimeType,
                        targetChatId = targetChatId,
                        targetFolderName = targetFolderName,
                        asOriginalDocument = asOriginal,
                        stagedFilePath = staged.file.absolutePath,
                        totalBytes = staged.sizeBytes,
                        status = UploadStatus.QUEUED
                    )
                }.onFailure {
                    Log.e(TAG, "Failed to stage URI $uri", it)
                }.getOrNull()
            }

            if (newTasks.isNotEmpty()) {
                _tasks.update { it + newTasks }
                newTasks.forEach { queueChannel.trySend(it.id) }
            }
        }
    }

    fun retryTask(taskId: String) {
        _tasks.update { list ->
            list.map { task ->
                if (task.id == taskId && task.status == UploadStatus.FAILED) {
                    task.copy(status = UploadStatus.QUEUED, errorMessage = null, bytesUploaded = 0L)
                } else task
            }
        }
        queueChannel.trySend(taskId)
    }

    fun dismissTask(taskId: String) {
        val removed = _tasks.value.firstOrNull { it.id == taskId }
        removed?.stagedFilePath?.let { runCatching { File(it).delete() } }
        _tasks.update { list -> list.filterNot { it.id == taskId } }
    }

    fun clearCompleted() {
        _tasks.update { list -> list.filterNot { it.status == UploadStatus.COMPLETED } }
    }

    private suspend fun processTask(taskId: String) {
        val task = _tasks.value.firstOrNull { it.id == taskId } ?: return
        if (task.status != UploadStatus.QUEUED) return

        val filePath = task.stagedFilePath
        if (filePath.isNullOrBlank() || !File(filePath).exists()) {
            updateTask(taskId) { it.copy(status = UploadStatus.FAILED, errorMessage = "Temporary file missing.") }
            return
        }

        updateTask(taskId) { it.copy(status = UploadStatus.UPLOADING, errorMessage = null) }

        try {
            val isImage = FileHelpers.isImageMime(task.mimeType, task.displayName)
            val isVideo = FileHelpers.isVideoMime(task.mimeType, task.displayName)
            val stagedFile = File(filePath)
            val totalSize = stagedFile.length().coerceAtLeast(task.totalBytes)

            val sentMsg = tdLibManager.sendFileMessage(
                chatId = task.targetChatId,
                localFilePath = filePath,
                displayName = task.displayName,
                isImage = isImage,
                isVideo = isVideo,
                width = 0,
                height = 0,
                durationSec = 0,
                asOriginalDocument = task.asOriginalDocument
            )

            val tdFileId = extractFileId(sentMsg.content)
            updateTask(taskId) {
                it.copy(
                    messageId = sentMsg.id,
                    telegramFileId = tdFileId,
                    totalBytes = totalSize,
                    status = if (sentMsg.sendingState == null) UploadStatus.COMPLETED else UploadStatus.UPLOADING
                )
            }

            if (sentMsg.sendingState == null) {
                cleanupAndAutoClear(taskId, filePath)
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Upload failed for ${task.displayName}", t)
            updateTask(taskId) {
                it.copy(
                    status = UploadStatus.FAILED,
                    errorMessage = t.message ?: "Upload failed."
                )
            }
        }
    }

    private fun onTdFileProgress(file: TdApi.File) {
        val uploaded = file.remote?.uploadedSize ?: 0L
        val isDone = file.remote?.isUploadingCompleted == true
        val expected = if (file.expectedSize > 0) file.expectedSize else file.size

        _tasks.update { list ->
            list.map { task ->
                if (task.telegramFileId == file.id && task.status == UploadStatus.UPLOADING) {
                    task.copy(
                        bytesUploaded = if (isDone) expected else uploaded.coerceAtLeast(task.bytesUploaded),
                        totalBytes = expected.coerceAtLeast(task.totalBytes)
                    )
                } else task
            }
        }
    }

    private fun onMessageSucceeded(oldMessageId: Long, message: TdApi.Message) {
        val matched = _tasks.value.firstOrNull { it.messageId == oldMessageId } ?: return
        updateTask(matched.id) {
            it.copy(
                messageId = message.id,
                bytesUploaded = it.totalBytes,
                status = UploadStatus.COMPLETED
            )
        }
        cleanupAndAutoClear(matched.id, matched.stagedFilePath)
    }

    private fun onMessageFailed(oldMessageId: Long, errorMsg: String) {
        val matched = _tasks.value.firstOrNull { it.messageId == oldMessageId } ?: return
        updateTask(matched.id) {
            it.copy(status = UploadStatus.FAILED, errorMessage = errorMsg)
        }
    }

    private fun cleanupAndAutoClear(taskId: String, stagedPath: String?) {
        if (!stagedPath.isNullOrBlank()) {
            runCatching { File(stagedPath).delete() }
        }
        scope.launch {
            delay(4000L)
            _tasks.update { list ->
                list.filterNot { it.id == taskId && it.status == UploadStatus.COMPLETED }
            }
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
