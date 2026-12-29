package com.example.features.viewer

import android.graphics.Bitmap
import android.media.MediaPlayer
import android.net.Uri
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Comment
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.FolderZip
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.core.common.ArchiveEntryInfo
import com.example.core.common.EmptyStatePanel
import com.example.core.common.FileCategory
import com.example.core.common.FileItem
import com.example.core.common.Formatters
import com.example.core.storage.PdfEngine
import com.example.data.repository.UniFilesRepository
import com.example.features.editors.PresentationEditorScreen
import com.example.features.editors.SpreadsheetEditorScreen
import com.example.features.editors.WordEditorScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun UniversalViewerScreen(
    item: FileItem,
    repository: UniFilesRepository,
    darkPdfDefault: Boolean,
    onBack: () -> Unit,
    onAskAi: (String) -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    when {
        item.extension.lowercase() in setOf("docx", "docm", "txt", "md", "rtf", "json", "xml", "log") -> {
            WordEditorScreen(item, repository, onBack, onAskAi, onToast, modifier)
        }
        item.extension.lowercase() in setOf("xlsx", "xlsm", "csv") -> {
            SpreadsheetEditorScreen(item, repository, onBack, onAskAi, onToast, modifier)
        }
        item.extension.lowercase() in setOf("pptx", "ppsx") -> {
            PresentationEditorScreen(item, repository, onBack, onAskAi, onToast, modifier)
        }
        item.extension.equals("pdf", true) -> {
            PdfReaderAndAnnotatorScreen(item, repository, darkPdfDefault, onBack, onAskAi, onToast, modifier)
        }
        item.category == FileCategory.IMAGES -> {
            ImageViewerScreen(item, onBack, onToast, modifier)
        }
        item.category == FileCategory.AUDIO -> {
            AudioPlayerScreen(item, onBack, onToast, modifier)
        }
        item.category == FileCategory.VIDEOS -> {
            VideoPlayerScreen(item, onBack, onToast, modifier)
        }
        item.extension.equals("zip", true) -> {
            ZipArchiveViewerScreen(item, repository, onBack, onToast, modifier)
        }
        else -> {
            UnsupportedFileScreen(item, onBack, onToast, modifier)
        }
    }
}

