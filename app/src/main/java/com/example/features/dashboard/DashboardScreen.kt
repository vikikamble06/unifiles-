package com.example.features.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.common.EmptyStatePanel
import com.example.core.common.FileCategory
import com.example.core.common.FileItem
import com.example.core.common.FileListRow
import com.example.core.common.Formatters
import com.example.core.common.SectionHeader
import com.example.core.common.StorageDistributionBar
import com.example.core.common.StorageStats
import com.example.core.common.UniFilesLogo
import com.example.core.database.RecentFileEntity
import com.example.core.database.WorkspaceEntity
import java.util.Calendar

@Composable
fun DashboardScreen(
    storageStats: StorageStats,
    recents: List<RecentFileEntity>,
    workspaces: List<WorkspaceEntity>,
    favoriteUris: Set<String>,
    onSearchClick: () -> Unit,
    onActivityClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onOpenCategory: (FileCategory, Boolean) -> Unit,
    onOpenFolder: (String) -> Unit,
    onOpenRecent: (RecentFileEntity) -> Unit,
    onToggleFavoriteUri: (FileItem) -> Unit,
    onOpenCreate: () -> Unit,
    onOpenPdfTools: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenVault: () -> Unit,
    onOpenSmartTools: (Int) -> Unit,
    onOpenCloud: () -> Unit,
    onOpenAiAssistant: () -> Unit,
    modifier: Modifier = Modifier
) {
    val greeting = remember {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        when (hour) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        // Compact Editorial Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UniFilesLogo(size = 34.dp)
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "UniFiles",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "$greeting • One App. Every File.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onActivityClick, modifier = Modifier.testTag("dashboard_activity_btn")) {
                    Icon(
                        imageVector = Icons.Outlined.Notifications,
                        contentDescription = "Recent activity",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = onSettingsClick, modifier = Modifier.testTag("dashboard_settings_btn")) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "Settings",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Universal Search Field Bar
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clickable(onClick = onSearchClick)
                    .testTag("dashboard_search_bar"),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Search files, types, or content…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "⌘F",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        // Storage Overview Panel (distinguishes Device vs App Workspace honestly)
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Outlined.Storage,
                                contentDescription = "Storage",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Storage Overview",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                        Text(
                            text = "Large Files →",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clickable { onOpenSmartTools(1) }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "DEVICE STORAGE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            val pct = if (storageStats.deviceTotalBytes > 0) {
                                ((storageStats.deviceUsedBytes * 100L) / storageStats.deviceTotalBytes).toInt()
                            } else 0
                            Text(
                                text = "${Formatters.formatBytes(storageStats.deviceUsedBytes)} / ${Formatters.formatBytes(storageStats.deviceTotalBytes)} ($pct%)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "AVAILABLE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = Formatters.formatBytes(storageStats.deviceAvailableBytes),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    StorageDistributionBar(categoryBytes = storageStats.categoryBytes)
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "UniFiles Workspace: ${Formatters.formatBytes(storageStats.workspaceTotalBytes)} • ${storageStats.totalFileCount} file${if (storageStats.totalFileCount == 1) "" else "s"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                FileCategory.WORD to "W",
                                FileCategory.SPREADSHEETS to "X",
                                FileCategory.PRESENTATIONS to "P",
                                FileCategory.PDFS to "PDF"
                            ).forEach { (cat, tag) ->
                                val count = storageStats.categoryCounts[cat] ?: 0
                                val accent = Formatters.accentColorFor(cat)
                                Text(
                                    text = "$tag:$count",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent
                                )
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Quick Access Categories (horizontal compact strip + 2-row structured grid)
        item {
            SectionHeader(
                title = "Quick Access",
                actionLabel = "All Files",
                onAction = { onOpenCategory(FileCategory.ALL, false) }
            )
            val quickItems = listOf(
                Triple("All Files", Icons.Outlined.FolderOpen, FileCategory.ALL),
                Triple("Word", Formatters.iconForCategory(FileCategory.WORD), FileCategory.WORD),
                Triple("Excel", Formatters.iconForCategory(FileCategory.SPREADSHEETS), FileCategory.SPREADSHEETS),
                Triple("Slides", Formatters.iconForCategory(FileCategory.PRESENTATIONS), FileCategory.PRESENTATIONS),
                Triple("PDFs", Icons.Outlined.PictureAsPdf, FileCategory.PDFS),
                Triple("Images", Formatters.iconForCategory(FileCategory.IMAGES), FileCategory.IMAGES),
                Triple("Videos", Formatters.iconForCategory(FileCategory.VIDEOS), FileCategory.VIDEOS),
                Triple("Audio", Formatters.iconForCategory(FileCategory.AUDIO), FileCategory.AUDIO)
            )
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                quickItems.chunked(4).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        row.forEach { (label, icon, cat) ->
                            val accent = Formatters.accentColorFor(cat)
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onOpenCategory(cat, false) }
                                    .testTag("quick_access_${cat.name.lowercase()}"),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = label,
                                        tint = accent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.height(5.dp))
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CompactAccessChip(
                        label = "Documents",
                        icon = Formatters.iconForCategory(FileCategory.DOCUMENTS),
                        onClick = { onOpenFolder("Documents") },
                        modifier = Modifier.weight(1f)
                    )
                    CompactAccessChip(
                        label = "Downloads",
                        icon = Icons.Outlined.FolderOpen,
                        onClick = { onOpenFolder("Downloads") },
                        modifier = Modifier.weight(1f)
                    )
                    CompactAccessChip(
                        label = "Favorites",
                        icon = Icons.Outlined.FavoriteBorder,
                        onClick = { onOpenCategory(FileCategory.ALL, true) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Workspace Tools Strip (PDF Toolkit, Scanner, AI, Vault, Duplicates, Cloud)
        item {
            SectionHeader(title = "Productivity Tools")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ToolShortcutCard("PDF Toolkit", "Merge, split, sign", Icons.Outlined.PictureAsPdf, onOpenPdfTools)
                ToolShortcutCard("Scan & OCR", "Camera to PDF", Icons.Outlined.DocumentScanner, onOpenScanner)
                ToolShortcutCard("AI Assistant", "Ask Gemini", Icons.Outlined.AutoAwesome, onOpenAiAssistant)
                ToolShortcutCard("Secure Vault", "AES-256 lock", Icons.Outlined.Lock, onOpenVault)
                ToolShortcutCard("Duplicates", "SHA-256 scan", Icons.Outlined.ContentCopy, { onOpenSmartTools(0) })
                ToolShortcutCard("Cloud", "Drive, OneDrive", Icons.Outlined.CloudQueue, onOpenCloud)
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        // Custom Workspaces Row
        if (workspaces.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Workspaces",
                    actionLabel = "Manage",
                    onAction = { onOpenSmartTools(2) }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    workspaces.forEach { ws ->
                        Surface(
                            modifier = Modifier
                                .width(142.dp)
                                .clickable { onOpenSmartTools(2) },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = ws.workspaceName,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = ws.description.ifBlank { "Collection" },
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }

        // Recent Documents Header
        item {
            SectionHeader(
                title = "Recent Documents",
                actionLabel = "Create New",
                onAction = onOpenCreate
            )
            HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)
        }

        if (recents.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Outlined.History,
                    title = "Your workspace is ready",
                    body = "Create a Word, Excel, PowerPoint, or PDF document — or import files from your device.",
                    primaryActionLabel = "Create Document",
                    onPrimaryAction = onOpenCreate,
                    secondaryActionLabel = "Browse Files",
                    onSecondaryAction = { onOpenCategory(FileCategory.ALL, false) }
                )
            }
        } else {
            items(recents.take(10), key = { it.fileUri }) { recent ->
                val cat = runCatching { FileCategory.valueOf(recent.category) }.getOrDefault(FileCategory.OTHER)
                val asItem = FileItem(
                    uriString = recent.fileUri,
                    name = recent.fileName,
                    pathDisplay = recent.fileName,
                    isDirectory = false,
                    sizeBytes = recent.fileSize,
                    modifiedAt = recent.lastOpenedAt,
                    mimeType = recent.mimeType,
                    extension = recent.extension,
                    category = cat,
                    isFavorite = recent.fileUri in favoriteUris
                )
                FileListRow(
                    item = asItem,
                    onClick = { onOpenRecent(recent) },
                    onToggleFavorite = { onToggleFavoriteUri(asItem) }
                )
            }
        }
    }
}

@Composable
private fun CompactAccessChip(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ToolShortcutCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .width(136.dp)
            .clickable(onClick = onClick)
            .testTag("tool_${title.lowercase().replace(" ", "_")}"),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(17.dp)
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
