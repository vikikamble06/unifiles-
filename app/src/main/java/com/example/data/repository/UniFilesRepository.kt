package com.example.data.repository

import android.content.Context
import android.net.Uri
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
import com.example.core.database.RecentFileEntity
import com.example.core.database.SearchIndexEntity
import com.example.core.database.UniFilesDatabase
import com.example.core.database.WorkspaceEntity
import com.example.core.database.WorkspaceFileEntity
import com.example.core.security.VaultCrypto
import com.example.core.storage.FileWorkspaceManager
import com.example.core.storage.OfficeEngine
import com.example.core.storage.PdfEngine
import com.example.core.storage.PreferencesManager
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
    val vault = VaultCrypto(appContext)
    val gemini = GeminiAssistantService()

    val preferencesFlow: Flow<UserPreferences> = preferences.preferencesFlow
    val recentFilesFlow: Flow<List<RecentFileEntity>> = dao.observeRecentFiles()
    val favoritesFlow: Flow<List<FavoriteFileEntity>> = dao.observeFavorites()
    val favoriteUrisFlow: Flow<List<String>> = dao.observeFavoriteUris()
    val workspacesFlow: Flow<List<WorkspaceEntity>> = dao.observeWorkspaces()
    val activityLogsFlow: Flow<List<ActivityLogEntity>> = dao.observeActivityLogs()
    val linkedFoldersFlow: Flow<List<LinkedFolderEntity>> = dao.observeLinkedFolders()

    fun observeWorkspaceFiles(workspaceId: Long): Flow<List<WorkspaceFileEntity>> =
        dao.observeWorkspaceFiles(workspaceId)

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

    suspend fun loadStorageStats(): StorageStats = withContext(Dispatchers.IO) {
        val favs = dao.observeFavoriteUris().first().toSet()
        workspace.computeStorageStats(favs)
    }

    suspend fun listDirectory(relativePath: String): List<FileItem> = withContext(Dispatchers.IO) {
        val favs = dao.observeFavoriteUris().first().toSet()
        workspace.listLocalDirectory(workspace.folderFile(relativePath), favs)
    }

    suspend fun listAllFiles(): List<FileItem> = withContext(Dispatchers.IO) {
        val favs = dao.observeFavoriteUris().first().toSet()
        workspace.listAllWorkspaceFiles(favs)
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
        dao.upsertRecent(
            RecentFileEntity(
                fileUri = item.uriString,
                fileName = item.name,
                extension = item.extension,
                mimeType = item.mimeType,
                fileSize = item.sizeBytes,
                category = item.category.name,
                lastOpenedAt = now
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
        if (item.isDirectory || item.sizeBytes > 12L * 1024L * 1024L) return
        val extracted = runCatching {
            when (item.extension.lowercase()) {
                "txt", "md", "csv", "json", "xml", "log", "rtf" ->
                    workspace.readTextPreview(item.uriString, 12_000).getOrDefault("")
                "docx", "xlsx", "pptx" -> {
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
            "docx", "xlsx", "pptx" -> {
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

    suspend fun createFolder(parentRelativePath: String, name: String): Result<FileItem> = withContext(Dispatchers.IO) {
        workspace.createFolder(workspace.folderFile(parentRelativePath), name).map { file ->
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
                    body = "Add key points or speaker notes for your presentation.",
                    theme = SlideTheme.MIDNIGHT
                )
            )
        )
        OfficeEngine.savePptx(deck, file).map { saved ->
            val item = workspace.getFileItemFromUri(Uri.fromFile(saved).toString())!!
            logActivity(item.uriString, item.name, "Created")
            item
        }
    }

    suspend fun createBlankPdf(folder: String, title: String, content: String): Result<FileItem> = withContext(Dispatchers.IO) {
        val cleanTitle = Formatters.sanitizeFileName(title).removeSuffix(".pdf")
        val file = workspace.createUniqueFile(folder, "$cleanTitle.pdf")
        PdfEngine.createSamplePdf(cleanTitle, content.ifBlank { "Document created in UniFiles." }, file).map { saved ->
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
            val item = workspace.getFileItemFromUri(Uri.fromFile(file).toString())!!
            logActivity(item.uriString, item.name, "Created")
            indexFileTextInternal(item)
            item
        }
    }

    suspend fun importUri(uri: Uri, targetFolder: String = "Downloads"): Result<FileItem> = withContext(Dispatchers.IO) {
        workspace.importUriIntoWorkspace(uri, targetFolder).map { saved ->
            val item = workspace.getFileItemFromUri(Uri.fromFile(saved).toString())!!
            logActivity(item.uriString, item.name, "Imported")
            indexFileTextInternal(item)
            item
        }
    }

    suspend fun renameItem(item: FileItem, newName: String): Result<FileItem> = withContext(Dispatchers.IO) {
        workspace.renameFile(item.uriString, newName).map { renamed ->
            dao.deleteRecentByUri(item.uriString)
            dao.removeFavorite(item.uriString)
            dao.deleteSearchIndex(item.uriString)
            val updated = workspace.getFileItemFromUri(Uri.fromFile(renamed).toString())!!
            logActivity(updated.uriString, updated.name, "Renamed")
            updated
        }
    }

    suspend fun deleteItem(item: FileItem): Result<Unit> = withContext(Dispatchers.IO) {
        workspace.deleteFile(item.uriString).onSuccess {
            dao.deleteRecentByUri(item.uriString)
            dao.removeFavorite(item.uriString)
            dao.removeFileFromAllWorkspaces(item.uriString)
            dao.deleteSearchIndex(item.uriString)
            logActivity(item.uriString, item.name, "Deleted")
        }
    }

    suspend fun copyItem(item: FileItem, targetFolderRelative: String): Result<FileItem> = withContext(Dispatchers.IO) {
        workspace.copyFileToFolder(item.uriString, workspace.folderFile(targetFolderRelative)).map { saved ->
            val created = workspace.getFileItemFromUri(Uri.fromFile(saved).toString())!!
            logActivity(created.uriString, created.name, "Copied")
            created
        }
    }

    suspend fun moveItem(item: FileItem, targetFolderRelative: String): Result<FileItem> = withContext(Dispatchers.IO) {
        workspace.moveFileToFolder(item.uriString, workspace.folderFile(targetFolderRelative)).map { saved ->
            dao.deleteRecentByUri(item.uriString)
            val moved = workspace.getFileItemFromUri(Uri.fromFile(saved).toString())!!
            logActivity(moved.uriString, moved.name, "Moved")
            moved
        }
    }

    suspend fun compressItems(items: List<FileItem>, targetFolderRelative: String, zipName: String): Result<FileItem> =
        withContext(Dispatchers.IO) {
            workspace.compressToZip(items.map { it.uriString }, workspace.folderFile(targetFolderRelative), zipName).map { zip ->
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
                val extracted = workspace.getFileItemFromUri(Uri.fromFile(dir).toString())!!
                logActivity(extracted.uriString, extracted.name, "Extracted")
                extracted
            }
        }

    suspend fun findDuplicates(): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        val favs = dao.observeFavoriteUris().first().toSet()
        workspace.findDuplicates(favs)
    }

    suspend fun findLargeFiles(): List<FileItem> = withContext(Dispatchers.IO) {
        val favs = dao.observeFavoriteUris().first().toSet()
        workspace.findLargeFiles(favoriteUris = favs)
    }

    suspend fun searchAll(query: String, categoryFilter: FileCategory): List<Pair<FileItem, String?>> =
        withContext(Dispatchers.IO) {
            val q = query.trim().lowercase()
            val allFiles = listAllFiles()
            val indexHits = if (q.length >= 2) dao.searchIndex(query.trim()).associateBy { it.fileUri } else emptyMap()
            allFiles
                .filter { item ->
                    val catOk = categoryFilter == FileCategory.ALL ||
                        item.category == categoryFilter ||
                        (categoryFilter == FileCategory.DOCUMENTS && item.category in setOf(FileCategory.DOCUMENTS, FileCategory.WORD, FileCategory.PDFS))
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
        }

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