@Composable
private fun PdfReaderAndAnnotatorScreen(
    item: FileItem,
    repository: UniFilesRepository,
    darkPdfDefault: Boolean,
    onBack: () -> Unit,
    onAskAi: (String) -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pdfFile by remember(item.uriString) { mutableStateOf<File?>(null) }
    var pageCount by remember { mutableIntStateOf(0) }
    var currentPage by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var darkMode by remember { mutableStateOf(darkPdfDefault) }
    var drawMode by remember { mutableStateOf(false) }
    var penColor by remember { mutableStateOf(Color(0xFFDC2626)) }
    val strokes = remember { mutableStateListOf<Pair<List<Pair<Float, Float>>, Int>>() }
    var activeStroke by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var showOverflow by remember { mutableStateOf(false) }
    var showNoteDialog by remember { mutableStateOf(false) }
    val bookmarks by repository.observePdfBookmarks(item.uriString).collectAsStateWithLifecycle(initialValue = emptyList())
    val isCurrentBookmarked = bookmarks.any { it.pageIndex == currentPage }

    LaunchedEffect(item.uriString) {
        isLoading = true
        val res = withContext(Dispatchers.IO) {
            val f = repository.copyLocalToTempPdf(item.uriString).getOrThrow()
            val count = PdfEngine.getPageCount(f).getOrThrow()
            f to count
        }
        runCatching {
            pdfFile = res.first
            pageCount = res.second
        }
        isLoading = false
    }

    LaunchedEffect(pdfFile, currentPage) {
        val f = pdfFile ?: return@LaunchedEffect
        isLoading = true
        val bmp = withContext(Dispatchers.IO) {
            PdfEngine.renderPageBitmap(f, currentPage, 1080)
        }
        bmp.onSuccess {
            pageBitmap = it
            errorMsg = null
        }.onFailure {
            errorMsg = it.message ?: "Unable to render PDF page."
        }
        isLoading = false
    }

    val invertMatrix = remember {
        ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    Column(modifier = modifier.fillMaxSize().background(if (darkMode) Color(0xFF0A0F18) else MaterialTheme.colorScheme.background)) {
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (pageCount > 0) "Page ${currentPage + 1} of $pageCount" else "PDF Document",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = {
                    scope.launch {
                        val added = repository.togglePdfBookmark(item.uriString, currentPage, bookmarks)
                        onToast(if (added) "Bookmarked page ${currentPage + 1}" else "Bookmark removed")
                    }
                }) {
                    Icon(
                        if (isCurrentBookmarked) Icons.Outlined.Bookmark else Icons.Outlined.BookmarkBorder,
                        "Bookmark page",
                        tint = if (isCurrentBookmarked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(onClick = { darkMode = !darkMode }) {
                    Icon(Icons.Outlined.DarkMode, "Dark reading mode", tint = if (darkMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = { drawMode = !drawMode }, modifier = Modifier.testTag("pdf_draw_btn")) {
                    Icon(Icons.Outlined.Draw, "Annotate / Sign", tint = if (drawMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                }
                Box {
                    IconButton(onClick = { showOverflow = true }) {
                        Icon(Icons.Outlined.MoreVert, "More PDF tools")
                    }
                    DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                        DropdownMenuItem(
                            text = { Text("Add Sticky Note") },
                            leadingIcon = { Icon(Icons.Outlined.Comment, null) },
                            onClick = { showOverflow = false; showNoteDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Export Pages to PNG") },
                            leadingIcon = { Icon(Icons.Outlined.Image, null) },
                            onClick = {
                                showOverflow = false
                                val f = pdfFile ?: return@DropdownMenuItem
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        val base = item.name.substringBeforeLast('.')
                                        val outDir = File(repository.workspace.folderFile("PDFs"), "${base}_images")
                                        PdfEngine.exportPagesToImages(f, outDir, base)
                                    }
                                    res.onSuccess { onToast("Exported ${it.size} PNG image(s)") }
                                        .onFailure { onToast(it.message ?: "Export failed.") }
                                }
                            }
                        )
                        if (pageCount > 1) {
                            DropdownMenuItem(
                                text = { Text("Delete Current Page") },
                                leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null) },
                                onClick = {
                                    showOverflow = false
                                    val f = pdfFile ?: return@DropdownMenuItem
                                    scope.launch {
                                        val res = withContext(Dispatchers.IO) {
                                            val keep = (0 until pageCount).filter { it != currentPage }.map { it to 0 }
                                            val out = repository.workspace.createUniqueFile("PDFs", "${item.name.substringBeforeLast('.')}_edited.pdf")
                                            PdfEngine.rotateAndReorderPages(f, keep, out)
                                        }
                                        res.onSuccess { onToast("Saved without page ${currentPage + 1}: ${it.name}") }
                                            .onFailure { onToast(it.message ?: "Delete page failed.") }
                                    }
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Ask AI Assistant") },
                            leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null) },
                            onClick = {
                                showOverflow = false
                                onAskAi("PDF document: ${item.name} ($pageCount pages). Help summarize or analyze this file.")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Print / Open External") },
                            leadingIcon = { Icon(Icons.Outlined.Print, null) },
                            onClick = {
                                showOverflow = false
                                Formatters.openWithExternalApp(context, item.uriString, "application/pdf")
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Share PDF") },
                            leadingIcon = { Icon(Icons.Outlined.Share, null) },
                            onClick = {
                                showOverflow = false
                                Formatters.shareFile(context, item.uriString, "application/pdf")
                            }
                        )
                    }
                }
            }
        }
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)

        // Annotation toolbar when draw mode active
        if (drawMode) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = penColor == Color(0xFFDC2626), onClick = { penColor = Color(0xFFDC2626) }, label = { Text("Pen") })
                FilterChip(selected = penColor == Color(0x88FACC15), onClick = { penColor = Color(0x88FACC15) }, label = { Text("Highlight") })
                FilterChip(selected = penColor == Color(0xFF0D1B2A), onClick = { penColor = Color(0xFF0D1B2A) }, label = { Text("Sign") })
                Spacer(modifier = Modifier.weight(1f))
                if (strokes.isNotEmpty()) {
                    OutlinedButton(onClick = {
                        val f = pdfFile ?: return@OutlinedButton
                        scope.launch {
                            val out = withContext(Dispatchers.IO) {
                                val target = repository.workspace.createUniqueFile("PDFs", "${item.name.substringBeforeLast('.')}_annotated.pdf")
                                PdfEngine.stampDrawingOnPage(f, currentPage, strokes.toList(), if (penColor.alpha < 1f) 18f else 4f, target)
                            }
                            out.onSuccess {
                                strokes.clear()
                                drawMode = false
                                onToast("Saved annotated PDF: ${it.name}")
                            }.onFailure {
                                onToast(it.message ?: "Failed to save annotation.")
                            }
                        }
                    }) {
                        Icon(Icons.Outlined.Save, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save")
                    }
                }
            }
        }

        // Page Viewport
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isLoading) {
                CircularProgressIndicator()
            } else if (errorMsg != null) {
                EmptyStatePanel(Icons.Outlined.WarningAmber, "Cannot render PDF", errorMsg.orEmpty())
            } else {
                val bmp = pageBitmap
                if (bmp != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(scaleX = zoom, scaleY = zoom)
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "PDF page ${currentPage + 1}",
                            contentScale = ContentScale.Fit,
                            colorFilter = if (darkMode) ColorFilter.colorMatrix(invertMatrix) else null,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (drawMode || strokes.isNotEmpty()) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(
                                        if (drawMode) Modifier.pointerInput(penColor) {
                                            detectDragGestures(
                                                onDragStart = { offset ->
                                                    val nx = (offset.x / size.width).coerceIn(0f, 1f)
                                                    val ny = (offset.y / size.height).coerceIn(0f, 1f)
                                                    activeStroke = listOf(nx to ny)
                                                },
                                                onDrag = { change, _ ->
                                                    change.consume()
                                                    val nx = (change.position.x / size.width).coerceIn(0f, 1f)
                                                    val ny = (change.position.y / size.height).coerceIn(0f, 1f)
                                                    activeStroke = activeStroke + (nx to ny)
                                                },
                                                onDragEnd = {
                                                    val colorInt = android.graphics.Color.argb(
                                                        (penColor.alpha * 255).toInt(),
                                                        (penColor.red * 255).toInt(),
                                                        (penColor.green * 255).toInt(),
                                                        (penColor.blue * 255).toInt()
                                                    )
                                                    if (activeStroke.size > 1) strokes.add(activeStroke to colorInt)
                                                    activeStroke = emptyList()
                                                }
                                            )
                                        } else Modifier
                                    )
                            ) {
                                strokes.forEach { (pts, col) ->
                                    val path = Path()
                                    path.moveTo(pts.first().first * size.width, pts.first().second * size.height)
                                    pts.drop(1).forEach { (x, y) -> path.lineTo(x * size.width, y * size.height) }
                                    drawPath(path, Color(col), style = Stroke(width = if (Color(col).alpha < 1f) 24f else 6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                }
                                if (activeStroke.size > 1) {
                                    val path = Path()
                                    path.moveTo(activeStroke.first().first * size.width, activeStroke.first().second * size.height)
                                    activeStroke.drop(1).forEach { (x, y) -> path.lineTo(x * size.width, y * size.height) }
                                    drawPath(path, penColor, style = Stroke(width = if (penColor.alpha < 1f) 24f else 6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Page Navigation & Rotate Bar
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { if (currentPage > 0) currentPage-- }, enabled = currentPage > 0) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, "Previous page")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { zoom = (zoom - 0.25f).coerceAtLeast(0.75f) }) {
                        Icon(Icons.Outlined.ZoomOut, "Zoom out")
                    }
                    Text("${(zoom * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                    IconButton(onClick = { zoom = (zoom + 0.25f).coerceAtMost(3f) }) {
                        Icon(Icons.Outlined.ZoomIn, "Zoom in")
                    }
                    IconButton(onClick = {
                        val f = pdfFile ?: return@IconButton
                        scope.launch {
                            val rotated = withContext(Dispatchers.IO) {
                                val order = (0 until pageCount).map { i -> i to if (i == currentPage) 90 else 0 }
                                val target = repository.workspace.createUniqueFile("PDFs", "${item.name.substringBeforeLast('.')}_rotated.pdf")
                                PdfEngine.rotateAndReorderPages(f, order, target)
                            }
                            rotated.onSuccess { onToast("Saved rotated PDF: ${it.name}") }
                                .onFailure { onToast(it.message ?: "Rotation failed.") }
                        }
                    }) {
                        Icon(Icons.Outlined.RotateRight, "Rotate page 90°")
                    }
                }
                IconButton(onClick = { if (currentPage < pageCount - 1) currentPage++ }, enabled = currentPage < pageCount - 1) {
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, "Next page")
                }
            }
        }
    }

    if (showNoteDialog) {
        var noteText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNoteDialog = false },
            title = { Text("Add Sticky Note (Page ${currentPage + 1})") },
            text = {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Note or comment") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(enabled = noteText.isNotBlank(), onClick = {
                    val f = pdfFile ?: return@Button
                    val textToStamp = noteText.trim()
                    showNoteDialog = false
                    scope.launch {
                        val res = withContext(Dispatchers.IO) {
                            val out = repository.workspace.createUniqueFile("PDFs", "${item.name.substringBeforeLast('.')}_noted.pdf")
                            PdfEngine.stampTextNoteOnPage(f, currentPage, textToStamp, out)
                        }
                        res.onSuccess { onToast("Saved note into ${it.name}") }
                            .onFailure { onToast(it.message ?: "Failed to stamp note.") }
                    }
                }) { Text("Stamp Note") }
            },
            dismissButton = { TextButton(onClick = { showNoteDialog = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ImageViewerScreen(
    item: FileItem,
    onBack: () -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Column(modifier = modifier.fillMaxSize().background(Color.Black)) {
        Surface(color = Color(0xFF0D1B2A)) {
            Row(modifier = Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = Color.White) }
                Text(item.name, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconButton(onClick = { Formatters.shareFile(context, item.uriString, item.mimeType) }) {
                    Icon(Icons.Outlined.Share, "Share", tint = Color.White)
                }
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoomChange, _ ->
                        scale = (scale * zoomChange).coerceIn(1f, 5f)
                        offset = if (scale > 1f) offset + pan else Offset.Zero
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = Uri.parse(item.uriString),
                contentDescription = item.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
        }
    }
}

@Composable
private fun AudioPlayerScreen(
    item: FileItem,
    onBack: () -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isPlaying by remember { mutableStateOf(false) }
    val player = remember(item.uriString) {
        runCatching {
            MediaPlayer().apply {
                setDataSource(context, Uri.parse(item.uriString))
                prepare()
            }
        }.getOrNull()
    }
    DisposableEffect(player) {
        onDispose {
            runCatching { player?.stop(); player?.release() }
        }
    }
    Column(modifier = modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconButton(onClick = { Formatters.shareFile(context, item.uriString, item.mimeType) }) { Icon(Icons.Outlined.Share, "Share") }
        }
        Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(120.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Formatters.iconFor(item), null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
                Text(item.name, style = MaterialTheme.typography.titleLarge)
                Text(Formatters.formatBytes(item.sizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(20.dp))
                Button(onClick = {
                    if (player == null) {
                        onToast("Audio codec unavailable on this device.")
                        return@Button
                    }
                    if (isPlaying) { player.pause(); isPlaying = false }
                    else { player.start(); isPlaying = true }
                }) {
                    Icon(if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow, null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isPlaying) "Pause" else "Play Audio")
                }
            }
        }
    }
}

@Composable
private fun VideoPlayerScreen(
    item: FileItem,
    onBack: () -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(modifier = modifier.fillMaxSize().background(Color.Black)) {
        Row(modifier = Modifier.fillMaxWidth().background(Color(0xFF0D1B2A)).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = Color.White) }
            Text(item.name, color = Color.White, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            IconButton(onClick = { Formatters.openWithExternalApp(context, item.uriString, item.mimeType) }) {
                Icon(Icons.AutoMirrored.Outlined.OpenInNew, "Open external", tint = Color.White)
            }
        }
        AndroidView(
            factory = { ctx ->
                VideoView(ctx).apply {
                    val controller = MediaController(ctx)
                    controller.setAnchorView(this)
                    setMediaController(controller)
                    setVideoURI(Uri.parse(item.uriString))
                    setOnErrorListener { _, _, _ ->
                        onToast("Cannot play this video natively. Try Open With.")
                        true
                    }
                    start()
                }
            },
            modifier = Modifier.weight(1f).fillMaxWidth()
        )
    }
}

