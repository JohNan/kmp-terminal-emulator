package com.johnan.terminal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.areAnyPressed
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.johnan.terminal.core.KITTY_PLACEHOLDER_CODEPOINT
import com.johnan.terminal.core.KittyUnicodePlaceholders
import com.johnan.terminal.core.MouseButton
import com.johnan.terminal.core.MouseEvent
import com.johnan.terminal.core.MouseTrackingMode
import com.johnan.terminal.core.PointerMouseEvent
import com.johnan.terminal.core.PromptMark
import com.johnan.terminal.core.PromptMarkType
import com.johnan.terminal.core.ScreenBuffer
import com.johnan.terminal.core.SearchState
import com.johnan.terminal.core.SelectionState
import com.johnan.terminal.core.TerminalCell
import com.johnan.terminal.core.TerminalColor
import com.johnan.terminal.core.TerminalImagePlacement
import com.johnan.terminal.core.TerminalScreenState
import com.johnan.terminal.core.TerminalSelectionLogic
import com.johnan.terminal.core.UnderlineStyle
import com.johnan.terminal.core.UrlRange
import com.johnan.terminal.core.toComposeColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Calculates the index range of rows visible within the viewport, including an overscan margin.
 */
fun calculateVisibleRowRange(
    scrollOffset: Float,
    viewportHeight: Float,
    cellHeight: Float,
    totalRows: Int,
    overscanRows: Int = 1,
): IntRange {
    if (cellHeight <= 0f || totalRows <= 0 || viewportHeight <= 0f) return IntRange.EMPTY
    val firstVisible = ((scrollOffset / cellHeight).toInt() - overscanRows).coerceIn(0, totalRows)
    val lastVisible = (((scrollOffset + viewportHeight) / cellHeight).toInt() + 1 + overscanRows).coerceIn(0, totalRows)
    return firstVisible until lastVisible
}

private val DefaultStartDirectTouchSelection: (Int, Int) -> Unit = { _, _ -> }

/**
 * Maximum discrete mouse wheel steps emitted from a single pointer delta to bound bursts.
 */
internal const val MAX_WHEEL_STEPS_PER_EVENT = 64

/**
 * Discrete wheel steps extracted from an accumulated vertical delta and the remaining delta.
 */
internal data class WheelStepResult(
    val wheelUpSteps: Int,
    val wheelDownSteps: Int,
    val remainingDeltaY: Float,
)

/**
 * Consumes whole [threshold] increments from [accumulatedDeltaY] into wheel-up/wheel-down step
 * counts capped at [maxSteps], returning the unconsumed remainder.
 */
internal fun consumeWheelSteps(
    accumulatedDeltaY: Float,
    threshold: Float,
    maxSteps: Int = MAX_WHEEL_STEPS_PER_EVENT,
): WheelStepResult {
    if (!accumulatedDeltaY.isFinite() || !threshold.isFinite() || threshold <= 0f || maxSteps <= 0) {
        return WheelStepResult(0, 0, 0f)
    }
    val maxConsumable = maxSteps.toFloat() * threshold
    return if (accumulatedDeltaY >= threshold) {
        if (accumulatedDeltaY >= maxConsumable) {
            val rem = accumulatedDeltaY % threshold
            WheelStepResult(
                wheelUpSteps = maxSteps,
                wheelDownSteps = 0,
                remainingDeltaY = if (rem.isFinite() && rem != 0f) rem else 0f,
            )
        } else {
            val rawSteps = (accumulatedDeltaY / threshold).toInt().coerceIn(0, maxSteps)
            val rem = accumulatedDeltaY - rawSteps * threshold
            WheelStepResult(
                wheelUpSteps = rawSteps,
                wheelDownSteps = 0,
                remainingDeltaY = if (rem.isFinite() && rem != 0f) rem else 0f,
            )
        }
    } else if (accumulatedDeltaY <= -threshold) {
        if (accumulatedDeltaY <= -maxConsumable) {
            val rem = accumulatedDeltaY % threshold
            WheelStepResult(
                wheelUpSteps = 0,
                wheelDownSteps = maxSteps,
                remainingDeltaY = if (rem.isFinite() && rem != 0f) rem else 0f,
            )
        } else {
            val rawSteps = (-accumulatedDeltaY / threshold).toInt().coerceIn(0, maxSteps)
            val rem = accumulatedDeltaY + rawSteps * threshold
            WheelStepResult(
                wheelUpSteps = 0,
                wheelDownSteps = rawSteps,
                remainingDeltaY = if (rem.isFinite() && rem != 0f) rem else 0f,
            )
        }
    } else {
        WheelStepResult(0, 0, accumulatedDeltaY)
    }
}

/**
 * Converts a Compose pointer vertical scroll delta into a mouse wheel event direction and step count.
 */
internal fun resolveMouseWheelSteps(
    scrollDeltaY: Float,
    wheelScrollMultiplier: Float,
    linesPerStep: Int,
): Pair<MouseEvent, Int>? {
    if (!scrollDeltaY.isFinite() || scrollDeltaY == 0f) return null
    if (!wheelScrollMultiplier.isFinite() || wheelScrollMultiplier <= 0f) return null
    val event = if (scrollDeltaY > 0f) MouseEvent.WheelDown else MouseEvent.WheelUp
    val rawSteps = abs(scrollDeltaY) * wheelScrollMultiplier * linesPerStep.coerceAtLeast(1)
    val steps = if (rawSteps.isFinite()) {
        rawSteps.roundToInt().coerceIn(1, MAX_WHEEL_STEPS_PER_EVENT)
    } else {
        MAX_WHEEL_STEPS_PER_EVENT
    }
    return event to steps
}

/**
 * Resolves the column range selected by a multi-click mouse action (double-click word, triple-click line).
 */
internal fun resolveMouseClickSelection(
    clickCount: Int,
    row: Int,
    col: Int,
    rowCells: Array<TerminalCell>?,
    cols: Int,
): IntRange? = when {
    clickCount == 2 -> {
        if (rowCells == null) {
            null
        } else {
            val range = TerminalSelectionLogic.findWordBounds(rowCells, col)
            if (range.isEmpty()) null else range
        }
    }
    clickCount >= 3 -> 0..(cols - 1).coerceAtLeast(0)
    else -> null
}

/**
 * Selects a single-row cell column range via [SelectionController.onSelectRange] or direct-touch fallback.
 */
internal fun selectCellRange(
    controller: SelectionController,
    row: Int,
    startCol: Int,
    endCol: Int,
) {
    val onSelectRange = controller.onSelectRange
    if (onSelectRange != null) {
        onSelectRange(row, startCol, row, endCol)
    } else {
        controller.onStartDirectTouchSelection(row, startCol)
        controller.onUpdateEndCursor(row, endCol)
        controller.onFinalizeEndCursorAndCopy()
    }
}

private class MouseClickTracker {
    var lastClickTimeMs: Long = -1L
    var lastClickPos: Offset = Offset.Zero
    var clickCount: Int = 0
}

internal fun emitPointerMouseEvent(
    onPointerMouseEvent: ((PointerMouseEvent) -> Unit)?,
    onMouseEvent: (MouseEvent, Int, Int) -> Unit,
    type: MouseEvent,
    button: MouseButton,
    row: Int,
    col: Int,
    shift: Boolean,
    alt: Boolean,
    ctrl: Boolean,
) {
    if (onPointerMouseEvent != null) {
        onPointerMouseEvent(
            PointerMouseEvent(
                type = type,
                button = button,
                row = row,
                col = col,
                shiftPressed = shift,
                altPressed = alt,
                ctrlPressed = ctrl,
            ),
        )
    } else if (
        button == MouseButton.LEFT ||
        type == MouseEvent.WheelUp ||
        type == MouseEvent.WheelDown
    ) {
        onMouseEvent(type, row, col)
    }
}

private suspend fun AwaitPointerEventScope.handleMousePrimarySelectionAndMultiClick(
    downEvent: PointerInputChange,
    clickTracker: MouseClickTracker,
    wasSelectionNone: Boolean,
    allowSingleClickUrlAndTap: Boolean,
    selController: SelectionController,
    cellWidthState: State<Float>,
    cellHeightState: State<Float>,
    verticalOffsetState: State<Float>,
    terminalColsState: State<Int>,
    terminalState: State<TerminalScreenState>,
    allRowsState: State<List<Array<TerminalCell>>>,
    gestureConfigState: State<TerminalGestureConfig>,
    onRequestFocusOnlyState: State<() -> Unit>,
    onUrlClickState: State<(String) -> Unit>,
    onSingleTapState: State<(Int, Int) -> Unit>,
) {
    val downPos = downEvent.position
    downEvent.consume()
    onRequestFocusOnlyState.value.invoke()

    val now = downEvent.uptimeMillis
    clickTracker.clickCount =
        if (clickTracker.clickCount > 0 &&
            clickTracker.lastClickTimeMs >= 0L &&
            now - clickTracker.lastClickTimeMs <= viewConfiguration.doubleTapTimeoutMillis &&
            (downPos - clickTracker.lastClickPos).getDistance() <= viewConfiguration.touchSlop
        ) {
            clickTracker.clickCount + 1
        } else {
            1
        }
    clickTracker.lastClickTimeMs = now
    clickTracker.lastClickPos = downPos

    val dragThresholdPx = 4.dp.toPx()
    var isDragSelecting = false
    var lastDragRow = -1
    var lastDragCol = -1

    while (true) {
        val event = awaitPointerEvent()
        if (event.type == PointerEventType.Scroll) {
            continue
        }
        val change = event.changes.firstOrNull { it.id == downEvent.id }
            ?: event.changes.firstOrNull()
        if (change == null || !change.pressed || !event.buttons.isPrimaryPressed) {
            change?.consume()
            break
        }

        val state = terminalState.value
        val cols = terminalColsState.value
        val cWidth = cellWidthState.value
        val cHeight = cellHeightState.value
        val vOffset = verticalOffsetState.value

        if (!isDragSelecting) {
            val distance = (change.position - downPos).getDistance()
            if (distance > dragThresholdPx) {
                isDragSelecting = true
                clickTracker.clickCount = 0
                val (startCol, startRow) = pixelToCellCoordinates(
                    pixelX = downPos.x,
                    pixelY = downPos.y,
                    scrollOffset = 0f,
                    cellWidth = cWidth,
                    cellHeight = cHeight,
                    verticalOffset = vOffset,
                    cols = cols,
                    visibleRows = state.rows.size,
                    scrollbackSize = state.scrollback.size,
                )
                selController.onStartDirectTouchSelection(startRow, startCol)
                val (curCol, curRow) = pixelToCellCoordinates(
                    pixelX = change.position.x,
                    pixelY = change.position.y,
                    scrollOffset = 0f,
                    cellWidth = cWidth,
                    cellHeight = cHeight,
                    verticalOffset = vOffset,
                    cols = cols,
                    visibleRows = state.rows.size,
                    scrollbackSize = state.scrollback.size,
                )
                selController.onUpdateEndCursor(curRow, curCol)
                lastDragRow = curRow
                lastDragCol = curCol
            }
        } else {
            val (curCol, curRow) = pixelToCellCoordinates(
                pixelX = change.position.x,
                pixelY = change.position.y,
                scrollOffset = 0f,
                cellWidth = cWidth,
                cellHeight = cHeight,
                verticalOffset = vOffset,
                cols = cols,
                visibleRows = state.rows.size,
                scrollbackSize = state.scrollback.size,
            )
            if (curRow != lastDragRow || curCol != lastDragCol) {
                selController.onUpdateEndCursor(curRow, curCol)
                lastDragRow = curRow
                lastDragCol = curCol
            }
        }
        change.consume()
    }

    if (isDragSelecting) {
        selController.onFinalizeEndCursorAndCopy()
    } else {
        val state = terminalState.value
        val cols = terminalColsState.value
        val (col, row) = pixelToCellCoordinates(
            pixelX = downPos.x,
            pixelY = downPos.y,
            scrollOffset = 0f,
            cellWidth = cellWidthState.value,
            cellHeight = cellHeightState.value,
            verticalOffset = verticalOffsetState.value,
            cols = cols,
            visibleRows = state.rows.size,
            scrollbackSize = state.scrollback.size,
        )
        val count = clickTracker.clickCount
        if (count == 2 || count >= 3) {
            val rowCells = allRowsState.value.getOrNull(row)
            val range = resolveMouseClickSelection(
                clickCount = count,
                row = row,
                col = col,
                rowCells = rowCells,
                cols = cols,
            )
            if (range != null) {
                selectCellRange(selController, row, range.first, range.last)
            }
            if (count >= 3) {
                clickTracker.clickCount = 0
            }
        } else if (allowSingleClickUrlAndTap) {
            if (wasSelectionNone && gestureConfigState.value.enableUrlClick) {
                val clickedRowData = allRowsState.value.getOrNull(row)
                if (clickedRowData != null) {
                    val ranges = ScreenBuffer.getUrlRanges(clickedRowData)
                    val clickedRange = ranges.find { range ->
                        col >= range.startCol && col < range.endCol
                    }
                    if (clickedRange != null) {
                        val url = ScreenBuffer.extractUrl(clickedRowData, clickedRange)
                        onUrlClickState.value.invoke(url)
                    }
                }
            }
            onSingleTapState.value.invoke(row, col)
        }
    }
}

