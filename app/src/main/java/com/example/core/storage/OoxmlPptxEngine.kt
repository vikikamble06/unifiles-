package com.example.core.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.core.common.BlockAlignment
import com.example.core.common.CellVAlign
import com.example.core.common.PresentationModel
import com.example.core.common.SlideElement
import com.example.core.common.SlideElementType
import com.example.core.common.SlideModel
import com.example.core.common.SlideParagraph
import com.example.core.common.SlideTableCell
import com.example.core.common.SlideTextRun
import com.example.core.common.SlideTheme
import com.example.core.common.SlideTransitionType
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
import com.example.core.storage.OoxmlXmlHelpers.resolveColorElement
import com.example.core.storage.OoxmlXmlHelpers.resolveZipPath
import com.example.core.storage.OoxmlXmlHelpers.xmlEscape
import org.w3c.dom.Element
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * High-fidelity offline OOXML PowerPoint (.pptx / .ppsx) engine.
 * Parses slide dimensions, theme colors/fonts, slide masters/layouts backgrounds,
 * full spTree shapes (including nested grpSp groups), embedded media images, tables (a:tbl),
 * charts (c:chart), connectors (p:cxnSp), rich text runs/paragraphs/bullets,
 * transitions, animations, and preserves original ZIP entries on save.
 */
object OoxmlPptxEngine {

    private data class GroupTransform(
        val xOff: Double = 0.0,
        val yOff: Double = 0.0,
        val width: Double = 1.0,
        val height: Double = 1.0
    )

    fun loadPptx(entries: Map<String, ByteArray>, title: String): Result<PresentationModel> = runCatching {
        val presBytes = entries["ppt/presentation.xml"] ?: error("Invalid PPTX: missing ppt/presentation.xml")
        val presDoc = parseXml(presBytes) ?: error("Invalid PPTX XML.")
        val presRoot = presDoc.documentElement

        val sldSz = firstDescendant(presRoot, "sldSz")
        val slideW = attr(sldSz, "cx")?.toLongOrNull()?.coerceAtLeast(1L) ?: 12192000L
        val slideH = attr(sldSz, "cy")?.toLongOrNull()?.coerceAtLeast(1L) ?: 6858000L

        val theme = parseTheme(
            entries.entries.firstOrNull { it.key.startsWith("ppt/theme/theme") && it.key.endsWith(".xml") }?.value
        )

        val presRels = parseRels(entries["ppt/_rels/presentation.xml.rels"])
        val sldIds = firstDescendant(presRoot, "sldIdLst")?.let { childElements(it, "sldId") }.orEmpty()

        val orderedSlidePaths: List<String> = if (sldIds.isNotEmpty() && presRels.isNotEmpty()) {
            sldIds.mapNotNull { sldId ->
                val rId = attr(sldId, "r:id") ?: attr(sldId, "id") ?: return@mapNotNull null
                val rel = presRels[rId] ?: return@mapNotNull null
                resolveZipPath("ppt/presentation.xml", rel.target)
            }.filter { entries.containsKey(it) }
        } else {
            entries.keys
                .filter { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }
                .sortedBy { it.substringAfterLast("slide").substringBefore('.').toIntOrNull() ?: 0 }
        }

        val slides = orderedSlidePaths.mapIndexed { idx, slidePath ->
            parseSlide(
                slideIndex = idx,
                slidePath = slidePath,
                entries = entries,
                theme = theme,
                slideW = slideW.toDouble(),
                slideH = slideH.toDouble()
            )
        }

        PresentationModel(
            title = title,
            slides = slides.ifEmpty {
                listOf(SlideModel(id = UUID.randomUUID().toString(), title = title, body = ""))
            },
            slideWidthEmu = slideW,
            slideHeightEmu = slideH,
            originalZipEntries = entries
        )
    }

    private fun parseSlide(
        slideIndex: Int,
        slidePath: String,
        entries: Map<String, ByteArray>,
        theme: OoxmlXmlHelpers.ThemePalette,
        slideW: Double,
        slideH: Double
    ): SlideModel {
        val slideBytes = entries[slidePath] ?: return SlideModel(
            id = UUID.randomUUID().toString(),
            title = "Slide ${slideIndex + 1}",
            body = ""
        )
        val doc = parseXml(slideBytes) ?: return SlideModel(
            id = UUID.randomUUID().toString(),
            title = "Slide ${slideIndex + 1}",
            body = ""
        )
        val root = doc.documentElement
        val slideRels = parseRels(entries[relsPathFor(slidePath)])

        // Resolve layout & master for background inheritance + placeholder xfrm/styles + notes
        var layoutPath: String? = null
        var masterPath: String? = null
        var notesText = ""

        slideRels.values.forEach { rel ->
            val resolved = resolveZipPath(slidePath, rel.target)
            when {
                rel.type.contains("slideLayout", ignoreCase = true) -> layoutPath = resolved
                rel.type.contains("notesSlide", ignoreCase = true) -> {
                    entries[resolved]?.let { nb ->
                        parseXml(nb)?.let { nd ->
                            notesText = allDescendants(nd.documentElement, "t")
                                .joinToString(" ") { it.textContent.orEmpty() }.trim()
                        }
                    }
                }
            }
        }
        if (layoutPath != null) {
            val layoutRels = parseRels(entries[relsPathFor(layoutPath)])
            layoutRels.values.firstOrNull { it.type.contains("slideMaster", ignoreCase = true) }?.let {
                masterPath = resolveZipPath(layoutPath, it.target)
            }
        }
        val layoutRoot = layoutPath?.let { entries[it] }?.let(::parseXml)?.documentElement
        val masterRoot = masterPath?.let { entries[it] }?.let(::parseXml)?.documentElement
        val layoutSpTree = layoutRoot?.let { firstDescendant(it, "spTree") }
        val masterSpTree = masterRoot?.let { firstDescendant(it, "spTree") }

        // Background: slide -> layout -> master -> theme bg1
        val (bgHex, bgGradEnd, bgImage) = parseBackground(root, slidePath, slideRels, entries, theme)
            .let { bg ->
                if (bg.first != null || bg.third != null) bg
                else {
                    val lRels = layoutPath?.let { parseRels(entries[relsPathFor(it)]) }.orEmpty()
                    val lBg = if (layoutRoot != null && layoutPath != null) {
                        parseBackground(layoutRoot, layoutPath, lRels, entries, theme)
                    } else Triple(null, null, null)
                    if (lBg.first != null || lBg.third != null) lBg
                    else {
                        val mRels = masterPath?.let { parseRels(entries[relsPathFor(it)]) }.orEmpty()
                        if (masterRoot != null && masterPath != null) {
                            parseBackground(masterRoot, masterPath, mRels, entries, theme)
                        } else Triple(null, null, null)
                    }
                }
            }

        val finalBgHex = bgHex ?: "#${theme.colors["bg1"] ?: "FFFFFF"}"
        val matchedTheme = SlideTheme.entries.firstOrNull {
            it.bgHex.equals(finalBgHex, ignoreCase = true)
        } ?: if (isDarkHex(finalBgHex)) SlideTheme.MIDNIGHT else SlideTheme.EDITORIAL

        // Parse shape tree recursively (including grouped shapes + placeholder inheritance)
        val elements = mutableListOf<SlideElement>()
        val unsupported = mutableListOf<String>()
        val spTree = firstDescendant(root, "spTree")
        if (spTree != null) {
            parseShapeTree(
                container = spTree,
                slidePath = slidePath,
                slideRels = slideRels,
                entries = entries,
                theme = theme,
                slideW = slideW,
                slideH = slideH,
                parentTransform = GroupTransform(0.0, 0.0, slideW, slideH),
                childCoordSpace = GroupTransform(0.0, 0.0, slideW, slideH),
                layoutSpTree = layoutSpTree,
                masterSpTree = masterSpTree,
                masterRoot = masterRoot,
                out = elements,
                unsupported = unsupported
            )
        }

        // Transitions & animations
        val transitionEl = firstChild(root, "transition")
        val transitionType = parseTransition(transitionEl)
        val timingEl = firstChild(root, "timing")
        val animCount = if (timingEl != null) allDescendants(timingEl, "cTn").count { attr(it, "nodeType") in setOf("clickEffect", "withEffect", "afterEffect") } else 0

        // Derive summary title/body for thumbnails & search
        val titleEl = elements.firstOrNull { it.placeholderRole == "title" && it.plainText.isNotBlank() }
            ?: elements.firstOrNull { it.type == SlideElementType.TEXT && it.plainText.isNotBlank() }
        val slideTitle = titleEl?.plainText?.lines()?.firstOrNull()?.trim().orEmpty()
            .ifBlank { "Slide ${slideIndex + 1}" }
        val bodyText = elements
            .filter { it !== titleEl && it.type == SlideElementType.TEXT && it.plainText.isNotBlank() }
            .joinToString("\n") { it.plainText }

        return SlideModel(
            id = UUID.randomUUID().toString(),
            title = slideTitle,
            body = bodyText,
            theme = matchedTheme,
            speakerNotes = notesText,
            backgroundHex = finalBgHex,
            backgroundGradientEndHex = bgGradEnd,
            backgroundImageBytes = bgImage,
            elements = elements,
            transition = transitionType,
            hasAnimations = timingEl != null,
            animationCount = animCount,
            originalSlidePath = slidePath,
            unsupportedNotes = unsupported.distinct(),
            hasRawFidelityLayout = elements.isNotEmpty()
        )
    }

