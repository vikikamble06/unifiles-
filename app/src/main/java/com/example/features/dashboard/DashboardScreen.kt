package com.example.features.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FolderSpecial
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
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
import com.example.core.common.StorageDonutChart
import com.example.core.common.StorageStats
import com.example.core.common.UniFilesLogo
import com.example.core.database.RecentFileEntity
import com.example.core.database.WorkspaceEntity
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.FormatTrash
import com.example.ui.theme.SoftPurple
import com.example.ui.theme.SoftPurpleBright
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    storageStats: StorageStats,
    recents: List<RecentFileEntity>,
    frequentFiles: List<RecentFileEntity> = emptyList(),
    workspaces: List<WorkspaceEntity>,
    favoriteUris: Set<String>,
    hasFullStorageAccess: Boolean = true,
    isScanning: Boolean = false,
    onRequestStorageAccess: () -> Unit = {},
    onRefreshStorage: () -> Unit = {},
    onClearTrash: () -> Unit = {},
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
    var showStorageAnalysis by remember { mutableStateOf(false) }

    val greeting = remember {
        when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    val usedPercent = if (storageStats.deviceTotalBytes > 0) {
        ((storageStats.deviceUsedBytes * 100L) / storageStats.deviceTotalBytes).toInt().coerceIn(0, 100)
    } else 0

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 28.dp)
    ) {
        // Premium Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                UniFilesLogo(size = 40.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$greeting!",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "UniFiles • Browse & edit your files",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onRefreshStorage) {
                    Icon(
                        imageVector = Icons.Outlined.Refresh,
                        contentDescription = "Rescan files",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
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
            if (isScanning) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(2.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
            }
        }

        // Sleek Search Bar
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clickable(onClick = onSearchClick)
                    .testTag("dashboard_search_bar"),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Search,
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Search file, type, or content…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        // Non-intrusive Permission Prompt Banner (if All Files Access not granted yet)
        if (!hasFullStorageAccess) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = SoftPurple.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, SoftPurple.copy(alpha = 0.45f))
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(SoftPurple.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.FolderSpecial, null, tint = SoftPurpleBright, modifier = Modifier.size(22.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Unlock all phone files",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                "Grant All Files Access to auto-discover documents without importing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = onRequestStorageAccess,
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text("Enable", fontSize = 12.sp)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }
        }

        // Storage Overview Card with Circular Donut Chart (matching reference visual)
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clickable { showStorageAnalysis = true },
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Available Storage",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = Formatters.formatBytes(storageStats.deviceAvailableBytes),
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            StorageLegendRow(
                                color = ElectricBlue,
                                label = "Used",
                                value = Formatters.formatBytes(storageStats.deviceUsedBytes)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            StorageLegendRow(
                                color = SoftPurpleBright,
                                label = "Total",
                                value = Formatters.formatBytes(storageStats.deviceTotalBytes)
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            StorageLegendRow(
                                color = Color(0xFF10B981),
                                label = "Indexed",
                                value = "${storageStats.totalFileCount} files"
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        StorageDonutChart(
                            usedPercent = usedPercent,
                            size = 112.dp,
                            strokeWidth = 13.dp
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    StorageDistributionBar(categoryBytes = storageStats.categoryBytes)
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Tap for Storage Analysis",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Large Files →",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.clickable { onOpenSmartTools(1) }
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }

        // Categories 2-Column Vibrant Cards (matching demo.jpg middle screen)
        item {
            SectionHeader(
                title = "Categories",
                actionLabel = "All Files",
                onAction = { onOpenCategory(FileCategory.ALL, false) }
            )
            val categoryCards = listOf(
                Triple(FileCategory.IMAGES, "Images", "${storageStats.categoryCounts[FileCategory.IMAGES] ?: 0} items"),
                Triple(FileCategory.VIDEOS, "Videos", "${storageStats.categoryCounts[FileCategory.VIDEOS] ?: 0} items"),
                Triple(FileCategory.WORD, "Word", "${storageStats.categoryCounts[FileCategory.WORD] ?: 0} docs"),
                Triple(FileCategory.SPREADSHEETS, "Excel", "${storageStats.categoryCounts[FileCategory.SPREADSHEETS] ?: 0} sheets"),
                Triple(FileCategory.PRESENTATIONS, "PowerPoint", "${storageStats.categoryCounts[FileCategory.PRESENTATIONS] ?: 0} decks"),
                Triple(FileCategory.PDFS, "PDF", "${storageStats.categoryCounts[FileCategory.PDFS] ?: 0} files"),
                Triple(FileCategory.DOCUMENTS, "Documents", "${storageStats.categoryCounts[FileCategory.DOCUMENTS] ?: 0} files"),
                Triple(FileCategory.AUDIO, "Audio", "${storageStats.categoryCounts[FileCategory.AUDIO] ?: 0} tracks"),
                Triple(FileCategory.DOWNLOADS, "Downloads", "${storageStats.downloadsCount} items"),
                Triple(FileCategory.ARCHIVES, "Archives", "${storageStats.categoryCounts[FileCategory.ARCHIVES] ?: 0} zips"),
                Triple(FileCategory.APPS, "Applications", "${storageStats.categoryCounts[FileCategory.APPS] ?: 0} apks"),
                Triple(FileCategory.FAVORITES, "Favorites", "${storageStats.favoritesCount} saved")
            )
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                categoryCards.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        pair.forEach { (cat, title, subtitle) ->
                            CategoryDashCard(
                                category = cat,
                                title = title,
                                subtitle = subtitle,
                                onClick = { onOpenCategory(cat, cat == FileCategory.FAVORITES) },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("quick_access_${cat.name.lowercase()}")
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        // Trash Card with Mini Donut & Clear Trash Button (matching demo.jpg!)
        item {
            val trashPct = if (storageStats.deviceTotalBytes > 0L) {
                ((storageStats.trashBytes * 100L) / storageStats.deviceTotalBytes).toInt().coerceIn(0, 100)
            } else 0
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .clickable { onOpenCategory(FileCategory.TRASH, false) },
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(FormatTrash.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Trash", tint = FormatTrash, modifier = Modifier.size(24.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Trash",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                "${storageStats.trashCount} items • ${Formatters.formatBytes(storageStats.trashBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StorageDonutChart(
                            usedPercent = trashPct,
                            primaryColor = FormatTrash,
                            secondaryColor = Color(0xFFFB923C),
                            centerTitle = "$trashPct%",
                            centerSubtitle = "",
                            size = 54.dp,
                            strokeWidth = 6.dp
                        )
                    }
                    if (storageStats.trashCount > 0) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onClearTrash,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SoftPurple)
                        ) {
                            Text("Clear Trash", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }

        // Productivity Tools Strip
        item {
            SectionHeader(title = "Productivity Suite")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ToolShortcutCard("PDF Toolkit", "Merge, split, sign", Icons.Outlined.PictureAsPdf, Color(0xFFEF4444), onOpenPdfTools)
                ToolShortcutCard("Scan & OCR", "Camera to PDF", Icons.Outlined.DocumentScanner, Color(0xFF38BDF8), onOpenScanner)
                ToolShortcutCard("AI Assistant", "Ask Gemini", Icons.Outlined.AutoAwesome, SoftPurpleBright, onOpenAiAssistant)
                ToolShortcutCard("Secure Vault", "AES-256 lock", Icons.Outlined.Lock, Color(0xFF10B981), onOpenVault)
                ToolShortcutCard("Duplicates", "SHA-256 scan", Icons.Outlined.ContentCopy, Color(0xFFF59E0B), { onOpenSmartTools(0) })
                ToolShortcutCard("Cloud", "Drive, OneDrive", Icons.Outlined.CloudQueue, ElectricBlue, onOpenCloud)
            }
            Spacer(modifier = Modifier.height(18.dp))
        }

        // Frequently Accessed
        if (frequentFiles.size >= 2) {
            item {
                SectionHeader(title = "Frequently Accessed")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    frequentFiles.take(6).forEach { freq ->
                        val cat = runCatching { FileCategory.valueOf(freq.category) }.getOrDefault(FileCategory.OTHER)
                        val accent = Formatters.accentColorFor(cat)
                        Surface(
                            modifier = Modifier
                                .width(152.dp)
                                .clickable { onOpenRecent(freq) },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(accent.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Formatters.iconForCategory(cat), null, tint = accent, modifier = Modifier.size(18.dp))
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(freq.fileName, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "Opened ${freq.accessCount}×",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))
            }
        }

        // Last Opened / Recent Documents
        item {
            SectionHeader(
                title = "Last opened",
                actionLabel = if (recents.isEmpty()) "Create New" else "${recents.size} Items",
                onAction = if (recents.isEmpty()) onOpenCreate else ({ onOpenCategory(FileCategory.RECENT, false) })
            )
            HorizontalDivider(thickness = 0.6.dp, color = MaterialTheme.colorScheme.outlineVariant)
        }

        if (recents.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Outlined.History,
                    title = "No recently opened files",
                    body = "Open any discovered file from your phone or create a new Word, Excel, PowerPoint, or PDF document.",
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

    // Storage Analysis Bottom Sheet (matching demo.jpg screen 3!)
    if (showStorageAnalysis) {
        ModalBottomSheet(
            onDismissRequest = { showStorageAnalysis = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp)
            ) {
                Text(
                    "Storage Analysis",
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                )
                Spacer(modifier = Modifier.height(14.dp))
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Available", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                Formatters.formatBytes(storageStats.deviceAvailableBytes),
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                "Used ${Formatters.formatBytes(storageStats.deviceUsedBytes)} of ${Formatters.formatBytes(storageStats.deviceTotalBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StorageDonutChart(usedPercent = usedPercent, size = 96.dp, strokeWidth = 11.dp)
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                val analysisRows = listOf(
                    FileCategory.IMAGES,
                    FileCategory.VIDEOS,
                    FileCategory.DOCUMENTS,
                    FileCategory.WORD,
                    FileCategory.SPREADSHEETS,
                    FileCategory.PRESENTATIONS,
                    FileCategory.PDFS,
                    FileCategory.AUDIO,
                    FileCategory.ARCHIVES,
                    FileCategory.APPS
                )
                analysisRows.forEach { cat ->
                    val bytes = storageStats.categoryBytes[cat] ?: 0L
                    val count = storageStats.categoryCounts[cat] ?: 0
                    val accent = Formatters.accentColorFor(cat)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showStorageAnalysis = false
                                onOpenCategory(cat, false)
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(11.dp))
                                .background(accent.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Formatters.iconForCategory(cat), null, tint = accent, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(cat.label, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                            Text("$count file${if (count == 1) "" else "s"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            Formatters.formatBytes(bytes),
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StorageLegendRow(color: Color, label: String, value: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.width(6.dp))
        Text(value, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold), color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun CategoryDashCard(
    category: FileCategory,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = Formatters.accentColorFor(category)
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Formatters.iconForCategory(category),
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(23.dp)
                )
            }
            Spacer(modifier = Modifier.width(11.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ToolShortcutCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .width(140.dp)
            .clickable(onClick = onClick)
            .testTag("tool_${title.lowercase().replace(" ", "_")}"),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(13.dp)) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        Brush.linearGradient(listOf(accent.copy(alpha = 0.28f), accent.copy(alpha = 0.12f)))
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accent,
                    modifier = Modifier.size(19.dp)
                )
            }
            Spacer(modifier = Modifier.height(9.dp))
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