/**
 * Renders terminal character grid cells, cursor styles, highlights, and gesture overlays via hardware-accelerated Canvas.
 */
@Composable
fun TerminalCanvas(
    modifier: Modifier = Modifier,
    terminalState: TerminalScreenState,
    allRows: List<Array<TerminalCell>>,
    scrollbackLineCount: Int,
    scrollState: androidx.compose.foundation.ScrollState,
    cellWidth: Float,
    cellHeight: Float,
    totalHeight: androidx.compose.ui.unit.Dp,
    viewportHeightPx: Float = 0f,
    isDark: Boolean,
    cursorColor: Color,
    cursorStyle: TerminalCursorStyle = TerminalCursorStyle.BLOCK,
    showPromptMarks: Boolean = true,
    baseTextStyle: TextStyle,
    textMeasurer: androidx.compose.ui.text.TextMeasurer,
    enabled: Boolean,
    onRequestFocus: () -> Unit,
    colorScheme: com.johnan.terminal.core.TerminalColorScheme? = null,
    selectionState: SelectionState = SelectionState.None,
    searchState: SearchState = SearchState(),
    touchScrollSendsWheelOnly: Boolean = false,
    gestureConfig: TerminalGestureConfig = TerminalGestureConfig(
        touchScrollSendsWheelOnly = touchScrollSendsWheelOnly,
    ),
    // Copy mode gesture callbacks
    onSingleTap: (row: Int, col: Int) -> Unit = { _, _ -> },
    onStartDraggingStartCursor: (row: Int, col: Int) -> Unit = { _, _ -> },
    onUpdateStartCursor: (row: Int, col: Int) -> Unit = { _, _ -> },
    onFinalizeStartCursor: () -> Unit = {},
    onStartDraggingEndCursor: (row: Int, col: Int) -> Unit = { _, _ -> },
    onUpdateEndCursor: (row: Int, col: Int) -> Unit = { _, _ -> },
    onFinalizeEndCursorAndCopy: () -> Unit = {},
    onExitCopyMode: () -> Unit = {},
    onLongPress: (offset: Offset, row: Int, col: Int) -> Unit = { _, _, _ -> },
    onUrlClick: (String) -> Unit = {},
    onMouseEvent: (MouseEvent, Int, Int) -> Unit = { _, _, _ -> },
    onLog: (String) -> Unit = {},
    selectionController: SelectionController? = null,
    onStartDirectTouchSelection: (row: Int, col: Int) -> Unit = DefaultStartDirectTouchSelection,
    onRequestFocusOnly: () -> Unit = onRequestFocus,
    onPointerMouseEvent: ((PointerMouseEvent) -> Unit)? = null,
    isFocused: Boolean = true,
    cursorBlink: Boolean = false,
    cursorBlinkRateMs: Long = 500L,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    cacheRowBatchCapacity: Int = 200,
) {
    // Get terminal dimensions
    val terminalCols = terminalState.cols

    // Remember callback references
    val currentOnSingleTapState = rememberUpdatedState(onSingleTap)
    val currentOnSingleTap by currentOnSingleTapState
    val currentOnStartDraggingStartCursor by rememberUpdatedState(onStartDraggingStartCursor)
    val currentOnUpdateStartCursor by rememberUpdatedState(onUpdateStartCursor)
    val currentOnFinalizeStartCursor by rememberUpdatedState(onFinalizeStartCursor)
    val currentOnStartDraggingEndCursor by rememberUpdatedState(onStartDraggingEndCursor)
    val currentOnUpdateEndCursor by rememberUpdatedState(onUpdateEndCursor)
    val currentOnFinalizeEndCursorAndCopy by rememberUpdatedState(onFinalizeEndCursorAndCopy)
    val currentOnExitCopyMode by rememberUpdatedState(onExitCopyMode)
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    val currentOnUrlClickState = rememberUpdatedState(onUrlClick)
    val currentOnUrlClick by currentOnUrlClickState
    val currentOnMouseEvent by rememberUpdatedState(onMouseEvent)
    val currentOnPointerMouseEvent by rememberUpdatedState(onPointerMouseEvent)
    val currentOnRequestFocus by rememberUpdatedState(onRequestFocus)
    val currentOnRequestFocusOnlyState = rememberUpdatedState(onRequestFocusOnly)
    val currentOnRequestFocusOnly by currentOnRequestFocusOnlyState
    val currentTouchScrollSendsWheelOnly by rememberUpdatedState(touchScrollSendsWheelOnly)
    val currentOnStartDirectTouchSelection by rememberUpdatedState(onStartDirectTouchSelection)

    val effectiveGestureConfig = remember(gestureConfig, touchScrollSendsWheelOnly) {
        gestureConfig.copy(
            touchScrollSendsWheelOnly = gestureConfig.touchScrollSendsWheelOnly || touchScrollSendsWheelOnly,
        )
    }
    val currentGestureConfigState = rememberUpdatedState(effectiveGestureConfig)
    val currentGestureConfig by currentGestureConfigState

    val activeSelectionController = selectionController ?: remember(
        onStartDraggingStartCursor,
        onUpdateStartCursor,
        onFinalizeStartCursor,
        onStartDraggingEndCursor,
        onUpdateEndCursor,
        onFinalizeEndCursorAndCopy,
        onExitCopyMode,
        onStartDirectTouchSelection,
    ) {
        SelectionController(
            onStartDraggingStartCursor = onStartDraggingStartCursor,
            onUpdateStartCursor = onUpdateStartCursor,
            onFinalizeStartCursor = onFinalizeStartCursor,
            onStartDraggingEndCursor = onStartDraggingEndCursor,
            onUpdateEndCursor = onUpdateEndCursor,
            onFinalizeEndCursorAndCopy = onFinalizeEndCursorAndCopy,
            onClearSelection = onExitCopyMode,
            onStartDirectTouchSelection =
                if (onStartDirectTouchSelection !== DefaultStartDirectTouchSelection) {
                    onStartDirectTouchSelection
                } else {
                    onStartDraggingEndCursor
                },
        )
    }
    val currentSelectionController by rememberUpdatedState(activeSelectionController)

    // Auto-scroll to search match
    LaunchedEffect(searchState.currentMatchIndex, searchState.isVisible) {
        if (searchState.isVisible && searchState.matches.isNotEmpty() && searchState.currentMatchIndex >= 0) {
            val match = searchState.matches.getOrNull(searchState.currentMatchIndex) ?: return@LaunchedEffect
            val row = match.startRow

            if (scrollState.maxValue > 0) {
                // Calculate approximate viewport height based on content height and max scroll
                val totalContentHeight = allRows.size * cellHeight
                val viewportHeight = totalContentHeight - scrollState.maxValue

                val matchY = row * cellHeight
                // Center the match
                val targetScroll = (matchY - (viewportHeight / 2)).toInt()
                scrollState.animateScrollTo(targetScroll.coerceIn(0, scrollState.maxValue))
            }
        }
    }

    // Reuse StringBuilder for batch calculation to avoid allocations on cache miss
    val stringBuilder = remember { StringBuilder() }

    // Optimization: Reuse ArrayList for batch calculation to avoid allocations on cache miss
    val batchListBuilder = remember { ArrayList<RenderBatch>() }

    // Optimization: Calculate terminal background once to use for both container background
    // and overdraw prevention check.
    val terminalBackgroundColor =
        terminalState.dynamicBackgroundRgb?.let { Color(0xFF000000 or it.toLong()) }
            ?: colorScheme?.background
            ?: (if (isDark) Color(0xFF0D1117) else Color(0xFF1E1E1E))

    // Optimization: Cache render batches and measured text layout to avoid recalculating on every draw.
    // Using a LinkedHashMap with LRU eviction prevents memory leaks while keeping recent rows ready.
    // Invalidating on colorScheme/isDark/baseTextStyle/terminalBackgroundColor/palette overrides keeps colors & fonts accurate.
    val renderBatchCache = remember(
        colorScheme,
        isDark,
        baseTextStyle,
        terminalBackgroundColor,
        terminalState.dynamicPaletteOverrides,
    ) {
        mutableMapOf<Array<TerminalCell>, RowRenderData>()
    }
    val batchCacheCap = cacheRowBatchCapacity.coerceAtLeast(16)

    // Optimization: Pre-calculate standard ANSI colors to avoid expensive lookup/conversion in the draw loop
    val ansiColors = remember(colorScheme, isDark, terminalState.dynamicPaletteOverrides) {
        calculateAnsiColors(colorScheme, isDark, terminalState.dynamicPaletteOverrides)
    }
    val verticalOffset = 0f

    val isCopyMode = selectionState !is SelectionState.None

    val currentTerminalColsState = rememberUpdatedState(terminalCols)
    val currentTerminalCols by currentTerminalColsState
    val currentTotalRows by rememberUpdatedState(allRows.size)
    val currentScrollbackLineCount by rememberUpdatedState(scrollbackLineCount)
    val currentCellWidthState = rememberUpdatedState(cellWidth)
    val currentCellWidth by currentCellWidthState
    val currentCellHeightState = rememberUpdatedState(cellHeight)
    val currentCellHeight by currentCellHeightState
    val currentVerticalOffsetState = rememberUpdatedState(verticalOffset)
    val currentVerticalOffset by currentVerticalOffsetState
    val currentTerminalStateHolder = rememberUpdatedState(terminalState)
    val currentTerminalState by currentTerminalStateHolder
    val currentSelectionState by rememberUpdatedState(selectionState)
    val currentAllRowsState = rememberUpdatedState(allRows)
    val currentAllRows by currentAllRowsState

    var sgrBlinkVisible by remember { mutableStateOf(true) }
    val hasBlinkingText by remember(scrollState, cellHeight, viewportHeightPx) {
        derivedStateOf {
            val rows = currentAllRowsState.value
            val resolvedViewport = if (viewportHeightPx > 0f) {
                viewportHeightPx
            } else if (scrollState.viewportSize > 0) {
                scrollState.viewportSize.toFloat()
            } else {
                (cellHeight * rows.size - scrollState.maxValue).coerceAtLeast(cellHeight)
            }
            val range = calculateVisibleRowRange(
                scrollOffset = scrollState.value.toFloat(),
                viewportHeight = resolvedViewport,
                cellHeight = cellHeight,
                totalRows = rows.size,
                overscanRows = 1,
            )
            var found = false
            for (rowIdx in range) {
                val row = rows.getOrNull(rowIdx) ?: continue
                for (colIdx in 0 until row.size) {
                    if (row[colIdx].blink) {
                        found = true
                        break
                    }
                }
                if (found) break
            }
            found
        }
    }
    LaunchedEffect(hasBlinkingText) {
        sgrBlinkVisible = true
        if (hasBlinkingText) {
            while (true) {
                delay(500L)
                sgrBlinkVisible = !sgrBlinkVisible
            }
        }
    }

    var cursorBlinkVisible by remember { mutableStateOf(true) }
    LaunchedEffect(
        cursorBlink,
        cursorBlinkRateMs,
        isFocused,
        enabled,
        terminalState.cursorRow,
        terminalState.cursorCol,
    ) {
        cursorBlinkVisible = true
        if (cursorBlink && isFocused && enabled) {
            val intervalMs = cursorBlinkRateMs.coerceAtLeast(100L)
            while (true) {
                delay(intervalMs)
                cursorBlinkVisible = !cursorBlinkVisible
            }
        }
    }

    var isHoveringUrl by remember { mutableStateOf(false) }

    // Outer container with terminal background and content padding
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(terminalBackgroundColor)
                .padding(contentPadding),
    ) {
        // Scrollable container with terminal background from color scheme
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .semantics { contentDescription = "Terminal canvas" }
                    .verticalScroll(
                        scrollState,
                        enabled =
                            selectionState is SelectionState.None ||
                                selectionState is SelectionState.CopyModeActive,
                    )
                    .background(terminalBackgroundColor)
                    .pointerHoverIcon(if (isHoveringUrl) PointerIcon.Hand else PointerIcon.Text)
                    // Copy-mode gestures (outer to standard pointerInput so mouse multi-click takes priority)
                    .then(
                        if (isCopyMode) {
                            Modifier.terminalGestures(
                                selectionState = selectionState,
                                terminalCols = terminalCols,
                                allRows = allRows,
                                cellWidth = cellWidth,
                                cellHeight = cellHeight,
                                scrollbackLineCount = scrollbackLineCount,
                                verticalOffset = verticalOffset,
                                onSingleTap = currentOnSingleTap,
                                onStartDraggingStartCursor = currentOnStartDraggingStartCursor,
                                onUpdateStartCursor = currentOnUpdateStartCursor,
                                onFinalizeStartCursor = currentOnFinalizeStartCursor,
                                onStartDraggingEndCursor = currentOnStartDraggingEndCursor,
                                onUpdateEndCursor = currentOnUpdateEndCursor,
                                onFinalizeEndCursor = currentOnFinalizeEndCursorAndCopy,
                                onExitCopyMode = currentOnExitCopyMode,
                            )
                        } else {
                            Modifier
                        },
                    )
                    // Standard mode gestures: long-press touch selection, desktop mouse selection, and tracking
                    .pointerInput(
                        terminalState.mouseTrackingMode,
                        effectiveGestureConfig,
                    ) {
                        val isMouseTracking = terminalState.mouseTrackingMode != MouseTrackingMode.None
                        val clickTracker = MouseClickTracker()
                        if (isMouseTracking) {
                            awaitPointerEventScope {
                                while (true) {
                                    val downEvent = awaitFirstDown(requireUnconsumed = false)
                                    if (downEvent.type == PointerType.Mouse) {
                                        val downButtonsEvent = currentEvent
                                        val isShiftBypass = downButtonsEvent.keyboardModifiers.isShiftPressed
                                        if (isShiftBypass &&
                                            downButtonsEvent.buttons.isPrimaryPressed &&
                                            currentGestureConfig.enableMouseDirectSelection
                                        ) {
                                            val wasSelectionNone = currentSelectionState is SelectionState.None
                                            if (wasSelectionNone ||
                                                currentSelectionState is SelectionState.SelectionComplete
                                            ) {
                                                handleMousePrimarySelectionAndMultiClick(
                                                    downEvent = downEvent,
                                                    clickTracker = clickTracker,
                                                    wasSelectionNone = wasSelectionNone,
                                                    allowSingleClickUrlAndTap = false,
                                                    selController = currentSelectionController,
                                                    cellWidthState = currentCellWidthState,
                                                    cellHeightState = currentCellHeightState,
                                                    verticalOffsetState = currentVerticalOffsetState,
                                                    terminalColsState = currentTerminalColsState,
                                                    terminalState = currentTerminalStateHolder,
                                                    allRowsState = currentAllRowsState,
                                                    gestureConfigState = currentGestureConfigState,
                                                    onRequestFocusOnlyState = currentOnRequestFocusOnlyState,
                                                    onUrlClickState = currentOnUrlClickState,
                                                    onSingleTapState = currentOnSingleTapState,
                                                )
                                            }
                                            continue
                                        } else if (!isShiftBypass && currentSelectionState is SelectionState.None) {
                                            if (currentCellWidth <= 0f ||
                                                currentCellHeight <= 0f ||
                                                currentTotalRows <= 0 ||
                                                currentTerminalCols <= 0
                                            ) {
                                                continue
                                            }
                                            downEvent.consume()
                                            currentOnRequestFocusOnly()
                                            val downPos = downEvent.position
                                            val (downRow, downCol) = TerminalCoordinateConverter.screenToTerminal(
                                                offset = downPos,
                                                cellWidth = currentCellWidth,
                                                cellHeight = currentCellHeight,
                                                scrollbackLineCount = currentScrollbackLineCount,
                                                totalRows = currentTotalRows,
                                                cols = currentTerminalCols,
                                                verticalOffset = currentVerticalOffset,
                                            )
                                            val downVisibleRow = downRow - currentScrollbackLineCount
                                            val button = when {
                                                downButtonsEvent.buttons.isSecondaryPressed -> MouseButton.RIGHT
                                                downButtonsEvent.buttons.isTertiaryPressed -> MouseButton.MIDDLE
                                                else -> MouseButton.LEFT
                                            }
                                            val hasExplicitButtonFlag =
                                                downButtonsEvent.buttons.isPrimaryPressed ||
                                                    downButtonsEvent.buttons.isSecondaryPressed ||
                                                    downButtonsEvent.buttons.isTertiaryPressed
                                            if (downButtonsEvent.buttons.areAnyPressed && !hasExplicitButtonFlag) {
                                                continue
                                            }
                                            val pressSent = downVisibleRow in 0 until currentTerminalState.rows.size
                                            if (pressSent) {
                                                emitPointerMouseEvent(
                                                    onPointerMouseEvent = currentOnPointerMouseEvent,
                                                    onMouseEvent = currentOnMouseEvent,
                                                    type = MouseEvent.Press,
                                                    button = button,
                                                    row = downVisibleRow,
                                                    col = downCol,
                                                    shift = downButtonsEvent.keyboardModifiers.isShiftPressed,
                                                    alt = downButtonsEvent.keyboardModifiers.isAltPressed,
                                                    ctrl = downButtonsEvent.keyboardModifiers.isCtrlPressed,
                                                )
                                            }

                                            var lastRow = downVisibleRow
                                            var lastCol = downCol

                                            while (true) {
                                                val event = awaitPointerEvent()
                                                if (event.type == PointerEventType.Scroll) {
                                                    continue
                                                }
                                                val change = event.changes.firstOrNull { it.id == downEvent.id }
                                                    ?: event.changes.firstOrNull()
                                                val trackedButtonReleased = hasExplicitButtonFlag &&
                                                    when (button) {
                                                        MouseButton.LEFT -> !event.buttons.isPrimaryPressed
                                                        MouseButton.RIGHT -> !event.buttons.isSecondaryPressed
                                                        MouseButton.MIDDLE -> !event.buttons.isTertiaryPressed
                                                        MouseButton.NONE -> true
                                                    }
                                                if (change == null || !change.pressed || trackedButtonReleased) {
                                                    if (pressSent && currentTerminalState.rows.isNotEmpty()) {
                                                        val maxVisibleRow =
                                                            (currentTerminalState.rows.size - 1).coerceAtLeast(0)
                                                        val releaseRow = lastRow.coerceIn(0, maxVisibleRow)
                                                        emitPointerMouseEvent(
                                                            onPointerMouseEvent = currentOnPointerMouseEvent,
                                                            onMouseEvent = currentOnMouseEvent,
                                                            type = MouseEvent.Release,
                                                            button = button,
                                                            row = releaseRow,
                                                            col = lastCol,
                                                            shift = event.keyboardModifiers.isShiftPressed,
                                                            alt = event.keyboardModifiers.isAltPressed,
                                                            ctrl = event.keyboardModifiers.isCtrlPressed,
                                                        )
                                                    }
                                                    change?.consume()
                                                    break
                                                }

                                                if (currentCellWidth > 0f &&
                                                    currentCellHeight > 0f &&
                                                    currentTotalRows > 0 &&
                                                    currentTerminalCols > 0 &&
                                                    currentTerminalState.rows.isNotEmpty()
                                                ) {
                                                    val (curRow, curCol) =
                                                        TerminalCoordinateConverter.screenToTerminal(
                                                            offset = change.position,
                                                            cellWidth = currentCellWidth,
                                                            cellHeight = currentCellHeight,
                                                            scrollbackLineCount = currentScrollbackLineCount,
                                                            totalRows = currentTotalRows,
                                                            cols = currentTerminalCols,
                                                            verticalOffset = currentVerticalOffset,
                                                        )
                                                    val maxVisibleRow =
                                                        (currentTerminalState.rows.size - 1).coerceAtLeast(0)
                                                    val curVisibleRow =
                                                        (curRow - currentScrollbackLineCount).coerceIn(0, maxVisibleRow)

                                                    if (currentTerminalState.mouseTrackingMode !=
                                                        MouseTrackingMode.Click
                                                    ) {
                                                        if (curVisibleRow != lastRow || curCol != lastCol) {
                                                            emitPointerMouseEvent(
                                                                onPointerMouseEvent = currentOnPointerMouseEvent,
                                                                onMouseEvent = currentOnMouseEvent,
                                                                type = MouseEvent.Drag,
                                                                button = button,
                                                                row = curVisibleRow,
                                                                col = curCol,
                                                                shift = event.keyboardModifiers.isShiftPressed,
                                                                alt = event.keyboardModifiers.isAltPressed,
                                                                ctrl = event.keyboardModifiers.isCtrlPressed,
                                                            )
                                                            lastRow = curVisibleRow
                                                            lastCol = curCol
                                                        }
                                                    }
                                                }
                                                change.consume()
                                            }
                                            continue
                                        } else {
                                            continue
                                        }
                                    }

                                    if (currentSelectionState !is SelectionState.None) {
                                        continue
                                    }
                                    val downPos = downEvent.position
                                    val (downRow, downCol) = TerminalCoordinateConverter.screenToTerminal(
                                        offset = downPos,
                                        cellWidth = currentCellWidth,
                                        cellHeight = currentCellHeight,
                                        scrollbackLineCount = currentScrollbackLineCount,
                                        totalRows = currentTotalRows,
                                        cols = currentTerminalCols,
                                        verticalOffset = currentVerticalOffset,
                                    )
                                    val downVisibleRow = downRow - currentScrollbackLineCount

                                    if (effectiveGestureConfig.touchScrollSendsWheelOnly) {
                                        val selController = currentSelectionController
                                        var isScrolling = false
                                        var accumulatedDy = 0f
                                        var lastOffsetY = downPos.y
                                        var tapCompleted = false

                                        val timeoutResult =
                                            withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                                while (true) {
                                                    val event = awaitPointerEvent()
                                                    val change = event.changes.firstOrNull { it.id == downEvent.id }
                                                        ?: event.changes.firstOrNull()
                                                    if (change == null || !change.pressed) {
                                                        // Released before longPressTimeoutMillis -> Tap
                                                        if (downVisibleRow in 0 until currentTerminalState.rows.size) {
                                                            currentOnMouseEvent(
                                                                MouseEvent.Press,
                                                                downVisibleRow,
                                                                downCol,
                                                            )
                                                            currentOnMouseEvent(
                                                                MouseEvent.Release,
                                                                downVisibleRow,
                                                                downCol,
                                                            )
                                                        }
                                                        tapCompleted = true
                                                        return@withTimeoutOrNull false
                                                    }
                                                    val distance = (change.position - downPos).getDistance()
                                                    if (distance > viewConfiguration.touchSlop) {
                                                        isScrolling = true
                                                        val deltaY = change.position.y - lastOffsetY
                                                        lastOffsetY = change.position.y
                                                        accumulatedDy += deltaY
                                                        change.consume()
                                                        return@withTimeoutOrNull true
                                                    }
                                                }
                                                @Suppress("UNREACHABLE_CODE")
                                                false
                                            }

                                        if (tapCompleted) {
                                            continue
                                        }

                                        if (timeoutResult == null && !isScrolling) {
                                            // Long press timeout elapsed within touchSlop -> Direct Touch Selection
                                            // Note: downPos and change.position are already translated by verticalScroll
                                            val (startCol, startRow) = pixelToCellCoordinates(
                                                pixelX = downPos.x,
                                                pixelY = downPos.y,
                                                scrollOffset = 0f,
                                                cellWidth = currentCellWidth,
                                                cellHeight = currentCellHeight,
                                                verticalOffset = currentVerticalOffset,
                                                cols = currentTerminalCols,
                                                visibleRows = currentTerminalState.rows.size,
                                                scrollbackSize = currentTerminalState.scrollback.size,
                                            )
                                            selController.onStartDirectTouchSelection(startRow, startCol)

                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull { it.id == downEvent.id }
                                                    ?: event.changes.firstOrNull()
                                                if (change == null || !change.pressed) break
                                                val (col, row) = pixelToCellCoordinates(
                                                    pixelX = change.position.x,
                                                    pixelY = change.position.y,
                                                    scrollOffset = 0f,
                                                    cellWidth = currentCellWidth,
                                                    cellHeight = currentCellHeight,
                                                    verticalOffset = currentVerticalOffset,
                                                    cols = currentTerminalCols,
                                                    visibleRows = currentTerminalState.rows.size,
                                                    scrollbackSize = currentTerminalState.scrollback.size,
                                                )
                                                selController.onUpdateEndCursor(row, col)
                                                change.consume()
                                            }
                                            selController.onFinalizeEndCursorAndCopy()
                                            continue
                                        }

                                        // Wheel scroll loop
                                        if (isScrolling) {
                                            val threshold = currentCellHeight.coerceAtLeast(10f)
                                            val initialWheelStep = consumeWheelSteps(accumulatedDy, threshold)
                                            accumulatedDy = initialWheelStep.remainingDeltaY
                                            repeat(initialWheelStep.wheelUpSteps) {
                                                currentOnMouseEvent(MouseEvent.WheelUp, downVisibleRow, downCol)
                                            }
                                            repeat(initialWheelStep.wheelDownSteps) {
                                                currentOnMouseEvent(MouseEvent.WheelDown, downVisibleRow, downCol)
                                            }

                                            while (true) {
                                                val event = awaitPointerEvent()
                                                val change = event.changes.firstOrNull { it.id == downEvent.id }
                                                    ?: event.changes.firstOrNull()
                                                if (change == null || !change.pressed) break
                                                val deltaY = change.position.y - lastOffsetY
                                                lastOffsetY = change.position.y
                                                accumulatedDy += deltaY

                                                val (curRow, curCol) = TerminalCoordinateConverter.screenToTerminal(
                                                    offset = change.position,
                                                    cellWidth = currentCellWidth,
                                                    cellHeight = currentCellHeight,
                                                    scrollbackLineCount = currentScrollbackLineCount,
                                                    totalRows = currentTotalRows,
                                                    cols = currentTerminalCols,
                                                    verticalOffset = currentVerticalOffset,
                                                )
                                                val curVisibleRow = curRow - currentScrollbackLineCount

                                                val wheelStep = consumeWheelSteps(accumulatedDy, threshold)
                                                accumulatedDy = wheelStep.remainingDeltaY
                                                repeat(wheelStep.wheelUpSteps) {
                                                    currentOnMouseEvent(MouseEvent.WheelUp, curVisibleRow, curCol)
                                                }
                                                repeat(wheelStep.wheelDownSteps) {
                                                    currentOnMouseEvent(MouseEvent.WheelDown, curVisibleRow, curCol)
                                                }
                                                change.consume()
                                            }
                                        }
                                    } else {
                                        // Not touchScrollSendsWheelOnly (standard mouse tracking mode)
                                        var lastRow = downVisibleRow
                                        var lastCol = downCol
                                        var startOffsetY = downPos.y
                                        var accumulatedDeltaY = 0f
                                        val threshold = currentCellHeight.coerceAtLeast(10f)

                                        if (downVisibleRow in 0 until currentTerminalState.rows.size) {
                                            currentOnMouseEvent(MouseEvent.Press, downVisibleRow, downCol)
                                        }

                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == downEvent.id }
                                                ?: event.changes.firstOrNull()
                                            if (change == null || !change.pressed) {
                                                if (lastRow in 0 until currentTerminalState.rows.size) {
                                                    currentOnMouseEvent(MouseEvent.Release, lastRow, lastCol)
                                                }
                                                break
                                            }

                                            val deltaY = change.position.y - startOffsetY
                                            startOffsetY = change.position.y
                                            accumulatedDeltaY += deltaY

                                            val (curRow, curCol) = TerminalCoordinateConverter.screenToTerminal(
                                                offset = change.position,
                                                cellWidth = currentCellWidth,
                                                cellHeight = currentCellHeight,
                                                scrollbackLineCount = currentScrollbackLineCount,
                                                totalRows = currentTotalRows,
                                                cols = currentTerminalCols,
                                                verticalOffset = currentVerticalOffset,
                                            )
                                            val curVisibleRow = curRow - currentScrollbackLineCount

                                            val wheelStep = consumeWheelSteps(accumulatedDeltaY, threshold)
                                            accumulatedDeltaY = wheelStep.remainingDeltaY
                                            repeat(wheelStep.wheelUpSteps) {
                                                currentOnMouseEvent(MouseEvent.WheelUp, curVisibleRow, curCol)
                                            }
                                            repeat(wheelStep.wheelDownSteps) {
                                                currentOnMouseEvent(MouseEvent.WheelDown, curVisibleRow, curCol)
                                            }

                                            if (currentTerminalState.mouseTrackingMode != MouseTrackingMode.Click) {
                                                if (curVisibleRow != lastRow || curCol != lastCol) {
                                                    currentOnMouseEvent(MouseEvent.Drag, curVisibleRow, curCol)
                                                    lastRow = curVisibleRow
                                                    lastCol = curCol
                                                }
                                            }
                                            change.consume()
                                        }
                                    }
                                }
                            }
                        } else {
                            // MouseTrackingMode.None
                            val selController = currentSelectionController
                            awaitPointerEventScope {
                                while (true) {
                                    val downEvent = awaitFirstDown(requireUnconsumed = false)
                                    if (downEvent.type == PointerType.Mouse) {
                                        val downButtonsEvent = currentEvent
                                        if (!downButtonsEvent.buttons.isPrimaryPressed) {
                                            // Do not consume or focus-steal; bubble right/middle clicks to parent modifiers
                                            continue
                                        }
                                        val wasSelectionNone = currentSelectionState is SelectionState.None
                                        if (!wasSelectionNone &&
                                            currentSelectionState !is SelectionState.SelectionComplete
                                        ) {
                                            continue
                                        }
                                        if (currentGestureConfig.enableMouseDirectSelection) {
                                            handleMousePrimarySelectionAndMultiClick(
                                                downEvent = downEvent,
                                                clickTracker = clickTracker,
                                                wasSelectionNone = wasSelectionNone,
                                                allowSingleClickUrlAndTap = true,
                                                selController = selController,
                                                cellWidthState = currentCellWidthState,
                                                cellHeightState = currentCellHeightState,
                                                verticalOffsetState = currentVerticalOffsetState,
                                                terminalColsState = currentTerminalColsState,
                                                terminalState = currentTerminalStateHolder,
                                                allRowsState = currentAllRowsState,
                                                gestureConfigState = currentGestureConfigState,
                                                onRequestFocusOnlyState = currentOnRequestFocusOnlyState,
                                                onUrlClickState = currentOnUrlClickState,
                                                onSingleTapState = currentOnSingleTapState,
                                            )
                                            continue
                                        } else if (!wasSelectionNone) {
                                            continue
                                        }
                                    } else if (currentSelectionState !is SelectionState.None) {
                                        continue
                                    }

                                    val downPos = downEvent.position
                                    val isMousePointer = downEvent.type == PointerType.Mouse
                                    var isMovedBeyondSlop = false
                                    var tapCompleted = false

                                    val timeoutResult = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == downEvent.id }
                                                ?: event.changes.firstOrNull()
                                            if (change == null || !change.pressed) {
                                                // Pointer released before longPressTimeoutMillis -> Tap
                                                if (isMousePointer) {
                                                    currentOnRequestFocusOnly()
                                                } else {
                                                    currentOnRequestFocus()
                                                }
                                                val (row, col) = TerminalCoordinateConverter.screenToTerminal(
                                                    offset = downPos,
                                                    cellWidth = currentCellWidth,
                                                    cellHeight = currentCellHeight,
                                                    scrollbackLineCount = currentScrollbackLineCount,
                                                    totalRows = currentTotalRows,
                                                    cols = currentTerminalCols,
                                                    verticalOffset = currentVerticalOffset,
                                                )
                                                if (currentGestureConfig.enableUrlClick) {
                                                    val clickedRowData = currentAllRows.getOrNull(row)
                                                    if (clickedRowData != null) {
                                                        val ranges = ScreenBuffer.getUrlRanges(clickedRowData)
                                                        val clickedRange = ranges.find { range ->
                                                            col >= range.startCol && col < range.endCol
                                                        }
                                                        if (clickedRange != null) {
                                                            val url = ScreenBuffer.extractUrl(
                                                                clickedRowData,
                                                                clickedRange
                                                            )
                                                            currentOnUrlClick(url)
                                                        }
                                                    }
                                                }
                                                currentOnSingleTap(row, col)
                                                tapCompleted = true
                                                return@withTimeoutOrNull false
                                            }
                                            val distance = (change.position - downPos).getDistance()
                                            if (distance > viewConfiguration.touchSlop) {
                                                isMovedBeyondSlop = true
                                                return@withTimeoutOrNull true
                                            }
                                        }
                                        @Suppress("UNREACHABLE_CODE")
                                        false
                                    }

                                    if (tapCompleted) {
                                        continue
                                    }

                                    if (timeoutResult == null && !isMovedBeyondSlop) {
                                        // Held for longPressTimeoutMillis within touchSlop -> Direct selection
                                        if (isMousePointer) {
                                            currentOnRequestFocusOnly()
                                        } else {
                                            currentOnRequestFocus()
                                        }
                                        val (startCol, startRow) = pixelToCellCoordinates(
                                            pixelX = downPos.x,
                                            pixelY = downPos.y,
                                            scrollOffset = 0f,
                                            cellWidth = currentCellWidth,
                                            cellHeight = currentCellHeight,
                                            verticalOffset = currentVerticalOffset,
                                            cols = currentTerminalCols,
                                            visibleRows = currentTerminalState.rows.size,
                                            scrollbackSize = currentTerminalState.scrollback.size,
                                        )
                                        currentOnLongPress(downPos, startRow, startCol)
                                        selController.onStartDirectTouchSelection(startRow, startCol)

                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == downEvent.id }
                                                ?: event.changes.firstOrNull()
                                            if (change == null || !change.pressed) break
                                            val (col, row) = pixelToCellCoordinates(
                                                pixelX = change.position.x,
                                                pixelY = change.position.y,
                                                scrollOffset = 0f,
                                                cellWidth = currentCellWidth,
                                                cellHeight = currentCellHeight,
                                                verticalOffset = currentVerticalOffset,
                                                cols = currentTerminalCols,
                                                visibleRows = currentTerminalState.rows.size,
                                                scrollbackSize = currentTerminalState.scrollback.size,
                                            )
                                            selController.onUpdateEndCursor(row, col)
                                            change.consume()
                                        }
                                        selController.onFinalizeEndCursorAndCopy()
                                    }
                                }
                            }
                        }
                    }
                    // Mouse wheel forwarding when terminal mouse tracking is active
                    .pointerInput(
                        terminalState.mouseTrackingMode,
                        effectiveGestureConfig,
                    ) {
                        if (terminalState.mouseTrackingMode == MouseTrackingMode.None) {
                            return@pointerInput
                        }
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.type != PointerEventType.Scroll) continue
                                if (currentSelectionState !is SelectionState.None) continue
                                if (event.keyboardModifiers.isCtrlPressed) continue
                                val change = event.changes.firstOrNull() ?: continue
                                if (currentTerminalState.rows.isEmpty() ||
                                    currentCellWidth <= 0f ||
                                    currentCellHeight <= 0f ||
                                    currentTotalRows <= 0 ||
                                    currentTerminalCols <= 0
                                ) {
                                    continue
                                }
                                val resolved = resolveMouseWheelSteps(
                                    scrollDeltaY = change.scrollDelta.y,
                                    wheelScrollMultiplier = currentGestureConfig.wheelScrollMultiplier,
                                    linesPerStep = currentGestureConfig.mouseWheelLinesPerStep,
                                ) ?: continue
                                val (row, col) = TerminalCoordinateConverter.screenToTerminal(
                                    offset = change.position,
                                    cellWidth = currentCellWidth,
                                    cellHeight = currentCellHeight,
                                    scrollbackLineCount = currentScrollbackLineCount,
                                    totalRows = currentTotalRows,
                                    cols = currentTerminalCols,
                                    verticalOffset = currentVerticalOffset,
                                )
                                val maxVisibleRow = (currentTerminalState.rows.size - 1).coerceAtLeast(0)
                                val visibleRow = (row - currentScrollbackLineCount).coerceIn(0, maxVisibleRow)
                                val (wheelType, steps) = resolved
                                val shift = event.keyboardModifiers.isShiftPressed
                                val alt = event.keyboardModifiers.isAltPressed
                                val ctrl = event.keyboardModifiers.isCtrlPressed
                                repeat(steps) {
                                    emitPointerMouseEvent(
                                        onPointerMouseEvent = currentOnPointerMouseEvent,
                                        onMouseEvent = currentOnMouseEvent,
                                        type = wheelType,
                                        button = MouseButton.NONE,
                                        row = visibleRow,
                                        col = col,
                                        shift = shift,
                                        alt = alt,
                                        ctrl = ctrl,
                                    )
                                }
                                change.consume()
                            }
                        }
                    }
                    // Mouse hover URL detection for Hand/Text pointer icon
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            var lastHoverRow = -1
                            var cachedRowData: Array<TerminalCell>? = null
                            var cachedRanges: List<UrlRange> = emptyList()
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                when (event.type) {
                                    PointerEventType.Move, PointerEventType.Enter -> {
                                        val change = event.changes.firstOrNull()
                                        if (change != null &&
                                            change.type == PointerType.Mouse &&
                                            currentGestureConfig.enableUrlClick
                                        ) {
                                            if (currentCellWidth > 0f &&
                                                currentCellHeight > 0f &&
                                                currentTotalRows > 0 &&
                                                currentTerminalCols > 0
                                            ) {
                                                val (row, col) = TerminalCoordinateConverter.screenToTerminal(
                                                    offset = change.position,
                                                    cellWidth = currentCellWidth,
                                                    cellHeight = currentCellHeight,
                                                    scrollbackLineCount = currentScrollbackLineCount,
                                                    totalRows = currentTotalRows,
                                                    cols = currentTerminalCols,
                                                    verticalOffset = currentVerticalOffset,
                                                )
                                                val rowData = currentAllRows.getOrNull(row)
                                                if (rowData != null) {
                                                    if (row != lastHoverRow || rowData !== cachedRowData) {
                                                        lastHoverRow = row
                                                        cachedRowData = rowData
                                                        cachedRanges = ScreenBuffer.getUrlRanges(rowData)
                                                    }
                                                    var hovering = false
                                                    for (i in 0 until cachedRanges.size) {
                                                        val range = cachedRanges[i]
                                                        if (col >= range.startCol && col < range.endCol) {
                                                            hovering = true
                                                            break
                                                        }
                                                    }
                                                    if (isHoveringUrl != hovering) {
                                                        isHoveringUrl = hovering
                                                    }
                                                } else if (isHoveringUrl) {
                                                    isHoveringUrl = false
                                                }
                                            }
                                        } else if (isHoveringUrl) {
                                            isHoveringUrl = false
                                        }
                                    }
                                    PointerEventType.Exit -> {
                                        lastHoverRow = -1
                                        cachedRowData = null
                                        cachedRanges = emptyList()
                                        if (isHoveringUrl) {
                                            isHoveringUrl = false
                                        }
                                    }
                                }
                            }
                        }
                    },
        ) {
            val imageBitmapCache = remember { LinkedHashMap<Int, Pair<Long, ImageBitmap>>() }
            for ((id, img) in terminalState.images) {
                val cached = imageBitmapCache[id]
                if (cached == null || cached.first != img.version) {
                    val bmp = createTerminalImageBitmap(img)
                    if (bmp != null) {
                        imageBitmapCache[id] = Pair(img.version, bmp)
                    }
                }
            }
            val cacheIterator = imageBitmapCache.entries.iterator()
            while (cacheIterator.hasNext()) {
                val entry = cacheIterator.next()
                if (!terminalState.images.containsKey(entry.key)) {
                    cacheIterator.remove()
                }
            }
            while (imageBitmapCache.size > 128) {
                val oldestKey = imageBitmapCache.keys.first()
                imageBitmapCache.remove(oldestKey)
            }

            val curlyUnderlinePath = remember { Path() }

            // Terminal canvas rendering
            Canvas(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(totalHeight),
            ) {
                val resolvedViewportHeight = if (viewportHeightPx > 0f) {
                    viewportHeightPx
                } else if (scrollState.viewportSize > 0) {
                    scrollState.viewportSize.toFloat()
                } else {
                    val totalHeightPx = totalHeight.toPx()
                    (totalHeightPx - scrollState.maxValue).coerceAtLeast(cellHeight)
                }

                val visibleRowRange = calculateVisibleRowRange(
                    scrollOffset = scrollState.value.toFloat(),
                    viewportHeight = resolvedViewportHeight,
                    cellHeight = cellHeight,
                    totalRows = allRows.size,
                    overscanRows = 1,
                )

                val verticalOffsetCanvas = 0f
                val placements = terminalState.imagePlacements
                val hasPlacements = placements.isNotEmpty()
                val vFirst = visibleRowRange.first
                val vLast = visibleRowRange.last
                val isVisibleRangeValid = !visibleRowRange.isEmpty()

                // Pass 1: zIndex < -1_073_741_824 (before cell background rects)
                if (hasPlacements && isVisibleRangeValid) {
                    for (i in 0 until placements.size) {
                        val p = placements[i]
                        if (p.isVirtual || p.zIndex >= -1_073_741_824) continue
                        if (p.anchorLine + p.rows - 1 < vFirst || p.anchorLine > vLast) continue
                        val bitmap = imageBitmapCache[p.imageId]?.second ?: continue
                        drawKittyPlacement(p, bitmap, cellWidth, cellHeight)
                    }
                }

                for (rowIndex in visibleRowRange) {
                    val row = allRows.getOrNull(rowIndex) ?: continue
                    val y = rowIndex * cellHeight + verticalOffsetCanvas

                    // Get render data from cache (or calculate)
                    val cachedData = renderBatchCache[row] ?: run {
                        batchListBuilder.clear()
                        calculateBatches(row, stringBuilder, batchListBuilder)
                        for (i in 0 until batchListBuilder.size) {
                            resolveBatchColors(
                                batchListBuilder[i],
                                ansiColors,
                                baseTextStyle,
                                terminalBackgroundColor,
                                colorScheme,
                                isDark,
                                terminalState.dynamicPaletteOverrides,
                            )
                        }

                        val urls = ScreenBuffer.getUrlRanges(row)
                        RowRenderData(batchListBuilder.toList(), urls).also {
                            if (renderBatchCache.size >= batchCacheCap) {
                                val oldestKey = renderBatchCache.keys.firstOrNull()
                                if (oldestKey != null) {
                                    renderBatchCache.remove(oldestKey)
                                }
                            }
                            renderBatchCache[row] = it
                        }
                    }

                    for (i in 0 until cachedData.urls.size) {
                        val range = cachedData.urls[i]
                        val startX = range.startCol * cellWidth
                        val endX = range.endCol * cellWidth
                        val underlineY = y + cellHeight - 2f

                        drawLine(
                            color = Color(0xFF448AFF),
                            start = Offset(startX, underlineY),
                            end = Offset(endX, underlineY),
                            strokeWidth = 2f,
                        )
                    }

                    for (i in 0 until cachedData.batches.size) {
                        val batch = cachedData.batches[i]
                        val x = batch.startCol * cellWidth
                        val batchWidth = batch.length * cellWidth

                        // Draw Background
                        val bgColor = batch.resolvedBg
                        // Optimization: Avoid overdraw if the batch background matches the terminal background
                        if (bgColor != Color.Transparent &&
                            bgColor != terminalBackgroundColor &&
                            bgColor != Color.Unspecified
                        ) {
                            drawRect(
                                color = bgColor,
                                topLeft = Offset(x, y),
                                size = androidx.compose.ui.geometry.Size(batchWidth, cellHeight),
                            )
                        }
                    }

                    // Draw Kitty Unicode placeholders (U=1, U+10EEEE)
                    if (terminalState.images.isNotEmpty()) {
                        var prevWasPlaceholder = false
                        var prevRowIdx = -1
                        var prevColIdx = -1
                        var prevImageId = -1
                        var prevPlacementId = -1

                        for (col in 0 until row.size) {
                            val cell = row[col]
                            if (cell.codepoint != KITTY_PLACEHOLDER_CODEPOINT) {
                                prevWasPlaceholder = false
                                prevRowIdx = -1
                                prevColIdx = -1
                                prevImageId = -1
                                prevPlacementId = -1
                                continue
                            }

                            val imageId = KittyUnicodePlaceholders.resolveImageId(
                                cell.foregroundColor,
                                cell.kittyPlaceholderInfo,
                            )
                            val placementId = KittyUnicodePlaceholders.resolvePlacementId(cell.underlineColor)

                            val infoRow = KittyUnicodePlaceholders.getRowIndex(cell.kittyPlaceholderInfo)
                            val curRowIdx = if (infoRow >= 0) {
                                infoRow
                            } else if (prevWasPlaceholder) {
                                prevRowIdx
                            } else {
                                0
                            }

                            val infoCol = KittyUnicodePlaceholders.getColIndex(cell.kittyPlaceholderInfo)
                            val curColIdx = if (infoCol >= 0) {
                                infoCol
                            } else if (
                                prevWasPlaceholder &&
                                prevImageId == imageId &&
                                prevPlacementId == placementId
                            ) {
                                prevColIdx + 1
                            } else {
                                0
                            }

                            prevWasPlaceholder = true
                            prevRowIdx = curRowIdx
                            prevColIdx = curColIdx
                            prevImageId = imageId
                            prevPlacementId = placementId

                            val image = terminalState.images[imageId] ?: continue
                            val bitmap = imageBitmapCache[imageId]?.second ?: continue

                            // Look up matching virtual placement
                            var matchingPlacement: TerminalImagePlacement? = null
                            for (pIdx in 0 until placements.size) {
                                val p = placements[pIdx]
                                if (p.isVirtual &&
                                    p.imageId == imageId &&
                                    (placementId == 0 || p.placementId == placementId)
                                ) {
                                    matchingPlacement = p
                                    break
                                }
                            }

                            val cW = cellWidth.toInt().coerceAtLeast(1)
                            val cH = cellHeight.toInt().coerceAtLeast(1)
                            val totalCols =
                                (matchingPlacement?.cols ?: ((image.widthPx + cW - 1) / cW)).coerceAtLeast(1)
                            val totalRows =
                                (matchingPlacement?.rows ?: ((image.heightPx + cH - 1) / cH)).coerceAtLeast(1)

                            if (curColIdx >= totalCols || curRowIdx >= totalRows) continue

                            val baseSrcX = matchingPlacement?.srcX?.coerceIn(0, bitmap.width) ?: 0
                            val baseSrcY = matchingPlacement?.srcY?.coerceIn(0, bitmap.height) ?: 0
                            val effSrcW = (
                                if (matchingPlacement != null && matchingPlacement.srcWidth > 0) {
                                    matchingPlacement.srcWidth
                                } else {
                                    bitmap.width - baseSrcX
                                }
                            ).coerceIn(0, bitmap.width - baseSrcX)
                            val effSrcH = (
                                if (matchingPlacement != null && matchingPlacement.srcHeight > 0) {
                                    matchingPlacement.srcHeight
                                } else {
                                    bitmap.height - baseSrcY
                                }
                            ).coerceIn(0, bitmap.height - baseSrcY)

                            if (effSrcW <= 0 || effSrcH <= 0) continue

                            val sliceSrcX = baseSrcX + (curColIdx * effSrcW) / totalCols
                            val sliceSrcY = baseSrcY + (curRowIdx * effSrcH) / totalRows
                            val nextSliceSrcX = baseSrcX + ((curColIdx + 1) * effSrcW) / totalCols
                            val nextSliceSrcY = baseSrcY + ((curRowIdx + 1) * effSrcH) / totalRows

                            val sliceSrcW = (nextSliceSrcX - sliceSrcX).coerceAtLeast(1)
                            val sliceSrcH = (nextSliceSrcY - sliceSrcY).coerceAtLeast(1)

                            val finalSrcX = sliceSrcX.coerceIn(0, bitmap.width)
                            val finalSrcY = sliceSrcY.coerceIn(0, bitmap.height)
                            val finalSrcW = sliceSrcW.coerceIn(1, bitmap.width - finalSrcX)
                            val finalSrcH = sliceSrcH.coerceIn(1, bitmap.height - finalSrcY)

                            val dstX = (col * cellWidth).toInt()
                            val dstY = y.toInt()
                            val dstW = cellWidth.toInt().coerceAtLeast(1)
                            val dstH = cellHeight.toInt().coerceAtLeast(1)

                            drawImage(
                                image = bitmap,
                                srcOffset = IntOffset(finalSrcX, finalSrcY),
                                srcSize = IntSize(finalSrcW, finalSrcH),
                                dstOffset = IntOffset(dstX, dstY),
                                dstSize = IntSize(dstW, dstH),
                            )
                        }
                    }
                }

                // Pass 2: -1_073_741_824 <= zIndex < 0 (after cell background rects, before text glyphs)
                if (hasPlacements && isVisibleRangeValid) {
                    for (i in 0 until placements.size) {
                        val p = placements[i]
                        if (p.isVirtual || p.zIndex < -1_073_741_824 || p.zIndex >= 0) continue
                        if (p.anchorLine + p.rows - 1 < vFirst || p.anchorLine > vLast) continue
                        val bitmap = imageBitmapCache[p.imageId]?.second ?: continue
                        drawKittyPlacement(p, bitmap, cellWidth, cellHeight)
                    }
                }

                for (rowIndex in visibleRowRange) {
                    val row = allRows.getOrNull(rowIndex) ?: continue
                    val y = rowIndex * cellHeight + verticalOffsetCanvas
                    val cachedData = renderBatchCache[row] ?: continue

                    for (i in 0 until cachedData.batches.size) {
                        val batch = cachedData.batches[i]
                        val x = batch.startCol * cellWidth
                        val batchWidth = batch.length * cellWidth

                        // Draw Text
                        if (batch.text.isNotEmpty() && (!batch.blink || sgrBlinkVisible)) {
                            val textStyle =
                                if (batch.fgColor === TerminalColor.Default &&
                                    !batch.bold &&
                                    !batch.italic &&
                                    !batch.dim &&
                                    !batch.underline &&
                                    !batch.reverse &&
                                    !batch.strikethrough &&
                                    !batch.conceal
                                ) {
                                    baseTextStyle
                                } else {
                                    val decorations = mutableListOf<TextDecoration>()
                                    if (batch.underline &&
                                        batch.underlineStyle == UnderlineStyle.SINGLE &&
                                        batch.underlineColor === TerminalColor.Default
                                    ) {
                                        decorations.add(TextDecoration.Underline)
                                    }
                                    if (batch.strikethrough) decorations.add(TextDecoration.LineThrough)
                                    val textDecoration =
                                        if (decorations.isNotEmpty()) TextDecoration.combine(decorations) else null

                                    baseTextStyle.copy(
                                        color = if (batch.conceal) Color.Transparent else batch.resolvedFg,
                                        fontWeight = if (batch.bold) FontWeight.Bold else FontWeight.Normal,
                                        fontStyle = if (batch.italic) FontStyle.Italic else FontStyle.Normal,
                                        textDecoration = textDecoration,
                                    )
                                }

                            // Optimization: Cache TextLayoutResult for each column to avoid expensive measurement on every frame
                            val layoutResults = batch.charLayoutResults ?: run {
                                val results = arrayOfNulls<TextLayoutResult>(batch.length)
                                var charIdx = 0
                                var colIdx = 0
                                val textLen = batch.text.length
                                while (colIdx < batch.length && charIdx < textLen) {
                                    val c = batch.text[charIdx]
                                    val hasLow =
                                        c.isHighSurrogate() &&
                                            charIdx + 1 < textLen &&
                                            batch.text[charIdx + 1].isLowSurrogate()
                                    val isPlaceholder =
                                        hasLow && c == '\uDBFB' && batch.text[charIdx + 1] == '\uDEEE'
                                    val isBox = !hasLow && c.code in 0x2500..0x257F
                                    val isBlock = !hasLow && c.code in 0x2580..0x259F
                                    if (!isBox && !isBlock && !isPlaceholder && c != ' ') {
                                        val glyphText =
                                            if (hasLow) batch.text.substring(charIdx, charIdx + 2) else c.toString()
                                        results[colIdx] = textMeasurer.measure(
                                            text = glyphText,
                                            style = textStyle,
                                        )
                                    }
                                    charIdx += if (hasLow) 2 else 1
                                    colIdx++
                                }
                                batch.charLayoutResults = results
                                results
                            }

                            // Draw each character at its exact grid offset
                            val textColor = if (batch.conceal) Color.Transparent else batch.resolvedFg
                            val strokeWidthLight = 1.dp.toPx()
                            val strokeWidthHeavy = 2.5.dp.toPx()

                            var charIdx = 0
                            var colIdx = 0
                            val textLen = batch.text.length
                            while (colIdx < batch.length && charIdx < textLen) {
                                val c = batch.text[charIdx]
                                val hasLow =
                                    c.isHighSurrogate() &&
                                        charIdx + 1 < textLen &&
                                        batch.text[charIdx + 1].isLowSurrogate()
                                val isPlaceholder =
                                    hasLow && c == '\uDBFB' && batch.text[charIdx + 1] == '\uDEEE'
                                val charX = x + colIdx * cellWidth

                                val isBox = !hasLow && c.code in 0x2500..0x257F
                                val isBlock = !hasLow && c.code in 0x2580..0x259F

                                if (isBox) {
                                    drawBoxDrawing(
                                        c,
                                        charX,
                                        y,
                                        cellWidth,
                                        cellHeight,
                                        textColor,
                                        strokeWidthLight,
                                        strokeWidthHeavy,
                                    )
                                } else if (isBlock) {
                                    drawBlockElement(c, charX, y, cellWidth, cellHeight, textColor)
                                } else if (isPlaceholder) {
                                    // Skip placeholder glyph so no tofu is drawn
                                } else if (c != ' ') {
                                    val charLayout = layoutResults.getOrNull(colIdx)
                                    if (charLayout != null) {
                                        drawText(
                                            textLayoutResult = charLayout,
                                            topLeft = Offset(charX, y),
                                        )
                                    }
                                }
                                charIdx += if (hasLow) 2 else 1
                                colIdx++
                            }
                        }

                        // Draw styled underline
                        if (batch.underline &&
                            (
                                batch.underlineStyle != UnderlineStyle.SINGLE ||
                                    batch.underlineColor !== TerminalColor.Default
                            ) &&
                            !batch.conceal
                        ) {
                            val ulY = y + cellHeight - 2f
                            val ulColor = batch.resolvedUnderlineColor
                            when (batch.underlineStyle) {
                                UnderlineStyle.NONE -> {}
                                UnderlineStyle.SINGLE -> {
                                    drawLine(
                                        color = ulColor,
                                        start = Offset(x, ulY),
                                        end = Offset(x + batchWidth, ulY),
                                        strokeWidth = 1.5f,
                                    )
                                }
                                UnderlineStyle.DOUBLE -> {
                                    drawLine(
                                        color = ulColor,
                                        start = Offset(x, ulY - 2f),
                                        end = Offset(x + batchWidth, ulY - 2f),
                                        strokeWidth = 1f,
                                    )
                                    drawLine(
                                        color = ulColor,
                                        start = Offset(x, ulY),
                                        end = Offset(x + batchWidth, ulY),
                                        strokeWidth = 1f,
                                    )
                                }
                                UnderlineStyle.DOTTED -> {
                                    var segX = x
                                    val endX = x + batchWidth
                                    while (segX < endX) {
                                        val segEnd = minOf(segX + 2f, endX)
                                        drawLine(
                                            color = ulColor,
                                            start = Offset(segX, ulY),
                                            end = Offset(segEnd, ulY),
                                            strokeWidth = 1.5f,
                                        )
                                        segX += 4f
                                    }
                                }
                                UnderlineStyle.DASHED -> {
                                    var dashX = x
                                    val endX = x + batchWidth
                                    while (dashX < endX) {
                                        val dashEnd = minOf(dashX + 5f, endX)
                                        drawLine(
                                            color = ulColor,
                                            start = Offset(dashX, ulY),
                                            end = Offset(dashEnd, ulY),
                                            strokeWidth = 1.5f,
                                        )
                                        dashX += 8f
                                    }
                                }
                                UnderlineStyle.CURLY -> {
                                    curlyUnderlinePath.reset()
                                    curlyUnderlinePath.moveTo(x, ulY - 1f)
                                    val endX = x + batchWidth
                                    var currX = x
                                    var waveUp = true
                                    while (currX < endX) {
                                        val nextX = minOf(currX + 4f, endX)
                                        val targetY = if (waveUp) ulY - 1f - 1.5f else ulY - 1f + 1.5f
                                        val midX = (currX + nextX) / 2f
                                        curlyUnderlinePath.quadraticTo(
                                            midX,
                                            targetY,
                                            nextX,
                                            ulY - 1f,
                                        )
                                        currX = nextX
                                        waveUp = !waveUp
                                    }
                                    drawPath(
                                        path = curlyUnderlinePath,
                                        color = ulColor,
                                        style = Stroke(width = 1.2f),
                                    )
                                }
                            }
                        }

                        // Draw overline
                        if (batch.overline) {
                            val overlineColor = if (batch.conceal) Color.Transparent else batch.resolvedFg
                            if (overlineColor != Color.Transparent) {
                                drawRect(
                                    color = overlineColor,
                                    topLeft = Offset(x, y),
                                    size = androidx.compose.ui.geometry.Size(batchWidth, 1.dp.toPx()),
                                )
                            }
                        }
                    }
                }

                // Pass 3: zIndex >= 0 (after all text rows, before the cursor)
                if (hasPlacements && isVisibleRangeValid) {
                    for (i in 0 until placements.size) {
                        val p = placements[i]
                        if (p.isVirtual || p.zIndex < 0) continue
                        if (p.anchorLine + p.rows - 1 < vFirst || p.anchorLine > vLast) continue
                        val bitmap = imageBitmapCache[p.imageId]?.second ?: continue
                        drawKittyPlacement(p, bitmap, cellWidth, cellHeight)
                    }
                }

                if (showPromptMarks && terminalState.promptMarks.isNotEmpty() && isVisibleRangeValid) {
                    for (i in 0 until terminalState.promptMarks.size) {
                        val mark = terminalState.promptMarks[i]
                        if (mark.type != PromptMarkType.PROMPT_START) continue
                        if (mark.absoluteLine !in visibleRowRange) continue

                        var finishedMark: PromptMark? = null
                        for (j in (i + 1) until terminalState.promptMarks.size) {
                            val nextMark = terminalState.promptMarks[j]
                            if (nextMark.type == PromptMarkType.PROMPT_START) {
                                break
                            }
                            if (nextMark.type == PromptMarkType.COMMAND_FINISHED) {
                                finishedMark = nextMark
                                break
                            }
                        }

                        val indicatorColor = when {
                            finishedMark != null && finishedMark.exitCode == 0 -> Color(0xFF4CAF50)
                            finishedMark != null && finishedMark.exitCode != null && finishedMark.exitCode != 0 -> {
                                Color(0xFFEF5350)
                            }
                            else -> Color(0xFF29B6F6)
                        }

                        val markY = mark.absoluteLine * cellHeight + verticalOffsetCanvas
                        val barWidth = 3.dp.toPx().coerceAtLeast(2f)
                        drawRect(
                            color = indicatorColor,
                            topLeft = Offset(0f, markY + 2f),
                            size = androidx.compose.ui.geometry.Size(barWidth, (cellHeight - 4f).coerceAtLeast(2f)),
                        )
                    }
                }

                if (terminalState.cursorVisible && enabled) {
                    val cursorX = terminalState.cursorCol * cellWidth
                    val cursorY = (terminalState.cursorRow + scrollbackLineCount) * cellHeight + verticalOffsetCanvas

                    if (!isFocused && cursorStyle == TerminalCursorStyle.BLOCK) {
                        drawRect(
                            color = cursorColor,
                            topLeft = Offset(cursorX, cursorY),
                            size = androidx.compose.ui.geometry.Size(cellWidth, cellHeight),
                            style = Stroke(width = 1.dp.toPx().coerceAtLeast(1f)),
                        )
                    } else if (!isFocused || cursorBlinkVisible) {
                        when (cursorStyle) {
                            TerminalCursorStyle.BLOCK -> {
                                drawRect(
                                    color = cursorColor,
                                    topLeft = Offset(cursorX, cursorY),
                                    size = androidx.compose.ui.geometry.Size(cellWidth, cellHeight),
                                )
                            }
                            TerminalCursorStyle.UNDERLINE -> {
                                val underlineHeight = 2.dp.toPx().coerceAtLeast(1f)
                                drawRect(
                                    color = cursorColor,
                                    topLeft = Offset(cursorX, cursorY + cellHeight - underlineHeight),
                                    size = androidx.compose.ui.geometry.Size(cellWidth, underlineHeight),
                                )
                            }
                            TerminalCursorStyle.BEAM -> {
                                val beamWidth = 2.dp.toPx().coerceAtLeast(1f)
                                drawRect(
                                    color = cursorColor,
                                    topLeft = Offset(cursorX, cursorY),
                                    size = androidx.compose.ui.geometry.Size(beamWidth, cellHeight),
                                )
                            }
                        }
                    }
                }
            }

            // Selection overlay
            SelectionOverlay(
                selectionState = selectionState,
                cellWidth = cellWidth,
                cellHeight = cellHeight,
                scrollbackLineCount = scrollbackLineCount,
                totalRows = allRows.size,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(totalHeight),
            )

            // Search overlay
            SearchOverlay(
                searchState = searchState,
                cellWidth = cellWidth,
                cellHeight = cellHeight,
                scrollbackLineCount = scrollbackLineCount,
                totalRows = allRows.size,
                scrollState = scrollState,
                viewportHeightPx = viewportHeightPx,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(totalHeight),
            )
        }
    }
}