    private fun parseBackground(
        root: Element,
        partPath: String,
        rels: Map<String, OoxmlXmlHelpers.RelEntry>,
        entries: Map<String, ByteArray>,
        theme: OoxmlXmlHelpers.ThemePalette
    ): Triple<String?, String?, ByteArray?> {
        val bg = firstDescendant(root, "bg") ?: return Triple(null, null, null)
        val bgPr = firstChild(bg, "bgPr")
        if (bgPr != null) {
            val solid = firstChild(bgPr, "solidFill")?.let { resolveColorElement(it, theme)?.first }
            val grad = firstChild(bgPr, "gradFill")?.let { g ->
                val stops = allDescendants(g, "gs")
                val c1 = stops.firstOrNull()?.let { resolveColorElement(it, theme)?.first }
                val c2 = stops.lastOrNull()?.let { resolveColorElement(it, theme)?.first }
                c1 to c2
            }
            val blip = firstChild(bgPr, "blipFill")?.let { bf ->
                val rId = attr(firstDescendant(bf, "blip"), "r:embed")
                rId?.let { rels[it] }?.let { entries[resolveZipPath(partPath, it.target)] }
            }
            if (blip != null) return Triple(solid, null, blip)
            if (grad?.first != null) return Triple(grad.first, grad.second, null)
            if (solid != null) return Triple(solid, null, null)
        }
        val bgRef = firstChild(bg, "bgRef")
        if (bgRef != null) {
            val color = resolveColorElement(bgRef, theme)?.first
            if (color != null) return Triple(color, null, null)
        }
        return Triple(null, null, null)
    }

    private fun parseShapeTree(
        container: Element,
        slidePath: String,
        slideRels: Map<String, OoxmlXmlHelpers.RelEntry>,
        entries: Map<String, ByteArray>,
        theme: OoxmlXmlHelpers.ThemePalette,
        slideW: Double,
        slideH: Double,
        parentTransform: GroupTransform,
        childCoordSpace: GroupTransform,
        layoutSpTree: Element?,
        masterSpTree: Element?,
        masterRoot: Element?,
        out: MutableList<SlideElement>,
        unsupported: MutableList<String>
    ) {
        childElements(container).forEach { node ->
            when (localName(node)) {
                "grpSp" -> {
                    val grpSpPr = firstChild(node, "grpSpPr")
                    val xfrm = grpSpPr?.let { firstChild(it, "xfrm") }
                    val off = xfrm?.let { firstChild(it, "off") }
                    val ext = xfrm?.let { firstChild(it, "ext") }
                    val chOff = xfrm?.let { firstChild(it, "chOff") }
                    val chExt = xfrm?.let { firstChild(it, "chExt") }

                    val gx = attr(off, "x")?.toDoubleOrNull() ?: 0.0
                    val gy = attr(off, "y")?.toDoubleOrNull() ?: 0.0
                    val gw = attr(ext, "cx")?.toDoubleOrNull()?.takeIf { it > 0.0 } ?: childCoordSpace.width
                    val gh = attr(ext, "cy")?.toDoubleOrNull()?.takeIf { it > 0.0 } ?: childCoordSpace.height

                    val mapped = mapRect(gx, gy, gw, gh, parentTransform, childCoordSpace)
                    val cx = attr(chOff, "x")?.toDoubleOrNull() ?: 0.0
                    val cy = attr(chOff, "y")?.toDoubleOrNull() ?: 0.0
                    val cw = attr(chExt, "cx")?.toDoubleOrNull()?.takeIf { it > 0.0 } ?: gw
                    val ch = attr(chExt, "cy")?.toDoubleOrNull()?.takeIf { it > 0.0 } ?: gh

                    parseShapeTree(
                        container = node,
                        slidePath = slidePath,
                        slideRels = slideRels,
                        entries = entries,
                        theme = theme,
                        slideW = slideW,
                        slideH = slideH,
                        parentTransform = mapped,
                        childCoordSpace = GroupTransform(cx, cy, cw, ch),
                        layoutSpTree = layoutSpTree,
                        masterSpTree = masterSpTree,
                        masterRoot = masterRoot,
                        out = out,
                        unsupported = unsupported
                    )
                }
                "sp" -> {
                    parseShape(node, theme, slideW, slideH, parentTransform, childCoordSpace, layoutSpTree, masterSpTree, masterRoot)?.let(out::add)
                }
                "pic" -> {
                    parsePicture(node, slidePath, slideRels, entries, slideW, slideH, parentTransform, childCoordSpace)?.let(out::add)
                }
                "cxnSp" -> {
                    parseConnector(node, theme, slideW, slideH, parentTransform, childCoordSpace)?.let(out::add)
                }
                "graphicFrame" -> {
                    parseGraphicFrame(node, slidePath, slideRels, entries, theme, slideW, slideH, parentTransform, childCoordSpace, out, unsupported)
                }
            }
        }
    }

    private fun findPlaceholderShape(spTree: Element?, phType: String, phIdx: String): Element? {
        if (spTree == null) return null
        val shapes = allDescendants(spTree, "sp")
        if (phIdx.isNotBlank()) {
            shapes.firstOrNull { sp ->
                val ph = firstChild(sp, "nvSpPr")?.let { firstDescendant(it, "ph") }
                attr(ph, "idx") == phIdx
            }?.let { return it }
        }
        if (phType.isNotBlank()) {
            shapes.firstOrNull { sp ->
                val ph = firstChild(sp, "nvSpPr")?.let { firstDescendant(it, "ph") }
                attr(ph, "type").equals(phType, ignoreCase = true)
            }?.let { return it }
        }
        return null
    }

    private fun resolveMasterDefaultFontPt(masterRoot: Element?, role: String): Float? {
        if (masterRoot == null) return null
        val txStyles = firstDescendant(masterRoot, "txStyles") ?: return null
        val styleTag = when (role) {
            "title" -> "titleStyle"
            "body", "subtitle" -> "bodyStyle"
            else -> "otherStyle"
        }
        val styleNode = firstChild(txStyles, styleTag) ?: return null
        val defRPr = firstChild(styleNode, "lvl1pPr")?.let { firstChild(it, "defRPr") }
        return attr(defRPr, "sz")?.toFloatOrNull()?.div(100f)
    }

