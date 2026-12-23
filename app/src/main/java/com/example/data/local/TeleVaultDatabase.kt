package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [DriveFolderEntity::class, MediaItemEntity::class, PendingUploadEntity::class],
    version = 4,
    exportSchema = false
)
abstract class TeleVaultDatabase : RoomDatabase() {
    abstract fun driveFolderDao(): DriveFolderDao
    abstract fun mediaItemDao(): MediaItemDao
    abstract fun pendingUploadDao(): PendingUploadDao

    companion object {
        @Volatile
        private var INSTANCE: TeleVaultDatabase? = null

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE drive_folders ADD COLUMN isLocked INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_items ADD COLUMN isTrashed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_items ADD COLUMN trashedAtEpochSec INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE media_items ADD COLUMN isEncrypted INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS pending_uploads (
                        id TEXT NOT NULL PRIMARY KEY,
                        sourceUriString TEXT NOT NULL,
                        displayName TEXT NOT NULL,
                        mimeType TEXT NOT NULL,
                        targetChatId INTEGER NOT NULL,
                        targetFolderName TEXT NOT NULL,
                        asOriginalDocument INTEGER NOT NULL,
                        totalBytes INTEGER NOT NULL DEFAULT 0,
                        partOffset INTEGER NOT NULL DEFAULT 0,
                        partLength INTEGER NOT NULL DEFAULT 0,
                        partIndex INTEGER NOT NULL DEFAULT 0,
                        partCount INTEGER NOT NULL DEFAULT 0,
                        splitGroupId TEXT NOT NULL DEFAULT '',
                        splitOriginalName TEXT NOT NULL DEFAULT '',
                        splitOriginalMime TEXT NOT NULL DEFAULT '',
                        splitTotalBytes INTEGER NOT NULL DEFAULT 0,
                        captionOverride TEXT,
                        thumbnailPathOverride TEXT,
                        width INTEGER NOT NULL DEFAULT 0,
                        height INTEGER NOT NULL DEFAULT 0,
                        durationSec INTEGER NOT NULL DEFAULT 0,
                        queueOrder INTEGER NOT NULL DEFAULT 0,
                        createdAt INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): TeleVaultDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TeleVaultDatabase::class.java,
                    "televault_cache.db"
                )
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
