package com.example.features.explorer

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.DriveFileMove
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Sort
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.outlined.Workspaces
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.common.ConfirmDeleteDialog
import com.example.core.common.EmptyStatePanel
import com.example.core.common.ExplorerUiState
import com.example.core.common.FileCategory
import com.example.core.common.FileItem
import com.example.core.common.FileListRow
import com.example.core.common.FileTypeTile
import com.example.core.common.Formatters
import com.example.core.common.SortDirection
import com.example.core.common.SortField
import com.example.core.common.TextPromptDialog
import com.example.core.common.UniFilesMainViewModel
import com.example.core.common.ViewMode
import com.example.core.database.LinkedFolderEntity
import com.example.core.database.WorkspaceEntity

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ExplorerScreen(
    state: ExplorerUiState,
    viewMode: ViewMode,
    sortField: SortField,
    sortDirection: SortDirection,
    linkedFolders: List<LinkedFolderEntity>,
    workspaces: List<WorkspaceEntity>,
    viewModel: UniFilesMainViewModel,
    onOpenFile: (FileItem) -> Unit,
    onSearchClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var actionItem by remember { mutableStateOf<FileItem?>(null) }
    var renameTarget by remember { mutableStateOf<FileItem?>(null) }
    var deleteTargets by remember { mutableStateOf<List<FileItem>?>(null) }
    var propertiesTarget by remember { mutableStateOf<FileItem?>(null) }
    var folderPickerAction by remember { mutableStateOf<Pair<String, FileItem>?>(null) } // "copy" or "move"
    var zipTargets by remember { mutableStateOf<List<FileItem>?>(null) }
    var workspaceTarget by remember { mutableStateOf<FileItem?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val dest = state.currentPath.ifBlank { "Downloads" }
            viewModel.importUri(uri, dest)
        }
    }

    val linkFolderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val name = uri.lastPathSegment?.substringAfter(':')?.ifBlank { "Device Folder" } ?: "Device Folder"
            viewModel.linkSafFolder(uri, name)
            viewModel.openSafFolder(uri.toString(), name)
        }
    }

    val selectionMode = state.selectedUris.isNotEmpty()
    val isAtRoot = state.currentPath.isBlank() &&
        state.activeSafTreeUri == null &&
        state.categoryFilter == FileCategory.ALL &&
        !state.showFavoritesOnly &&
        !state.showTrash

    Column(modifier = modifier.fillMaxSize()) {
        // Top Header or Selection Toolbar
        if (selectionMode) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { viewModel.clearSelection() }) {
                        Icon(Icons.Outlined.Close, contentDescription = "Clear selection")
                    }
                    Text(
                        text = "${state.selectedUris.size} selected",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { viewModel.selectAllVisible() }) {
                        Icon(Icons.Outlined.SelectAll, contentDescription = "Select all")
                    }
                    IconButton(onClick = {
                        zipTargets = state.items.filter { it.uriString in state.selectedUris }
                    }) {
                        Icon(Icons.Outlined.FolderZip, contentDescription = "Compress to ZIP")
                    }
                    IconButton(onClick = {
                        deleteTargets = state.items.filter { it.uriString in state.selectedUris }
                    }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete selected")
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isAtRoot) {
                    IconButton(onClick = {
                        if (state.activeSafTreeUri != null || state.categoryFilter != FileCategory.ALL || state.showFavoritesOnly || state.showTrash) {
                            viewModel.navigateToFolder("")
                        } else if (state.currentPath.startsWith("/")) {
                            val storageRoot = android.os.Environment.getExternalStorageDirectory()?.absolutePath ?: ""
                            val parent = java.io.File(state.currentPath).parent ?: ""
                            if (parent.isBlank() || parent == storageRoot || !parent.startsWith(storageRoot)) {
                                viewModel.navigateToFolder("")
                            } else {
                                viewModel.navigateToFolder(parent)
                            }
                        } else {
                            val parent = state.currentPath.substringBeforeLast('/', "")
                            viewModel.navigateToFolder(parent)
                        }
                    }) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Up folder")
                    }
                } else {
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = when {
                        state.showTrash -> "Trash"
                        state.activeSafName != null -> state.activeSafName
                        state.showFavoritesOnly -> "Favorites"
                        state.categoryFilter != FileCategory.ALL -> state.categoryFilter.label
                        state.currentPath.isNotBlank() -> state.currentPath.substringAfterLast('/')
                        else -> "Files"
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (state.showTrash && state.items.isNotEmpty()) {
                    TextButton(onClick = { viewModel.clearTrash() }) {
                        Text("Clear Trash", color = MaterialTheme.colorScheme.error)
                    }
                }
                IconButton(onClick = onSearchClick, modifier = Modifier.testTag("explorer_search_btn")) {
                    Icon(Icons.Outlined.Search, contentDescription = "Search")
                }
                IconButton(onClick = { showSortSheet = true }, modifier = Modifier.testTag("explorer_sort_btn")) {
                    Icon(Icons.AutoMirrored.Outlined.Sort, contentDescription = "Sort")
                }
                IconButton(
                    onClick = {
                        viewModel.setViewMode(if (viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST)
                    },
                    modifier = Modifier.testTag("explorer_view_toggle")
                ) {
                    Icon(
                        if (viewMode == ViewMode.LIST) Icons.Outlined.GridView else Icons.AutoMirrored.Outlined.ViewList,
                        contentDescription = "Toggle view mode"
                    )
                }
            }
        }

        // Breadcrumb & Action Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = false,
                onClick = { showNewFolderDialog = true },
                label = { Text("New Folder") },
                leadingIcon = { Icon(Icons.Outlined.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = false,
                onClick = { importLauncher.launch(arrayOf("*/*")) },
                label = { Text("Import File") },
                leadingIcon = { Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
            FilterChip(
                selected = false,
                onClick = { linkFolderLauncher.launch(null) },
                label = { Text("Link Device Folder") },
                leadingIcon = { Icon(Icons.Outlined.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp)) }
            )
        }

        // Breadcrumbs when inside workspace folder
        if (state.currentPath.isNotBlank()) {
            val segments = state.currentPath.split("/")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "UniFiles",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable { viewModel.navigateToFolder("") }
                )
                segments.forEachIndexed { idx, seg ->
                    Text("  /  ", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val targetPath = segments.take(idx + 1).joinToString("/")
                    val isLast = idx == segments.lastIndex
                    Text(
                        text = seg,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (isLast) FontWeight.Bold else FontWeight.Medium),
                        color = if (isLast) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable(enabled = !isLast) { viewModel.navigateToFolder(targetPath) }
                    )
                }
            }
        }

        // Linked SAF folders section at root
        if (isAtRoot && linkedFolders.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                linkedFolders.forEach { folder ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
                        modifier = Modifier.clickable { viewModel.openSafFolder(folder.treeUri, folder.displayName) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.FolderOpen, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(folder.displayName, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)

        if (state.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (state.errorMessage != null) {
            EmptyStatePanel(
                icon = Icons.Outlined.FolderOpen,
                title = "Folder unavailable",
                body = state.errorMessage,
                primaryActionLabel = "Back to Workspace",
                onPrimaryAction = { viewModel.navigateToFolder("") }
            )
        } else if (state.items.isEmpty() && !state.isLoading) {
            EmptyStatePanel(
                icon = Icons.Outlined.FolderOpen,
                title = "This folder is empty",
                body = "Import documents from your device or create a new folder to organize files here.",
                primaryActionLabel = "Import File",
                onPrimaryAction = { importLauncher.launch(arrayOf("*/*")) },
                secondaryActionLabel = "New Folder",
                onSecondaryAction = { showNewFolderDialog = true }
            )
        } else if (viewMode == ViewMode.LIST) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                items(state.items, key = { it.uriString }) { item ->
                    val isSelected = item.uriString in state.selectedUris
                    FileListRow(
                        item = item,
                        selected = isSelected,
                        selectionMode = selectionMode,
                        onClick = {
                            if (selectionMode) {
                                viewModel.toggleSelection(item.uriString)
                            } else if (state.showTrash) {
                                actionItem = item
                            } else if (item.isDirectory && !item.isExternalSaf) {
                                val nextPath = item.absolutePath ?: if (state.currentPath.isBlank()) item.name else "${state.currentPath}/${item.name}"
                                viewModel.navigateToFolder(nextPath)
                            } else {
                                onOpenFile(item)
                            }
                        },
                        onToggleFavorite = if (!item.isDirectory && !state.showTrash) { { viewModel.toggleFavorite(item) } } else null,
                        onMoreClick = { actionItem = item }
                    )
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 112.dp),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(state.items, key = { it.uriString }) { item ->
                    val isSelected = item.uriString in state.selectedUris
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.combinedClickable(
                            onClick = {
                                if (selectionMode) {
                                    viewModel.toggleSelection(item.uriString)
                                } else if (state.showTrash) {
                                    actionItem = item
                                } else if (item.isDirectory && !item.isExternalSaf) {
                                    val nextPath = item.absolutePath ?: if (state.currentPath.isBlank()) item.name else "${state.currentPath}/${item.name}"
                                    viewModel.navigateToFolder(nextPath)
                                } else {
                                    onOpenFile(item)
                                }
                            },
                            onLongClick = { viewModel.toggleSelection(item.uriString) }
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            FileTypeTile(item = item, size = 50.dp)
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (item.isDirectory) "${item.childCount} items" else Formatters.formatBytes(item.sizeBytes),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    // New Folder Dialog
    if (showNewFolderDialog) {
        TextPromptDialog(
            title = "Create Folder",
            label = "Folder name",
            confirmLabel = "Create",
            onDismiss = { showNewFolderDialog = false },
            onConfirm = {
                showNewFolderDialog = false
                viewModel.createFolder(it)
            }
        )
    }

    // Sort Sheet
    if (showSortSheet) {
        ModalBottomSheet(onDismissRequest = { showSortSheet = false }) {
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text("Sort files", style = MaterialTheme.typography.titleLarge)
                Spacer(modifier = Modifier.height(12.dp))
                SortField.entries.forEach { field ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                viewModel.setSort(field, sortDirection)
                                showSortSheet = false
                            }
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(field.label, style = MaterialTheme.typography.bodyLarge)
                        if (field == sortField) {
                            Text("Active", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SortDirection.entries.forEach { dir ->
                        FilterChip(
                            selected = sortDirection == dir,
                            onClick = {
                                viewModel.setSort(sortField, dir)
                                showSortSheet = false
                            },
                            label = { Text(dir.label) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // File Actions Sheet
    actionItem?.let { item ->
        ModalBottomSheet(onDismissRequest = { actionItem = null }) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp, start = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FileTypeTile(item = item, size = 40.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${Formatters.formatBytes(item.sizeBytes)} • ${Formatters.formatDate(item.modifiedAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                HorizontalDivider()
                if (state.showTrash) {
                    SheetActionRow("Restore to Original Location", Icons.Outlined.Unarchive) {
                        actionItem = null; viewModel.restoreTrashItem(item)
                    }
                    SheetActionRow("Delete Permanently", Icons.Outlined.DeleteOutline, tintError = true) {
                        actionItem = null; deleteTargets = listOf(item)
                    }
                } else {
                if (!item.isDirectory) {
                    SheetActionRow("Open", Icons.AutoMirrored.Outlined.OpenInNew) {
                        actionItem = null; onOpenFile(item)
                    }
                    SheetActionRow(
                        if (item.isFavorite) "Remove from Favorites" else "Add to Favorites",
                        if (item.isFavorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder
                    ) {
                        actionItem = null; viewModel.toggleFavorite(item)
                    }
                    SheetActionRow("Share", Icons.Outlined.Share) {
                        actionItem = null
                        Formatters.shareFile(context, item.uriString, item.mimeType)
                            .onFailure { viewModel.emitMessage("Unable to share file.") }
                    }
                    SheetActionRow("Open with another app", Icons.AutoMirrored.Outlined.OpenInNew) {
                        actionItem = null
                        Formatters.openWithExternalApp(context, item.uriString, item.mimeType)
                            .onFailure { viewModel.emitMessage("No compatible app found.") }
                    }
                    SheetActionRow("Add to Workspace", Icons.Outlined.Workspaces) {
                        actionItem = null; workspaceTarget = item
                    }
                    if (item.extension == "zip") {
                        SheetActionRow("Extract Archive", Icons.Outlined.Unarchive) {
                            actionItem = null; viewModel.extractArchive(item)
                        }
                    } else {
                        SheetActionRow("Compress to ZIP", Icons.Outlined.FolderZip) {
                            actionItem = null; zipTargets = listOf(item)
                        }
                    }
                    SheetActionRow("Protect in Secure Vault", Icons.Outlined.Lock) {
                        actionItem = null; viewModel.protectInVault(item)
                    }
                }
                if (!item.isExternalSaf) {
                    SheetActionRow("Rename", Icons.Outlined.DriveFileRenameOutline) {
                        actionItem = null; renameTarget = item
                    }
                    SheetActionRow("Copy to…", Icons.Outlined.ContentCopy) {
                        actionItem = null; folderPickerAction = "copy" to item
                    }
                    SheetActionRow("Move to…", Icons.AutoMirrored.Outlined.DriveFileMove) {
                        actionItem = null; folderPickerAction = "move" to item
                    }
                }
                SheetActionRow("Properties", Icons.Outlined.Info) {
                    actionItem = null; propertiesTarget = item
                }
                SheetActionRow("Delete", Icons.Outlined.DeleteOutline, tintError = true) {
                    actionItem = null; deleteTargets = listOf(item)
                }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    renameTarget?.let { target ->
        TextPromptDialog(
            title = "Rename",
            label = "New name",
            initialValue = target.name,
            confirmLabel = "Rename",
            onDismiss = { renameTarget = null },
            onConfirm = { newName ->
                renameTarget = null
                viewModel.renameItem(target, newName)
            }
        )
    }

    deleteTargets?.let { targets ->
        ConfirmDeleteDialog(
            title = "Delete ${if (targets.size == 1) targets.first().name else "${targets.size} items"}?",
            message = "This permanently removes the selected file(s) from storage. This action cannot be undone.",
            onDismiss = { deleteTargets = null },
            onConfirm = {
                deleteTargets = null
                viewModel.deleteItems(targets)
            }
        )
    }

    zipTargets?.let { targets ->
        TextPromptDialog(
            title = "Compress to ZIP",
            label = "Archive name",
            initialValue = if (targets.size == 1) targets.first().name.substringBeforeLast('.') else "UniFiles_Archive",
            confirmLabel = "Compress",
            onDismiss = { zipTargets = null },
            onConfirm = { name ->
                zipTargets = null
                viewModel.compressItems(targets, name)
            }
        )
    }

    folderPickerAction?.let { (op, target) ->
        AlertDialog(
            onDismissRequest = { folderPickerAction = null },
            title = { Text(if (op == "copy") "Copy to folder" else "Move to folder") },
            text = {
                Column {
                    viewModel.repository.getWorkspaceFolders().forEach { folder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    folderPickerAction = null
                                    if (op == "copy") viewModel.copyItem(target, folder)
                                    else viewModel.moveItem(target, folder)
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.FolderOpen, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(folder, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { folderPickerAction = null }) { Text("Cancel") } }
        )
    }

    workspaceTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { workspaceTarget = null },
            title = { Text("Add to Workspace") },
            text = {
                Column {
                    workspaces.forEach { ws ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    workspaceTarget = null
                                    viewModel.addFileToWorkspace(ws.id, target)
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Outlined.Workspaces, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(ws.workspaceName, style = MaterialTheme.typography.titleSmall)
                                Text(ws.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { workspaceTarget = null }) { Text("Close") } }
        )
    }

    propertiesTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { propertiesTarget = null },
            title = { Text("Properties") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    PropertyLine("Name", target.name)
                    PropertyLine("Location", target.pathDisplay)
                    PropertyLine("Category", target.category.label)
                    PropertyLine("MIME Type", target.mimeType)
                    PropertyLine("Size", Formatters.formatBytes(target.sizeBytes))
                    PropertyLine("Modified", Formatters.formatFullDate(target.modifiedAt))
                    PropertyLine("Source", if (target.isExternalSaf) "Device (SAF URI)" else "UniFiles Workspace")
                }
            },
            confirmButton = { Button(onClick = { propertiesTarget = null }) { Text("Done") } }
        )
    }
}

@Composable
private fun SheetActionRow(
    label: String,
    icon: ImageVector,
    tintError: Boolean = false,
    onClick: () -> Unit
) {
    val color = if (tintError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = label, tint = color, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(14.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = color)
    }
}

@Composable
private fun PropertyLine(key: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(key, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
