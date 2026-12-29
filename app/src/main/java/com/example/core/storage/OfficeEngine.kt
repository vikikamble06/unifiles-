package com.example.core.storage

import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.core.common.BlockAlignment
import com.example.core.common.Formatters
import com.example.core.common.PaperSize
import com.example.core.common.PresentationModel
import com.example.core.common.SheetCell
import com.example.core.common.WordBlock
import com.example.core.common.WordBlockType
import com.example.core.common.WordDocumentModel
import com.example.core.common.WordRun
import com.example.core.common.WordTableCell
import com.example.core.common.WorkbookModel
import com.example.core.common.WorksheetModel
import com.example.core.storage.OoxmlXmlHelpers.allDescendants
import com.example.core.storage.OoxmlXmlHelpers.attr
import com.example.core.storage.OoxmlXmlHelpers.childElements
import com.example.core.storage.OoxmlXmlHelpers.firstChild
import com.example.core.storage.OoxmlXmlHelpers.firstDescendant
import com.example.core.storage.OoxmlXmlHelpers.localName
import com.example.core.storage.OoxmlXmlHelpers.parseRels
import com.example.core.storage.OoxmlXmlHelpers.parseXml
import com.example.core.storage.OoxmlXmlHelpers.resolveZipPath
import com.example.core.storage.OoxmlXmlHelpers.xmlEscape
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Unified offline OOXML (.docx, .xlsx, .xlsm, .pptx, .ppsx) document engine.
 * Delegates spreadsheets to [OoxmlXlsxEngine] and presentations to [OoxmlPptxEngine]
 * while providing full-fidelity Word A4 layout parsing, embedded media, headers/footers,
 * styled tables, per-run formatting, and PDF export.
 */
object OfficeEngine {

