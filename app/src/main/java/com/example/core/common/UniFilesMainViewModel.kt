package com.example.core.common

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.database.ActivityLogEntity
import com.example.core.database.LinkedFolderEntity
import com.example.core.database.RecentFileEntity
import com.example.core.database.WorkspaceEntity
import com.example.core.storage.UserPreferences
import com.example.data.repository.UniFilesRepository
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ExplorerUiState(
    val currentPath: String = "",
    val activeSafTreeUri: String? = null,
    val activeSafName: String? = null,
    val categoryFilter: FileCategory = FileCategory.ALL,
    val items: List<FileItem> = emptyList(),
    val selectedUris: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val showFavoritesOnly: Boolean = false
)

class UniFilesMainViewModel(val repository: UniFilesRepository) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = repository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    val recents: StateFlow<List<RecentFileEntity>> = repository.recentFilesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val favoriteUris: StateFlow<Set<String>> = combine(repository.favoriteUrisFlow) { arr ->
        arr[0].toSet()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val workspaces: StateFlow<List<WorkspaceEntity>> = repository.workspacesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activityLogs: StateFlow<List<ActivityLogEntity>> = repository.activityLogsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val linkedFolders: StateFlow<List<LinkedFolderEntity>> = repository.linkedFoldersFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _storageStats = MutableStateFlow(
        StorageStats(0L, 0L, 0L, 0L, emptyMap(), emptyMap(), 0)
    )
    val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

    private val _explorerState = MutableStateFlow(ExplorerUiState())
    val explorerState: StateFlow<ExplorerUiState> = _explorerState.asStateFlow()

    private val _allWorkspaceFiles = MutableStateFlow<List<FileItem>>(emptyList())
    val allWorkspaceFiles: StateFlow<List<FileItem>> = _allWorkspaceFiles.asStateFlow()

    private val _searchResults = MutableStateFlow<List<Pair<FileItem, String?>>>(emptyList())
    val searchResults: StateFlow<List<Pair<FileItem, String?>>> = _searchResults.asStateFlow()

    private val _duplicates = MutableStateFlow<List<DuplicateGroup>>(emptyList())
    val duplicates: StateFlow<List<DuplicateGroup>> = _duplicates.asStateFlow()

    private val _largeFiles = MutableStateFlow<List<FileItem>>(emptyList())
    val largeFiles: StateFlow<List<FileItem>> = _largeFiles.asStateFlow()

    private val _isScanningTools = MutableStateFlow(false)
    val isScanningTools: StateFlow<Boolean> = _isScanningTools.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>()
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    init {
        viewModelScope.launch {
            repository.ensureDefaultWorkspaces()
            refreshAll()
        }
    }

    fun refreshAll() {
        viewModelScope.launch {
            _storageStats.value = repository.loadStorageStats()
            _allWorkspaceFiles.value = repository.listAllFiles()
            loadCurrentExplorer()
        }
    }

    fun navigateToFolder(relativePath: String) {
        _explorerState.value = _explorerState.value.copy(
            currentPath = relativePath,
            activeSafTreeUri = null,
            activeSafName = null,
            categoryFilter = FileCategory.ALL,
            showFavoritesOnly = false,
            selectedUris = emptySet()
        )
        loadCurrentExplorer()
    }

    fun openCategory(category: FileCategory, favoritesOnly: Boolean = false) {
        _explorerState.value = _explorerState.value.copy(
            currentPath = "",
            activeSafTreeUri = null,
            activeSafName = null,
            categoryFilter = category,
            showFavoritesOnly = favoritesOnly,
            selectedUris = emptySet()
        )
        loadCurrentExplorer()
    }

    fun openSafFolder(treeUri: String, name: String) {
        _explorerState.value = _explorerState.value.copy(
            activeSafTreeUri = treeUri,
            activeSafName = name,
            categoryFilter = FileCategory.ALL,
            showFavoritesOnly = false,
            selectedUris = emptySet()
        )
        loadCurrentExplorer()
    }

    fun loadCurrentExplorer() {
        val state = _explorerState.value
        val prefs = preferences.value
        viewModelScope.launch {
            _explorerState.value = state.copy(isLoading = true, errorMessage = null)
            try {
                val rawItems = when {
                    state.activeSafTreeUri != null -> {
                        repository.listSafChildren(state.activeSafTreeUri).getOrThrow()
                    }
                    state.showFavoritesOnly -> {
                        repository.listAllFiles().filter { it.isFavorite }
                    }
                    state.categoryFilter != FileCategory.ALL -> {
                        repository.listAllFiles().filter { item ->
                            item.category == state.categoryFilter ||
                                (state.categoryFilter == FileCategory.DOCUMENTS &&
                                    item.category in setOf(FileCategory.DOCUMENTS, FileCategory.WORD, FileCategory.PDFS))
                        }
                    }
                    else -> repository.listDirectory(state.currentPath)
                }
                val sorted = sortItems(rawItems, prefs.defaultSortField, prefs.defaultSortDirection)
                _explorerState.value = _explorerState.value.copy(
                    items = sorted,
                    isLoading = false,
                    errorMessage = null
                )
            } catch (e: Exception) {
                _explorerState.value = _explorerState.value.copy(
                    items = emptyList(),
                    isLoading = false,
                    errorMessage = e.localizedMessage ?: "Unable to read this folder. Check permissions."
                )
            }
        }
    }

