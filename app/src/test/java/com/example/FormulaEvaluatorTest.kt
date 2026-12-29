package com.example

import com.example.core.common.SheetCell
import com.example.core.common.WorksheetModel
import com.example.core.storage.FormulaEvaluator
import org.junit.Assert.assertEquals
import org.junit.Test

class FormulaEvaluatorTest {

    private fun sampleSheet(): WorksheetModel = WorksheetModel(
        name = "Budget",
        cells = mapOf(
            "A1" to SheetCell("10"),
            "A2" to SheetCell("20"),
            "A3" to SheetCell("30"),
            "A4" to SheetCell("40"),
            "B1" to SheetCell("Alpha"),
            "B2" to SheetCell("Beta"),
            "B3" to SheetCell("Alpha"),
            "C1" to SheetCell("=SUM(A1:A4)"),
            "C2" to SheetCell("=AVERAGE(A1:A4)"),
            "C3" to SheetCell("=COUNTIF(B1:B3, \"Alpha\")"),
            "C4" to SheetCell("=IF(C1>50, \"Over\", \"OK\")"),
            "C5" to SheetCell("=MAX(A1:A4)"),
            "C6" to SheetCell("=MIN(A1:A4)"),
            "C7" to SheetCell("=CONCAT(LEFT(B1,2), RIGHT(B2,2))"),
            "C8" to SheetCell("=SUMIF(B1:B3, \"Alpha\", A1:A3)"),
            "C9" to SheetCell("=XLOOKUP(\"Beta\", B1:B3, A1:A3)"),
            "C10" to SheetCell("=IFS(A1>100, \"High\", A2=20, \"Exact\", TRUE, \"Low\")"),
            "C11" to SheetCell("=INDEX(A1:B3, 2, 2)"),
            "C12" to SheetCell("=MATCH(\"Beta\", B1:B3)"),
            "C13" to SheetCell("=MID(B1, 2, 3)"),
            "C14" to SheetCell("=LEN(B1)"),
            "C15" to SheetCell("=SUM(\$A\$1:\$A\$2)"),
            "C16" to SheetCell("=UPPER(TRIM(\"  uniFiles  \"))"),
            "D1" to SheetCell("=D2"),
            "D2" to SheetCell("=D1")
        )
    )

    @Test
    fun evaluatesStandardExcelFormulas() {
        val sheet = sampleSheet()
        assertEquals("100", FormulaEvaluator.evaluateCellDisplay(sheet, "C1"))
        assertEquals("25", FormulaEvaluator.evaluateCellDisplay(sheet, "C2"))
        assertEquals("2", FormulaEvaluator.evaluateCellDisplay(sheet, "C3"))
        assertEquals("Over", FormulaEvaluator.evaluateCellDisplay(sheet, "C4"))
        assertEquals("40", FormulaEvaluator.evaluateCellDisplay(sheet, "C5"))
        assertEquals("10", FormulaEvaluator.evaluateCellDisplay(sheet, "C6"))
        assertEquals("Alta", FormulaEvaluator.evaluateCellDisplay(sheet, "C7"))
        assertEquals("40", FormulaEvaluator.evaluateCellDisplay(sheet, "C8"))
        assertEquals("20", FormulaEvaluator.evaluateCellDisplay(sheet, "C9"))
    }

    @Test
    fun evaluatesExtendedExcelFormulas() {
        val sheet = sampleSheet()
        assertEquals("Exact", FormulaEvaluator.evaluateCellDisplay(sheet, "C10"))
        assertEquals("Beta", FormulaEvaluator.evaluateCellDisplay(sheet, "C11"))
        assertEquals("2", FormulaEvaluator.evaluateCellDisplay(sheet, "C12"))
        assertEquals("lph", FormulaEvaluator.evaluateCellDisplay(sheet, "C13"))
        assertEquals("5", FormulaEvaluator.evaluateCellDisplay(sheet, "C14"))
        assertEquals("30", FormulaEvaluator.evaluateCellDisplay(sheet, "C15"))
        assertEquals("UNIFILES", FormulaEvaluator.evaluateCellDisplay(sheet, "C16"))
    }

    @Test
    fun detectsCircularReferenceSafely() {
        val sheet = sampleSheet()
        assertEquals("#CYCLE!", FormulaEvaluator.evaluateCellDisplay(sheet, "D1"))
    }
}
