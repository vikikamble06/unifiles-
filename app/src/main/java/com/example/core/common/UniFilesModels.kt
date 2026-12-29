package com.example.core.common

enum class FileCategory(val label: String) {
    ALL("All Files"),
    RECENT("Recent"),
    DOCUMENTS("Documents"),
    WORD("Word"),
    SPREADSHEETS("Excel"),
    PRESENTATIONS("PowerPoint"),
    PDFS("PDF"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOWNLOADS("Downloads"),
    ARCHIVES("Archives"),
    APPS("Applications"),
    FAVORITES("Favorites"),
    TRASH("Trash"),
    OTHER("Other")
}

enum class SortField(val label: String) {
    NAME("Name"),
    MODIFIED("Modified Date"),
    SIZE("File Size"),
    TYPE("File Type")
}

enum class SortDirection(val label: String) {
    ASC("Ascending"),
    DESC("Descending")
}

enum class ViewMode { LIST, GRID }

data class FileItem(
    val uriString: String,
    val name: String,
    val pathDisplay: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedAt: Long,
    val mimeType: String,
    val extension: String,
    val category: FileCategory,
    val isFavorite: Boolean = false,
    val isExternalSaf: Boolean = false,
    val childCount: Int = 0,
    val absolutePath: String? = null
)

data class StorageStats(
    val deviceTotalBytes: Long,
    val deviceUsedBytes: Long,
    val deviceAvailableBytes: Long,
    val workspaceTotalBytes: Long,
    val categoryBytes: Map<FileCategory, Long>,
    val categoryCounts: Map<FileCategory, Int>,
    val totalFileCount: Int,
    val trashBytes: Long = 0L,
    val trashCount: Int = 0,
    val downloadsCount: Int = 0,
    val favoritesCount: Int = 0
)

data class DuplicateGroup(
    val hashPrefix: String,
    val fullHash: String,
    val sizeBytes: Long,
    val files: List<FileItem>
) {
    val wastedBytes: Long get() = sizeBytes * (files.size - 1).coerceAtLeast(0)
}

data class VaultEntry(
    val id: String,
    val originalName: String,
    val originalExtension: String,
    val originalSizeBytes: Long,
    val encryptedFileName: String,
    val addedAt: Long,
    val category: FileCategory
)

// ==================== WORD DOCUMENT MODEL (Full OOXML .docx backed) ====================

enum class BlockAlignment { LEFT, CENTER, RIGHT, JUSTIFY }
enum class WordBlockType { PARAGRAPH, HEADING_1, HEADING_2, HEADING_3, BULLET, NUMBERED, TABLE, IMAGE, PAGE_BREAK }
enum class PaperSize(val label: String, val widthTwips: Int, val heightTwips: Int) {
    A4("A4 (210×297 mm)", 11906, 16838),
    A3("A3 (297×420 mm)", 16838, 23811),
    LETTER("Letter (8.5×11 in)", 12240, 15840),
    LEGAL("Legal (8.5×14 in)", 12240, 20160);

