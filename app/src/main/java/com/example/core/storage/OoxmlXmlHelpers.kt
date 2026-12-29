package com.example.core.storage

import com.example.core.common.SheetChartData
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.roundToInt

/**
 * Shared namespace-agnostic OOXML XML parsing utilities for DOCX, XLSX, and PPTX.
 * Supports relationships resolution, theme color palettes (lumMod/lumOff), safe path joining,
 * gradients, and OOXML DrawingML chart extraction.
 */
internal object OoxmlXmlHelpers {

    fun parseXml(bytes: ByteArray): Document? = runCatching {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = false
            isValidating = false
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
        }
        factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
    }.getOrNull()

    fun localName(node: Node): String {
        val name = node.nodeName ?: return ""
        return name.substringAfter(':')
    }

    fun childElements(parent: Node, targetLocalName: String? = null): List<Element> {
        val list = mutableListOf<Element>()
        val children = parent.childNodes ?: return list
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n is Element && (targetLocalName == null || localName(n) == targetLocalName)) {
                list.add(n)
            }
        }
        return list
    }

    fun firstChild(parent: Node, targetLocalName: String): Element? {
        val children = parent.childNodes ?: return null
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n is Element && localName(n) == targetLocalName) return n
        }
        return null
    }

    fun firstDescendant(parent: Element, targetLocalName: String): Element? {
        val stack = ArrayDeque<Element>()
        stack.addLast(parent)
        while (stack.isNotEmpty()) {
            val cur = stack.removeFirst()
            val children = cur.childNodes
            for (i in 0 until children.length) {
                val n = children.item(i)
                if (n is Element) {
                    if (localName(n) == targetLocalName) return n
                    stack.addLast(n)
                }
            }
        }
        return null
    }

    fun allDescendants(parent: Element, targetLocalName: String): List<Element> {
        val out = mutableListOf<Element>()
        fun walk(el: Element) {
            val children = el.childNodes
            for (i in 0 until children.length) {
                val n = children.item(i)
                if (n is Element) {
                    if (localName(n) == targetLocalName) out.add(n)
                    walk(n)
                }
            }
        }
        walk(parent)
        return out
    }

    fun attr(el: Element?, name: String): String? {
        if (el == null) return null
        val direct = el.getAttribute(name)
        if (!direct.isNullOrEmpty()) return direct
        val attrs = el.attributes ?: return null
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            if (a.nodeName == name || a.nodeName.substringAfter(':') == name.substringAfter(':')) {
                return a.nodeValue
            }
        }
        return null
    }

    data class RelEntry(val id: String, val type: String, val target: String)

    fun parseRels(bytes: ByteArray?): Map<String, RelEntry> {
        if (bytes == null) return emptyMap()
        val doc = parseXml(bytes) ?: return emptyMap()
        val map = mutableMapOf<String, RelEntry>()
        allDescendants(doc.documentElement, "Relationship").forEach { el ->
            val id = attr(el, "Id").orEmpty()
            val type = attr(el, "Type").orEmpty()
            val target = attr(el, "Target").orEmpty()
            if (id.isNotBlank() && target.isNotBlank()) {
                map[id] = RelEntry(id, type, target)
            }
        }
        return map
    }

    fun relsPathFor(partPath: String): String {
        val normalized = partPath.trimStart('/')
        val slash = normalized.lastIndexOf('/')
        return if (slash < 0) {
            "_rels/$normalized.rels"
        } else {
            val dir = normalized.substring(0, slash)
            val file = normalized.substring(slash + 1)
            "$dir/_rels/$file.rels"
        }
    }

    fun resolveZipPath(basePartPath: String, relativeTarget: String): String {
        if (relativeTarget.startsWith("/")) return relativeTarget.trimStart('/')
        val baseDir = basePartPath.trimStart('/').substringBeforeLast('/', "")
        val combined = if (baseDir.isBlank()) relativeTarget else "$baseDir/$relativeTarget"
        val segments = mutableListOf<String>()
        combined.split('/').forEach { seg ->
            when (seg) {
                "", "." -> Unit
                ".." -> if (segments.isNotEmpty()) segments.removeAt(segments.lastIndex)
                else -> segments.add(seg)
            }
        }
        return segments.joinToString("/")
    }

    // ==================== THEME & COLOR RESOLUTION ====================

    data class ThemePalette(
        val colors: Map<String, String> = defaultColors(),
        val majorFont: String = "Sans",
        val minorFont: String = "Sans"
    ) {
        companion object {
            fun defaultColors(): Map<String, String> = mapOf(
                "dk1" to "000000", "tx1" to "000000",
                "lt1" to "FFFFFF", "bg1" to "FFFFFF",
                "dk2" to "1F2937", "tx2" to "1F2937",
                "lt2" to "F3F4F6", "bg2" to "F3F4F6",
                "accent1" to "4472C4", "accent2" to "ED7D31",
                "accent3" to "A5A5A5", "accent4" to "FFC000",
                "accent5" to "5B9BD5", "accent6" to "70AD47",
                "hlink" to "0563C1", "folHlink" to "954F72"
            )
        }
    }

    fun parseTheme(bytes: ByteArray?): ThemePalette {
        if (bytes == null) return ThemePalette()
        val doc = parseXml(bytes) ?: return ThemePalette()
        val root = doc.documentElement
        val colors = ThemePalette.defaultColors().toMutableMap()
        val clrScheme = firstDescendant(root, "clrScheme")
        if (clrScheme != null) {
            childElements(clrScheme).forEach { colorNode ->
                val key = localName(colorNode)
                val srgb = firstChild(colorNode, "srgbClr")
                val sysClr = firstChild(colorNode, "sysClr")
                val hex = attr(srgb, "val") ?: attr(sysClr, "lastClr") ?: attr(sysClr, "val")
                if (!hex.isNullOrBlank() && hex.length >= 6) {
                    colors[key] = hex.takeLast(6).uppercase(Locale.US)
                }
            }
            colors["tx1"] = colors["dk1"] ?: "000000"
            colors["bg1"] = colors["lt1"] ?: "FFFFFF"
            colors["tx2"] = colors["dk2"] ?: "1F2937"
            colors["bg2"] = colors["lt2"] ?: "F3F4F6"
        }
        val majorFont = firstDescendant(root, "majorFont")?.let { mf ->
            attr(firstChild(mf, "latin"), "typeface")
        }.orEmpty().ifBlank { "Sans" }
        val minorFont = firstDescendant(root, "minorFont")?.let { mf ->
            attr(firstChild(mf, "latin"), "typeface")
        }.orEmpty().ifBlank { "Sans" }
        return ThemePalette(colors, majorFont, minorFont)
    }

    fun resolveColorElement(parent: Element?, theme: ThemePalette): Pair<String, Float>? {
        if (parent == null) return null
        val srgb = firstChild(parent, "srgbClr")
        val scheme = firstChild(parent, "schemeClr")
        val prst = firstChild(parent, "prstClr")
        val el = srgb ?: scheme ?: prst ?: return null
        var hex = when {
            srgb != null -> attr(srgb, "val")?.takeLast(6)
            scheme != null -> theme.colors[attr(scheme, "val").orEmpty()] ?: "111827"
            prst != null -> presetColorHex(attr(prst, "val").orEmpty())
            else -> null
        } ?: return null

        var alpha = 1f
        attr(firstChild(el, "alpha"), "val")?.toFloatOrNull()?.let {
            alpha = (it / 100_000f).coerceIn(0f, 1f)
        }
        val lumMod = attr(firstChild(el, "lumMod"), "val")?.toFloatOrNull()?.div(100_000f)
        val lumOff = attr(firstChild(el, "lumOff"), "val")?.toFloatOrNull()?.div(100_000f)
        val tint = attr(firstChild(el, "tint"), "val")?.toFloatOrNull()?.div(100_000f)
        val shade = attr(firstChild(el, "shade"), "val")?.toFloatOrNull()?.div(100_000f)

        if (lumMod != null || lumOff != null || tint != null || shade != null) {
            hex = adjustColorHex(hex, lumMod, lumOff, tint, shade)
        }
        return "#${hex.uppercase(Locale.US)}" to alpha
    }

    fun adjustColorHex(hex6: String, lumMod: Float?, lumOff: Float?, tint: Float?, shade: Float?): String {
        val clean = hex6.removePrefix("#").takeLast(6)
        if (clean.length != 6) return clean
        val r = clean.substring(0, 2).toIntOrNull(16) ?: return clean
        val g = clean.substring(2, 4).toIntOrNull(16) ?: return clean
        val b = clean.substring(4, 6).toIntOrNull(16) ?: return clean
        var nr = r / 255f
        var ng = g / 255f
        var nb = b / 255f
        if (lumMod != null) {
            nr *= lumMod; ng *= lumMod; nb *= lumMod
        }
        if (lumOff != null) {
            nr += lumOff; ng += lumOff; nb += lumOff
        }
        if (tint != null) {
            nr = nr * tint + (1f - tint)
            ng = ng * tint + (1f - tint)
            nb = nb * tint + (1f - tint)
        }
        if (shade != null) {
            nr *= shade; ng *= shade; nb *= shade
        }
        val rr = (nr.coerceIn(0f, 1f) * 255f).roundToInt()
        val gg = (ng.coerceIn(0f, 1f) * 255f).roundToInt()
        val bb = (nb.coerceIn(0f, 1f) * 255f).roundToInt()
        return "%02X%02X%02X".format(rr, gg, bb)
    }

    private fun presetColorHex(name: String): String = when (name.lowercase(Locale.US)) {
        "white" -> "FFFFFF"
        "black" -> "000000"
        "red" -> "FF0000"
        "green" -> "008000"
        "blue" -> "0000FF"
        "yellow" -> "FFFF00"
        "orange" -> "FFA500"
        "purple" -> "800080"
        "gray", "grey" -> "808080"
        "lightgray", "lightgrey" -> "D3D3D3"
        "darkgray", "darkgrey" -> "4B5563"
        "cyan" -> "00FFFF"
        "magenta" -> "FF00FF"
        "navy" -> "000080"
        "teal" -> "008080"
        else -> "111827"
    }

    // ==================== CHART XML PARSER ====================

    fun parseChart(bytes: ByteArray?): SheetChartData? {
        if (bytes == null) return null
        val doc = parseXml(bytes) ?: return null
        val root = doc.documentElement
        val title = firstDescendant(root, "title")?.let { tEl ->
            allDescendants(tEl, "t").joinToString("") { it.textContent.orEmpty() }.trim()
        }.orEmpty()

        val chartType = when {
            firstDescendant(root, "pieChart") != null || firstDescendant(root, "pie3DChart") != null -> "pie"
            firstDescendant(root, "lineChart") != null || firstDescendant(root, "line3DChart") != null -> "line"
            else -> "bar"
        }

        val serNodes = allDescendants(root, "ser")
        if (serNodes.isEmpty()) return null

        val labels = mutableListOf<String>()
        val series = mutableListOf<Pair<String, List<Double>>>()

        serNodes.forEachIndexed { idx, ser ->
            val serName = firstDescendant(ser, "tx")?.let { tx ->
                allDescendants(tx, "v").firstOrNull()?.textContent?.trim()
            }.orEmpty().ifBlank { "Series ${idx + 1}" }

            if (labels.isEmpty()) {
                val catEl = firstChild(ser, "cat")
                if (catEl != null) {
                    val pts = allDescendants(catEl, "pt").sortedBy { attr(it, "idx")?.toIntOrNull() ?: 0 }
                    pts.forEach { pt ->
                        firstChild(pt, "v")?.textContent?.trim()?.let { labels.add(it) }
                    }
                }
            }

            val valEl = firstChild(ser, "val")
            val values = if (valEl != null) {
                allDescendants(valEl, "pt")
                    .sortedBy { attr(it, "idx")?.toIntOrNull() ?: 0 }
                    .map { pt -> firstChild(pt, "v")?.textContent?.trim()?.toDoubleOrNull() ?: 0.0 }
            } else emptyList()

            if (values.isNotEmpty()) {
                series.add(serName to values)
            }
        }
        if (series.isEmpty()) return null
        val finalLabels = labels.ifEmpty {
            val count = series.first().second.size
            (1..count).map { "Item $it" }
        }
        return SheetChartData(
            title = title,
            type = chartType,
            labels = finalLabels,
            series = series
        )
    }

    fun xmlEscape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}

