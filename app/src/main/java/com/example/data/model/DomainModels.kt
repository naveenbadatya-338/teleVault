package com.example.data.model

import android.net.Uri

sealed interface AuthState {
    data object CheckingSession : AuthState
    data class NeedsApiCredentials(val error: String? = null) : AuthState
    data class Connecting(val message: String = "Connecting to Telegram…") : AuthState
    data class WaitingPhoneNumber(
        val error: String? = null,
        val isSubmitting: Boolean = false
    ) : AuthState
    data class WaitingCode(
        val phoneNumber: String = "",
        val error: String? = null,
        val isSubmitting: Boolean = false
    ) : AuthState
    data class WaitingPassword(
        val hint: String = "",
        val error: String? = null,
        val isSubmitting: Boolean = false
    ) : AuthState
    data object Ready : AuthState
    data object LoggingOut : AuthState
    data class Error(val message: String) : AuthState
}

data class TelegramUserProfile(
    val id: Long = 0L,
    val firstName: String = "",
    val lastName: String = "",
    val username: String = "",
    val phoneNumber: String = "",
    val profilePhotoPath: String? = null,
    val profilePhotoFileId: Int = 0,
    val isPremium: Boolean = false
) {
    val displayName: String
        get() = listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ")
            .ifBlank { username.ifBlank { "Telegram User" } }

    val initials: String
        get() = buildString {
            firstName.firstOrNull()?.let { append(it.uppercaseChar()) }
            lastName.firstOrNull()?.let { append(it.uppercaseChar()) }
            if (isEmpty()) append("T")
        }
}

enum class UploadStatus {
    QUEUED,
    UPLOADING,
    COMPLETED,
    FAILED
}

data class UploadTask(
    val id: String,
    val sourceUri: Uri,
    val displayName: String,
    val mimeType: String,
    val targetChatId: Long,
    val targetFolderName: String,
    val asOriginalDocument: Boolean,
    val stagedFilePath: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val durationSec: Int = 0,
    val telegramFileId: Int = 0,
    val messageId: Long = 0L,
    val bytesUploaded: Long = 0L,
    val totalBytes: Long = 0L,
    val status: UploadStatus = UploadStatus.QUEUED,
    val errorMessage: String? = null,
    val isStaging: Boolean = false,
    val partOffset: Long = 0L,
    val partLength: Long = 0L,
    val partIndex: Int = 0,
    val partCount: Int = 0,
    val splitGroupId: String = "",
    val splitOriginalName: String = "",
    val splitOriginalMime: String = "",
    val splitTotalBytes: Long = 0L,
    val captionOverride: String? = null,
    val thumbnailPathOverride: String? = null,
    val speedBytesPerSec: Long = 0L,
    val etaSeconds: Long = -1L,
    val isPaused: Boolean = false,
    val waitingForWifi: Boolean = false,
    val isEncryptedUpload: Boolean = false
) {
    val isSplitPart: Boolean get() = partCount > 1

    val progress: Float
        get() = when {
            status == UploadStatus.COMPLETED -> 1f
            totalBytes <= 0L -> 0f
            else -> (bytesUploaded.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
        }
}

data class DownloadProgressState(
    val fileId: Int,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val localPath: String? = null,
    val isCompleted: Boolean = false
) {
    val progress: Float
        get() = if (totalBytes > 0L) (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class FolderStorageStat(
    val chatId: Long,
    val title: String,
    val isPhotosVault: Boolean,
    val itemCount: Int,
    val totalBytes: Long
)

data class StorageStats(
    val totalBytes: Long = 0L,
    val photosBytes: Long = 0L,
    val videosBytes: Long = 0L,
    val docsBytes: Long = 0L,
    val totalItems: Int = 0,
    val trashedCount: Int = 0,
    val folderStats: List<FolderStorageStat> = emptyList()
)

data class UpdateInfo(
    val latestVersion: String,
    val releaseUrl: String,
    val apkDownloadUrl: String?,
    val notes: String
)

data class VaultBackupStats(
    val deviceTotalCount: Int = 0,
    val alreadyBackedUpCount: Int = 0,
    val pendingCount: Int = 0,
    val backedUpUris: List<Uri> = emptyList(),
    val pendingUris: List<Uri> = emptyList()
)
