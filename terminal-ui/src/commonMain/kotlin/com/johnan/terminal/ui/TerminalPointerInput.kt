package com.johnan.terminal.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.areAnyPressed
import androidx.compose.ui.input.pointer.isAltPressed
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.unit.dp
import com.johnan.terminal.core.MouseButton
import com.johnan.terminal.core.MouseEvent
import com.johnan.terminal.core.MouseTrackingMode
import com.johnan.terminal.core.PointerMouseEvent
import com.johnan.terminal.core.ScreenBuffer
import com.johnan.terminal.core.SelectionState
import com.johnan.terminal.core.TerminalCell
import com.johnan.terminal.core.TerminalScreenState
import com.johnan.terminal.core.TerminalSelectionLogic
import com.johnan.terminal.core.UrlRange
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
    val lastVisible =
        (((scrollOffset + viewportHeight) / cellHeight).toInt() + 1 + overscanRows).coerceIn(0, totalRows)
    return firstVisible until lastVisible
}

internal val DefaultStartDirectTouchSelection: (Int, Int) -> Unit = { _, _ -> }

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

internal class MouseClickTracker {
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

internal suspend fun AwaitPointerEventScope.handleMousePrimarySelectionAndMultiClick(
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
 * Attaches standard-mode pointer handling for mouse tracking, shift-bypass selection,
 * desktop mouse drag/multi-click selection, and touch tap/long-press/scroll-wheel forwarding.
 */
internal fun Modifier.terminalStandardPointerInput(
    mouseTrackingMode: MouseTrackingMode,
    effectiveGestureConfig: TerminalGestureConfig,
    terminalState: State<TerminalScreenState>,
    allRowsState: State<List<Array<TerminalCell>>>,
    selectionState: State<SelectionState>,
    gestureConfigState: State<TerminalGestureConfig>,
    selectionControllerState: State<SelectionController>,
    cellWidthState: State<Float>,
    cellHeightState: State<Float>,
    verticalOffsetState: State<Float>,
    terminalColsState: State<Int>,
    totalRowsState: State<Int>,
    scrollbackLineCountState: State<Int>,
    onRequestFocusState: State<() -> Unit>,
    onRequestFocusOnlyState: State<() -> Unit>,
    onLongPressState: State<(Offset, Int, Int) -> Unit>,
    onUrlClickState: State<(String) -> Unit>,
    onSingleTapState: State<(Int, Int) -> Unit>,
    onMouseEventState: State<(MouseEvent, Int, Int) -> Unit>,
    onPointerMouseEventState: State<((PointerMouseEvent) -> Unit)?>,
): Modifier = pointerInput(
    mouseTrackingMode,
    effectiveGestureConfig,
) {
    val currentSelectionState by selectionState
    val currentGestureConfig by gestureConfigState
    val currentSelectionController by selectionControllerState
    val currentCellWidth by cellWidthState
    val currentCellHeight by cellHeightState
    val currentVerticalOffset by verticalOffsetState
    val currentTerminalCols by terminalColsState
    val currentTotalRows by totalRowsState
    val currentScrollbackLineCount by scrollbackLineCountState
    val currentTerminalState by terminalState
    val currentAllRows by allRowsState
    val currentOnRequestFocus by onRequestFocusState
    val currentOnRequestFocusOnly by onRequestFocusOnlyState
    val currentOnLongPress by onLongPressState
    val currentOnUrlClick by onUrlClickState
    val currentOnSingleTap by onSingleTapState
    val currentOnMouseEvent by onMouseEventState
    val currentOnPointerMouseEvent by onPointerMouseEventState

    val isMouseTracking = mouseTrackingMode != MouseTrackingMode.None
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
                                cellWidthState = cellWidthState,
                                cellHeightState = cellHeightState,
                                verticalOffsetState = verticalOffsetState,
                                terminalColsState = terminalColsState,
                                terminalState = terminalState,
                                allRowsState = allRowsState,
                                gestureConfigState = gestureConfigState,
                                onRequestFocusOnlyState = onRequestFocusOnlyState,
                                onUrlClickState = onUrlClickState,
                                onSingleTapState = onSingleTapState,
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
                            cellWidthState = cellWidthState,
                            cellHeightState = cellHeightState,
                            verticalOffsetState = verticalOffsetState,
                            terminalColsState = terminalColsState,
                            terminalState = terminalState,
                            allRowsState = allRowsState,
                            gestureConfigState = gestureConfigState,
                            onRequestFocusOnlyState = onRequestFocusOnlyState,
                            onUrlClickState = onUrlClickState,
                            onSingleTapState = onSingleTapState,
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

/**
 * Forwards pointer scroll wheel events when terminal mouse tracking is active.
 */
internal fun Modifier.terminalMouseWheelForwarding(
    mouseTrackingMode: MouseTrackingMode,
    effectiveGestureConfig: TerminalGestureConfig,
    terminalState: State<TerminalScreenState>,
    selectionState: State<SelectionState>,
    gestureConfigState: State<TerminalGestureConfig>,
    cellWidthState: State<Float>,
    cellHeightState: State<Float>,
    verticalOffsetState: State<Float>,
    terminalColsState: State<Int>,
    totalRowsState: State<Int>,
    scrollbackLineCountState: State<Int>,
    onMouseEventState: State<(MouseEvent, Int, Int) -> Unit>,
    onPointerMouseEventState: State<((PointerMouseEvent) -> Unit)?>,
): Modifier = pointerInput(
    mouseTrackingMode,
    effectiveGestureConfig,
) {
    if (mouseTrackingMode == MouseTrackingMode.None) {
        return@pointerInput
    }
    val currentSelectionState by selectionState
    val currentTerminalState by terminalState
    val currentGestureConfig by gestureConfigState
    val currentCellWidth by cellWidthState
    val currentCellHeight by cellHeightState
    val currentVerticalOffset by verticalOffsetState
    val currentTerminalCols by terminalColsState
    val currentTotalRows by totalRowsState
    val currentScrollbackLineCount by scrollbackLineCountState
    val currentOnMouseEvent by onMouseEventState
    val currentOnPointerMouseEvent by onPointerMouseEventState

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

/**
 * Hovered URL span metadata and resolved link string for underline and preview pill rendering.
 */
internal data class HoveredUrl(
    val row: Int,
    val startCol: Int,
    val endCol: Int,
    val url: String,
)

/**
 * Tracks mouse hover over terminal URLs and notifies [onHoveredUrlChanged] for cursor icon and pill updates.
 */
internal fun Modifier.terminalUrlHoverDetection(
    allRowsState: State<List<Array<TerminalCell>>>,
    gestureConfigState: State<TerminalGestureConfig>,
    cellWidthState: State<Float>,
    cellHeightState: State<Float>,
    verticalOffsetState: State<Float>,
    terminalColsState: State<Int>,
    totalRowsState: State<Int>,
    scrollbackLineCountState: State<Int>,
    onHoveredUrlChanged: (HoveredUrl?) -> Unit,
): Modifier = pointerInput(Unit) {
    val currentAllRows by allRowsState
    val currentGestureConfig by gestureConfigState
    val currentCellWidth by cellWidthState
    val currentCellHeight by cellHeightState
    val currentVerticalOffset by verticalOffsetState
    val currentTerminalCols by terminalColsState
    val currentTotalRows by totalRowsState
    val currentScrollbackLineCount by scrollbackLineCountState

    awaitPointerEventScope {
        var lastHoverRow = -1
        var cachedRowData: Array<TerminalCell>? = null
        var cachedRanges: List<UrlRange> = emptyList()
        var currentHoveredUrl: HoveredUrl? = null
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
                                var matchedRange: UrlRange? = null
                                for (i in 0 until cachedRanges.size) {
                                    val range = cachedRanges[i]
                                    if (col >= range.startCol && col < range.endCol) {
                                        matchedRange = range
                                        break
                                    }
                                }
                                if (matchedRange != null) {
                                    val prev = currentHoveredUrl
                                    if (prev == null ||
                                        prev.row != row ||
                                        prev.startCol != matchedRange.startCol ||
                                        prev.endCol != matchedRange.endCol
                                    ) {
                                        val url = matchedRange.url
                                            ?: ScreenBuffer.extractUrl(rowData, matchedRange)
                                        val next = HoveredUrl(
                                            row = row,
                                            startCol = matchedRange.startCol,
                                            endCol = matchedRange.endCol,
                                            url = url,
                                        )
                                        currentHoveredUrl = next
                                        onHoveredUrlChanged(next)
                                    }
                                } else if (currentHoveredUrl != null) {
                                    currentHoveredUrl = null
                                    onHoveredUrlChanged(null)
                                }
                            } else if (currentHoveredUrl != null) {
                                currentHoveredUrl = null
                                onHoveredUrlChanged(null)
                            }
                        }
                    } else if (currentHoveredUrl != null) {
                        currentHoveredUrl = null
                        onHoveredUrlChanged(null)
                    }
                }
                PointerEventType.Exit -> {
                    lastHoverRow = -1
                    cachedRowData = null
                    cachedRanges = emptyList()
                    if (currentHoveredUrl != null) {
                        currentHoveredUrl = null
                        onHoveredUrlChanged(null)
                    }
                }
            }
        }
    }
}

