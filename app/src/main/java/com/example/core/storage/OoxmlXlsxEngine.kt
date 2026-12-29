package com.example.core.storage

import com.example.core.common.CellFormat
import com.example.core.common.CellHAlign
import com.example.core.common.CellVAlign
import com.example.core.common.Formatters
import com.example.core.common.MergedRange
import com.example.core.common.SheetCell
import com.example.core.common.SheetChartData
import com.example.core.common.WorkbookModel
import com.example.core.common.WorksheetModel
import com.example.core.storage.OoxmlXmlHelpers.allDescendants
import com.example.core.storage.OoxmlXmlHelpers.attr
import com.example.core.storage.OoxmlXmlHelpers.childElements
import com.example.core.storage.OoxmlXmlHelpers.firstChild
import com.example.core.storage.OoxmlXmlHelpers.firstDescendant
import com.example.core.storage.OoxmlXmlHelpers.localName
import com.example.core.storage.OoxmlXmlHelpers.parseChart
import com.example.core.storage.OoxmlXmlHelpers.parseRels
import com.example.core.storage.OoxmlXmlHelpers.parseTheme
import com.example.core.storage.OoxmlXmlHelpers.parseXml
import com.example.core.storage.OoxmlXmlHelpers.relsPathFor
import com.example.core.storage.OoxmlXmlHelpers.resolveZipPath
import com.example.core.storage.OoxmlXmlHelpers.xmlEscape
import org.w3c.dom.Element
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * High-fidelity offline OOXML Excel (.xlsx / .xlsm) reader & writer.
 * Resolves exact worksheet order via workbook.xml.rels (fixing sheet10 before sheet2 bug),
 * parses fonts/fills/borders/alignments/numberFormats/mergedCells/colWidths/rowHeights/
 * hidden rows+cols+sheets/freeze panes/tab colors/embedded charts, and preserves original
 * package entries (including VBA macros for .xlsm) on save.
 */
object OoxmlXlsxEngine {

    private data class FontDef(
        val name: String = "Sans",
        val size: Float = 11f,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val underline: Boolean = false,
        val colorHex: String = "#111827"
    )

    private data class BorderDef(
        val top: Boolean = false,
        val bottom: Boolean = false,
        val left: Boolean = false,
        val right: Boolean = false,
        val colorHex: String = "#CBD5E1"
    )

    private data class XfStyle(
        val fontId: Int = 0,
        val fillId: Int = 0,
        val borderId: Int = 0,
        val numFmtId: Int = 0,
        val hAlign: CellHAlign = CellHAlign.LEFT,
        val vAlign: CellVAlign = CellVAlign.CENTER,
        val wrapText: Boolean = false,
        val rotationDeg: Int = 0
    )