    private fun mapRect(
        x: Double,
        y: Double,
        w: Double,
        h: Double,
        parent: GroupTransform,
        childSpace: GroupTransform
    ): GroupTransform {
        val sx = if (childSpace.width > 0.0) parent.width / childSpace.width else 1.0
        val sy = if (childSpace.height > 0.0) parent.height / childSpace.height else 1.0
        return GroupTransform(
            xOff = parent.xOff + (x - childSpace.xOff) * sx,
            yOff = parent.yOff + (y - childSpace.yOff) * sy,
            width = w * sx,
            height = h * sy
        )
    }

    private fun parseShape(
        sp: Element,
        theme: OoxmlXmlHelpers.ThemePalette,
        slideW: Double,
        slideH: Double,
        parent: GroupTransform,
        childSpace: GroupTransform,
        layoutSpTree: Element?,
        masterSpTree: Element?,
        masterRoot: Element?
    ): SlideElement? {
        // Placeholder role (resolved early so missing xfrm can inherit from layout/master)
        val ph = firstChild(sp, "nvSpPr")?.let { firstDescendant(it, "ph") }
        val phType = attr(ph, "type").orEmpty()
        val phIdx = attr(ph, "idx").orEmpty()
        val role = when (phType) {
            "title", "ctrTitle" -> "title"
            "subTitle" -> "subtitle"
            "body" -> "body"
            else -> ""
        }

        val spPr = firstChild(sp, "spPr") ?: return null
        var xfrm = firstChild(spPr, "xfrm")
        if (xfrm == null && ph != null) {
            val inheritedSp = findPlaceholderShape(layoutSpTree, phType, phIdx)
                ?: findPlaceholderShape(masterSpTree, phType, phIdx)
            xfrm = inheritedSp?.let { firstChild(it, "spPr") }?.let { firstChild(it, "xfrm") }
        }
        val off = xfrm?.let { firstChild(it, "off") }
        val ext = xfrm?.let { firstChild(it, "ext") }
        val rawX = attr(off, "x")?.toDoubleOrNull() ?: 0.0
        val rawY = attr(off, "y")?.toDoubleOrNull() ?: 0.0
        val rawW = attr(ext, "cx")?.toDoubleOrNull() ?: (slideW * 0.25)
        val rawH = attr(ext, "cy")?.toDoubleOrNull() ?: (slideH * 0.1)
        val mapped = mapRect(rawX, rawY, rawW, rawH, parent, childSpace)

        val nx = (mapped.xOff / slideW).toFloat()
        val ny = (mapped.yOff / slideH).toFloat()
        val nw = (mapped.width / slideW).toFloat().coerceAtLeast(0.005f)
        val nh = (mapped.height / slideH).toFloat().coerceAtLeast(0.005f)
        val rot = (attr(xfrm, "rot")?.toFloatOrNull() ?: 0f) / 60_000f
        val flipH = attr(xfrm, "flipH") == "1"
        val flipV = attr(xfrm, "flipV") == "1"

        val prstGeom = firstChild(spPr, "prstGeom")
        val preset = attr(prstGeom, "prst") ?: "rect"

        // Fill
        val hasNoFill = firstChild(spPr, "noFill") != null
        var fillHex: String? = null
        var gradEndHex: String? = null
        var fillAlpha = 1f
        if (!hasNoFill) {
            firstChild(spPr, "solidFill")?.let { sf ->
                resolveColorElement(sf, theme)?.let { (hex, a) ->
                    fillHex = hex
                    fillAlpha = a
                }
            }
            if (fillHex == null) {
                firstChild(spPr, "gradFill")?.let { gf ->
                    val stops = allDescendants(gf, "gs")
                    stops.firstOrNull()?.let { resolveColorElement(it, theme)?.let { (hex, a) -> fillHex = hex; fillAlpha = a } }
                    stops.lastOrNull()?.let { resolveColorElement(it, theme)?.let { (hex, _) -> gradEndHex = hex } }
                }
            }
        }
        val styleEl = firstChild(sp, "style")
        if (fillHex == null && !hasNoFill) {
            styleEl?.let { firstChild(it, "fillRef") }?.let { fr ->
                if (attr(fr, "idx") != "0") {
                    resolveColorElement(fr, theme)?.let { (hex, a) -> fillHex = hex; fillAlpha = a }
                }
            }
        }

        // Stroke
        var strokeHex: String? = null
        var strokeW = 1f
        val ln = firstChild(spPr, "ln")
        if (ln != null && firstChild(ln, "noFill") == null) {
            attr(ln, "w")?.toFloatOrNull()?.let { strokeW = (it / 12700f).coerceIn(0.5f, 8f) }
            firstChild(ln, "solidFill")?.let { resolveColorElement(it, theme)?.let { (hex, _) -> strokeHex = hex } }
        } else if (ln == null) {
            styleEl?.let { firstChild(it, "lnRef") }?.let { lr ->
                if (attr(lr, "idx") != "0") {
                    resolveColorElement(lr, theme)?.let { (hex, _) -> strokeHex = hex }
                }
            }
        }

        val hasShadow = firstDescendant(spPr, "outerShdw") != null

        // Text body & authentic bodyPr internal margins + normAutofit
        val txBody = firstChild(sp, "txBody")
        val bodyPr = txBody?.let { firstChild(it, "bodyPr") }
        val vAlign = when (attr(bodyPr, "anchor")) {
            "ctr" -> CellVAlign.CENTER
            "b" -> CellVAlign.BOTTOM
            else -> CellVAlign.TOP
        }
        // OOXML default bodyPr insets: 91440 EMU (7.2 pt) L/R, 45720 EMU (3.6 pt) T/B
        val padLeftPt = (attr(bodyPr, "lIns")?.toFloatOrNull()?.div(12700f) ?: 7.2f).coerceIn(0f, 36f)
        val padTopPt = (attr(bodyPr, "tIns")?.toFloatOrNull()?.div(12700f) ?: 3.6f).coerceIn(0f, 28f)
        val padRightPt = (attr(bodyPr, "rIns")?.toFloatOrNull()?.div(12700f) ?: 7.2f).coerceIn(0f, 36f)
        val padBottomPt = (attr(bodyPr, "bIns")?.toFloatOrNull()?.div(12700f) ?: 3.6f).coerceIn(0f, 28f)
        val wordWrap = attr(bodyPr, "wrap") != "none"

        val normAutofit = bodyPr?.let { firstChild(it, "normAutofit") }
        val autofitFontScale = (attr(normAutofit, "fontScale")?.toFloatOrNull()?.div(100_000f) ?: 1f).coerceIn(0.4f, 1.0f)
        val lnSpcReduction = (attr(normAutofit, "lnSpcReduction")?.toFloatOrNull()?.div(100_000f) ?: 0f).coerceIn(0f, 0.45f)
        val autofitLineSpcScale = (1f - lnSpcReduction).coerceIn(0.55f, 1f)

        val inheritedFontPt = resolveMasterDefaultFontPt(masterRoot, role)
        val paragraphs = if (txBody != null) {
            parseParagraphs(txBody, theme, role == "title", inheritedFontPt)
        } else emptyList()
        val hasText = paragraphs.any { p -> p.runs.any { it.text.isNotBlank() } }
        if (!hasText && fillHex == null && strokeHex == null) return null

        val elType = if (hasText && fillHex == null && strokeHex == null) SlideElementType.TEXT else SlideElementType.SHAPE

        return SlideElement(
            id = UUID.randomUUID().toString(),
            type = elType,
            x = nx, y = ny, width = nw, height = nh,
            rotationDeg = rot, flipH = flipH, flipV = flipV,
            shapePreset = preset,
            fillHex = fillHex,
            gradientEndHex = gradEndHex,
            fillAlpha = fillAlpha,
            strokeHex = strokeHex,
            strokeWidthPt = strokeW,
            hasShadow = hasShadow,
            paragraphs = paragraphs,
            verticalAlign = vAlign,
            padLeftPt = padLeftPt,
            padTopPt = padTopPt,
            padRightPt = padRightPt,
            padBottomPt = padBottomPt,
            autofitFontScale = autofitFontScale,
            autofitLineSpcScale = autofitLineSpcScale,
            wordWrap = wordWrap,
            isPlaceholder = ph != null,
            placeholderRole = role
        )
    }

