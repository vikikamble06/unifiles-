package com.example.core.database

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "file_metadata",
    indices = [
        Index(value = ["fileUri"], unique = true),
        Index(value = ["category"]),
        Index(value = ["parentFolderUri"])
    ]
)
data class FileMetadataEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val fileUri: String,
    val mimeType: String,
    val extension: String,
    val fileSize: Long,
    val modifiedDate: Long,
    val createdDate: Long,
    val parentFolderUri: String,
    val isFavorite: Boolean = false,
    val category: String
)

@Entity(
    tableName = "recent_files",
    indices = [Index(value = ["fileUri"], unique = true)]
)
data class RecentFileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileUri: String,
    val fileName: String,
    val extension: String,
    val mimeType: String,
    val fileSize: Long,
    val category: String,
    val lastOpenedAt: Long,
    val accessCount: Int = 1
)

@Entity(
    tableName = "favorite_files",
    indices = [Index(value = ["fileUri"], unique = true)]
)
data class FavoriteFileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileUri: String,
    val fileName: String,
    val addedAt: Long
)

@Entity(
    tableName = "workspaces",
    indices = [Index(value = ["workspaceName"], unique = true)]
)
data class WorkspaceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val workspaceName: String,
    val description: String,
    val createdAt: Long
)

@Entity(
    tableName = "workspace_files",
    primaryKeys = ["workspaceId", "fileUri"],
    foreignKeys = [
        ForeignKey(
            entity = WorkspaceEntity::class,
            parentColumns = ["id"],
            childColumns = ["workspaceId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["workspaceId"]), Index(value = ["fileUri"])]
)
data class WorkspaceFileEntity(
    val workspaceId: Long,
    val fileUri: String,
    val fileName: String,
    val addedAt: Long
)

@Entity(
    tableName = "activity_logs",
    indices = [Index(value = ["timestamp"])]
)
data class ActivityLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileUri: String,
    val fileName: String,
    val activityType: String,
    val timestamp: Long
)

@Entity(
    tableName = "search_index",
    indices = [Index(value = ["fileUri"], unique = true)]
)
data class SearchIndexEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileUri: String,
    val fileName: String,
    val extractedText: String,
    val indexedAt: Long
)

@Entity(
    tableName = "linked_folders",
    indices = [Index(value = ["treeUri"], unique = true)]
)
data class LinkedFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val treeUri: String,
    val displayName: String,
    val linkedAt: Long
)

@Entity(
    tableName = "search_history",
    indices = [Index(value = ["query"], unique = true)]
)
data class SearchHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val query: String,
    val searchedAt: Long
)

@Entity(
    tableName = "trash_entries",
    indices = [Index(value = ["trashedPath"], unique = true)]
)
data class TrashEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val originalPath: String,
    val trashedPath: String,
    val fileName: String,
    val extension: String,
    val mimeType: String,
    val sizeBytes: Long,
    val deletedAt: Long
)

@Entity(
    tableName = "pdf_bookmarks",
    indices = [Index(value = ["fileUri", "pageIndex"], unique = true)]
)
data class PdfBookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileUri: String,
    val pageIndex: Int,
    val label: String,
    val createdAt: Long
)