/**
 * Batch of contiguous characters sharing identical styling and color attributes.
 */
data class RenderBatch(
    val startCol: Int,
    val length: Int,
    val text: String,
    val fgColor: TerminalColor,
    val bgColor: TerminalColor,
    val bold: Boolean,
    val underline: Boolean,
    val reverse: Boolean,
    val strikethrough: Boolean,
    val overline: Boolean,
    val conceal: Boolean,
    val underlineStyle: UnderlineStyle = if (underline) UnderlineStyle.SINGLE else UnderlineStyle.NONE,
    val underlineColor: TerminalColor = TerminalColor.Default,
    val italic: Boolean = false,
    val dim: Boolean = false,
    val blink: Boolean = false,
) {
    var textLayoutResult: TextLayoutResult? = null
    var charLayoutResults: Array<TextLayoutResult?>? = null
    var resolvedFg: Color = Color.Unspecified
    var resolvedBg: Color = Color.Unspecified
    var resolvedUnderlineColor: Color = Color.Unspecified
}

data class RowRenderData(
    val batches: List<RenderBatch>,
    val urls: List<UrlRange>,
)

private val SPACES = " ".repeat(1024)

private fun calculateAnsiColors(
    colorScheme: com.johnan.terminal.core.TerminalColorScheme?,
    isDark: Boolean,
    dynamicPaletteOverrides: Map<Int, Int> = emptyMap(),
): Array<Color> = Array(16) { code ->
    val overrideRgb = dynamicPaletteOverrides[code]
    if (overrideRgb != null) {
        Color(0xFF000000 or overrideRgb.toLong())
    } else {
        TerminalColor.toComposeColor(
            TerminalColor.Standard(code),
            colorScheme,
            isDark,
            isBackground = false,
        )
    }
}