    val aspectRatioPortrait: Float get() = widthTwips.toFloat() / heightTwips.toFloat()
}

data class WordRun(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val fontFamily: String = "Sans",
    val fontSizeSp: Int = 12,
    val colorHex: String = "#111827",
    val highlightHex: String? = null,
    val superscript: Boolean = false,
    val subscript: Boolean = false,
    val hyperlinkUrl: String? = null
)

data class WordTableCell(
    val text: String,
    val bgHex: String? = null,
    val borderColorHex: String = "#CBD5E1",
    val bold: Boolean = false,
    val italic: Boolean = false,
    val colorHex: String = "#111827",
    val alignment: BlockAlignment = BlockAlignment.LEFT,
    val colSpan: Int = 1,
    val rowSpan: Int = 1
)

data class WordBlock(
    val id: String,
    val type: WordBlockType = WordBlockType.PARAGRAPH,
    val text: String = "",
    val runs: List<WordRun> = emptyList(),
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val superscript: Boolean = false,
    val subscript: Boolean = false,
    val fontFamily: String = "Sans",
    val fontSizeSp: Int = 12,
    val colorHex: String = "#111827",
    val highlightHex: String? = null,
    val shadingHex: String? = null,
    val borderHex: String? = null,
    val alignment: BlockAlignment = BlockAlignment.LEFT,
    val lineSpacing: Float = 1.15f,
    val spaceBeforeDp: Float = 0f,
    val spaceAfterDp: Float = 6f,
    val indentLeftDp: Float = 0f,
    val listLevel: Int = 0,
    val listNumber: Int = 1,
    val tableRows: List<List<String>> = emptyList(),
    val styledTableRows: List<List<WordTableCell>> = emptyList(),
    val tableColWeights: List<Float> = emptyList(),
    val imageBytes: ByteArray? = null,
    val imageMediaKey: String? = null,
    val imageWidthFraction: Float = 0.8f,
    val imageAspectRatio: Float = 1.5f
)

data class WordDocumentModel(
    val title: String,
    val blocks: List<WordBlock>,
    val paperSize: PaperSize = PaperSize.A4,
    val marginDp: Int = 24,
    val lineSpacing: Float = 1.25f,
    val headerText: String = "",
    val footerText: String = "",
    val showPageNumbers: Boolean = true,
    val watermarkText: String = "",
    val pageBackgroundHex: String = "#FFFFFF",
    val pageBorderHex: String? = null,
    val isLandscape: Boolean = false,
    val columns: Int = 1,
    val originalZipEntries: Map<String, ByteArray>? = null
) {
    val wordCount: Int get() = blocks.sumOf { b ->
        if (b.type == WordBlockType.TABLE) {
            b.tableRows.sumOf { r -> r.sumOf { it.split(Regex("\\s+")).count { w -> w.isNotBlank() } } }
        } else {
            b.text.split(Regex("\\s+")).count { w -> w.isNotBlank() }
        }
    }

    val charCount: Int get() = blocks.sumOf { b ->
        if (b.type == WordBlockType.TABLE) {
            b.tableRows.sumOf { r -> r.sumOf { it.length } }
        } else {
            b.text.length
        }
    }
}

// ==================== SPREADSHEET MODEL (Full OOXML .xlsx & .csv backed) ====================

enum class CellFormat { GENERAL, NUMBER, CURRENCY, PERCENT, DATE, DECIMAL_2 }
enum class CellHAlign { LEFT, CENTER, RIGHT }
enum class CellVAlign { TOP, CENTER, BOTTOM }

data class SheetCell(
    val raw: String = "",
    val cachedValue: String? = null,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val fontFamily: String = "Sans",
    val fontSizeSp: Float = 11f,
    val colorHex: String = "#111827",
    val bgHex: String? = null,
    val borderTop: Boolean = false,
    val borderBottom: Boolean = false,
    val borderLeft: Boolean = false,
    val borderRight: Boolean = false,
    val borderColorHex: String = "#CBD5E1",
    val hAlign: CellHAlign = CellHAlign.LEFT,
    val vAlign: CellVAlign = CellVAlign.CENTER,
    val wrapText: Boolean = false,
    val rotationDeg: Int = 0,
    val format: CellFormat = CellFormat.GENERAL,
    val numberFormatPattern: String? = null,
    val styleIndex: Int = 0
)

data class MergedRange(
    val startRow: Int,
    val startCol: Int,
    val endRow: Int,
    val endCol: Int
)

data class SheetChartData(
    val title: String,
    val type: String, // "bar", "line", "pie"
    val labels: List<String>,
    val series: List<Pair<String, List<Double>>>
)

data class WorksheetModel(
    val name: String,
    val rowCount: Int = 40,
    val colCount: Int = 14,
    val cells: Map<String, SheetCell> = emptyMap(),
    val mergedRanges: List<MergedRange> = emptyList(),
    val colWidthsDp: Map<Int, Float> = emptyMap(),
    val rowHeightsDp: Map<Int, Float> = emptyMap(),
    val hiddenRows: Set<Int> = emptySet(),
    val hiddenCols: Set<Int> = emptySet(),
    val frozenRows: Int = 0,
    val frozenCols: Int = 0,
    val frozenHeaderRow: Boolean = true,
    val tabColorHex: String? = null,
    val isHidden: Boolean = false,
    val hasAutoFilter: Boolean = false,
    val charts: List<SheetChartData> = emptyList()
)

data class WorkbookModel(
    val title: String,
    val sheets: List<WorksheetModel>,
    val activeSheetIndex: Int = 0,
    val hasMacros: Boolean = false,
    val originalZipEntries: Map<String, ByteArray>? = null
)

// ==================== PRESENTATION MODEL (Full OOXML .pptx / .ppsx backed) ====================

enum class SlideTheme(val label: String, val bgHex: String, val titleHex: String, val bodyHex: String, val accentHex: String) {
    MIDNIGHT("Midnight Navy", "#0D1B2A", "#FFFFFF", "#CBD5E1", "#6C6EFF"),
    EDITORIAL("Editorial White", "#FFFFFF", "#111827", "#475569", "#2563EB"),
    SLATE("Charcoal Slate", "#1E293B", "#F8FAFC", "#CBD5E1", "#38BDF8"),
    SILVER("Warm Silver", "#F1F5F9", "#0F172A", "#334155", "#1D4ED8"),
    ROYAL("Royal Purple", "#1E1B4B", "#FFFFFF", "#E0E7FF", "#8B5CF6"),
    PASTEL("Soft Lavender", "#F3E8FF", "#1E1B4B", "#374151", "#7C3AED")
}

enum class SlideTransitionType(val label: String) {
    NONE("None"),
    FADE("Fade"),
    PUSH("Push"),
    WIPE("Wipe"),
    SPLIT("Split"),
    ZOOM("Zoom")
}

enum class SlideElementType { TEXT, SHAPE, IMAGE, TABLE, CHART, CONNECTOR }

data class SlideTextRun(
    val text: String,
    val fontFamily: String = "Sans",
    val fontSizePt: Float = 18f,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val colorHex: String = "#111827"
)

data class SlideParagraph(
    val runs: List<SlideTextRun>,
    val alignment: BlockAlignment = BlockAlignment.LEFT,
    val bulletChar: String? = null,
    val isNumbered: Boolean = false,
    val spaceBeforePt: Float = 0f,
    val spaceAfterPt: Float = 3f,
    val lineSpacing: Float = 1.12f,
    val indentLevel: Int = 0
)

data class SlideTableCell(
    val text: String,
    val paragraphs: List<SlideParagraph> = emptyList(),
    val fillHex: String? = null,
    val borderColorHex: String = "#475569",
    val borderWidthPt: Float = 0.75f,
    val colSpan: Int = 1,
    val rowSpan: Int = 1,
    val textColorHex: String = "#111827",
    val bold: Boolean = false,
    val fontSizePt: Float = 11f,
    val alignment: BlockAlignment = BlockAlignment.LEFT
)

data class SlideElement(
    val id: String,
    val type: SlideElementType,
    // Normalized coordinates (0f..1f relative to slide width/height)
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val rotationDeg: Float = 0f,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    val shapePreset: String = "rect", // rect, roundRect, ellipse, triangle, rightArrow, leftArrow, diamond, line, star5
    val fillHex: String? = null,
    val gradientEndHex: String? = null,
    val gradientAngleDeg: Float = 90f,
    val fillAlpha: Float = 1f,
    val strokeHex: String? = null,
    val strokeWidthPt: Float = 1f,
    val hasShadow: Boolean = false,
    val paragraphs: List<SlideParagraph> = emptyList(),
    val verticalAlign: CellVAlign = CellVAlign.TOP,
    // Authentic OOXML bodyPr internal margins (in points; PowerPoint default: 7.2pt L/R, 3.6pt T/B)
    val padLeftPt: Float = 7.2f,
    val padTopPt: Float = 3.6f,
    val padRightPt: Float = 7.2f,
    val padBottomPt: Float = 3.6f,
    // OOXML normAutofit scale (1f = 100%; e.g. 0.8f = 80%) and line spacing reduction
    val autofitFontScale: Float = 1f,
    val autofitLineSpcScale: Float = 1f,
    val wordWrap: Boolean = true,
    val imageBytes: ByteArray? = null,
    val imageMediaKey: String? = null,
    val imageAspectRatio: Float = 0f, // > 0 when original image aspect ratio is known
    val tableRows: List<List<SlideTableCell>> = emptyList(),
    val tableColWeights: List<Float> = emptyList(),
    val tableRowWeights: List<Float> = emptyList(),
    val chartData: SheetChartData? = null,
    val arrowEnd: Boolean = false,
    val arrowStart: Boolean = false,
    val isPlaceholder: Boolean = false,
    val placeholderRole: String = "", // title, body, subtitle, other
    val layoutAdjusted: Boolean = false,
    val layoutAdjustmentNote: String = ""
) {
    val plainText: String get() = paragraphs.joinToString("\n") { p -> p.runs.joinToString("") { it.text } }
}

data class SlideModel(
    val id: String,
    val title: String,
    val body: String,
    val accentShapeLabel: String = "",
    val theme: SlideTheme = SlideTheme.MIDNIGHT,
    val speakerNotes: String = "",
    val backgroundHex: String? = null,
    val backgroundGradientEndHex: String? = null,
    val backgroundImageBytes: ByteArray? = null,
    val elements: List<SlideElement> = emptyList(),
    val transition: SlideTransitionType = SlideTransitionType.FADE,
    val transitionDurationMs: Int = 500,
    val hasAnimations: Boolean = false,
    val animationCount: Int = 0,
    val originalSlidePath: String? = null,
    val unsupportedNotes: List<String> = emptyList(),
    val hasRawFidelityLayout: Boolean = false
)

data class PresentationModel(
    val title: String,
    val slides: List<SlideModel>,
    val slideWidthEmu: Long = 12192000L, // 16:9 default (960 pt)
    val slideHeightEmu: Long = 6858000L, // (540 pt)
    val originalZipEntries: Map<String, ByteArray>? = null
) {
    /** Exact original slide width in PowerPoint points (1 pt = 12700 EMU). */
    val slideWidthPt: Float
        get() = if (slideWidthEmu > 0L) (slideWidthEmu.toFloat() / 12700f).coerceIn(200f, 3000f) else 960f

    /** Exact original slide height in PowerPoint points (1 pt = 12700 EMU). */
    val slideHeightPt: Float
        get() = if (slideHeightEmu > 0L) (slideHeightEmu.toFloat() / 12700f).coerceIn(150f, 2500f) else 540f

    val aspectRatio: Float
        get() = if (slideHeightEmu > 0L) (slideWidthEmu.toFloat() / slideHeightEmu.toFloat()).coerceIn(0.6f, 3.0f) else (16f / 9f)
}

// ==================== AI ASSISTANT & TOOLS ====================

enum class AiRole { USER, ASSISTANT, ERROR }

data class AiMessage(
    val id: String,
    val role: AiRole,
    val text: String,
    val timestamp: Long = System.currentTimeMillis()
)

enum class PdfCompressionLevel(val label: String, val quality: Int, val scale: Float, val note: String) {
    LOW("Low", 85, 1.0f, "Best visual fidelity"),
    BALANCED("Balanced", 62, 0.85f, "Recommended size reduction"),
    HIGH("High", 38, 0.65f, "Smallest file size")
}

data class CompressionReport(
    val originalBytes: Long,
    val compressedBytes: Long,
    val outputUriString: String,
    val outputName: String
) {
    val savedBytes: Long get() = (originalBytes - compressedBytes).coerceAtLeast(0)
    val reductionPercent: Int get() = if (originalBytes > 0) ((savedBytes * 100L) / originalBytes).toInt() else 0
}

data class ScannedPage(
    val id: String,
    val imagePath: String,
    val rotationDegrees: Int = 0,
    val grayscale: Boolean = false,
    val brightness: Float = 0f,
    val contrast: Float = 1.05f
)

data class ArchiveEntryInfo(
    val name: String,
    val sizeBytes: Long,
    val isDirectory: Boolean
)
