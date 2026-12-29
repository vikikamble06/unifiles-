package com.example

import com.example.core.common.BlockAlignment
import com.example.core.common.PresentationModel
import com.example.core.common.SlideElement
import com.example.core.common.SlideElementType
import com.example.core.common.SlideModel
import com.example.core.common.SlideParagraph
import com.example.core.common.SlideTableCell
import com.example.core.common.SlideTextRun
import com.example.core.common.SlideTheme
import com.example.core.storage.OfficeEngine
import com.example.core.storage.SlideIssueType
import com.example.core.storage.SlideLayoutEngine
import com.example.core.storage.SlideValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class PowerPointLayoutAndValidationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun textBox(
        id: String,
        text: String,
        x: Float, y: Float, w: Float, h: Float,
        fontPt: Float,
        bold: Boolean = false,
        bullet: String? = null
    ) = SlideElement(
        id = id,
        type = SlideElementType.TEXT,
        x = x, y = y, width = w, height = h,
        paragraphs = text.split("\n").map { line ->
            SlideParagraph(
                runs = listOf(SlideTextRun(line, fontSizePt = fontPt, bold = bold)),
                bulletChar = bullet
            )
        }
    )

    @Test
    fun scenario01_largeTitleAutofitsWithoutClipping() {
        val slide = SlideModel(
            id = "s1",
            title = "Large Title",
            body = "",
            hasRawFidelityLayout = true,
            elements = listOf(
                textBox(
                    "t1",
                    "Technical Seminar on AI-Based Database Optimization & Adaptive Query Engines",
                    x = 0.08f, y = 0.1f, w = 0.84f, h = 0.14f,
                    fontPt = 44f, bold = true
                )
            )
        )
        val rawReport = SlideValidator.validateSlide(slide, 1, 960f, 540f)
        assertTrue("Expected raw oversized title to trigger overflow warning/critical", !rawReport.isClean)

        val fitted = SlideLayoutEngine.fitSlide(slide, 960f, 540f)
        val fittedEl = fitted.elements.first()
        assertTrue("Title should be autofitted down below 100%", fittedEl.autofitFontScale < 1.0f)
        assertTrue("Fitted font must remain readable (>= 7pt)", 44f * fittedEl.autofitFontScale >= SlideLayoutEngine.MIN_READABLE_FONT_PT)
        val afterMeasurement = SlideLayoutEngine.measureElement(fittedEl, 960f, 540f)
        assertEquals("Zero clipped lines expected after auto-fit", 0, afterMeasurement.clippedLineCount)
    }

    @Test
    fun scenario02_longParagraphWrapsAtWordBoundaries() {
        val longText = "Modern database workloads experience unpredictable bursts requiring intelligent adaptive indexing and automated query tuning strategies."
        val lines = SlideLayoutEngine.wrapTextToLines(longText, fontSizePt = 16f, bold = false, italic = false, maxWidthPt = 280f)
        assertTrue(lines.size >= 3)
        // Verify zero words were broken mid-character
        val rejoined = lines.joinToString(" ")
        assertEquals(longText, rejoined)
    }

    @Test
    fun scenario03_multipleBulletsFitWithoutLosingItems() {
        val bullets = (1..8).joinToString("\n") { "Key point $it: Optimize indexing, caching, and memory footprint across concurrent queries." }
        val slide = SlideModel(
            id = "s3",
            title = "Bullets",
            body = bullets,
            hasRawFidelityLayout = true,
            elements = listOf(textBox("b1", bullets, x = 0.08f, y = 0.2f, w = 0.84f, h = 0.5f, fontPt = 20f, bullet = "•"))
        )
        val fitted = SlideLayoutEngine.fitSlide(slide, 960f, 540f)
        val m = SlideLayoutEngine.measureElement(fitted.elements.first(), 960f, 540f)
        assertEquals("No bullet lines should be clipped", 0, m.clippedLineCount)
        assertEquals(8, fitted.elements.first().paragraphs.size)
    }

    @Test
    fun scenario04_imageBesideTextPreservesBoundsAndNoOverlap() {
        val slide = SlideModel(
            id = "s4",
            title = "Image + Text",
            body = "",
            hasRawFidelityLayout = true,
            elements = listOf(
                SlideElement(
                    id = "img1", type = SlideElementType.IMAGE,
                    x = 0.05f, y = 0.2f, width = 0.35f, height = 0.6f,
                    imageAspectRatio = 1.0f
                ),
                textBox(
                    "txt1",
                    "AI improves query planning by learning cost distributions from historical workloads.",
                    x = 0.45f, y = 0.22f, w = 0.5f, h = 0.55f,
                    fontPt = 18f
                )
            )
        )
        val report = SlideValidator.validateSlide(slide, 4, 960f, 540f)
        assertTrue("Clean side-by-side image and text must have zero overlaps", report.isClean)
    }

    @Test
    fun scenario05_tableCellAutofitPreventsOverflow() {
        val slide = SlideModel(
            id = "s5",
            title = "Table",
            body = "",
            hasRawFidelityLayout = true,
            elements = listOf(
                SlideElement(
                    id = "tbl1",
                    type = SlideElementType.TABLE,
                    x = 0.08f, y = 0.2f, width = 0.84f, height = 0.35f,
                    tableRows = listOf(
                        listOf(SlideTableCell("Author / Year", bold = true), SlideTableCell("Key Findings", bold = true)),
                        listOf(SlideTableCell("Zhou et al. (2022)"), SlideTableCell("Comprehensive survey of AI techniques applied to database optimization, indexing, and tuning.")),
                        listOf(SlideTableCell("Zhu et al. (2023)"), SlideTableCell("Lero learning-to-rank query optimizer improves execution plans across diverse workloads."))
                    )
                )
            )
        )
        val fitted = SlideLayoutEngine.fitSlide(slide, 960f, 540f)
        assertEquals(3, fitted.elements.first().tableRows.size)
        assertTrue(fitted.elements.first().autofitFontScale in 0.68f..1.0f)
    }

    @Test
    fun scenario06_and_07_shapesAndMixedFontsValidated() {
        val slide = SlideModel(
            id = "s6",
            title = "Shapes & Fonts",
            body = "",
            hasRawFidelityLayout = true,
            elements = listOf(
                SlideElement(
                    id = "shp1", type = SlideElementType.SHAPE,
                    x = 0.08f, y = 0.15f, width = 0.4f, height = 0.3f,
                    shapePreset = "roundRect", fillHex = "#6E73FF",
                    paragraphs = listOf(
                        SlideParagraph(
                            runs = listOf(
                                SlideTextRun("Heading ", fontFamily = "Serif", fontSizePt = 22f, bold = true, colorHex = "#FFFFFF"),
                                SlideTextRun("detail", fontFamily = "Sans", fontSizePt = 14f, italic = true, colorHex = "#E0E7FF")
                            ),
                            alignment = BlockAlignment.CENTER
                        )
                    )
                )
            )
        )
        val report = SlideValidator.validateSlide(slide, 6, 960f, 540f)
        assertTrue(report.isClean)
    }

    @Test
    fun scenario08_preserves16x9And4x3SlideDimensionsOnRoundtrip() {
        // Test 16:9 widescreen (960 x 540 pt)
        val wide = PresentationModel(
            title = "Wide 16x9",
            slideWidthEmu = 12192000L,
            slideHeightEmu = 6858000L,
            slides = listOf(SlideModel(id = "w1", title = "Wide", body = "Content", theme = SlideTheme.MIDNIGHT))
        )
        val wideFile = File(tempFolder.root, "wide.pptx")
        assertTrue(OfficeEngine.savePptx(wide, wideFile).isSuccess)
        val loadedWide = OfficeEngine.loadPptx(wideFile.readBytes(), "Wide 16x9").getOrNull()
        assertNotNull(loadedWide)
        assertEquals(960f, loadedWide!!.slideWidthPt, 0.5f)
        assertEquals(540f, loadedWide.slideHeightPt, 0.5f)

        // Test 4:3 standard (720 x 540 pt)
        val std = PresentationModel(
            title = "Standard 4x3",
            slideWidthEmu = 9144000L,
            slideHeightEmu = 6858000L,
            slides = listOf(SlideModel(id = "c1", title = "Standard", body = "Content", theme = SlideTheme.EDITORIAL))
        )
        val stdFile = File(tempFolder.root, "std43.pptx")
        assertTrue(OfficeEngine.savePptx(std, stdFile).isSuccess)
        val loadedStd = OfficeEngine.loadPptx(stdFile.readBytes(), "Standard 4x3").getOrNull()
        assertNotNull(loadedStd)
        assertEquals(720f, loadedStd!!.slideWidthPt, 0.5f)
        assertEquals(540f, loadedStd.slideHeightPt, 0.5f)
    }

    @Test
    fun scenario09_denseSlideOutOfBoundsDetectedAndRepaired() {
        val raw = SlideModel(
            id = "s9",
            title = "Dense",
            body = "",
            hasRawFidelityLayout = true,
            elements = listOf(
                textBox(
                    "d1",
                    "Item A\nItem B\nItem C\nItem D\nItem E\nItem F\nItem G",
                    x = 0.05f, y = 0.85f, w = 1.05f, h = 0.25f, // overflows right & bottom!
                    fontPt = 20f
                )
            )
        )
        val before = SlideValidator.validateSlide(raw, 9, 960f, 540f)
        assertTrue(before.issues.any { it.type == SlideIssueType.TEXT_OUT_OF_BOUNDS })
        assertTrue(before.hasCritical)

        val fixed = SlideLayoutEngine.fitSlide(raw, 960f, 540f)
        val after = SlideValidator.validateSlide(fixed, 9, 960f, 540f)
        assertFalse("Critical out-of-bounds/clipping must be resolved after auto-fit", after.hasCritical)
    }

    @Test
    fun scenario10_thankYouSlideNeverSplitsWordThank() {
        // Reproduces exact Screenshot 3 Slide 12 box geometry where "THANK" broke into "THAN / K"
        val slide = SlideModel(
            id = "s10",
            title = "THANK YOU",
            body = "",
            hasRawFidelityLayout = true,
            elements = listOf(
                SlideElement(
                    id = "ty1",
                    type = SlideElementType.SHAPE,
                    x = 0.04f, y = 0.14f, width = 0.40f, height = 0.65f,
                    shapePreset = "roundRect", fillHex = "#EEF2FF",
                    paragraphs = listOf(
                        SlideParagraph(
                            runs = listOf(SlideTextRun("THANK YOU", fontSizePt = 72f, bold = true, colorHex = "#1E1B4B")),
                            alignment = BlockAlignment.CENTER
                        )
                    )
                )
            )
        )
        val fitted = SlideLayoutEngine.fitSlide(slide, 960f, 540f)
        val m = SlideLayoutEngine.measureElement(fitted.elements.first(), 960f, 540f)
        assertEquals("No clipped lines on THANK YOU slide", 0, m.clippedLineCount)
        assertTrue(
            "Word THANK must NEVER be split mid-word into THAN / K!",
            m.wrappedLines.none { it.text.trim() == "THAN" }
        )
        assertTrue(m.wrappedLines.any { it.text.contains("THANK") })
        assertTrue(m.wrappedLines.any { it.text.contains("YOU") })
    }
}

