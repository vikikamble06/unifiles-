package com.example.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        FileMetadataEntity::class,
        RecentFileEntity::class,
        FavoriteFileEntity::class,
        WorkspaceEntity::class,
        WorkspaceFileEntity::class,
        ActivityLogEntity::class,
        SearchIndexEntity::class,
        LinkedFolderEntity::class,
        SearchHistoryEntity::class,
        TrashEntryEntity::class,
        PdfBookmarkEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class UniFilesDatabase : RoomDatabase() {
    abstract fun dao(): UniFilesDao

    companion object {
        @Volatile
        private var INSTANCE: UniFilesDatabase? = null

        fun getInstance(context: Context): UniFilesDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    UniFilesDatabase::class.java,
                    "unifiles_metadata.db"
                ).fallbackToDestructiveMigration(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
