package com.example.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface UniFilesDao {

    // Recents
    @Query("SELECT * FROM recent_files ORDER BY lastOpenedAt DESC LIMIT 30")
    fun observeRecentFiles(): Flow<List<RecentFileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRecent(entity: RecentFileEntity)

    @Query("DELETE FROM recent_files WHERE fileUri = :uri")
    suspend fun deleteRecentByUri(uri: String)

    // Favorites
    @Query("SELECT * FROM favorite_files ORDER BY addedAt DESC")
    fun observeFavorites(): Flow<List<FavoriteFileEntity>>

    @Query("SELECT fileUri FROM favorite_files")
    fun observeFavoriteUris(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFavorite(entity: FavoriteFileEntity)

    @Query("DELETE FROM favorite_files WHERE fileUri = :uri")
    suspend fun removeFavorite(uri: String)

    @Query("SELECT EXISTS(SELECT 1 FROM favorite_files WHERE fileUri = :uri)")
    suspend fun isFavorite(uri: String): Boolean

    // Metadata
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMetadata(entity: FileMetadataEntity)

    @Query("DELETE FROM file_metadata WHERE fileUri = :uri")
    suspend fun deleteMetadataByUri(uri: String)

    // Workspaces
    @Query("SELECT * FROM workspaces ORDER BY createdAt ASC")
    fun observeWorkspaces(): Flow<List<WorkspaceEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertWorkspace(entity: WorkspaceEntity): Long

    @Query("DELETE FROM workspaces WHERE id = :id")
    suspend fun deleteWorkspace(id: Long)

    @Query("SELECT * FROM workspace_files WHERE workspaceId = :workspaceId ORDER BY addedAt DESC")
    fun observeWorkspaceFiles(workspaceId: Long): Flow<List<WorkspaceFileEntity>>

    @Query("SELECT COUNT(*) FROM workspace_files WHERE workspaceId = :workspaceId")
    fun observeWorkspaceFileCount(workspaceId: Long): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addFileToWorkspace(entity: WorkspaceFileEntity)

    @Query("DELETE FROM workspace_files WHERE workspaceId = :workspaceId AND fileUri = :uri")
    suspend fun removeFileFromWorkspace(workspaceId: Long, uri: String)

    @Query("DELETE FROM workspace_files WHERE fileUri = :uri")
    suspend fun removeFileFromAllWorkspaces(uri: String)

    // Activity Logs
    @Query("SELECT * FROM activity_logs ORDER BY timestamp DESC LIMIT 50")
    fun observeActivityLogs(): Flow<List<ActivityLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertActivity(entity: ActivityLogEntity)

    @Query("DELETE FROM activity_logs")
    suspend fun clearActivityLogs()

    // Search Index
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchIndex(entity: SearchIndexEntity)

    @Query("SELECT * FROM search_index WHERE fileName LIKE '%' || :query || '%' OR extractedText LIKE '%' || :query || '%' LIMIT 50")
    suspend fun searchIndex(query: String): List<SearchIndexEntity>

    @Query("DELETE FROM search_index WHERE fileUri = :uri")
    suspend fun deleteSearchIndex(uri: String)

    // Linked SAF Folders
    @Query("SELECT * FROM linked_folders ORDER BY linkedAt DESC")
    fun observeLinkedFolders(): Flow<List<LinkedFolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLinkedFolder(entity: LinkedFolderEntity)

    @Query("DELETE FROM linked_folders WHERE treeUri = :treeUri")
    suspend fun deleteLinkedFolder(treeUri: String)
}