    private fun sortItems(items: List<FileItem>, field: SortField, direction: SortDirection): List<FileItem> {
        val comparator = when (field) {
            SortField.NAME -> compareBy<FileItem> { it.name.lowercase() }
            SortField.MODIFIED -> compareBy<FileItem> { it.modifiedAt }
            SortField.SIZE -> compareBy<FileItem> { it.sizeBytes }
            SortField.TYPE -> compareBy<FileItem> { it.extension.lowercase() }
        }
        val ordered = if (direction == SortDirection.ASC) items.sortedWith(comparator) else items.sortedWith(comparator.reversed())
        return ordered.sortedByDescending { it.isDirectory }
    }

    fun toggleSelection(uri: String) {
        val current = _explorerState.value.selectedUris
        _explorerState.value = _explorerState.value.copy(
            selectedUris = if (uri in current) current - uri else current + uri
        )
    }

    fun selectAllVisible() {
        val all = _explorerState.value.items.map { it.uriString }.toSet()
        _explorerState.value = _explorerState.value.copy(selectedUris = all)
    }

    fun clearSelection() {
        _explorerState.value = _explorerState.value.copy(selectedUris = emptySet())
    }

    fun toggleFavorite(item: FileItem) {
        viewModelScope.launch {
            val nowFav = repository.toggleFavorite(item)
            _toastEvents.emit(if (nowFav) "Added to favorites" else "Removed from favorites")
            refreshAll()
        }
    }

    fun createFolder(name: String) {
        viewModelScope.launch {
            repository.createFolder(_explorerState.value.currentPath, name)
                .onSuccess {
                    _toastEvents.emit("Folder \"${it.name}\" created")
                    refreshAll()
                }
                .onFailure { _toastEvents.emit(it.message ?: "Failed to create folder") }
        }
    }

    fun createDocumentAndOpen(type: String, title: String, onCreated: (FileItem) -> Unit) {
        viewModelScope.launch {
            val defaultFolder = preferences.value.defaultSaveFolder
            val result = when (type) {
                "docx" -> repository.createWordDocument(defaultFolder, title)
                "xlsx" -> repository.createSpreadsheet("Spreadsheets", title)
                "pptx" -> repository.createPresentation("Presentations", title)
                "pdf" -> repository.createBlankPdf("PDFs", title, "Created in UniFiles\n\nAdd annotations, signatures, or compress from the PDF Toolkit.")
                else -> repository.createTextFile(defaultFolder, title, "")
            }
            result.onSuccess { item ->
                repository.recordOpened(item)
                refreshAll()
                onCreated(item)
            }.onFailure {
                _toastEvents.emit(it.message ?: "Could not create document.")
            }
        }
    }

    fun importUri(uri: Uri, targetFolder: String = "Downloads", onImported: ((FileItem) -> Unit)? = null) {
        viewModelScope.launch {
            repository.importUri(uri, targetFolder)
                .onSuccess { item ->
                    _toastEvents.emit("Imported ${item.name}")
                    refreshAll()
                    onImported?.invoke(item)
                }
                .onFailure {
                    _toastEvents.emit(it.message ?: "Failed to import file.")
                }
        }
    }

    fun renameItem(item: FileItem, newName: String) {
        viewModelScope.launch {
            repository.renameItem(item, newName)
                .onSuccess {
                    _toastEvents.emit("Renamed to ${it.name}")
                    refreshAll()
                }
                .onFailure { _toastEvents.emit(it.message ?: "Rename failed.") }
        }
    }

    fun deleteItems(items: List<FileItem>) {
        viewModelScope.launch {
            var deleted = 0
            var failed = 0
            items.forEach { item ->
                repository.deleteItem(item)
                    .onSuccess { deleted++ }
                    .onFailure { failed++ }
            }
            clearSelection()
            refreshAll()
            val msg = when {
                failed == 0 -> "Deleted $deleted item${if (deleted == 1) "" else "s"}"
                else -> "Deleted $deleted, failed $failed"
            }
            _toastEvents.emit(msg)
        }
    }

