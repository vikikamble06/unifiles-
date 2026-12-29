package com.example

import com.example.core.common.BlockAlignment
import com.example.core.common.CellFormat
import com.example.core.common.CellHAlign
import com.example.core.common.MergedRange
import com.example.core.common.PaperSize
import com.example.core.common.PresentationModel
import com.example.core.common.SheetCell
import com.example.core.common.SlideElement
import com.example.core.common.SlideElementType
import com.example.core.common.SlideModel
import com.example.core.common.SlideParagraph
import com.example.core.common.SlideTableCell
import com.example.core.common.SlideTextRun
import com.example.core.common.SlideTheme
import com.example.core.common.SlideTransitionType
import com.example.core.common.WordBlock
import com.example.core.common.WordBlockType
import com.example.core.common.WordDocumentModel
import com.example.core.common.WorkbookModel
import com.example.core.common.WorksheetModel
import com.example.core.storage.OfficeEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.UUID

class OfficeEngineTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun testDocxA4StyledRoundtrip() {
        val targetFile = File(tempFolder.root, "test_doc.docx")
        val originalDoc = WordDocumentModel(
            title = "Test Document",
            paperSize = PaperSize.A4,
            headerText = "UniFiles Report",
            footerText = "Confidential",
            blocks = listOf(
                WordBlock(
                    id = UUID.randomUUID().toString(),
                    type = WordBlockType.HEADING_1,
                    text = "Main Title",
                    bold = true,
                    fontSizeSp = 22
                ),
                WordBlock(
                    id = UUID.randomUUID().toString(),
                    type = WordBlockType.PARAGRAPH,
                    text = "This is a test paragraph in OOXML format.",
                    alignment = BlockAlignment.CENTER
                ),
                WordBlock(
                    id = UUID.randomUUID().toString(),
                    type = WordBlockType.TABLE,
                    tableRows = listOf(listOf("Col A", "Col B"), listOf("Val 1", "Val 2"))
                )
            )
        )

        val saveRes = OfficeEngine.saveDocx(originalDoc, targetFile)
        assertTrue(saveRes.isSuccess)
        assertTrue(targetFile.exists() && targetFile.length() > 0)

