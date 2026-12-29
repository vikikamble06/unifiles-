package com.example.features.editors

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatAlignLeft
import androidx.compose.material.icons.automirrored.outlined.FormatAlignRight
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.FormatAlignCenter
import androidx.compose.material.icons.outlined.FormatAlignJustify
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatColorText
import androidx.compose.material.icons.outlined.FormatIndentIncrease
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatStrikethrough
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.Highlight
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.InsertPageBreak
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.common.BlockAlignment
import com.example.core.common.FileItem
import com.example.core.common.Formatters
import com.example.core.common.PaperSize
import com.example.core.common.WordBlock
import com.example.core.common.WordBlockType
import com.example.core.common.WordDocumentModel
import com.example.core.storage.OfficeEngine
import com.example.data.repository.UniFilesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun WordEditorScreen(
    item: FileItem,
    repository: UniFilesRepository,
    onBack: () -> Unit,
    onAskAi: (String) -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var doc by remember(item.uriString) {
        mutableStateOf(
            WordDocumentModel(
                title = item.name.substringBeforeLast('.'),
                blocks = listOf(WordBlock(id = UUID.randomUUID().toString(), text = ""))
            )
        )
    }
    val undoStack = remember { mutableStateListOf<WordDocumentModel>() }
    val redoStack = remember { mutableStateListOf<WordDocumentModel>() }
    var activeBlockId by remember { mutableStateOf<String?>(null) }
    var isDirty by remember { mutableStateOf(false) }
    var zoomLevel by remember { mutableFloatStateOf(1.0f) }
    var showOverflow by remember { mutableStateOf(false) }
    var showLayoutDialog by remember { mutableStateOf(false) }
    var showFindDialog by remember { mutableStateOf(false) }
    var showColorDialog by remember { mutableStateOf(false) }
    var showTableMenu by remember { mutableStateOf(false) }

    fun mutateDoc(newDoc: WordDocumentModel) {
        if (undoStack.size > 30) undoStack.removeAt(0)
        undoStack.add(doc)
        redoStack.clear()
        doc = newDoc
        isDirty = true
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }
                if (bytes != null) {
                    val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                    val ar = if (opts.outHeight > 0) (opts.outWidth.toFloat() / opts.outHeight.toFloat()).coerceIn(0.4f, 3.5f) else 1.5f
                    val imgBlock = WordBlock(
                        id = UUID.randomUUID().toString(),
                        type = WordBlockType.IMAGE,
                        imageBytes = bytes,
                        imageWidthFraction = 0.85f,
                        imageAspectRatio = ar
                    )
                    mutateDoc(doc.copy(blocks = doc.blocks + imgBlock))
                    activeBlockId = imgBlock.id
                    onToast("Image inserted")
                }
            }
        }
    }

    LaunchedEffect(item.uriString) {
        val loaded = withContext(Dispatchers.IO) {
            val bytes = repository.workspace.readBytes(item.uriString).getOrNull() ?: return@withContext null
            if (item.extension.equals("docx", true) || item.extension.equals("docm", true)) {
                OfficeEngine.loadDocx(bytes, item.name.substringBeforeLast('.')).getOrNull()
            } else {
                val txt = String(bytes, Charsets.UTF_8)
                WordDocumentModel(
                    title = item.name.substringBeforeLast('.'),
                    blocks = txt.lines().map { line ->
                        WordBlock(id = UUID.randomUUID().toString(), text = line)
                    }.ifEmpty { listOf(WordBlock(id = UUID.randomUUID().toString(), text = "")) }
                )
            }
        }
        if (loaded != null) {
            doc = loaded
            activeBlockId = loaded.blocks.firstOrNull()?.id
        }
    }

    val activeBlock = doc.blocks.firstOrNull { it.id == activeBlockId } ?: doc.blocks.firstOrNull()

    fun updateActive(transform: (WordBlock) -> WordBlock) {
        val targetId = activeBlock?.id ?: return
        mutateDoc(doc.copy(blocks = doc.blocks.map { if (it.id == targetId) transform(it).copy(runs = emptyList()) else it }))
    }

    fun saveDocument() {
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val local = repository.workspace.resolveLocalFile(item.uriString)
                    ?: repository.workspace.createUniqueFile("Documents", "${doc.title}.docx")
                if (local.extension.equals("docx", true) || local.extension.equals("docm", true)) {
                    OfficeEngine.saveDocx(doc, local)
                } else {
                    runCatching {
                        val plain = doc.blocks.joinToString("\n") { b ->
                            if (b.type == WordBlockType.TABLE) b.tableRows.joinToString("\n") { it.joinToString(" | ") } else b.text
                        }
                        local.writeText(plain, Charsets.UTF_8)
                        local
                    }
                }
            }
            res.onSuccess { saved ->
                isDirty = false
                repository.logActivity(item.uriString, saved.name, "Edited")
                onToast("Saved ${saved.name}")
            }.onFailure {
                onToast(it.message ?: "Failed to save document.")
            }
        }
    }

    fun exportPdf() {
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val out = repository.workspace.createUniqueFile("PDFs", "${doc.title}.pdf")
                OfficeEngine.exportWordToPdf(doc, out)
            }
            res.onSuccess { onToast("Exported PDF: ${it.name}") }
                .onFailure { onToast(it.message ?: "PDF export failed.") }
        }
    }

    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Header Bar
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.name,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${doc.paperSize.name} • ${doc.wordCount}w • ${if (isDirty) "Unsaved" else "Saved"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isDirty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    enabled = undoStack.isNotEmpty(),
                    onClick = {
                        if (undoStack.isNotEmpty()) {
                            redoStack.add(doc)
                            doc = undoStack.removeAt(undoStack.lastIndex)
                        }
                    }
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "Undo")
                }
                IconButton(
                    enabled = redoStack.isNotEmpty(),
                    onClick = {
                        if (redoStack.isNotEmpty()) {
                            undoStack.add(doc)
                            doc = redoStack.removeAt(redoStack.lastIndex)
                        }
                    }
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "Redo")
                }
                IconButton(onClick = ::saveDocument, modifier = Modifier.testTag("word_save_btn")) {
                    Icon(Icons.Outlined.Save, contentDescription = "Save", tint = MaterialTheme.colorScheme.primary)
                }
                Box {
                    IconButton(onClick = { showOverflow = true }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "More")
                    }
                    DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                        DropdownMenuItem(
                            text = { Text("Page Layout (${doc.paperSize.name})") },
                            leadingIcon = { Icon(Icons.Outlined.Settings, null) },
                            onClick = { showOverflow = false; showLayoutDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Find & Replace") },
                            leadingIcon = { Icon(Icons.Outlined.FindReplace, null) },
                            onClick = { showOverflow = false; showFindDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Export as PDF") },
                            leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, null) },
                            onClick = { showOverflow = false; exportPdf() }
                        )
                        DropdownMenuItem(
                            text = { Text("Ask AI Assistant") },
                            leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null) },
                            onClick = {
                                showOverflow = false
                                val plain = doc.blocks.joinToString("\n") { b ->
                                    if (b.type == WordBlockType.TABLE) b.tableRows.joinToString("\n") { it.joinToString(" | ") } else b.text
                                }
                                onAskAi(plain)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share Document") },
                            leadingIcon = { Icon(Icons.Outlined.Share, null) },
                            onClick = { showOverflow = false; Formatters.shareFile(context, item.uriString, item.mimeType) }
                        )
                    }
                }
            }
        }
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)

        // Rich Word Formatting & Insert Toolbar
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                FilterChip(
                    selected = activeBlock?.type == WordBlockType.HEADING_1,
                    onClick = { updateActive { it.copy(type = WordBlockType.HEADING_1, fontSizeSp = 20, bold = true) } },
                    label = { Text("H1", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = activeBlock?.type == WordBlockType.HEADING_2,
                    onClick = { updateActive { it.copy(type = WordBlockType.HEADING_2, fontSizeSp = 16, bold = true) } },
                    label = { Text("H2", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = activeBlock?.type == WordBlockType.PARAGRAPH,
                    onClick = { updateActive { it.copy(type = WordBlockType.PARAGRAPH, fontSizeSp = 12) } },
                    label = { Text("Body", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = false,
                    onClick = {
                        val next = when (activeBlock?.fontFamily) {
                            "Serif" -> "Mono"
                            "Mono" -> "Sans"
                            else -> "Serif"
                        }
                        updateActive { it.copy(fontFamily = next) }
                    },
                    label = { Text(activeBlock?.fontFamily ?: "Sans", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = false,
                    onClick = { updateActive { it.copy(fontSizeSp = (it.fontSizeSp - 2).coerceAtLeast(8)) } },
                    label = { Text("A-", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = false,
                    onClick = { updateActive { it.copy(fontSizeSp = (it.fontSizeSp + 2).coerceAtMost(32)) } },
                    label = { Text("A+", fontSize = 11.sp) }
                )
                IconButton(onClick = { updateActive { it.copy(bold = !it.bold) } }) {
                    Icon(Icons.Outlined.FormatBold, "Bold", tint = if (activeBlock?.bold == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = { updateActive { it.copy(italic = !it.italic) } }) {
                    Icon(Icons.Outlined.FormatItalic, "Italic", tint = if (activeBlock?.italic == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = { updateActive { it.copy(underline = !it.underline) } }) {
                    Icon(Icons.Outlined.FormatUnderlined, "Underline", tint = if (activeBlock?.underline == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = { updateActive { it.copy(strikethrough = !it.strikethrough) } }) {
                    Icon(Icons.Outlined.FormatStrikethrough, "Strike", tint = if (activeBlock?.strikethrough == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = { showColorDialog = true }) {
                    Icon(Icons.Outlined.FormatColorText, "Font color")
                }
                IconButton(onClick = {
                    updateActive { it.copy(highlightHex = if (it.highlightHex == null) "#FEF08A" else null) }
                }) {
                    Icon(Icons.Outlined.Highlight, "Highlight", tint = if (activeBlock?.highlightHex != null) Color(0xFFEAB308) else MaterialTheme.colorScheme.onSurface)
                }
                FilterChip(
                    selected = activeBlock?.superscript == true,
                    onClick = { updateActive { it.copy(superscript = !it.superscript, subscript = false) } },
                    label = { Text("x²", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = activeBlock?.subscript == true,
                    onClick = { updateActive { it.copy(subscript = !it.subscript, superscript = false) } },
                    label = { Text("x₂", fontSize = 11.sp) }
                )
                FilterChip(
                    selected = false,
                    onClick = {
                        updateActive { b ->
                            val nextText = if (b.text == b.text.uppercase()) b.text.lowercase()
                            else if (b.text == b.text.lowercase()) b.text.replaceFirstChar { it.uppercase() }
                            else b.text.uppercase()
                            b.copy(text = nextText)
                        }
                    },
                    label = { Text("Aa", fontSize = 11.sp) }
                )
                IconButton(onClick = { updateActive { it.copy(alignment = BlockAlignment.LEFT) } }) {
                    Icon(Icons.AutoMirrored.Outlined.FormatAlignLeft, "Left")
                }
                IconButton(onClick = { updateActive { it.copy(alignment = BlockAlignment.CENTER) } }) {
                    Icon(Icons.Outlined.FormatAlignCenter, "Center")
                }
                IconButton(onClick = { updateActive { it.copy(alignment = BlockAlignment.RIGHT) } }) {
                    Icon(Icons.AutoMirrored.Outlined.FormatAlignRight, "Right")
                }
                IconButton(onClick = { updateActive { it.copy(alignment = BlockAlignment.JUSTIFY) } }) {
                    Icon(Icons.Outlined.FormatAlignJustify, "Justify")
                }
                IconButton(onClick = { updateActive { it.copy(indentLeftDp = if (it.indentLeftDp >= 24f) 0f else it.indentLeftDp + 12f) } }) {
                    Icon(Icons.Outlined.FormatIndentIncrease, "Indent")
                }
                IconButton(onClick = { updateActive { it.copy(type = WordBlockType.BULLET) } }) {
                    Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, "Bullet")
                }
                IconButton(onClick = { updateActive { it.copy(type = WordBlockType.NUMBERED) } }) {
                    Icon(Icons.Outlined.FormatListNumbered, "Numbered")
                }
                IconButton(onClick = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                    Icon(Icons.Outlined.Image, "Insert Image")
                }
                Box {
                    IconButton(onClick = {
                        if (activeBlock?.type == WordBlockType.TABLE) showTableMenu = true
                        else {
                            val tbl = WordBlock(
                                id = UUID.randomUUID().toString(),
                                type = WordBlockType.TABLE,
                                tableRows = listOf(
                                    listOf("Column 1", "Column 2", "Column 3"),
                                    listOf("Data A", "Data B", "Data C")
                                )
                            )
                            mutateDoc(doc.copy(blocks = doc.blocks + tbl))
                            activeBlockId = tbl.id
                        }
                    }) {
                        Icon(Icons.Outlined.TableChart, "Table")
                    }
                    DropdownMenu(expanded = showTableMenu, onDismissRequest = { showTableMenu = false }) {
                        DropdownMenuItem(text = { Text("Add Row") }, onClick = {
                            showTableMenu = false
                            activeBlock?.let { b ->
                                val cols = b.tableRows.firstOrNull()?.size ?: 3
                                updateActive { it.copy(tableRows = it.tableRows + listOf(List(cols) { "" })) }
                            }
                        })
                        DropdownMenuItem(text = { Text("Add Column") }, onClick = {
                            showTableMenu = false
                            updateActive { b -> b.copy(tableRows = b.tableRows.map { it + "" }) }
                        })
                        DropdownMenuItem(text = { Text("Remove Last Row") }, onClick = {
                            showTableMenu = false
                            updateActive { b -> if (b.tableRows.size > 1) b.copy(tableRows = b.tableRows.dropLast(1)) else b }
                        })
                        DropdownMenuItem(text = { Text("Remove Last Column") }, onClick = {
                            showTableMenu = false
                            updateActive { b -> b.copy(tableRows = b.tableRows.map { if (it.size > 1) it.dropLast(1) else it }) }
                        })
                    }
                }
                IconButton(onClick = {
                    val pb = WordBlock(id = UUID.randomUUID().toString(), type = WordBlockType.PAGE_BREAK)
                    mutateDoc(doc.copy(blocks = doc.blocks + pb + WordBlock(id = UUID.randomUUID().toString(), text = "")))
                }) {
                    Icon(Icons.Outlined.InsertPageBreak, "Page break")
                }
                IconButton(onClick = {
                    val dateStr = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date())
                    updateActive { it.copy(text = (it.text + if (it.text.isEmpty()) "" else " ") + dateStr) }
                }) {
                    Icon(Icons.Outlined.CalendarToday, "Insert Date")
                }
                IconButton(onClick = {
                    val newBlock = WordBlock(id = UUID.randomUUID().toString(), text = "")
                    mutateDoc(doc.copy(blocks = doc.blocks + newBlock))
                    activeBlockId = newBlock.id
                }) {
                    Icon(Icons.Outlined.Add, "New paragraph")
                }
                IconButton(onClick = { zoomLevel = (zoomLevel - 0.1f).coerceAtLeast(0.7f) }) {
                    Icon(Icons.Outlined.ZoomOut, "Zoom out")
                }
                IconButton(onClick = { zoomLevel = (zoomLevel + 0.1f).coerceAtMost(1.35f) }) {
                    Icon(Icons.Outlined.ZoomIn, "Zoom in")
                }
            }
        }
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)

        // Paginated A4 Canvas
        A4PaperCanvas(
            doc = doc,
            activeBlockId = activeBlockId,
            zoomLevel = zoomLevel,
            onSelectBlock = { activeBlockId = it },
            onUpdateBlockText = { id, text ->
                activeBlockId = id
                doc = doc.copy(blocks = doc.blocks.map { if (it.id == id) it.copy(text = text, runs = emptyList()) else it })
                isDirty = true
            },
            onUpdateTableCells = { id, rows ->
                activeBlockId = id
                doc = doc.copy(blocks = doc.blocks.map { if (it.id == id) it.copy(tableRows = rows) else it })
                isDirty = true
            },
            onRemoveBlock = { id ->
                if (doc.blocks.size > 1) {
                    mutateDoc(doc.copy(blocks = doc.blocks.filterNot { it.id == id }))
                }
            },
            modifier = Modifier.weight(1f)
        )

        // Status footer bar
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${doc.paperSize.label} • ${if (doc.isLandscape) "Landscape" else "Portrait"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "${doc.wordCount} words • ${doc.charCount} chars • ${(zoomLevel * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showColorDialog) {
        val swatches = listOf("#111827", "#1D4ED8", "#DC2626", "#15803D", "#7C3AED", "#D97706", "#475569", "#0EA5E9")
        AlertDialog(
            onDismissRequest = { showColorDialog = false },
            title = { Text("Font Color") },
            text = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    swatches.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Formatters.parseColorSafe(hex))
                                .border(1.dp, Color.Gray, CircleShape)
                                .clickable {
                                    updateActive { it.copy(colorHex = hex) }
                                    showColorDialog = false
                                }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showColorDialog = false }) { Text("Cancel") } }
        )
    }

    if (showFindDialog) {
        var findTxt by remember { mutableStateOf("") }
        var replaceTxt by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showFindDialog = false },
            title = { Text("Find & Replace") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = findTxt, onValueChange = { findTxt = it }, label = { Text("Find") }, singleLine = true)
                    OutlinedTextField(value = replaceTxt, onValueChange = { replaceTxt = it }, label = { Text("Replace with") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(enabled = findTxt.isNotEmpty(), onClick = {
                    var count = 0
                    val updated = doc.blocks.map { b ->
                        if (b.text.contains(findTxt, ignoreCase = true)) {
                            count++
                            b.copy(text = b.text.replace(findTxt, replaceTxt, ignoreCase = true), runs = emptyList())
                        } else b
                    }
                    if (count > 0) mutateDoc(doc.copy(blocks = updated))
                    onToast("Replaced in $count paragraph(s)")
                    showFindDialog = false
                }) { Text("Replace All") }
            },
            dismissButton = { TextButton(onClick = { showFindDialog = false }) { Text("Close") } }
        )
    }

    if (showLayoutDialog) {
        var hdr by remember { mutableStateOf(doc.headerText) }
        var ftr by remember { mutableStateOf(doc.footerText) }
        var wm by remember { mutableStateOf(doc.watermarkText) }
        var land by remember { mutableStateOf(doc.isLandscape) }
        var size by remember { mutableStateOf(doc.paperSize) }
        var pageNums by remember { mutableStateOf(doc.showPageNumbers) }
        AlertDialog(
            onDismissRequest = { showLayoutDialog = false },
            title = { Text("Page Layout") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Paper Size", style = MaterialTheme.typography.labelLarge)
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PaperSize.entries.forEach { ps ->
                            FilterChip(selected = size == ps, onClick = { size = ps }, label = { Text(ps.name) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Landscape Orientation")
                        Switch(checked = land, onCheckedChange = { land = it })
                    }
                    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text("Show Page Numbers")
                        Switch(checked = pageNums, onCheckedChange = { pageNums = it })
                    }
                    OutlinedTextField(value = hdr, onValueChange = { hdr = it }, label = { Text("Header Text") }, singleLine = true)
                    OutlinedTextField(value = ftr, onValueChange = { ftr = it }, label = { Text("Footer Text") }, singleLine = true)
                    OutlinedTextField(value = wm, onValueChange = { wm = it }, label = { Text("Watermark (optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    mutateDoc(doc.copy(paperSize = size, isLandscape = land, showPageNumbers = pageNums, headerText = hdr, footerText = ftr, watermarkText = wm))
                    showLayoutDialog = false
                }) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { showLayoutDialog = false }) { Text("Cancel") } }
        )
    }
}
