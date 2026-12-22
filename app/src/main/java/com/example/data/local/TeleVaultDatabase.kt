package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [DriveFolderEntity::class, MediaItemEntity::class],
    version = 1,
    exportSchema = false
)
abstract class TeleVaultDatabase : RoomDatabase() {
    abstract fun driveFolderDao(): DriveFolderDao
    abstract fun mediaItemDao(): MediaItemDao

    companion object {
        @Volatile
        private var INSTANCE: TeleVaultDatabase? = null

        fun getInstance(context: Context): TeleVaultDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    TeleVaultDatabase::class.java,
                    "televault_cache.db"
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