/**
 * Handles multi-touch pinch-to-zoom gestures to scale terminal font size within configured bounds.
 */
internal fun Modifier.terminalPinchToZoom(
    gestureConfigState: State<TerminalGestureConfig>,
    currentFontSizeSpState: State<Float>,
    minFontSizeSp: Float,
    maxFontSizeSp: Float,
    onFontSizeChangeState: State<((Float) -> Unit)?>,
): Modifier = pointerInput(minFontSizeSp, maxFontSizeSp) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        var baseFontSizeSp = currentFontSizeSpState.value
        var accumulatedZoom = 1f
        var isPinching = false
        var lastEmittedSp = Float.NaN

        do {
            val event = awaitPointerEvent()
            var pressedCount = 0
            for (i in 0 until event.changes.size) {
                if (event.changes[i].pressed) {
                    pressedCount++
                }
            }
            if (pressedCount >= 2 && gestureConfigState.value.enablePinchToZoom) {
                if (!isPinching && accumulatedZoom == 1f) {
                    baseFontSizeSp = currentFontSizeSpState.value
                }
                val zoom = event.calculateZoom()
                if (zoom.isFinite() && zoom > 0f) {
                    accumulatedZoom *= zoom
                }
                if (!isPinching && abs(accumulatedZoom - 1f) > 0.05f) {
                    isPinching = true
                }
                if (isPinching) {
                    val targetSp = calculatePinchedFontSizeSp(
                        baseSp = baseFontSizeSp,
                        zoomFactor = accumulatedZoom,
                        minSp = minFontSizeSp,
                        maxSp = maxFontSizeSp,
                    )
                    if (targetSp != lastEmittedSp) {
                        lastEmittedSp = targetSp
                        onFontSizeChangeState.value?.invoke(targetSp)
                    }
                    for (i in 0 until event.changes.size) {
                        val change = event.changes[i]
                        if (change.positionChanged()) {
                            change.consume()
                        }
                    }
                }
            } else {
                isPinching = false
                accumulatedZoom = 1f
                lastEmittedSp = Float.NaN
            }
        } while (event.changes.any { it.pressed })
    }
}