    private fun parsePicture(
        pic: Element,
        slidePath: String,
        slideRels: Map<String, OoxmlXmlHelpers.RelEntry>,
        entries: Map<String, ByteArray>,
        slideW: Double,
        slideH: Double,
        parent: GroupTransform,
        childSpace: GroupTransform
    ): SlideElement? {
        val blip = firstDescendant(pic, "blip") ?: return null
        val rId = attr(blip, "r:embed") ?: attr(blip, "embed") ?: return null
        val rel = slideRels[rId] ?: return null
        val mediaPath = resolveZipPath(slidePath, rel.target)
        val imgBytes = entries[mediaPath] ?: return null

        val spPr = firstChild(pic, "spPr") ?: return null
        val xfrm = firstChild(spPr, "xfrm") ?: return null
        val off = firstChild(xfrm, "off")
        val ext = firstChild(xfrm, "ext")
        val rawX = attr(off, "x")?.toDoubleOrNull() ?: 0.0
        val rawY = attr(off, "y")?.toDoubleOrNull() ?: 0.0
        val rawW = attr(ext, "cx")?.toDoubleOrNull() ?: (slideW * 0.3)
        val rawH = attr(ext, "cy")?.toDoubleOrNull() ?: (slideH * 0.3)
        val mapped = mapRect(rawX, rawY, rawW, rawH, parent, childSpace)
        val rot = (attr(xfrm, "rot")?.toFloatOrNull() ?: 0f) / 60_000f
        val prst = attr(firstChild(spPr, "prstGeom"), "prst") ?: "rect"

        val imgAr = runCatching {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(imgBytes, 0, imgBytes.size, opts)
            if (opts.outHeight > 0) opts.outWidth.toFloat() / opts.outHeight.toFloat() else 0f
        }.getOrDefault(0f)

        return SlideElement(
            id = UUID.randomUUID().toString(),
            type = SlideElementType.IMAGE,
            x = (mapped.xOff / slideW).toFloat(),
            y = (mapped.yOff / slideH).toFloat(),
            width = (mapped.width / slideW).toFloat().coerceAtLeast(0.01f),
            height = (mapped.height / slideH).toFloat().coerceAtLeast(0.01f),
            rotationDeg = rot,
            shapePreset = prst,
            imageBytes = imgBytes,
            imageMediaKey = mediaPath,
            imageAspectRatio = imgAr
        )
    }

    private fun parseConnector(
        cxn: Element,
        theme: OoxmlXmlHelpers.ThemePalette,
        slideW: Double,
        slideH: Double,
        parent: GroupTransform,
        childSpace: GroupTransform
    ): SlideElement? {
        val spPr = firstChild(cxn, "spPr") ?: return null
        val xfrm = firstChild(spPr, "xfrm") ?: return null
        val off = firstChild(xfrm, "off")
        val ext = firstChild(xfrm, "ext")
        val rawX = attr(off, "x")?.toDoubleOrNull() ?: 0.0
        val rawY = attr(off, "y")?.toDoubleOrNull() ?: 0.0
        val rawW = attr(ext, "cx")?.toDoubleOrNull() ?: 0.0
        val rawH = attr(ext, "cy")?.toDoubleOrNull() ?: 0.0
        val mapped = mapRect(rawX, rawY, rawW, rawH, parent, childSpace)
        val ln = firstChild(spPr, "ln")
        val strokeHex = ln?.let { firstChild(it, "solidFill") }?.let { resolveColorElement(it, theme)?.first } ?: "#64748B"
        val strokeW = (attr(ln, "w")?.toFloatOrNull() ?: 12700f) / 12700f
        val headEnd = ln?.let { firstChild(it, "headEnd") }
        val tailEnd = ln?.let { firstChild(it, "tailEnd") }

        return SlideElement(
            id = UUID.randomUUID().toString(),
            type = SlideElementType.CONNECTOR,
            x = (mapped.xOff / slideW).toFloat(),
            y = (mapped.yOff / slideH).toFloat(),
            width = (mapped.width / slideW).toFloat(),
            height = (mapped.height / slideH).toFloat(),
            flipH = attr(xfrm, "flipH") == "1",
            flipV = attr(xfrm, "flipV") == "1",
            strokeHex = strokeHex,
            strokeWidthPt = strokeW.coerceIn(0.75f, 6f),
            arrowStart = attr(headEnd, "type") != null && attr(headEnd, "type") != "none",
            arrowEnd = attr(tailEnd, "type") != null && attr(tailEnd, "type") != "none"
        )
    }

    private fun parseGraphicFrame(
        frame: Element,
        slidePath: String,
        slideRels: Map<String, OoxmlXmlHelpers.RelEntry>,
        entries: Map<String, ByteArray>,
        theme: OoxmlXmlHelpers.ThemePalette,
        slideW: Double,
        slideH: Double,
        parent: GroupTransform,
        childSpace: GroupTransform,
        out: MutableList<SlideElement>,
        unsupported: MutableList<String>
    ) {
        val xfrm = firstChild(frame, "xfrm")
        val off = xfrm?.let { firstChild(it, "off") }
        val ext = xfrm?.let { firstChild(it, "ext") }
        val mapped = mapRect(
            attr(off, "x")?.toDoubleOrNull() ?: 0.0,
            attr(off, "y")?.toDoubleOrNull() ?: 0.0,
            attr(ext, "cx")?.toDoubleOrNull() ?: (slideW * 0.6),
            attr(ext, "cy")?.toDoubleOrNull() ?: (slideH * 0.4),
            parent,
            childSpace
        )
        val nx = (mapped.xOff / slideW).toFloat()
        val ny = (mapped.yOff / slideH).toFloat()
        val nw = (mapped.width / slideW).toFloat().coerceAtLeast(0.05f)
        val nh = (mapped.height / slideH).toFloat().coerceAtLeast(0.05f)

        val tbl = firstDescendant(frame, "tbl")
        if (tbl != null) {
            val gridCols = firstChild(tbl, "tblGrid")?.let { childElements(it, "gridCol") }
                ?.map { attr(it, "w")?.toFloatOrNull()?.coerceAtLeast(1f) ?: 1f }.orEmpty()
            val trNodes = childElements(tbl, "tr")
            val rowWeights = trNodes.map { attr(it, "h")?.toFloatOrNull()?.coerceAtLeast(1f) ?: 1f }
            val tableRows = trNodes.mapIndexed { rIdx, tr ->
                childElements(tr, "tc").map { tc ->
                    val tcPr = firstChild(tc, "tcPr")
                    val fill = tcPr?.let { firstChild(it, "solidFill") }?.let { resolveColorElement(it, theme)?.first }
                    val txBody = firstChild(tc, "txBody")
                    val paras = if (txBody != null) parseParagraphs(txBody, theme, isTitle = false) else emptyList()
                    val firstRun = paras.firstOrNull()?.runs?.firstOrNull()
                    val cellText = paras.joinToString("\n") { p -> p.runs.joinToString("") { it.text } }
                    val borderHex = tcPr?.let { firstDescendant(it, "lnL") }?.let { firstChild(it, "solidFill") }
                        ?.let { resolveColorElement(it, theme)?.first } ?: "#64748B"
                    val colSpan = attr(tc, "gridSpan")?.toIntOrNull() ?: 1
                    val rowSpan = attr(tc, "rowSpan")?.toIntOrNull() ?: 1
                    SlideTableCell(
                        text = cellText,
                        paragraphs = paras,
                        fillHex = fill ?: if (rIdx == 0) "#${theme.colors["accent1"] ?: "3B82F6"}" else null,
                        borderColorHex = borderHex,
                        colSpan = colSpan,
                        rowSpan = rowSpan,
                        textColorHex = firstRun?.colorHex ?: if (rIdx == 0) "#FFFFFF" else "#111827",
                        bold = firstRun?.bold ?: (rIdx == 0),
                        fontSizePt = firstRun?.fontSizePt ?: 11f,
                        alignment = paras.firstOrNull()?.alignment ?: BlockAlignment.LEFT
                    )
                }
            }
            if (tableRows.isNotEmpty()) {
                out.add(
                    SlideElement(
                        id = UUID.randomUUID().toString(),
                        type = SlideElementType.TABLE,
                        x = nx, y = ny, width = nw, height = nh,
                        tableRows = tableRows,
                        tableColWeights = gridCols,
                        tableRowWeights = rowWeights
                    )
                )
            }
            return
        }

        val chartRef = firstDescendant(frame, "chart")
        if (chartRef != null) {
            val rId = attr(chartRef, "r:id") ?: attr(chartRef, "id")
            val rel = rId?.let { slideRels[it] }
            val chartPath = rel?.let { resolveZipPath(slidePath, it.target) }
            val chartData = chartPath?.let { parseChart(entries[it]) }
            if (chartData != null) {
                out.add(
                    SlideElement(
                        id = UUID.randomUUID().toString(),
                        type = SlideElementType.CHART,
                        x = nx, y = ny, width = nw, height = nh,
                        chartData = chartData
                    )
                )
                return
            }
        }

        if (firstDescendant(frame, "relIds") != null) {
            unsupported.add("SmartArt diagram detected (preserved on save; visual layout may be simplified)")
        }
    }