private fun isBlankCell(cell: TerminalCell): Boolean =
    cell.isWideSpacer || cell.codepoint == 32 || cell.codepoint == 0

private fun appendCellGlyph(
    sb: StringBuilder,
    cell: TerminalCell,
) {
    val cp = cell.codepoint
    if (cell.isWideSpacer || cp <= 0) {
        sb.append(' ')
    } else if (cp <= 0xFFFF) {
        sb.append(cp.toChar())
    } else {
        val high = ((cp - 0x10000) shr 10) + 0xD800
        val low = ((cp - 0x10000) and 0x3FF) + 0xDC00
        sb.append(high.toChar()).append(low.toChar())
    }
}

private fun hasDifferentBatchAttributes(
    first: TerminalCell,
    next: TerminalCell,
): Boolean =
    next !== first &&
        (
            next.backgroundColor !== first.backgroundColor ||
                next.foregroundColor !== first.foregroundColor ||
                next.bold != first.bold ||
                next.italic != first.italic ||
                next.dim != first.dim ||
                next.blink != first.blink ||
                next.underline != first.underline ||
                next.reverse != first.reverse ||
                next.strikethrough != first.strikethrough ||
                next.overline != first.overline ||
                next.conceal != first.conceal ||
                next.underlineStyle != first.underlineStyle ||
                next.underlineColor !== first.underlineColor
        )

