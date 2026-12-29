package com.example.features.create

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.common.FileItem
import com.example.core.common.TextPromptDialog
import com.example.core.common.UniFilesMainViewModel
import com.example.ui.theme.FormatExcel
import com.example.ui.theme.FormatPdf
import com.example.ui.theme.FormatPowerPoint
import com.example.ui.theme.FormatText
import com.example.ui.theme.FormatWord

@Composable
fun CreateHubScreen(
    viewModel: UniFilesMainViewModel,
    onDocumentCreated: (FileItem) -> Unit,
    onOpenScanner: () -> Unit,
    onOpenPdfToolkit: () -> Unit,
    onOpenAiAssistant: () -> Unit,
    modifier: Modifier = Modifier
) {
    var createType by remember { mutableStateOf<String?>(null) }
    var showFolderDialog by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            viewModel.importUri(uri, "Downloads") { imported ->
                onDocumentCreated(imported)
            }
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "Create",
                style = MaterialTheme.typography.headlineLarge
            )
            Text(
                text = "Author Office files, PDFs, or scan paper documents directly on your device.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        // Architectural Hero Banner (bundled generated image via Coil AsyncImage)
        item {
            val previewPainter = if (LocalInspectionMode.current) {
                painterResource(R.drawable.img_create_hub_banner_1798521638989)
            } else null

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 7.5f)
                    .clip(RoundedCornerShape(12.dp))
            ) {
                AsyncImage(
                    model = R.drawable.img_create_hub_banner_1798521638989,
                    contentDescription = "UniFiles document workspace banner",
                    placeholder = previewPainter,
                    error = previewPainter,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xD90D1B2A), Color(0x400D1B2A))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(16.dp)
                ) {
                    Text(
                        text = "OOXML & PDF Studio",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    Text(
                        text = "Real .docx, .xlsx, .pptx, and .pdf files — saved locally & offline-ready.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFCBD5E1)
                    )
                }
            }
        }

        item {
            Text(
                text = "New Document",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CreateOptionCard(
                    title = "Word",
                    ext = ".DOCX",
                    subtitle = "Formatted document",
                    accent = FormatWord,
                    icon = Icons.Outlined.Description,
                    onClick = { createType = "docx" },
                    modifier = Modifier.weight(1f).testTag("create_word_card")
                )
                CreateOptionCard(
                    title = "Excel",
                    ext = ".XLSX",
                    subtitle = "Sheets & formulas",
                    accent = FormatExcel,
                    icon = Icons.Outlined.TableChart,
                    onClick = { createType = "xlsx" },
                    modifier = Modifier.weight(1f).testTag("create_excel_card")
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CreateOptionCard(
                    title = "PowerPoint",
                    ext = ".PPTX",
                    subtitle = "Slides & deck",
                    accent = FormatPowerPoint,
                    icon = Icons.Outlined.Slideshow,
                    onClick = { createType = "pptx" },
                    modifier = Modifier.weight(1f).testTag("create_pptx_card")
                )
                CreateOptionCard(
                    title = "PDF",
                    ext = ".PDF",
                    subtitle = "Annotated report",
                    accent = FormatPdf,
                    icon = Icons.Outlined.PictureAsPdf,
                    onClick = { createType = "pdf" },
                    modifier = Modifier.weight(1f).testTag("create_pdf_card")
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CreateOptionCard(
                    title = "Text Note",
                    ext = ".TXT",
                    subtitle = "Plain UTF-8 file",
                    accent = FormatText,
                    icon = Icons.Outlined.NoteAdd,
                    onClick = { createType = "txt" },
                    modifier = Modifier.weight(1f)
                )
                CreateOptionCard(
                    title = "New Folder",
                    ext = "DIR",
                    subtitle = "Organize workspace",
                    accent = MaterialTheme.colorScheme.primary,
                    icon = Icons.Outlined.CreateNewFolder,
                    onClick = { showFolderDialog = true },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Text(
                text = "Capture & Utilities",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        item {
            UtilityRowCard("Scan Document & OCR", "Capture pages with camera or gallery and convert to PDF", Icons.Outlined.DocumentScanner, onOpenScanner)
            Spacer(modifier = Modifier.height(8.dp))
            UtilityRowCard("PDF Toolkit", "Merge, split, compress, watermark & paginate PDFs", Icons.Outlined.PictureAsPdf, onOpenPdfToolkit)
            Spacer(modifier = Modifier.height(8.dp))
            UtilityRowCard("Import from Device", "Copy any document into your UniFiles workspace", Icons.Outlined.UploadFile) {
                importLauncher.launch(arrayOf("*/*"))
            }
            Spacer(modifier = Modifier.height(8.dp))
            UtilityRowCard("AI Document Assistant", "Summarize, draft outlines, or generate Excel formulas", Icons.Outlined.AutoAwesome, onOpenAiAssistant)
        }
    }

    createType?.let { type ->
        val label = when (type) {
            "docx" -> "Word Document"
            "xlsx" -> "Excel Spreadsheet"
            "pptx" -> "PowerPoint Deck"
            "pdf" -> "PDF Document"
            else -> "Text File"
        }
        TextPromptDialog(
            title = "New $label",
            label = "Document title",
            initialValue = "Untitled_$label".replace(" ", "_"),
            confirmLabel = "Create & Open",
            onDismiss = { createType = null },
            onConfirm = { title ->
                createType = null
                viewModel.createDocumentAndOpen(type, title, onDocumentCreated)
            }
        )
    }

    if (showFolderDialog) {
        TextPromptDialog(
            title = "Create Folder",
            label = "Folder name",
            confirmLabel = "Create",
            onDismiss = { showFolderDialog = false },
            onConfirm = { name ->
                showFolderDialog = false
                viewModel.createFolder(name)
            }
        )
    }
}

@Composable
private fun CreateOptionCard(
    title: String,
    ext: String,
    subtitle: String,
    accent: Color,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(19.dp))
                }
                Text(
                    text = ext,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun UtilityRowCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = title, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
