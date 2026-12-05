package com.johnan.terminal.ui

import com.johnan.terminal.core.TerminalCell
import com.johnan.terminal.core.TerminalScreenState

/**
 * Extracts trimmed text lines from [allRows] within [visibleRowRange], skipping wide-character spacers.
 */
internal fun extractViewportLines(
    allRows: List<Array<TerminalCell>>,
    visibleRowRange: IntRange,
): List<String> {
    if (allRows.isEmpty() || visibleRowRange.isEmpty()) return emptyList()
    val start = visibleRowRange.first.coerceAtLeast(0)
    val end = visibleRowRange.last.coerceAtMost(allRows.size - 1)
    if (start > end) return emptyList()

    val lines = ArrayList<String>(end - start + 1)
    val sb = StringBuilder()
    for (rowIndex in start..end) {
        val row = allRows[rowIndex]
        sb.setLength(0)
        for (col in 0 until row.size) {
            val cell = row[col]
            if (!cell.isWideSpacer) {
                sb.append(cell.glyphString())
            }
        }
        lines.add(sb.toString().trimEnd())
    }
    return lines
}

/**
 * Joins non-blank visible terminal lines with newlines, truncated to [maxChars].
 */
internal fun buildViewportAccessibilityText(
    allRows: List<Array<TerminalCell>>,
    visibleRowRange: IntRange,
    maxChars: Int = 4000,
): String {
    if (maxChars <= 0) return ""
    val lines = extractViewportLines(allRows, visibleRowRange)
    return joinLinesWithLimit(lines, maxChars)
}

/**
 * Builds an accessible cursor position and active row summary for screen readers.
 */
internal fun buildCursorContextDescription(terminalState: TerminalScreenState): String {
    val base = "Row ${terminalState.cursorRow + 1} of ${terminalState.terminalRows}, " +
        "column ${terminalState.cursorCol + 1} of ${terminalState.cols}"
    val row = terminalState.rows.getOrNull(terminalState.cursorRow) ?: return base
    val sb = StringBuilder(row.size)
    for (col in 0 until row.size) {
        val cell = row[col]
        if (!cell.isWideSpacer) {
            sb.append(cell.glyphString())
        }
    }
    val trimmed = sb.toString().trim()
    if (trimmed.isEmpty()) return base
    val snippet = if (trimmed.length > 120) trimmed.substring(0, 120) else trimmed
    return "$base: $snippet"
}

/**
 * Computes newly appended or scrolled non-blank lines using suffix-prefix overlap, capped at [maxChars].
 */
internal fun extractNewOutputAnnouncement(
    previousLines: List<String>,
    currentLines: List<String>,
    maxChars: Int = 400,
): String? {
    if (maxChars <= 0) return null
    val curr = currentLines.mapNotNull { line -> line.trimEnd().takeIf { it.isNotBlank() } }
    if (curr.isEmpty()) return null
    val prev = previousLines.mapNotNull { line -> line.trimEnd().takeIf { it.isNotBlank() } }

    var overlap = 0
    val maxOverlap = minOf(prev.size, curr.size)
    for (candidate in maxOverlap downTo 1) {
        var matches = true
        val prevStart = prev.size - candidate
        for (i in 0 until candidate) {
            if (prev[prevStart + i] != curr[i]) {
                matches = false
                break
            }
        }
        if (matches) {
            overlap = candidate
            break
        }
    }

    if (overlap >= curr.size) return null
    val newLines = curr.subList(overlap, curr.size)
    val joined = joinLinesWithLimit(newLines, maxChars)
    return joined.ifEmpty { null }
}

private fun joinLinesWithLimit(
    lines: List<String>,
    maxChars: Int,
): String {
    val sb = StringBuilder()
    for (i in 0 until lines.size) {
        val line = lines[i]
        if (line.isBlank()) continue
        if (sb.isEmpty()) {
            if (line.length <= maxChars) {
                sb.append(line)
            } else {
                sb.append(line, 0, maxChars)
                break
            }
        } else {
            val remaining = maxChars - sb.length
            if (remaining <= 1) break
            sb.append('\n')
            if (line.length <= remaining - 1) {
                sb.append(line)
            } else {
                sb.append(line, 0, remaining - 1)
                break
            }
        }
    }
    return sb.toString()
}
