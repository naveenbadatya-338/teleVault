package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DriveFolderDao {
    @Query("SELECT * FROM drive_folders WHERE isPhotosVault = 0 ORDER BY title COLLATE NOCASE ASC")
    fun observeDriveFolders(): Flow<List<DriveFolderEntity>>

    @Query("SELECT * FROM drive_folders WHERE isPhotosVault = 1 LIMIT 1")
    fun observePhotosVault(): Flow<DriveFolderEntity?>

    @Query("SELECT * FROM drive_folders WHERE chatId = :chatId LIMIT 1")
    suspend fun getFolderById(chatId: Long): DriveFolderEntity?

    @Query("SELECT * FROM drive_folders ORDER BY isPhotosVault DESC, title COLLATE NOCASE ASC")
    suspend fun getAllFolders(): List<DriveFolderEntity>

    @Query("SELECT COUNT(*) FROM drive_folders WHERE isPhotosVault = 0")
    fun observeFolderCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(folder: DriveFolderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(folders: List<DriveFolderEntity>)

    @Query("UPDATE drive_folders SET itemCount = :count, lastSyncedAt = :syncedAt WHERE chatId = :chatId")
    suspend fun updateStats(chatId: Long, count: Int, syncedAt: Long)

    @Query("UPDATE drive_folders SET isLocked = :locked WHERE chatId = :chatId")
    suspend fun setLocked(chatId: Long, locked: Boolean)

    @Query("DELETE FROM drive_folders WHERE chatId = :chatId")
    suspend fun deleteByChatId(chatId: Long)

    @Query("DELETE FROM drive_folders")
    suspend fun clearAll()
}

@Dao
interface MediaItemDao {
    @Query("SELECT * FROM media_items WHERE chatId = :chatId AND isTrashed = 0 ORDER BY dateAddedEpochSec DESC, messageId DESC")
    fun observeItemsByChat(chatId: Long): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE chatId = :chatId AND isTrashed = 0 AND (isImage = 1 OR isVideo = 1) ORDER BY dateAddedEpochSec DESC, messageId DESC")
    fun observeGalleryItems(chatId: Long): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE isTrashed = 0 ORDER BY dateAddedEpochSec DESC, messageId DESC")
    fun observeAllActiveItems(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE isTrashed = 0")
    suspend fun getAllActiveItems(): List<MediaItemEntity>

    @Query("SELECT * FROM media_items")
    suspend fun getAllItems(): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE isTrashed = 1 ORDER BY trashedAtEpochSec DESC")
    fun observeTrashedItems(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE isTrashed = 1 AND trashedAtEpochSec > 0 AND trashedAtEpochSec <= :cutoffEpochSec")
    suspend fun getExpiredTrashedItems(cutoffEpochSec: Long): List<MediaItemEntity>

    @Query("SELECT * FROM media_items WHERE isTrashed = 0 AND (displayName LIKE '%' || :query || '%' OR caption LIKE '%' || :query || '%') ORDER BY dateAddedEpochSec DESC")
    fun searchAllItems(query: String): Flow<List<MediaItemEntity>>

    @Query("SELECT COUNT(*) FROM media_items WHERE chatId = :chatId AND isTrashed = 0")
    suspend fun countByChat(chatId: Long): Int

    @Query("SELECT COUNT(*) FROM media_items WHERE isTrashed = 0 AND (isImage = 1 OR isVideo = 1)")
    fun observeTotalMediaCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM media_items WHERE isTrashed = 1")
    fun observeTrashedCount(): Flow<Int>

    @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE telegramFileId = :fileId OR thumbnailFileId = :fileId")
    suspend fun findByFileId(fileId: Int): List<MediaItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: MediaItemEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<MediaItemEntity>)

    @Query("SELECT * FROM media_items WHERE chatId = :chatId")
    suspend fun getAllByChat(chatId: Long): List<MediaItemEntity>

    @Query("UPDATE media_items SET localFilePath = :path WHERE telegramFileId = :fileId")
    suspend fun updateLocalFilePath(fileId: Int, path: String)

    @Query("UPDATE media_items SET localThumbnailPath = :path WHERE thumbnailFileId = :fileId")
    suspend fun updateLocalThumbnailPath(fileId: Int, path: String)

    @Query("UPDATE media_items SET localThumbnailPath = :path WHERE id = :id")
    suspend fun updateLocalThumbnailPathById(id: String, path: String)

    @Query("UPDATE media_items SET displayName = :newName, caption = :newCaption WHERE id = :id")
    suspend fun updateDisplayName(id: String, newName: String, newCaption: String)

    @Query("UPDATE media_items SET caption = :caption WHERE id = :id")
    suspend fun updateCaption(id: String, caption: String)

    @Query("UPDATE media_items SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun setFavorite(id: String, isFavorite: Boolean)

    @Query("UPDATE media_items SET isFavorite = :isFavorite WHERE id IN (:ids)")
    suspend fun setFavorites(ids: List<String>, isFavorite: Boolean)

    @Query("UPDATE media_items SET isTrashed = :trashed, trashedAtEpochSec = :trashedAtEpochSec WHERE id IN (:ids)")
    suspend fun setTrashed(ids: List<String>, trashed: Boolean, trashedAtEpochSec: Long)

    @Query("SELECT * FROM media_items WHERE isTrashed = 0 AND chatId = :chatId AND displayName = :displayName AND fileSizeBytes = :fileSizeBytes LIMIT 1")
    suspend fun findDuplicate(chatId: Long, displayName: String, fileSizeBytes: Long): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE isTrashed = 0 AND displayName = :displayName AND fileSizeBytes = :fileSizeBytes LIMIT 1")
    suspend fun findAnyBackupMatch(displayName: String, fileSizeBytes: Long): MediaItemEntity?

    @Query("UPDATE media_items SET localThumbnailPath = NULL")
    suspend fun clearThumbnailPaths()

    @Query("DELETE FROM media_items WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM media_items WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM media_items WHERE chatId = :chatId AND messageId IN (:messageIds)")
    suspend fun deleteMessages(chatId: Long, messageIds: List<Long>)

    @Query("DELETE FROM media_items WHERE chatId = :chatId")
    suspend fun deleteByChatId(chatId: Long)

    @Query("DELETE FROM media_items")
    suspend fun clearAll()
}

@Dao
interface PendingUploadDao {
    @Query("SELECT * FROM pending_uploads ORDER BY queueOrder ASC, createdAt ASC")
    suspend fun getAllOrdered(): List<PendingUploadEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: PendingUploadEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<PendingUploadEntity>)

    @Query("UPDATE pending_uploads SET queueOrder = :order WHERE id = :id")
    suspend fun updateOrder(id: String, order: Long)

    @Query("DELETE FROM pending_uploads WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM pending_uploads")
    suspend fun clearAll()
}
