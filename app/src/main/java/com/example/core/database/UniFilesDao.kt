package com.example.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface UniFilesDao {

    // Recents & Frequently Accessed
    @Query("SELECT * FROM recent_files ORDER BY lastOpenedAt DESC LIMIT 40")
    fun observeRecentFiles(): Flow<List<RecentFileEntity>>

    @Query("SELECT * FROM recent_files ORDER BY accessCount DESC, lastOpenedAt DESC LIMIT 15")
    fun observeFrequentFiles(): Flow<List<RecentFileEntity>>

    @Query("SELECT * FROM recent_files WHERE fileUri = :uri LIMIT 1")
    suspend fun getRecentByUri(uri: String): RecentFileEntity?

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

    // Search Index & History
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchIndex(entity: SearchIndexEntity)

    @Query("SELECT * FROM search_index WHERE fileName LIKE '%' || :query || '%' OR extractedText LIKE '%' || :query || '%' LIMIT 50")
    suspend fun searchIndex(query: String): List<SearchIndexEntity>

    @Query("DELETE FROM search_index WHERE fileUri = :uri")
    suspend fun deleteSearchIndex(uri: String)

    @Query("SELECT * FROM search_history ORDER BY searchedAt DESC LIMIT 12")
    fun observeSearchHistory(): Flow<List<SearchHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchHistory(entity: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun deleteSearchHistory(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearSearchHistory()

    // Linked SAF Folders
    @Query("SELECT * FROM linked_folders ORDER BY linkedAt DESC")
    fun observeLinkedFolders(): Flow<List<LinkedFolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLinkedFolder(entity: LinkedFolderEntity)

    @Query("DELETE FROM linked_folders WHERE treeUri = :treeUri")
    suspend fun deleteLinkedFolder(treeUri: String)

    // Trash Bin
    @Query("SELECT * FROM trash_entries ORDER BY deletedAt DESC")
    fun observeTrashEntries(): Flow<List<TrashEntryEntity>>

    @Query("SELECT * FROM trash_entries WHERE trashedPath = :trashedPath LIMIT 1")
    suspend fun getTrashEntryByPath(trashedPath: String): TrashEntryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTrashEntry(entity: TrashEntryEntity)

    @Query("DELETE FROM trash_entries WHERE trashedPath = :trashedPath")
    suspend fun deleteTrashEntry(trashedPath: String)

    @Query("DELETE FROM trash_entries")
    suspend fun clearTrashEntries()

    // PDF Bookmarks
    @Query("SELECT * FROM pdf_bookmarks WHERE fileUri = :fileUri ORDER BY pageIndex ASC")
    fun observePdfBookmarks(fileUri: String): Flow<List<PdfBookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPdfBookmark(entity: PdfBookmarkEntity)

    @Query("DELETE FROM pdf_bookmarks WHERE fileUri = :fileUri AND pageIndex = :pageIndex")
    suspend fun deletePdfBookmark(fileUri: String, pageIndex: Int)
}
