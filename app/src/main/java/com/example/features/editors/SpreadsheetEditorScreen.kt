package com.example.features.editors

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.common.FileItem
import com.example.core.common.Formatters
import com.example.core.common.SheetCell
import com.example.core.common.TextPromptDialog
import com.example.core.common.WorkbookModel
import com.example.core.common.WorksheetModel
import com.example.core.storage.FormulaEvaluator
import com.example.core.storage.OfficeEngine
import com.example.data.repository.UniFilesRepository
import com.example.ui.theme.ElectricBlue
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
    var selectedCell by remember { mutableStateOf("A1") }
    var formulaInput by remember { mutableStateOf("") }
    var isDirty by remember { mutableStateOf(false) }
    var showChartDialog by remember { mutableStateOf(false) }
    var showAddSheetDialog by remember { mutableStateOf(false) }

    val activeSheet = workbook.sheets.getOrElse(workbook.activeSheetIndex) { workbook.sheets.first() }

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
            workbook = loaded
            formulaInput = loaded.sheets.firstOrNull()?.cells?.get("A1")?.raw.orEmpty()
        }
    }

    fun applyCellValue(key: String, raw: String) {
        val updatedSheets = workbook.sheets.mapIndexed { idx, sheet ->
            if (idx != workbook.activeSheetIndex) sheet
            else {
                val existing = sheet.cells[key] ?: SheetCell()
                val newMap = sheet.cells.toMutableMap()
                if (raw.isEmpty() && !existing.bold) newMap.remove(key)
                else newMap[key] = existing.copy(raw = raw)
                sheet.copy(cells = newMap)
            }
        }
        workbook = workbook.copy(sheets = updatedSheets)
        isDirty = true
    }

    fun toggleBold(key: String) {
        val updatedSheets = workbook.sheets.mapIndexed { idx, sheet ->
            if (idx != workbook.activeSheetIndex) sheet
            else {
                val existing = sheet.cells[key] ?: SheetCell()
                sheet.copy(cells = sheet.cells + (key to existing.copy(bold = !existing.bold)))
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
                        if (isDirty) "Unsaved • Formula Engine Active" else "${workbook.sheets.size} sheet(s) • ${item.extension.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isDirty) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { showChartDialog = true }) {
                    Icon(Icons.Outlined.BarChart, contentDescription = "Chart preview")
                }
                IconButton(onClick = {
                    val summary = activeSheet.cells.entries.take(80).joinToString("\n") { (k, _) ->
                        "$k = ${FormulaEvaluator.evaluateCellDisplay(activeSheet, k)}"
                    }
                    onAskAi("Spreadsheet (${activeSheet.name}):\n$summary")
                }) {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = "Ask AI", tint = MaterialTheme.colorScheme.primary)
                }
                IconButton(onClick = { Formatters.shareFile(context, item.uriString, item.mimeType) }) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share")
                }
                IconButton(onClick = ::saveWorkbook, modifier = Modifier.testTag("sheet_save_btn")) {
                    Icon(Icons.Outlined.Save, contentDescription = "Save", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)

        // Formula Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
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
                    applyCellValue(selectedCell, it)
                },
                placeholder = { Text("Enter value or =SUM(A1:A5)") },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f).testTag("formula_bar_input")
            )
            IconButton(onClick = { toggleBold(selectedCell) }) {
                Icon(
                    Icons.Outlined.FormatBold,
                    contentDescription = "Bold cell",
                    tint = if (activeSheet.cells[selectedCell]?.bold == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Quick Formulas Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("=SUM(A1:A5)", "=AVERAGE(A1:A5)", "=COUNT(A1:A5)", "=MAX(A1:A5)", "=MIN(A1:A5)", "=TODAY()").forEach { fn ->
                FilterChip(
                    selected = false,
                    onClick = {
                        formulaInput = fn
                        applyCellValue(selectedCell, fn)
                    },
                    label = { Text(fn.removePrefix("=").substringBefore("("), style = MaterialTheme.typography.labelSmall) }
                )
            }
        }

        HorizontalDivider(thickness = 0.75.dp, color = MaterialTheme.colorScheme.outline)

        // Interactive Spreadsheet Grid
        val hScroll = rememberScrollState()
        val vScroll = rememberScrollState()
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .horizontalScroll(hScroll)
                .verticalScroll(vScroll)
        ) {
            Column {
                // Header row (Column letters)
                Row {
                    Box(
                        modifier = Modifier
                            .width(44.dp)
                            .height(30.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(0.5.dp, MaterialTheme.colorScheme.outline)
                    )
                    for (c in 0 until activeSheet.colCount) {
                        Box(
                            modifier = Modifier
                                .width(96.dp)
                                .height(30.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .border(0.5.dp, MaterialTheme.colorScheme.outline),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = Formatters.columnLetter(c),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                // Data rows
                for (r in 0 until activeSheet.rowCount) {
                    Row {
                        Box(
                            modifier = Modifier
                                .width(44.dp)
                                .height(36.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .border(0.5.dp, MaterialTheme.colorScheme.outline),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${r + 1}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        for (c in 0 until activeSheet.colCount) {
                            val key = Formatters.cellKey(r, c)
                            val isSelected = key == selectedCell
                            val cell = activeSheet.cells[key]
                            val display = remember(activeSheet, key) {
                                FormulaEvaluator.evaluateCellDisplay(activeSheet, key)
                            }
                            Box(
                                modifier = Modifier
                                    .width(96.dp)
                                    .height(36.dp)
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                        else MaterialTheme.colorScheme.surface
                                    )
                                    .border(
                                        if (isSelected) 1.5.dp else 0.5.dp,
                                        if (isSelected) ElectricBlue else MaterialTheme.colorScheme.outlineVariant
                                    )
                                    .clickable {
                                        selectedCell = key
                                        formulaInput = activeSheet.cells[key]?.raw.orEmpty()
                                    }
                                    .padding(horizontal = 6.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = display,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = if (cell?.bold == true) FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 12.sp
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom Multi-Sheet Tabs Bar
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
                val active = idx == workbook.activeSheetIndex
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.clickable {
                        workbook = workbook.copy(activeSheetIndex = idx)
                        formulaInput = sheet.cells[selectedCell]?.raw.orEmpty()
                    }
                ) {
                    Text(
                        text = sheet.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
            IconButton(onClick = { showAddSheetDialog = true }) {
                Icon(Icons.Outlined.Add, contentDescription = "Add sheet", modifier = Modifier.size(18.dp))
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
                workbook = workbook.copy(sheets = newList, activeSheetIndex = newList.lastIndex)
                isDirty = true
            }
        )
    }

    if (showChartDialog) {
        val values = remember(activeSheet) {
            buildList {
                for (r in 0 until activeSheet.rowCount) {
                    for (c in 0 until activeSheet.colCount) {
                        val v = FormulaEvaluator.evaluateNumeric(activeSheet, Formatters.cellKey(r, c))
                        if (v != null && v > 0.0) add(Formatters.cellKey(r, c) to v.toFloat())
                    }
                }
            }.take(8)
        }
        AlertDialog(
            onDismissRequest = { showChartDialog = false },
            title = { Text("Sheet Data Chart") },
            text = {
                if (values.isEmpty()) {
                    Text("Enter numeric values in cells to render a live bar chart.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    val maxVal = values.maxOf { it.second }.coerceAtLeast(1f)
                    Column {
                        Canvas(modifier = Modifier.fillMaxWidth().height(160.dp)) {
                            val barGap = 12f
                            val barW = ((size.width - barGap * (values.size + 1)) / values.size).coerceAtLeast(8f)
                            values.forEachIndexed { i, (_, v) ->
                                val barH = (v / maxVal) * (size.height - 20f)
                                drawRect(
                                    color = ElectricBlue,
                                    topLeft = Offset(barGap + i * (barW + barGap), size.height - barH),
                                    size = Size(barW, barH)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            values.forEach { (k, _) ->
                                Text(k, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            },
            confirmButton = { Button(onClick = { showChartDialog = false }) { Text("Close") } }
        )
    }
}
