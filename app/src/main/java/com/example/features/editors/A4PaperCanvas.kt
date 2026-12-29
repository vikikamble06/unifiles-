package com.example.features.editors

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.common.BlockAlignment
import com.example.core.common.Formatters
import com.example.core.common.WordBlock
import com.example.core.common.WordBlockType
import com.example.core.common.WordDocumentModel
import com.example.core.storage.OoxmlPptxEngine

/**
 * Genuine paginated A4 / A3 / Letter / Legal document canvas maintaining true paper aspect ratio,
 * visible page boundaries, margins, headers, footers, page numbers, watermarks, embedded images,
 * styled tables, and per-run rich text formatting.
 */
@Composable
fun A4PaperCanvas(
    doc: WordDocumentModel,
    activeBlockId: String?,
    zoomLevel: Float = 1.0f,
    readOnly: Boolean = false,
    onSelectBlock: (String) -> Unit,
    onUpdateBlockText: (String, String) -> Unit,
    onUpdateTableCells: (String, List<List<String>>) -> Unit,
    onRemoveBlock: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val baseAspect = doc.paperSize.aspectRatioPortrait
    val paperAspectRatio = if (doc.isLandscape) 1f / baseAspect else baseAspect
    val pageBg = remember(doc.pageBackgroundHex) {
        Formatters.parseColorSafe(doc.pageBackgroundHex, Color.White)
    }
    val pageBorder = doc.pageBorderHex?.let { Formatters.parseColorSafe(it, Color(0xFFCBD5E1)) }

    // Smart pagination honoring explicit PAGE_BREAK blocks and rough vertical budget
    val pages = remember(doc.blocks, doc.isLandscape, doc.paperSize) {
        val maxWeight = if (doc.isLandscape) 18f else 26f
        val result = mutableListOf<MutableList<WordBlock>>()
        var current = mutableListOf<WordBlock>()
        var used = 0f

        doc.blocks.forEach { block ->
            if (block.type == WordBlockType.PAGE_BREAK) {
                if (current.isNotEmpty()) {
                    result.add(current)
                    current = mutableListOf()
                    used = 0f
                }
                return@forEach
            }
            val weight = when (block.type) {
                WordBlockType.HEADING_1 -> 2.4f
                WordBlockType.HEADING_2 -> 2.0f
                WordBlockType.HEADING_3 -> 1.7f
                WordBlockType.IMAGE -> (8f / block.imageAspectRatio.coerceIn(0.6f, 2.5f)).coerceIn(4f, 12f)
                WordBlockType.TABLE -> (block.tableRows.size * 1.6f).coerceIn(2f, 18f)
                else -> (1.1f + (block.text.length / 72f) * 0.9f).coerceIn(1.1f, 12f)
            }
            if (current.isNotEmpty() && used + weight > maxWeight) {
                result.add(current)
                current = mutableListOf()
                used = 0f
            }
            current.add(block)
            used += weight
        }
        if (current.isNotEmpty() || result.isEmpty()) result.add(current)
        result
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF141520))
            .padding(vertical = 16.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        itemsIndexed(pages) { pageIdx, pageBlocks ->
            Surface(
                shape = RoundedCornerShape(3.dp),
                color = pageBg,
                shadowElevation = 10.dp,
                border = BorderStroke(if (pageBorder != null) 1.5.dp else 0.75.dp, pageBorder ?: Color(0xFFCBD5E1)),
                modifier = Modifier
                    .fillMaxWidth((0.96f * zoomLevel).coerceIn(0.65f, 1.4f))
                    .aspectRatio(paperAspectRatio)
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Watermark overlay
                    if (doc.watermarkText.isNotBlank()) {
                        Text(
                            text = doc.watermarkText,
                            fontSize = 36.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0x1F64748B),
                            modifier = Modifier
                                .align(Alignment.Center)
                                .rotate(-35f)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(
                                horizontal = doc.marginDp.dp,
                                vertical = (doc.marginDp * 0.85f).dp
                            )
                    ) {
                        // Header Area
                        if (doc.headerText.isNotBlank()) {
                            Text(
                                text = doc.headerText,
                                fontSize = 9.sp,
                                color = Color(0xFF64748B),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)
                            )
                            HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFE2E8F0))
                            Spacer(modifier = Modifier.height(6.dp))
                        }

                        // Page Content Area
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            pageBlocks.forEachIndexed { localIdx, block ->
                                val isActive = block.id == activeBlockId

                                when (block.type) {
                                    WordBlockType.IMAGE -> {
                                        val bmp = remember(block.imageBytes) {
                                            block.imageBytes?.let { bytes ->
                                                OoxmlPptxEngine.decodeBitmapSampled(bytes, 900, 900)?.asImageBitmap()
                                            }
                                        }
                                        if (bmp != null) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable { onSelectBlock(block.id) }
                                                    .then(if (isActive && !readOnly) Modifier.border(1.5.dp, Color(0xFF6E73FF)) else Modifier),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Image(
                                                    bitmap = bmp,
                                                    contentDescription = "Document image",
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier
                                                        .fillMaxWidth(block.imageWidthFraction.coerceIn(0.2f, 1f))
                                                        .aspectRatio(block.imageAspectRatio.coerceIn(0.4f, 3.5f))
                                                )
                                                if (isActive && !readOnly) {
                                                    IconButton(
                                                        onClick = { onRemoveBlock(block.id) },
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .size(24.dp)
                                                            .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                                                    ) {
                                                        Icon(Icons.Outlined.DeleteOutline, "Delete image", tint = Color.White, modifier = Modifier.size(15.dp))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    WordBlockType.TABLE -> {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 3.dp)
                                                .border(
                                                    if (isActive && !readOnly) 1.5.dp else 0.75.dp,
                                                    if (isActive && !readOnly) Color(0xFF6E73FF) else Color(0xFFCBD5E1),
                                                    RoundedCornerShape(2.dp)
                                                )
                                                .clickable { onSelectBlock(block.id) }
                                        ) {
                                            block.tableRows.forEachIndexed { rIdx, row ->
                                                Row(modifier = Modifier.fillMaxWidth()) {
                                                    row.forEachIndexed { cIdx, cellText ->
                                                        val styled = block.styledTableRows.getOrNull(rIdx)?.getOrNull(cIdx)
                                                        val cellBg = styled?.bgHex?.let { Formatters.parseColorSafe(it, Color.White) }
                                                            ?: if (rIdx == 0) Color(0xFFE2E8F0) else Color.White
                                                        val bCol = Formatters.parseColorSafe(styled?.borderColorHex, Color(0xFFCBD5E1))
                                                        Box(
                                                            modifier = Modifier
                                                                .weight(block.tableColWeights.getOrElse(cIdx) { 1f }.coerceAtLeast(0.5f))
                                                                .background(cellBg)
                                                                .border(0.5.dp, bCol)
                                                                .padding(horizontal = 5.dp, vertical = 4.dp)
                                                        ) {
                                                            val cellStyle = TextStyle(
                                                                color = Formatters.parseColorSafe(styled?.colorHex, Color(0xFF111827)),
                                                                fontSize = 10.sp,
                                                                fontWeight = if (rIdx == 0 || styled?.bold == true) FontWeight.Bold else FontWeight.Normal
                                                            )
                                                            if (readOnly) {
                                                                Text(text = cellText, style = cellStyle)
                                                            } else {
                                                                BasicTextField(
                                                                    value = cellText,
                                                                    onValueChange = { updated ->
                                                                        val newRows = block.tableRows.mapIndexed { ri, rv ->
                                                                            if (ri != rIdx) rv else rv.mapIndexed { ci, cv ->
                                                                                if (ci == cIdx) updated else cv
                                                                            }
                                                                        }
                                                                        onUpdateTableCells(block.id, newRows)
                                                                    },
                                                                    textStyle = cellStyle,
                                                                    modifier = Modifier.fillMaxWidth()
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    else -> {
                                        val shadingBg = when {
                                            !block.highlightHex.isNullOrBlank() -> Formatters.parseColorSafe(block.highlightHex, Color(0xFFFEF9C3))
                                            !block.shadingHex.isNullOrBlank() -> Formatters.parseColorSafe(block.shadingHex, Color.Transparent)
                                            else -> Color.Transparent
                                        }
                                        val pBorder = block.borderHex?.let { Formatters.parseColorSafe(it, Color(0xFFCBD5E1)) }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(
                                                    start = block.indentLeftDp.coerceIn(0f, 36f).dp,
                                                    top = block.spaceBeforeDp.coerceIn(0f, 12f).dp,
                                                    bottom = (block.spaceAfterDp * 0.4f).coerceIn(0f, 8f).dp
                                                )
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(shadingBg)
                                                    .border(
                                                        if (isActive && !readOnly) 1.dp else 0.dp,
                                                        if (isActive && !readOnly) Color(0xFF8185FF) else Color.Transparent,
                                                        RoundedCornerShape(2.dp)
                                                    )
                                                    .clickable { onSelectBlock(block.id) }
                                                    .padding(horizontal = 2.dp, vertical = 1.dp),
                                                verticalAlignment = Alignment.Top
                                            ) {
                                                if (block.type == WordBlockType.BULLET) {
                                                    Text("•  ", color = Color(0xFF111827), fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                                } else if (block.type == WordBlockType.NUMBERED) {
                                                    Text("${block.listNumber}. ", color = Color(0xFF111827), fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                                                }

                                                val dec = when {
                                                    block.underline && block.strikethrough -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                                                    block.underline -> TextDecoration.Underline
                                                    block.strikethrough -> TextDecoration.LineThrough
                                                    else -> TextDecoration.None
                                                }
                                                val fontFam = when {
                                                    block.fontFamily.contains("serif", true) || block.fontFamily.contains("times", true) -> FontFamily.Serif
                                                    block.fontFamily.contains("mono", true) || block.fontFamily.contains("courier", true) -> FontFamily.Monospace
                                                    else -> FontFamily.Default
                                                }
                                                val effectiveSize = when (block.type) {
                                                    WordBlockType.HEADING_1 -> 18.sp
                                                    WordBlockType.HEADING_2 -> 14.5.sp
                                                    WordBlockType.HEADING_3 -> 12.5.sp
                                                    else -> block.fontSizeSp.coerceIn(8, 28).sp
                                                }
                                                val baseShift = when {
                                                    block.superscript -> BaselineShift.Superscript
                                                    block.subscript -> BaselineShift.Subscript
                                                    else -> BaselineShift.None
                                                }
                                                val align = when (block.alignment) {
                                                    BlockAlignment.CENTER -> TextAlign.Center
                                                    BlockAlignment.RIGHT -> TextAlign.End
                                                    BlockAlignment.JUSTIFY -> TextAlign.Justify
                                                    BlockAlignment.LEFT -> TextAlign.Start
                                                }
                                                val style = TextStyle(
                                                    color = Formatters.parseColorSafe(block.colorHex, Color(0xFF111827)),
                                                    fontSize = effectiveSize,
                                                    fontFamily = fontFam,
                                                    fontWeight = if (block.bold || block.type in setOf(WordBlockType.HEADING_1, WordBlockType.HEADING_2)) FontWeight.Bold else FontWeight.Normal,
                                                    fontStyle = if (block.italic) FontStyle.Italic else FontStyle.Normal,
                                                    textDecoration = dec,
                                                    baselineShift = baseShift,
                                                    textAlign = align,
                                                    lineHeight = (effectiveSize.value * block.lineSpacing.coerceIn(1f, 2.2f)).sp
                                                )

                                                Box(modifier = Modifier.weight(1f)) {
                                                    if (readOnly && block.runs.isNotEmpty()) {
                                                        val rich = buildAnnotatedString {
                                                            block.runs.forEach { r ->
                                                                val rDec = when {
                                                                    r.underline && r.strikethrough -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                                                                    r.underline -> TextDecoration.Underline
                                                                    r.strikethrough -> TextDecoration.LineThrough
                                                                    else -> TextDecoration.None
                                                                }
                                                                withStyle(
                                                                    SpanStyle(
                                                                        color = Formatters.parseColorSafe(r.colorHex, Color(0xFF111827)),
                                                                        fontSize = r.fontSizeSp.coerceIn(8, 28).sp,
                                                                        fontWeight = if (r.bold) FontWeight.Bold else FontWeight.Normal,
                                                                        fontStyle = if (r.italic) FontStyle.Italic else FontStyle.Normal,
                                                                        textDecoration = rDec,
                                                                        background = r.highlightHex?.let { Formatters.parseColorSafe(it, Color(0xFFFEF08A)) } ?: Color.Transparent
                                                                    )
                                                                ) {
                                                                    append(r.text)
                                                                }
                                                            }
                                                        }
                                                        Text(text = rich, textAlign = align, modifier = Modifier.fillMaxWidth())
                                                    } else {
                                                        if (block.text.isEmpty() && !readOnly) {
                                                            Text(
                                                                text = if (pageIdx == 0 && localIdx == 0) "Start typing your document…" else "Paragraph…",
                                                                style = style.copy(color = Color(0xFF94A3B8))
                                                            )
                                                        }
                                                        BasicTextField(
                                                            value = block.text,
                                                            onValueChange = { if (!readOnly) onUpdateBlockText(block.id, it) },
                                                            readOnly = readOnly,
                                                            textStyle = style,
                                                            cursorBrush = SolidColor(Color(0xFF6E73FF)),
                                                            modifier = Modifier.fillMaxWidth()
                                                        )
                                                    }
                                                }

                                                if (isActive && !readOnly && doc.blocks.size > 1) {
                                                    IconButton(
                                                        onClick = { onRemoveBlock(block.id) },
                                                        modifier = Modifier.size(18.dp)
                                                    ) {
                                                        Icon(Icons.Outlined.DeleteOutline, "Remove", tint = Color(0xFF94A3B8), modifier = Modifier.size(14.dp))
                                                    }
                                                }
                                            }
                                            if (pBorder != null) {
                                                HorizontalDivider(thickness = 1.dp, color = pBorder)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Footer Area & Page Number
                        HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFE2E8F0))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 5.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = doc.footerText.ifBlank { doc.paperSize.label },
                                fontSize = 8.5.sp,
                                color = Color(0xFF94A3B8)
                            )
                            if (doc.showPageNumbers) {
                                Text(
                                    text = "Page ${pageIdx + 1} of ${pages.size}",
                                    fontSize = 8.5.sp,
                                    color = Color(0xFF64748B),
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
