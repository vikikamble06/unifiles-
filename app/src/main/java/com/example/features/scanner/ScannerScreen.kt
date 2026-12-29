package com.example.features.scanner

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.FilterBAndW
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.core.common.EmptyStatePanel
import com.example.core.common.FileItem
import com.example.core.common.ScannedPage
import com.example.core.common.TextPromptDialog
import com.example.core.storage.PdfEngine
import com.example.data.repository.UniFilesRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
fun ScannerScreen(
    repository: UniFilesRepository,
    onBack: () -> Unit,
    onSavedPdf: (FileItem) -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pages = remember { mutableStateListOf<ScannedPage>() }
    var pendingPhotoPath by remember { mutableStateOf<String?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    var showSaveDialog by remember { mutableStateOf(false) }
    var showOcrConsent by remember { mutableStateOf(false) }
    var ocrResultText by remember { mutableStateOf<String?>(null) }

    val takePictureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val path = pendingPhotoPath
        if (success && path != null && File(path).exists()) {
            pages.add(ScannedPage(id = UUID.randomUUID().toString(), imagePath = path))
        }
    }

    fun launchCamera() {
        val dir = File(context.cacheDir, "scans").apply { mkdirs() }
        val file = File(dir, "scan_${System.currentTimeMillis()}.jpg")
        pendingPhotoPath = file.path
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        takePictureLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else onToast("Camera permission denied. You can still import photos from Gallery.")
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(maxItems = 15)) { uris ->
        scope.launch {
            uris.forEachIndexed { idx, uri ->
                val savedPath = withContext(Dispatchers.IO) {
                    val dir = File(context.cacheDir, "scans").apply { mkdirs() }
                    val file = File(dir, "pick_${System.currentTimeMillis()}_$idx.jpg")
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        file.outputStream().use { input.copyTo(it) }
                    }
                    if (file.exists() && file.length() > 0L) file.path else null
                }
                if (savedPath != null) pages.add(ScannedPage(id = UUID.randomUUID().toString(), imagePath = savedPath))
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
            Column(modifier = Modifier.weight(1f)) {
                Text("Document Scanner", style = MaterialTheme.typography.headlineMedium)
                Text("${pages.size} page(s) queued", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (pages.isNotEmpty()) {
                IconButton(onClick = { showOcrConsent = true }) {
                    Icon(Icons.Outlined.AutoAwesome, "Extract OCR text", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        if (isBusy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    if (granted) launchCamera() else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Outlined.CameraAlt, null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Capture")
            }
            OutlinedButton(
                onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Outlined.PhotoLibrary, null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Gallery")
            }
        }

        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outlineVariant)

        if (pages.isEmpty()) {
            EmptyStatePanel(
                icon = Icons.Outlined.DocumentScanner,
                title = "Ready to scan",
                body = "Capture pages using your camera or select photos to adjust contrast, rotate, run Gemini OCR, and export a clean multi-page PDF."
            )
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(pages.size) { index ->
                    val page = pages[index]
                    val bmp = remember(page.imagePath) { BitmapFactory.decodeFile(page.imagePath) }
                    val cm = remember(page.grayscale, page.brightness, page.contrast) {
                        ColorMatrix().apply {
                            val c = page.contrast
                            val t = (-0.5f * c + 0.5f) * 255f + page.brightness
                            setToSaturation(if (page.grayscale) 0f else 1f)
                            val adj = ColorMatrix(
                                floatArrayOf(
                                    c, 0f, 0f, 0f, t,
                                    0f, c, 0f, 0f, t,
                                    0f, 0f, c, 0f, t,
                                    0f, 0f, 0f, 1f, 0f
                                )
                            )
                            timesAssign(adj)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Page ${index + 1}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                                Row {
                                    IconButton(onClick = { pages[index] = page.copy(rotationDegrees = (page.rotationDegrees + 90) % 360) }) {
                                        Icon(Icons.Outlined.RotateRight, "Rotate")
                                    }
                                    IconButton(onClick = { pages[index] = page.copy(grayscale = !page.grayscale) }) {
                                        Icon(Icons.Outlined.FilterBAndW, "Grayscale", tint = if (page.grayscale) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                                    }
                                    IconButton(onClick = { pages.removeAt(index) }) {
                                        Icon(Icons.Outlined.DeleteOutline, "Remove page", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                            if (bmp != null) {
                                Box(
                                    modifier = Modifier.fillMaxWidth().aspectRatio(3f / 4f).background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Scanned page ${index + 1}",
                                        contentScale = ContentScale.Fit,
                                        colorFilter = ColorFilter.colorMatrix(cm),
                                        modifier = Modifier.fillMaxSize().graphicsLayer(rotationZ = page.rotationDegrees.toFloat())
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text("Contrast", style = MaterialTheme.typography.labelSmall)
                            Slider(
                                value = page.contrast,
                                onValueChange = { pages[index] = page.copy(contrast = it) },
                                valueRange = 0.7f..1.8f
                            )
                        }
                    }
                }
            }
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(onClick = { showOcrConsent = true }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.AutoAwesome, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Run OCR")
                    }
                    Button(onClick = { showSaveDialog = true }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Outlined.PictureAsPdf, null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Save PDF")
                    }
                }
            }
        }
    }

    if (showSaveDialog) {
        TextPromptDialog(
            title = "Save Scanned PDF",
            label = "PDF filename",
            initialValue = "Scan_${System.currentTimeMillis() % 10000}",
            confirmLabel = "Save",
            onDismiss = { showSaveDialog = false },
            onConfirm = { name ->
                showSaveDialog = false
                scope.launch {
                    isBusy = true
                    val res = withContext(Dispatchers.IO) {
                        val file = repository.workspace.createUniqueFile("Scans", "${name.removeSuffix(".pdf")}.pdf")
                        PdfEngine.scannedPagesToPdf(pages.toList(), file)
                    }
                    isBusy = false
                    res.onSuccess { pdf ->
                        onToast("Saved ${pdf.name} to Scans")
                        repository.getFileItem(Uri.fromFile(pdf).toString())?.let(onSavedPdf)
                    }.onFailure {
                        onToast(it.message ?: "Failed to save scanned PDF.")
                    }
                }
            }
        )
    }

    if (showOcrConsent) {
        AlertDialog(
            onDismissRequest = { showOcrConsent = false },
            title = { Text("Run Gemini OCR on Page 1?") },
            text = { Text("Your selected scan image will be sent securely via Firebase AI Logic to extract text. Nothing is uploaded without your confirmation.") },
            confirmButton = {
                Button(onClick = {
                    showOcrConsent = false
                    val first = pages.firstOrNull() ?: return@Button
                    scope.launch {
                        isBusy = true
                        val bmp = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(first.imagePath) }
                        if (bmp != null) {
                            repository.gemini.extractOcrText(bmp)
                                .onSuccess { ocrResultText = it }
                                .onFailure { onToast(it.localizedMessage ?: "OCR failed.") }
                        }
                        isBusy = false
                    }
                }) { Text("Extract Text") }
            },
            dismissButton = { TextButton(onClick = { showOcrConsent = false }) { Text("Cancel") } }
        )
    }

    ocrResultText?.let { extracted ->
        AlertDialog(
            onDismissRequest = { ocrResultText = null },
            title = { Text("Extracted OCR Text") },
            text = { Text(extracted.ifBlank { "No readable text detected." }, style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        repository.createTextFile("Scans", "OCR_${System.currentTimeMillis() % 10000}", extracted)
                            .onSuccess { onToast("Saved ${it.name} to Scans") }
                    }
                    ocrResultText = null
                }) { Text("Save as .TXT") }
            },
            dismissButton = { TextButton(onClick = { ocrResultText = null }) { Text("Close") } }
        )
    }
}
