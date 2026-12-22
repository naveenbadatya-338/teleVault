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

    @Query("SELECT COUNT(*) FROM drive_folders WHERE isPhotosVault = 0")
    fun observeFolderCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(folder: DriveFolderEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(folders: List<DriveFolderEntity>)

    @Query("UPDATE drive_folders SET itemCount = :count, lastSyncedAt = :syncedAt WHERE chatId = :chatId")
    suspend fun updateStats(chatId: Long, count: Int, syncedAt: Long)

    @Query("DELETE FROM drive_folders WHERE chatId = :chatId")
    suspend fun deleteByChatId(chatId: Long)

    @Query("DELETE FROM drive_folders")
    suspend fun clearAll()
}

@Dao
interface MediaItemDao {
    @Query("SELECT * FROM media_items WHERE chatId = :chatId ORDER BY dateAddedEpochSec DESC, messageId DESC")
    fun observeItemsByChat(chatId: Long): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE chatId = :chatId AND (isImage = 1 OR isVideo = 1) ORDER BY dateAddedEpochSec DESC, messageId DESC")
    fun observeGalleryItems(chatId: Long): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE displayName LIKE '%' || :query || '%' ORDER BY dateAddedEpochSec DESC")
    fun searchAllItems(query: String): Flow<List<MediaItemEntity>>

    @Query("SELECT COUNT(*) FROM media_items WHERE chatId = :chatId")
    suspend fun countByChat(chatId: Long): Int

    @Query("SELECT COUNT(*) FROM media_items WHERE isImage = 1 OR isVideo = 1")
    fun observeTotalMediaCount(): Flow<Int>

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

    @Query("UPDATE media_items SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun setFavorite(id: String, isFavorite: Boolean)

    @Query("UPDATE media_items SET isFavorite = :isFavorite WHERE id IN (:ids)")
    suspend fun setFavorites(ids: List<String>, isFavorite: Boolean)

    @Query("SELECT * FROM media_items WHERE chatId = :chatId AND displayName = :displayName AND fileSizeBytes = :fileSizeBytes LIMIT 1")
    suspend fun findDuplicate(chatId: Long, displayName: String, fileSizeBytes: Long): MediaItemEntity?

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