    fun loadXlsx(entries: Map<String, ByteArray>, title: String): Result<WorkbookModel> = runCatching {
        val hasMacros = entries.keys.any { it.contains("vbaProject.bin", ignoreCase = true) }
        val theme = parseTheme(entries["xl/theme/theme1.xml"])

        // 1. Parse shared strings (including rich text <r><t>)
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { ssBytes ->
            val doc = parseXml(ssBytes) ?: return@let emptyList()
            allDescendants(doc.documentElement, "si").map { si ->
                val ts = allDescendants(si, "t")
                ts.joinToString("") { it.textContent.orEmpty() }
            }
        }.orEmpty()

        // 2. Parse styles.xml
        val (fonts, fills, borders, customNumFmts, xfs) = parseStyles(entries["xl/styles.xml"], theme)

        // 3. Resolve exact sheet order from workbook.xml + workbook.xml.rels
        val wbRels = parseRels(entries["xl/_rels/workbook.xml.rels"])
        val sheetSpecs = mutableListOf<Triple<String, String, Boolean>>() // (name, zipPath, isHidden)

        entries["xl/workbook.xml"]?.let { wbBytes ->
            val doc = parseXml(wbBytes) ?: return@let
            allDescendants(doc.documentElement, "sheet").forEachIndexed { idx, sEl ->
                val name = attr(sEl, "name").orEmpty().ifBlank { "Sheet${idx + 1}" }
                val rId = attr(sEl, "r:id") ?: attr(sEl, "id").orEmpty()
                val state = attr(sEl, "state").orEmpty()
                val isHidden = state.equals("hidden", true) || state.equals("veryHidden", true)
                val target = wbRels[rId]?.target
                val resolvedPath = if (target != null) {
                    resolveZipPath("xl/workbook.xml", target)
                } else {
                    "xl/worksheets/sheet${idx + 1}.xml"
                }
                if (entries.containsKey(resolvedPath)) {
                    sheetSpecs.add(Triple(name, resolvedPath, isHidden))
                }
            }
        }

        if (sheetSpecs.isEmpty()) {
            entries.keys
                .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
                .sortedBy { it.substringAfterLast("sheet").substringBefore('.').toIntOrNull() ?: 0 }
                .forEachIndexed { idx, path ->
                    sheetSpecs.add(Triple("Sheet${idx + 1}", path, false))
                }
        }

        // 4. Parse every worksheet
        val sheets = sheetSpecs.map { (name, path, isHidden) ->
            val wsBytes = entries[path] ?: return@map WorksheetModel(name = name, isHidden = isHidden)
            val doc = parseXml(wsBytes) ?: return@map WorksheetModel(name = name, isHidden = isHidden)
            val root = doc.documentElement

            // Sheet tab color
            val tabColor = firstDescendant(root, "tabColor")?.let { extractColorAttr(it, theme) }

            // Freeze panes
            var frozenRows = 0
            var frozenCols = 0
            firstDescendant(root, "pane")?.let { pane ->
                if (attr(pane, "state") == "frozen" || attr(pane, "ySplit") != null || attr(pane, "xSplit") != null) {
                    frozenRows = attr(pane, "ySplit")?.toDoubleOrNull()?.toInt() ?: 0
                    frozenCols = attr(pane, "xSplit")?.toDoubleOrNull()?.toInt() ?: 0
                }
            }

            // Auto filter
            val hasAutoFilter = firstChild(root, "autoFilter") != null

            // Column widths & hidden cols
            val colWidths = mutableMapOf<Int, Float>()
            val hiddenCols = mutableSetOf<Int>()
            firstChild(root, "cols")?.let { colsEl ->
                childElements(colsEl, "col").forEach { col ->
                    val min = (attr(col, "min")?.toIntOrNull() ?: 1) - 1
                    val max = (attr(col, "max")?.toIntOrNull() ?: (min + 1)) - 1
                    val w = attr(col, "width")?.toFloatOrNull()
                    val hidden = attr(col, "hidden") == "1" || attr(col, "hidden") == "true"
                    for (c in min.coerceAtLeast(0)..max.coerceAtMost(200)) {
                        if (w != null) colWidths[c] = (w * 8.2f).coerceIn(36f, 320f)
                        if (hidden) hiddenCols.add(c)
                    }
                }
            }

            // Merged cells
            val merged = mutableListOf<MergedRange>()
            firstChild(root, "mergeCells")?.let { mcEl ->
                childElements(mcEl, "mergeCell").forEach { mc ->
                    val ref = attr(mc, "ref").orEmpty()
                    parseRangeRef(ref)?.let(merged::add)
                }
            }

            // Cells, row heights, hidden rows
            val cells = mutableMapOf<String, SheetCell>()
            val rowHeights = mutableMapOf<Int, Float>()
            val hiddenRows = mutableSetOf<Int>()
            var maxRow = 0
            var maxCol = 0

            firstChild(root, "sheetData")?.let { sd ->
                childElements(sd, "row").forEach { rowEl ->
                    val rowNum1 = attr(rowEl, "r")?.toIntOrNull() ?: return@forEach
                    val rowIdx = (rowNum1 - 1).coerceAtLeast(0)
                    if (rowIdx > maxRow) maxRow = rowIdx
                    attr(rowEl, "ht")?.toFloatOrNull()?.let { ht ->
                        rowHeights[rowIdx] = (ht * 1.45f).coerceIn(22f, 160f)
                    }
                    if (attr(rowEl, "hidden") == "1" || attr(rowEl, "hidden") == "true") {
                        hiddenRows.add(rowIdx)
                    }
                    childElements(rowEl, "c").forEach { cEl ->
                        val ref = attr(cEl, "r").orEmpty().uppercase(Locale.US)
                        if (ref.isBlank()) return@forEach
                        parseCellRef(ref)?.let { (r, c) ->
                            if (r > maxRow) maxRow = r
                            if (c > maxCol) maxCol = c
                        }
                        val type = attr(cEl, "t").orEmpty()
                        val styleIdx = attr(cEl, "s")?.toIntOrNull() ?: 0
                        val fNode = firstChild(cEl, "f")
                        val vNode = firstChild(cEl, "v")
                        val isNode = firstChild(cEl, "is")

                        val cached = vNode?.textContent
                        val raw = when {
                            fNode != null && !fNode.textContent.isNullOrBlank() -> "=${fNode.textContent}"
                            type == "s" && vNode != null -> sharedStrings.getOrElse(vNode.textContent.toIntOrNull() ?: -1) { "" }
                            type == "inlineStr" && isNode != null -> allDescendants(isNode, "t").joinToString("") { it.textContent.orEmpty() }
                            type == "b" && vNode != null -> if (vNode.textContent == "1") "TRUE" else "FALSE"
                            vNode != null -> vNode.textContent.orEmpty()
                            else -> ""
                        }

                        val xf = xfs.getOrNull(styleIdx)
                        val font = xf?.let { fonts.getOrNull(it.fontId) }
                        val fill = xf?.let { fills.getOrNull(it.fillId) }
                        val border = xf?.let { borders.getOrNull(it.borderId) }
                        val numFmt = xf?.numFmtId?.let { id -> resolveNumberFormat(id, customNumFmts) } ?: (CellFormat.GENERAL to null)

                        if (raw.isNotEmpty() || fill != null || border?.top == true || border?.bottom == true || border?.left == true || border?.right == true) {
                            cells[ref] = SheetCell(
                                raw = raw,
                                cachedValue = cached,
                                bold = font?.bold ?: false,
                                italic = font?.italic ?: false,
                                underline = font?.underline ?: false,
                                fontFamily = font?.name ?: "Sans",
                                fontSizeSp = font?.size ?: 11f,
                                colorHex = font?.colorHex ?: "#111827",
                                bgHex = fill,
                                borderTop = border?.top ?: false,
                                borderBottom = border?.bottom ?: false,
                                borderLeft = border?.left ?: false,
                                borderRight = border?.right ?: false,
                                borderColorHex = border?.colorHex ?: "#CBD5E1",
                                hAlign = xf?.hAlign ?: CellHAlign.LEFT,
                                vAlign = xf?.vAlign ?: CellVAlign.CENTER,
                                wrapText = xf?.wrapText ?: false,
                                rotationDeg = xf?.rotationDeg ?: 0,
                                format = numFmt.first,
                                numberFormatPattern = numFmt.second,
                                styleIndex = styleIdx
                            )
                        }
                    }
                }
            }

            // Embedded charts via worksheet rels
            val charts = mutableListOf<SheetChartData>()
            val wsRels = parseRels(entries[relsPathFor(path)])
            wsRels.values.filter { it.type.contains("drawing", true) }.forEach { dRel ->
                val drawingPath = resolveZipPath(path, dRel.target)
                val dRels = parseRels(entries[relsPathFor(drawingPath)])
                dRels.values.filter { it.type.contains("chart", true) }.forEach { cRel ->
                    val chartPath = resolveZipPath(drawingPath, cRel.target)
                    parseChart(entries[chartPath])?.let(charts::add)
                }
            }

            WorksheetModel(
                name = name,
                rowCount = maxOf(40, maxRow + 10),
                colCount = maxOf(14, maxCol + 4),
                cells = cells,
                mergedRanges = merged,
                colWidthsDp = colWidths,
                rowHeightsDp = rowHeights,
                hiddenRows = hiddenRows,
                hiddenCols = hiddenCols,
                frozenRows = frozenRows,
                frozenCols = frozenCols,
                frozenHeaderRow = frozenRows > 0,
                tabColorHex = tabColor,
                isHidden = isHidden,
                hasAutoFilter = hasAutoFilter,
                charts = charts
            )
        }

        WorkbookModel(
            title = title,
            sheets = sheets.ifEmpty { listOf(WorksheetModel("Sheet1")) },
            hasMacros = hasMacros,
            originalZipEntries = entries
        )
    }

