package com.example.features.tools

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Workspaces
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.common.ConfirmDeleteDialog
import com.example.core.common.DuplicateGroup
import com.example.core.common.EmptyStatePanel
import com.example.core.common.FileItem
import com.example.core.common.FileListRow
import com.example.core.common.Formatters
import com.example.core.database.ActivityLogEntity
import com.example.core.database.WorkspaceEntity

@Composable
fun SmartToolsScreen(
    initialTab: Int,
    duplicates: List<DuplicateGroup>,
    largeFiles: List<FileItem>,
    workspaces: List<WorkspaceEntity>,
    activityLogs: List<ActivityLogEntity>,
    isScanning: Boolean,
    onRunScan: () -> Unit,
    onOpenFile: (FileItem) -> Unit,
    onDeleteFile: (FileItem) -> Unit,
    onCreateWorkspace: (String, String) -> Unit,
    onDeleteWorkspace: (Long) -> Unit,
    onClearActivity: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var tabIndex by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 3)) }
    var deleteCandidate by remember { mutableStateOf<FileItem?>(null) }
    var showCreateWorkspace by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { onRunScan() }

    Column(modifier = modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            Text("Smart Tools", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            if (tabIndex in 0..1) {
                IconButton(onClick = onRunScan) { Icon(Icons.Outlined.Refresh, "Rescan") }
            }
            if (tabIndex == 2) {
                IconButton(onClick = { showCreateWorkspace = true }) { Icon(Icons.Outlined.Add, "New workspace") }
            }
            if (tabIndex == 3 && activityLogs.isNotEmpty()) {
                TextButton(onClick = onClearActivity) { Text("Clear") }
            }
        }
        TabRow(selectedTabIndex = tabIndex) {
            Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("Duplicates", maxLines = 1) })
            Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("Large", maxLines = 1) })
            Tab(selected = tabIndex == 2, onClick = { tabIndex = 2 }, text = { Text("Spaces", maxLines = 1) })
            Tab(selected = tabIndex == 3, onClick = { tabIndex = 3 }, text = { Text("Activity", maxLines = 1) })
        }
        if (isScanning) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        when (tabIndex) {
            0 -> {
                if (duplicates.isEmpty() && !isScanning) {
                    EmptyStatePanel(
                        icon = Icons.Outlined.ContentCopy,
                        title = "No duplicates found",
                        body = "UniFiles compares workspace files using SHA-256 content hashes to catch exact duplicates safely."
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(duplicates, key = { it.fullHash }) { group ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Column {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("SHA-256: ${group.hashPrefix}…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        Text("Reclaim ${Formatters.formatBytes(group.wastedBytes)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                    }
                                    HorizontalDivider(thickness = 0.75.dp)
                                    group.files.forEach { file ->
                                        FileListRow(
                                            item = file,
                                            subtitleOverride = "${file.pathDisplay} • ${Formatters.formatBytes(file.sizeBytes)}",
                                            onClick = { onOpenFile(file) },
                                            onMoreClick = { deleteCandidate = file }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            1 -> {
                if (largeFiles.isEmpty() && !isScanning) {
                    EmptyStatePanel(
                        icon = Icons.Outlined.Storage,
                        title = "No files to analyze yet",
                        body = "Import or create files to inspect storage usage sorted by size."
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(largeFiles, key = { it.uriString }) { file ->
                            FileListRow(
                                item = file,
                                subtitleOverride = "${Formatters.formatBytes(file.sizeBytes)} • ${file.pathDisplay}",
                                onClick = { onOpenFile(file) },
                                onMoreClick = { deleteCandidate = file }
                            )
                        }
                    }
                }
            }
            2 -> {
                LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(workspaces, key = { it.id }) { ws ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Outlined.Workspaces, null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(ws.workspaceName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                    Text(ws.description.ifBlank { "Custom collection" }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { onDeleteWorkspace(ws.id) }) {
                                    Icon(Icons.Outlined.DeleteOutline, "Delete workspace", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
            3 -> {
                if (activityLogs.isEmpty()) {
                    EmptyStatePanel(
                        icon = Icons.Outlined.History,
                        title = "No recent activity",
                        body = "Files you create, open, edit, rename, compress, or protect will appear here."
                    )
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        items(activityLogs, key = { it.id }) { log ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(log.fileName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(log.activityType, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                                Text(Formatters.formatDate(log.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
            }
        }
    }

    deleteCandidate?.let { target ->
        ConfirmDeleteDialog(
            title = "Delete ${target.name}?",
            message = "This permanently removes ${target.name} (${Formatters.formatBytes(target.sizeBytes)}) from your workspace.",
            onDismiss = { deleteCandidate = null },
            onConfirm = {
                deleteCandidate = null
                onDeleteFile(target)
                onRunScan()
            }
        )
    }

    if (showCreateWorkspace) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateWorkspace = false },
            title = { Text("Create Workspace") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name (e.g. College)") }, singleLine = true)
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(enabled = name.isNotBlank(), onClick = {
                    showCreateWorkspace = false
                    onCreateWorkspace(name, desc)
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateWorkspace = false }) { Text("Cancel") } }
        )
    }
}
