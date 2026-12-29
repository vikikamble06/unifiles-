package com.example.data.repository

import android.content.Context
import android.net.Uri
import android.os.Environment
import com.example.core.common.ArchiveEntryInfo
import com.example.core.common.DuplicateGroup
import com.example.core.common.FileCategory
import com.example.core.common.FileItem
import com.example.core.common.Formatters
import com.example.core.common.PresentationModel
import com.example.core.common.SlideModel
import com.example.core.common.SlideTheme
import com.example.core.common.SortDirection
import com.example.core.common.SortField
import com.example.core.common.StorageStats
import com.example.core.common.ViewMode
import com.example.core.common.WordBlock
import com.example.core.common.WordBlockType
import com.example.core.common.WordDocumentModel
import com.example.core.common.WorkbookModel
import com.example.core.common.WorksheetModel
import com.example.core.database.ActivityLogEntity
import com.example.core.database.FavoriteFileEntity
import com.example.core.database.LinkedFolderEntity
import com.example.core.database.PdfBookmarkEntity
import com.example.core.database.RecentFileEntity
import com.example.core.database.SearchHistoryEntity
import com.example.core.database.SearchIndexEntity
import com.example.core.database.TrashEntryEntity
import com.example.core.database.UniFilesDatabase
import com.example.core.database.WorkspaceEntity
import com.example.core.database.WorkspaceFileEntity
import com.example.core.security.VaultCrypto
import com.example.core.storage.DeviceStorageScanner
import com.example.core.storage.FileWorkspaceManager
import com.example.core.storage.OfficeEngine
import com.example.core.storage.PdfEngine
import com.example.core.storage.PreferencesManager
import com.example.core.storage.StoragePermissionHandler
import com.example.core.storage.UserPreferences
import com.example.integrations.gemini.GeminiAssistantService
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class UniFilesRepository(context: Context) {
    private val appContext = context.applicationContext
    val database = UniFilesDatabase.getInstance(appContext)
    val dao = database.dao()
    val preferences = PreferencesManager(appContext)
    val workspace = FileWorkspaceManager(appContext)
    val scanner = DeviceStorageScanner(appContext)
    val vault = VaultCrypto(appContext)
    val gemini = GeminiAssistantService()

    val preferencesFlow: Flow<UserPreferences> = preferences.preferencesFlow
    val recentFilesFlow: Flow<List<RecentFileEntity>> = dao.observeRecentFiles()
    val frequentFilesFlow: Flow<List<RecentFileEntity>> = dao.observeFrequentFiles()
    val favoritesFlow: Flow<List<FavoriteFileEntity>> = dao.observeFavorites()
    val favoriteUrisFlow: Flow<List<String>> = dao.observeFavoriteUris()
    val workspacesFlow: Flow<List<WorkspaceEntity>> = dao.observeWorkspaces()
    val activityLogsFlow: Flow<List<ActivityLogEntity>> = dao.observeActivityLogs()
    val linkedFoldersFlow: Flow<List<LinkedFolderEntity>> = dao.observeLinkedFolders()
    val searchHistoryFlow: Flow<List<SearchHistoryEntity>> = dao.observeSearchHistory()
    val trashEntriesFlow: Flow<List<TrashEntryEntity>> = dao.observeTrashEntries()

    fun observeWorkspaceFiles(workspaceId: Long): Flow<List<WorkspaceFileEntity>> =
        dao.observeWorkspaceFiles(workspaceId)

    fun observePdfBookmarks(fileUri: String): Flow<List<PdfBookmarkEntity>> =
        dao.observePdfBookmarks(fileUri)

    suspend fun togglePdfBookmark(fileUri: String, pageIndex: Int, existing: List<PdfBookmarkEntity>): Boolean =
        withContext(Dispatchers.IO) {
            if (existing.any { it.pageIndex == pageIndex }) {
                dao.deletePdfBookmark(fileUri, pageIndex)
                false
            } else {
                dao.upsertPdfBookmark(
                    PdfBookmarkEntity(
                        fileUri = fileUri,
                        pageIndex = pageIndex,
                        label = "Page ${pageIndex + 1}",
                        createdAt = System.currentTimeMillis()
                    )
                )
                true
            }
        }

    suspend fun ensureDefaultWorkspaces() = withContext(Dispatchers.IO) {
        val existing = dao.observeWorkspaces().first()
        if (existing.isEmpty()) {
            val now = System.currentTimeMillis()
            listOf(
                "Office" to "Work reports, spreadsheets & decks",
                "Projects" to "Active deliverables & PDFs",
                "Personal" to "Private receipts & records",
                "Finance" to "Statements & budgets"
            ).forEach { (name, desc) ->
                dao.insertWorkspace(
                    WorkspaceEntity(
                        workspaceName = name,
                        description = desc,
                        createdAt = now
                    )
                )
            }
        }
    }

    fun invalidateStorageCache() {
        scanner.invalidateCache()
    }

    suspend fun loadStorageStats(forceRefresh: Boolean = false): StorageStats = withContext(Dispatchers.IO) {
        val favs = dao.observeFavoriteUris().first().toSet()
        val trashItems = dao.observeTrashEntries().first()
        val all = listAllFiles(forceRefresh = forceRefresh)
        val categoryBytes = mutableMapOf<FileCategory, Long>()
        val categoryCounts = mutableMapOf<FileCategory, Int>()
        var totalBytes = 0L
        var downloadsCount = 0
        all.forEach { item ->
            totalBytes += item.sizeBytes
            categoryBytes[item.category] = (categoryBytes[item.category] ?: 0L) + item.sizeBytes
            categoryCounts[item.category] = (categoryCounts[item.category] ?: 0) + 1
            if (isInDownloads(item)) downloadsCount++
        }
        val trashBytes = trashItems.sumOf { it.sizeBytes }
        val workspaceStats = workspace.computeStorageStats(favs)
        StorageStats(
            deviceTotalBytes = workspaceStats.deviceTotalBytes,
            deviceUsedBytes = workspaceStats.deviceUsedBytes,
            deviceAvailableBytes = workspaceStats.deviceAvailableBytes,
            workspaceTotalBytes = totalBytes,
            categoryBytes = categoryBytes,
            categoryCounts = categoryCounts,
            totalFileCount = all.size,
            trashBytes = trashBytes,
            trashCount = trashItems.size,
            downloadsCount = downloadsCount,
            favoritesCount = favs.size
        )
    }

    fun isInDownloads(item: FileItem): Boolean {
        val path = (item.absolutePath ?: item.pathDisplay).lowercase()
        return path.contains("/download/") || path.contains(" / download / ") || path.startsWith("downloads")
    }

    suspend fun listDirectory(pathOrRelative: String): List<FileItem> = withContext(Dispatchers.IO) {
        val favs = dao.observeFavoriteUris().first().toSet()
        when {
            pathOrRelative.startsWith("/") -> {
                val dir = File(pathOrRelative)
                workspace.listLocalDirectory(dir, favs).map { item ->
                    val rootPath = runCatching { Environment.getExternalStorageDirectory()?.canonicalPath }.getOrNull().orEmpty()
                    val display = if (rootPath.isNotBlank() && item.absolutePath?.startsWith(rootPath) == true) {
                        "Storage" + item.absolutePath.removePrefix(rootPath).replace(File.separator, " / ")
                    } else item.pathDisplay
                    item.copy(pathDisplay = display)
                }
            }
            pathOrRelative.isBlank() -> {
                val workspaceItems = workspace.listLocalDirectory(workspace.rootDir, favs)
                val deviceRootItems = scanner.listRootFolders(favs)
                (deviceRootItems + workspaceItems).distinctBy { it.uriString }
            }
            else -> {
                val dir = workspace.folderFile(pathOrRelative)
                workspace.listLocalDirectory(dir, favs)
            }
        }
    }

    suspend fun listAllFiles(forceRefresh: Boolean = false): List<FileItem> = withContext(Dispatchers.IO) {
        val favs = dao.observeFavoriteUris().first().toSet()
        val workspaceFiles = workspace.listAllWorkspaceFiles(favs)
        val deviceFiles = scanner.scanDeviceStorage(favs, forceRefresh = forceRefresh)
        (deviceFiles + workspaceFiles).distinctBy { it.uriString }
    }

    suspend fun listTrashAsFileItems(): List<FileItem> = withContext(Dispatchers.IO) {
        dao.observeTrashEntries().first().mapNotNull { entry ->
            val f = File(entry.trashedPath)
            if (!f.exists()) return@mapNotNull null
            FileItem(
                uriString = Uri.fromFile(f).toString(),
                name = entry.fileName,
                pathDisplay = "Trash • from ${File(entry.originalPath).parentFile?.name ?: "Storage"}",
                isDirectory = f.isDirectory,
                sizeBytes = entry.sizeBytes,
                modifiedAt = entry.deletedAt,
                mimeType = entry.mimeType,
                extension = entry.extension,
                category = Formatters.categoryFor(entry.extension, entry.mimeType),
                absolutePath = f.absolutePath
            )
        }
    }

    suspend fun listSafChildren(treeUriString: String, documentId: String? = null): Result<List<FileItem>> =
        withContext(Dispatchers.IO) {
            val favs = dao.observeFavoriteUris().first().toSet()
            workspace.listSafTreeChildren(treeUriString, documentId, favs)
        }

    suspend fun getFileItem(uriString: String): FileItem? = withContext(Dispatchers.IO) {
        val favs = dao.observeFavoriteUris().first().toSet()
        workspace.getFileItemFromUri(uriString, favs)
    }

    suspend fun recordOpened(item: FileItem) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val previous = dao.getRecentByUri(item.uriString)
        dao.upsertRecent(
            RecentFileEntity(
                fileUri = item.uriString,
                fileName = item.name,
                extension = item.extension,
                mimeType = item.mimeType,
                fileSize = item.sizeBytes,
                category = item.category.name,
                lastOpenedAt = now,
                accessCount = (previous?.accessCount ?: 0) + 1
            )
        )
        dao.insertActivity(
            ActivityLogEntity(
                fileUri = item.uriString,
                fileName = item.name,
                activityType = "Opened",
                timestamp = now
            )
        )
        indexFileTextInternal(item)
    }

    suspend fun logActivity(uriString: String, fileName: String, action: String) = withContext(Dispatchers.IO) {
        dao.insertActivity(
            ActivityLogEntity(
                fileUri = uriString,
                fileName = fileName,
                activityType = action,
                timestamp = System.currentTimeMillis()
            )
        )
    }

    private suspend fun indexFileTextInternal(item: FileItem) {
        if (item.isDirectory || item.sizeBytes > 16L * 1024L * 1024L) return
        val extracted = runCatching {
            when (item.extension.lowercase()) {
                "txt", "md", "csv", "json", "xml", "log", "rtf" ->
                    workspace.readTextPreview(item.uriString, 12_000).getOrDefault("")
                "docx", "xlsx", "xlsm", "pptx", "ppsx" -> {
                    val bytes = workspace.readBytes(item.uriString).getOrNull() ?: return
                    OfficeEngine.extractPlainTextFromOffice(bytes, item.extension).take(12_000)
                }
                else -> ""
            }
        }.getOrDefault("")
        if (extracted.isNotBlank() || item.name.isNotBlank()) {
            dao.upsertSearchIndex(
                SearchIndexEntity(
                    fileUri = item.uriString,
                    fileName = item.name,
                    extractedText = extracted,
                    indexedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun extractReadableText(uriString: String, extension: String): String = withContext(Dispatchers.IO) {
        when (extension.lowercase()) {
            "txt", "md", "csv", "json", "xml", "log", "rtf" ->
                workspace.readTextPreview(uriString, 30_000).getOrDefault("")
            "docx", "xlsx", "xlsm", "pptx", "ppsx" -> {
                val bytes = workspace.readBytes(uriString).getOrNull() ?: return@withContext ""
                OfficeEngine.extractPlainTextFromOffice(bytes, extension)
            }
            else -> ""
        }
    }

    suspend fun toggleFavorite(item: FileItem): Boolean = withContext(Dispatchers.IO) {
        val currentlyFav = dao.isFavorite(item.uriString)
        if (currentlyFav) {
            dao.removeFavorite(item.uriString)
            false
        } else {
            dao.addFavorite(
                FavoriteFileEntity(
                    fileUri = item.uriString,
                    fileName = item.name,
                    addedAt = System.currentTimeMillis()
                )
            )
            true
        }
    }

    suspend fun createFolder(parentPath: String, name: String): Result<FileItem> = withContext(Dispatchers.IO) {
        val parentDir = workspace.folderFile(parentPath)
        workspace.createFolder(parentDir, name).map { file ->
            scanner.invalidateCache()
            val item = workspace.getFileItemFromUri(Uri.fromFile(file).toString())!!
            logActivity(item.uriString, item.name, "Created folder")
            item
        }
    }

    suspend fun createWordDocument(folder: String, title: String): Result<FileItem> = withContext(Dispatchers.IO) {
        val cleanTitle = Formatters.sanitizeFileName(title).removeSuffix(".docx")
        val file = workspace.createUniqueFile(folder, "$cleanTitle.docx")
        val doc = WordDocumentModel(
            title = cleanTitle,
            blocks = listOf(
                WordBlock(id = UUID.randomUUID().toString(), type = WordBlockType.HEADING_1, text = cleanTitle, bold = true, fontSizeSp = 22),
                WordBlock(id = UUID.randomUUID().toString(), type = WordBlockType.PARAGRAPH, text = "")
            )
        )
        OfficeEngine.saveDocx(doc, file).map { saved ->
            scanner.invalidateCache()
            val item = workspace.getFileItemFromUri(Uri.fromFile(saved).toString())!!
            logActivity(item.uriString, item.name, "Created")
            indexFileTextInternal(item)
            item
        }
    }

    suspend fun createSpreadsheet(folder: String, title: String): Result<FileItem> = withContext(Dispatchers.IO) {
        val cleanTitle = Formatters.sanitizeFileName(title).removeSuffix(".xlsx")
        val file = workspace.createUniqueFile(folder, "$cleanTitle.xlsx")
        val wb = WorkbookModel(
            title = cleanTitle,
            sheets = listOf(WorksheetModel(name = "Sheet1"))
        )
        OfficeEngine.saveXlsx(wb, file).map { saved ->
            scanner.invalidateCache()
            val item = workspace.getFileItemFromUri(Uri.fromFile(saved).toString())!!
            logActivity(item.uriString, item.name, "Created")
            item
        }
    }

    suspend fun createPresentation(folder: String, title: String): Result<FileItem> = withContext(Dispatchers.IO) {
        val cleanTitle = Formatters.sanitizeFileName(title).removeSuffix(".pptx")
        val file = workspace.createUniqueFile(folder, "$cleanTitle.pptx")
        val deck = PresentationModel(
            title = cleanTitle,
            slides = listOf(
                SlideModel(
                    id = UUID.randomUUID().toString(),
                    title = cleanTitle,
                    body = "Add key points, shapes, tables, or images for your presentation.",
                    theme = SlideTheme.MIDNIGHT
                )
            )
        )
        OfficeEngine.savePptx(deck, file).map { saved ->
            scanner.invalidateCache()
            val item = workspace.getFileItemFromUri(Uri.fromFile(saved).toString())!!
            logActivity(item.uriString, item.name, "Created")
            item
        }
    }

    suspend fun createBlankPdf(folder: String, title: String, content: String): Result<FileItem> = withContext(Dispatchers.IO) {
        val cleanTitle = Formatters.sanitizeFileName(title).removeSuffix(".pdf")
        val file = workspace.createUniqueFile(folder, "$cleanTitle.pdf")
        PdfEngine.createSamplePdf(cleanTitle, content.ifBlank { "Document created in UniFiles." }, file).map { saved ->
            scanner.invalidateCache()
            val item = workspace.getFileItemFromUri(Uri.fromFile(saved).toString())!!
            logActivity(item.uriString, item.name, "Created")
            item
        }
    }

    suspend fun createTextFile(folder: String, title: String, content: String = ""): Result<FileItem> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = Formatters.sanitizeFileName(title).let {
                if (it.endsWith(".txt", true)) it else "$it.txt"
            }
            val file = workspace.createUniqueFile(folder, clean)
            file.writeText(content, Charsets.UTF_8)
            scanner.invalidateCache()
            val item = workspace.getFileItemFromUri(Uri.fromFile(file).toString())!!
            logActivity(item.uriString, item.name, "Created")
            indexFileTextInternal(item)
            item
        }
    }

    suspend fun importUri(uri: Uri, targetFolder: String = "Downloads"): Result<FileItem> = withContext(Dispatchers.IO) {
        workspace.importUriIntoWorkspace(uri, targetFolder).map { saved ->
            scanner.invalidateCache()
            val item = workspace.getFileItemFromUri(Uri.fromFile(saved).toString())!!
            logActivity(item.uriString, item.name, "Imported")
            indexFileTextInternal(item)
            item
        }
    }

    suspend fun renameItem(item: FileItem, newName: String): Result<FileItem> = withContext(Dispatchers.IO) {
        workspace.renameFile(item.uriString, newName).map { renamed ->
            scanner.invalidateCache()
            dao.deleteRecentByUri(item.uriString)
            dao.removeFavorite(item.uriString)
            dao.deleteSearchIndex(item.uriString)
            val updated = workspace.getFileItemFromUri(Uri.fromFile(renamed).toString())!!
            logActivity(updated.uriString, updated.name, "Renamed")
            updated
        }
    }

    suspend fun moveItemToTrash(item: FileItem): Result<Unit> = withContext(Dispatchers.IO) {
        val local = workspace.resolveLocalFile(item.uriString)
            ?: return@withContext deleteItemPermanently(item)
        workspace.moveToTrash(item.uriString).map { trashed ->
            scanner.invalidateCache()
            dao.upsertTrashEntry(
                TrashEntryEntity(
                    originalPath = local.absolutePath,
                    trashedPath = trashed.absolutePath,
                    fileName = item.name,
                    extension = item.extension,
                    mimeType = item.mimeType,
                    sizeBytes = item.sizeBytes,
                    deletedAt = System.currentTimeMillis()
                )
            )
            dao.deleteRecentByUri(item.uriString)
            dao.removeFavorite(item.uriString)
            dao.removeFileFromAllWorkspaces(item.uriString)
            dao.deleteSearchIndex(item.uriString)
            logActivity(item.uriString, item.name, "Moved to Trash")
        }
    }

    suspend fun restoreTrashItem(item: FileItem): Result<FileItem> = withContext(Dispatchers.IO) {
        val path = item.absolutePath ?: Uri.parse(item.uriString).path.orEmpty()
        val entry = dao.getTrashEntryByPath(path) ?: return@withContext Result.failure(IllegalStateException("Trash record not found."))
        workspace.restoreFromTrash(entry.trashedPath, entry.originalPath).map { restored ->
            scanner.invalidateCache()
            dao.deleteTrashEntry(entry.trashedPath)
            val restoredItem = workspace.getFileItemFromUri(Uri.fromFile(restored).toString())!!
            logActivity(restoredItem.uriString, restoredItem.name, "Restored")
            restoredItem
        }
    }

    suspend fun clearTrash(): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val entries = dao.observeTrashEntries().first()
            var removed = 0
            entries.forEach { entry ->
                val f = File(entry.trashedPath)
                if (f.exists()) {
                    if (f.isDirectory) f.deleteRecursively() else f.delete()
                }
                removed++
            }
            dao.clearTrashEntries()
            workspace.trashDir.listFiles()?.forEach {
                if (it.isDirectory) it.deleteRecursively() else it.delete()
            }
            scanner.invalidateCache()
            logActivity("trash://empty", "Trash Bin", "Cleared $removed item(s)")
            removed
        }
    }

    suspend fun deleteItem(item: FileItem): Result<Unit> = moveItemToTrash(item)

    suspend fun deleteItemPermanently(item: FileItem): Result<Unit> = withContext(Dispatchers.IO) {
        workspace.deleteFile(item.uriString).onSuccess {
            scanner.invalidateCache()
            val path = item.absolutePath ?: Uri.parse(item.uriString).path.orEmpty()
            if (path.isNotBlank()) dao.deleteTrashEntry(path)
            dao.deleteRecentByUri(item.uriString)
            dao.removeFavorite(item.uriString)
            dao.removeFileFromAllWorkspaces(item.uriString)
            dao.deleteSearchIndex(item.uriString)
            logActivity(item.uriString, item.name, "Deleted")
        }
    }

    suspend fun copyItem(item: FileItem, targetFolder: String): Result<FileItem> = withContext(Dispatchers.IO) {
        workspace.copyFileToFolder(item.uriString, workspace.folderFile(targetFolder)).map { saved ->
            scanner.invalidateCache()
            val created = workspace.getFileItemFromUri(Uri.fromFile(saved).toString())!!
            logActivity(created.uriString, created.name, "Copied")
            created
        }
    }

    suspend fun moveItem(item: FileItem, targetFolder: String): Result<FileItem> = withContext(Dispatchers.IO) {
        workspace.moveFileToFolder(item.uriString, workspace.folderFile(targetFolder)).map { saved ->
            scanner.invalidateCache()
            dao.deleteRecentByUri(item.uriString)
            val moved = workspace.getFileItemFromUri(Uri.fromFile(saved).toString())!!
            logActivity(moved.uriString, moved.name, "Moved")
            moved
        }
    }

    suspend fun compressItems(items: List<FileItem>, targetFolderRelative: String, zipName: String): Result<FileItem> =
        withContext(Dispatchers.IO) {
            workspace.compressToZip(items.map { it.uriString }, workspace.folderFile(targetFolderRelative), zipName).map { zip ->
                scanner.invalidateCache()
                val created = workspace.getFileItemFromUri(Uri.fromFile(zip).toString())!!
                logActivity(created.uriString, created.name, "Compressed")
                created
            }
        }

    suspend fun inspectZip(uriString: String): Result<List<ArchiveEntryInfo>> = withContext(Dispatchers.IO) {
        workspace.inspectZip(uriString)
    }

    suspend fun extractZip(item: FileItem, targetFolderRelative: String = "Archives"): Result<FileItem> =
        withContext(Dispatchers.IO) {
            workspace.extractZip(item.uriString, workspace.folderFile(targetFolderRelative)).map { dir ->
                scanner.invalidateCache()
                val extracted = workspace.getFileItemFromUri(Uri.fromFile(dir).toString())!!
                logActivity(extracted.uriString, extracted.name, "Extracted")
                extracted
            }
        }

    suspend fun findDuplicates(): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        val favs = dao.observeFavoriteUris().first().toSet()
        val deviceFiles = scanner.scanDeviceStorage(favs)
        workspace.findDuplicates(favs, extraFiles = deviceFiles)
    }

    suspend fun findLargeFiles(): List<FileItem> = withContext(Dispatchers.IO) {
        val favs = dao.observeFavoriteUris().first().toSet()
        val deviceFiles = scanner.scanDeviceStorage(favs)
        workspace.findLargeFiles(favoriteUris = favs, extraFiles = deviceFiles)
    }

    suspend fun searchAll(query: String, categoryFilter: FileCategory): List<Pair<FileItem, String?>> =
        withContext(Dispatchers.IO) {
            val q = query.trim().lowercase()
            if (q.length >= 2) {
                dao.upsertSearchHistory(SearchHistoryEntity(query = query.trim(), searchedAt = System.currentTimeMillis()))
            }
            val allFiles = listAllFiles()
            val indexHits = if (q.length >= 2) dao.searchIndex(query.trim()).associateBy { it.fileUri } else emptyMap()
            allFiles
                .filter { item ->
                    val catOk = when (categoryFilter) {
                        FileCategory.ALL -> true
                        FileCategory.DOCUMENTS -> item.category in setOf(FileCategory.DOCUMENTS, FileCategory.WORD, FileCategory.PDFS, FileCategory.SPREADSHEETS, FileCategory.PRESENTATIONS)
                        FileCategory.DOWNLOADS -> isInDownloads(item)
                        FileCategory.FAVORITES -> item.isFavorite
                        else -> item.category == categoryFilter
                    }
                    if (!catOk) return@filter false
                    if (q.isEmpty()) return@filter true
                    item.name.lowercase().contains(q) ||
                        item.extension.lowercase().contains(q) ||
                        item.category.label.lowercase().contains(q) ||
                        item.pathDisplay.lowercase().contains(q) ||
                        indexHits.containsKey(item.uriString)
                }
                .map { item ->
                    val snippet = indexHits[item.uriString]?.extractedText?.let { text ->
                        val idx = text.lowercase().indexOf(q)
                        if (idx >= 0) {
                            val start = (idx - 35).coerceAtLeast(0)
                            val end = (idx + q.length + 65).coerceAtMost(text.length)
                            text.substring(start, end).replace("\n", " ").trim()
                        } else null
                    }
                    item to snippet
                }
                .sortedByDescending { it.first.modifiedAt }
                .take(250)
        }

    suspend fun deleteSearchHistory(query: String) = withContext(Dispatchers.IO) { dao.deleteSearchHistory(query) }
    suspend fun clearSearchHistory() = withContext(Dispatchers.IO) { dao.clearSearchHistory() }

    suspend fun createWorkspace(name: String, description: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = name.trim()
            require(clean.isNotBlank()) { "Workspace name is required." }
            dao.insertWorkspace(
                WorkspaceEntity(
                    workspaceName = clean,
                    description = description.trim(),
                    createdAt = System.currentTimeMillis()
                )
            )
            Unit
        }
    }

    suspend fun deleteWorkspace(id: Long) = withContext(Dispatchers.IO) {
        dao.deleteWorkspace(id)
    }

    suspend fun addFileToWorkspace(workspaceId: Long, item: FileItem) = withContext(Dispatchers.IO) {
        dao.addFileToWorkspace(
            WorkspaceFileEntity(
                workspaceId = workspaceId,
                fileUri = item.uriString,
                fileName = item.name,
                addedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun linkSafFolder(treeUri: Uri, displayName: String) = withContext(Dispatchers.IO) {
        dao.upsertLinkedFolder(
            LinkedFolderEntity(
                treeUri = treeUri.toString(),
                displayName = displayName,
                linkedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun unlinkSafFolder(treeUri: String) = withContext(Dispatchers.IO) {
        dao.deleteLinkedFolder(treeUri)
    }

    suspend fun clearActivityLogs() = withContext(Dispatchers.IO) {
        dao.clearActivityLogs()
    }

    suspend fun moveFileToVault(item: FileItem, deleteOriginal: Boolean = true): Result<Unit> = withContext(Dispatchers.IO) {
        val bytes = workspace.readBytes(item.uriString).getOrElse { return@withContext Result.failure(it) }
        vault.encryptIntoVault(bytes, item.name).map {
            if (deleteOriginal) {
                workspace.deleteFile(item.uriString)
                scanner.invalidateCache()
                dao.deleteRecentByUri(item.uriString)
                dao.removeFavorite(item.uriString)
            }
            logActivity("vault://protected", "Vault item encrypted", "Protected")
        }
    }

    suspend fun updateTheme(mode: ThemeMode) = preferences.setThemeMode(mode)
    suspend fun updateViewMode(mode: ViewMode) = preferences.setViewMode(mode)
    suspend fun updateSort(field: SortField, dir: SortDirection) = preferences.setSort(field, dir)
    suspend fun updateDefaultSaveFolder(folder: String) = preferences.setDefaultSaveFolder(folder)
    suspend fun updateAiConsentPolicy(askEveryTime: Boolean, grantedOnce: Boolean) =
        preferences.setAiConsentPolicy(askEveryTime, grantedOnce)
    suspend fun updateVaultAutoLock(seconds: Int) = preferences.setVaultAutoLockSeconds(seconds)
    suspend fun updateBiometric(enabled: Boolean) = preferences.setBiometricEnabled(enabled)
    suspend fun updateDarkPdfReading(enabled: Boolean) = preferences.setDarkPdfReading(enabled)

    fun copyLocalToTempPdf(uriString: String): Result<File> = runCatching {
        val existing = workspace.resolveLocalFile(uriString)
        if (existing != null) return@runCatching existing
        val bytes = workspace.readBytes(uriString).getOrThrow()
        val temp = File(appContext.cacheDir, "preview_${uriString.hashCode()}.pdf")
        temp.writeBytes(bytes)
        temp
    }

    fun getWorkspaceFolders(): List<String> = FileWorkspaceManager.DEFAULT_FOLDERS
}