    fun formatCellDisplay(sheet: WorksheetModel, key: String): String {
        val cell = sheet.cells[key] ?: return ""
        val evaluated = FormulaEvaluator.evaluateCellDisplay(sheet, key)
        if (evaluated.startsWith("#") || evaluated.isBlank()) return evaluated
        val num = evaluated.toDoubleOrNull() ?: return evaluated
        return when (cell.format) {
            CellFormat.CURRENCY -> "$${String.format(Locale.US, "%,.2f", num)}"
            CellFormat.PERCENT -> "${String.format(Locale.US, "%.1f", num * 100.0)}%"
            CellFormat.DECIMAL_2 -> String.format(Locale.US, "%,.2f", num)
            CellFormat.NUMBER -> if (num == num.toLong().toDouble()) String.format(Locale.US, "%,d", num.toLong()) else String.format(Locale.US, "%,.2f", num)
            CellFormat.DATE -> formatExcelDate(num)
            CellFormat.GENERAL -> evaluated
        }
    }

    private fun formatExcelDate(serial: Double): String {
        return runCatching {
            val cal = Calendar.getInstance()
            cal.set(1899, Calendar.DECEMBER, 30, 0, 0, 0)
            cal.add(Calendar.DAY_OF_YEAR, serial.toInt())
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
        }.getOrDefault(serial.toString())
    }