/**
 * Groups contiguous row cells with matching visual attributes into render batches.
 */
fun calculateBatches(row: Array<TerminalCell>, sb: StringBuilder, batches: ArrayList<RenderBatch>) {
    var colIndex = 0
    val rowSize = row.size

    while (colIndex < rowSize) {
        val startCol = colIndex
        val cell = row[colIndex]

        val currentBg = cell.backgroundColor
        val currentFg = cell.foregroundColor
        val currentBold = cell.bold
        val currentItalic = cell.italic
        val currentDim = cell.dim
        val currentBlink = cell.blink
        val currentUnderline = cell.underline
        val currentReverse = cell.reverse
        val currentStrikethrough = cell.strikethrough
        val currentOverline = cell.overline
        val currentConceal = cell.conceal
        val currentUnderlineStyle = cell.underlineStyle
        val currentUnderlineColor = cell.underlineColor

        var k = colIndex + 1

        if (!isBlankCell(cell)) {
            // Path A: Content Start - optimized loop for content-heavy batches
            sb.setLength(0)
            appendCellGlyph(sb, cell)

            while (k < rowSize) {
                val nextCell = row[k]
                if (hasDifferentBatchAttributes(cell, nextCell)) {
                    break
                }
                appendCellGlyph(sb, nextCell)
                k++
            }

            batches.add(
                RenderBatch(
                    startCol = startCol,
                    length = k - startCol,
                    text = sb.toString(),
                    fgColor = currentFg,
                    bgColor = currentBg,
                    bold = currentBold,
                    underline = currentUnderline,
                    reverse = currentReverse,
                    strikethrough = currentStrikethrough,
                    overline = currentOverline,
                    conceal = currentConceal,
                    underlineStyle = currentUnderlineStyle,
                    underlineColor = currentUnderlineColor,
                    italic = currentItalic,
                    dim = currentDim,
                    blink = currentBlink,
                )
            )
        } else {
            // Path B: Space Start - optimized scanning loop
            var switchedToBuild = false

            while (k < rowSize) {
                val nextCell = row[k]
                if (hasDifferentBatchAttributes(cell, nextCell)) {
                    break
                }

                if (!isBlankCell(nextCell)) {
                    switchedToBuild = true
                    break
                }
                k++
            }

            if (switchedToBuild) {
                // Found content at k, backfill spaces and switch to build mode
                sb.setLength(0)
                val count = k - startCol

                // Efficiently backfill spaces
                var remaining = count
                while (remaining > 0) {
                    val chunk = minOf(remaining, SPACES.length)
                    sb.append(SPACES, 0, chunk)
                    remaining -= chunk
                }

                // Continue building from k
                while (k < rowSize) {
                    val nextCell = row[k]
                    if (hasDifferentBatchAttributes(cell, nextCell)) {
                        break
                    }
                    appendCellGlyph(sb, nextCell)
                    k++
                }

                batches.add(
                    RenderBatch(
                        startCol = startCol,
                        length = k - startCol,
                        text = sb.toString(),
                        fgColor = currentFg,
                        bgColor = currentBg,
                        bold = currentBold,
                        underline = currentUnderline,
                        reverse = currentReverse,
                        strikethrough = currentStrikethrough,
                        overline = currentOverline,
                        conceal = currentConceal,
                        underlineStyle = currentUnderlineStyle,
                        underlineColor = currentUnderlineColor,
                        italic = currentItalic,
                        dim = currentDim,
                        blink = currentBlink,
                    )
                )
            } else {
                // Batch ended without content (empty batch)
                // Optimization: Skip completely invisible batches to avoid object allocation and draw overhead.
                // An empty batch with default background, no reverse video, and no underline is completely invisible.
                // Bolt: Use fast-path reference equality (===) since TerminalColor.Default is a data object.
                // Strikethrough and overline might also be visible on empty spaces depending on terminal emulator.
                if (currentBg !== TerminalColor.Default ||
                    currentReverse ||
                    currentUnderline ||
                    currentStrikethrough ||
                    currentOverline
                ) {
                    batches.add(
                        RenderBatch(
                            startCol = startCol,
                            length = k - startCol,
                            text = "",
                            fgColor = currentFg,
                            bgColor = currentBg,
                            bold = currentBold,
                            underline = currentUnderline,
                            reverse = currentReverse,
                            strikethrough = currentStrikethrough,
                            overline = currentOverline,
                            conceal = currentConceal,
                            underlineStyle = currentUnderlineStyle,
                            underlineColor = currentUnderlineColor,
                            italic = currentItalic,
                            dim = currentDim,
                            blink = currentBlink,
                        )
                    )
                }
            }
        }
        colIndex = k
    }
}