    private fun readZipEntries(bytes: ByteArray): Map<String, ByteArray> {
        val map = linkedMapOf<String, ByteArray>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
            var entry = zis.nextEntry
            var count = 0
            while (entry != null && count < 1200) {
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
        val mediaEntries = mutableMapOf<String, ByteArray>()
        val relEntries = mutableListOf<String>()
        var nextRelId = 2

        val bodyXml = buildString {
            model.blocks.forEach { block ->
                when (block.type) {
                    WordBlockType.PAGE_BREAK -> {
                        append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
                    }
                    WordBlockType.IMAGE -> {
                        val bytes = block.imageBytes
                        if (bytes != null) {
                            val rId = "rId${nextRelId++}"
                            val imgName = "image${mediaEntries.size + 1}.png"
                            mediaEntries["word/media/$imgName"] = bytes
                            relEntries += """<Relationship Id="$rId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/$imgName"/>"""
                            val cx = (5400000L * block.imageWidthFraction.coerceIn(0.2f, 1f)).toLong()
                            val cy = (cx / block.imageAspectRatio.coerceIn(0.3f, 4f)).toLong()
                            append("""<w:p><w:pPr><w:jc w:val="center"/></w:pPr><w:r><w:drawing><wp:inline xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"><wp:extent cx="$cx" cy="$cy"/><wp:docPr id="$nextRelId" name="Image"/><a:graphic xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:pic xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture"><pic:blipFill><a:blip r:embed="$rId"/></pic:blipFill><pic:spPr><a:xfrm><a:ext cx="$cx" cy="$cy"/></a:xfrm><a:prstGeom prst="rect"/></pic:spPr></pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r></w:p>""")
                        }
                    }
                    WordBlockType.TABLE -> {
                        val rows = block.tableRows
                        if (rows.isNotEmpty()) {
                            append("<w:tbl><w:tblPr><w:tblBorders>")
                            listOf("top", "left", "bottom", "right", "insideH", "insideV").forEach { edge ->
                                append("""<w:$edge w:val="single" w:sz="4" w:space="0" w:color="CBD5E1"/>""")
                            }
                            append("</w:tblBorders></w:tblPr>")
                            rows.forEachIndexed { rowIdx, row ->
                                append("<w:tr>")
                                row.forEachIndexed { colIdx, cell ->
                                    val styled = block.styledTableRows.getOrNull(rowIdx)?.getOrNull(colIdx)
                                    val fillHex = (styled?.bgHex ?: if (rowIdx == 0) "#E2E8F0" else null)?.removePrefix("#")?.take(6)
                                    val shdXml = if (fillHex != null) """<w:shd w:val="clear" w:fill="$fillHex"/>""" else ""
                                    val spanXml = if ((styled?.colSpan ?: 1) > 1) """<w:gridSpan w:val="${styled!!.colSpan}"/>""" else ""
                                    append("""<w:tc><w:tcPr>$shdXml$spanXml</w:tcPr><w:p><w:r><w:rPr>""")
                                    if (rowIdx == 0 || styled?.bold == true) append("<w:b/>")
                                    if (styled?.italic == true) append("<w:i/>")
                                    styled?.colorHex?.removePrefix("#")?.take(6)?.let { append("""<w:color w:val="$it"/>""") }
                                    append("""</w:rPr><w:t xml:space="preserve">${xmlEscape(cell)}</w:t></w:r></w:p></w:tc>""")
                                }
                                append("</w:tr>")
                            }
                            append("</w:tbl>")
                        }
                    }
                    else -> {
                        append("<w:p><w:pPr>")
                        when (block.type) {
                            WordBlockType.HEADING_1 -> append("""<w:pStyle w:val="Heading1"/>""")
                            WordBlockType.HEADING_2 -> append("""<w:pStyle w:val="Heading2"/>""")
                            WordBlockType.HEADING_3 -> append("""<w:pStyle w:val="Heading3"/>""")
                            WordBlockType.BULLET -> append("""<w:pStyle w:val="ListBullet"/>""")
                            WordBlockType.NUMBERED -> append("""<w:pStyle w:val="ListNumber"/>""")
                            else -> Unit
                        }
                        val jc = when (block.alignment) {
                            BlockAlignment.CENTER -> "center"
                            BlockAlignment.RIGHT -> "right"
                            BlockAlignment.JUSTIFY -> "both"
                            BlockAlignment.LEFT -> "left"
                        }
                        append("""<w:jc w:val="$jc"/>""")
                        val lineTwips = (block.lineSpacing.coerceIn(0.8f, 3f) * 240).toInt()
                        val beforeTwips = (block.spaceBeforeDp * 20).toInt()
                        val afterTwips = (block.spaceAfterDp * 20).toInt()
                        append("""<w:spacing w:before="$beforeTwips" w:after="$afterTwips" w:line="$lineTwips" w:lineRule="auto"/>""")
                        if (block.indentLeftDp > 0f) {
                            append("""<w:ind w:left="${(block.indentLeftDp * 20).toInt()}"/>""")
                        }
                        block.shadingHex?.removePrefix("#")?.take(6)?.let {
                            append("""<w:shd w:val="clear" w:fill="$it"/>""")
                        }
                        block.borderHex?.removePrefix("#")?.take(6)?.let {
                            append("""<w:pBdr><w:bottom w:val="single" w:sz="6" w:space="4" w:color="$it"/></w:pBdr>""")
                        }
                        append("</w:pPr>")
                        if (block.runs.isNotEmpty() && block.runs.joinToString("") { it.text } == block.text) {
                            block.runs.forEach { r ->
                                appendRunXml(this, r.text, r.bold || block.bold, r.italic || block.italic, r.underline || block.underline, r.strikethrough || block.strikethrough, r.superscript, r.subscript, r.fontFamily, r.fontSizeSp, r.colorHex, r.highlightHex)
                            }
                        } else {
                            val sz = when (block.type) {
                                WordBlockType.HEADING_1 -> 22
                                WordBlockType.HEADING_2 -> 17
                                WordBlockType.HEADING_3 -> 14
                                else -> block.fontSizeSp
                            }
                            appendRunXml(this, block.text, block.bold || block.type in setOf(WordBlockType.HEADING_1, WordBlockType.HEADING_2), block.italic, block.underline, block.strikethrough, block.superscript, block.subscript, block.fontFamily, sz, block.colorHex, block.highlightHex)
                        }
                        append("</w:p>")
                    }
                }
            }
            val baseW = model.paperSize.widthTwips
            val baseH = model.paperSize.heightTwips
            val w = if (model.isLandscape) baseH else baseW
            val h = if (model.isLandscape) baseW else baseH
            val margin = (model.marginDp * 45).coerceIn(540, 2160)
            val colsXml = if (model.columns > 1) """<w:cols w:num="${model.columns.coerceIn(1, 3)}"/>""" else ""
            val orientAttr = if (model.isLandscape) """ w:orient="landscape"""" else ""
            val headerRef = if (model.headerText.isNotBlank()) """<w:headerReference w:type="default" r:id="rIdHdr1"/>""" else ""
            val footerRef = if (model.footerText.isNotBlank() || model.showPageNumbers) """<w:footerReference w:type="default" r:id="rIdFtr1"/>""" else ""
            append("""<w:sectPr>$headerRef$footerRef<w:pgSz w:w="$w" w:h="$h"$orientAttr/><w:pgMar w:top="$margin" w:right="$margin" w:bottom="$margin" w:left="$margin" w:header="720" w:footer="720"/>$colsXml</w:sectPr>""")
        }

        val headerXml = if (model.headerText.isNotBlank()) {
            relEntries += """<Relationship Id="rIdHdr1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/header" Target="header1.xml"/>"""
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:hdr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:p><w:pPr><w:jc w:val="center"/></w:pPr><w:r><w:rPr><w:color w:val="64748B"/><w:sz w:val="18"/></w:rPr><w:t>${xmlEscape(model.headerText)}</w:t></w:r></w:p></w:hdr>"""
        } else null

        val footerXml = if (model.footerText.isNotBlank() || model.showPageNumbers) {
            relEntries += """<Relationship Id="rIdFtr1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/footer" Target="footer1.xml"/>"""
            val ftrLabel = model.footerText.ifBlank { "UniFiles" }
            """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><w:ftr xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:p><w:pPr><w:jc w:val="center"/></w:pPr><w:r><w:rPr><w:color w:val="64748B"/><w:sz w:val="18"/></w:rPr><w:t>${xmlEscape(ftrLabel)}</w:t></w:r></w:p></w:ftr>"""
        } else null

        val contentTypes = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
            append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
            append("""<Default Extension="xml" ContentType="application/xml"/>""")
            append("""<Default Extension="png" ContentType="image/png"/>""")
            append("""<Default Extension="jpg" ContentType="image/jpeg"/>""")
            append("""<Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>""")
            append("""<Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>""")
            if (headerXml != null) append("""<Override PartName="/word/header1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.header+xml"/>""")
            if (footerXml != null) append("""<Override PartName="/word/footer1.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.footer+xml"/>""")
            append("</Types>")
        }

        val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

        val wordRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
  ${relEntries.joinToString("\n  ")}
</Relationships>"""

        val styles = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:style w:type="paragraph" w:styleId="Heading1"><w:name w:val="heading 1"/><w:rPr><w:b/><w:sz w:val="44"/></w:rPr></w:style>
  <w:style w:type="paragraph" w:styleId="Heading2"><w:name w:val="heading 2"/><w:rPr><w:b/><w:sz w:val="34"/></w:rPr></w:style>
  <w:style w:type="paragraph" w:styleId="Heading3"><w:name w:val="heading 3"/><w:rPr><w:b/><w:sz w:val="28"/></w:rPr></w:style>
</w:styles>"""

        val bgXml = model.pageBackgroundHex.removePrefix("#").take(6).takeIf { !it.equals("FFFFFF", true) }?.let {
            """<w:background w:color="$it"/>"""
        }.orEmpty()

        val docXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  $bgXml
  <w:body>$bodyXml</w:body>
</w:document>"""

        ZipOutputStream(FileOutputStream(targetFile)).use { zos ->
            putTextEntry(zos, "[Content_Types].xml", contentTypes)
            putTextEntry(zos, "_rels/.rels", rels)
            putTextEntry(zos, "word/_rels/document.xml.rels", wordRels)
            putTextEntry(zos, "word/styles.xml", styles)
            putTextEntry(zos, "word/document.xml", docXml)
            headerXml?.let { putTextEntry(zos, "word/header1.xml", it) }
            footerXml?.let { putTextEntry(zos, "word/footer1.xml", it) }
            mediaEntries.forEach { (path, data) ->
                zos.putNextEntry(ZipEntry(path))
                zos.write(data)
                zos.closeEntry()
            }
        }
        targetFile
    }

    private fun appendRunXml(
        sb: StringBuilder,
        text: String,
        bold: Boolean,
        italic: Boolean,
        underline: Boolean,
        strike: Boolean,
        sup: Boolean,
        sub: Boolean,
        fontFamily: String,
        fontSizeSp: Int,
        colorHex: String,
        highlightHex: String?
    ) {
        sb.append("<w:r><w:rPr>")
        if (fontFamily.isNotBlank() && fontFamily != "Sans") {
            sb.append("""<w:rFonts w:ascii="${xmlEscape(fontFamily)}" w:hAnsi="${xmlEscape(fontFamily)}"/>""")
        }
        if (bold) sb.append("<w:b/>")
        if (italic) sb.append("<w:i/>")
        if (underline) sb.append("""<w:u w:val="single"/>""")
        if (strike) sb.append("<w:strike/>")
        if (sup) sb.append("""<w:vertAlign w:val="superscript"/>""")
        if (sub) sb.append("""<w:vertAlign w:val="subscript"/>""")
        val colorClean = colorHex.removePrefix("#").take(6).ifBlank { "111827" }
        sb.append("""<w:color w:val="$colorClean"/>""")
        if (!highlightHex.isNullOrBlank()) sb.append("""<w:highlight w:val="yellow"/>""")
        val sz = (fontSizeSp * 2).coerceIn(14, 96)
        sb.append("""<w:sz w:val="$sz"/>""")
        sb.append("""</w:rPr><w:t xml:space="preserve">${xmlEscape(text)}</w:t></w:r>""")
    }

    fun loadDocx(bytes: ByteArray, title: String): Result<WordDocumentModel> = runCatching {
        val entries = readZipEntries(bytes)
        val docBytes = entries["word/document.xml"] ?: error("Invalid DOCX: missing word/document.xml")
        val doc = parseXml(docBytes) ?: error("Invalid DOCX XML.")
        val docRels = parseRels(entries["word/_rels/document.xml.rels"])
        val body = firstDescendant(doc.documentElement, "body") ?: error("Invalid DOCX body.")

        // Parse page background color
        val bgHex = firstChild(doc.documentElement, "background")?.let { attr(it, "w:color") }
            ?.takeIf { it.length == 6 }?.let { "#$it" } ?: "#FFFFFF"

        // Parse section properties (real page size & margins)
        val sectPr = firstChild(body, "sectPr")
        val pgSz = sectPr?.let { firstChild(it, "pgSz") }
        val rawW = attr(pgSz, "w:w")?.toIntOrNull() ?: PaperSize.A4.widthTwips
        val rawH = attr(pgSz, "w:h")?.toIntOrNull() ?: PaperSize.A4.heightTwips
        val isLandscape = attr(pgSz, "w:orient") == "landscape" || rawW > rawH
        val maxDim = maxOf(rawW, rawH)
        val paperSize = when {
            maxDim >= 22000 -> PaperSize.A3
            maxDim >= 19000 -> PaperSize.LEGAL
            maxDim in 15400..16200 -> PaperSize.LETTER
            else -> PaperSize.A4
        }
        val pgMar = sectPr?.let { firstChild(it, "pgMar") }
        val marginTwips = attr(pgMar, "w:left")?.toIntOrNull() ?: 1080
        val marginDp = (marginTwips / 45).coerceIn(14, 48)
        val cols = sectPr?.let { firstChild(it, "cols") }?.let { attr(it, "w:num")?.toIntOrNull() } ?: 1

        // Headers & Footers
        val headerText = entries.entries.firstOrNull { it.key.startsWith("word/header") && it.key.endsWith(".xml") }
            ?.value?.let(::parseXml)?.let { hd ->
                allDescendants(hd.documentElement, "t").joinToString(" ") { it.textContent.orEmpty() }.trim()
            }.orEmpty()
        val footerText = entries.entries.firstOrNull { it.key.startsWith("word/footer") && it.key.endsWith(".xml") }
            ?.value?.let(::parseXml)?.let { fd ->
                allDescendants(fd.documentElement, "t").joinToString(" ") { it.textContent.orEmpty() }.trim()
            }.orEmpty()

        val blocks = mutableListOf<WordBlock>()
        var listCounter = 0

        childElements(body).forEach { node ->
            when (localName(node)) {
                "p" -> {
                    // Check explicit page break inside paragraph
                    val hasPageBreak = allDescendants(node, "br").any { attr(it, "w:type") == "page" }

                    // Check embedded images inside paragraph
                    val blips = allDescendants(node, "blip")
                    blips.forEach { blip ->
                        val rId = attr(blip, "r:embed") ?: attr(blip, "embed")
                        val rel = rId?.let { docRels[it] }
                        val mediaPath = rel?.let { resolveZipPath("word/document.xml", it.target) }
                        val imgBytes = mediaPath?.let { entries[it] }
                        if (imgBytes != null) {
                            val opts = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            android.graphics.BitmapFactory.decodeByteArray(imgBytes, 0, imgBytes.size, opts)
                            val ar = if (opts.outHeight > 0) (opts.outWidth.toFloat() / opts.outHeight.toFloat()).coerceIn(0.4f, 3.5f) else 1.5f
                            blocks.add(
                                WordBlock(
                                    id = UUID.randomUUID().toString(),
                                    type = WordBlockType.IMAGE,
                                    imageBytes = imgBytes,
                                    imageMediaKey = mediaPath,
                                    imageWidthFraction = 0.85f,
                                    imageAspectRatio = ar
                                )
                            )
                        }
                    }

                    val pPr = firstChild(node, "pPr")
                    val styleVal = attr(pPr?.let { firstChild(it, "pStyle") }, "w:val").orEmpty()
                    val jcVal = attr(pPr?.let { firstChild(it, "jc") }, "w:val").orEmpty()
                    val numPr = pPr?.let { firstChild(it, "numPr") }
                    val ilvl = attr(numPr?.let { firstChild(it, "ilvl") }, "w:val")?.toIntOrNull() ?: 0
                    val spacingEl = pPr?.let { firstChild(it, "spacing") }
                    val lineSpacing = attr(spacingEl, "w:line")?.toFloatOrNull()?.div(240f)?.coerceIn(1.0f, 2.5f) ?: 1.2f
                    val spaceBefore = attr(spacingEl, "w:before")?.toFloatOrNull()?.div(20f)?.coerceIn(0f, 32f) ?: 0f
                    val spaceAfter = attr(spacingEl, "w:after")?.toFloatOrNull()?.div(20f)?.coerceIn(0f, 32f) ?: 4f
                    val indentLeft = attr(pPr?.let { firstChild(it, "ind") }, "w:left")?.toFloatOrNull()?.div(20f)?.coerceIn(0f, 48f) ?: 0f
                    val shadingHex = attr(pPr?.let { firstChild(it, "shd") }, "w:fill")?.takeIf { it.length == 6 && !it.equals("auto", true) }?.let { "#$it" }
                    val borderHex = pPr?.let { firstChild(it, "pBdr") }?.let { firstChild(it, "bottom") }?.let { attr(it, "w:color") }
                        ?.takeIf { it.length == 6 && !it.equals("auto", true) }?.let { "#$it" }

                    val runs = mutableListOf<WordRun>()
                    childElements(node).forEach { child ->
                        when (localName(child)) {
                            "r" -> parseWordRun(child, null)?.let(runs::add)
                            "hyperlink" -> {
                                val rId = attr(child, "r:id") ?: attr(child, "id")
                                val url = rId?.let { docRels[it]?.target }
                                childElements(child, "r").forEach { hr ->
                                    parseWordRun(hr, url)?.let(runs::add)
                                }
                            }
                        }
                    }

                    val fullText = runs.joinToString("") { it.text }
                    val type = when {
                        styleVal.equals("Heading1", true) || styleVal.equals("Title", true) -> WordBlockType.HEADING_1
                        styleVal.equals("Heading2", true) || styleVal.equals("Subtitle", true) -> WordBlockType.HEADING_2
                        styleVal.equals("Heading3", true) -> WordBlockType.HEADING_3
                        styleVal.contains("Bullet", true) -> WordBlockType.BULLET
                        styleVal.contains("Number", true) -> WordBlockType.NUMBERED
                        numPr != null -> WordBlockType.BULLET
                        else -> WordBlockType.PARAGRAPH
                    }
                    if (type == WordBlockType.NUMBERED) listCounter++ else listCounter = 0

                    val alignment = when (jcVal) {
                        "center" -> BlockAlignment.CENTER
                        "right" -> BlockAlignment.RIGHT
                        "both" -> BlockAlignment.JUSTIFY
                        else -> BlockAlignment.LEFT
                    }

                    val firstRun = runs.firstOrNull()
                    if (fullText.isNotEmpty() || blips.isEmpty()) {
                        blocks.add(
                            WordBlock(
                                id = UUID.randomUUID().toString(),
                                type = type,
                                text = fullText,
                                runs = runs,
                                bold = firstRun?.bold ?: (type in setOf(WordBlockType.HEADING_1, WordBlockType.HEADING_2)),
                                italic = firstRun?.italic ?: false,
                                underline = firstRun?.underline ?: false,
                                strikethrough = firstRun?.strikethrough ?: false,
                                superscript = firstRun?.superscript ?: false,
                                subscript = firstRun?.subscript ?: false,
                                fontFamily = firstRun?.fontFamily ?: "Sans",
                                fontSizeSp = firstRun?.fontSizeSp ?: when (type) {
                                    WordBlockType.HEADING_1 -> 20
                                    WordBlockType.HEADING_2 -> 16
                                    WordBlockType.HEADING_3 -> 14
                                    else -> 12
                                },
                                colorHex = firstRun?.colorHex ?: "#111827",
                                highlightHex = firstRun?.highlightHex,
                                shadingHex = shadingHex,
                                borderHex = borderHex,
                                alignment = alignment,
                                lineSpacing = lineSpacing,
                                spaceBeforeDp = spaceBefore,
                                spaceAfterDp = spaceAfter,
                                indentLeftDp = indentLeft + ilvl * 12f,
                                listLevel = ilvl,
                                listNumber = if (listCounter > 0) listCounter else 1
                            )
                        )
                    }
                    if (hasPageBreak) {
                        blocks.add(WordBlock(id = UUID.randomUUID().toString(), type = WordBlockType.PAGE_BREAK))
                    }
                }
                "tbl" -> {
                    val colWeights = firstChild(node, "tblGrid")?.let { childElements(it, "gridCol") }
                        ?.map { attr(it, "w:w")?.toFloatOrNull()?.coerceAtLeast(100f) ?: 1000f }.orEmpty()
                    val plainRows = mutableListOf<List<String>>()
                    val styledRows = mutableListOf<List<WordTableCell>>()
                    childElements(node, "tr").forEachIndexed { rIdx, tr ->
                        val pRow = mutableListOf<String>()
                        val sRow = mutableListOf<WordTableCell>()
                        childElements(tr, "tc").forEach { tc ->
                            val tcPr = firstChild(tc, "tcPr")
                            val fill = attr(tcPr?.let { firstChild(it, "shd") }, "w:fill")
                                ?.takeIf { it.length == 6 && !it.equals("auto", true) }?.let { "#$it" }
                            val span = attr(tcPr?.let { firstChild(it, "gridSpan") }, "w:val")?.toIntOrNull() ?: 1
                            val txt = allDescendants(tc, "t").joinToString("") { it.textContent.orEmpty() }
                            val firstRPr = firstDescendant(tc, "rPr")
                            val isBold = firstRPr?.let { firstChild(it, "b") } != null || rIdx == 0
                            val color = attr(firstRPr?.let { firstChild(it, "color") }, "w:val")
                                ?.takeIf { it.length == 6 && !it.equals("auto", true) }?.let { "#$it" } ?: "#111827"
                            val bColor = tcPr?.let { firstChild(it, "tcBorders") }?.let { firstChild(it, "top") }
                                ?.let { attr(it, "w:color") }?.takeIf { it.length == 6 }?.let { "#$it" } ?: "#CBD5E1"
                            pRow.add(txt)
                            sRow.add(
                                WordTableCell(
                                    text = txt,
                                    bgHex = fill,
                                    borderColorHex = bColor,
                                    bold = isBold,
                                    colorHex = color,
                                    colSpan = span
                                )
                            )
                        }
                        if (pRow.isNotEmpty()) {
                            plainRows.add(pRow)
                            styledRows.add(sRow)
                        }
                    }
                    if (plainRows.isNotEmpty()) {
                        blocks.add(
                            WordBlock(
                                id = UUID.randomUUID().toString(),
                                type = WordBlockType.TABLE,
                                tableRows = plainRows,
                                styledTableRows = styledRows,
                                tableColWeights = colWeights
                            )
                        )
                    }
                }
            }
        }

        WordDocumentModel(
            title = title,
            blocks = blocks.ifEmpty { listOf(WordBlock(id = UUID.randomUUID().toString(), text = "")) },
            paperSize = paperSize,
            marginDp = marginDp,
            headerText = headerText,
            footerText = footerText,
            isLandscape = isLandscape,
            columns = cols,
            pageBackgroundHex = bgHex,
            originalZipEntries = entries
        )
    }

    private fun parseWordRun(r: Element, hyperlinkUrl: String?): WordRun? {
        val sb = StringBuilder()
        childElements(r).forEach { child ->
            when (localName(child)) {
                "t" -> sb.append(child.textContent.orEmpty())
                "tab" -> sb.append("    ")
                "br" -> if (attr(child, "w:type") != "page") sb.append("\n")
            }
        }
        val text = sb.toString()
        if (text.isEmpty()) return null
        val rPr = firstChild(r, "rPr")
        val bold = rPr?.let { firstChild(it, "b") } != null && attr(firstChild(rPr, "b"), "w:val") != "0"
        val italic = rPr?.let { firstChild(it, "i") } != null && attr(firstChild(rPr, "i"), "w:val") != "0"
        val underline = rPr?.let { firstChild(it, "u") } != null || hyperlinkUrl != null
        val strike = rPr?.let { firstChild(it, "strike") } != null
        val vertAlign = attr(rPr?.let { firstChild(it, "vertAlign") }, "w:val")
        val font = attr(rPr?.let { firstChild(it, "rFonts") }, "w:ascii").orEmpty().ifBlank { "Sans" }
        val szHalf = attr(rPr?.let { firstChild(it, "sz") }, "w:val")?.toIntOrNull()
        val colorRaw = attr(rPr?.let { firstChild(it, "color") }, "w:val")
        val colorHex = when {
            !colorRaw.isNullOrBlank() && colorRaw.length == 6 && !colorRaw.equals("auto", true) -> "#$colorRaw"
            hyperlinkUrl != null -> "#2563EB"
            else -> "#111827"
        }
        val highlight = rPr?.let { firstChild(it, "highlight") }?.let { "#FEF08A" }
        return WordRun(
            text = text,
            bold = bold,
            italic = italic,
            underline = underline,
            strikethrough = strike,
            fontFamily = font,
            fontSizeSp = if (szHalf != null) (szHalf / 2).coerceIn(8, 40) else 12,
            colorHex = colorHex,
            highlightHex = highlight,
            superscript = vertAlign == "superscript",
            subscript = vertAlign == "subscript",
            hyperlinkUrl = hyperlinkUrl
        )
    }

    fun exportWordToPdf(model: WordDocumentModel, targetFile: File): Result<File> = runCatching {
        val baseW = (model.paperSize.widthTwips / 20).coerceIn(500, 1000)
        val baseH = (model.paperSize.heightTwips / 20).coerceIn(600, 1400)
        val pageW = if (model.isLandscape) baseH else baseW
        val pageH = if (model.isLandscape) baseW else baseH
        val pdf = PdfDocument()
        var pageNum = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
        var canvas = page.canvas
        val margin = model.marginDp.toFloat().coerceIn(28f, 72f)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        fun paintPageChrome() {
            val bg = runCatching { Color.parseColor(model.pageBackgroundHex) }.getOrDefault(Color.WHITE)
            canvas.drawColor(bg)
            if (model.watermarkText.isNotBlank()) {
                val wp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.argb(38, 100, 116, 139)
                    textSize = 48f
                    textAlign = Paint.Align.CENTER
                    isFakeBoldText = true
                }
                canvas.save()
                canvas.rotate(-35f, pageW / 2f, pageH / 2f)
                canvas.drawText(model.watermarkText, pageW / 2f, pageH / 2f, wp)
                canvas.restore()
            }
            if (model.headerText.isNotBlank()) {
                paint.color = Color.parseColor("#64748B")
                paint.textSize = 9f
                paint.textAlign = Paint.Align.CENTER
                canvas.drawText(model.headerText, pageW / 2f, margin * 0.65f, paint)
                paint.textAlign = Paint.Align.LEFT
            }
        }

        fun paintFooter() {
            paint.color = Color.parseColor("#64748B")
            paint.textSize = 9f
            if (model.footerText.isNotBlank()) {
                canvas.drawText(model.footerText, margin, pageH - 18f, paint)
            }
            if (model.showPageNumbers) {
                paint.textAlign = Paint.Align.RIGHT
                canvas.drawText("Page $pageNum", pageW - margin, pageH - 18f, paint)
                paint.textAlign = Paint.Align.LEFT
            }
        }

        paintPageChrome()
        var y = margin + 12f
        val maxY = pageH - margin - 24f

        fun newPage() {
            paintFooter()
            pdf.finishPage(page)
            pageNum++
            page = pdf.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
            canvas = page.canvas
            paintPageChrome()
            y = margin + 12f
        }

        model.blocks.forEach { block ->
            when (block.type) {
                WordBlockType.PAGE_BREAK -> newPage()
                WordBlockType.IMAGE -> {
                    block.imageBytes?.let { bytes ->
                        val drawW = (pageW - margin * 2f) * block.imageWidthFraction.coerceIn(0.2f, 1f)
                        val drawH = drawW / block.imageAspectRatio.coerceIn(0.4f, 3.5f)
                        if (y + drawH > maxY) newPage()
                        OoxmlPptxEngine.decodeBitmapSampled(bytes, drawW.toInt(), drawH.toInt())?.let { bmp ->
                            val left = (pageW - drawW) / 2f
                            canvas.drawBitmap(bmp, null, RectF(left, y, left + drawW, y + drawH), null)
                            bmp.recycle()
                            y += drawH + 10f
                        }
                    }
                }
                WordBlockType.TABLE -> {
                    if (block.tableRows.isNotEmpty()) {
                        val cols = block.tableRows.maxOfOrNull { it.size } ?: 1
                        val colW = (pageW - margin * 2f) / cols
                        val rowH = 26f
                        block.tableRows.forEachIndexed { rIdx, row ->
                            if (y + rowH > maxY) newPage()
                            row.forEachIndexed { cIdx, cellText ->
                                val styled = block.styledTableRows.getOrNull(rIdx)?.getOrNull(cIdx)
                                val left = margin + cIdx * colW
                                paint.style = Paint.Style.FILL
                                paint.color = runCatching {
                                    Color.parseColor(styled?.bgHex ?: if (rIdx == 0) "#E2E8F0" else "#FFFFFF")
                                }.getOrDefault(Color.WHITE)
                                canvas.drawRect(left, y, left + colW, y + rowH, paint)
                                paint.style = Paint.Style.STROKE
                                paint.color = Color.parseColor("#94A3B8")
                                canvas.drawRect(left, y, left + colW, y + rowH, paint)
                                paint.style = Paint.Style.FILL
                                paint.color = runCatching { Color.parseColor(styled?.colorHex ?: "#111827") }.getOrDefault(Color.BLACK)
                                paint.textSize = 10f
                                paint.typeface = if (rIdx == 0 || styled?.bold == true) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                                canvas.drawText(cellText.take(28), left + 6f, y + 17f, paint)
                            }
                            y += rowH
                        }
                        y += 12f
                    }
                }
                else -> {
                    val textSize = when (block.type) {
                        WordBlockType.HEADING_1 -> 20f
                        WordBlockType.HEADING_2 -> 16f
                        WordBlockType.HEADING_3 -> 13f
                        else -> block.fontSizeSp.toFloat().coerceIn(8f, 26f)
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
                        WordBlockType.NUMBERED -> "${block.listNumber}.  "
                        else -> ""
                    }
                    val indent = block.indentLeftDp.coerceIn(0f, 48f)
                    val lines = wrapText(prefix + block.text, paint, pageW - margin * 2f - indent)
                    lines.forEach { line ->
                        if (y + textSize * 1.4f > maxY) newPage()
                        val x = when (block.alignment) {
                            BlockAlignment.CENTER -> (pageW - paint.measureText(line)) / 2f
                            BlockAlignment.RIGHT -> pageW - margin - paint.measureText(line)
                            else -> margin + indent
                        }
                        canvas.drawText(line, x, y + textSize, paint)
                        y += textSize * block.lineSpacing
                    }
                    y += block.spaceAfterDp.coerceIn(2f, 16f)
                }
            }
        }
        paintFooter()
        pdf.finishPage(page)
        targetFile.parentFile?.mkdirs()
        FileOutputStream(targetFile).use { pdf.writeTo(it) }
        pdf.close()
        targetFile
    }

    // ==================== EXCEL (.xlsx / .xlsm / .csv) ====================

    fun saveXlsx(model: WorkbookModel, targetFile: File): Result<File> =
        OoxmlXlsxEngine.saveXlsx(model, targetFile)

    fun loadXlsx(bytes: ByteArray, title: String): Result<WorkbookModel> = runCatching {
        OoxmlXlsxEngine.loadXlsx(readZipEntries(bytes), title).getOrThrow()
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
            sheets = listOf(
                WorksheetModel(
                    name = "Sheet1",
                    rowCount = maxOf(30, lines.size + 10),
                    colCount = 12,
                    cells = cells
                )
            )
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

    // ==================== POWERPOINT (.pptx / .ppsx) ====================

    fun savePptx(model: PresentationModel, targetFile: File): Result<File> =
        OoxmlPptxEngine.savePptx(model, targetFile)

    fun loadPptx(bytes: ByteArray, title: String): Result<PresentationModel> = runCatching {
        OoxmlPptxEngine.loadPptx(readZipEntries(bytes), title).getOrThrow()
    }

    fun exportPresentationToPdf(model: PresentationModel, targetFile: File): Result<File> =
        OoxmlPptxEngine.exportPresentationToPdf(model, targetFile)

    // ==================== TEXT EXTRACTION FOR SEARCH / AI ====================

    fun extractPlainTextFromOffice(bytes: ByteArray, extension: String): String {
        return when (extension.lowercase()) {
            "docx", "docm" -> loadDocx(bytes, "doc").getOrNull()?.blocks?.joinToString("\n") { b ->
                if (b.type == WordBlockType.TABLE) b.tableRows.joinToString("\n") { it.joinToString(" | ") } else b.text
            }.orEmpty()
            "xlsx", "xlsm" -> loadXlsx(bytes, "book").getOrNull()?.sheets?.joinToString("\n\n") { s ->
                "${s.name}:\n" + s.cells.entries.take(150).joinToString("\n") { "${it.key}: ${FormulaEvaluator.evaluateCellDisplay(s, it.key)}" }
            }.orEmpty()
            "pptx", "ppsx" -> loadPptx(bytes, "deck").getOrNull()?.slides?.joinToString("\n\n") { s ->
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