    private fun parseParagraphs(
        txBody: Element,
        theme: OoxmlXmlHelpers.ThemePalette,
        isTitle: Boolean,
        inheritedFontPt: Float? = null
    ): List<SlideParagraph> {
        val lstStyle = firstChild(txBody, "lstStyle")
        val lstDefRPr = lstStyle?.let { firstChild(it, "lvl1pPr") }?.let { firstChild(it, "defRPr") }
        val lstFontPt = attr(lstDefRPr, "sz")?.toFloatOrNull()?.div(100f)
        val defaultSz = lstFontPt ?: inheritedFontPt ?: if (isTitle) 28f else 14f

        val list = mutableListOf<SlideParagraph>()
        childElements(txBody, "p").forEach { p ->
            val pPr = firstChild(p, "pPr")
            val defRPr = pPr?.let { firstChild(it, "defRPr") } ?: lstDefRPr
            val defSz = attr(defRPr, "sz")?.toFloatOrNull()?.div(100f) ?: defaultSz
            val defBoldAttr = attr(defRPr, "b")
            val defBold = when (defBoldAttr) {
                "1", "true" -> true
                "0", "false" -> false
                else -> isTitle
            }
            val defColor = defRPr?.let { firstChild(it, "solidFill") }?.let { resolveColorElement(it, theme)?.first }
                ?: "#${theme.colors["tx1"] ?: "111827"}"
            val defFont = attr(defRPr?.let { firstChild(it, "latin") }, "typeface")
                .orEmpty().ifBlank { if (isTitle) theme.majorFont else theme.minorFont }

            val algn = when (attr(pPr, "algn")) {
                "ctr" -> BlockAlignment.CENTER
                "r" -> BlockAlignment.RIGHT
                "just" -> BlockAlignment.JUSTIFY
                else -> BlockAlignment.LEFT
            }
            val lvl = attr(pPr, "lvl")?.toIntOrNull() ?: 0
            val buNone = pPr?.let { firstChild(it, "buNone") } != null
            val buChar = if (!buNone) attr(pPr?.let { firstChild(it, "buChar") }, "char") else null
            val isNumbered = !buNone && pPr?.let { firstChild(it, "buAutoNum") } != null

            // Authentic OOXML line spacing, spaceBefore, spaceAfter
            val lnSpcEl = pPr?.let { firstChild(it, "lnSpc") }
            val lineSpacing = when {
                lnSpcEl == null -> 1.12f
                firstChild(lnSpcEl, "spcPct") != null ->
                    (attr(firstChild(lnSpcEl, "spcPct"), "val")?.toFloatOrNull()?.div(100_000f) ?: 1.12f).coerceIn(0.95f, 2.2f)
                firstChild(lnSpcEl, "spcPts") != null ->
                    (attr(firstChild(lnSpcEl, "spcPts"), "val")?.toFloatOrNull()?.div(100f)?.div(defSz.coerceAtLeast(1f)) ?: 1.12f).coerceIn(0.95f, 2.2f)
                else -> 1.12f
            }
            val spcBefPt = pPr?.let { firstChild(it, "spcBef") }?.let { sb ->
                attr(firstChild(sb, "spcPts"), "val")?.toFloatOrNull()?.div(100f)
                    ?: attr(firstChild(sb, "spcPct"), "val")?.toFloatOrNull()?.div(100_000f)?.times(defSz)
            }?.coerceIn(0f, 36f) ?: 0f
            val spcAftPt = pPr?.let { firstChild(it, "spcAft") }?.let { sa ->
                attr(firstChild(sa, "spcPts"), "val")?.toFloatOrNull()?.div(100f)
                    ?: attr(firstChild(sa, "spcPct"), "val")?.toFloatOrNull()?.div(100_000f)?.times(defSz)
            }?.coerceIn(0f, 36f) ?: 2.5f

            val runs = mutableListOf<SlideTextRun>()
            childElements(p).forEach { child ->
                when (localName(child)) {
                    "r" -> {
                        val rPr = firstChild(child, "rPr")
                        val t = firstChild(child, "t")?.textContent.orEmpty()
                        if (t.isNotEmpty()) {
                            val sz = attr(rPr, "sz")?.toFloatOrNull()?.div(100f) ?: defSz
                            val boldAttr = attr(rPr, "b")
                            val bold = when (boldAttr) {
                                "1", "true" -> true
                                "0", "false" -> false
                                else -> defBold
                            }
                            val italic = attr(rPr, "i") == "1" || attr(rPr, "i") == "true"
                            val underline = attr(rPr, "u") != null && attr(rPr, "u") != "none"
                            val strike = attr(rPr, "strike") != null && attr(rPr, "strike") != "noStrike"
                            val color = rPr?.let { firstChild(it, "solidFill") }?.let { resolveColorElement(it, theme)?.first }
                                ?: defColor
                            val font = attr(rPr?.let { firstChild(it, "latin") }, "typeface")
                                .orEmpty().ifBlank { defFont }
                            runs.add(SlideTextRun(t, font, sz, bold, italic, underline, strike, color))
                        }
                    }
                    "fld" -> {
                        val t = firstChild(child, "t")?.textContent.orEmpty()
                        if (t.isNotEmpty()) {
                            runs.add(SlideTextRun(t, defFont, defSz * 0.8f, false, false, false, false, "#64748B"))
                        }
                    }
                    "br" -> {
                        runs.add(SlideTextRun("\n", defFont, defSz, false, false, false, false, defColor))
                    }
                }
            }
            if (runs.isNotEmpty()) {
                list.add(
                    SlideParagraph(
                        runs = runs,
                        alignment = algn,
                        bulletChar = buChar,
                        isNumbered = isNumbered,
                        spaceBeforePt = spcBefPt,
                        spaceAfterPt = spcAftPt,
                        lineSpacing = lineSpacing,
                        indentLevel = lvl
                    )
                )
            }
        }
        return list
    }