    fun copyItem(item: FileItem, targetFolder: String) {
        viewModelScope.launch {
            repository.copyItem(item, targetFolder)
                .onSuccess {
                    _toastEvents.emit("Copied to $targetFolder")
                    refreshAll()
                }
                .onFailure { _toastEvents.emit(it.message ?: "Copy failed.") }
        }
    }

    fun moveItem(item: FileItem, targetFolder: String) {
        viewModelScope.launch {
            repository.moveItem(item, targetFolder)
                .onSuccess {
                    _toastEvents.emit("Moved to $targetFolder")
                    refreshAll()
                }
                .onFailure { _toastEvents.emit(it.message ?: "Move failed.") }
        }
    }

    fun compressItems(items: List<FileItem>, archiveName: String) {
        viewModelScope.launch {
            repository.compressItems(items, "Archives", archiveName)
                .onSuccess {
                    clearSelection()
                    _toastEvents.emit("Created ${it.name}")
                    refreshAll()
                }
                .onFailure { _toastEvents.emit(it.message ?: "Compression failed.") }
        }
    }

    fun extractArchive(item: FileItem) {
        viewModelScope.launch {
            repository.extractZip(item)
                .onSuccess {
                    _toastEvents.emit("Extracted to Archives / ${it.name}")
                    refreshAll()
                }
                .onFailure { _toastEvents.emit(it.message ?: "Extraction failed.") }
        }
    }

    fun protectInVault(item: FileItem) {
        if (!repository.vault.isPinConfigured()) {
            viewModelScope.launch {
                _toastEvents.emit("Set up your Vault PIN first in Secure Vault.")
            }
            return
        }
        viewModelScope.launch {
            repository.moveFileToVault(item, deleteOriginal = true)
                .onSuccess {
                    _toastEvents.emit("Encrypted and moved to Secure Vault")
                    refreshAll()
                }
                .onFailure { _toastEvents.emit(it.message ?: "Vault encryption failed.") }
        }
    }

    fun runSearch(query: String, category: FileCategory) {
        viewModelScope.launch {
            _searchResults.value = repository.searchAll(query, category)
        }
    }

    fun runSmartScan() {
        viewModelScope.launch {
            _isScanningTools.value = true
            _duplicates.value = repository.findDuplicates()
            _largeFiles.value = repository.findLargeFiles()
            _isScanningTools.value = false
        }
    }

    fun createWorkspace(name: String, desc: String) {
        viewModelScope.launch {
            repository.createWorkspace(name, desc)
                .onSuccess { _toastEvents.emit("Workspace created") }
                .onFailure { _toastEvents.emit(it.message ?: "Could not create workspace.") }
        }
    }

    fun deleteWorkspace(id: Long) {
        viewModelScope.launch {
            repository.deleteWorkspace(id)
            _toastEvents.emit("Workspace removed")
        }
    }

    fun addFileToWorkspace(workspaceId: Long, item: FileItem) {
        viewModelScope.launch {
            repository.addFileToWorkspace(workspaceId, item)
            _toastEvents.emit("Added to workspace")
        }
    }

    fun linkSafFolder(uri: Uri, displayName: String) {
        viewModelScope.launch {
            repository.linkSafFolder(uri, displayName)
            _toastEvents.emit("Linked folder \"$displayName\"")
        }
    }

    fun unlinkSafFolder(treeUri: String) {
        viewModelScope.launch {
            repository.unlinkSafFolder(treeUri)
            if (_explorerState.value.activeSafTreeUri == treeUri) navigateToFolder("")
            _toastEvents.emit("Folder unlinked")
        }
    }

    fun setTheme(mode: ThemeMode) { viewModelScope.launch { repository.updateTheme(mode) } }
    fun setViewMode(mode: ViewMode) { viewModelScope.launch { repository.updateViewMode(mode) } }
    fun setSort(field: SortField, dir: SortDirection) {
        viewModelScope.launch {
            repository.updateSort(field, dir)
            loadCurrentExplorer()
        }
    }
    fun setDefaultSaveFolder(folder: String) { viewModelScope.launch { repository.updateDefaultSaveFolder(folder) } }
    fun setAiConsentPolicy(askEveryTime: Boolean, grantedOnce: Boolean) {
        viewModelScope.launch { repository.updateAiConsentPolicy(askEveryTime, grantedOnce) }
    }
    fun setVaultAutoLock(seconds: Int) { viewModelScope.launch { repository.updateVaultAutoLock(seconds) } }
    fun setBiometric(enabled: Boolean) { viewModelScope.launch { repository.updateBiometric(enabled) } }
    fun setDarkPdfReading(enabled: Boolean) { viewModelScope.launch { repository.updateDarkPdfReading(enabled) } }
    fun clearLogs() { viewModelScope.launch { repository.clearActivityLogs() } }
    fun emitMessage(msg: String) { viewModelScope.launch { _toastEvents.emit(msg) } }
}
