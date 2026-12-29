package com.example.core.storage

import com.example.core.common.Formatters
import com.example.core.common.WorksheetModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * Recursive-descent spreadsheet formula engine supporting arithmetic, cell references,
 * ranges, absolute references ($A$1), and standard Excel functions:
 * SUM, AVERAGE, COUNT, COUNTA, MAX, MIN, IF, IFS, SUMIF, COUNTIF, VLOOKUP, HLOOKUP,
 * XLOOKUP, INDEX, MATCH, CONCAT, LEFT, RIGHT, MID, LEN, TODAY, NOW, ABS, ROUND, UPPER, LOWER, TRIM.
 */
object FormulaEvaluator {

    fun evaluateCellDisplay(sheet: WorksheetModel, cellKey: String, visited: MutableSet<String> = mutableSetOf()): String {
        val cell = sheet.cells[cellKey] ?: return ""
        val raw = cell.raw.trim()
        if (!raw.startsWith("=")) return raw
        if (!visited.add(cellKey)) return "#CYCLE!"
        return try {
            val result = evaluateExpression(raw.substring(1).trim(), sheet, visited)
            formatValue(result)
        } catch (_: Exception) {
            cell.cachedValue ?: "#ERR"
        } finally {
            visited.remove(cellKey)
        }
    }

    fun evaluateNumeric(sheet: WorksheetModel, cellKey: String, visited: MutableSet<String> = mutableSetOf()): Double? {
        val display = evaluateCellDisplay(sheet, cellKey, visited)
        return display.replace(",", "").replace("$", "").replace("€", "").replace("₹", "").replace("%", "").trim().toDoubleOrNull()
    }

    private fun evaluateExpression(expr: String, sheet: WorksheetModel, visited: MutableSet<String>): Any {
        val parser = Parser(expr, sheet, visited)
        return parser.parseComparison()
    }

    private fun toNumber(value: Any?): Double = when (value) {
        is Double -> value
        is Int -> value.toDouble()
        is Boolean -> if (value) 1.0 else 0.0
        is String -> value.replace(",", "").replace("$", "").replace("€", "").replace("₹", "").trim().toDoubleOrNull() ?: 0.0
        else -> 0.0
    }

    private fun toBoolean(value: Any?): Boolean = when (value) {
        is Boolean -> value
        is Double -> abs(value) > 1e-12
        is String -> value.equals("TRUE", ignoreCase = true) || (value.toDoubleOrNull() ?: 0.0) != 0.0
        else -> false
    }

    private fun formatValue(value: Any): String = when (value) {
        is Double -> {
            if (value.isNaN() || value.isInfinite()) "#DIV/0!"
            else if (value == value.toLong().toDouble() && abs(value) < 1e12) value.toLong().toString()
            else String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
        }
        is Boolean -> if (value) "TRUE" else "FALSE"
        else -> value.toString()
    }

    private fun parseCellRef(ref: String): Pair<Int, Int>? {
        val match = Regex("^\\$?([A-Za-z]+)\\$?([0-9]+)$").matchEntire(ref.trim()) ?: return null
        val colStr = match.groupValues[1].uppercase(Locale.US)
        val rowNum = match.groupValues[2].toIntOrNull() ?: return null
        var col = 0
        for (ch in colStr) {
            col = col * 26 + (ch - 'A' + 1)
        }
        return (rowNum - 1) to (col - 1)
    }

    private fun expandRange(rangeExpr: String, sheet: WorksheetModel): List<String> {
        val parts = rangeExpr.split(":")
        if (parts.size != 2) return listOf(rangeExpr.trim().uppercase(Locale.US).replace("$", ""))
        val start = parseCellRef(parts[0]) ?: return emptyList()
        val end = parseCellRef(parts[1]) ?: return emptyList()
        val rMin = minOf(start.first, end.first).coerceAtLeast(0)
        val rMax = maxOf(start.first, end.first).coerceAtMost(sheet.rowCount + 500)
        val cMin = minOf(start.second, end.second).coerceAtLeast(0)
        val cMax = maxOf(start.second, end.second).coerceAtMost(sheet.colCount + 50)
        return buildList {
            for (r in rMin..rMax) {
                for (c in cMin..cMax) {
                    add(Formatters.cellKey(r, c))
                }
            }
        }
    }