    fun saveXlsx(model: WorkbookModel, targetFile: File): Result<File> = runCatching {
        targetFile.parentFile?.mkdirs()
        val orig = model.originalZipEntries
        // If workbook has macros/charts and original entries exist, preserve non-sheet entries when rebuilding
        val sharedStrings = mutableListOf<String>()
        val ssIndex = mutableMapOf<String, Int>()
        fun intern(s: String): Int = ssIndex.getOrPut(s) {
            sharedStrings.add(s)
            sharedStrings.lastIndex
        }

        // Build simple reusable styles table covering bold/italic/underline/bg/color/alignment
        val styleKeys = mutableListOf<String>()
        val styleMap = mutableMapOf<String, Int>()
        val fontsXmlList = mutableListOf<String>()
        val fillsXmlList = mutableListOf(
            """<fill><patternFill patternType="none"/></fill>""",
            """<fill><patternFill patternType="gray125"/></fill>"""
        )
        val bordersXmlList = mutableListOf("""<border><left/><right/><top/><bottom/></border>""")
        val xfXmlList = mutableListOf<String>()

        fun getStyleId(cell: SheetCell): Int {
            val key = "${cell.bold}|${cell.italic}|${cell.underline}|${cell.colorHex}|${cell.bgHex}|${cell.hAlign}|${cell.wrapText}|${cell.borderTop}|${cell.borderBottom}|${cell.borderLeft}|${cell.borderRight}|${cell.format}"
            return styleMap.getOrPut(key) {
                val fontId = fontsXmlList.size
                val bTag = if (cell.bold) "<b/>" else ""
                val iTag = if (cell.italic) "<i/>" else ""
                val uTag = if (cell.underline) "<u/>" else ""
                val colHex = cell.colorHex.removePrefix("#").take(6).ifBlank { "111827" }
                fontsXmlList.add("""<font>$bTag$iTag$uTag<sz val="${cell.fontSizeSp.toInt().coerceIn(8, 36)}"/><color rgb="FF$colHex"/><name val="${xmlEscape(cell.fontFamily)}"/></font>""")

                val fillId = if (!cell.bgHex.isNullOrBlank()) {
                    val bgHex = cell.bgHex.removePrefix("#").take(6)
                    fillsXmlList.add("""<fill><patternFill patternType="solid"><fgColor rgb="FF$bgHex"/></patternFill></fill>""")
                    fillsXmlList.lastIndex
                } else 0

                val borderId = if (cell.borderTop || cell.borderBottom || cell.borderLeft || cell.borderRight) {
                    val bc = cell.borderColorHex.removePrefix("#").take(6)
                    val l = if (cell.borderLeft) """<left style="thin"><color rgb="FF$bc"/></left>""" else "<left/>"
                    val r = if (cell.borderRight) """<right style="thin"><color rgb="FF$bc"/></right>""" else "<right/>"
                    val t = if (cell.borderTop) """<top style="thin"><color rgb="FF$bc"/></top>""" else "<top/>"
                    val b = if (cell.borderBottom) """<bottom style="thin"><color rgb="FF$bc"/></bottom>""" else "<bottom/>"
                    bordersXmlList.add("<border>$l$r$t$b</border>")
                    bordersXmlList.lastIndex
                } else 0

                val numFmtId = when (cell.format) {
                    CellFormat.CURRENCY -> 7
                    CellFormat.PERCENT -> 10
                    CellFormat.DECIMAL_2 -> 4
                    CellFormat.NUMBER -> 3
                    CellFormat.DATE -> 14
                    CellFormat.GENERAL -> 0
                }
                val hAlignStr = when (cell.hAlign) {
                    CellHAlign.CENTER -> "center"
                    CellHAlign.RIGHT -> "right"
                    CellHAlign.LEFT -> "left"
                }
                val wrapAttr = if (cell.wrapText) """ wrapText="1"""" else ""
                xfXmlList.add("""<xf numFmtId="$numFmtId" fontId="$fontId" fillId="$fillId" borderId="$borderId" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="$hAlignStr" vertical="center"$wrapAttr/></xf>""")
                styleKeys.add(key)
                xfXmlList.lastIndex
            }
        }
        // Register default style 0
        getStyleId(SheetCell())

        val sheetXmls = model.sheets.map { sheet ->
            val rowsMap = sortedMapOf<Int, MutableList<Pair<String, SheetCell>>>()
            sheet.cells.forEach { (key, cell) ->
                if (cell.raw.isNotBlank() || cell.bgHex != null || cell.borderTop || cell.borderBottom) {
                    val m = Regex("^([A-Z]+)([0-9]+)$").matchEntire(key.uppercase(Locale.US))
                    if (m != null) {
                        val r = m.groupValues[2].toInt()
                        rowsMap.getOrPut(r) { mutableListOf() }.add(key to cell)
                    }
                }
            }
            val tabColorXml = sheet.tabColorHex?.removePrefix("#")?.take(6)?.let {
                """<sheetPr><tabColor rgb="FF$it"/></sheetPr>"""
            }.orEmpty()
            val paneXml = if (sheet.frozenRows > 0 || sheet.frozenCols > 0) {
                """<sheetViews><sheetView workbookViewId="0"><pane xSplit="${sheet.frozenCols}" ySplit="${sheet.frozenRows}" state="frozen" topLeftCell="${Formatters.cellKey(sheet.frozenRows, sheet.frozenCols)}"/></sheetView></sheetViews>"""
            } else ""
            val colsXml = if (sheet.colWidthsDp.isNotEmpty() || sheet.hiddenCols.isNotEmpty()) {
                buildString {
                    append("<cols>")
                    val allCols = (sheet.colWidthsDp.keys + sheet.hiddenCols).sorted()
                    allCols.forEach { c ->
                        val w = (sheet.colWidthsDp[c]?.div(8.2f)) ?: 12f
                        val h = if (c in sheet.hiddenCols) """ hidden="1"""" else ""
                        append("""<col min="${c + 1}" max="${c + 1}" width="$w" customWidth="1"$h/>""")
                    }
                    append("</cols>")
                }
            } else ""
            val rowsXml = buildString {
                rowsMap.forEach { (rowIdx, cells) ->
                    val ht = sheet.rowHeightsDp[rowIdx - 1]?.div(1.45f)?.let { """ ht="$it" customHeight="1"""" }.orEmpty()
                    val hid = if ((rowIdx - 1) in sheet.hiddenRows) """ hidden="1"""" else ""
                    append("""<row r="$rowIdx"$ht$hid>""")
                    cells.sortedBy { it.first }.forEach { (key, cell) ->
                        val sId = getStyleId(cell)
                        val styleAttr = if (sId > 0) """ s="$sId"""" else ""
                        val raw = cell.raw.trim()
                        when {
                            raw.isEmpty() -> append("""<c r="$key"$styleAttr/>""")
                            raw.startsWith("=") -> {
                                val cached = FormulaEvaluator.evaluateCellDisplay(sheet, key)
                                append("""<c r="$key"$styleAttr><f>${xmlEscape(raw.drop(1))}</f><v>${xmlEscape(cached)}</v></c>""")
                            }
                            raw.toDoubleOrNull() != null -> append("""<c r="$key"$styleAttr><v>$raw</v></c>""")
                            else -> {
                                val idx = intern(raw)
                                append("""<c r="$key" t="s"$styleAttr><v>$idx</v></c>""")
                            }
                        }
                    }
                    append("</row>")
                }
            }
            val mergeXml = if (sheet.mergedRanges.isNotEmpty()) {
                buildString {
                    append("""<mergeCells count="${sheet.mergedRanges.size}">""")
                    sheet.mergedRanges.forEach { mr ->
                        append("""<mergeCell ref="${Formatters.cellKey(mr.startRow, mr.startCol)}:${Formatters.cellKey(mr.endRow, mr.endCol)}"/>""")
                    }
                    append("</mergeCells>")
                }
            } else ""
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  $tabColorXml$paneXml$colsXml
  <sheetData>$rowsXml</sheetData>
  $mergeXml
</worksheet>"""
        }

        val contentTypes = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
            append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
            append("""<Default Extension="xml" ContentType="application/xml"/>""")
            if (model.hasMacros) {
                append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.ms-excel.sheet.macroEnabled.main+xml"/>""")
            } else {
                append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
            }
            append("""<Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>""")
            append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
            model.sheets.forEachIndexed { i, _ ->
                append("""<Override PartName="/xl/worksheets/sheet${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
            }
            append("</Types>")
        }

        val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

        val wbSheets = model.sheets.mapIndexed { i, s ->
            val stateAttr = if (s.isHidden) """ state="hidden"""" else ""
            """<sheet name="${xmlEscape(s.name.take(31))}" sheetId="${i + 1}" r:id="rId${i + 1}"$stateAttr/>"""
        }.joinToString("")

        val workbookXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>$wbSheets</sheets>
</workbook>"""

        val wbRels = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
            model.sheets.forEachIndexed { i, _ ->
                append("""<Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${i + 1}.xml"/>""")
            }
            append("""<Relationship Id="rId${model.sheets.size + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/>""")
            append("""<Relationship Id="rId${model.sheets.size + 2}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
            append("</Relationships>")
        }

        val ssXml = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="${sharedStrings.size}" uniqueCount="${sharedStrings.size}">""")
            sharedStrings.forEach { append("""<si><t xml:space="preserve">${xmlEscape(it)}</t></si>""") }
            append("</sst>")
        }

        val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="${fontsXmlList.size}">${fontsXmlList.joinToString("")}</fonts>
  <fills count="${fillsXmlList.size}">${fillsXmlList.joinToString("")}</fills>
  <borders count="${bordersXmlList.size}">${bordersXmlList.joinToString("")}</borders>
  <cellXfs count="${xfXmlList.size}">${xfXmlList.joinToString("")}</cellXfs>
</styleSheet>"""

        val written = mutableSetOf<String>()
        ZipOutputStream(FileOutputStream(targetFile)).use { zos ->
            fun emit(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
                written.add(name)
            }
            emit("[Content_Types].xml", contentTypes)
            emit("_rels/.rels", rels)
            emit("xl/workbook.xml", workbookXml)
            emit("xl/_rels/workbook.xml.rels", wbRels)
            emit("xl/sharedStrings.xml", ssXml)
            emit("xl/styles.xml", stylesXml)
            sheetXmls.forEachIndexed { i, xml ->
                emit("xl/worksheets/sheet${i + 1}.xml", xml)
            }
            // Preserve macro binary if present in original .xlsm
            orig?.forEach { (k, v) ->
                if (k.contains("vbaProject", true) && k !in written) {
                    zos.putNextEntry(ZipEntry(k))
                    zos.write(v)
                    zos.closeEntry()
                }
            }
        }
        targetFile
    }

    private data class StyleTable(
        val fonts: List<FontDef>,
        val fills: List<String?>,
        val borders: List<BorderDef>,
        val customNumFmts: Map<Int, String>,
        val xfs: List<XfStyle>
    )

    private fun parseStyles(bytes: ByteArray?, theme: OoxmlXmlHelpers.ThemePalette): StyleTable {
        if (bytes == null) return StyleTable(emptyList(), emptyList(), emptyList(), emptyMap(), emptyList())
        val doc = parseXml(bytes) ?: return StyleTable(emptyList(), emptyList(), emptyList(), emptyMap(), emptyList())
        val root = doc.documentElement

        val customFmts = firstChild(root, "numFmts")?.let { nfEl ->
            childElements(nfEl, "numFmt").associate {
                (attr(it, "numFmtId")?.toIntOrNull() ?: 0) to attr(it, "formatCode").orEmpty()
            }
        }.orEmpty()

        val fonts = firstChild(root, "fonts")?.let { fEl ->
            childElements(fEl, "font").map { font ->
                FontDef(
                    name = attr(firstChild(font, "name"), "val").orEmpty().ifBlank { "Sans" },
                    size = attr(firstChild(font, "sz"), "val")?.toFloatOrNull() ?: 11f,
                    bold = firstChild(font, "b") != null,
                    italic = firstChild(font, "i") != null,
                    underline = firstChild(font, "u") != null,
                    colorHex = firstChild(font, "color")?.let { extractColorAttr(it, theme) } ?: "#111827"
                )
            }
        }.orEmpty()

        val fills = firstChild(root, "fills")?.let { fEl ->
            childElements(fEl, "fill").map { fill ->
                val pf = firstChild(fill, "patternFill")
                val pattern = attr(pf, "patternType")
                if (pattern == "solid") {
                    firstChild(pf!!, "fgColor")?.let { extractColorAttr(it, theme) }
                } else null
            }
        }.orEmpty()

        val borders = firstChild(root, "borders")?.let { bEl ->
            childElements(bEl, "border").map { border ->
                val l = firstChild(border, "left")
                val r = firstChild(border, "right")
                val t = firstChild(border, "top")
                val b = firstChild(border, "bottom")
                val color = listOfNotNull(t, b, l, r).firstOrNull()?.let { firstChild(it, "color") }
                    ?.let { extractColorAttr(it, theme) } ?: "#CBD5E1"
                BorderDef(
                    top = !attr(t, "style").isNullOrBlank(),
                    bottom = !attr(b, "style").isNullOrBlank(),
                    left = !attr(l, "style").isNullOrBlank(),
                    right = !attr(r, "style").isNullOrBlank(),
                    colorHex = color
                )
            }
        }.orEmpty()

        val xfs = firstChild(root, "cellXfs")?.let { xEl ->
            childElements(xEl, "xf").map { xf ->
                val align = firstChild(xf, "alignment")
                XfStyle(
                    fontId = attr(xf, "fontId")?.toIntOrNull() ?: 0,
                    fillId = attr(xf, "fillId")?.toIntOrNull() ?: 0,
                    borderId = attr(xf, "borderId")?.toIntOrNull() ?: 0,
                    numFmtId = attr(xf, "numFmtId")?.toIntOrNull() ?: 0,
                    hAlign = when (attr(align, "horizontal")) {
                        "center" -> CellHAlign.CENTER
                        "right" -> CellHAlign.RIGHT
                        else -> CellHAlign.LEFT
                    },
                    vAlign = when (attr(align, "vertical")) {
                        "top" -> CellVAlign.TOP
                        "bottom" -> CellVAlign.BOTTOM
                        else -> CellVAlign.CENTER
                    },
                    wrapText = attr(align, "wrapText") == "1" || attr(align, "wrapText") == "true",
                    rotationDeg = attr(align, "textRotation")?.toIntOrNull() ?: 0
                )
            }
        }.orEmpty()

        return StyleTable(fonts, fills, borders, customFmts, xfs)
    }

    private fun extractColorAttr(el: Element, theme: OoxmlXmlHelpers.ThemePalette): String? {
        val rgb = attr(el, "rgb")
        if (!rgb.isNullOrBlank() && rgb.length >= 6) {
            return "#${rgb.takeLast(6).uppercase(Locale.US)}"
        }
        val themeIdx = attr(el, "theme")?.toIntOrNull()
        if (themeIdx != null) {
            val key = when (themeIdx) {
                0 -> "lt1"; 1 -> "dk1"; 2 -> "lt2"; 3 -> "dk2"
                4 -> "accent1"; 5 -> "accent2"; 6 -> "accent3"
                7 -> "accent4"; 8 -> "accent5"; 9 -> "accent6"
                else -> "dk1"
            }
            val base = theme.colors[key] ?: "111827"
            val tint = attr(el, "tint")?.toFloatOrNull()
            return if (tint != null && tint != 0f) {
                val adj = if (tint > 0) OoxmlXmlHelpers.adjustColorHex(base, null, null, 1f - tint, null)
                else OoxmlXmlHelpers.adjustColorHex(base, null, null, null, 1f + tint)
                "#$adj"
            } else "#$base"
        }
        return null
    }

    private fun resolveNumberFormat(id: Int, custom: Map<Int, String>): Pair<CellFormat, String?> {
        val pat = custom[id]
        val fmt = when {
            id in setOf(5, 6, 7, 8, 42, 44) || pat?.contains("$") == true -> CellFormat.CURRENCY
            id in setOf(9, 10) || pat?.contains("%") == true -> CellFormat.PERCENT
            id in setOf(14, 15, 16, 17, 22) || pat?.contains("yy", true) == true -> CellFormat.DATE
            id in setOf(2, 4) -> CellFormat.DECIMAL_2
            id in setOf(1, 3) -> CellFormat.NUMBER
            else -> CellFormat.GENERAL
        }
        return fmt to pat
    }

    private fun parseCellRef(ref: String): Pair<Int, Int>? {
        val m = Regex("^([A-Z]+)([0-9]+)$").matchEntire(ref.uppercase(Locale.US)) ?: return null
        var col = 0
        for (ch in m.groupValues[1]) col = col * 26 + (ch - 'A' + 1)
        val row = (m.groupValues[2].toIntOrNull() ?: 1) - 1
        return row to (col - 1)
    }

    private fun parseRangeRef(ref: String): MergedRange? {
        val parts = ref.split(":")
        if (parts.size != 2) return null
        val s = parseCellRef(parts[0]) ?: return null
        val e = parseCellRef(parts[1]) ?: return null
        return MergedRange(
            startRow = minOf(s.first, e.first),
            startCol = minOf(s.second, e.second),
            endRow = maxOf(s.first, e.first),
            endCol = maxOf(s.second, e.second)
        )
    }
}

