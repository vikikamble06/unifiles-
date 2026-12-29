package com.example.features.search

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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

@Composable
fun SearchScreen(
    results: List<Pair<FileItem, String?>>,
    onQueryChange: (String, FileCategory) -> Unit,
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
                placeholder = { Text("Search filename, extension, or text…") },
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
                FileCategory.ARCHIVES
            ).forEach { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat.label) }
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)

        if (results.isEmpty()) {
            EmptyStatePanel(
                icon = Icons.Outlined.Search,
                title = if (query.isBlank()) "No indexed files yet" else "No matches found",
                body = if (query.isBlank()) {
                    "Create or import files to search by name, extension, category, or document text."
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
