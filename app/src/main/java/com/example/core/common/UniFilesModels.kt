package com.example.core.common

enum class FileCategory(val label: String) {
    ALL("All Files"),
    DOCUMENTS("Documents"),
    WORD("Word"),
    SPREADSHEETS("Excel"),
    PRESENTATIONS("PowerPoint"),
    PDFS("PDFs"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    ARCHIVES("Archives"),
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
    val childCount: Int = 0
)

data class StorageStats(
    val deviceTotalBytes: Long,
    val deviceUsedBytes: Long,
    val deviceAvailableBytes: Long,
    val workspaceTotalBytes: Long,
    val categoryBytes: Map<FileCategory, Long>,
    val categoryCounts: Map<FileCategory, Int>,
    val totalFileCount: Int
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

// Word Document Model (OOXML .docx backed)
enum class BlockAlignment { LEFT, CENTER, RIGHT, JUSTIFY }
enum class WordBlockType { PARAGRAPH, HEADING_1, HEADING_2, HEADING_3, BULLET, NUMBERED, TABLE }

data class WordBlock(
    val id: String,
    val type: WordBlockType = WordBlockType.PARAGRAPH,
    val text: String = "",
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikethrough: Boolean = false,
    val fontSizeSp: Int = 14,
    val colorHex: String = "#111827",
    val highlightHex: String? = null,
    val alignment: BlockAlignment = BlockAlignment.LEFT,
    val tableRows: List<List<String>> = emptyList()
)

data class WordDocumentModel(
    val title: String,
    val blocks: List<WordBlock>,
    val marginDp: Int = 24,
    val lineSpacing: Float = 1.35f,
    val headerText: String = "",
    val footerText: String = "",
    val isLandscape: Boolean = false
)

// Spreadsheet Model (OOXML .xlsx & .csv backed)
enum class CellFormat { GENERAL, NUMBER, CURRENCY, PERCENT, DATE }

data class SheetCell(
    val raw: String = "",
    val bold: Boolean = false,
    val italic: Boolean = false,
    val colorHex: String = "#111827",
    val bgHex: String? = null,
    val format: CellFormat = CellFormat.GENERAL
)

data class WorksheetModel(
    val name: String,
    val rowCount: Int = 25,
    val colCount: Int = 10,
    val cells: Map<String, SheetCell> = emptyMap(),
    val frozenHeaderRow: Boolean = true
)

data class WorkbookModel(
    val title: String,
    val sheets: List<WorksheetModel>,
    val activeSheetIndex: Int = 0
)

// Presentation Model (OOXML .pptx backed)
enum class SlideTheme(val label: String, val bgHex: String, val titleHex: String, val bodyHex: String, val accentHex: String) {
    MIDNIGHT("Midnight Navy", "#0D1B2A", "#FFFFFF", "#CBD5E1", "#3B82F6"),
    EDITORIAL("Editorial White", "#FFFFFF", "#111827", "#475569", "#2563EB"),
    SLATE("Charcoal Slate", "#1E293B", "#F8FAFC", "#CBD5E1", "#38BDF8"),
    SILVER("Warm Silver", "#F1F5F9", "#0F172A", "#334155", "#1D4ED8")
}

data class SlideModel(
    val id: String,
    val title: String,
    val body: String,
    val accentShapeLabel: String = "",
    val theme: SlideTheme = SlideTheme.MIDNIGHT,
    val speakerNotes: String = ""
)

data class PresentationModel(
    val title: String,
    val slides: List<SlideModel>
)

// AI Assistant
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
