package com.example.core.storage

import android.graphics.Paint
import android.graphics.Typeface
import com.example.core.common.PresentationModel
import com.example.core.common.SlideElement
import com.example.core.common.SlideElementType
import com.example.core.common.SlideModel
import com.example.core.common.SlideParagraph
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * Intelligent slide text measurement, line-wrapping, overflow-detection, and layout-repair engine.
 *
 * Works identically on both Android devices (real [Paint] glyph metrics) and pure JVM unit tests
 * (calibrated width/line-height estimator when Android stubs return zero metrics).
 *
 * Adjustment priority when a text element overflows its bounding box:
 *  1. Word-boundary wrapping check (never breaks words mid-letter unless wider than the entire box).
 *  2. Gentle paragraph / line spacing optimization (floor 1.02x).
 *  3. Minimal font-size autofit reduction (floor 7.0pt and 0.62x of original size).
 *  4. Subtle vertical / horizontal box expansion only if it stays within slide margins and does not
 *     collide with neighboring content.
 */
object SlideLayoutEngine {

    const val MIN_READABLE_FONT_PT = 7.0f
    private const val MIN_AUTO_FONT_SCALE = 0.62f
    private const val SLIDE_SAFE_MARGIN = 0.01f

    data class WrappedLine(
        val text: String,
        val fontSizePt: Float,
        val bold: Boolean,
        val italic: Boolean,
        val colorHex: String,
        val fontFamily: String,
        val widthPt: Float,
        val heightPt: Float,
        val spaceBeforePt: Float,
        val spaceAfterPt: Float,
        val paragraphIndex: Int
    )

    data class TextMeasurement(
        val wrappedLines: List<WrappedLine>,
        val requiredWidthPt: Float,
        val requiredHeightPt: Float,
        val availableWidthPt: Float,
        val availableHeightPt: Float,
        val overflowsRight: Boolean,
        val overflowsBottom: Boolean,
        val clippedLineCount: Int
    ) {
        val hasOverflow: Boolean get() = overflowsBottom || overflowsRight
    }

    /**
     * Measures text width in PowerPoint points using Android [Paint] when running on-device,
     * falling back cleanly to a calibrated proportional estimator during JVM unit tests.
     */
    fun measureTextWidthPt(text: String, fontSizePt: Float, bold: Boolean, italic: Boolean): Float {
        if (text.isEmpty()) return 0f
        val paintWidth = runCatching {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.textSize = fontSizePt
            val style = when {
                bold && italic -> Typeface.BOLD_ITALIC
                bold -> Typeface.BOLD
                italic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }
            p.typeface = Typeface.create(Typeface.DEFAULT, style)
            p.measureText(text)
        }.getOrDefault(0f)

        if (paintWidth > 0.01f) return paintWidth

        // Calibrated fallback metric estimator (matches Sans/Calibri/Inter average glyph advance ratios)
        val boldMul = if (bold) 1.07f else 1.0f
        var sum = 0f
        for (ch in text) {
            val ratio = when {
                ch == ' ' -> 0.27f
                ch in "iIljt1!.,:;'" -> 0.28f
                ch in "f r" -> 0.36f
                ch in "mMwW" -> 0.84f
                ch.isUpperCase() -> 0.66f
                ch.isDigit() -> 0.56f
                ch in "-–—" -> 0.42f
                ch in "()[]{}" -> 0.35f
                else -> 0.52f
            }
            sum += ratio
        }
        return sum * fontSizePt * boldMul
    }

