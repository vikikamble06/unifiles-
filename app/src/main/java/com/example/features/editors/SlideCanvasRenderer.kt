package com.example.features.editors

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.common.BlockAlignment
import com.example.core.common.CellVAlign
import com.example.core.common.Formatters
import com.example.core.common.SheetChartData
import com.example.core.common.SlideElement
import com.example.core.common.SlideElementType
import com.example.core.common.SlideModel
import com.example.core.storage.OoxmlPptxEngine
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Full-fidelity PowerPoint slide renderer using EXACT source slide point dimensions
 * (`slideWidthPt`, e.g. 960pt for 16:9, 720pt for 4:3, or custom dimensions) and
 * density-locked text scaling (immune to OS accessibility font scale blowing up text boxes).
 */
@Composable
fun SlideCanvasView(
    slide: SlideModel,
    aspectRatio: Float = 16f / 9f,
    slideWidthPt: Float = 960f,
    selectedElementId: String? = null,
    isThumbnail: Boolean = false,
    onElementClick: ((SlideElement) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val bgPrimary = remember(slide.backgroundHex, slide.theme) {
        Formatters.parseColorSafe(slide.backgroundHex ?: slide.theme.bgHex, Color.White)
    }
    val bgGradEnd = remember(slide.backgroundGradientEndHex) {
        slide.backgroundGradientEndHex?.let { Formatters.parseColorSafe(it, bgPrimary) }
    }
    val bgBitmap = remember(slide.backgroundImageBytes, isThumbnail) {
        slide.backgroundImageBytes?.let { bytes ->
            val target = if (isThumbnail) 240 else 1080
            OoxmlPptxEngine.decodeBitmapSampled(bytes, target, (target / aspectRatio).toInt().coerceAtLeast(120))?.asImageBitmap()
        }
    }
    val density = LocalDensity.current
    val safeSlideWidthPt = slideWidthPt.coerceIn(200f, 3000f)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio.coerceIn(0.6f, 3.0f)),
        color = bgPrimary,
        shape = RoundedCornerShape(if (isThumbnail) 6.dp else 4.dp),
        shadowElevation = if (isThumbnail) 1.dp else 4.dp
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (bgGradEnd != null) {
                        Modifier.background(Brush.linearGradient(listOf(bgPrimary, bgGradEnd)))
                    } else Modifier.background(bgPrimary)
                )
        ) {
            val canvasW = maxWidth
            val canvasH = maxHeight
            // EXACT scale factor converting source PowerPoint points -> rendered dp
            // Fixes the +33% overflow caused by assuming every slide was 720pt wide.
            val ptToDp = (canvasW.value / safeSlideWidthPt).coerceIn(0.05f, 3.0f)

            // Converts source point size to density-locked TextUnit so Android system fontScale
            // never expands text beyond its exact PowerPoint text box geometry.
            fun ptToExactSp(pt: Float): TextUnit = with(density) {
                (pt * ptToDp).coerceAtLeast(1.2f).dp.toSp()
            }

            if (bgBitmap != null) {
                Image(
                    bitmap = bgBitmap,
                    contentDescription = "Slide background",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (slide.hasRawFidelityLayout && slide.elements.isNotEmpty()) {
                slide.elements.forEach { el ->
                    val elX = canvasW * el.x
                    val elY = canvasH * el.y
                    val elW = (canvasW * el.width).coerceAtLeast(2.dp)
                    val elH = (canvasH * el.height).coerceAtLeast(2.dp)
                    val isSelected = selectedElementId != null && selectedElementId == el.id

                    Box(
                        modifier = Modifier
                            .offset(x = elX, y = elY)
                            .size(width = elW, height = elH)
                            .graphicsLayer {
                                rotationZ = el.rotationDeg
                                scaleX = if (el.flipH) -1f else 1f
                                scaleY = if (el.flipV) -1f else 1f
                            }
                            .then(
                                if (isSelected && !isThumbnail) {
                                    Modifier.border(1.5.dp, Color(0xFF6E73FF))
                                } else Modifier
                            )
                            .then(
                                if (onElementClick != null && !isThumbnail) {
                                    Modifier.clickable { onElementClick(el) }
                                } else Modifier
                            )
                    ) {
                        when (el.type) {
                            SlideElementType.IMAGE -> SlideImageElement(el, isThumbnail)
                            SlideElementType.TABLE -> SlideTableElement(el, ptToDp, ::ptToExactSp, isThumbnail)
                            SlideElementType.CHART -> el.chartData?.let { SlideChartElement(it, isThumbnail) }
                            SlideElementType.CONNECTOR -> SlideConnectorElement(el, ptToDp)
                            SlideElementType.SHAPE, SlideElementType.TEXT ->
                                SlideShapeAndTextElement(el, ptToDp, ::ptToExactSp, isThumbnail)
                        }
                    }
                }
            } else {
                val titleColor = Formatters.parseColorSafe(slide.theme.titleHex, Color.White)
                val bodyColor = Formatters.parseColorSafe(slide.theme.bodyHex, Color(0xFFCBD5E1))
                val accent = Formatters.parseColorSafe(slide.theme.accentHex, Color(0xFF6E73FF))
                Row(modifier = Modifier.fillMaxSize()) {
                    Box(modifier = Modifier.width((canvasW * 0.015f).coerceAtLeast(2.dp)).fillMaxHeight().background(accent))
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight().padding(canvasW * 0.06f),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = slide.title.ifBlank { "Slide Title" },
                            color = titleColor,
                            style = TextStyle(
                                fontSize = ptToExactSp(32f),
                                fontWeight = FontWeight.Bold,
                                lineHeight = ptToExactSp(38f),
                                platformStyle = PlatformTextStyle(includeFontPadding = false)
                            ),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (slide.body.isNotBlank() || !isThumbnail) {
                            Spacer(modifier = Modifier.height(canvasH * 0.04f))
                            Text(
                                text = slide.body.ifBlank { "Tap Edit to add bullets, images, shapes, or tables." },
                                color = bodyColor,
                                style = TextStyle(
                                    fontSize = ptToExactSp(17f),
                                    lineHeight = ptToExactSp(23f),
                                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                                ),
                                maxLines = 10,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (slide.accentShapeLabel.isNotBlank() && !isThumbnail) {
                            Spacer(modifier = Modifier.height(canvasH * 0.05f))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(accent)
                                    .padding(horizontal = (12f * ptToDp).dp, vertical = (5f * ptToDp).dp)
                            ) {
                                Text(
                                    text = slide.accentShapeLabel,
                                    color = Color.White,
                                    style = TextStyle(
                                        fontSize = ptToExactSp(13f),
                                        fontWeight = FontWeight.SemiBold,
                                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SlideImageElement(el: SlideElement, isThumbnail: Boolean) {
    val bmp = remember(el.imageBytes, isThumbnail) {
        el.imageBytes?.let { bytes ->
            val maxDim = if (isThumbnail) 160 else 1080
            OoxmlPptxEngine.decodeBitmapSampled(bytes, maxDim, maxDim)?.asImageBitmap()
        }
    }
    val clipShape = when {
        el.shapePreset.contains("ellipse", true) -> CircleShape
        el.shapePreset.contains("round", true) -> RoundedCornerShape(8.dp)
        else -> RectangleShape
    }
    if (bmp != null) {
        // ContentScale.Fit strictly preserves original image aspect ratio with zero stretching/cropping
        Image(
            bitmap = bmp,
            contentDescription = "Slide image",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().clip(clipShape)
        )
    }
}

@Composable
private fun SlideShapeAndTextElement(
    el: SlideElement,
    ptToDp: Float,
    ptToExactSp: (Float) -> TextUnit,
    isThumbnail: Boolean
) {
    val fill = el.fillHex?.let { Formatters.parseColorSafe(it, Color.Transparent).copy(alpha = el.fillAlpha.coerceIn(0f, 1f)) }
    val gradEnd = el.gradientEndHex?.let { Formatters.parseColorSafe(it, fill ?: Color.Transparent).copy(alpha = el.fillAlpha.coerceIn(0f, 1f)) }
    val stroke = el.strokeHex?.let { Formatters.parseColorSafe(it, Color.Transparent) }
    val strokeDp = (el.strokeWidthPt * ptToDp).coerceAtLeast(0.5f).dp
    val isComplexGeom = el.shapePreset in setOf("triangle", "diamond", "rightArrow", "leftArrow", "star5", "rtTriangle")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (el.hasShadow && !isThumbnail) Modifier.shadow(4.dp, RoundedCornerShape(6.dp)) else Modifier)
    ) {
        if (isComplexGeom) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val path = buildPresetPath(el.shapePreset, size.width, size.height)
                if (fill != null) {
                    if (gradEnd != null) drawPath(path, brush = Brush.linearGradient(listOf(fill, gradEnd)))
                    else drawPath(path, color = fill)
                }
                if (stroke != null) {
                    drawPath(path, color = stroke, style = Stroke(width = strokeDp.toPx()))
                }
            }
        } else {
            val shape = when {
                el.shapePreset.equals("ellipse", true) -> CircleShape
                el.shapePreset.contains("round", true) -> RoundedCornerShape((8f * ptToDp).coerceAtLeast(2f).dp)
                else -> RectangleShape
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .then(
                        when {
                            fill != null && gradEnd != null -> Modifier.background(Brush.linearGradient(listOf(fill, gradEnd)))
                            fill != null -> Modifier.background(fill)
                            else -> Modifier
                        }
                    )
                    .then(
                        if (stroke != null) Modifier.border(BorderStroke(strokeDp, stroke), shape) else Modifier
                    )
            )
        }

        if (el.paragraphs.isNotEmpty()) {
            val vAlign = when (el.verticalAlign) {
                CellVAlign.CENTER -> Arrangement.Center
                CellVAlign.BOTTOM -> Arrangement.Bottom
                CellVAlign.TOP -> Arrangement.Top
            }
            val padL = (el.padLeftPt * ptToDp).coerceAtLeast(0f).dp
            val padT = (el.padTopPt * ptToDp).coerceAtLeast(0f).dp
            val padR = (el.padRightPt * ptToDp).coerceAtLeast(0f).dp
            val padB = (el.padBottomPt * ptToDp).coerceAtLeast(0f).dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = padL, top = padT, end = padR, bottom = padB),
                verticalArrangement = vAlign
            ) {
                el.paragraphs.forEachIndexed { pIdx, para ->
                    val prefix = when {
                        !para.bulletChar.isNullOrBlank() -> "${para.bulletChar} "
                        para.isNumbered -> "${pIdx + 1}. "
                        else -> ""
                    }
                    val fontScale = el.autofitFontScale.coerceIn(0.45f, 1.0f)
                    val annotated = buildAnnotatedString {
                        if (prefix.isNotEmpty()) {
                            val firstRun = para.runs.firstOrNull()
                            withStyle(
                                SpanStyle(
                                    color = Formatters.parseColorSafe(firstRun?.colorHex, Color(0xFF111827)),
                                    fontSize = ptToExactSp((firstRun?.fontSizePt ?: 14f) * fontScale),
                                    fontWeight = if (firstRun?.bold == true) FontWeight.Bold else FontWeight.Normal
                                )
                            ) {
                                append(prefix)
                            }
                        }
                        para.runs.forEach { run ->
                            val dec = when {
                                run.underline && run.strike -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                                run.underline -> TextDecoration.Underline
                                run.strike -> TextDecoration.LineThrough
                                else -> TextDecoration.None
                            }
                            val fam = when {
                                run.fontFamily.contains("mono", true) || run.fontFamily.contains("courier", true) -> FontFamily.Monospace
                                run.fontFamily.contains("serif", true) || run.fontFamily.contains("times", true) -> FontFamily.Serif
                                else -> FontFamily.Default
                            }
                            withStyle(
                                SpanStyle(
                                    color = Formatters.parseColorSafe(run.colorHex, Color(0xFF111827)),
                                    fontSize = ptToExactSp(run.fontSizePt * fontScale),
                                    fontWeight = if (run.bold) FontWeight.Bold else FontWeight.Normal,
                                    fontStyle = if (run.italic) FontStyle.Italic else FontStyle.Normal,
                                    textDecoration = dec,
                                    fontFamily = fam
                                )
                            ) {
                                append(run.text)
                            }
                        }
                    }
                    val align = when (para.alignment) {
                        BlockAlignment.CENTER -> TextAlign.Center
                        BlockAlignment.RIGHT -> TextAlign.End
                        BlockAlignment.JUSTIFY -> TextAlign.Justify
                        BlockAlignment.LEFT -> TextAlign.Start
                    }
                    val maxRunPt = (para.runs.maxOfOrNull { it.fontSizePt } ?: 14f) * fontScale
                    val effLineH = maxRunPt * (para.lineSpacing * el.autofitLineSpcScale).coerceIn(1.0f, 2.0f)

                    if (pIdx > 0 && para.spaceBeforePt > 0f) {
                        Spacer(modifier = Modifier.height((para.spaceBeforePt * el.autofitLineSpcScale * ptToDp).dp))
                    }
                    Text(
                        text = annotated,
                        textAlign = align,
                        softWrap = el.wordWrap,
                        overflow = if (isThumbnail) TextOverflow.Ellipsis else TextOverflow.Visible,
                        style = TextStyle(
                            lineHeight = ptToExactSp(effLineH),
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                            lineHeightStyle = LineHeightStyle(
                                alignment = LineHeightStyle.Alignment.Center,
                                trim = LineHeightStyle.Trim.Both
                            )
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (para.indentLevel * 10f * ptToDp).dp)
                    )
                    if (pIdx < el.paragraphs.lastIndex && para.spaceAfterPt > 0f) {
                        Spacer(modifier = Modifier.height((para.spaceAfterPt * el.autofitLineSpcScale * ptToDp).dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun SlideTableElement(
    el: SlideElement,
    ptToDp: Float,
    ptToExactSp: (Float) -> TextUnit,
    isThumbnail: Boolean
) {
    val rows = el.tableRows
    if (rows.isEmpty()) return
    val fontScale = el.autofitFontScale.coerceIn(0.55f, 1.0f)
    Column(modifier = Modifier.fillMaxSize()) {
        rows.forEachIndexed { rIdx, row ->
            val rWeight = el.tableRowWeights.getOrElse(rIdx) { 1f }.coerceAtLeast(0.2f)
            Row(modifier = Modifier.weight(rWeight).fillMaxWidth()) {
                row.forEachIndexed { cIdx, cell ->
                    val cWeight = (el.tableColWeights.getOrElse(cIdx) { 1f } * cell.colSpan.coerceAtLeast(1)).coerceAtLeast(0.2f)
                    val bg = cell.fillHex?.let { Formatters.parseColorSafe(it, Color.White) }
                        ?: if (rIdx % 2 == 0) Color(0xFFF8FAFC) else Color.White
                    val bColor = Formatters.parseColorSafe(cell.borderColorHex, Color(0xFF475569))
                    val effPt = (cell.fontSizePt * fontScale).coerceAtLeast(5.5f)
                    Box(
                        modifier = Modifier
                            .weight(cWeight)
                            .fillMaxHeight()
                            .background(bg)
                            .border(0.5.dp, bColor)
                            .padding(horizontal = (3.5f * ptToDp).dp, vertical = (2f * ptToDp).dp),
                        contentAlignment = when (cell.alignment) {
                            BlockAlignment.CENTER -> Alignment.Center
                            BlockAlignment.RIGHT -> Alignment.CenterEnd
                            else -> Alignment.CenterStart
                        }
                    ) {
                        Text(
                            text = cell.text,
                            color = Formatters.parseColorSafe(cell.textColorHex, Color(0xFF111827)),
                            textAlign = when (cell.alignment) {
                                BlockAlignment.CENTER -> TextAlign.Center
                                BlockAlignment.RIGHT -> TextAlign.End
                                else -> TextAlign.Start
                            },
                            softWrap = true,
                            maxLines = if (isThumbnail) 1 else Int.MAX_VALUE,
                            overflow = if (isThumbnail) TextOverflow.Ellipsis else TextOverflow.Visible,
                            style = TextStyle(
                                fontSize = ptToExactSp(effPt),
                                fontWeight = if (cell.bold) FontWeight.Bold else FontWeight.Normal,
                                lineHeight = ptToExactSp(effPt * 1.15f),
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                lineHeightStyle = LineHeightStyle(
                                    alignment = LineHeightStyle.Alignment.Center,
                                    trim = LineHeightStyle.Trim.Both
                                )
                            )
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SlideConnectorElement(el: SlideElement, ptToDp: Float) {
    val color = Formatters.parseColorSafe(el.strokeHex, Color(0xFF64748B))
    Canvas(modifier = Modifier.fillMaxSize()) {
        val strokePx = (el.strokeWidthPt * ptToDp).dp.toPx().coerceAtLeast(1.2f)
        drawLine(
            color = color,
            start = Offset(0f, 0f),
            end = Offset(size.width, size.height),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )
        if (el.arrowEnd) {
            drawCircle(color = color, radius = strokePx * 1.8f, center = Offset(size.width, size.height))
        }
    }
}

@Composable
fun SlideChartElement(chart: SheetChartData, isThumbnail: Boolean = false) {
    val palette = listOf(Color(0xFF3B82F6), Color(0xFF10B981), Color(0xFFF59E0B), Color(0xFFEF4444), Color(0xFF8B5CF6), Color(0xFFEC4899))
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White.copy(alpha = 0.94f), RoundedCornerShape(4.dp))
            .border(0.5.dp, Color(0xFFCBD5E1), RoundedCornerShape(4.dp))
            .padding(if (isThumbnail) 3.dp else 8.dp)
    ) {
        if (chart.title.isNotBlank() && !isThumbnail) {
            Text(chart.title, color = Color(0xFF111827), fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(modifier = Modifier.height(4.dp))
        }
        val firstSeries = chart.series.firstOrNull()?.second.orEmpty()
        if (firstSeries.isEmpty()) return@Column
        Canvas(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (chart.type) {
                "pie" -> {
                    val total = firstSeries.sumOf { kotlin.math.abs(it) }.coerceAtLeast(1e-6)
                    val radius = min(size.width, size.height) * 0.42f
                    val topLeft = Offset((size.width - radius * 2) / 2f, (size.height - radius * 2) / 2f)
                    var start = -90f
                    firstSeries.forEachIndexed { idx, v ->
                        val sweep = ((kotlin.math.abs(v) / total) * 360.0).toFloat()
                        drawArc(
                            color = palette[idx % palette.size],
                            startAngle = start,
                            sweepAngle = sweep,
                            useCenter = true,
                            topLeft = topLeft,
                            size = Size(radius * 2, radius * 2)
                        )
                        start += sweep
                    }
                }
                "line" -> {
                    val maxV = firstSeries.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
                    val step = if (firstSeries.size > 1) size.width / (firstSeries.size - 1) else size.width
                    val path = Path()
                    firstSeries.forEachIndexed { i, v ->
                        val x = i * step
                        val y = size.height - ((v / maxV).toFloat() * (size.height - 10f))
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                        drawCircle(palette[0], radius = 3.5f, center = Offset(x, y))
                    }
                    drawPath(path, palette[0], style = Stroke(width = 3f, cap = StrokeCap.Round))
                }
                else -> {
                    val maxV = chart.series.flatMap { it.second }.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
                    val count = firstSeries.size.coerceAtLeast(1)
                    val gap = 6f
                    val groupW = (size.width - gap * (count + 1)) / count
                    val barW = (groupW / chart.series.size.coerceAtLeast(1)).coerceAtLeast(4f)
                    chart.series.forEachIndexed { sIdx, (_, vals) ->
                        vals.forEachIndexed { i, v ->
                            val bh = ((v / maxV).toFloat() * (size.height - 8f)).coerceAtLeast(2f)
                            val x = gap + i * (groupW + gap) + sIdx * barW
                            drawRect(
                                color = palette[sIdx % palette.size],
                                topLeft = Offset(x, size.height - bh),
                                size = Size(barW - 1f, bh)
                            )
                        }
                    }
                }
            }
        }
        if (!isThumbnail && chart.labels.isNotEmpty()) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                chart.labels.take(6).forEach { lbl ->
                    Text(lbl.take(8), color = Color(0xFF475569), fontSize = 8.sp, maxLines = 1)
                }
            }
        }
    }
}

private fun buildPresetPath(preset: String, w: Float, h: Float): Path = Path().apply {
    when (preset) {
        "triangle" -> { moveTo(w / 2f, 0f); lineTo(w, h); lineTo(0f, h); close() }
        "rtTriangle" -> { moveTo(0f, 0f); lineTo(w, h); lineTo(0f, h); close() }
        "diamond" -> { moveTo(w / 2f, 0f); lineTo(w, h / 2f); lineTo(w / 2f, h); lineTo(0f, h / 2f); close() }
        "rightArrow" -> {
            moveTo(0f, h * 0.25f); lineTo(w * 0.65f, h * 0.25f); lineTo(w * 0.65f, 0f)
            lineTo(w, h / 2f); lineTo(w * 0.65f, h); lineTo(w * 0.65f, h * 0.75f); lineTo(0f, h * 0.75f); close()
        }
        "leftArrow" -> {
            moveTo(w, h * 0.25f); lineTo(w * 0.35f, h * 0.25f); lineTo(w * 0.35f, 0f)
            lineTo(0f, h / 2f); lineTo(w * 0.35f, h); lineTo(w * 0.35f, h * 0.75f); lineTo(w, h * 0.75f); close()
        }
        "star5" -> {
            val cx = w / 2f; val cy = h / 2f
            val outer = min(w, h) / 2f; val inner = outer * 0.42f
            for (i in 0 until 10) {
                val r = if (i % 2 == 0) outer else inner
                val angle = (-90.0 + i * 36.0) * PI / 180.0
                val px = cx + (r * cos(angle)).toFloat()
                val py = cy + (r * sin(angle)).toFloat()
                if (i == 0) moveTo(px, py) else lineTo(px, py)
            }
            close()
        }
        else -> { moveTo(0f, 0f); lineTo(w, 0f); lineTo(w, h); lineTo(0f, h); close() }
    }
}
