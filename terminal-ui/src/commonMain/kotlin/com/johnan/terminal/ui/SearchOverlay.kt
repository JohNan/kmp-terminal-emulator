package com.johnan.terminal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.johnan.terminal.core.SearchState
import com.johnan.terminal.core.TerminalMatch

/**
 * Highlights find-in-terminal query matches and active match index across terminal cells.
 */
@Composable
fun SearchOverlay(
    searchState: SearchState,
    cellWidth: Float,
    cellHeight: Float,
    scrollbackLineCount: Int,
    totalRows: Int,
    modifier: Modifier = Modifier,
    scrollState: androidx.compose.foundation.ScrollState? = null,
    viewportHeightPx: Float = 0f,
    matchColor: Color = Color(0x80FFFF00),
    currentMatchColor: Color = Color(0x80FF8000),
    cols: Int = 0,
) {
    if (!searchState.isVisible || searchState.matches.isEmpty()) return

    Canvas(modifier = modifier.fillMaxSize()) {
        if (cellWidth <= 0f || cellHeight <= 0f) return@Canvas
        val contentHeight = totalRows * cellHeight
        val verticalOffset = if (contentHeight < size.height) size.height - contentHeight else 0f

        val resolvedViewport = if (viewportHeightPx > 0f) {
            viewportHeightPx
        } else if (scrollState != null) {
            (size.height - scrollState.maxValue).coerceAtLeast(cellHeight)
        } else {
            0f
        }

        val visibleRange = if (scrollState != null && resolvedViewport > 0f && cellHeight > 0f) {
            calculateVisibleRowRange(
                scrollOffset = scrollState.value.toFloat(),
                viewportHeight = resolvedViewport,
                cellHeight = cellHeight,
                totalRows = totalRows,
                overscanRows = 2,
            )
        } else {
            null
        }

        val matchesSize = searchState.matches.size
        for (index in 0 until matchesSize) {
            val match = searchState.matches[index]
            if (visibleRange != null && (match.endRow < visibleRange.first || match.startRow > visibleRange.last)) {
                continue
            }
            val color = if (index == searchState.currentMatchIndex) currentMatchColor else matchColor

            drawMatch(
                match = match,
                cellWidth = cellWidth,
                cellHeight = cellHeight,
                color = color,
                verticalOffset = verticalOffset,
                cols = cols,
                visibleRange = visibleRange,
            )
        }
    }
}

private fun DrawScope.drawMatch(
    match: TerminalMatch,
    cellWidth: Float,
    cellHeight: Float,
    color: Color,
    verticalOffset: Float,
    cols: Int,
    visibleRange: IntRange?,
) {
    if (match.startRow == match.endRow) {
        val startCol = match.startCol
        val endCol = match.endCol
        if (endCol > startCol) {
            val x = startCol * cellWidth
            val y = match.startRow * cellHeight + verticalOffset
            val width = (endCol - startCol) * cellWidth
            drawRect(
                color = color,
                topLeft = Offset(x, y),
                size = Size(width, cellHeight),
            )
        }
    } else if (match.startRow < match.endRow) {
        val rowCols = if (cols > 0) cols else (size.width / cellWidth).toInt().coerceAtLeast(1)
        for (r in match.startRow..match.endRow) {
            if (visibleRange != null && r !in visibleRange) continue
            val startCol = if (r == match.startRow) match.startCol else 0
            val endCol = if (r == match.endRow) match.endCol else rowCols
            if (endCol > startCol) {
                val x = startCol * cellWidth
                val y = r * cellHeight + verticalOffset
                val width = (endCol - startCol) * cellWidth
                drawRect(
                    color = color,
                    topLeft = Offset(x, y),
                    size = Size(width, cellHeight),
                )
            }
        }
    }
}