    /**
     * Breaks a paragraph's text into word-wrapped lines fitting inside [maxWidthPt].
     * Never splits a word mid-character unless that single word alone is wider than [maxWidthPt].
     */
    fun wrapTextToLines(
        text: String,
        fontSizePt: Float,
        bold: Boolean,
        italic: Boolean,
        maxWidthPt: Float
    ): List<String> {
        val safeMax = maxWidthPt.coerceAtLeast(fontSizePt * 0.8f)
        val result = mutableListOf<String>()
        text.split('\n').forEach { hardLine ->
            val trimmed = hardLine.trimEnd()
            if (trimmed.isEmpty()) {
                result.add("")
                return@forEach
            }
            val words = trimmed.split(Regex("(?<=\\s)|(?=\\s)")).filter { it.isNotEmpty() }
            val current = StringBuilder()

            fun flushCurrent() {
                if (current.isNotEmpty()) {
                    result.add(current.toString().trimEnd())
                    current.clear()
                }
            }

            words.forEach { token ->
                if (token.isBlank() && current.isEmpty()) return@forEach
                val candidate = current.toString() + token
                if (measureTextWidthPt(candidate.trimEnd(), fontSizePt, bold, italic) <= safeMax) {
                    current.append(token)
                } else {
                    if (current.isNotEmpty()) {
                        flushCurrent()
                    }
                    val word = token.trim()
                    if (word.isEmpty()) return@forEach
                    if (measureTextWidthPt(word, fontSizePt, bold, italic) <= safeMax) {
                        current.append(word)
                    } else {
                        // Only break an oversized single word when it physically cannot fit on a line alone
                        val chunk = StringBuilder()
                        for (ch in word) {
                            val test = chunk.toString() + ch
                            if (chunk.isNotEmpty() && measureTextWidthPt(test, fontSizePt, bold, italic) > safeMax) {
                                result.add(chunk.toString())
                                chunk.clear()
                            }
                            chunk.append(ch)
                        }
                        if (chunk.isNotEmpty()) current.append(chunk)
                    }
                }
            }
            flushCurrent()
        }
        return result.ifEmpty { listOf("") }
    }

    /**
     * Measures a [SlideElement]'s paragraphs inside its actual box geometry in PowerPoint points.
     */
    fun measureElement(
        element: SlideElement,
        slideWidthPt: Float,
        slideHeightPt: Float,
        fontScaleOverride: Float = element.autofitFontScale,
        lineSpcScaleOverride: Float = element.autofitLineSpcScale
    ): TextMeasurement {
        val boxWPt = (element.width * slideWidthPt).coerceAtLeast(8f)
        val boxHPt = (element.height * slideHeightPt).coerceAtLeast(6f)
        val availWPt = (boxWPt - element.padLeftPt - element.padRightPt).coerceAtLeast(6f)
        val availHPt = (boxHPt - element.padTopPt - element.padBottomPt).coerceAtLeast(4f)

        val wrapped = mutableListOf<WrappedLine>()
        var totalH = 0f
        var maxLineW = 0f

        element.paragraphs.forEachIndexed { pIdx, para ->
            val indentPt = para.indentLevel * 12f
            val paraMaxW = (availWPt - indentPt).coerceAtLeast(6f)
            val prefix = when {
                !para.bulletChar.isNullOrBlank() -> "${para.bulletChar} "
                para.isNumbered -> "${pIdx + 1}. "
                else -> ""
            }
            val leadRun = para.runs.firstOrNull()
            val fullText = prefix + para.runs.joinToString("") { it.text }
            val effectiveFontPt = ((leadRun?.fontSizePt ?: 14f) * fontScaleOverride).coerceAtLeast(4f)
            val bold = leadRun?.bold ?: false
            val italic = leadRun?.italic ?: false
            val color = leadRun?.colorHex ?: "#111827"
            val fontFam = leadRun?.fontFamily ?: "Sans"

            val lines = if (element.wordWrap) {
                wrapTextToLines(fullText, effectiveFontPt, bold, italic, paraMaxW)
            } else {
                fullText.split('\n')
            }

            val lineHeightPt = effectiveFontPt * (para.lineSpacing * lineSpcScaleOverride).coerceIn(1.0f, 2.2f)
            val spBef = if (pIdx == 0) 0f else (para.spaceBeforePt * lineSpcScaleOverride).coerceAtLeast(0f)
            val spAft = if (pIdx == element.paragraphs.lastIndex) 0f else (para.spaceAfterPt * lineSpcScaleOverride).coerceAtLeast(0f)

            totalH += spBef
            lines.forEachIndexed { lIdx, line ->
                val w = measureTextWidthPt(line, effectiveFontPt, bold, italic) + indentPt
                if (w > maxLineW) maxLineW = w
                wrapped.add(
                    WrappedLine(
                        text = line,
                        fontSizePt = effectiveFontPt,
                        bold = bold,
                        italic = italic,
                        colorHex = color,
                        fontFamily = fontFam,
                        widthPt = w,
                        heightPt = lineHeightPt,
                        spaceBeforePt = if (lIdx == 0) spBef else 0f,
                        spaceAfterPt = if (lIdx == lines.lastIndex) spAft else 0f,
                        paragraphIndex = pIdx
                    )
                )
                totalH += lineHeightPt
            }
            totalH += spAft
        }

        // Compute how many lines would fall below the bottom boundary
        var accH = 0f
        var clipped = 0
        for (wl in wrapped) {
            accH += wl.spaceBeforePt + wl.heightPt
            if (accH > availHPt + 1.5f) clipped++
            accH += wl.spaceAfterPt
        }

        return TextMeasurement(
            wrappedLines = wrapped,
            requiredWidthPt = maxLineW,
            requiredHeightPt = totalH,
            availableWidthPt = availWPt,
            availableHeightPt = availHPt,
            overflowsRight = maxLineW > availWPt + 2.0f,
            overflowsBottom = totalH > availHPt + 1.5f,
            clippedLineCount = clipped
        )
    }

