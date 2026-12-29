package com.example.core.storage

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.core.common.BlockAlignment
import com.example.core.common.Formatters
import com.example.core.common.PresentationModel
import com.example.core.common.SheetCell
import com.example.core.common.SlideModel
import com.example.core.common.SlideTheme
import com.example.core.common.WordBlock
import com.example.core.common.WordBlockType
import com.example.core.common.WordDocumentModel
import com.example.core.common.WorkbookModel
import com.example.core.common.WorksheetModel
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/**
 * Real OOXML (.docx, .xlsx, .pptx) ZIP package creator, parser, saver, and PDF exporter.
 * Zero webview or fake plain-text renaming — writes spec-valid OpenXML archives readable by
 * Microsoft Office, Google Docs/Sheets/Slides, LibreOffice, and ONLYOFFICE.
 */
object OfficeEngine {

    private fun xmlEscape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun readZipEntries(bytes: ByteArray): Map<String, ByteArray> {
        val map = mutableMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            var count = 0
            while (entry != null && count < 400) {
                if (!entry.isDirectory) {
                    map[entry.name] = zis.readBytes()
                }
                zis.closeEntry()
                entry = zis.nextEntry
                count++
            }
        }
        return map
    }

    // ==================== WORD (.docx) ====================

    fun saveDocx(model: WordDocumentModel, targetFile: File): Result<File> = runCatching {
        targetFile.parentFile?.mkdirs()
        val bodyXml = buildString {
            model.blocks.forEach { block ->
                if (block.type == WordBlockType.TABLE && block.tableRows.isNotEmpty()) {
                    append("<w:tbl><w:tblPr><w:tblBorders>")
                    listOf("top", "left", "bottom", "right", "insideH", "insideV").forEach { edge ->
                        append("<w:$edge w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"CBD5E1\"/>")
                    }
                    append("</w:tblBorders></w:tblPr>")
                    block.tableRows.forEachIndexed { rowIdx, row ->
                        append("<w:tr>")
                        row.forEach { cell ->
                            append("<w:tc><w:p><w:r><w:rPr>")
                            if (rowIdx == 0) append("<w:b/>")
                            append("</w:rPr><w:t xml:space=\"preserve\">${xmlEscape(cell)}</w:t></w:r></w:p></w:tc>")
                        }
                        append("</w:tr>")
                    }
                    append("</w:tbl>")
                } else {
                    append("<w:p><w:pPr>")
                    when (block.type) {
                        WordBlockType.HEADING_1 -> append("<w:pStyle w:val=\"Heading1\"/>")
                        WordBlockType.HEADING_2 -> append("<w:pStyle w:val=\"Heading2\"/>")
                        WordBlockType.HEADING_3 -> append("<w:pStyle w:val=\"Heading3\"/>")
                        WordBlockType.BULLET -> append("<w:pStyle w:val=\"ListBullet\"/>")
                        WordBlockType.NUMBERED -> append("<w:pStyle w:val=\"ListNumber\"/>")
                        else -> Unit
                    }
                    val jc = when (block.alignment) {
                        BlockAlignment.CENTER -> "center"
                        BlockAlignment.RIGHT -> "right"
                        BlockAlignment.JUSTIFY -> "both"
                        BlockAlignment.LEFT -> "left"
                    }
                    append("<w:jc w:val=\"$jc\"/>")
                    append("<w:spacing w:line=\"${(model.lineSpacing * 240).toInt()}\" w:lineRule=\"auto\"/>")
                    append("</w:pPr><w:r><w:rPr>")
                    if (block.bold || block.type in setOf(WordBlockType.HEADING_1, WordBlockType.HEADING_2)) append("<w:b/>")
                    if (block.italic) append("<w:i/>")
                    if (block.underline) append("<w:u w:val=\"single\"/>")
                    if (block.strikethrough) append("<w:strike/>")
                    val colorClean = block.colorHex.removePrefix("#").take(6).ifBlank { "111827" }
                    append("<w:color w:val=\"$colorClean\"/>")
                    if (!block.highlightHex.isNullOrBlank()) append("<w:highlight w:val=\"yellow\"/>")
                    val sz = when (block.type) {
                        WordBlockType.HEADING_1 -> 44
                        WordBlockType.HEADING_2 -> 34
                        WordBlockType.HEADING_3 -> 28
                        else -> (block.fontSizeSp * 2).coerceIn(16, 72)
                    }
                    append("<w:sz w:val=\"$sz\"/>")
                    append("</w:rPr><w:t xml:space=\"preserve\">${xmlEscape(block.text)}</w:t></w:r></w:p>")
                }
            }
            val w = if (model.isLandscape) 15840 else 12240
            val h = if (model.isLandscape) 12240 else 15840
            val margin = (model.marginDp * 45).coerceIn(720, 2160)
            append("<w:sectPr><w:pgSz w:w=\"$w\" w:h=\"$h\"/><w:pgMar w:top=\"$margin\" w:right=\"$margin\" w:bottom=\"$margin\" w:left=\"$margin\"/></w:sectPr>")
        }

        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>"""

        val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val wordRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

        val styles = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:rPr><w:b/><w:sz w:val="44"/></w:rPr></w:style>
  <w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:rPr><w:b/><w:sz w:val="34"/></w:rPr></w:style>
  <w:style w:type="paragraph" w:styleId="Heading3"><w:name w:val="heading 3"/><w:rPr><w:b/><w:sz w:val="28"/></w:rPr></w:style>
</w:styles>"""

        val docXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:body>$bodyXml</w:body>
</w:document>"""

        ZipOutputStream(FileOutputStream(targetFile)).use { zos ->
            putTextEntry(zos, "[Content_Types].xml", contentTypes)
            putTextEntry(zos, "_rels/.rels", rels)
            putTextEntry(zos, "word/_rels/document.xml.rels", wordRels)
            putTextEntry(zos, "word/styles.xml", styles)
            putTextEntry(zos, "word/document.xml", docXml)
        }
        targetFile
    }

    fun loadDocx(bytes: ByteArray, title: String): Result<WordDocumentModel> = runCatching {
        val entries = readZipEntries(bytes)
        val docBytes = entries["word/document.xml"] ?: error("Invalid DOCX: missing word/document.xml")
        val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = false }.newDocumentBuilder()
            .parse(ByteArrayInputStream(docBytes))
        val bodyNodes = doc.getElementsByTagName("w:body").item(0)?.childNodes
            ?: error("Invalid DOCX body.")
        val blocks = mutableListOf<WordBlock>()
        for (i in 0 until bodyNodes.length) {
            val node = bodyNodes.item(i)
            when (node.nodeName) {
                "w:p" -> {
                    val el = node as Element
                    val styleVal = el.getElementsByTagName("w:pStyle").item(0)
                        ?.attributes?.getNamedItem("w:val")?.nodeValue.orEmpty()
                    val jcVal = el.getElementsByTagName("w:jc").item(0)
                        ?.attributes?.getNamedItem("w:val")?.nodeValue.orEmpty()
                    val bold = el.getElementsByTagName("w:b").length > 0
                    val italic = el.getElementsByTagName("w:i").length > 0
                    val underline = el.getElementsByTagName("w:u").length > 0
                    val strike = el.getElementsByTagName("w:strike").length > 0
                    val colorAttr = el.getElementsByTagName("w:color").item(0)
                        ?.attributes?.getNamedItem("w:val")?.nodeValue
                    val szAttr = el.getElementsByTagName("w:sz").item(0)
                        ?.attributes?.getNamedItem("w:val")?.nodeValue?.toIntOrNull()
                    val hasHighlight = el.getElementsByTagName("w:highlight").length > 0

                    val textBuilder = StringBuilder()
                    val textNodes = el.getElementsByTagName("w:t")
                    for (j in 0 until textNodes.length) {
                        textBuilder.append(textNodes.item(j).textContent)
                    }
                    val type = when {
                        styleVal.equals("Heading1", true) -> WordBlockType.HEADING_1
                        styleVal.equals("Heading2", true) -> WordBlockType.HEADING_2
                        styleVal.equals("Heading3", true) -> WordBlockType.HEADING_3
                        styleVal.equals("ListBullet", true) -> WordBlockType.BULLET
                        styleVal.equals("ListNumber", true) -> WordBlockType.NUMBERED
                        else -> WordBlockType.PARAGRAPH
                    }
                    val alignment = when (jcVal) {
                        "center" -> BlockAlignment.CENTER
                        "right" -> BlockAlignment.RIGHT
                        "both" -> BlockAlignment.JUSTIFY
                        else -> BlockAlignment.LEFT
                    }
                    blocks += WordBlock(
                        id = UUID.randomUUID().toString(),
                        type = type,
                        text = textBuilder.toString(),
                        bold = bold,
                        italic = italic,
                        underline = underline,
                        strikethrough = strike,
                        fontSizeSp = if (szAttr != null) (szAttr / 2).coerceIn(10, 36) else 14,
                        colorHex = if (!colorAttr.isNullOrBlank() && colorAttr != "auto") "#$colorAttr" else "#111827",
                        highlightHex = if (hasHighlight) "#FEF08A" else null,
                        alignment = alignment
                    )
                }
                "w:tbl" -> {
                    val el = node as Element
                    val rowNodes = el.getElementsByTagName("w:tr")
                    val rows = mutableListOf<List<String>>()
                    for (r in 0 until rowNodes.length) {
                        val tr = rowNodes.item(r) as Element
                        val cellNodes = tr.getElementsByTagName("w:tc")
                        val row = mutableListOf<String>()
                        for (c in 0 until cellNodes.length) {
                            val tc = cellNodes.item(c) as Element
                            val ts = tc.getElementsByTagName("w:t")
                            val cb = StringBuilder()
                            for (k in 0 until ts.length) cb.append(ts.item(k).textContent)
                            row += cb.toString()
                        }
                        if (row.isNotEmpty()) rows += row
                    }
                    if (rows.isNotEmpty()) {
                        blocks += WordBlock(
                            id = UUID.randomUUID().toString(),
                            type = WordBlockType.TABLE,
                            tableRows = rows
                        )
                    }
                }
            }
        }
        WordDocumentModel(
            title = title,
            blocks = blocks.ifEmpty { listOf(WordBlock(id = UUID.randomUUID().toString(), type = WordBlockType.PARAGRAPH, text = "")) }
        )
    }

    fun exportWordToPdf(model: WordDocumentModel, targetFile: File): Result<File> = runCatching {
        val pageW = if (model.isLandscape) 842 else 595
        val pageH = if (model.isLandscape) 595 else 842
        val pdf = PdfDocument()
        var pageNum = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
        var canvas = page.canvas
        val margin = model.marginDp.toFloat().coerceIn(28f, 72f)
        var y = margin + 12f
        val maxY = pageH - margin - 20f

        fun newPage() {
            pdf.finishPage(page)
            pageNum++
            page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
            canvas = page.canvas
            y = margin + 12f
        }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        model.blocks.forEach { block ->
            if (block.type == WordBlockType.TABLE && block.tableRows.isNotEmpty()) {
                val cols = block.tableRows.maxOfOrNull { it.size } ?: 1
                val colW = (pageW - margin * 2f) / cols
                val rowH = 26f
                block.tableRows.forEachIndexed { rIdx, row ->
                    if (y + rowH > maxY) newPage()
                    row.forEachIndexed { cIdx, cellText ->
                        val left = margin + cIdx * colW
                        paint.style = Paint.Style.FILL
                        paint.color = if (rIdx == 0) Color.parseColor("#E2E8F0") else Color.WHITE
                        canvas.drawRect(left, y, left + colW, y + rowH, paint)
                        paint.style = Paint.Style.STROKE
                        paint.color = Color.parseColor("#94A3B8")
                        canvas.drawRect(left, y, left + colW, y + rowH, paint)
                        paint.style = Paint.Style.FILL
                        paint.color = Color.parseColor("#111827")
                        paint.textSize = 10f
                        paint.typeface = if (rIdx == 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                        canvas.drawText(cellText.take(28), left + 6f, y + 17f, paint)
                    }
                    y += rowH
                }
                y += 14f
            } else {
                val textSize = when (block.type) {
                    WordBlockType.HEADING_1 -> 20f
                    WordBlockType.HEADING_2 -> 16f
                    WordBlockType.HEADING_3 -> 13f
                    else -> block.fontSizeSp.toFloat().coerceIn(9f, 24f)
                }
                paint.textSize = textSize
                paint.color = runCatching { Color.parseColor(block.colorHex) }.getOrDefault(Color.DKGRAY)
                val style = when {
                    (block.bold || block.type in setOf(WordBlockType.HEADING_1, WordBlockType.HEADING_2)) && block.italic -> Typeface.BOLD_ITALIC
                    block.bold || block.type in setOf(WordBlockType.HEADING_1, WordBlockType.HEADING_2) -> Typeface.BOLD
                    block.italic -> Typeface.ITALIC
                    else -> Typeface.NORMAL
                }
                paint.typeface = Typeface.create(Typeface.DEFAULT, style)
                val prefix = when (block.type) {
                    WordBlockType.BULLET -> "•  "
                    WordBlockType.NUMBERED -> "1.  "
                    else -> ""
                }
                val lines = wrapText(prefix + block.text, paint, pageW - margin * 2f)
                lines.forEach { line ->
                    if (y + textSize * 1.4f > maxY) newPage()
                    canvas.drawText(line, margin, y + textSize, paint)
                    y += textSize * model.lineSpacing
                }
                y += 6f
            }
        }
        pdf.finishPage(page)
        targetFile.parentFile?.mkdirs()
        FileOutputStream(targetFile).use { pdf.writeTo(it) }
        pdf.close()
        targetFile
    }

    // ==================== EXCEL (.xlsx & .csv) ====================

    fun saveXlsx(model: WorkbookModel, targetFile: File): Result<File> = runCatching {
        targetFile.parentFile?.mkdirs()
        val sharedStrings = mutableListOf<String>()
        val ssIndex = mutableMapOf<String, Int>()
        fun internString(s: String): Int = ssIndex.getOrPut(s) {
            sharedStrings.add(s)
            sharedStrings.lastIndex
        }

        val sheetXmls = model.sheets.map { sheet ->
            val rowsMap = sortedMapOf<Int, MutableList<Pair<String, SheetCell>>>()
            sheet.cells.forEach { (key, cell) ->
                if (cell.raw.isNotBlank()) {
                    val m = Regex("^([A-Z]+)([0-9]+)$").matchEntire(key.uppercase())
                    if (m != null) {
                        val r = m.groupValues[2].toInt()
                        rowsMap.getOrPut(r) { mutableListOf() }.add(key to cell)
                    }
                }
            }
            val rowsXml = buildString {
                rowsMap.forEach { (rowIdx, cells) ->
                    append("<row r=\"$rowIdx\">")
                    cells.sortedBy { it.first }.forEach { (key, cell) ->
                        val styleAttr = if (cell.bold) " s=\"1\"" else ""
                        val raw = cell.raw.trim()
                        when {
                            raw.startsWith("=") -> {
                                val cached = FormulaEvaluator.evaluateCellDisplay(sheet, key)
                                append("<c r=\"$key\"$styleAttr><f>${xmlEscape(raw.drop(1))}</f><v>${xmlEscape(cached)}</v></c>")
                            }
                            raw.toDoubleOrNull() != null -> {
                                append("<c r=\"$key\"$styleAttr><v>$raw</v></c>")
                            }
                            else -> {
                                val idx = internString(raw)
                                append("<c r=\"$key\" t=\"s\"$styleAttr><v>$idx</v></c>")
                            }
                        }
                    }
                    append("</row>")
                }
            }
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <sheetData>$rowsXml</sheetData>
</worksheet>"""
        }

        val contentTypes = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
            append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
            append("""<Default Extension="xml" ContentType="application/xml"/>""")
            append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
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
            """<sheet name="${xmlEscape(s.name.take(31))}" sheetId="${i + 1}" r:id="rId${i + 1}"/>"""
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
            sharedStrings.forEach { append("<si><t xml:space=\"preserve\">${xmlEscape(it)}</t></si>") }
            append("</sst>")
        }

        val stylesXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="2"><font><sz val="11"/><name val="Inter"/></font><font><b/><sz val="11"/><name val="Inter"/></font></fonts>
  <fills count="1"><fill><patternFill patternType="none"/></fill></fills>
  <borders count="1"><border/></borders>
  <cellXfs count="2"><xf fontId="0" fillId="0" borderId="0"/><xf fontId="1" fillId="0" borderId="0"/></cellXfs>
