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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import com.example.core.common.SlideModel
import com.example.core.common.SlideTheme
import com.example.core.storage.OfficeEngine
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
    var activeIndex by remember { mutableIntStateOf(0) }
    var isDirty by remember { mutableStateOf(false) }
    var slideshowActive by remember { mutableStateOf(false) }

    LaunchedEffect(item.uriString) {
        val loaded = withContext(Dispatchers.IO) {
            val bytes = repository.workspace.readBytes(item.uriString).getOrNull() ?: return@withContext null
            OfficeEngine.loadPptx(bytes, item.name.substringBeforeLast('.')).getOrNull()
        }
        if (loaded != null) {
            deck = loaded
            activeIndex = 0
        }
    }

    val safeIndex = activeIndex.coerceIn(0, (deck.slides.size - 1).coerceAtLeast(0))
    val activeSlide = deck.slides.getOrElse(safeIndex) { deck.slides.first() }

    fun updateSlide(transform: (SlideModel) -> SlideModel) {
        deck = deck.copy(slides = deck.slides.mapIndexed { idx, s -> if (idx == safeIndex) transform(s) else s })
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

    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Header
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${deck.slides.size} slide(s) • ${if (isDirty) "Unsaved" else "PPTX"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isDirty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { slideshowActive = true }) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = "Slideshow")
                }
                IconButton(onClick = {
                    val text = deck.slides.joinToString("\n\n") { "Slide: ${it.title}\n${it.body}" }
                    onAskAi(text)
                }) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = "Ask AI", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = ::exportPdf) {
                    Icon(Icons.Outlined.PictureAsPdf, contentDescription = "Export PDF")
                }
                IconButton(onClick = { Formatters.shareFile(context, item.uriString, item.mimeType) }) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share")
                }
                IconButton(onClick = ::saveDeck, modifier = Modifier.testTag("pptx_save_btn")) {
                    Icon(Icons.Outlined.Save, contentDescription = "Save", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Live Slide Canvas (16:9)
            val bg = Color(android.graphics.Color.parseColor(activeSlide.theme.bgHex))
            val titleColor = Color(android.graphics.Color.parseColor(activeSlide.theme.titleHex))
            val bodyColor = Color(android.graphics.Color.parseColor(activeSlide.theme.bodyHex))
            val accent = Color(android.graphics.Color.parseColor(activeSlide.theme.accentHex))

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = bg,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f)
            ) {
                Row(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.width(6.dp).fillMaxSize().background(accent))
                    Column(
                        modifier = Modifier.weight(1f).padding(20.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = activeSlide.title.ifBlank { "Slide Title" },
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                            color = titleColor,
                            maxLines = 2
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = activeSlide.body.ifBlank { "Add slide bullets or key message below." },
                            style = MaterialTheme.typography.bodyMedium,
                            color = bodyColor,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (activeSlide.accentShapeLabel.isNotBlank()) {
                            Spacer(modifier = Modifier.height(12.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(accent)
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(activeSlide.accentShapeLabel, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Slide Action Bar
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = false,
                    onClick = {
                        val copy = activeSlide.copy(id = UUID.randomUUID().toString(), title = "${activeSlide.title} (Copy)")
                        val list = deck.slides.toMutableList()
                        list.add(safeIndex + 1, copy)
                        deck = deck.copy(slides = list)
                        activeIndex = safeIndex + 1
                        isDirty = true
                    },
                    label = { Text("Duplicate") },
                    leadingIcon = { Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(16.dp)) }
                )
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

            // Theme Picker
            Text("Slide Theme", style = MaterialTheme.typography.titleSmall)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SlideTheme.entries.forEach { theme ->
                    FilterChip(
                        selected = activeSlide.theme == theme,
                        onClick = { updateSlide { it.copy(theme = theme) } },
                        label = { Text(theme.label) }
                    )
                }
            }

            // Slide Fields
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
                onValueChange = { s -> updateSlide { it.copy(accentShapeLabel = s) } },
                label = { Text("Highlight Badge / Callout (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = activeSlide.speakerNotes,
                onValueChange = { n -> updateSlide { it.copy(speakerNotes = n) } },
                label = { Text("Speaker Notes") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Slide Thumbnail Strip
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .horizontalScroll(rememberScrollState())
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            deck.slides.forEachIndexed { idx, slide ->
                val selected = idx == safeIndex
                val bgThumb = Color(android.graphics.Color.parseColor(slide.theme.bgHex))
                val textThumb = Color(android.graphics.Color.parseColor(slide.theme.titleHex))
                Box(
                    modifier = Modifier
                        .width(92.dp)
                        .height(54.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(bgThumb)
                        .border(
                            if (selected) 2.dp else 1.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            RoundedCornerShape(6.dp)
                        )
                        .clickable { activeIndex = idx }
                        .padding(6.dp)
                ) {
                    Text(
                        text = "${idx + 1}. ${slide.title}",
                        color = textThumb,
                        fontSize = 9.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier
                    .width(54.dp)
                    .height(54.dp)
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
                    Icon(Icons.Outlined.Add, contentDescription = "Add slide", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }

    // Fullscreen Slideshow Preview Dialog
    if (slideshowActive) {
        Dialog(
            onDismissRequest = { slideshowActive = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            val s = deck.slides[safeIndex]
            val bg = Color(android.graphics.Color.parseColor(s.theme.bgHex))
            val tc = Color(android.graphics.Color.parseColor(s.theme.titleHex))
            val bc = Color(android.graphics.Color.parseColor(s.theme.bodyHex))
            val ac = Color(android.graphics.Color.parseColor(s.theme.accentHex))
            Box(modifier = Modifier.fillMaxSize().background(bg).padding(28.dp)) {
                IconButton(
                    onClick = { slideshowActive = false },
                    modifier = Modifier.align(Alignment.TopEnd)
                ) {
                    Icon(Icons.Outlined.Close, contentDescription = "Close slideshow", tint = tc)
                }
                Column(modifier = Modifier.align(Alignment.CenterStart)) {
                    Text(s.title, style = MaterialTheme.typography.displayLarge, color = tc)
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(s.body, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Normal), color = bc)
                }
                Row(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = { if (safeIndex > 0) activeIndex-- },
                        enabled = safeIndex > 0
                    ) { Text("Previous") }
                    Text("${safeIndex + 1} / ${deck.slides.size}", color = ac, fontWeight = FontWeight.Bold)
                    Button(
                        onClick = { if (safeIndex < deck.slides.lastIndex) activeIndex++ },
                        enabled = safeIndex < deck.slides.lastIndex
                    ) { Text("Next") }
                }
            }
        }
    }
}
