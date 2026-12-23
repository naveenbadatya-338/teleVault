package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "drive_folders")
data class DriveFolderEntity(
    @PrimaryKey val chatId: Long,
    val title: String,
    val description: String = "",
    val isPhotosVault: Boolean = false,
    val itemCount: Int = 0,
    val lastSyncedAt: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val isLocked: Boolean = false
)

@Entity(tableName = "media_items")
data class MediaItemEntity(
    @PrimaryKey val id: String, // "${chatId}_${messageId}"
    val chatId: Long,
    val messageId: Long,
    val telegramFileId: Int,
    val remoteUniqueId: String = "",
    val displayName: String,
    val mimeType: String,
    val fileSizeBytes: Long,
    val dateAddedEpochSec: Long,
    val isVideo: Boolean,
    val isImage: Boolean,
    val durationSec: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val isOriginalDocument: Boolean = true,
    val thumbnailFileId: Int = 0,
    val localThumbnailPath: String? = null,
    val localFilePath: String? = null,
    val caption: String = "",
    val isFavorite: Boolean = false,
    val isTrashed: Boolean = false,
    val trashedAtEpochSec: Long = 0L,
    val isEncrypted: Boolean = false
) {
    companion object {
        fun buildId(chatId: Long, messageId: Long): String = "${chatId}_${messageId}"
    }
}

@Entity(tableName = "pending_uploads")
data class PendingUploadEntity(
    @PrimaryKey val id: String,
    val sourceUriString: String,
    val displayName: String,
    val mimeType: String,
    val targetChatId: Long,
    val targetFolderName: String,
    val asOriginalDocument: Boolean,
    val totalBytes: Long = 0L,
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
    val width: Int = 0,
    val height: Int = 0,
    val durationSec: Int = 0,
    val queueOrder: Long = System.currentTimeMillis(),
    val createdAt: Long = System.currentTimeMillis()
)
