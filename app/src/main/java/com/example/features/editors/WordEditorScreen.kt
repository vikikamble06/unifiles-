package com.example.features.editors

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatAlignLeft
import androidx.compose.material.icons.automirrored.outlined.FormatAlignRight
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FormatAlignCenter
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatStrikethrough
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.Highlight
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.common.BlockAlignment
import com.example.core.common.FileItem
import com.example.core.common.Formatters
import com.example.core.common.WordBlock
import com.example.core.common.WordBlockType
import com.example.core.common.WordDocumentModel
import com.example.core.storage.OfficeEngine
import com.example.data.repository.UniFilesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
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
    var activeBlockId by remember { mutableStateOf<String?>(null) }
    var isDirty by remember { mutableStateOf(false) }

    LaunchedEffect(item.uriString) {
        val loaded = withContext(Dispatchers.IO) {
            val bytes = repository.workspace.readBytes(item.uriString).getOrNull() ?: return@withContext null
            if (item.extension.equals("docx", true)) {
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
        doc = doc.copy(blocks = doc.blocks.map { if (it.id == targetId) transform(it) else it })
        isDirty = true
    }

    fun saveDocument() {
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val local = repository.workspace.resolveLocalFile(item.uriString)
                    ?: repository.workspace.createUniqueFile("Documents", "${doc.title}.docx")
                if (local.extension.equals("docx", true)) {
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
        // Editor Header
        Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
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
                        text = if (isDirty) "Unsaved changes • ${item.extension.uppercase()}" else "OOXML ${item.extension.uppercase()} • Saved",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isDirty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = {
                    val plain = doc.blocks.joinToString("\n") { b ->
                        if (b.type == WordBlockType.TABLE) b.tableRows.joinToString("\n") { it.joinToString(" | ") } else b.text
                    }
                    onAskAi(plain)
                }, modifier = Modifier.testTag("word_ai_btn")) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = "Ask AI", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = ::exportPdf) {
                    Icon(Icons.Outlined.PictureAsPdf, contentDescription = "Export PDF")
                }
                IconButton(onClick = {
                    Formatters.shareFile(context, item.uriString, item.mimeType)
                }) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share")
                }
                IconButton(onClick = ::saveDocument, modifier = Modifier.testTag("word_save_btn")) {
                    Icon(Icons.Outlined.Save, contentDescription = "Save", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)

        // Rich Formatting Toolbar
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
                    onClick = { updateActive { it.copy(type = WordBlockType.HEADING_1, fontSizeSp = 22, bold = true) } },
                    label = { Text("H1") }
                )
                FilterChip(
                    selected = activeBlock?.type == WordBlockType.HEADING_2,
                    onClick = { updateActive { it.copy(type = WordBlockType.HEADING_2, fontSizeSp = 18, bold = true) } },
                    label = { Text("H2") }
                )
                FilterChip(
                    selected = activeBlock?.type == WordBlockType.PARAGRAPH,
                    onClick = { updateActive { it.copy(type = WordBlockType.PARAGRAPH, fontSizeSp = 14) } },
                    label = { Text("Body") }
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
                    Icon(Icons.Outlined.FormatStrikethrough, "Strikethrough", tint = if (activeBlock?.strikethrough == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = {
                    updateActive { it.copy(highlightHex = if (it.highlightHex == null) "#FEF08A" else null) }
                }) {
                    Icon(Icons.Outlined.Highlight, "Highlight", tint = if (activeBlock?.highlightHex != null) Color(0xFFCA8A04) else MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = { updateActive { it.copy(alignment = BlockAlignment.LEFT) } }) {
                    Icon(Icons.AutoMirrored.Outlined.FormatAlignLeft, "Align left")
                }
                IconButton(onClick = { updateActive { it.copy(alignment = BlockAlignment.CENTER) } }) {
                    Icon(Icons.Outlined.FormatAlignCenter, "Align center")
                }
                IconButton(onClick = { updateActive { it.copy(alignment = BlockAlignment.RIGHT) } }) {
                    Icon(Icons.AutoMirrored.Outlined.FormatAlignRight, "Align right")
                }
                IconButton(onClick = { updateActive { it.copy(type = WordBlockType.BULLET) } }) {
                    Icon(Icons.AutoMirrored.Outlined.FormatListBulleted, "Bullet list")
                }
                IconButton(onClick = { updateActive { it.copy(type = WordBlockType.NUMBERED) } }) {
                    Icon(Icons.Outlined.FormatListNumbered, "Numbered list")
                }
                IconButton(onClick = {
                    val newTable = WordBlock(
                        id = UUID.randomUUID().toString(),
                        type = WordBlockType.TABLE,
                        tableRows = listOf(
                            listOf("Column 1", "Column 2", "Column 3"),
                            listOf("Value A", "Value B", "Value C")
                        )
                    )
                    doc = doc.copy(blocks = doc.blocks + newTable)
                    activeBlockId = newTable.id
                    isDirty = true
                }) {
                    Icon(Icons.Outlined.TableChart, "Insert table")
                }
                IconButton(onClick = {
                    val newBlock = WordBlock(id = UUID.randomUUID().toString(), text = "")
                    doc = doc.copy(blocks = doc.blocks + newBlock)
                    activeBlockId = newBlock.id
                    isDirty = true
                }) {
                    Icon(Icons.Outlined.Add, "Add paragraph")
                }
            }
        }
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)

        // Document Paper Canvas
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        doc.blocks.forEachIndexed { idx, block ->
                            val isActive = block.id == activeBlock?.id
                            if (block.type == WordBlockType.TABLE) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .border(
                                            1.dp,
                                            if (isActive) Color(0xFF2563EB) else Color(0xFFCBD5E1),
                                            RoundedCornerShape(4.dp)
                                        )
                                        .clickable { activeBlockId = block.id }
                                ) {
                                    block.tableRows.forEachIndexed { rIdx, row ->
                                        Row(modifier = Modifier.fillMaxWidth()) {
                                            row.forEachIndexed { cIdx, cellText ->
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .background(if (rIdx == 0) Color(0xFFF1F5F9) else Color.White)
                                                        .border(0.5.dp, Color(0xFFCBD5E1))
                                                        .padding(6.dp)
                                                ) {
                                                    BasicTextField(
                                                        value = cellText,
                                                        onValueChange = { updated ->
                                                            val newRows = block.tableRows.mapIndexed { ri, rv ->
                                                                if (ri != rIdx) rv else rv.mapIndexed { ci, cv ->
                                                                    if (ci == cIdx) updated else cv
                                                                }
                                                            }
                                                            doc = doc.copy(blocks = doc.blocks.map {
                                                                if (it.id == block.id) it.copy(tableRows = newRows) else it
                                                            })
                                                            isDirty = true
                                                        },
                                                        textStyle = TextStyle(
                                                            color = Color(0xFF111827),
                                                            fontSize = 12.sp,
                                                            fontWeight = if (rIdx == 0) FontWeight.Bold else FontWeight.Normal
                                                        ),
                                                        modifier = Modifier.fillMaxWidth()
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth().background(Color(0xFFF8FAFC)).padding(horizontal = 6.dp),
                                        horizontalArrangement = Arrangement.End
                                    ) {
                                        Text(
                                            "+ Row",
                                            color = Color(0xFF2563EB),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clickable {
                                                    val cols = block.tableRows.firstOrNull()?.size ?: 3
                                                    doc = doc.copy(blocks = doc.blocks.map {
                                                        if (it.id == block.id) it.copy(tableRows = it.tableRows + listOf(List(cols) { "" })) else it
                                                    })
                                                    isDirty = true
                                                }
                                                .padding(6.dp)
                                        )
                                        Text(
                                            "Remove",
                                            color = Color(0xFFDC2626),
                                            fontSize = 11.sp,
                                            modifier = Modifier
                                                .clickable {
                                                    if (doc.blocks.size > 1) {
                                                        doc = doc.copy(blocks = doc.blocks.filterNot { it.id == block.id })
                                                        isDirty = true
                                                    }
                                                }
                                                .padding(6.dp)
                                        )
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (!block.highlightHex.isNullOrBlank()) Color(0xFFFEF9C3) else Color.Transparent)
                                        .border(
                                            if (isActive) 1.dp else 0.dp,
                                            if (isActive) Color(0xFF93C5FD) else Color.Transparent,
                                            RoundedCornerShape(4.dp)
                                        )
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    if (block.type == WordBlockType.BULLET) {
                                        Text("•  ", color = Color(0xFF111827), fontWeight = FontWeight.Bold)
                                    } else if (block.type == WordBlockType.NUMBERED) {
                                        Text("${idx + 1}. ", color = Color(0xFF111827), fontWeight = FontWeight.SemiBold)
                                    }
                                    val dec = when {
                                        block.underline && block.strikethrough -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                                        block.underline -> TextDecoration.Underline
                                        block.strikethrough -> TextDecoration.LineThrough
                                        else -> TextDecoration.None
                                    }
                                    val style = TextStyle(
                                        color = runCatching { Color(android.graphics.Color.parseColor(block.colorHex)) }.getOrDefault(Color(0xFF111827)),
                                        fontSize = when (block.type) {
                                            WordBlockType.HEADING_1 -> 22.sp
                                            WordBlockType.HEADING_2 -> 18.sp
                                            WordBlockType.HEADING_3 -> 15.sp
                                            else -> block.fontSizeSp.sp
                                        },
                                        fontWeight = if (block.bold || block.type in setOf(WordBlockType.HEADING_1, WordBlockType.HEADING_2)) FontWeight.Bold else FontWeight.Normal,
                                        fontStyle = if (block.italic) FontStyle.Italic else FontStyle.Normal,
                                        textDecoration = dec,
                                        textAlign = when (block.alignment) {
                                            BlockAlignment.CENTER -> TextAlign.Center
                                            BlockAlignment.RIGHT -> TextAlign.End
                                            BlockAlignment.JUSTIFY -> TextAlign.Justify
                                            BlockAlignment.LEFT -> TextAlign.Start
                                        }
                                    )
                                    Box(modifier = Modifier.weight(1f)) {
                                        if (block.text.isEmpty()) {
                                            Text(
                                                text = if (idx == 0) "Start writing your document…" else "Paragraph text…",
                                                style = style.copy(color = Color(0xFF94A3B8))
                                            )
                                        }
                                        BasicTextField(
                                            value = block.text,
                                            onValueChange = { updated ->
                                                activeBlockId = block.id
                                                doc = doc.copy(blocks = doc.blocks.map {
                                                    if (it.id == block.id) it.copy(text = updated) else it
                                                })
                                                isDirty = true
                                            },
                                            textStyle = style,
                                            cursorBrush = SolidColor(Color(0xFF2563EB)),
                                            modifier = Modifier.fillMaxWidth().clickable { activeBlockId = block.id }
                                        )
                                    }
                                    if (isActive && doc.blocks.size > 1) {
                                        IconButton(onClick = {
                                            doc = doc.copy(blocks = doc.blocks.filterNot { it.id == block.id })
                                            isDirty = true
                                        }) {
                                            Icon(Icons.Outlined.DeleteOutline, "Remove block", tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