private fun resolveNonDefaultColor(
    color: TerminalColor,
    ansiColors: Array<Color>,
    colorScheme: com.johnan.terminal.core.TerminalColorScheme?,
    isDark: Boolean,
    isBackground: Boolean,
    dynamicPaletteOverrides: Map<Int, Int>,
): Color = when (color) {
    is TerminalColor.Standard -> ansiColors[color.code]
    is TerminalColor.Palette256 -> {
        val overrideRgb = dynamicPaletteOverrides[color.code]
        if (overrideRgb != null) {
            Color(0xFF000000 or overrideRgb.toLong())
        } else {
            TerminalColor.toComposeColor(
                color,
                colorScheme,
                isDark,
                isBackground = isBackground,
            )
        }
    }
    else -> TerminalColor.toComposeColor(
        color,
        colorScheme,
        isDark,
        isBackground = isBackground,
    )
}

fun resolveBatchColors(
    batch: RenderBatch,
    ansiColors: Array<Color>,
    baseTextStyle: TextStyle,
    terminalBackgroundColor: Color,
    colorScheme: com.johnan.terminal.core.TerminalColorScheme?,
    isDark: Boolean,
    dynamicPaletteOverrides: Map<Int, Int> = emptyMap(),
) {
    val isReverse = batch.reverse
    val rawFg = batch.fgColor
    val rawBg = batch.bgColor

    // Determine effective colors to draw
    val effectiveFg = if (isReverse) rawBg else rawFg
    val effectiveBg = if (isReverse) rawFg else rawBg

    // Resolve Foreground
    // Bolt: Use fast-path reference equality (===) since TerminalColor.Default is a data object
    batch.resolvedFg = if (effectiveFg === TerminalColor.Default) {
        if (isReverse) terminalBackgroundColor else baseTextStyle.color
    } else {
        resolveNonDefaultColor(
            color = effectiveFg,
            ansiColors = ansiColors,
            colorScheme = colorScheme,
            isDark = isDark,
            isBackground = false,
            dynamicPaletteOverrides = dynamicPaletteOverrides,
        )
    }
    if (batch.dim) {
        batch.resolvedFg = batch.resolvedFg.copy(alpha = batch.resolvedFg.alpha * 0.6f)
    }

    // Resolve Background
    // Bolt: Use fast-path reference equality (===) since TerminalColor.Default is a data object
    batch.resolvedBg = if (effectiveBg === TerminalColor.Default) {
        if (isReverse) baseTextStyle.color else Color.Transparent
    } else {
        resolveNonDefaultColor(
            color = effectiveBg,
            ansiColors = ansiColors,
            colorScheme = colorScheme,
            isDark = isDark,
            isBackground = true,
            dynamicPaletteOverrides = dynamicPaletteOverrides,
        )
    }

    // Resolve Underline Color
    val rawUl = batch.underlineColor
    batch.resolvedUnderlineColor = if (rawUl === TerminalColor.Default) {
        batch.resolvedFg
    } else {
        resolveNonDefaultColor(
            color = rawUl,
            ansiColors = ansiColors,
            colorScheme = colorScheme,
            isDark = isDark,
            isBackground = false,
            dynamicPaletteOverrides = dynamicPaletteOverrides,
        )
    }
}