    private class Parser(
        private val input: String,
        private val sheet: WorksheetModel,
        private val visited: MutableSet<String>
    ) {
        private var pos = 0

        private fun skipWs() {
            while (pos < input.length && input[pos].isWhitespace()) pos++
        }

        private fun peek(): Char? {
            skipWs()
            return if (pos < input.length) input[pos] else null
        }

        private fun match(ch: Char): Boolean {
            skipWs()
            return if (pos < input.length && input[pos] == ch) {
                pos++
                true
            } else false
        }

        fun parseComparison(): Any {
            var left = parseAddSub()
            while (true) {
                skipWs()
                val op = when {
                    input.startsWith(">=", pos) -> { pos += 2; ">=" }
                    input.startsWith("<=", pos) -> { pos += 2; "<=" }
                    input.startsWith("<>", pos) -> { pos += 2; "<>" }
                    input.startsWith("=", pos) -> { pos += 1; "=" }
                    input.startsWith(">", pos) -> { pos += 1; ">" }
                    input.startsWith("<", pos) -> { pos += 1; "<" }
                    else -> break
                }
                val right = parseAddSub()
                val ln = left.toString().toDoubleOrNull()
                val rn = right.toString().toDoubleOrNull()
                left = when (op) {
                    "=" -> if (ln != null && rn != null) abs(ln - rn) < 1e-9 else left.toString().equals(right.toString(), ignoreCase = true)
                    "<>" -> if (ln != null && rn != null) abs(ln - rn) >= 1e-9 else !left.toString().equals(right.toString(), ignoreCase = true)
                    ">" -> toNumber(left) > toNumber(right)
                    "<" -> toNumber(left) < toNumber(right)
                    ">=" -> toNumber(left) >= toNumber(right)
                    "<=" -> toNumber(left) <= toNumber(right)
                    else -> false
                }
            }
            return left
        }

        private fun parseAddSub(): Any {
            var left = parseMulDiv()
            while (true) {
                val ch = peek()
                if (ch == '+') {
                    pos++
                    left = toNumber(left) + toNumber(parseMulDiv())
                } else if (ch == '-') {
                    pos++
                    left = toNumber(left) - toNumber(parseMulDiv())
                } else if (ch == '&') {
                    pos++
                    left = formatValue(left) + formatValue(parseMulDiv())
                } else break
            }
            return left
        }

        private fun parseMulDiv(): Any {
            var left = parseUnary()
            while (true) {
                val ch = peek()
                if (ch == '*') {
                    pos++
                    left = toNumber(left) * toNumber(parseUnary())
                } else if (ch == '/') {
                    pos++
                    val r = toNumber(parseUnary())
                    left = if (abs(r) < 1e-12) Double.NaN else toNumber(left) / r
                } else break
            }
            return left
        }

        private fun parseUnary(): Any {
            val ch = peek()
            if (ch == '-') {
                pos++
                return -toNumber(parseUnary())
            }
            if (ch == '+') {
                pos++
                return toNumber(parseUnary())
            }
            return parsePrimary()
        }

        private fun parsePrimary(): Any {
            skipWs()
            if (match('(')) {
                val v = parseComparison()
                match(')')
                return v
            }
            val ch = peek() ?: return 0.0
            if (ch == '"') {
                pos++
                val sb = StringBuilder()
                while (pos < input.length && input[pos] != '"') {
                    sb.append(input[pos++])
                }
                if (pos < input.length) pos++
                return sb.toString()
            }
            if (ch.isDigit() || ch == '.') {
                val start = pos
                while (pos < input.length && (input[pos].isDigit() || input[pos] == '.')) pos++
                return input.substring(start, pos).toDoubleOrNull() ?: 0.0
            }
            val start = pos
            while (pos < input.length && (input[pos].isLetterOrDigit() || input[pos] == '_' || input[pos] == '$' || input[pos] == ':')) {
                pos++
            }
            val token = input.substring(start, pos)
            if (token.isBlank()) return 0.0

            skipWs()
            if (peek() == '(') {
                pos++
                val rawArgs = parseRawArgs()
                match(')')
                return evalFunction(token.uppercase(Locale.US), rawArgs)
            }
            if (token.equals("TRUE", ignoreCase = true)) return true
            if (token.equals("FALSE", ignoreCase = true)) return false
            val ref = parseCellRef(token)
            if (ref != null) {
                val key = Formatters.cellKey(ref.first, ref.second)
                val rawVal = evaluateCellDisplay(sheet, key, visited)
                return rawVal.toDoubleOrNull() ?: rawVal
            }
            return token
        }

        private fun parseRawArgs(): List<String> {
            val args = mutableListOf<String>()
            var depth = 0
            var inQuote = false
            val current = StringBuilder()
            while (pos < input.length) {
                val c = input[pos]
                if (c == '"') inQuote = !inQuote
                if (!inQuote) {
                    if (c == '(') depth++
                    else if (c == ')') {
                        if (depth == 0) break
                        depth--
                    } else if (c == ',' && depth == 0) {
                        args += current.toString().trim()
                        current.clear()
                        pos++
                        continue
                    }
                }
                current.append(c)
                pos++
            }
            if (current.isNotBlank()) args += current.toString().trim()
            return args
        }

        private fun resolveValues(rawArgs: List<String>, numericOnly: Boolean): List<Any> {
            val values = mutableListOf<Any>()
            rawArgs.forEach { arg ->
                if (':' in arg && !arg.startsWith("\"")) {
                    expandRange(arg, sheet).forEach { key ->
                        val str = evaluateCellDisplay(sheet, key, visited)
                        if (str.isNotBlank()) {
                            val num = str.replace(",", "").replace("$", "").replace("%", "").toDoubleOrNull()
                            if (numericOnly) {
                                if (num != null) values += num
                            } else {
                                values += (num ?: str)
                            }
                        }
                    }
                } else {
                    val evaluated = evaluateExpression(arg, sheet, visited)
                    if (numericOnly) {
                        val n = evaluated.toString().replace(",", "").replace("$", "").replace("%", "").toDoubleOrNull()
                        if (n != null) values += n
                    } else if (evaluated.toString().isNotBlank()) {
                        values += evaluated
                    }
                }
            }
            return values
        }

        private fun matchesCriteria(cellVal: String, criteria: String): Boolean {
            val c = criteria.trim()
            val numVal = cellVal.replace(",", "").replace("$", "").toDoubleOrNull()
            return when {
                c.startsWith(">=") -> (numVal ?: return false) >= (c.drop(2).toDoubleOrNull() ?: return false)
                c.startsWith("<=") -> (numVal ?: return false) <= (c.drop(2).toDoubleOrNull() ?: return false)
                c.startsWith("<>") -> !cellVal.equals(c.drop(2), ignoreCase = true)
                c.startsWith(">") -> (numVal ?: return false) > (c.drop(1).toDoubleOrNull() ?: return false)
                c.startsWith("<") -> (numVal ?: return false) < (c.drop(1).toDoubleOrNull() ?: return false)
                else -> {
                    val cn = c.toDoubleOrNull()
                    if (numVal != null && cn != null) abs(numVal - cn) < 1e-9 else cellVal.equals(c, ignoreCase = true)
                }
            }
        }

        private fun evalFunction(name: String, args: List<String>): Any = when (name) {
            "SUM" -> resolveValues(args, numericOnly = true).sumOf { toNumber(it) }
            "AVERAGE" -> {
                val nums = resolveValues(args, numericOnly = true).map { toNumber(it) }
                if (nums.isEmpty()) 0.0 else nums.average()
            }
            "COUNT" -> resolveValues(args, numericOnly = true).size.toDouble()
            "COUNTA" -> resolveValues(args, numericOnly = false).size.toDouble()
            "MAX" -> resolveValues(args, numericOnly = true).maxOfOrNull { toNumber(it) } ?: 0.0
            "MIN" -> resolveValues(args, numericOnly = true).minOfOrNull { toNumber(it) } ?: 0.0
            "ABS" -> abs(toNumber(args.firstOrNull()?.let { evaluateExpression(it, sheet, visited) } ?: 0.0))
            "ROUND" -> {
                val v = toNumber(args.getOrNull(0)?.let { evaluateExpression(it, sheet, visited) } ?: 0.0)
                val digits = toNumber(args.getOrNull(1)?.let { evaluateExpression(it, sheet, visited) } ?: 0.0).toInt()
                val factor = Math.pow(10.0, digits.toDouble())
                kotlin.math.round(v * factor) / factor
            }
            "IF" -> {
                val cond = toBoolean(args.getOrNull(0)?.let { evaluateExpression(it, sheet, visited) } ?: false)
                val chosen = if (cond) args.getOrNull(1) else args.getOrNull(2)
                chosen?.let { evaluateExpression(it, sheet, visited) } ?: ""
            }
            "IFS" -> {
                var result: Any = "#N/A"
                var i = 0
                while (i + 1 < args.size) {
                    val cond = toBoolean(evaluateExpression(args[i], sheet, visited))
                    if (cond) {
                        result = evaluateExpression(args[i + 1], sheet, visited)
                        break
                    }
                    i += 2
                }
                result
            }
            "COUNTIF" -> {
                val keys = args.getOrNull(0)?.let { expandRange(it, sheet) }.orEmpty()
                val criteria = args.getOrNull(1)?.let { formatValue(evaluateExpression(it, sheet, visited)) }.orEmpty()
                keys.count { matchesCriteria(evaluateCellDisplay(sheet, it, visited), criteria) }.toDouble()
            }
            "SUMIF" -> {
                val keys = args.getOrNull(0)?.let { expandRange(it, sheet) }.orEmpty()
                val criteria = args.getOrNull(1)?.let { formatValue(evaluateExpression(it, sheet, visited)) }.orEmpty()
                val sumKeys = args.getOrNull(2)?.let { expandRange(it, sheet) } ?: keys
                var total = 0.0
                keys.forEachIndexed { idx, key ->
                    if (matchesCriteria(evaluateCellDisplay(sheet, key, visited), criteria)) {
                        val target = sumKeys.getOrNull(idx) ?: return@forEachIndexed
                        total += toNumber(evaluateCellDisplay(sheet, target, visited))
                    }
                }
                total
            }
            "VLOOKUP" -> {
                val target = args.getOrNull(0)?.let { formatValue(evaluateExpression(it, sheet, visited)) }.orEmpty()
                val tableRef = args.getOrNull(1).orEmpty().split(":")
                val colIndex = toNumber(args.getOrNull(2)?.let { evaluateExpression(it, sheet, visited) } ?: 1.0).toInt() - 1
                if (tableRef.size == 2) {
                    val start = parseCellRef(tableRef[0])
                    val end = parseCellRef(tableRef[1])
                    if (start != null && end != null) {
                        var found: Any = "#N/A"
                        for (r in start.first..end.first) {
                            val k = evaluateCellDisplay(sheet, Formatters.cellKey(r, start.second), visited)
                            if (k.equals(target, ignoreCase = true)) {
                                found = evaluateCellDisplay(sheet, Formatters.cellKey(r, start.second + colIndex), visited)
                                break
                            }
                        }
                        found
                    } else "#N/A"
                } else "#N/A"
            }
            "HLOOKUP" -> {
                val target = args.getOrNull(0)?.let { formatValue(evaluateExpression(it, sheet, visited)) }.orEmpty()
                val tableRef = args.getOrNull(1).orEmpty().split(":")
                val rowIndex = toNumber(args.getOrNull(2)?.let { evaluateExpression(it, sheet, visited) } ?: 1.0).toInt() - 1
                if (tableRef.size == 2) {
                    val start = parseCellRef(tableRef[0])
                    val end = parseCellRef(tableRef[1])
                    if (start != null && end != null) {
                        var found: Any = "#N/A"
                        for (c in start.second..end.second) {
                            val k = evaluateCellDisplay(sheet, Formatters.cellKey(start.first, c), visited)
                            if (k.equals(target, ignoreCase = true)) {
                                found = evaluateCellDisplay(sheet, Formatters.cellKey(start.first + rowIndex, c), visited)
                                break
                            }
                        }
                        found
                    } else "#N/A"
                } else "#N/A"
            }
            "XLOOKUP" -> {
                val target = args.getOrNull(0)?.let { formatValue(evaluateExpression(it, sheet, visited)) }.orEmpty()
                val lookupKeys = args.getOrNull(1)?.let { expandRange(it, sheet) }.orEmpty()
                val returnKeys = args.getOrNull(2)?.let { expandRange(it, sheet) }.orEmpty()
                val notFound = args.getOrNull(3)?.let { evaluateExpression(it, sheet, visited) } ?: "#N/A"
                val idx = lookupKeys.indexOfFirst { evaluateCellDisplay(sheet, it, visited).equals(target, ignoreCase = true) }
                if (idx >= 0 && idx < returnKeys.size) {
                    evaluateCellDisplay(sheet, returnKeys[idx], visited)
                } else notFound
            }
            "INDEX" -> {
                val rangeRef = args.getOrNull(0).orEmpty().split(":")
                val rowNum = toNumber(args.getOrNull(1)?.let { evaluateExpression(it, sheet, visited) } ?: 1.0).toInt() - 1
                val colNum = toNumber(args.getOrNull(2)?.let { evaluateExpression(it, sheet, visited) } ?: 1.0).toInt() - 1
                if (rangeRef.size == 2) {
                    val start = parseCellRef(rangeRef[0])
                    if (start != null) {
                        evaluateCellDisplay(sheet, Formatters.cellKey(start.first + rowNum.coerceAtLeast(0), start.second + colNum.coerceAtLeast(0)), visited)
                    } else "#REF!"
                } else "#REF!"
            }
            "MATCH" -> {
                val target = args.getOrNull(0)?.let { formatValue(evaluateExpression(it, sheet, visited)) }.orEmpty()
                val lookupKeys = args.getOrNull(1)?.let { expandRange(it, sheet) }.orEmpty()
                val idx = lookupKeys.indexOfFirst { evaluateCellDisplay(sheet, it, visited).equals(target, ignoreCase = true) }
                if (idx >= 0) (idx + 1).toDouble() else "#N/A"
            }
            "CONCAT", "CONCATENATE" -> resolveValues(args, numericOnly = false).joinToString("") { formatValue(it) }
            "LEFT" -> {
                val s = args.getOrNull(0)?.let { formatValue(evaluateExpression(it, sheet, visited)) }.orEmpty()
                val n = toNumber(args.getOrNull(1)?.let { evaluateExpression(it, sheet, visited) } ?: 1.0).toInt().coerceAtLeast(0)
                s.take(n)
            }
            "RIGHT" -> {
                val s = args.getOrNull(0)?.let { formatValue(evaluateExpression(it, sheet, visited)) }.orEmpty()
                val n = toNumber(args.getOrNull(1)?.let { evaluateExpression(it, sheet, visited) } ?: 1.0).toInt().coerceAtLeast(0)
                s.takeLast(n)
            }
            "MID" -> {
                val s = args.getOrNull(0)?.let { formatValue(evaluateExpression(it, sheet, visited)) }.orEmpty()
                val startIdx = (toNumber(args.getOrNull(1)?.let { evaluateExpression(it, sheet, visited) } ?: 1.0).toInt() - 1).coerceAtLeast(0)
                val len = toNumber(args.getOrNull(2)?.let { evaluateExpression(it, sheet, visited) } ?: s.length.toDouble()).toInt().coerceAtLeast(0)
                if (startIdx >= s.length) "" else s.substring(startIdx, (startIdx + len).coerceAtMost(s.length))
            }
            "LEN" -> {
                val s = args.getOrNull(0)?.let { formatValue(evaluateExpression(it, sheet, visited)) }.orEmpty()
                s.length.toDouble()
            }
            "UPPER" -> args.getOrNull(0)?.let { formatValue(evaluateExpression(it, sheet, visited)) }.orEmpty().uppercase(Locale.US)
            "LOWER" -> args.getOrNull(0)?.let { formatValue(evaluateExpression(it, sheet, visited)) }.orEmpty().lowercase(Locale.US)
            "TRIM" -> args.getOrNull(0)?.let { formatValue(evaluateExpression(it, sheet, visited)) }.orEmpty().trim()
            "TODAY" -> SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            "NOW" -> SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
            else -> "#NAME?"
        }
    }
}