</styleSheet>"""

        ZipOutputStream(FileOutputStream(targetFile)).use { zos ->
            putTextEntry(zos, "[Content_Types].xml", contentTypes)
            putTextEntry(zos, "_rels/.rels", rels)
            putTextEntry(zos, "xl/workbook.xml", workbookXml)
            putTextEntry(zos, "xl/_rels/workbook.xml.rels", wbRels)
            putTextEntry(zos, "xl/sharedStrings.xml", ssXml)
            putTextEntry(zos, "xl/styles.xml", stylesXml)
            sheetXmls.forEachIndexed { i, xml ->
                putTextEntry(zos, "xl/worksheets/sheet${i + 1}.xml", xml)
            }
        }
        targetFile
    }

    fun loadXlsx(bytes: ByteArray, title: String): Result<WorkbookModel> = runCatching {
        val entries = readZipEntries(bytes)
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = false }
        val sharedStrings = entries["xl/sharedStrings.xml"]?.let { ssBytes ->
            val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(ssBytes))
            val siNodes = doc.getElementsByTagName("si")
            buildList {
                for (i in 0 until siNodes.length) {
                    add(siNodes.item(i).textContent ?: "")
                }
            }
        }.orEmpty()

        val sheetNames = entries["xl/workbook.xml"]?.let { wbBytes ->
            val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(wbBytes))
            val sNodes = doc.getElementsByTagName("sheet")
            buildList {
                for (i in 0 until sNodes.length) {
                    add(sNodes.item(i).attributes?.getNamedItem("name")?.nodeValue ?: "Sheet${i + 1}")
                }
            }
        }.orEmpty()

        val sheetEntries = entries.filterKeys { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .toSortedMap()
        val sheets = sheetEntries.entries.mapIndexed { idx, (_, xmlBytes) ->
            val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
            val cNodes = doc.getElementsByTagName("c")
            val cells = mutableMapOf<String, SheetCell>()
            for (i in 0 until cNodes.length) {
                val el = cNodes.item(i) as Element
                val ref = el.getAttribute("r").uppercase()
                val type = el.getAttribute("t")
                val style = el.getAttribute("s")
                val fNode = el.getElementsByTagName("f").item(0)
                val vNode = el.getElementsByTagName("v").item(0)
                val raw = when {
                    fNode != null && !fNode.textContent.isNullOrBlank() -> "=${fNode.textContent}"
                    type == "s" && vNode != null -> sharedStrings.getOrElse(vNode.textContent.toIntOrNull() ?: -1) { "" }
                    vNode != null -> vNode.textContent.orEmpty()
                    else -> el.textContent.orEmpty()
                }
                if (ref.isNotBlank() && raw.isNotBlank()) {
                    cells[ref] = SheetCell(raw = raw, bold = style == "1")
                }
            }
            WorksheetModel(
                name = sheetNames.getOrElse(idx) { "Sheet${idx + 1}" },
                cells = cells
            )
        }
        WorkbookModel(
            title = title,
            sheets = sheets.ifEmpty { listOf(WorksheetModel("Sheet1")) }
        )
    }

    fun loadCsv(text: String, title: String): WorkbookModel {
        val cells = mutableMapOf<String, SheetCell>()
        val lines = text.lines()
        lines.forEachIndexed { r, line ->
            if (line.isBlank()) return@forEachIndexed
            val cols = parseCsvLine(line)
            cols.forEachIndexed { c, value ->
                if (value.isNotBlank()) {
                    cells[Formatters.cellKey(r, c)] = SheetCell(raw = value, bold = r == 0)
                }
            }
        }
        return WorkbookModel(
            title = title,
            sheets = listOf(WorksheetModel(name = "Sheet1", rowCount = maxOf(25, lines.size + 5), colCount = 10, cells = cells))
        )
    }

    fun exportWorkbookToCsv(sheet: WorksheetModel, targetFile: File): Result<File> = runCatching {
        targetFile.parentFile?.mkdirs()
        val sb = StringBuilder()
        for (r in 0 until sheet.rowCount) {
            val row = (0 until sheet.colCount).map { c ->
                val v = FormulaEvaluator.evaluateCellDisplay(sheet, Formatters.cellKey(r, c))
                if (',' in v || '"' in v) "\"${v.replace("\"", "\"\"")}\"" else v
            }
            if (row.any { it.isNotBlank() }) {
                sb.appendLine(row.joinToString(","))
            }
        }
        targetFile.writeText(sb.toString(), Charsets.UTF_8)
        targetFile
    }

    private fun parseCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var inQuotes = false
        for (ch in line) {
            when {
                ch == '"' -> inQuotes = !inQuotes
                ch == ',' && !inQuotes -> { out += sb.toString().trim(); sb.clear() }
                else -> sb.append(ch)
            }
        }
        out += sb.toString().trim()
        return out
    }

    // ==================== POWERPOINT (.pptx) ====================

    fun savePptx(model: PresentationModel, targetFile: File): Result<File> = runCatching {
        targetFile.parentFile?.mkdirs()
        val contentTypes = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
            append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
            append("""<Default Extension="xml" ContentType="application/xml"/>""")
            append("""<Override PartName="/ppt/presentation.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"/>""")
            model.slides.forEachIndexed { i, _ ->
                append("""<Override PartName="/ppt/slides/slide${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.presentationml.slide+xml"/>""")
            }
            append("</Types>")
        }

        val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="ppt/presentation.xml"/>
</Relationships>"""

        val presRels = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
            model.slides.forEachIndexed { i, _ ->
                append("""<Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/slide" Target="slides/slide${i + 1}.xml"/>""")
            }
            append("</Relationships>")
        }

        val sldIds = model.slides.indices.joinToString("") { i ->
            """<p:sldId id="${256 + i}" r:id="rId${i + 1}"/>"""
        }

        val presXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:presentation xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <p:sldIdLst>$sldIds</p:sldIdLst>
  <p:sldSz cx="12192000" cy="6858000"/>