private enum class LineType { NONE, LIGHT, HEAVY, DOUBLE }

private fun DrawScope.drawBoxDrawing(
    c: Char,
    x: Float,
    y: Float,
    cellWidth: Float,
    cellHeight: Float,
    color: Color,
    strokeWidthLight: Float,
    strokeWidthHeavy: Float
) {
    val centerX = x + cellWidth / 2f
    val centerY = y + cellHeight / 2f

    // Determine Top, Bottom, Left, Right line styles
    var top = LineType.NONE
    var bottom = LineType.NONE
    var left = LineType.NONE
    var right = LineType.NONE

    when (c) {
        // Horizontal
        '\u2500', '─' -> {
            left = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u2501', '━' -> {
            left = LineType.HEAVY
            right = LineType.HEAVY
        }
        // Vertical
        '\u2502', '│' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
        }
        '\u2503', '┃' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
        }
        // Dashed horizontal
        '\u2504', '┄', '\u2508', '┈', '\u254c', '╌' -> {
            left = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u2505', '┅', '\u2509', '┉', '\u254d', '╍' -> {
            left = LineType.HEAVY
            right = LineType.HEAVY
        }
        // Dashed vertical
        '\u2506', '┆', '\u250a', '┊', '\u254e', '╎' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
        }
        '\u2507', '┇', '\u250a', '┋', '\u254e', '╏' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
        }

        // Corners: Down and Right
        '\u250c', '┌' -> {
            bottom = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u250d', '┍' -> {
            bottom = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u250e', '┎' -> {
            bottom = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u250f', '┏' -> {
            bottom = LineType.HEAVY
            right = LineType.HEAVY
        }

        // Corners: Down and Left
        '\u2510', '┐' -> {
            bottom = LineType.LIGHT
            left = LineType.LIGHT
        }
        '\u2511', '┑' -> {
            bottom = LineType.LIGHT
            left = LineType.HEAVY
        }
        '\u2512', '┒' -> {
            bottom = LineType.HEAVY
            left = LineType.LIGHT
        }
        '\u2513', '┓' -> {
            bottom = LineType.HEAVY
            left = LineType.HEAVY
        }

        // Corners: Up and Right
        '\u2514', '└' -> {
            top = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u2515', '┕' -> {
            top = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u2516', '┖' -> {
            top = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u2517', '┗' -> {
            top = LineType.HEAVY
            right = LineType.HEAVY
        }

        // Corners: Up and Left
        '\u2518', '┘' -> {
            top = LineType.LIGHT
            left = LineType.LIGHT
        }
        '\u2519', '┙' -> {
            top = LineType.LIGHT
            left = LineType.HEAVY
        }
        '\u251a', '┚' -> {
            top = LineType.HEAVY
            left = LineType.LIGHT
        }
        '\u251b', '┛' -> {
            top = LineType.HEAVY
            left = LineType.HEAVY
        }

        // Junctions: Vertical and Right
        '\u251c', '├' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u251d', '┝' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u251e', '┞' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u251f', '┟' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u2520', '┠' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u2521', '┡' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u2522', '┢' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
            right = LineType.HEAVY
        }
        '\u2523', '┣' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
            right = LineType.HEAVY
        }

        // Junctions: Vertical and Left
        '\u2524', '┤' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            left = LineType.LIGHT
        }
        '\u2525', '┥' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            left = LineType.HEAVY
        }
        '\u2526', '┦' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
            left = LineType.LIGHT
        }
        '\u2527', '┧' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
            left = LineType.LIGHT
        }
        '\u2528', '┨' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
            left = LineType.LIGHT
        }
        '\u2529', '┩' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
            left = LineType.HEAVY
        }
        '\u252a', '┪' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
            left = LineType.HEAVY
        }
        '\u252b', '┫' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
            left = LineType.HEAVY
        }

        // Junctions: Horizontal and Down
        '\u252c', '┬' -> {
            left = LineType.LIGHT
            right = LineType.LIGHT
            bottom = LineType.LIGHT
        }
        '\u252d', '┭' -> {
            left = LineType.LIGHT
            right = LineType.HEAVY
            bottom = LineType.LIGHT
        }
        '\u252e', '┮' -> {
            left = LineType.HEAVY
            right = LineType.LIGHT
            bottom = LineType.LIGHT
        }
        '\u252f', '┯' -> {
            left = LineType.HEAVY
            right = LineType.HEAVY
            bottom = LineType.LIGHT
        }
        '\u2530', '┰' -> {
            left = LineType.LIGHT
            right = LineType.LIGHT
            bottom = LineType.HEAVY
        }
        '\u2531', '┱' -> {
            left = LineType.LIGHT
            right = LineType.HEAVY
            bottom = LineType.HEAVY
        }
        '\u2532', '┲' -> {
            left = LineType.HEAVY
            right = LineType.LIGHT
            bottom = LineType.HEAVY
        }
        '\u2533', '┳' -> {
            left = LineType.HEAVY
            right = LineType.HEAVY
            bottom = LineType.HEAVY
        }

        // Junctions: Horizontal and Up
        '\u2534', '┴' -> {
            left = LineType.LIGHT
            right = LineType.LIGHT
            top = LineType.LIGHT
        }
        '\u2535', '┵' -> {
            left = LineType.LIGHT
            right = LineType.HEAVY
            top = LineType.LIGHT
        }
        '\u2536', '┶' -> {
            left = LineType.HEAVY
            right = LineType.LIGHT
            top = LineType.LIGHT
        }
        '\u2537', '┷' -> {
            left = LineType.HEAVY
            right = LineType.HEAVY
            top = LineType.LIGHT
        }
        '\u2538', '┸' -> {
            left = LineType.LIGHT
            right = LineType.LIGHT
            top = LineType.HEAVY
        }
        '\u2539', '┹' -> {
            left = LineType.LIGHT
            right = LineType.HEAVY
            top = LineType.HEAVY
        }
        '\u253a', '┺' -> {
            left = LineType.HEAVY
            right = LineType.LIGHT
            top = LineType.HEAVY
        }
        '\u253b', '┻' -> {
            left = LineType.HEAVY
            right = LineType.HEAVY
            top = LineType.HEAVY
        }

        // Junctions: Vertical and Horizontal
        '\u253c', '┼' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            left = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u253d', '┽' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            left = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u253e', '┾' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            left = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u253f', '┿' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            left = LineType.HEAVY
            right = LineType.HEAVY
        }
        '\u2540', '╀' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
            left = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u2541', '╁' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
            left = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u2542', '╂' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
            left = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u2543', '╃' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
            left = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u2544', '╄' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
            left = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u2545', '╅' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
            left = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u2546', '╆' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
            left = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u2547', '╇' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
            left = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u2548', '╈' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
            left = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u2549', '╉' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
            left = LineType.HEAVY
            right = LineType.HEAVY
        }
        '\u254a', '╊' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
            left = LineType.HEAVY
            right = LineType.HEAVY
        }
        '\u254b', '╋' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
            left = LineType.HEAVY
            right = LineType.HEAVY
        }

        // Double lines and mixed double/single lines
        '\u2550', '═' -> {
            left = LineType.DOUBLE
            right = LineType.DOUBLE
        }
        '\u2551', '║' -> {
            top = LineType.DOUBLE
            bottom = LineType.DOUBLE
        }
        '\u2552', '╒' -> {
            bottom = LineType.LIGHT
            right = LineType.DOUBLE
        }
        '\u2553', '╓' -> {
            bottom = LineType.DOUBLE
            right = LineType.LIGHT
        }
        '\u2554', '╔' -> {
            bottom = LineType.DOUBLE
            right = LineType.DOUBLE
        }
        '\u2555', '╕' -> {
            bottom = LineType.LIGHT
            left = LineType.DOUBLE
        }
        '\u2556', '╖' -> {
            bottom = LineType.DOUBLE
            left = LineType.LIGHT
        }
        '\u2557', '╗' -> {
            bottom = LineType.DOUBLE
            left = LineType.DOUBLE
        }
        '\u2558', '╘' -> {
            top = LineType.LIGHT
            right = LineType.DOUBLE
        }
        '\u2559', '╙' -> {
            top = LineType.DOUBLE
            right = LineType.LIGHT
        }
        '\u255a', '╚' -> {
            top = LineType.DOUBLE
            right = LineType.DOUBLE
        }
        '\u255b', '╛' -> {
            top = LineType.LIGHT
            left = LineType.DOUBLE
        }
        '\u255c', '╜' -> {
            top = LineType.DOUBLE
            left = LineType.LIGHT
        }
        '\u255d', '╝' -> {
            top = LineType.DOUBLE
            left = LineType.DOUBLE
        }
        '\u255e', '╞' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            right = LineType.DOUBLE
        }
        '\u255f', '╟' -> {
            top = LineType.DOUBLE
            bottom = LineType.DOUBLE
            right = LineType.LIGHT
        }
        '\u2560', '╠' -> {
            top = LineType.DOUBLE
            bottom = LineType.DOUBLE
            right = LineType.DOUBLE
        }
        '\u2561', '╡' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            left = LineType.DOUBLE
        }
        '\u2562', '╢' -> {
            top = LineType.DOUBLE
            bottom = LineType.DOUBLE
            left = LineType.LIGHT
        }
        '\u2563', '╣' -> {
            top = LineType.DOUBLE
            bottom = LineType.DOUBLE
            left = LineType.DOUBLE
        }
        '\u2564', '╤' -> {
            left = LineType.DOUBLE
            right = LineType.DOUBLE
            bottom = LineType.LIGHT
        }
        '\u2565', '╥' -> {
            left = LineType.LIGHT
            right = LineType.LIGHT
            bottom = LineType.DOUBLE
        }
        '\u2566', '╦' -> {
            left = LineType.DOUBLE
            right = LineType.DOUBLE
            bottom = LineType.DOUBLE
        }
        '\u2567', '╧' -> {
            left = LineType.DOUBLE
            right = LineType.DOUBLE
            top = LineType.LIGHT
        }
        '\u2568', '╨' -> {
            left = LineType.LIGHT
            right = LineType.LIGHT
            top = LineType.DOUBLE
        }
        '\u2569', '╩' -> {
            left = LineType.DOUBLE
            right = LineType.DOUBLE
            top = LineType.DOUBLE
        }
        '\u256a', '╪' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            left = LineType.DOUBLE
            right = LineType.DOUBLE
        }
        '\u256b', '╫' -> {
            top = LineType.DOUBLE
            bottom = LineType.DOUBLE
            left = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u256c', '╬' -> {
            top = LineType.DOUBLE
            bottom = LineType.DOUBLE
            left = LineType.DOUBLE
            right = LineType.DOUBLE
        }

        // Single lines to center
        '\u2574', '╴' -> {
            left = LineType.LIGHT
        }
        '\u2575', '╵' -> {
            top = LineType.LIGHT
        }
        '\u2576', '╶' -> {
            right = LineType.LIGHT
        }
        '\u2577', '╷' -> {
            bottom = LineType.LIGHT
        }
        '\u2578', '╸' -> {
            left = LineType.HEAVY
        }
        '\u2579', '╹' -> {
            top = LineType.HEAVY
        }
        '\u257a', '╺' -> {
            right = LineType.HEAVY
        }
        '\u257b', '╻' -> {
            bottom = LineType.HEAVY
        }
        '\u257c', '╼' -> {
            left = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u257d', '╽' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
        }
        '\u257e', '╾' -> {
            left = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u257f', '╿' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
        }
    }

    fun drawSegment(direction: String, type: LineType) {
        if (type == LineType.NONE) return

        val width = when (type) {
            LineType.LIGHT -> strokeWidthLight
            LineType.HEAVY -> strokeWidthHeavy
            LineType.DOUBLE -> strokeWidthLight
        }

        when (direction) {
            "top" -> {
                if (type == LineType.DOUBLE) {
                    val offset = strokeWidthLight * 1.5f
                    drawLine(color, Offset(centerX - offset, centerY), Offset(centerX - offset, y), strokeWidthLight)
                    drawLine(color, Offset(centerX + offset, centerY), Offset(centerX + offset, y), strokeWidthLight)
                } else {
                    drawLine(color, Offset(centerX, centerY), Offset(centerX, y), width)
                }
            }
            "bottom" -> {
                if (type == LineType.DOUBLE) {
                    val offset = strokeWidthLight * 1.5f
                    drawLine(
                        color,
                        Offset(centerX - offset, centerY),
                        Offset(centerX - offset, y + cellHeight),
                        strokeWidthLight
                    )
                    drawLine(
                        color,
                        Offset(centerX + offset, centerY),
                        Offset(centerX + offset, y + cellHeight),
                        strokeWidthLight
                    )
                } else {
                    drawLine(color, Offset(centerX, centerY), Offset(centerX, y + cellHeight), width)
                }
            }
            "left" -> {
                if (type == LineType.DOUBLE) {
                    val offset = strokeWidthLight * 1.5f
                    drawLine(color, Offset(centerX, centerY - offset), Offset(x, centerY - offset), strokeWidthLight)
                    drawLine(color, Offset(centerX, centerY + offset), Offset(x, centerY + offset), strokeWidthLight)
                } else {
                    drawLine(color, Offset(centerX, centerY), Offset(x, centerY), width)
                }
            }
            "right" -> {
                if (type == LineType.DOUBLE) {
                    val offset = strokeWidthLight * 1.5f
                    drawLine(
                        color,
                        Offset(centerX, centerY - offset),
                        Offset(x + cellWidth, centerY - offset),
                        strokeWidthLight
                    )
                    drawLine(
                        color,
                        Offset(centerX, centerY + offset),
                        Offset(x + cellWidth, centerY + offset),
                        strokeWidthLight
                    )
                } else {
                    drawLine(color, Offset(centerX, centerY), Offset(x + cellWidth, centerY), width)
                }
            }
        }
    }

    drawSegment("top", top)
    drawSegment("bottom", bottom)
    drawSegment("left", left)
    drawSegment("right", right)
}

