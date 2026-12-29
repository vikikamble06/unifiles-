package com.example.features.editors

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.FormatAlignLeft
import androidx.compose.material.icons.automirrored.outlined.FormatAlignRight
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.BorderAll
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.FormatAlignCenter
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatColorFill
import androidx.compose.material.icons.outlined.FormatColorText
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.WrapText
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.common.CellFormat
import com.example.core.common.CellHAlign
import com.example.core.common.FileItem
import com.example.core.common.Formatters
import com.example.core.common.SheetCell
import com.example.core.common.SheetChartData
import com.example.core.common.TextPromptDialog
import com.example.core.common.WorkbookModel
import com.example.core.common.WorksheetModel
import com.example.core.storage.FormulaEvaluator
import com.example.core.storage.OfficeEngine
import com.example.core.storage.OoxmlXlsxEngine
import com.example.data.repository.UniFilesRepository
import com.example.ui.theme.SoftPurple
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SpreadsheetEditorScreen(
    item: FileItem,
    repository: UniFilesRepository,
    onBack: () -> Unit,
    onAskAi: (String) -> Unit,
    onToast: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var workbook by remember(item.uriString) {
        mutableStateOf(
            WorkbookModel(
                title = item.name.substringBeforeLast('.'),
                sheets = listOf(WorksheetModel(name = "Sheet1"))
            )
        )
    }
    val undoStack = remember { mutableStateListOf<WorkbookModel>() }
    val redoStack = remember { mutableStateListOf<WorkbookModel>() }
    var selectedCell by remember { mutableStateOf("A1") }
    var formulaInput by remember { mutableStateOf("") }
    var isDirty by remember { mutableStateOf(false) }
    var zoom by remember { mutableFloatStateOf(1.0f) }
    var showChartDialog by remember { mutableStateOf(false) }
    var showAddSheetDialog by remember { mutableStateOf(false) }
    var showRenameSheetDialog by remember { mutableStateOf(false) }
    var showFindDialog by remember { mutableStateOf(false) }
    var showFillDialog by remember { mutableStateOf(false) }
    var showTextColorDialog by remember { mutableStateOf(false) }
    var showOverflow by remember { mutableStateOf(false) }
    var showSheetMenuIdx by remember { mutableStateOf<Int?>(null) }

    val activeSheet = workbook.sheets.getOrElse(workbook.activeSheetIndex) { workbook.sheets.first() }
    val hiddenSheetsCount = workbook.sheets.count { it.isHidden }

    fun mutateWorkbook(newWb: WorkbookModel) {
        if (undoStack.size > 25) undoStack.removeAt(0)
        undoStack.add(workbook)
        redoStack.clear()
        workbook = newWb
        isDirty = true
    }

    LaunchedEffect(item.uriString) {
        val loaded = withContext(Dispatchers.IO) {
            val bytes = repository.workspace.readBytes(item.uriString).getOrNull() ?: return@withContext null
            if (item.extension.equals("csv", true)) {
                OfficeEngine.loadCsv(String(bytes, Charsets.UTF_8), item.name.substringBeforeLast('.'))
            } else {
                OfficeEngine.loadXlsx(bytes, item.name.substringBeforeLast('.')).getOrNull()
            }
        }
        if (loaded != null) {
            val firstVisible = loaded.sheets.indexOfFirst { !it.isHidden }.coerceAtLeast(0)
            workbook = loaded.copy(activeSheetIndex = firstVisible)
            formulaInput = loaded.sheets.getOrNull(firstVisible)?.cells?.get("A1")?.raw.orEmpty()
        }
    }

    fun updateCell(key: String, transform: (SheetCell) -> SheetCell) {
        val updatedSheets = workbook.sheets.mapIndexed { idx, sheet ->
            if (idx != workbook.activeSheetIndex) sheet
            else {
                val existing = sheet.cells[key] ?: SheetCell()
                val updated = transform(existing)
                val newMap = sheet.cells.toMutableMap()
                if (updated.raw.isEmpty() && !updated.bold && updated.bgHex == null) newMap.remove(key)
                else newMap[key] = updated
                sheet.copy(cells = newMap)
            }
        }
        mutateWorkbook(workbook.copy(sheets = updatedSheets))
    }

    fun applyCellRaw(key: String, raw: String) {
        val updatedSheets = workbook.sheets.mapIndexed { idx, sheet ->
            if (idx != workbook.activeSheetIndex) sheet
            else {
                val existing = sheet.cells[key] ?: SheetCell()
                val newMap = sheet.cells.toMutableMap()
                if (raw.isEmpty() && !existing.bold && existing.bgHex == null) newMap.remove(key)
                else newMap[key] = existing.copy(raw = raw, cachedValue = null)
                sheet.copy(cells = newMap)
            }
        }
        workbook = workbook.copy(sheets = updatedSheets)
        isDirty = true
    }

    fun saveWorkbook() {
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                val local = repository.workspace.resolveLocalFile(item.uriString)
                    ?: repository.workspace.createUniqueFile("Spreadsheets", "${workbook.title}.xlsx")
                if (local.extension.equals("csv", true)) {
                    OfficeEngine.exportWorkbookToCsv(activeSheet, local)
                } else {
                    OfficeEngine.saveXlsx(workbook, local)
                }
            }
            res.onSuccess {
                isDirty = false
                repository.logActivity(item.uriString, it.name, "Edited")
                onToast("Saved ${it.name}")
            }.onFailure {
                onToast(it.message ?: "Save failed.")
            }
        }
    }

    val activeCell = activeSheet.cells[selectedCell] ?: SheetCell()

    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Header
        Surface(color = MaterialTheme.colorScheme.surface) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${workbook.sheets.size} sheet${if (workbook.sheets.size == 1) "" else "s"}${if (hiddenSheetsCount > 0) " ($hiddenSheetsCount hidden)" else ""} • ${if (isDirty) "Unsaved" else item.extension.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isDirty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(enabled = undoStack.isNotEmpty(), onClick = {
                    if (undoStack.isNotEmpty()) { redoStack.add(workbook); workbook = undoStack.removeAt(undoStack.lastIndex) }
                }) { Icon(Icons.AutoMirrored.Outlined.Undo, "Undo") }
                IconButton(enabled = redoStack.isNotEmpty(), onClick = {
                    if (redoStack.isNotEmpty()) { undoStack.add(workbook); workbook = redoStack.removeAt(redoStack.lastIndex) }
                }) { Icon(Icons.AutoMirrored.Outlined.Redo, "Redo") }
                IconButton(onClick = { showChartDialog = true }) {
                    Icon(Icons.Outlined.BarChart, contentDescription = "Charts")
                }
                IconButton(onClick = ::saveWorkbook, modifier = Modifier.testTag("sheet_save_btn")) {
                    Icon(Icons.Outlined.Save, contentDescription = "Save", tint = MaterialTheme.colorScheme.primary)
                }
                Box {
                    IconButton(onClick = { showOverflow = true }) {
                        Icon(Icons.Outlined.MoreVert, "More")
                    }
                    DropdownMenu(expanded = showOverflow, onDismissRequest = { showOverflow = false }) {
                        DropdownMenuItem(
                            text = { Text("Find & Replace") },
                            leadingIcon = { Icon(Icons.Outlined.FindReplace, null) },
                            onClick = { showOverflow = false; showFindDialog = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Ask AI Assistant") },
                            leadingIcon = { Icon(Icons.Outlined.AutoAwesome, null) },
                            onClick = {
                                showOverflow = false
                                val summary = activeSheet.cells.entries.take(80).joinToString("\n") { (k, _) ->
                                    "$k = ${OoxmlXlsxEngine.formatCellDisplay(activeSheet, k)}"
                                }
                                onAskAi("Spreadsheet (${activeSheet.name}):\n$summary")
                            }
                        )
                        if (hiddenSheetsCount > 0) {
                            DropdownMenuItem(
                                text = { Text("Unhide All Sheets ($hiddenSheetsCount)") },
                                onClick = {
                                    showOverflow = false
                                    mutateWorkbook(workbook.copy(sheets = workbook.sheets.map { it.copy(isHidden = false) }))
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Share") },
                            leadingIcon = { Icon(Icons.Outlined.Share, null) },
                            onClick = { showOverflow = false; Formatters.shareFile(context, item.uriString, item.mimeType) }
                        )
                    }
                }
            }
        }

        // Macro limitation banner for .xlsm
        if (workbook.hasMacros) {
            Surface(color = Color(0xFF33291A), modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Info, null, tint = Color(0xFFFBBF24), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("XLSM macros are preserved on save but cannot be executed on Android.", color = Color(0xFFFDE68A), fontSize = 11.sp)
                }
            }
        }

        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)

        // Formula Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.padding(end = 8.dp)
            ) {
                Text(
                    text = selectedCell,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
            OutlinedTextField(
                value = formulaInput,
                onValueChange = {
                    formulaInput = it
                    applyCellRaw(selectedCell, it)
                },
                placeholder = { Text("Value or =SUM(A1:A5)") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f).testTag("formula_bar_input")
            )
        }

        // Formatting & Formula Toolbar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(onClick = { updateCell(selectedCell) { it.copy(bold = !it.bold) } }) {
                Icon(Icons.Outlined.FormatBold, "Bold", tint = if (activeCell.bold) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            IconButton(onClick = { updateCell(selectedCell) { it.copy(italic = !it.italic) } }) {
                Icon(Icons.Outlined.FormatItalic, "Italic", tint = if (activeCell.italic) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            IconButton(onClick = { updateCell(selectedCell) { it.copy(underline = !it.underline) } }) {
                Icon(Icons.Outlined.FormatUnderlined, "Underline", tint = if (activeCell.underline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            IconButton(onClick = { showTextColorDialog = true }) {
                Icon(Icons.Outlined.FormatColorText, "Text color")
            }
            IconButton(onClick = { showFillDialog = true }) {
                Icon(Icons.Outlined.FormatColorFill, "Cell fill")
            }
            IconButton(onClick = {
                updateCell(selectedCell) { c ->
                    val on = !(c.borderTop && c.borderBottom && c.borderLeft && c.borderRight)
                    c.copy(borderTop = on, borderBottom = on, borderLeft = on, borderRight = on)
                }
            }) { Icon(Icons.Outlined.BorderAll, "Borders") }
            IconButton(onClick = { updateCell(selectedCell) { it.copy(hAlign = CellHAlign.LEFT) } }) {
                Icon(Icons.AutoMirrored.Outlined.FormatAlignLeft, "Align left")
            }
            IconButton(onClick = { updateCell(selectedCell) { it.copy(hAlign = CellHAlign.CENTER) } }) {
                Icon(Icons.Outlined.FormatAlignCenter, "Align center")
            }
            IconButton(onClick = { updateCell(selectedCell) { it.copy(hAlign = CellHAlign.RIGHT) } }) {
                Icon(Icons.AutoMirrored.Outlined.FormatAlignRight, "Align right")
            }
            IconButton(onClick = { updateCell(selectedCell) { it.copy(wrapText = !it.wrapText) } }) {
                Icon(Icons.Outlined.WrapText, "Wrap text", tint = if (activeCell.wrapText) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
            listOf(
                CellFormat.CURRENCY to "$",
                CellFormat.PERCENT to "%",
                CellFormat.DECIMAL_2 to ".00",
                CellFormat.GENERAL to "Gen"
            ).forEach { (fmt, lbl) ->
                FilterChip(
                    selected = activeCell.format == fmt,
                    onClick = { updateCell(selectedCell) { it.copy(format = fmt) } },
                    label = { Text(lbl, fontSize = 11.sp) }
                )
            }
            IconButton(onClick = { zoom = (zoom - 0.1f).coerceAtLeast(0.75f) }) {
                Icon(Icons.Outlined.ZoomOut, "Zoom out")
            }
            IconButton(onClick = { zoom = (zoom + 0.1f).coerceAtMost(1.4f) }) {
                Icon(Icons.Outlined.ZoomIn, "Zoom in")
            }
            Spacer(modifier = Modifier.width(6.dp))
            listOf("=SUM(A1:A5)", "=AVERAGE(A1:A5)", "=COUNT(A1:A5)", "=MAX(A1:A5)", "=MIN(A1:A5)", "=IF(A1>0,\"Yes\",\"No\")", "=TODAY()").forEach { fn ->
                FilterChip(
                    selected = false,
                    onClick = { formulaInput = fn; applyCellRaw(selectedCell, fn) },
                    label = { Text(fn.removePrefix("=").substringBefore("("), fontSize = 10.sp) }
                )
            }
        }
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)

        // Authentic Spreadsheet Grid preserving colors, fills, borders, widths, heights, and merged cells
        val visibleCols = remember(activeSheet.colCount, activeSheet.hiddenCols) {
            (0 until activeSheet.colCount).filter { it !in activeSheet.hiddenCols }
        }
        val visibleRows = remember(activeSheet.rowCount, activeSheet.hiddenRows) {
            (0 until activeSheet.rowCount).filter { it !in activeSheet.hiddenRows }
        }

        val hScroll = rememberScrollState()
        val vScroll = rememberScrollState()
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.White)
                .horizontalScroll(hScroll)
                .verticalScroll(vScroll)
        ) {
            Column {
                // Column Headers
                Row {
                    Box(
                        modifier = Modifier
                            .width((42f * zoom).dp)
                            .height((28f * zoom).dp)
                            .background(Color(0xFFE2E8F0))
                            .border(0.5.dp, Color(0xFF94A3B8))
                    )
                    visibleCols.forEach { c ->
                        val cw = ((activeSheet.colWidthsDp[c] ?: 92f) * zoom).dp
                        Box(
                            modifier = Modifier
                                .width(cw)
                                .height((28f * zoom).dp)
                                .background(Color(0xFFE2E8F0))
                                .border(0.5.dp, Color(0xFF94A3B8)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = Formatters.columnLetter(c),
                                fontSize = (11f * zoom).sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF334155)
                            )
                        }
                    }
                }
                // Data Rows
                visibleRows.forEach { r ->
                    val rh = ((activeSheet.rowHeightsDp[r] ?: 32f) * zoom).dp
                    Row {
                        Box(
                            modifier = Modifier
                                .width((42f * zoom).dp)
                                .height(rh)
                                .background(Color(0xFFF1F5F9))
                                .border(0.5.dp, Color(0xFFCBD5E1)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${r + 1}",
                                fontSize = (10f * zoom).sp,
                                color = Color(0xFF475569)
                            )
                        }
                        visibleCols.forEach { c ->
                            // Skip interior cells covered by a merged range
                            val coveringMerge = activeSheet.mergedRanges.firstOrNull {
                                r in it.startRow..it.endRow && c in it.startCol..it.endCol
                            }
                            if (coveringMerge != null && (r != coveringMerge.startRow || c != coveringMerge.startCol)) {
                                return@forEach
                            }
                            val spanW = if (coveringMerge != null) {
                                (coveringMerge.startCol..coveringMerge.endCol).sumOf { cc ->
                                    ((activeSheet.colWidthsDp[cc] ?: 92f) * zoom).toDouble()
                                }.dp
                            } else {
                                ((activeSheet.colWidthsDp[c] ?: 92f) * zoom).dp
                            }
                            val key = Formatters.cellKey(r, c)
                            val isSelected = key == selectedCell
                            val cell = activeSheet.cells[key]
                            val display = remember(activeSheet, key) {
                                OoxmlXlsxEngine.formatCellDisplay(activeSheet, key)
                            }
                            val cellBg = when {
                                isSelected -> Color(0xFFDCE0FF)
                                !cell?.bgHex.isNullOrBlank() -> Formatters.parseColorSafe(cell?.bgHex, Color.White)
                                else -> Color.White
                            }
                            val borderColor = when {
                                isSelected -> SoftPurple
                                cell != null && (cell.borderTop || cell.borderBottom || cell.borderLeft || cell.borderRight) ->
                                    Formatters.parseColorSafe(cell.borderColorHex, Color(0xFF64748B))
                                else -> Color(0xFFE2E8F0)
                            }
                            val align = when (cell?.hAlign) {
                                CellHAlign.CENTER -> TextAlign.Center
                                CellHAlign.RIGHT -> TextAlign.End
                                else -> if (display.replace(",", "").replace("$", "").replace("%", "").toDoubleOrNull() != null) TextAlign.End else TextAlign.Start
                            }
                            Box(
                                modifier = Modifier
                                    .width(spanW)
                                    .height(rh)
                                    .background(cellBg)
                                    .border(if (isSelected) 1.5.dp else 0.5.dp, borderColor)
                                    .clickable {
                                        selectedCell = key
                                        formulaInput = activeSheet.cells[key]?.raw.orEmpty()
                                    }
                                    .padding(horizontal = 5.dp, vertical = 2.dp),
                                contentAlignment = when (align) {
                                    TextAlign.Center -> Alignment.Center
                                    TextAlign.End -> Alignment.CenterEnd
                                    else -> Alignment.CenterStart
                                }
                            ) {
                                Text(
                                    text = display,
                                    color = Formatters.parseColorSafe(cell?.colorHex, Color(0xFF111827)),
                                    fontSize = ((cell?.fontSizeSp ?: 11f) * zoom).coerceIn(8f, 20f).sp,
                                    fontWeight = if (cell?.bold == true) FontWeight.Bold else FontWeight.Normal,
                                    fontStyle = if (cell?.italic == true) FontStyle.Italic else FontStyle.Normal,
                                    textDecoration = if (cell?.underline == true) TextDecoration.Underline else TextDecoration.None,
                                    textAlign = align,
                                    maxLines = if (cell?.wrapText == true) 3 else 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Multi-Sheet Tabs Bar (ALL worksheets accessible + sheet management!)
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            workbook.sheets.forEachIndexed { idx, sheet ->
                if (sheet.isHidden) return@forEachIndexed
                val active = idx == workbook.activeSheetIndex
                val tabDot = sheet.tabColorHex?.let { Formatters.parseColorSafe(it, SoftPurple) }
                Box {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (active) SoftPurple else MaterialTheme.colorScheme.surfaceVariant,
                        border = if (tabDot != null && !active) BorderStroke(1.dp, tabDot) else null,
                        modifier = Modifier.clickable {
                            if (active) showSheetMenuIdx = idx
                            else {
                                workbook = workbook.copy(activeSheetIndex = idx)
                                formulaInput = sheet.cells[selectedCell]?.raw.orEmpty()
                            }
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (tabDot != null) {
                                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(if (active) Color.White else tabDot))
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = sheet.name,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Medium),
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    DropdownMenu(expanded = showSheetMenuIdx == idx, onDismissRequest = { showSheetMenuIdx = null }) {
                        DropdownMenuItem(text = { Text("Rename Sheet") }, onClick = { showSheetMenuIdx = null; showRenameSheetDialog = true })
                        DropdownMenuItem(text = { Text("Duplicate Sheet") }, onClick = {
                            showSheetMenuIdx = null
                            val copy = sheet.copy(name = "${sheet.name} Copy".take(31))
                            val newList = workbook.sheets.toMutableList()
                            newList.add(idx + 1, copy)
                            mutateWorkbook(workbook.copy(sheets = newList, activeSheetIndex = idx + 1))
                        })
                        if (idx > 0) {
                            DropdownMenuItem(text = { Text("Move Left") }, onClick = {
                                showSheetMenuIdx = null
                                val list = workbook.sheets.toMutableList()
                                val m = list.removeAt(idx)
                                list.add(idx - 1, m)
                                mutateWorkbook(workbook.copy(sheets = list, activeSheetIndex = idx - 1))
                            })
                        }
                        if (idx < workbook.sheets.lastIndex) {
                            DropdownMenuItem(text = { Text("Move Right") }, onClick = {
                                showSheetMenuIdx = null
                                val list = workbook.sheets.toMutableList()
                                val m = list.removeAt(idx)
                                list.add(idx + 1, m)
                                mutateWorkbook(workbook.copy(sheets = list, activeSheetIndex = idx + 1))
                            })
                        }
                        if (workbook.sheets.count { !it.isHidden } > 1) {
                            DropdownMenuItem(text = { Text("Hide Sheet") }, onClick = {
                                showSheetMenuIdx = null
                                val list = workbook.sheets.mapIndexed { i, s -> if (i == idx) s.copy(isHidden = true) else s }
                                val nextVis = list.indexOfFirst { !it.isHidden }.coerceAtLeast(0)
                                mutateWorkbook(workbook.copy(sheets = list, activeSheetIndex = nextVis))
                            })
                            DropdownMenuItem(text = { Text("Delete Sheet") }, onClick = {
                                showSheetMenuIdx = null
                                val list = workbook.sheets.filterIndexed { i, _ -> i != idx }
                                mutateWorkbook(workbook.copy(sheets = list, activeSheetIndex = (idx - 1).coerceAtLeast(0)))
                            })
                        }
                    }
                }
            }
            IconButton(onClick = { showAddSheetDialog = true }) {
                Icon(Icons.Outlined.Add, contentDescription = "Add sheet", modifier = Modifier.size(20.dp))
            }
        }
    }

    if (showAddSheetDialog) {
        TextPromptDialog(
            title = "Add Worksheet",
            label = "Sheet name",
            initialValue = "Sheet${workbook.sheets.size + 1}",
            confirmLabel = "Add",
            onDismiss = { showAddSheetDialog = false },
            onConfirm = { name ->
                showAddSheetDialog = false
                val newList = workbook.sheets + WorksheetModel(name = name)
                mutateWorkbook(workbook.copy(sheets = newList, activeSheetIndex = newList.lastIndex))
            }
        )
    }

    if (showRenameSheetDialog) {
        TextPromptDialog(
            title = "Rename Worksheet",
            label = "New sheet name",
            initialValue = activeSheet.name,
            confirmLabel = "Rename",
            onDismiss = { showRenameSheetDialog = false },
            onConfirm = { newName ->
                showRenameSheetDialog = false
                val newList = workbook.sheets.mapIndexed { i, s -> if (i == workbook.activeSheetIndex) s.copy(name = newName.take(31)) else s }
                mutateWorkbook(workbook.copy(sheets = newList))
            }
        )
    }

    if (showFillDialog || showTextColorDialog) {
        val isFill = showFillDialog
        val colors = if (isFill) listOf("#FFFFFF", "#FEF08A", "#DBEAFE", "#DCFCE7", "#FEE2E2", "#F3E8FF", "#E2E8F0", "#1E293B")
        else listOf("#111827", "#FFFFFF", "#1D4ED8", "#15803D", "#DC2626", "#7C3AED", "#D97706", "#475569")
        AlertDialog(
            onDismissRequest = { showFillDialog = false; showTextColorDialog = false },
            title = { Text(if (isFill) "Cell Fill Color" else "Text Color") },
            text = {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    colors.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Formatters.parseColorSafe(hex))
                                .border(1.dp, Color.Gray, CircleShape)
                                .clickable {
                                    if (isFill) updateCell(selectedCell) { it.copy(bgHex = if (hex == "#FFFFFF") null else hex) }
                                    else updateCell(selectedCell) { it.copy(colorHex = hex) }
                                    showFillDialog = false; showTextColorDialog = false
                                }
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showFillDialog = false; showTextColorDialog = false }) { Text("Cancel") } }
        )
    }

    if (showFindDialog) {
        var findTxt by remember { mutableStateOf("") }
        var replaceTxt by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showFindDialog = false },
            title = { Text("Find & Replace in ${activeSheet.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = findTxt, onValueChange = { findTxt = it }, label = { Text("Find") }, singleLine = true)
                    OutlinedTextField(value = replaceTxt, onValueChange = { replaceTxt = it }, label = { Text("Replace with") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(enabled = findTxt.isNotEmpty(), onClick = {
                    var count = 0
                    val updatedCells = activeSheet.cells.mapValues { (_, c) ->
                        if (c.raw.contains(findTxt, true)) { count++; c.copy(raw = c.raw.replace(findTxt, replaceTxt, true)) }
                        else c
                    }
                    if (count > 0) {
                        val updatedSheets = workbook.sheets.mapIndexed { i, s -> if (i == workbook.activeSheetIndex) s.copy(cells = updatedCells) else s }
                        mutateWorkbook(workbook.copy(sheets = updatedSheets))
                    }
                    onToast("Replaced $count cell(s)")
                    showFindDialog = false
                }) { Text("Replace All") }
            },
            dismissButton = { TextButton(onClick = { showFindDialog = false }) { Text("Close") } }
        )
    }

    if (showChartDialog) {
        val chartToRender = activeSheet.charts.firstOrNull() ?: remember(activeSheet) {
            val pts = buildList {
                for (r in 0 until activeSheet.rowCount) {
                    for (c in 0 until activeSheet.colCount) {
                        val k = Formatters.cellKey(r, c)
                        val v = FormulaEvaluator.evaluateNumeric(activeSheet, k)
                        if (v != null && v > 0.0) add(k to v)
                    }
                }
            }.take(8)
            if (pts.isEmpty()) null
            else SheetChartData(
                title = "${activeSheet.name} Overview",
                type = "bar",
                labels = pts.map { it.first },
                series = listOf("Values" to pts.map { it.second })
            )
        }
        AlertDialog(
            onDismissRequest = { showChartDialog = false },
            title = { Text(chartToRender?.title?.ifBlank { "Worksheet Chart" } ?: "Worksheet Chart") },
            text = {
                if (chartToRender == null) {
                    Text("No embedded charts or numeric values found on this worksheet yet.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    Box(modifier = Modifier.fillMaxWidth().height(210.dp)) {
                        SlideChartElement(chart = chartToRender)
                    }
                }
            },
            confirmButton = { Button(onClick = { showChartDialog = false }) { Text("Close") } }
        )
    }
}
