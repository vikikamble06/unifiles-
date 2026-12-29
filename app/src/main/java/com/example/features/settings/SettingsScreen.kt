package com.example.features.settings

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudQueue
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PrivacyTip
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.common.Formatters
import com.example.core.common.StorageStats
import com.example.core.common.UniFilesLogo
import com.example.core.common.UniFilesMainViewModel
import com.example.core.common.ViewMode
import com.example.core.database.LinkedFolderEntity
import com.example.core.storage.UserPreferences
import com.example.ui.theme.ThemeMode

@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    storageStats: StorageStats,
    linkedFolders: List<LinkedFolderEntity>,
    viewModel: UniFilesMainViewModel,
    onOpenVault: () -> Unit,
    onOpenCloud: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showAbout by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Settings", style = MaterialTheme.typography.headlineLarge)
            Text("Preferences saved locally with DataStore.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        // Appearance
        item {
            SettingsCard("Appearance", Icons.Outlined.Palette) {
                Text("Theme", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = preferences.themeMode == mode,
                            onClick = { viewModel.setTheme(mode) },
                            label = { Text(mode.name.lowercase().replaceFirstChar(Char::uppercase)) },
                            modifier = Modifier.testTag("theme_${mode.name.lowercase()}")
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text("Default Explorer Layout", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ViewMode.entries.forEach { vm ->
                        FilterChip(
                            selected = preferences.defaultViewMode == vm,
                            onClick = { viewModel.setViewMode(vm) },
                            label = { Text(vm.name.lowercase().replaceFirstChar(Char::uppercase)) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.DarkMode, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Dark PDF reading mode by default", style = MaterialTheme.typography.bodyMedium)
                    }
                    Switch(
                        checked = preferences.darkPdfReadingMode,
                        onCheckedChange = { viewModel.setDarkPdfReading(it) }
                    )
                }
            }
        }

        // Default Save Folder
        item {
            SettingsCard("Files & Storage", Icons.Outlined.Storage) {
                Text("Default Save Folder", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Documents", "Downloads", "PDFs").forEach { folder ->
                        FilterChip(
                            selected = preferences.defaultSaveFolder == folder,
                            onClick = { viewModel.setDefaultSaveFolder(folder) },
                            label = { Text(folder) }
                        )
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                val ctx = androidx.compose.ui.platform.LocalContext.current
                val hasAccess = com.example.core.storage.StoragePermissionHandler.isStoragePermissionGranted(ctx)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val intent = com.example.core.storage.StoragePermissionHandler.requestAllFilesAccessIntent(ctx)
                            runCatching { ctx.startActivity(intent) }
                        }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (hasAccess) "All Files Access: Granted" else "All Files Access: Not Granted",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (hasAccess) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                        Text(
                            "Tap to manage Android storage permission",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text("Manage →", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                Text(
                    "Device Free: ${Formatters.formatBytes(storageStats.deviceAvailableBytes)} • Indexed: ${storageStats.totalFileCount} files • Trash: ${Formatters.formatBytes(storageStats.trashBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Linked SAF Folders
        if (linkedFolders.isNotEmpty()) {
            item {
                SettingsCard("Linked Device Folders (SAF)", Icons.Outlined.FolderOpen) {
                    linkedFolders.forEach { folder ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(folder.displayName, style = MaterialTheme.typography.bodyMedium)
                            IconButton(onClick = { viewModel.unlinkSafFolder(folder.treeUri) }) {
                                Icon(Icons.Outlined.DeleteOutline, "Unlink folder", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }

        // Security & AI Privacy
        item {
            SettingsCard("Security & AI Privacy", Icons.Outlined.Lock) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Always ask before sending to AI", style = MaterialTheme.typography.bodyMedium)
                        Text("Recommended for sensitive documents", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = preferences.askAiConsentEveryTime,
                        onCheckedChange = { viewModel.setAiConsentPolicy(it, preferences.aiConsentGrantedOnce) }
                    )
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                Text("Vault Auto-Lock Timer", style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(30 to "30s", 120 to "2m", 300 to "5m").forEach { (sec, label) ->
                        FilterChip(
                            selected = preferences.vaultAutoLockSeconds == sec,
                            onClick = { viewModel.setVaultAutoLock(sec) },
                            label = { Text(label) }
                        )
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                Text(
                    "Open Secure Vault →",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onOpenVault).padding(vertical = 4.dp)
                )
            }
        }

        // Cloud & Integrations
        item {
            SettingsCard("Cloud Accounts", Icons.Outlined.CloudQueue) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenCloud).padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Drive, OneDrive, Dropbox & Firebase", style = MaterialTheme.typography.bodyMedium)
                        Text("Optional • Local-first mode active", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("View →", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // About & Policies
        item {
            SettingsCard("About UniFiles", Icons.Outlined.Info) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    UniFilesLogo(size = 38.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text("UniFiles v1.0", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        Text("One App. Every File.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Privacy & Security",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { showPrivacy = true }
                    )
                    Text(
                        "SDK & Licenses",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { showAbout = true }
                    )
                }
            }
        }
    }

    if (showPrivacy) {
        AlertDialog(
            onDismissRequest = { showPrivacy = false },
            title = { Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Outlined.PrivacyTip, null); Spacer(Modifier.width(8.dp)); Text("Privacy Policy Summary") } },
            text = {
                Text(
                    "• Local storage operations run entirely offline on your device.\n" +
                        "• Vault files are encrypted with Android Keystore AES-256-GCM; PINs use salted PBKDF2-HMAC-SHA256.\n" +
                        "• AI Document Assistant sends content to Google Gemini via Firebase AI Logic only when you explicitly confirm.\n" +
                        "• ZIP extraction enforces canonical path checks against path traversal.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = { Button(onClick = { showPrivacy = false }) { Text("Close") } }
        )
    }

    if (showAbout) {
        AlertDialog(
            onDismissRequest = { showAbout = false },
            title = { Text("Architecture & SDK Boundaries") },
            text = {
                Text(
                    "• Office Suite: Spec-compliant native OOXML (.docx, .xlsx, .pptx) ZIP/XML reader & writer with recursive-descent formula engine. Complex legacy binary (.doc/.xls/.ppt) or embedded OLE files can be opened via external Office apps or an optional ONLYOFFICE/Collabora SDK.\n" +
                        "• PDF Toolkit: Native Android PdfRenderer & PdfDocument engine.\n" +
                        "• AI Assistant: Firebase AI Logic (App Check attested).\n" +
                        "• Fonts: Inter & JetBrains Mono bundled locally.",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = { Button(onClick = { showAbout = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
            }
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}