@Composable
private fun ZipArchiveViewerScreen(
    item: FileItem,
    repository: UniFilesRepository,
    onBack: () -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<ArchiveEntryInfo>>(emptyList()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(item.uriString) {
        repository.inspectZip(item.uriString)
            .onSuccess { entries = it }
            .onFailure { errorMsg = it.message ?: "Unable to read archive." }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            Column(modifier = Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${entries.size} entry(s) • ZIP Archive", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = {
                scope.launch {
                    repository.extractZip(item)
                        .onSuccess { onToast("Extracted safely to Archives / ${it.name}") }
                        .onFailure { onToast(it.message ?: "Extraction failed.") }
                }
            }) {
                Icon(Icons.Outlined.Unarchive, null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Extract")
            }
        }
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)
        if (errorMsg != null) {
            EmptyStatePanel(Icons.Outlined.FolderZip, "Corrupted or invalid archive", errorMsg.orEmpty())
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(entries) { entry ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(entry.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        if (!entry.isDirectory) {
                            Text(Formatters.formatBytes(entry.sizeBytes), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun UnsupportedFileScreen(
    item: FileItem,
    onBack: () -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Column(modifier = modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            Text(item.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        EmptyStatePanel(
            icon = Icons.Outlined.WarningAmber,
            title = "Preview unavailable for .${item.extension.ifBlank { "file" }}",
            body = "You can open this file with a compatible app installed on your device or share it directly.",
            primaryActionLabel = "Open With…",
            onPrimaryAction = {
                Formatters.openWithExternalApp(context, item.uriString, item.mimeType)
                    .onFailure { onToast("No app found for this file type.") }
            },
            secondaryActionLabel = "Share",
            onSecondaryAction = { Formatters.shareFile(context, item.uriString, item.mimeType) }
        )
    }
}