private fun DrawScope.drawBlockElement(
    c: Char,
    x: Float,
    y: Float,
    cellWidth: Float,
    cellHeight: Float,
    color: Color
) {
    when (c) {
        '\u2588', '█' -> {
            drawRect(color, Offset(x, y), androidx.compose.ui.geometry.Size(cellWidth, cellHeight))
        }
        '\u2581', ' ' -> {
            val h = cellHeight / 8f
            drawRect(color, Offset(x, y + cellHeight - h), androidx.compose.ui.geometry.Size(cellWidth, h))
        }
        '\u2582', '▂' -> {
            val h = cellHeight * 2f / 8f
            drawRect(color, Offset(x, y + cellHeight - h), androidx.compose.ui.geometry.Size(cellWidth, h))
        }
        '\u2583', '▃' -> {
            val h = cellHeight * 3f / 8f
            drawRect(color, Offset(x, y + cellHeight - h), androidx.compose.ui.geometry.Size(cellWidth, h))
        }
        '\u2584', '▄' -> {
            val h = cellHeight * 4f / 8f
            drawRect(color, Offset(x, y + cellHeight - h), androidx.compose.ui.geometry.Size(cellWidth, h))
        }
        '\u2585', '▅' -> {
            val h = cellHeight * 5f / 8f
            drawRect(color, Offset(x, y + cellHeight - h), androidx.compose.ui.geometry.Size(cellWidth, h))
        }
        '\u2586', '▆' -> {
            val h = cellHeight * 6f / 8f
            drawRect(color, Offset(x, y + cellHeight - h), androidx.compose.ui.geometry.Size(cellWidth, h))
        }
        '\u2587', '▇' -> {
            val h = cellHeight * 7f / 8f
            drawRect(color, Offset(x, y + cellHeight - h), androidx.compose.ui.geometry.Size(cellWidth, h))
        }
        '\u2580', '▀' -> {
            val h = cellHeight / 2f
            drawRect(color, Offset(x, y), androidx.compose.ui.geometry.Size(cellWidth, h))
        }
        '\u258f', '▏' -> {
            val w = cellWidth / 8f
            drawRect(color, Offset(x, y), androidx.compose.ui.geometry.Size(w, cellHeight))
        }
        '\u258e', '▎' -> {
            val w = cellWidth * 2f / 8f
            drawRect(color, Offset(x, y), androidx.compose.ui.geometry.Size(w, cellHeight))
        }
        '\u258d', '▍' -> {
            val w = cellWidth * 3f / 8f
            drawRect(color, Offset(x, y), androidx.compose.ui.geometry.Size(w, cellHeight))
        }
        '\u258c', '▌' -> {
            val w = cellWidth * 4f / 8f
            drawRect(color, Offset(x, y), androidx.compose.ui.geometry.Size(w, cellHeight))
        }
        '\u258b', '▋' -> {
            val w = cellWidth * 5f / 8f
            drawRect(color, Offset(x, y), androidx.compose.ui.geometry.Size(w, cellHeight))
        }
        '\u258a', '▊' -> {
            val w = cellWidth * 6f / 8f
            drawRect(color, Offset(x, y), androidx.compose.ui.geometry.Size(w, cellHeight))
        }
        '\u2589', '▉' -> {
            val w = cellWidth * 7f / 8f
            drawRect(color, Offset(x, y), androidx.compose.ui.geometry.Size(w, cellHeight))
        }
        '\u2595', '▕' -> {
            val w = cellWidth / 8f
            drawRect(color, Offset(x + cellWidth - w, y), androidx.compose.ui.geometry.Size(w, cellHeight))
        }
        '\u2590', '▐' -> {
            val w = cellWidth / 2f
            drawRect(color, Offset(x + cellWidth - w, y), androidx.compose.ui.geometry.Size(w, cellHeight))
        }
        '\u2591', '░' -> {
            drawRect(color.copy(alpha = 0.25f), Offset(x, y), androidx.compose.ui.geometry.Size(cellWidth, cellHeight))
        }
        '\u2592', '▒' -> {
            drawRect(color.copy(alpha = 0.5f), Offset(x, y), androidx.compose.ui.geometry.Size(cellWidth, cellHeight))
        }
        '\u2593', '▓' -> {
            drawRect(color.copy(alpha = 0.75f), Offset(x, y), androidx.compose.ui.geometry.Size(cellWidth, cellHeight))
        }
    }
}

private fun DrawScope.drawKittyPlacement(
    placement: TerminalImagePlacement,
    bitmap: ImageBitmap,
    cellWidth: Float,
    cellHeight: Float,
) {
    val dstX = (placement.col * cellWidth + placement.cellOffsetX).toInt()
    val dstY = (placement.anchorLine * cellHeight + placement.cellOffsetY).toInt()
    val dstW = (placement.cols * cellWidth).toInt()
    val dstH = (placement.rows * cellHeight).toInt()
    if (dstW <= 0 || dstH <= 0) return

    val srcX = placement.srcX.coerceIn(0, bitmap.width)
    val srcY = placement.srcY.coerceIn(0, bitmap.height)
    val srcW = (if (placement.srcWidth > 0) placement.srcWidth else (bitmap.width - srcX))
        .coerceIn(0, bitmap.width - srcX)
    val srcH = (if (placement.srcHeight > 0) placement.srcHeight else (bitmap.height - srcY))
        .coerceIn(0, bitmap.height - srcY)
    if (srcW <= 0 || srcH <= 0) return

    drawImage(
        image = bitmap,
        srcOffset = IntOffset(srcX, srcY),
        srcSize = IntSize(srcW, srcH),
        dstOffset = IntOffset(dstX, dstY),
        dstSize = IntSize(dstW, dstH),
    )
}