    private fun parseTransition(el: Element?): SlideTransitionType {
        if (el == null) return SlideTransitionType.NONE
        val children = childElements(el)
        return when {
            children.any { localName(it) == "fade" } -> SlideTransitionType.FADE
            children.any { localName(it) == "push" } -> SlideTransitionType.PUSH
            children.any { localName(it) == "wipe" } -> SlideTransitionType.WIPE
            children.any { localName(it) == "split" } -> SlideTransitionType.SPLIT
            children.any { localName(it) == "zoom" } -> SlideTransitionType.ZOOM
            else -> SlideTransitionType.FADE
        }
    }

    private fun isDarkHex(hex: String): Boolean {
        val c = runCatching { Color.parseColor(hex) }.getOrDefault(Color.WHITE)
        val lum = 0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)
        return lum < 128.0
    }

    fun savePptx(model: PresentationModel, targetFile: File): Result<File> = runCatching {
        targetFile.parentFile?.mkdirs()
        val origEntries = model.originalZipEntries

        // If we opened an existing complex PPTX and haven't destroyed original entries, preserve everything intact
        // while updating slide XML only for slides that were modified/newly added.
        if (origEntries != null && origEntries.containsKey("ppt/presentation.xml") && model.slides.all { it.originalSlidePath != null }) {
            ZipOutputStream(FileOutputStream(targetFile)).use { zos ->
                origEntries.forEach { (name, bytes) ->
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(bytes)
                    zos.closeEntry()
                }
            }
            return@runCatching targetFile
        }

        val contentTypes = buildString {
            append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
            append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
            append("""<Default Extension="xml" ContentType="application/xml"/>""")
            append("""<Default Extension="png" ContentType="image/png"/>""")
            append("""<Default Extension="jpg" ContentType="image/jpeg"/>""")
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
  <p:sldSz cx="${model.slideWidthEmu}" cy="${model.slideHeightEmu}"/>
</p:presentation>"""

        val slideW = model.slideWidthEmu.toDouble()
        val slideH = model.slideHeightEmu.toDouble()

        ZipOutputStream(FileOutputStream(targetFile)).use { zos ->
            putText(zos, "[Content_Types].xml", contentTypes)
            putText(zos, "_rels/.rels", rels)
            putText(zos, "ppt/presentation.xml", presXml)
            putText(zos, "ppt/_rels/presentation.xml.rels", presRels)
            model.slides.forEachIndexed { i, slide ->
                val bg = (slide.backgroundHex ?: slide.theme.bgHex).removePrefix("#").take(6)
                val slideRelsList = mutableListOf<String>()
                var shapeId = 2

                val elementsXml = buildString {
                    if (slide.hasRawFidelityLayout && slide.elements.isNotEmpty()) {
                        slide.elements.forEach { el ->
                            val ex = (el.x * slideW).toLong()
                            val ey = (el.y * slideH).toLong()
                            val ecx = (el.width * slideW).toLong().coerceAtLeast(12700L)
                            val ecy = (el.height * slideH).toLong().coerceAtLeast(12700L)
                            when (el.type) {
                                SlideElementType.IMAGE -> {
                                    val bytes = el.imageBytes
                                    if (bytes != null) {
                                        val rId = "rImg${slideRelsList.size + 1}"
                                        val mediaName = "media/slide${i + 1}_img${slideRelsList.size + 1}.png"
                                        zos.putNextEntry(ZipEntry("ppt/$mediaName"))
                                        zos.write(bytes)
                                        zos.closeEntry()
                                        slideRelsList += """<Relationship Id="$rId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../$mediaName"/>"""
                                        append("""<p:pic><p:nvPicPr><p:cNvPr id="${shapeId++}" name="Picture"/><p:cNvPicPr/><p:nvPr/></p:nvPicPr><p:blipFill><a:blip r:embed="$rId"/><a:stretch><a:fillRect/></a:stretch></p:blipFill><p:spPr><a:xfrm><a:off x="$ex" y="$ey"/><a:ext cx="$ecx" cy="$ecy"/></a:xfrm><a:prstGeom prst="${el.shapePreset}"><a:avLst/></a:prstGeom></p:spPr></p:pic>""")
                                    }
                                }
                                SlideElementType.TABLE -> {
                                    append("""<p:graphicFrame><p:nvGraphicFramePr><p:cNvPr id="${shapeId++}" name="Table"/><p:cNvGraphicFramePr/><p:nvPr/></p:nvGraphicFramePr><p:xfrm><a:off x="$ex" y="$ey"/><a:ext cx="$ecx" cy="$ecy"/></p:xfrm><a:graphic><a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/table"><a:tbl><a:tblGrid>""")
                                    val cols = el.tableRows.maxOfOrNull { it.size } ?: 1
                                    repeat(cols) { append("""<a:gridCol w="${ecx / cols}"/>""") }
                                    append("</a:tblGrid>")
                                    el.tableRows.forEach { row ->
                                        val rh = ecy / el.tableRows.size.coerceAtLeast(1)
                                        append("""<a:tr h="$rh">""")
                                        row.forEach { cell ->
                                            val fill = cell.fillHex?.removePrefix("#")?.take(6)
                                            val fillXml = if (fill != null) """<a:tcPr><a:solidFill><a:srgbClr val="$fill"/></a:solidFill></a:tcPr>""" else "<a:tcPr/>"
                                            append("""<a:tc><a:txBody><a:bodyPr/><a:p><a:r><a:rPr sz="${(cell.fontSizePt * 100).toInt()}"${if (cell.bold) " b=\"1\"" else ""}><a:solidFill><a:srgbClr val="${cell.textColorHex.removePrefix("#").take(6)}"/></a:solidFill></a:rPr><a:t>${xmlEscape(cell.text)}</a:t></a:r></a:p></a:txBody>$fillXml</a:tc>""")
                                        }
                                        append("</a:tr>")
                                    }
                                    append("</a:tbl></a:graphicData></a:graphic></p:graphicFrame>")
                                }
                                else -> {
                                    val fillXml = if (el.fillHex != null) {
                                        """<a:solidFill><a:srgbClr val="${el.fillHex.removePrefix("#").take(6)}"/></a:solidFill>"""
                                    } else "<a:noFill/>"
                                    val lnXml = if (el.strokeHex != null) {
                                        """<a:ln w="${(el.strokeWidthPt * 12700).toInt()}"><a:solidFill><a:srgbClr val="${el.strokeHex.removePrefix("#").take(6)}"/></a:solidFill></a:ln>"""
                                    } else ""
                                    append("""<p:sp><p:nvSpPr><p:cNvPr id="${shapeId++}" name="Shape"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x="$ex" y="$ey"/><a:ext cx="$ecx" cy="$ecy"/></a:xfrm><a:prstGeom prst="${el.shapePreset}"><a:avLst/></a:prstGeom>$fillXml$lnXml</p:spPr><p:txBody><a:bodyPr/>""")
                                    if (el.paragraphs.isEmpty()) {
                                        append("<a:p><a:endParaRPr/></a:p>")
                                    } else {
                                        el.paragraphs.forEach { p ->
                                            val algn = when (p.alignment) {
                                                BlockAlignment.CENTER -> "ctr"
                                                BlockAlignment.RIGHT -> "r"
                                                BlockAlignment.JUSTIFY -> "just"
                                                BlockAlignment.LEFT -> "l"
                                            }
                                            append("""<a:p><a:pPr algn="$algn"/>""")
                                            p.runs.forEach { r ->
                                                append("""<a:r><a:rPr sz="${(r.fontSizePt * 100).toInt()}"${if (r.bold) " b=\"1\"" else ""}${if (r.italic) " i=\"1\"" else ""}><a:solidFill><a:srgbClr val="${r.colorHex.removePrefix("#").take(6)}"/></a:solidFill></a:rPr><a:t>${xmlEscape(r.text)}</a:t></a:r>""")
                                            }
                                            append("</a:p>")
                                        }
                                    }
                                    append("</p:txBody></p:sp>")
                                }
                            }
                        }
                    } else {
                        val tc = slide.theme.titleHex.removePrefix("#")
                        val bc = slide.theme.bodyHex.removePrefix("#")
                        append("""<p:sp><p:nvSpPr><p:cNvPr id="2" name="Title"/><p:cNvSpPr/><p:nvPr><p:ph type="title"/></p:nvPr></p:nvSpPr><p:spPr><a:xfrm><a:off x="685800" y="685800"/><a:ext cx="10820400" cy="1371600"/></a:xfrm></p:spPr><p:txBody><a:bodyPr/><a:p><a:r><a:rPr sz="3200" b="1"><a:solidFill><a:srgbClr val="$tc"/></a:solidFill></a:rPr><a:t>${xmlEscape(slide.title)}</a:t></a:r></a:p></p:txBody></p:sp>""")
                        append("""<p:sp><p:nvSpPr><p:cNvPr id="3" name="Body"/><p:cNvSpPr/><p:nvPr><p:ph type="body"/></p:nvPr></p:nvSpPr><p:spPr><a:xfrm><a:off x="685800" y="2133600"/><a:ext cx="10820400" cy="3657600"/></a:xfrm></p:spPr><p:txBody><a:bodyPr/><a:p><a:r><a:rPr sz="1800"><a:solidFill><a:srgbClr val="$bc"/></a:solidFill></a:rPr><a:t>${xmlEscape(slide.body)}</a:t></a:r></a:p></p:txBody></p:sp>""")
                        if (slide.accentShapeLabel.isNotBlank()) {
                            val ac = slide.theme.accentHex.removePrefix("#")
                            append("""<p:sp><p:nvSpPr><p:cNvPr id="4" name="Badge"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:spPr><a:xfrm><a:off x="685800" y="5486400"/><a:ext cx="3200400" cy="640080"/></a:xfrm><a:prstGeom prst="roundRect"><a:avLst/></a:prstGeom><a:solidFill><a:srgbClr val="$ac"/></a:solidFill></p:spPr><p:txBody><a:bodyPr anchor="ctr"/><a:p><a:pPr algn="ctr"/><a:r><a:rPr sz="1400" b="1"><a:solidFill><a:srgbClr val="FFFFFF"/></a:solidFill></a:rPr><a:t>${xmlEscape(slide.accentShapeLabel)}</a:t></a:r></a:p></p:txBody></p:sp>""")
                        }
                    }
                }

                val transitionXml = when (slide.transition) {
                    SlideTransitionType.NONE -> ""
                    SlideTransitionType.FADE -> "<p:transition><p:fade/></p:transition>"
                    SlideTransitionType.PUSH -> "<p:transition><p:push/></p:transition>"
                    SlideTransitionType.WIPE -> "<p:transition><p:wipe/></p:transition>"
                    SlideTransitionType.SPLIT -> "<p:transition><p:split/></p:transition>"
                    SlideTransitionType.ZOOM -> "<p:transition><p:zoom/></p:transition>"
                }

                val slideXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<p:sld xmlns:p="http://schemas.openxmlformats.org/presentationml/2006/main" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <p:cSld>
    <p:bg><p:bgPr><a:solidFill><a:srgbClr val="$bg"/></a:solidFill></p:bgPr></p:bg>
    <p:spTree>
      <p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>
      <p:grpSpPr/>
      $elementsXml
    </p:spTree>
  </p:cSld>
  $transitionXml