    /**
     * Checks whether two normalized rectangles overlap meaningfully (ignoring sub-pixel edge touches).
     */
    fun rectsOverlap(a: SlideElement, b: SlideElement, tolerance: Float = 0.008f): Boolean {
        val aL = a.x + tolerance; val aR = a.x + a.width - tolerance
        val aT = a.y + tolerance; val aB = a.y + a.height - tolerance
        val bL = b.x + tolerance; val bR = b.x + b.width - tolerance
        val bT = b.y + tolerance; val bB = b.y + b.height - tolerance
        return aL < bR && aR > bL && aT < bB && aB > bT
    }

    /**
     * Fits a single slide using ordered minimal adjustments so all text and images stay visible
     * within slide boundaries without overlapping neighboring elements.
     */
    fun fitSlide(slide: SlideModel, slideWidthPt: Float, slideHeightPt: Float): SlideModel {
        if (!slide.hasRawFidelityLayout || slide.elements.isEmpty()) return slide
        val working = slide.elements.toMutableList()

        for (idx in working.indices) {
            var el = working[idx]
            val notes = mutableListOf<String>()

            // 1. Clamp out-of-bounds images/elements strictly inside slide while preserving image aspect ratio
            if (el.x < 0f || el.y < 0f || el.x + el.width > 1.001f || el.y + el.height > 1.001f) {
                var nx = el.x.coerceAtLeast(SLIDE_SAFE_MARGIN)
                var ny = el.y.coerceAtLeast(SLIDE_SAFE_MARGIN)
                var nw = el.width.coerceAtMost(1f - SLIDE_SAFE_MARGIN * 2f)
                var nh = el.height.coerceAtMost(1f - SLIDE_SAFE_MARGIN * 2f)

                if (el.type == SlideElementType.IMAGE && el.imageAspectRatio > 0f) {
                    val slideAr = slideWidthPt / slideHeightPt
                    val targetHeightForWidth = (nw * slideAr) / el.imageAspectRatio
                    if (targetHeightForWidth <= nh) nh = targetHeightForWidth
                    else nw = (nh * el.imageAspectRatio) / slideAr
                }
                if (nx + nw > 1f - SLIDE_SAFE_MARGIN) nx = max(SLIDE_SAFE_MARGIN, 1f - SLIDE_SAFE_MARGIN - nw)
                if (ny + nh > 1f - SLIDE_SAFE_MARGIN) ny = max(SLIDE_SAFE_MARGIN, 1f - SLIDE_SAFE_MARGIN - nh)
                el = el.copy(x = nx, y = ny, width = nw, height = nh)
                notes.add("clamped to slide bounds")
            }

            // 2. Fit text inside text boxes & shapes
            if (el.type in setOf(SlideElementType.TEXT, SlideElementType.SHAPE) && el.paragraphs.isNotEmpty()) {
                var measurement = measureElement(el, slideWidthPt, slideHeightPt)
                if (measurement.hasOverflow) {
                    // Step A: Tighten line & paragraph spacing mildly first (keep >= 0.84x of original)
                    var curEl = el
                    if (measurement.overflowsBottom) {
                        val candidateLine = (el.autofitLineSpcScale * 0.88f).coerceAtLeast(0.84f)
                        val mLine = measureElement(el, slideWidthPt, slideHeightPt, el.autofitFontScale, candidateLine)
                        if (mLine.requiredHeightPt < measurement.requiredHeightPt) {
                            curEl = curEl.copy(autofitLineSpcScale = candidateLine)
                            measurement = mLine
                            notes.add("tightened line spacing")
                        }
                    }

                    // Step B: Minimal proportional font-size autofit (NEVER below readable floor!)
                    var curFontScale = curEl.autofitFontScale
                    val baseMinRunPt = curEl.paragraphs.flatMap { it.runs }.minOfOrNull { it.fontSizePt } ?: 12f
                    val absoluteMinScale = max(MIN_AUTO_FONT_SCALE, MIN_READABLE_FONT_PT / baseMinRunPt.coerceAtLeast(1f))
                        .coerceAtMost(curFontScale)

                    var attempts = 0
                    while (measurement.hasOverflow && curFontScale > absoluteMinScale && attempts < 14) {
                        val ratioH = if (measurement.overflowsBottom) {
                            (measurement.availableHeightPt / measurement.requiredHeightPt).coerceIn(0.86f, 0.96f)
                        } else 1f
                        val ratioW = if (measurement.overflowsRight) {
                            (measurement.availableWidthPt / measurement.requiredWidthPt).coerceIn(0.86f, 0.96f)
                        } else 1f
                        val step = min(ratioH, ratioW).coerceIn(0.88f, 0.95f)
                        curFontScale = max(curFontScale * step, absoluteMinScale)
                        measurement = measureElement(curEl, slideWidthPt, slideHeightPt, curFontScale, curEl.autofitLineSpcScale)
                        attempts++
                    }
                    if (curFontScale < curEl.autofitFontScale - 0.01f) {
                        curEl = curEl.copy(autofitFontScale = curFontScale)
                        notes.add("autofit font ${(curFontScale * 100).toInt()}%")
                    }

                    // Step C: Subtle box expansion downward/rightward ONLY if overflow persists
                    // and it does not collide with ANY neighboring element (text, shapes, images, tables, charts)
                    if (measurement.hasOverflow) {
                        val neighbors = working.filterIndexed { j, other ->
                            j != idx && !rectsOverlap(curEl, other, tolerance = 0.02f)
                        }
                        if (measurement.overflowsBottom) {
                            val neededH = (measurement.requiredHeightPt + curEl.padTopPt + curEl.padBottomPt) / slideHeightPt
                            val maxH = (1f - SLIDE_SAFE_MARGIN - curEl.y).coerceAtLeast(curEl.height)
                            val targetH = min(neededH * 1.03f, maxH)
                            if (targetH > curEl.height) {
                                val expanded = curEl.copy(height = targetH)
                                if (neighbors.none { rectsOverlap(expanded, it) }) {
                                    curEl = expanded
                                    measurement = measureElement(curEl, slideWidthPt, slideHeightPt)
                                    notes.add("expanded box height")
                                }
                            }
                        }
                        if (measurement.overflowsRight) {
                            val neededW = (measurement.requiredWidthPt + curEl.padLeftPt + curEl.padRightPt) / slideWidthPt
                            val maxW = (1f - SLIDE_SAFE_MARGIN - curEl.x).coerceAtLeast(curEl.width)
                            val targetW = min(neededW * 1.04f, maxW)
                            if (targetW > curEl.width) {
                                val expanded = curEl.copy(width = targetW)
                                if (neighbors.none { rectsOverlap(expanded, it) }) {
                                    curEl = expanded
                                    measurement = measureElement(curEl, slideWidthPt, slideHeightPt)
                                    notes.add("expanded box width")
                                }
                            }
                        }
                    }
                    el = curEl
                }
            }

            // 3. Ensure table cell font sizes remain readable & inside cell width/height
            if (el.type == SlideElementType.TABLE && el.tableRows.isNotEmpty()) {
                val boxWPt = el.width * slideWidthPt
                val boxHPt = el.height * slideHeightPt
                val totalRowW = el.tableRowWeights.sum().takeIf { it > 0f } ?: el.tableRows.size.toFloat()
                val totalColW = el.tableColWeights.sum().takeIf { it > 0f } ?: (el.tableRows.maxOfOrNull { it.size } ?: 1).toFloat()

                val minFontScaleNeeded = run {
                    var worstScale = 1f
                    el.tableRows.forEachIndexed { rIdx, row ->
                        val rH = boxHPt * (el.tableRowWeights.getOrElse(rIdx) { 1f } / totalRowW)
                        row.forEachIndexed { cIdx, cell ->
                            val cW = boxWPt * ((el.tableColWeights.getOrElse(cIdx) { 1f } * cell.colSpan) / totalColW)
                            val lines = wrapTextToLines(cell.text, cell.fontSizePt, cell.bold, false, (cW - 6f).coerceAtLeast(8f))
                            val reqH = lines.size * (cell.fontSizePt * 1.18f) + 4f
                            if (reqH > rH && rH > 8f) {
                                val s = (rH / reqH).coerceIn(0.68f, 1f)
                                if (s < worstScale) worstScale = s
                            }
                        }
                    }
                    worstScale
                }
                if (minFontScaleNeeded < 0.98f) {
                    el = el.copy(autofitFontScale = min(el.autofitFontScale, minFontScaleNeeded))
                    notes.add("table autofit ${(minFontScaleNeeded * 100).toInt()}%")
                }
            }

            if (notes.isNotEmpty()) {
                el = el.copy(
                    layoutAdjusted = true,
                    layoutAdjustmentNote = notes.distinct().joinToString(", ")
                )
            }
            working[idx] = el
        }

        return slide.copy(elements = working)
    }

    /** Fits every slide in a [PresentationModel], preserving original slide dimensions & aspect ratio. */
    fun fitPresentation(model: PresentationModel): PresentationModel {
        val wPt = model.slideWidthPt
        val hPt = model.slideHeightPt
        return model.copy(
            slides = model.slides.map { fitSlide(it, wPt, hPt) }
        )
    }

    /** Helper to estimate a paragraph's total vertical height in points. */
    fun estimateParagraphHeightPt(para: SlideParagraph, fontScale: Float, lineSpcScale: Float, availWidthPt: Float): Float {
        val lead = para.runs.firstOrNull()
        val fontPt = ((lead?.fontSizePt ?: 14f) * fontScale).coerceAtLeast(4f)
        val lines = wrapTextToLines(
            para.runs.joinToString("") { it.text },
            fontPt,
            lead?.bold ?: false,
            lead?.italic ?: false,
            availWidthPt
        )
        val lh = fontPt * (para.lineSpacing * lineSpcScale).coerceIn(1f, 2.2f)
        return lines.size * lh + (para.spaceBeforePt + para.spaceAfterPt) * lineSpcScale
    }
}

