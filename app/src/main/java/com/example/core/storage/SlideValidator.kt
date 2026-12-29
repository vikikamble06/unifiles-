package com.example.core.storage

import com.example.core.common.PresentationModel
import com.example.core.common.SlideElementType
import com.example.core.common.SlideModel
import kotlin.math.abs

enum class SlideIssueType(val label: String) {
    TEXT_OUT_OF_BOUNDS("Text Out of Bounds"),
    TEXT_OVERFLOW("Text Box Overflow"),
    CLIPPED_LINES("Clipped Lines"),
    IMAGE_OUT_OF_BOUNDS("Image Out of Bounds"),
    OVERLAPPING_ELEMENTS("Overlapping Text & Media"),
    INVALID_DIMENSIONS("Invalid Slide Dimensions"),
    TINY_FONT("Unusually Small Font"),
    MISSING_CONTENT("Missing Slide Content")
}

enum class IssueSeverity { WARNING, CRITICAL }

data class SlideValidationIssue(
    val slideNumber: Int,
    val type: SlideIssueType,
    val severity: IssueSeverity,
    val description: String,
    val elementId: String? = null
)

data class SlideValidationReport(
    val slideNumber: Int,
    val slideTitle: String,
    val issues: List<SlideValidationIssue>
) {
    val hasCritical: Boolean get() = issues.any { it.severity == IssueSeverity.CRITICAL }
    val isClean: Boolean get() = issues.isEmpty()
}

data class PresentationValidationReport(
    val slideWidthPt: Float,
    val slideHeightPt: Float,
    val slideReports: List<SlideValidationReport>
) {
    val totalIssues: Int get() = slideReports.sumOf { it.issues.size }
    val criticalIssues: Int get() = slideReports.sumOf { r -> r.issues.count { it.severity == IssueSeverity.CRITICAL } }
    val affectedSlideNumbers: List<Int> get() = slideReports.filter { !it.isClean }.map { it.slideNumber }
    val isPassing: Boolean get() = criticalIssues == 0

    fun summaryText(): String = buildString {
        appendLine("Slide Validation Report (${slideWidthPt.toInt()}×${slideHeightPt.toInt()} pt)")
        appendLine("Slides checked: ${slideReports.size} | Total issues: $totalIssues | Critical: $criticalIssues")
        slideReports.filter { !it.isClean }.forEach { sr ->
            appendLine("• Slide ${sr.slideNumber} (${sr.slideTitle}):")
            sr.issues.forEach { issue ->
                appendLine("   [${issue.severity}] ${issue.type.label}: ${issue.description}")
            }
        }
    }
}

/**
 * Automatically inspects every slide in a [PresentationModel] for clipping, overflow,
 * out-of-bounds text/images, overlaps, tiny fonts, invalid dimensions, and missing objects.
 */
object SlideValidator {

    fun validatePresentation(model: PresentationModel): PresentationValidationReport {
        val wPt = model.slideWidthPt
        val hPt = model.slideHeightPt
        val reports = model.slides.mapIndexed { idx, slide ->
            validateSlide(slide, idx + 1, wPt, hPt, model.slideWidthEmu, model.slideHeightEmu)
        }
        return PresentationValidationReport(wPt, hPt, reports)
    }

