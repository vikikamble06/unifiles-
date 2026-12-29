package com.example.features.editors

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Animation
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Comment
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.core.common.FileItem
import com.example.core.common.Formatters
import com.example.core.common.PresentationModel
import com.example.core.common.SlideElement
import com.example.core.common.SlideElementType
import com.example.core.common.SlideModel
import com.example.core.common.SlideParagraph
import com.example.core.common.SlideTableCell
import com.example.core.common.SlideTextRun
import com.example.core.common.SlideTheme
import com.example.core.common.SlideTransitionType
import com.example.core.storage.OfficeEngine
import com.example.core.storage.PresentationValidationReport
import com.example.core.storage.SlideLayoutEngine
import com.example.core.storage.SlideValidator
import com.example.data.repository.UniFilesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

@Composable
fun PresentationEditorScreen(
    item: FileItem,
    repository: UniFilesRepository,
    onBack: () -> Unit,
    onAskAi: (String) -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var deck by remember(item.uriString) {
        mutableStateOf(
            PresentationModel(
                title = item.name.substringBeforeLast('.'),
                slides = listOf(SlideModel(id = UUID.randomUUID().toString(), title = item.name.substringBeforeLast('.'), body = ""))
            )
        )
    }
    var originalDeck by remember(item.uriString) { mutableStateOf<PresentationModel?>(null) }
    var validationReport by remember { mutableStateOf<PresentationValidationReport?>(null) }
    var showBeforeAfterDialog by remember { mutableStateOf(false) }
    var compareIndex by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(true) }
    var activeIndex by remember { mutableIntStateOf(0) }
    var isDirty by remember { mutableStateOf(false) }
    var isEditMode by remember { mutableStateOf(false) }
    var slideshowActive by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showNotesDialog by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    var selectedElementId by remember { mutableStateOf<String?>(null) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }
                if (bytes != null) {
                    val safeIdx = activeIndex.coerceIn(0, deck.slides.lastIndex)
                    val newEl = SlideElement(
                        id = UUID.randomUUID().toString(),
                        type = SlideElementType.IMAGE,
                        x = 0.25f, y = 0.2f, width = 0.5f, height = 0.5f,
                        imageBytes = bytes
                    )
                    val curSlide = deck.slides[safeIdx]
                    val updated = curSlide.copy(
                        elements = curSlide.elements + newEl,
                        hasRawFidelityLayout = true,
                        originalSlidePath = null
                    )
                    deck = deck.copy(slides = deck.slides.mapIndexed { i, s -> if (i == safeIdx) updated else s })
                    isDirty = true
                    onToast("Image added to slide ${safeIdx + 1}")
                }
            }
        }
    }

    LaunchedEffect(item.uriString) {
        isLoading = true
        val loadedPair = withContext(Dispatchers.IO) {
            val bytes = repository.workspace.readBytes(item.uriString).getOrNull() ?: return@withContext null
            val raw = OfficeEngine.loadPptx(bytes, item.name.substringBeforeLast('.')).getOrNull() ?: return@withContext null
            val fitted = SlideLayoutEngine.fitPresentation(raw)
            val report = SlideValidator.validatePresentation(fitted)
            Triple(raw, fitted, report)
        }
        if (loadedPair != null) {
            originalDeck = loadedPair.first
            deck = loadedPair.second
            validationReport = loadedPair.third
            activeIndex = 0
            // Open newly blank slides directly in Edit mode; real rich decks open in full-fidelity Read mode like d2.jpeg
            val isRichExisting = loadedPair.second.slides.any { it.elements.size >= 2 }
            isEditMode = !isRichExisting && loadedPair.second.slides.size == 1
        }
        isLoading = false
    }

    val safeIndex = activeIndex.coerceIn(0, (deck.slides.size - 1).coerceAtLeast(0))
    val activeSlide = deck.slides.getOrElse(safeIndex) { deck.slides.first() }
    val unsupportedList = remember(deck) { deck.slides.flatMap { it.unsupportedNotes }.distinct() }

    fun updateSlide(transform: (SlideModel) -> SlideModel) {
        deck = deck.copy(
            slides = deck.slides.mapIndexed { idx, s ->
                if (idx == safeIndex) transform(s).copy(originalSlidePath = null) else s
            }
        )
        isDirty = true
    }

    fun saveDeck() {
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val local = repository.workspace.resolveLocalFile(item.uriString)
                    ?: repository.workspace.createUniqueFile("Presentations", "${deck.title}.pptx")
                OfficeEngine.savePptx(deck, local)
            }
            res.onSuccess {
                isDirty = false
                repository.logActivity(item.uriString, it.name, "Edited")
                onToast("Saved ${it.name}")
            }.onFailure {
                onToast(it.message ?: "Failed to save presentation.")
            }
        }
    }

    fun exportPdf() {
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val out = repository.workspace.createUniqueFile("PDFs", "${deck.title}.pdf")
                OfficeEngine.exportPresentationToPdf(deck, out)
            }
            res.onSuccess { onToast("Exported PDF: ${it.name}") }
                .onFailure { onToast(it.message ?: "PDF export failed.") }
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Color(0xFF1A1C24))) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bar (matching d2.jpeg clean viewer bar + Edit toggle)
            Surface(color = Color(0xFF1F222D)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            item.name,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${deck.slides.size} slide${if (deck.slides.size == 1) "" else "s"} • ${if (isDirty) "Unsaved" else item.extension.uppercase()}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isDirty) Color(0xFF8185FF) else Color(0xFF9CA3AF)
                        )
                    }
                    IconButton(onClick = { isEditMode = !isEditMode }) {
                        Icon(
                            if (isEditMode) Icons.Outlined.Visibility else Icons.Outlined.Edit,
                            contentDescription = if (isEditMode) "Preview slides" else "Edit slides",
                            tint = if (isEditMode) Color(0xFF8185FF) else Color.White
                        )
                    }
                    IconButton(onClick = { showSearch = !showSearch }) {
                        Icon(Icons.Outlined.Search, contentDescription = "Search slides", tint = Color.White)
                    }
                    if (isEditMode) {
                        IconButton(onClick = ::saveDeck, modifier = Modifier.testTag("pptx_save_btn")) {
                            Icon(Icons.Outlined.Save, contentDescription = "Save", tint = Color(0xFF8185FF))
                        }
                    }
                    Box {
                        IconButton(onClick = { showOverflow = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "More options", tint = Color.White)
                        }
                        DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                            DropdownMenuItem(
                                text = { Text("Present Fullscreen") },
                                leadingIcon = { Icon(Icons.Outlined.PlayArrow, null) },
                                onClick = { showOverflow = false; slideshowActive = true }
                            )
                            DropdownMenuItem(
                                text = { Text("Before & After Preview") },
                                leadingIcon = { Icon(Icons.Outlined.Visibility, null) },
                                onClick = {
                                    showOverflow = false
                                    compareIndex = safeIndex
                                    showBeforeAfterDialog = true
                                }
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
                                    onAskAi(deck.slides.joinToString("\n\n") { "Slide: ${it.title}\n${it.body}" })
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Open in External App") },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, null) },
                                onClick = {
                                    showOverflow = false
                                    Formatters.openWithExternalApp(context, item.uriString, item.mimeType)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Share") },
                                leadingIcon = { Icon(Icons.Outlined.Share, null) },
                                onClick = {
                                    showOverflow = false
                                    Formatters.shareFile(context, item.uriString, item.mimeType)
                                }
                            )
                        }
                    }
                }
            }

            // Slide search strip
            if (showSearch) {
                Surface(color = Color(0xFF252836)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Find text in slides…") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { searchQuery = ""; showSearch = false }) {
                            Icon(Icons.Outlined.Close, "Close search", tint = Color.White)
                        }
                    }
                }
            }

            // Automatic slide validation banner if any clipping/overflow warnings remain
            val vReport = validationReport
            if (vReport != null && vReport.totalIssues > 0 && !isEditMode) {
                val hasCrit = !vReport.isPassing
                Surface(
                    color = if (hasCrit) Color(0xFF3B1F24) else Color(0xFF33291A),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            compareIndex = (vReport.affectedSlideNumbers.firstOrNull() ?: 1) - 1
                            showBeforeAfterDialog = true
                        }
                ) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Outlined.Info,
                            null,
                            tint = if (hasCrit) Color(0xFFF87171) else Color(0xFFFBBF24),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "Layout check: ${vReport.totalIssues} note(s) on slide(s) ${vReport.affectedSlideNumbers.take(5).joinToString(", ")} • Tap to compare",
                            color = Color(0xFFFDE68A),
                            fontSize = 11.sp,
                            maxLines = 2
                        )
                    }
                }
            }

            // Honest compatibility banner if SmartArt or unsupported elements exist
            if (unsupportedList.isNotEmpty() && !isEditMode) {
                Surface(color = Color(0xFF33291A), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Info, null, tint = Color(0xFFFBBF24), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(unsupportedList.first(), color = Color(0xFFFDE68A), fontSize = 11.sp, maxLines = 2)
                    }
                }
            }

            if (isLoading) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFF8185FF))
                }
            } else if (!isEditMode) {
                // ==================== READ MODE: Full-fidelity vertical slide feed (like d2.jpeg!) ====================
                val filtered = remember(deck.slides, searchQuery) {
                    if (searchQuery.isBlank()) deck.slides.mapIndexed { i, s -> i to s }
                    else deck.slides.mapIndexedNotNull { i, s ->
                        val q = searchQuery.trim()
                        val matches = s.title.contains(q, true) || s.body.contains(q, true) ||
                            s.elements.any { it.plainText.contains(q, true) }
                        if (matches) i to s else null
                    }
                }
                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 92.dp, start = 6.dp, end = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(filtered, key = { _, pair -> pair.second.id }) { _, (origIdx, slide) ->
                        Column {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(
                                        if (origIdx == safeIndex) {
                                            Modifier.border(2.dp, Color(0xFFF97316), RoundedCornerShape(4.dp))
                                        } else Modifier
                                    )
                                    .clickable { activeIndex = origIdx }
                            ) {
                                SlideCanvasView(
                                    slide = slide,
                                    aspectRatio = deck.aspectRatio,
                                    slideWidthPt = deck.slideWidthPt,
                                    isThumbnail = false
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "Slide ${origIdx + 1} / ${deck.slides.size}",
                                    color = Color(0xFF9CA3AF),
                                    fontSize = 10.sp
                                )
                                if (slide.hasAnimations) {
                                    Text(
                                        "✦ ${slide.animationCount.coerceAtLeast(1)} anim • ${slide.transition.label}",
                                        color = Color(0xFF8185FF),
                                        fontSize = 10.sp
                                    )
                                } else if (slide.transition != SlideTransitionType.NONE) {
                                    Text(
                                        "Transition: ${slide.transition.label}",
                                        color = Color(0xFF9CA3AF),
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // ==================== EDIT MODE ====================
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SlideCanvasView(
                        slide = activeSlide,
                        aspectRatio = deck.aspectRatio,
                        slideWidthPt = deck.slideWidthPt,
                        selectedElementId = selectedElementId,
                        onElementClick = { selectedElementId = it.id }
                    )

                    // Slide Insert & Manage Toolbar
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = false,
                            onClick = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            label = { Text("Image") },
                            leadingIcon = { Icon(Icons.Outlined.Image, null, modifier = Modifier.size(16.dp)) }
                        )
                        FilterChip(
                            selected = false,
                            onClick = {
                                val box = SlideElement(
                                    id = UUID.randomUUID().toString(),
                                    type = SlideElementType.SHAPE,
                                    x = 0.1f, y = 0.6f, width = 0.4f, height = 0.18f,
                                    shapePreset = "roundRect",
                                    fillHex = "#6E73FF",
                                    paragraphs = listOf(SlideParagraph(listOf(SlideTextRun("New Callout", colorHex = "#FFFFFF", fontSizePt = 16f, bold = true))))
                                )
                                updateSlide { it.copy(elements = it.elements + box, hasRawFidelityLayout = true) }
                                selectedElementId = box.id
                            },
                            label = { Text("Shape") },
                            leadingIcon = { Icon(Icons.Outlined.TextFields, null, modifier = Modifier.size(16.dp)) }
                        )
                        FilterChip(
                            selected = false,
                            onClick = {
                                val tbl = SlideElement(
                                    id = UUID.randomUUID().toString(),
                                    type = SlideElementType.TABLE,
                                    x = 0.1f, y = 0.35f, width = 0.8f, height = 0.35f,
                                    tableRows = listOf(
                                        listOf(SlideTableCell("Header 1", fillHex = "#3B82F6", textColorHex = "#FFFFFF", bold = true), SlideTableCell("Header 2", fillHex = "#3B82F6", textColorHex = "#FFFFFF", bold = true)),
                                        listOf(SlideTableCell("Value A"), SlideTableCell("Value B"))
                                    )
                                )
                                updateSlide { it.copy(elements = it.elements + tbl, hasRawFidelityLayout = true) }
                                selectedElementId = tbl.id
                            },
                            label = { Text("Table") },
                            leadingIcon = { Icon(Icons.Outlined.TableChart, null, modifier = Modifier.size(16.dp)) }
                        )
                        FilterChip(
                            selected = false,
                            onClick = {
                                val copy = activeSlide.copy(id = UUID.randomUUID().toString(), title = "${activeSlide.title} (Copy)", originalSlidePath = null)
                                val list = deck.slides.toMutableList()
                                list.add(safeIndex + 1, copy)
                                deck = deck.copy(slides = list)
                                activeIndex = safeIndex + 1
                                isDirty = true
                            },
                            label = { Text("Duplicate") },
                            leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(16.dp)) }
                        )
                        if (safeIndex > 0) {
                            FilterChip(
                                selected = false,
                                onClick = {
                                    val list = deck.slides.toMutableList()
                                    val moved = list.removeAt(safeIndex)
                                    list.add(safeIndex - 1, moved)
                                    deck = deck.copy(slides = list)
                                    activeIndex = safeIndex - 1
                                    isDirty = true
                                },
                                label = { Text("Move ←") }
                            )
                        }
                        if (safeIndex < deck.slides.lastIndex) {
                            FilterChip(
                                selected = false,
                                onClick = {
                                    val list = deck.slides.toMutableList()
                                    val moved = list.removeAt(safeIndex)
                                    list.add(safeIndex + 1, moved)
                                    deck = deck.copy(slides = list)
                                    activeIndex = safeIndex + 1
                                    isDirty = true
                                },
                                label = { Text("Move →") }
                            )
                        }
                        if (deck.slides.size > 1) {
                            FilterChip(
                                selected = false,
                                onClick = {
                                    deck = deck.copy(slides = deck.slides.filterIndexed { i, _ -> i != safeIndex })
                                    activeIndex = (safeIndex - 1).coerceAtLeast(0)
                                    isDirty = true
                                },
                                label = { Text("Delete") },
                                leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null, modifier = Modifier.size(16.dp)) }
                            )
                        }
                    }

                    // Edit selected element text if one is tapped
                    val selectedEl = activeSlide.elements.firstOrNull { it.id == selectedElementId }
                    if (selectedEl != null && selectedEl.type in setOf(SlideElementType.TEXT, SlideElementType.SHAPE)) {
                        Surface(
                            color = Color(0xFF252836),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFF6E73FF))
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Editing Selected Object", color = Color.White, style = MaterialTheme.typography.labelLarge)
                                    IconButton(onClick = {
                                        updateSlide { s -> s.copy(elements = s.elements.filterNot { it.id == selectedEl.id }) }
                                        selectedElementId = null
                                    }) {
                                        Icon(Icons.Outlined.DeleteOutline, "Remove object", tint = Color(0xFFF87171))
                                    }
                                }
                                OutlinedTextField(
                                    value = selectedEl.plainText,
                                    onValueChange = { updatedText ->
                                        updateSlide { s ->
                                            s.copy(
                                                elements = s.elements.map { e ->
                                                    if (e.id != selectedEl.id) e
                                                    else {
                                                        val template = e.paragraphs.firstOrNull()?.runs?.firstOrNull()
                                                            ?: SlideTextRun("", fontSizePt = 16f, colorHex = "#FFFFFF")
                                                        e.copy(paragraphs = listOf(SlideParagraph(listOf(template.copy(text = updatedText)))))
                                                    }
                                                }
                                            )
                                        }
                                    },
                                    label = { Text("Object Text") },
                                    minLines = 2,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    // Transition Selector
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Animation, null, tint = Color(0xFF8185FF), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Slide Transition", color = Color.White, style = MaterialTheme.typography.labelLarge)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SlideTransitionType.entries.forEach { t ->
                            FilterChip(
                                selected = activeSlide.transition == t,
                                onClick = { updateSlide { it.copy(transition = t) } },
                                label = { Text(t.label) }
                            )
                        }
                    }

                    // Theme Picker
                    Text("Slide Background Theme", color = Color.White, style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SlideTheme.entries.forEach { theme ->
                            FilterChip(
                                selected = activeSlide.theme == theme,
                                onClick = { updateSlide { it.copy(theme = theme, backgroundHex = theme.bgHex, backgroundGradientEndHex = null) } },
                                label = { Text(theme.label) }
                            )
                        }
                    }

                    if (!activeSlide.hasRawFidelityLayout) {
                        OutlinedTextField(
                            value = activeSlide.title,
                            onValueChange = { t -> updateSlide { it.copy(title = t) } },
                            label = { Text("Slide Title") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = activeSlide.body,
                            onValueChange = { b -> updateSlide { it.copy(body = b) } },
                            label = { Text("Slide Content / Bullets") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = activeSlide.accentShapeLabel,
                            onValueChange = { a -> updateSlide { it.copy(accentShapeLabel = a) } },
                            label = { Text("Highlight Badge (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    OutlinedTextField(
                        value = activeSlide.speakerNotes,
                        onValueChange = { n -> updateSlide { it.copy(speakerNotes = n) } },
                        label = { Text("Speaker Notes") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Live Miniature Thumbnail Strip
                HorizontalDivider(thickness = 0.75.dp, color = Color(0xFF2D3045))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF1F222D))
                        .horizontalScroll(rememberScrollState())
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    deck.slides.forEachIndexed { idx, slide ->
                        val selected = idx == safeIndex
                        Box(
                            modifier = Modifier
                                .width(92.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .border(
                                    if (selected) 2.dp else 1.dp,
                                    if (selected) Color(0xFF6E73FF) else Color(0xFF374151),
                                    RoundedCornerShape(6.dp)
                                )
                                .clickable { activeIndex = idx; selectedElementId = null }
                        ) {
                            SlideCanvasView(
                                slide = slide,
                                aspectRatio = deck.aspectRatio,
                                slideWidthPt = deck.slideWidthPt,
                                isThumbnail = true
                            )
                            Text(
                                text = "${idx + 1}",
                                color = Color.White,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(topStart = 4.dp))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xFF262A56),
                        modifier = Modifier
                            .width(52.dp)
                            .height(52.dp)
                            .clickable {
                                val added = SlideModel(
                                    id = UUID.randomUUID().toString(),
                                    title = "Slide ${deck.slides.size + 1}",
                                    body = "",
                                    theme = activeSlide.theme
                                )
                                deck = deck.copy(slides = deck.slides + added)
                                activeIndex = deck.slides.lastIndex
                                isDirty = true
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Add, contentDescription = "Add slide", tint = Color(0xFF8185FF))
                        }
                    }
                }
            }
        }

        // Floating Presentation Pill Bar in Read Mode (matching d2.jpeg!)
        if (!isEditMode && !isLoading) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 22.dp),
                shape = RoundedCornerShape(32.dp),
                color = Color(0xEE1F222E),
                shadowElevation = 10.dp,
                border = BorderStroke(1.dp, Color(0xFF32364A))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { slideshowActive = true }) {
                        Icon(Icons.Outlined.PlayArrow, contentDescription = "Play slideshow", tint = Color.White, modifier = Modifier.size(28.dp))
                    }
                    IconButton(onClick = { showNotesDialog = true }) {
                        Icon(Icons.Outlined.Comment, contentDescription = "Speaker notes", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                    IconButton(onClick = { Formatters.shareFile(context, item.uriString, item.mimeType) }) {
                        Icon(Icons.Outlined.Share, contentDescription = "Share presentation", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
    }

    if (showNotesDialog) {
        AlertDialog(
            onDismissRequest = { showNotesDialog = false },
            title = { Text("Slide ${safeIndex + 1} Notes") },
            text = {
                Text(
                    activeSlide.speakerNotes.ifBlank { "No speaker notes for this slide. Switch to Edit mode to add notes." },
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = { Button(onClick = { showNotesDialog = false }) { Text("Close") } }
        )
    }

    // Before-and-After Layout Comparison & Validation Dialog
    if (showBeforeAfterDialog) {
        val rawDeck = originalDeck ?: deck
        val cIdx = compareIndex.coerceIn(0, (deck.slides.size - 1).coerceAtLeast(0))
        val origSlide = rawDeck.slides.getOrElse(cIdx) { deck.slides[cIdx] }
        val fixedSlide = deck.slides[cIdx]
        val origIssues = remember(origSlide, rawDeck.slideWidthPt, rawDeck.slideHeightPt) {
            SlideValidator.validateSlide(origSlide, cIdx + 1, rawDeck.slideWidthPt, rawDeck.slideHeightPt)
        }
        val fixedIssues = remember(fixedSlide, deck.slideWidthPt, deck.slideHeightPt) {
            SlideValidator.validateSlide(fixedSlide, cIdx + 1, deck.slideWidthPt, deck.slideHeightPt)
        }
        val adjustedNotes = fixedSlide.elements.filter { it.layoutAdjusted }.map { it.layoutAdjustmentNote }.distinct()

        Dialog(
            onDismissRequest = { showBeforeAfterDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                color = Color(0xFF141520),
                modifier = Modifier.fillMaxSize()
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Before & After • Slide ${cIdx + 1} / ${deck.slides.size}",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White
                            )
                            Text(
                                "${deck.slideWidthPt.toInt()}×${deck.slideHeightPt.toInt()} pt • Original: ${origIssues.issues.size} issue(s) → Fitted: ${fixedIssues.issues.size} issue(s)",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (fixedIssues.isClean) Color(0xFF4ADE80) else Color(0xFFFBBF24)
                            )
                        }
                        IconButton(onClick = { showBeforeAfterDialog = false }) {
                            Icon(Icons.Outlined.Close, "Close comparison", tint = Color.White)
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Column(
                        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Original Parsed Slide (Before Auto-Fit)", color = Color(0xFF9CA3AF), style = MaterialTheme.typography.labelLarge)
                        SlideCanvasView(
                            slide = origSlide,
                            aspectRatio = rawDeck.aspectRatio,
                            slideWidthPt = rawDeck.slideWidthPt,
                            isThumbnail = false
                        )

                        Text("Layout-Fitted Slide (After Auto-Fit)", color = Color(0xFF8185FF), style = MaterialTheme.typography.labelLarge)
                        SlideCanvasView(
                            slide = fixedSlide,
                            aspectRatio = deck.aspectRatio,
                            slideWidthPt = deck.slideWidthPt,
                            isThumbnail = false
                        )

                        if (adjustedNotes.isNotEmpty()) {
                            Surface(color = Color(0xFF1F2A22), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("Adjustments Applied", color = Color(0xFF4ADE80), style = MaterialTheme.typography.labelLarge)
                                    adjustedNotes.forEach { note ->
                                        Text("• $note", color = Color(0xFFD1FAE5), fontSize = 11.sp)
                                    }
                                }
                            }
                        }

                        if (fixedIssues.issues.isNotEmpty()) {
                            Surface(color = Color(0xFF33291A), shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text("Remaining Warnings on Slide ${cIdx + 1}", color = Color(0xFFFBBF24), style = MaterialTheme.typography.labelLarge)
                                    fixedIssues.issues.forEach { iss ->
                                        Text("• [${iss.severity}] ${iss.type.label}: ${iss.description}", color = Color(0xFFFDE68A), fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { if (compareIndex > 0) compareIndex-- }, enabled = compareIndex > 0) {
                            Text("← Prev")
                        }
                        TextButton(onClick = {
                            val refitted = SlideLayoutEngine.fitSlide(origSlide, deck.slideWidthPt, deck.slideHeightPt)
                            deck = deck.copy(slides = deck.slides.mapIndexed { i, s -> if (i == cIdx) refitted else s })
                            validationReport = SlideValidator.validatePresentation(deck)
                            onToast("Regenerated Slide ${cIdx + 1}")
                        }) {
                            Text("Re-Fit Slide")
                        }
                        Button(onClick = {
                            showBeforeAfterDialog = false
                            exportPdf()
                        }) {
                            Text("Export PDF")
                        }
                        TextButton(onClick = { if (compareIndex < deck.slides.lastIndex) compareIndex++ }, enabled = compareIndex < deck.slides.lastIndex) {
                            Text("Next →")
                        }
                    }
                }
            }
        }
    }

    // Full-screen Animated Presentation Mode
    if (slideshowActive) {
        Dialog(
            onDismissRequest = { slideshowActive = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                AnimatedContent(
                    targetState = safeIndex,
                    transitionSpec = {
                        when (deck.slides.getOrNull(targetState)?.transition ?: SlideTransitionType.FADE) {
                            SlideTransitionType.PUSH -> (slideInHorizontally(tween(380)) { if (targetState > initialState) it else -it }) togetherWith
                                (slideOutHorizontally(tween(380)) { if (targetState > initialState) -it else it })
                            SlideTransitionType.ZOOM -> (scaleIn(tween(360), initialScale = 0.85f) + fadeIn(tween(300))) togetherWith
                                (scaleOut(tween(300), targetScale = 1.08f) + fadeOut(tween(260)))
                            SlideTransitionType.WIPE, SlideTransitionType.SPLIT ->
                                (slideInHorizontally(tween(320)) { it / 2 } + fadeIn(tween(320))) togetherWith fadeOut(tween(260))
                            else -> fadeIn(tween(350)) togetherWith fadeOut(tween(300))
                        }
                    },
                    label = "slideTransition",
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 4.dp)
                ) { idx ->
                    SlideCanvasView(
                        slide = deck.slides[idx.coerceIn(0, deck.slides.lastIndex)],
                        aspectRatio = deck.aspectRatio,
                        slideWidthPt = deck.slideWidthPt
                    )
                }

                IconButton(
                    onClick = { slideshowActive = false },
                    modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Exit presentation", tint = Color.White)
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color.Black.copy(alpha = 0.65f)
                    ) {
                        IconButton(onClick = { if (safeIndex > 0) activeIndex-- }, enabled = safeIndex > 0) {
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Previous", tint = Color.White)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color.Black.copy(alpha = 0.65f)
                    ) {
                        Text(
                            "${safeIndex + 1} / ${deck.slides.size}",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = Color.Black.copy(alpha = 0.65f)
                    ) {
                        IconButton(onClick = { if (safeIndex < deck.slides.lastIndex) activeIndex++ }, enabled = safeIndex < deck.slides.lastIndex) {
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Next", tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}
