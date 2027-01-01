package com.johnan.terminal.core

/**
 * Rectangular or linear text selection coordinate boundaries within the terminal buffer.
 */
data class TerminalSelection(
    val startRow: Int,
    val startCol: Int,
    val endRow: Int,
    val endCol: Int,
) {
    /**
     * Returns a normalized selection ensuring start coordinates precede end coordinates.
     */
    fun normalized(): TerminalSelection = if (startRow < endRow || (startRow == endRow && startCol <= endCol)) {
        this
    } else {
        TerminalSelection(endRow, endCol, startRow, startCol)
    }

    /**
     * Checks if the specified buffer cell position falls within this selection.
     */
    fun contains(
        row: Int,
        col: Int,
    ): Boolean {
        val norm = normalized()
        return when {
            row < norm.startRow || row > norm.endRow -> false
            row == norm.startRow && row == norm.endRow -> col >= norm.startCol && col <= norm.endCol
            row == norm.startRow -> col >= norm.startCol
            row == norm.endRow -> col <= norm.endCol
            else -> true
        }
    }

    /**
     * Extracts plain text string contained in this selection across scrollback and active visible rows.
     */
    fun extractText(screenBuffer: ScreenBuffer): String {
        val norm = normalized()
        val sbSize = screenBuffer.scrollbackSize
        val totalRows = sbSize + screenBuffer.rows

        if (norm.startRow < 0 || norm.endRow >= totalRows) {
            return ""
        }

        val result = StringBuilder()
        for (row in norm.startRow..norm.endRow) {
            if (row > norm.startRow) {
                result.append('\n')
            }
            val termRow = if (row < sbSize) {
                screenBuffer.getScrollbackTerminalRow(row)
            } else {
                screenBuffer.getTerminalRow(row - sbSize)
            }
            val rowCols = termRow.cols
            val sCol = if (row == norm.startRow) norm.startCol.coerceAtLeast(0) else 0
            val eCol = if (row == norm.endRow) norm.endCol.coerceAtMost(rowCols - 1) else rowCols - 1

            val rowStart = result.length
            for (col in sCol..eCol) {
                termRow.appendGlyphTo(col, result)
            }

            var trimmedLen = result.length
            while (trimmedLen > rowStart && result[trimmedLen - 1].isWhitespace()) {
                trimmedLen--
            }
            result.setLength(trimmedLen)
        }

        return result.toString()
    }

    /**
     * Extracts plain text string contained in this selection across scrollback and active visible rows
     * from a [TerminalScreenState] snapshot, sanitizing Kitty graphics placeholders to spaces.
     */
    fun extractText(screenState: TerminalScreenState): String {
        val norm = normalized()
        val sbSize = screenState.scrollback.size
        val totalRows = sbSize + screenState.rows.size

        if (norm.startRow < 0 || norm.endRow >= totalRows) {
            return ""
        }

        val lines = mutableListOf<String>()
        for (row in norm.startRow..norm.endRow) {
            val cells = if (row < sbSize) screenState.scrollback[row] else screenState.rows[row - sbSize]
            val sCol = if (row == norm.startRow) norm.startCol else 0
            val eCol = if (row == norm.endRow) norm.endCol else cells.lastIndex

            val lineBuilder = StringBuilder()
            for (col in sCol.coerceAtLeast(0)..eCol.coerceAtMost(cells.lastIndex)) {
                val cell = cells[col]
                if (cell.isWideSpacer) continue
                if (cell.codepoint == KITTY_PLACEHOLDER_CODEPOINT) {
                    lineBuilder.append(' ')
                } else {
                    lineBuilder.append(cell.glyphString())
                }
            }

            lines.add(lineBuilder.toString().trimEnd())
        }

        return lines.joinToString("\n")
    }
}

enum class ActiveCursor {
    START,
    END,
}

/**
 * Text selection lifecycle and copy-mode interaction state.
 */
sealed class SelectionState {
    data object None : SelectionState()

    data object CopyModeActive : SelectionState()

    data class StartCursorPlaced(
        val startRow: Int,
        val startCol: Int,
    ) : SelectionState()

    data class StartCursorDragging(
        val startRow: Int,
        val startCol: Int,
    ) : SelectionState()

    data class EndCursorDragging(
        val startRow: Int,
        val startCol: Int,
        val endRow: Int,
        val endCol: Int,
    ) : SelectionState()

    data class SelectionComplete(
        val selection: TerminalSelection,
    ) : SelectionState()

    /**
     * Converts current state to [TerminalSelection] boundaries if active.
     */
    fun toTerminalSelection(): TerminalSelection? =
        when (this) {
            is StartCursorPlaced -> TerminalSelection(startRow, startCol, startRow, startCol)
            is StartCursorDragging -> TerminalSelection(startRow, startCol, startRow, startCol)
            is EndCursorDragging -> TerminalSelection(startRow, startCol, endRow, endCol)
            is SelectionComplete -> selection
            else -> null
        }

    fun isCopyModeActive(): Boolean = this !is None
}