    fun validateSlide(
        slide: SlideModel,
        slideNumber: Int,
        slideWidthPt: Float,
        slideHeightPt: Float,
        slideWidthEmu: Long = (slideWidthPt * 12700f).toLong(),
        slideHeightEmu: Long = (slideHeightPt * 12700f).toLong()
    ): SlideValidationReport {
        val issues = mutableListOf<SlideValidationIssue>()

        // 1. Validate dimensions
        if (slideWidthEmu <= 0L || slideHeightEmu <= 0L || abs(slideWidthPt / slideHeightPt) !in 0.5f..3.0f) {
            issues.add(
                SlideValidationIssue(
                    slideNumber = slideNumber,
                    type = SlideIssueType.INVALID_DIMENSIONS,
                    severity = IssueSeverity.CRITICAL,
                    description = "Slide dimensions look invalid (${slideWidthPt.toInt()}×${slideHeightPt.toInt()} pt)."
                )
            )
        }

        // 2. Check for completely empty/missing content on slide
        val hasAnyObject = slide.elements.isNotEmpty() || slide.title.isNotBlank() || slide.body.isNotBlank()
        if (!hasAnyObject) {
            issues.add(
                SlideValidationIssue(
                    slideNumber = slideNumber,
                    type = SlideIssueType.MISSING_CONTENT,
                    severity = IssueSeverity.WARNING,
                    description = "Slide has no visible text, images, tables, or shapes."
                )
            )
        }

        // 3. Inspect every element
        slide.elements.forEach { el ->
            val outLeft = el.x < -0.005f
            val outTop = el.y < -0.005f
            val outRight = el.x + el.width > 1.008f
            val outBottom = el.y + el.height > 1.008f

            if (el.type == SlideElementType.IMAGE) {
                if (outLeft || outTop || outRight || outBottom) {
                    issues.add(
                        SlideValidationIssue(
                            slideNumber = slideNumber,
                            type = SlideIssueType.IMAGE_OUT_OF_BOUNDS,
                            severity = IssueSeverity.WARNING,
                            description = "Image extends outside slide boundaries.",
                            elementId = el.id
                        )
                    )
                }
            }

            if (el.type in setOf(SlideElementType.TEXT, SlideElementType.SHAPE) && el.paragraphs.isNotEmpty()) {
                val preview = el.plainText.replace('\n', ' ').take(28)
                if (outLeft || outTop || outRight || outBottom) {
                    issues.add(
                        SlideValidationIssue(
                            slideNumber = slideNumber,
                            type = SlideIssueType.TEXT_OUT_OF_BOUNDS,
                            severity = IssueSeverity.CRITICAL,
                            description = "Text box \"$preview…\" extends past slide edge.",
                            elementId = el.id
                        )
                    )
                }

                val m = SlideLayoutEngine.measureElement(el, slideWidthPt, slideHeightPt)
                if (m.clippedLineCount > 0) {
                    issues.add(
                        SlideValidationIssue(
                            slideNumber = slideNumber,
                            type = SlideIssueType.CLIPPED_LINES,
                            severity = IssueSeverity.CRITICAL,
                            description = "${m.clippedLineCount} line(s) clipped in \"$preview…\" (needs ${m.requiredHeightPt.toInt()}pt, box has ${m.availableHeightPt.toInt()}pt).",
                            elementId = el.id
                        )
                    )
                } else if (m.overflowsRight || m.overflowsBottom) {
                    issues.add(
                        SlideValidationIssue(
                            slideNumber = slideNumber,
                            type = SlideIssueType.TEXT_OVERFLOW,
                            severity = IssueSeverity.WARNING,
                            description = "Text \"$preview…\" slightly overflows box dimensions.",
                            elementId = el.id
                        )
                    )
                }

                // Check unusually tiny effective font sizes
                val minEffFont = el.paragraphs.flatMap { it.runs }
                    .filter { it.text.isNotBlank() }
                    .minOfOrNull { it.fontSizePt * el.autofitFontScale }
                if (minEffFont != null && minEffFont < SlideLayoutEngine.MIN_READABLE_FONT_PT - 0.1f) {
                    issues.add(
                        SlideValidationIssue(
                            slideNumber = slideNumber,
                            type = SlideIssueType.TINY_FONT,
                            severity = IssueSeverity.WARNING,
                            description = "Font size ${"%.1f".format(minEffFont)}pt in \"$preview…\" is below readable threshold.",
                            elementId = el.id
                        )
                    )
                }
            }
        }

        // 4. Detect unexpected text ↔ image overlaps (ignore background-sized images)
        val textBoxes = slide.elements.filter {
            it.type in setOf(SlideElementType.TEXT, SlideElementType.SHAPE) &&
                it.plainText.isNotBlank() && it.fillHex == null
        }
        val contentImages = slide.elements.filter {
            it.type == SlideElementType.IMAGE && it.width * it.height < 0.72f
        }
        textBoxes.forEach { tb ->
            contentImages.forEach { img ->
                if (SlideLayoutEngine.rectsOverlap(tb, img, tolerance = 0.02f)) {
                    issues.add(
                        SlideValidationIssue(
                            slideNumber = slideNumber,
                            type = SlideIssueType.OVERLAPPING_ELEMENTS,
                            severity = IssueSeverity.WARNING,
                            description = "Text \"${tb.plainText.replace('\n', ' ').take(22)}…\" overlaps an image.",
                            elementId = tb.id
                        )
                    )
                }
            }
        }

        return SlideValidationReport(
            slideNumber = slideNumber,
            slideTitle = slide.title.ifBlank { "Slide $slideNumber" },
            issues = issues
        )
    }
}