        val loadRes = OfficeEngine.loadDocx(targetFile.readBytes(), "Test Document")
        assertTrue(loadRes.isSuccess)
        val loaded = loadRes.getOrNull()
        assertNotNull(loaded)
        assertEquals(PaperSize.A4, loaded!!.paperSize)
        assertEquals(3, loaded.blocks.size)
        assertEquals("Main Title", loaded.blocks[0].text)
        assertEquals(WordBlockType.HEADING_1, loaded.blocks[0].type)
        assertEquals("This is a test paragraph in OOXML format.", loaded.blocks[1].text)
        assertEquals(WordBlockType.TABLE, loaded.blocks[2].type)
        assertEquals(2, loaded.blocks[2].tableRows.size)
        assertEquals("UniFiles Report", loaded.headerText)
    }

    @Test
    fun testXlsxMultiSheetStylesAndMergesRoundtrip() {
        val targetFile = File(tempFolder.root, "test_sheet.xlsx")
        val originalWb = WorkbookModel(
            title = "Sales Report",
            sheets = listOf(
                WorksheetModel(
                    name = "Q1",
                    tabColorHex = "#3B82F6",
                    frozenRows = 1,
                    mergedRanges = listOf(MergedRange(0, 0, 0, 1)),
                    cells = mapOf(
                        "A1" to SheetCell(raw = "Revenue", bold = true, bgHex = "#DBEAFE", hAlign = CellHAlign.CENTER),
                        "A2" to SheetCell(raw = "1000", format = CellFormat.CURRENCY),
                        "A3" to SheetCell(raw = "2000", format = CellFormat.CURRENCY),
                        "A4" to SheetCell(raw = "=SUM(A2:A3)")
                    )
                ),
                WorksheetModel(
                    name = "Q2",
                    cells = mapOf("A1" to SheetCell(raw = "Forecast"))
                ),
                WorksheetModel(
                    name = "Summary",
                    cells = mapOf("B2" to SheetCell(raw = "42"))
                )
            )
        )

        val saveRes = OfficeEngine.saveXlsx(originalWb, targetFile)
        assertTrue(saveRes.isSuccess)
        assertTrue(targetFile.exists() && targetFile.length() > 0)

        val loadRes = OfficeEngine.loadXlsx(targetFile.readBytes(), "Sales Report")
        assertTrue(loadRes.isSuccess)
        val loaded = loadRes.getOrNull()
        assertNotNull(loaded)
        assertEquals(3, loaded!!.sheets.size)
        assertEquals("Q1", loaded.sheets[0].name)
        assertEquals("Q2", loaded.sheets[1].name)
        assertEquals("Summary", loaded.sheets[2].name)
        assertEquals("Revenue", loaded.sheets[0].cells["A1"]?.raw)
        assertEquals(1, loaded.sheets[0].mergedRanges.size)
        assertEquals(1, loaded.sheets[0].frozenRows)
        assertEquals("=SUM(A2:A3)", loaded.sheets[0].cells["A4"]?.raw)
        assertEquals("Forecast", loaded.sheets[1].cells["A1"]?.raw)
        assertEquals("42", loaded.sheets[2].cells["B2"]?.raw)
    }

    @Test
    fun testPptxRichShapesTableAndTransitionRoundtrip() {
        val targetFile = File(tempFolder.root, "test_deck.pptx")
        val originalDeck = PresentationModel(
            title = "Quarterly Review",
            slides = listOf(
                SlideModel(
                    id = UUID.randomUUID().toString(),
                    title = "Key Deliverables",
                    body = "Launch UniFiles",
                    theme = SlideTheme.MIDNIGHT,
                    transition = SlideTransitionType.PUSH,
                    hasRawFidelityLayout = true,
                    elements = listOf(
                        SlideElement(
                            id = "e1",
                            type = SlideElementType.SHAPE,
                            x = 0.1f, y = 0.1f, width = 0.8f, height = 0.2f,
                            shapePreset = "roundRect",
                            fillHex = "#6E73FF",
                            paragraphs = listOf(SlideParagraph(listOf(SlideTextRun("Literature Review", fontSizePt = 22f, bold = true, colorHex = "#FFFFFF"))))
                        ),
                        SlideElement(
                            id = "e2",
                            type = SlideElementType.TABLE,
                            x = 0.1f, y = 0.4f, width = 0.8f, height = 0.4f,
                            tableRows = listOf(
                                listOf(SlideTableCell("Author", fillHex = "#3B82F6", textColorHex = "#FFFFFF", bold = true), SlideTableCell("Method", fillHex = "#3B82F6", textColorHex = "#FFFFFF", bold = true)),
                                listOf(SlideTableCell("Zhou 2022"), SlideTableCell("Survey"))
                            )
                        )
                    )
                )
            )
        )

        val saveRes = OfficeEngine.savePptx(originalDeck, targetFile)
        assertTrue(saveRes.isSuccess)
        assertTrue(targetFile.exists() && targetFile.length() > 0)

        val loadRes = OfficeEngine.loadPptx(targetFile.readBytes(), "Quarterly Review")
        assertTrue(loadRes.isSuccess)
        val loaded = loadRes.getOrNull()
        assertNotNull(loaded)
        assertEquals(1, loaded!!.slides.size)
        val s = loaded.slides[0]
        assertEquals(SlideTransitionType.PUSH, s.transition)
        assertEquals(2, s.elements.size)
        assertEquals(SlideElementType.SHAPE, s.elements[0].type)
        assertEquals("Literature Review", s.elements[0].plainText)
        assertEquals(SlideElementType.TABLE, s.elements[1].type)
        assertEquals(2, s.elements[1].tableRows.size)
        assertEquals("Zhou 2022", s.elements[1].tableRows[1][0].text)
    }
}
