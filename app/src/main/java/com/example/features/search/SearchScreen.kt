package com.example.features.search

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.common.EmptyStatePanel
import com.example.core.common.FileCategory
import com.example.core.common.FileItem
import com.example.core.common.FileListRow
import com.example.core.common.Formatters
import com.example.core.database.SearchHistoryEntity

@Composable
fun SearchScreen(
    results: List<Pair<FileItem, String?>>,
    searchHistory: List<SearchHistoryEntity> = emptyList(),
    onQueryChange: (String, FileCategory) -> Unit,
    onDeleteHistory: (String) -> Unit = {},
    onClearHistory: () -> Unit = {},
    onOpenFile: (FileItem) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(FileCategory.ALL) }

    LaunchedEffect(query, selectedCategory) {
        onQueryChange(query, selectedCategory)
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search filename, type, or content…") },
                singleLine = true,
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                        }
                    }
                },
                modifier = Modifier.weight(1f).padding(end = 8.dp).testTag("universal_search_input")
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                FileCategory.ALL,
                FileCategory.WORD,
                FileCategory.SPREADSHEETS,
                FileCategory.PRESENTATIONS,
                FileCategory.PDFS,
                FileCategory.DOCUMENTS,
                FileCategory.IMAGES,
                FileCategory.VIDEOS,
                FileCategory.AUDIO,
                FileCategory.DOWNLOADS,
                FileCategory.ARCHIVES,
                FileCategory.APPS
            ).forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat.label) }
                )
            }
        }

        // Quick Search Suggestions & Recent History when query is blank
        if (query.isBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("pdf", "docx", "xlsx", "pptx", "apk", "zip", "jpg").forEach { ext ->
                    FilterChip(
                        selected = false,
                        onClick = { query = ext },
                        label = { Text(".$ext") }
                    )
                }
            }
            if (searchHistory.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Recent searches", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = onClearHistory) { Text("Clear") }
                }
                searchHistory.take(5).forEach { hist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { query = hist.query }
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Outlined.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(hist.query, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onDeleteHistory(hist.query) }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Outlined.Close, "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)

        if (results.isEmpty()) {
            EmptyStatePanel(
                icon = Icons.Outlined.Search,
                title = if (query.isBlank()) "No files discovered yet" else "No matches found",
                body = if (query.isBlank()) {
                    "Grant storage access or create/import documents to search across your entire device."
                } else {
                    "Try a different keyword or clear the category filter."
                }
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(results, key = { it.first.uriString }) { (item, snippet) ->
                    val subtitle = if (!snippet.isNullOrBlank()) {
                        "\"$snippet\""
                    } else {
                        "${item.pathDisplay} • ${Formatters.formatBytes(item.sizeBytes)} • ${Formatters.formatDate(item.modifiedAt)}"
                    }
                    FileListRow(
                        item = item,
                        subtitleOverride = subtitle,
                        onClick = { onOpenFile(item) }
                    )
                }
            }
        }
    }
}
