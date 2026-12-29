package com.example.features.pdftools

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CallSplit
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MergeType
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.common.CompressionReport
import com.example.core.common.FileCategory
import com.example.core.common.FileItem
import com.example.core.common.Formatters
import com.example.core.common.PdfCompressionLevel
import com.example.core.common.ScannedPage
import com.example.core.storage.PdfEngine
import com.example.data.repository.UniFilesRepository
import com.example.ui.theme.SuccessGreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
fun PdfToolkitScreen(
    workspaceFiles: List<FileItem>,
    repository: UniFilesRepository,
    onBack: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenFile: (FileItem) -> Unit,
    onRefreshWorkspace: () -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pdfFiles = remember(workspaceFiles) {
        workspaceFiles.filter { it.category == FileCategory.PDFS || it.extension.equals("pdf", true) }
    }

    var isBusy by remember { mutableStateOf(false) }
    var activeToolDialog by remember { mutableStateOf<String?>(null) }
    var compressionReport by remember { mutableStateOf<CompressionReport?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                isBusy = true
                val res = withContext(Dispatchers.IO) {
                    val tempPages = uris.mapIndexedNotNull { idx, uri ->
                        val tmp = File(context.cacheDir, "img2pdf_${System.currentTimeMillis()}_$idx.jpg")
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            tmp.outputStream().use { input.copyTo(it) }
                        } ?: return@mapIndexedNotNull null
                        if (BitmapFactory.decodeFile(tmp.path) == null) null
                        else ScannedPage(id = UUID.randomUUID().toString(), imagePath = tmp.path)
                    }
                    val out = repository.workspace.createUniqueFile("PDFs", "Images_${System.currentTimeMillis() % 10000}.pdf")
                    PdfEngine.scannedPagesToPdf(tempPages, out)
                }
                isBusy = false
                res.onSuccess { file ->
                    onRefreshWorkspace()
                    onToast("Created ${file.name}")
                    repository.getFileItem(android.net.Uri.fromFile(file).toString())?.let(onOpenFile)
                }.onFailure { onToast(it.message ?: "Image to PDF conversion failed.") }
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            Column(modifier = Modifier.weight(1f)) {
                Text("PDF Toolkit", style = MaterialTheme.typography.headlineMedium)
                Text("${pdfFiles.size} PDF file(s) in workspace", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (isBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            compressionReport?.let { report ->
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = SuccessGreen.copy(alpha = 0.1f),
                        border = BorderStroke(1.dp, SuccessGreen.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.CheckCircle, null, tint = SuccessGreen, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Compression Complete: ${report.outputName}", style = MaterialTheme.typography.titleSmall)
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                "Original: ${Formatters.formatBytes(report.originalBytes)}  →  New: ${Formatters.formatBytes(report.compressedBytes)}  (Saved ${report.reductionPercent}%)",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }

            item {
                PdfToolCard("Merge PDFs", "Combine 2 or more PDF files into one document", Icons.Outlined.MergeType, "pdf_tool_merge") {
                    activeToolDialog = "merge"
                }
            }
            item {
                PdfToolCard("Split / Extract Pages", "Extract specific pages into a new PDF", Icons.Outlined.CallSplit, "pdf_tool_split") {
                    activeToolDialog = "split"
                }
            }
            item {
                PdfToolCard("Compress PDF", "Reduce size with Low, Balanced, or High presets", Icons.Outlined.Compress, "pdf_tool_compress") {
                    activeToolDialog = "compress"
                }
            }
            item {
                PdfToolCard("Images to PDF", "Pick photos (zero-permission) and assemble a PDF", Icons.Outlined.Image, "pdf_tool_images") {
                    imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
            item {
                PdfToolCard("Watermark & Page Numbers", "Stamp translucent diagonal watermark & page numbering", Icons.Outlined.WaterDrop, "pdf_tool_watermark") {
                    activeToolDialog = "watermark"
                }
            }
            item {
                PdfToolCard("PDF to Images (PNG)", "Render every page of a PDF into high-res PNG images", Icons.Outlined.Image, "pdf_tool_pdf2img") {
                    activeToolDialog = "pdf2img"
                }
            }
            item {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text("PDF Conversion & Security Note", style = MaterialTheme.typography.titleSmall)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            "High-fidelity PDF-to-DOCX/XLSX/PPTX round-tripping and AES PDF encryption require an optional commercial PDF SDK (e.g., Apryse/PSPDFKit) or server converter. Native rendering, annotation, merge, split, rotation, compression, watermarks, and page numbering all run offline directly on your device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    // Merge Dialog
    if (activeToolDialog == "merge") {
        val selected = remember { mutableStateListOf<FileItem>() }
        AlertDialog(
            onDismissRequest = { activeToolDialog = null },
            title = { Text("Select PDFs to Merge") },
            text = {
                if (pdfFiles.size < 2) {
                    Text("You need at least 2 PDF files in your workspace to merge.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Column {
                        pdfFiles.forEach { file ->
                            val checked = file in selected
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    if (checked) selected.remove(file) else selected.add(file)
                                }.padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = checked, onCheckedChange = {
                                    if (checked) selected.remove(file) else selected.add(file)
                                })
                                Text(file.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = selected.size >= 2,
                    onClick = {
                        val toMerge = selected.toList()
                        activeToolDialog = null
                        scope.launch {
                            isBusy = true
                            val res = withContext(Dispatchers.IO) {
                                val sources = toMerge.mapNotNull { repository.workspace.resolveLocalFile(it.uriString) }
                                val out = repository.workspace.createUniqueFile("PDFs", "Merged_${System.currentTimeMillis() % 10000}.pdf")
                                PdfEngine.mergePdfs(sources, out)
                            }
                            isBusy = false
                            res.onSuccess { onRefreshWorkspace(); onToast("Merged into ${it.name}") }
                                .onFailure { onToast(it.message ?: "Merge failed.") }
                        }
                    }
                ) { Text("Merge (${selected.size})") }
            },
            dismissButton = { TextButton(onClick = { activeToolDialog = null }) { Text("Cancel") } }
        )
    }

    // Split Dialog
    if (activeToolDialog == "split") {
        var selectedFile by remember { mutableStateOf(pdfFiles.firstOrNull()) }
        var pageRangeText by remember { mutableStateOf("1") }
        AlertDialog(
            onDismissRequest = { activeToolDialog = null },
            title = { Text("Split / Extract Pages") },
            text = {
                if (pdfFiles.isEmpty()) {
                    Text("No PDF files available in workspace.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        pdfFiles.take(6).forEach { f ->
                            FilterChip(
                                selected = selectedFile == f,
                                onClick = { selectedFile = f },
                                label = { Text(f.name, maxLines = 1) }
                            )
                        }
                        OutlinedTextField(
                            value = pageRangeText,
                            onValueChange = { pageRangeText = it },
                            label = { Text("Pages (e.g. 1, 2-4)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = selectedFile != null,
                    onClick = {
                        val target = selectedFile ?: return@Button
                        val indices = parsePageRanges(pageRangeText)
                        activeToolDialog = null
                        scope.launch {
                            isBusy = true
                            val res = withContext(Dispatchers.IO) {
                                val src = repository.workspace.resolveLocalFile(target.uriString) ?: error("File not found")
                                val out = repository.workspace.createUniqueFile("PDFs", "${target.name.substringBeforeLast('.')}_split.pdf")
                                PdfEngine.splitPdf(src, indices, out)
                            }
                            isBusy = false
                            res.onSuccess { onRefreshWorkspace(); onToast("Extracted to ${it.name}") }
                                .onFailure { onToast(it.message ?: "Split failed.") }
                        }
                    }
                ) { Text("Extract") }
            },
            dismissButton = { TextButton(onClick = { activeToolDialog = null }) { Text("Cancel") } }
        )
    }

    // Compress Dialog
    if (activeToolDialog == "compress") {
        var selectedFile by remember { mutableStateOf(pdfFiles.firstOrNull()) }
        var level by remember { mutableStateOf(PdfCompressionLevel.BALANCED) }
        AlertDialog(
            onDismissRequest = { activeToolDialog = null },
            title = { Text("Compress PDF") },
            text = {
                if (pdfFiles.isEmpty()) {
                    Text("No PDF files available in workspace.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        pdfFiles.take(5).forEach { f ->
                            FilterChip(selected = selectedFile == f, onClick = { selectedFile = f }, label = { Text("${f.name} (${Formatters.formatBytes(f.sizeBytes)})", maxLines = 1) })
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Compression Preset", style = MaterialTheme.typography.titleSmall)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            PdfCompressionLevel.entries.forEach { preset ->
                                FilterChip(selected = level == preset, onClick = { level = preset }, label = { Text(preset.label) })
                            }
                        }
                        Text(level.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = selectedFile != null,
                    onClick = {
                        val target = selectedFile ?: return@Button
                        activeToolDialog = null
                        scope.launch {
                            isBusy = true
                            val res = withContext(Dispatchers.IO) {
                                val src = repository.workspace.resolveLocalFile(target.uriString) ?: error("File not found")
                                val out = repository.workspace.createUniqueFile("PDFs", "${target.name.substringBeforeLast('.')}_compressed.pdf")
                                PdfEngine.compressPdf(src, level, out)
                            }
                            isBusy = false
                            res.onSuccess {
                                compressionReport = it
                                onRefreshWorkspace()
                                onToast("Saved ${it.outputName}")
                            }.onFailure { onToast(it.message ?: "Compression failed.") }
                        }
                    }
                ) { Text("Compress") }
            },
            dismissButton = { TextButton(onClick = { activeToolDialog = null }) { Text("Cancel") } }
        )
    }

    // PDF to Images Dialog
    if (activeToolDialog == "pdf2img") {
        var selectedFile by remember { mutableStateOf(pdfFiles.firstOrNull()) }
        AlertDialog(
            onDismissRequest = { activeToolDialog = null },
            title = { Text("Export PDF Pages to PNG") },
            text = {
                if (pdfFiles.isEmpty()) {
                    Text("No PDF files available.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        pdfFiles.take(6).forEach { f ->
                            FilterChip(selected = selectedFile == f, onClick = { selectedFile = f }, label = { Text(f.name, maxLines = 1) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = selectedFile != null,
                    onClick = {
                        val target = selectedFile ?: return@Button
                        activeToolDialog = null
                        scope.launch {
                            isBusy = true
                            val res = withContext(Dispatchers.IO) {
                                val src = repository.workspace.resolveLocalFile(target.uriString) ?: error("File not found")
                                val baseName = target.name.substringBeforeLast('.')
                                val outDir = File(repository.workspace.folderFile("PDFs"), "${baseName}_images")
                                PdfEngine.exportPagesToImages(src, outDir, baseName)
                            }
                            isBusy = false
                            res.onSuccess { list ->
                                onRefreshWorkspace()
                                onToast("Exported ${list.size} PNG image(s)")
                            }.onFailure { onToast(it.message ?: "Export failed.") }
                        }
                    }
                ) { Text("Export PNGs") }
            },
            dismissButton = { TextButton(onClick = { activeToolDialog = null }) { Text("Cancel") } }
        )
    }

    // Watermark Dialog
    if (activeToolDialog == "watermark") {
        var selectedFile by remember { mutableStateOf(pdfFiles.firstOrNull()) }
        var watermarkText by remember { mutableStateOf("CONFIDENTIAL") }
        var addNumbers by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { activeToolDialog = null },
            title = { Text("Watermark & Page Numbers") },
            text = {
                if (pdfFiles.isEmpty()) {
                    Text("No PDF files available in workspace.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        pdfFiles.take(5).forEach { f ->
                            FilterChip(selected = selectedFile == f, onClick = { selectedFile = f }, label = { Text(f.name, maxLines = 1) })
                        }
                        OutlinedTextField(
                            value = watermarkText,
                            onValueChange = { watermarkText = it },
                            label = { Text("Watermark text (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                            Text("Add page numbers (1 / N)")
                            Switch(checked = addNumbers, onCheckedChange = { addNumbers = it })
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = selectedFile != null,
                    onClick = {
                        val target = selectedFile ?: return@Button
                        activeToolDialog = null
                        scope.launch {
                            isBusy = true
                            val res = withContext(Dispatchers.IO) {
                                val src = repository.workspace.resolveLocalFile(target.uriString) ?: error("File not found")
                                val out = repository.workspace.createUniqueFile("PDFs", "${target.name.substringBeforeLast('.')}_stamped.pdf")
                                PdfEngine.addWatermarkAndPageNumbers(src, watermarkText, addNumbers, out)
                            }
                            isBusy = false
                            res.onSuccess { onRefreshWorkspace(); onToast("Saved ${it.name}") }
                                .onFailure { onToast(it.message ?: "Failed to stamp PDF.") }
                        }
                    }
                ) { Text("Apply") }
            },
            dismissButton = { TextButton(onClick = { activeToolDialog = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun PdfToolCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).testTag(testTag),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = title, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun parsePageRanges(spec: String): List<Int> {
    val result = mutableListOf<Int>()
    spec.split(",").forEach { part ->
        val p = part.trim()
        if ("-" in p) {
            val bounds = p.split("-")
            val a = bounds.getOrNull(0)?.trim()?.toIntOrNull()
            val b = bounds.getOrNull(1)?.trim()?.toIntOrNull()
            if (a != null && b != null && a <= b) {
                for (i in a..b) result += (i - 1).coerceAtLeast(0)
            }
        } else {
            p.toIntOrNull()?.let { result += (it - 1).coerceAtLeast(0) }
        }
    }
    return result.ifEmpty { listOf(0) }
}