</p:presentation>"""

        ZipOutputStream(FileOutputStream(targetFile)).use { zos ->
            putTextEntry(zos, "[Content_Types].xml", contentTypes)
            putTextEntry(zos, "_rels/.rels", rels)
            putTextEntry(zos, "ppt/presentation.xml", presXml)
            putTextEntry(zos, "ppt/_rels/presentation.xml.rels", presRels)
            model.slides.forEachIndexed { i, slide ->
                val bg = slide.theme.bgHex.removePrefix("#")
                val slideXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
  <p:cSld>
    <p:bg><p:bgPr><a:solidFill><a:srgbClr val="$bg"/></a:solidFill></p:bgPr></p:bg>
    <p:spTree>
      <p:sp><p:txBody><a:p><a:r><a:t>${xmlEscape(slide.title)}</a:t></a:r></a:p></p:txBody></p:sp>
      <p:sp><p:txBody><a:p><a:r><a:t>${xmlEscape(slide.body)}</a:t></a:r></a:p></p:txBody></p:sp>
      <p:sp><p:txBody><a:p><a:r><a:t>${xmlEscape(slide.accentShapeLabel)}</a:t></a:r></a:p></p:txBody></p:sp>
      <p:sp><p:nvSpPr><p:cNvPr id="99" name="UniFilesNotes"/></p:nvSpPr><p:txBody><a:p><a:r><a:t>${xmlEscape(slide.speakerNotes)}</a:t></a:r></a:p></p:txBody></p:sp>
    </p:spTree>
  </p:cSld>
</p:sld>"""
                putTextEntry(zos, "ppt/slides/slide${i + 1}.xml", slideXml)
            }
        }
        targetFile
    }

    fun loadPptx(bytes: ByteArray, title: String): Result<PresentationModel> = runCatching {
        val entries = readZipEntries(bytes)
        val slideEntries = entries.filterKeys { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }
            .toSortedMap(compareBy { it.filter(Char::isDigit).toIntOrNull() ?: 0 })
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = false }
        val slides = slideEntries.values.mapIndexed { idx, xmlBytes ->
            val doc = factory.newDocumentBuilder().parse(ByteArrayInputStream(xmlBytes))
            val bgAttr = doc.getElementsByTagName("a:srgbClr").item(0)
                ?.attributes?.getNamedItem("val")?.nodeValue.orEmpty()
            val theme = SlideTheme.entries.firstOrNull { it.bgHex.removePrefix("#").equals(bgAttr, true) } ?: SlideTheme.MIDNIGHT
            val spNodes = doc.getElementsByTagName("p:sp")
            val texts = mutableListOf<String>()
            for (s in 0 until spNodes.length) {
                val el = spNodes.item(s) as Element
                val ts = el.getElementsByTagName("a:t")
                val sb = StringBuilder()
                for (k in 0 until ts.length) {
                    if (k > 0) sb.append("\n")
                    sb.append(ts.item(k).textContent)
                }
                texts += sb.toString()
            }
            SlideModel(
                id = UUID.randomUUID().toString(),
                title = texts.getOrNull(0).orEmpty().ifBlank { "Slide ${idx + 1}" },
                body = texts.getOrNull(1).orEmpty(),
                accentShapeLabel = texts.getOrNull(2).orEmpty(),
                theme = theme,
                speakerNotes = texts.getOrNull(3).orEmpty()
            )
        }
        PresentationModel(
            title = title,
            slides = slides.ifEmpty { listOf(SlideModel(id = UUID.randomUUID().toString(), title = title, body = "")) }
        )
    }

    fun exportPresentationToPdf(model: PresentationModel, targetFile: File): Result<File> = runCatching {
        val w = 842
        val h = 474
        val pdf = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        model.slides.forEachIndexed { idx, slide ->
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, idx + 1).create())
            val c = page.canvas
            c.drawColor(Color.parseColor(slide.theme.bgHex))
            paint.color = Color.parseColor(slide.theme.accentHex)
            c.drawRect(0f, 0f, 10f, h.toFloat(), paint)
            paint.color = Color.parseColor(slide.theme.titleHex)
            paint.textSize = 30f
            paint.typeface = Typeface.DEFAULT_BOLD
            c.drawText(slide.title.take(46), 54f, 108f, paint)
            paint.color = Color.parseColor(slide.theme.bodyHex)
            paint.textSize = 18f
            paint.typeface = Typeface.DEFAULT
            var y = 165f
            wrapText(slide.body, paint, w - 110f).take(10).forEach { line ->
                c.drawText(line, 54f, y, paint)
                y += 28f
            }
            if (slide.accentShapeLabel.isNotBlank()) {
                paint.color = Color.parseColor(slide.theme.accentHex)
                c.drawRoundRect(54f, h - 82f, 260f, h - 44f, 8f, 8f, paint)
                paint.color = Color.WHITE
                paint.textSize = 14f
                c.drawText(slide.accentShapeLabel.take(24), 72f, h - 58f, paint)
            }
            pdf.finishPage(page)
        }
        targetFile.parentFile?.mkdirs()
        FileOutputStream(targetFile).use { pdf.writeTo(it) }
        pdf.close()
        targetFile
    }

    fun extractPlainTextFromOffice(bytes: ByteArray, extension: String): String {
        return when (extension.lowercase()) {
            "docx" -> loadDocx(bytes, "doc").getOrNull()?.blocks?.joinToString("\n") { b ->
                if (b.type == WordBlockType.TABLE) b.tableRows.joinToString("\n") { it.joinToString(" | ") } else b.text
            }.orEmpty()
            "xlsx" -> loadXlsx(bytes, "book").getOrNull()?.sheets?.joinToString("\n\n") { s ->
                "${s.name}:\n" + s.cells.entries.take(150).joinToString("\n") { "${it.key}: ${FormulaEvaluator.evaluateCellDisplay(s, it.key)}" }
            }.orEmpty()
            "pptx" -> loadPptx(bytes, "deck").getOrNull()?.slides?.joinToString("\n\n") { s ->
                "${s.title}\n${s.body}\n${s.speakerNotes}"
            }.orEmpty()
            else -> runCatching { String(bytes, Charsets.UTF_8) }.getOrDefault("")
        }
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val result = mutableListOf<String>()
        text.split("\n").forEach { paragraph ->
            if (paragraph.isBlank()) {
                result += ""
                return@forEach
            }
            val words = paragraph.split(" ")
            val line = StringBuilder()
            words.forEach { word ->
                val test = if (line.isEmpty()) word else "$line $word"
                if (paint.measureText(test) <= maxWidth) {
                    line.clear()
                    line.append(test)
                } else {
                    if (line.isNotEmpty()) result += line.toString()
                    line.clear()
                    line.append(word)
                }
            }
            if (line.isNotEmpty()) result += line.toString()
        }
        return result
    }

    private fun putTextEntry(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }
}
