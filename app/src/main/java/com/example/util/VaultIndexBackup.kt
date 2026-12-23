package com.example.util

import android.content.Context
import android.net.Uri
import com.example.data.local.DriveFolderEntity
import com.example.data.local.TeleVaultDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class ImportSummary(
    val foldersUpdated: Int,
    val itemsUpdated: Int
)

/**
 * Exports and imports TeleVault local metadata (favorites, captions, folder locks, trash state)
 * as a portable JSON file via Storage Access Framework.
 */
object VaultIndexBackup {

    suspend fun exportToUri(
        context: Context,
        database: TeleVaultDatabase,
        destinationUri: Uri
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val folders = database.driveFolderDao().getAllFolders()
            val items = database.mediaItemDao().getAllItems()

            val root = JSONObject().apply {
                put("schemaVersion", 1)
                put("exportedAt", System.currentTimeMillis())
                put("folders", JSONArray().apply {
                    folders.forEach { f ->
                        put(JSONObject().apply {
                            put("chatId", f.chatId)
                            put("title", f.title)
                            put("isLocked", f.isLocked)
                        })
                    }
                })
                put("items", JSONArray().apply {
                    items.forEach { item ->
                        if (item.isFavorite || item.isTrashed || item.caption.isNotBlank() || item.isEncrypted) {
                            put(JSONObject().apply {
                                put("id", item.id)
                                put("caption", item.caption)
                                put("isFavorite", item.isFavorite)
                                put("isTrashed", item.isTrashed)
                                put("trashedAtEpochSec", item.trashedAtEpochSec)
                                put("isEncrypted", item.isEncrypted)
                            })
                        }
                    }
                })
            }

            context.contentResolver.openOutputStream(destinationUri)?.bufferedWriter()?.use { writer ->
                writer.write(root.toString(2))
            } ?: error("Unable to open export file for writing.")

            folders.size + items.size
        }
    }

    suspend fun importFromUri(
        context: Context,
        database: TeleVaultDatabase,
        sourceUri: Uri
    ): Result<ImportSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(sourceUri)?.bufferedReader()?.use { it.readText() }
                ?: error("Unable to read backup file.")
            val root = JSONObject(raw)
            var foldersUpdated = 0
            var itemsUpdated = 0

            val foldersJson = root.optJSONArray("folders")
            if (foldersJson != null) {
                for (i in 0 until foldersJson.length()) {
                    val obj = foldersJson.optJSONObject(i) ?: continue
                    val chatId = obj.optLong("chatId", 0L)
                    if (chatId == 0L) continue
                    val existing = database.driveFolderDao().getFolderById(chatId)
                    if (existing != null) {
                        val locked = obj.optBoolean("isLocked", existing.isLocked)
                        if (locked != existing.isLocked) {
                            database.driveFolderDao().setLocked(chatId, locked)
                            foldersUpdated++
                        }
                    }
                }
            }

            val itemsJson = root.optJSONArray("items")
            if (itemsJson != null) {
                for (i in 0 until itemsJson.length()) {
                    val obj = itemsJson.optJSONObject(i) ?: continue
                    val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                    val existing = database.mediaItemDao().getById(id) ?: continue
                    val updated = existing.copy(
                        caption = obj.optString("caption", existing.caption),
                        isFavorite = obj.optBoolean("isFavorite", existing.isFavorite),
                        isTrashed = obj.optBoolean("isTrashed", existing.isTrashed),
                        trashedAtEpochSec = obj.optLong("trashedAtEpochSec", existing.trashedAtEpochSec),
                        isEncrypted = obj.optBoolean("isEncrypted", existing.isEncrypted)
                    )
                    database.mediaItemDao().upsert(updated)
                    itemsUpdated++
                }
            }

            ImportSummary(foldersUpdated = foldersUpdated, itemsUpdated = itemsUpdated)
        }
    }
}