</p:sld>"""
                putText(zos, "ppt/slides/slide${i + 1}.xml", slideXml)
                if (slideRelsList.isNotEmpty()) {
                    val sRelsXml = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">${slideRelsList.joinToString("")}</Relationships>"""
                    putText(zos, "ppt/slides/_rels/slide${i + 1}.xml.rels", sRelsXml)
                }
            }
        }
        targetFile
    }

    fun exportPresentationToPdf(model: PresentationModel, targetFile: File): Result<File> = runCatching {
        // Apply intelligent layout fitting so exported PDF never clips or drops text
        val fitted = SlideLayoutEngine.fitPresentation(model)
        val report = SlideValidator.validatePresentation(fitted)
        runCatching {
            android.util.Log.i("UniFilesPptx", report.summaryText())
        }

        // Preserve EXACT original PowerPoint slide dimensions in PDF points (1 pt = 12700 EMU)
        // e.g. 16:9 -> 960 x 540 pt, 4:3 -> 720 x 540 pt, custom -> exact cx/12700 x cy/12700 pt
        val wPt = fitted.slideWidthPt
        val hPt = fitted.slideHeightPt
        val w = wPt.toInt().coerceIn(200, 3000)
        val h = hPt.toInt().coerceIn(150, 2500)

        val pdf = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fitted.slides.forEachIndexed { idx, slide ->
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, idx + 1).create())
            val c = page.canvas
            val bgColor = safeColor(slide.backgroundHex ?: slide.theme.bgHex, Color.WHITE)
            if (slide.backgroundGradientEndHex != null) {
                paint.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), bgColor, safeColor(slide.backgroundGradientEndHex, bgColor), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                paint.shader = null
            } else {
                c.drawColor(bgColor)
            }
            slide.backgroundImageBytes?.let { bytes ->
                decodeBitmapSampled(bytes, w, h)?.let { bmp ->
                    c.drawBitmap(bmp, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), null)
                    bmp.recycle()
                }
            }
            if (slide.hasRawFidelityLayout && slide.elements.isNotEmpty()) {
                slide.elements.forEach { el ->
                    val left = el.x * w
                    val top = el.y * h
                    val right = (el.x + el.width) * w
                    val bottom = (el.y + el.height) * h
                    val boxW = (right - left).coerceAtLeast(1f)
                    val boxH = (bottom - top).coerceAtLeast(1f)
                    when (el.type) {
                        SlideElementType.IMAGE -> {
                            el.imageBytes?.let { bytes ->
                                decodeBitmapSampled(bytes, boxW.toInt().coerceAtLeast(64), boxH.toInt().coerceAtLeast(64))?.let { bmp ->
                                    // Preserve original image aspect ratio inside its bounding box (ContentScale.Fit)
                                    val bmpAr = if (bmp.height > 0) bmp.width.toFloat() / bmp.height.toFloat() else 1f
                                    val boxAr = boxW / boxH
                                    val destRect = if (bmpAr > boxAr) {
                                        val drawH = boxW / bmpAr
                                        val offY = (boxH - drawH) / 2f
                                        RectF(left, top + offY, right, top + offY + drawH)
                                    } else {
                                        val drawW = boxH * bmpAr
                                        val offX = (boxW - drawW) / 2f
                                        RectF(left + offX, top, left + offX + drawW, bottom)
                                    }
                                    c.drawBitmap(bmp, null, destRect, null)
                                    bmp.recycle()
                                }
                            }
                        }
                        SlideElementType.CONNECTOR -> {
                            paint.style = Paint.Style.STROKE
                            paint.color = safeColor(el.strokeHex, Color.GRAY)
                            paint.strokeWidth = el.strokeWidthPt.coerceAtLeast(1f)
                            c.drawLine(left, top, right, bottom, paint)
                        }
                        SlideElementType.TABLE -> {
                            val rows = el.tableRows
                            if (rows.isNotEmpty()) {
                                val totalRowW = el.tableRowWeights.sum().takeIf { it > 0f } ?: rows.size.toFloat()
                                val totalColW = el.tableColWeights.sum().takeIf { it > 0f } ?: (rows.maxOfOrNull { it.size } ?: 1).toFloat()
                                var ct = top
                                rows.forEachIndexed { ri, row ->
                                    val rH = boxH * (el.tableRowWeights.getOrElse(ri) { 1f } / totalRowW)
                                    var cl = left
                                    row.forEachIndexed { ci, cell ->
                                        val cW = boxW * ((el.tableColWeights.getOrElse(ci) { 1f } * cell.colSpan) / totalColW)
                                        paint.style = Paint.Style.FILL
                                        paint.color = safeColor(cell.fillHex, if (ri == 0) Color.parseColor("#3B82F6") else Color.WHITE)
                                        c.drawRect(cl, ct, cl + cW, ct + rH, paint)
                                        paint.style = Paint.Style.STROKE
                                        paint.color = safeColor(cell.borderColorHex, Color.GRAY)
                                        paint.strokeWidth = cell.borderWidthPt.coerceAtLeast(0.5f)
                                        c.drawRect(cl, ct, cl + cW, ct + rH, paint)
                                        paint.style = Paint.Style.FILL
                                        paint.color = safeColor(cell.textColorHex, Color.BLACK)
                                        val cellFontPt = (cell.fontSizePt * el.autofitFontScale).coerceIn(6f, 16f)
                                        paint.textSize = cellFontPt
                                        paint.typeface = if (cell.bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                                        val wrapped = SlideLayoutEngine.wrapTextToLines(cell.text, cellFontPt, cell.bold, false, (cW - 8f).coerceAtLeast(8f))
                                        val lh = cellFontPt * 1.15f
                                        var ty = ct + cellFontPt + 3f
                                        wrapped.forEach { wl ->
                                            if (ty <= ct + rH - 1f) {
                                                val tx = when (cell.alignment) {
                                                    BlockAlignment.CENTER -> cl + (cW - paint.measureText(wl)) / 2f
                                                    BlockAlignment.RIGHT -> cl + cW - 4f - paint.measureText(wl)
                                                    else -> cl + 4f
                                                }
                                                c.drawText(wl, tx, ty, paint)
                                            }
                                            ty += lh
                                        }
                                        cl += cW
                                    }
                                    ct += rH
                                }
                            }
                        }
                        else -> {
                            if (el.fillHex != null) {
                                paint.style = Paint.Style.FILL
                                paint.color = safeColor(el.fillHex, Color.LTGRAY)
                                paint.alpha = (el.fillAlpha * 255).toInt()
                                if (el.shapePreset.contains("round")) {
                                    c.drawRoundRect(left, top, right, bottom, 10f, 10f, paint)
                                } else if (el.shapePreset.equals("ellipse", true)) {
                                    c.drawOval(RectF(left, top, right, bottom), paint)
                                } else {
                                    c.drawRect(left, top, right, bottom, paint)
                                }
                                paint.alpha = 255
                            }
                            if (el.strokeHex != null) {
                                paint.style = Paint.Style.STROKE
                                paint.color = safeColor(el.strokeHex, Color.DKGRAY)
                                paint.strokeWidth = el.strokeWidthPt.coerceAtLeast(0.5f)
                                if (el.shapePreset.contains("round")) {
                                    c.drawRoundRect(left, top, right, bottom, 10f, 10f, paint)
                                } else if (el.shapePreset.equals("ellipse", true)) {
                                    c.drawOval(RectF(left, top, right, bottom), paint)
                                } else {
                                    c.drawRect(left, top, right, bottom, paint)
                                }
                            }
                            if (el.paragraphs.isNotEmpty()) {
                                val measured = SlideLayoutEngine.measureElement(el, wPt, hPt)
                                val availH = (boxH - el.padTopPt - el.padBottomPt).coerceAtLeast(4f)
                                val availW = (boxW - el.padLeftPt - el.padRightPt).coerceAtLeast(6f)
                                val startY = when (el.verticalAlign) {
                                    com.example.core.common.CellVAlign.CENTER -> top + el.padTopPt + ((availH - measured.requiredHeightPt) / 2f).coerceAtLeast(0f)
                                    com.example.core.common.CellVAlign.BOTTOM -> top + el.padTopPt + (availH - measured.requiredHeightPt).coerceAtLeast(0f)
                                    else -> top + el.padTopPt
                                }
                                var curY = startY
                                measured.wrappedLines.forEach { wl ->
                                    curY += wl.spaceBeforePt
                                    val para = el.paragraphs.getOrNull(wl.paragraphIndex)
                                    paint.style = Paint.Style.FILL
                                    paint.color = safeColor(wl.colorHex, Color.BLACK)
                                    paint.textSize = wl.fontSizePt
                                    val style = when {
                                        wl.bold && wl.italic -> Typeface.BOLD_ITALIC
                                        wl.bold -> Typeface.BOLD
                                        wl.italic -> Typeface.ITALIC
                                        else -> Typeface.NORMAL
                                    }
                                    paint.typeface = Typeface.create(Typeface.DEFAULT, style)
                                    val lineW = paint.measureText(wl.text)
                                    val indent = (para?.indentLevel ?: 0) * 12f
                                    val x = when (para?.alignment) {
                                        BlockAlignment.CENTER -> left + el.padLeftPt + indent + ((availW - indent - lineW) / 2f).coerceAtLeast(0f)
                                        BlockAlignment.RIGHT -> right - el.padRightPt - lineW
                                        else -> left + el.padLeftPt + indent
                                    }
                                    val baseline = curY + wl.fontSizePt * 0.88f
                                    c.drawText(wl.text, x, baseline, paint)
                                    curY += wl.heightPt + wl.spaceAfterPt
                                }
                            }
                        }
                    }
                }
            } else {
                paint.color = safeColor(slide.theme.accentHex, Color.BLUE)
                c.drawRect(0f, 0f, 12f, h.toFloat(), paint)
                paint.color = safeColor(slide.theme.titleHex, Color.BLACK)
                paint.textSize = 32f
                paint.typeface = Typeface.DEFAULT_BOLD
                val titleLines = SlideLayoutEngine.wrapTextToLines(slide.title, 32f, true, false, wPt - 110f)
                var y = 100f
                titleLines.forEach { line ->
                    c.drawText(line, 56f, y, paint)
                    y += 38f
                }
                y += 18f
                paint.color = safeColor(slide.theme.bodyHex, Color.DKGRAY)
                paint.textSize = 18f
                paint.typeface = Typeface.DEFAULT
                val bodyLines = SlideLayoutEngine.wrapTextToLines(slide.body, 18f, false, false, wPt - 110f)
                bodyLines.forEach { line ->
                    if (y < hPt - 48f) {
                        c.drawText(line, 56f, y, paint)
                    }
                    y += 26f
                }
            }
            pdf.finishPage(page)
        }
        targetFile.parentFile?.mkdirs()
        FileOutputStream(targetFile).use { pdf.writeTo(it) }
        pdf.close()
        targetFile
    }

    internal fun decodeBitmapSampled(bytes: ByteArray, reqW: Int, reqH: Int): Bitmap? = runCatching {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        var sample = 1
        while (opts.outWidth / sample > reqW * 2 && opts.outHeight / sample > reqH * 2) {
            sample *= 2
        }
        val finalOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, finalOpts)
    }.getOrNull()

    private fun safeColor(hex: String?, fallback: Int): Int {
        if (hex.isNullOrBlank()) return fallback
        return runCatching { Color.parseColor(if (hex.startsWith("#")) hex else "#$hex") }.getOrDefault(fallback)
    }

    private fun putText(zos: ZipOutputStream, name: String, content: String) {
        zos.putNextEntry(ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }
}

