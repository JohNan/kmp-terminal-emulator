package com.johnan.terminal.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.johnan.terminal.core.ArrowDirection
import com.johnan.terminal.core.CursorShape
import com.johnan.terminal.core.KittyKeyboardProtocol
import com.johnan.terminal.core.MouseButton
import com.johnan.terminal.core.MouseEvent
import com.johnan.terminal.core.PointerMouseEvent
import com.johnan.terminal.core.SearchState
import com.johnan.terminal.core.SelectionState
import com.johnan.terminal.core.TerminalCell
import com.johnan.terminal.core.TerminalColorScheme
import com.johnan.terminal.core.TerminalScreenState

/**
 * Main Compose terminal emulator UI component rendering character grids, cursor, scrollback, and touch/keyboard input.
 */
@Composable
fun TerminalRenderer(
    terminalState: TerminalScreenState,
    onInput: (String) -> Unit,
    onArrowKey: (ArrowDirection, Boolean) -> Unit,
    onLog: (String) -> Unit,
    modifier: Modifier = Modifier,
    config: TerminalUiConfig = LocalTerminalUiConfig.current,
    enabled: Boolean = true,
    modifierKeyState: ModifierKeyState = ModifierKeyState(),
    onModifierStateChange: (ModifierKeyState) -> Unit = {},
    focusRequester: FocusRequester? = null,
    colorScheme: TerminalColorScheme? = null,
    fontSize: Float = 14f,
    scrollState: androidx.compose.foundation.ScrollState = rememberScrollState(),
    selectionState: SelectionState = SelectionState.None,
    searchState: SearchState = SearchState(),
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
    onKeyboardToggleAvailable: (() -> Unit) -> Unit = {},
    showKeyboardSignal: Int = 0,
    onTerminalResize: (cols: Int, rows: Int) -> Unit = { _, _ -> },
    onResize: (rows: Int, cols: Int) -> Unit = { _, _ -> },
    onMouseEvent: ((com.johnan.terminal.core.MouseEvent, Int, Int) -> Unit)? = null,
    onCellMeasured: (Float, Float) -> Unit = { _, _ -> },
    selectionController: SelectionController? = null,
    onStartDirectTouchSelection: (row: Int, col: Int) -> Unit = { _, _ -> },
    onPointerMouseEvent: ((PointerMouseEvent) -> Unit)? = null,
) {
    val textMeasurer = rememberTextMeasurer()
    val isDark = androidx.compose.foundation.isSystemInDarkTheme()

    val effectiveColorScheme = colorScheme ?: config.colorScheme

    val effectiveCursorStyle =
        if (config.cursor.lockStyle || !terminalState.cursorShapeOverridden) {
            config.cursor.style
        } else {
            when (terminalState.cursorShape) {
                CursorShape.BLOCK -> TerminalCursorStyle.BLOCK
                CursorShape.UNDERLINE -> TerminalCursorStyle.UNDERLINE
                CursorShape.BEAM -> TerminalCursorStyle.BEAM
            }
        }

    val cursorColor = config.cursor.overrideColor
        ?: terminalState.dynamicCursorRgb?.let { Color(0xFF000000 or it.toLong()).copy(alpha = 0.5f) }
        ?: effectiveColorScheme.cursor.copy(alpha = 0.5f)

    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val keyboardController = LocalSoftwareKeyboardController.current

    val baseFontSize = if (fontSize != 14f) fontSize.sp else config.typography.fontSize
    val baseTextStyle =
        TextStyle(
            fontFamily = config.typography.fontFamily,
            fontSize = baseFontSize,
            letterSpacing = config.typography.letterSpacing,
            color = terminalState.dynamicForegroundRgb?.let { Color(0xFF000000 or it.toLong()) }
                ?: effectiveColorScheme.foreground,
        )

    val (cellWidth, cellHeight) = remember(baseTextStyle, density, config.typography.lineHeightMultiplier) {
        val cellMeasure = textMeasurer.measure("0".repeat(80), baseTextStyle)
        val width = cellMeasure.size.width.toFloat() / 80f
        val height = cellMeasure.size.height.toFloat() * config.typography.lineHeightMultiplier.coerceAtLeast(0.5f)
        width to height
    }

    LaunchedEffect(cellWidth, cellHeight) {
        onCellMeasured(cellWidth, cellHeight)
    }

    val allRows =
        remember(
            terminalState.rows,
            terminalState.scrollback,
        ) {
            VirtualTerminalList(terminalState.scrollback, terminalState.rows)
        }
    val scrollbackLineCount = terminalState.scrollback.size

    val contentPadding = config.render.contentPadding
    val horizontalPaddingDp =
        contentPadding.calculateStartPadding(layoutDirection) +
            contentPadding.calculateEndPadding(layoutDirection)
    val verticalPaddingDp =
        contentPadding.calculateTopPadding() +
            contentPadding.calculateBottomPadding()

    @Suppress("UnusedBoxWithConstraintsScope")
    BoxWithConstraints(modifier = modifier) {
        val maxWidthPx = with(density) { if (maxWidth.value.isFinite()) maxWidth.toPx() else 0f }
        val maxHeightPx = with(density) { if (maxHeight.value.isFinite()) maxHeight.toPx() else 0f }
        val horizontalPaddingPx = with(density) { horizontalPaddingDp.toPx().coerceAtLeast(0f) }
        val verticalPaddingPx = with(density) { verticalPaddingDp.toPx().coerceAtLeast(0f) }
        val availableWidthPx = (maxWidthPx - horizontalPaddingPx).coerceAtLeast(0f)
        val availableHeightPx = (maxHeightPx - verticalPaddingPx).coerceAtLeast(0f)

        if (cellWidth > 0f && cellHeight > 0f && availableWidthPx > 0f && availableHeightPx > 0f) {
            val calculatedCols = (availableWidthPx / cellWidth).toInt().coerceAtLeast(10)
            val calculatedRows = (availableHeightPx / cellHeight).toInt().coerceAtLeast(5)
            LaunchedEffect(calculatedCols, calculatedRows) {
                onTerminalResize(calculatedCols, calculatedRows)
                onResize(calculatedRows, calculatedCols)
            }
        }

        val totalHeight =
            with(density) {
                maxOf((allRows.size * cellHeight).toDp(), (maxHeight - verticalPaddingDp).coerceAtLeast(0.dp))
            }

        val internalFocusRequester = focusRequester ?: remember { FocusRequester() }

        var localShowKeyboardSignal by remember { mutableIntStateOf(0) }
        var localFocusOnlySignal by remember { mutableIntStateOf(0) }
        val effectiveShowKeyboardSignal = showKeyboardSignal + localShowKeyboardSignal

        val onRequestFocus = {
            internalFocusRequester.requestFocus()
            keyboardController?.show()
            localShowKeyboardSignal++
            Unit
        }

        val onRequestFocusOnly = {
            internalFocusRequester.requestFocus()
            localFocusOnlySignal++
            Unit
        }

        LaunchedEffect(enabled) {
            if (enabled) {
                onRequestFocus()
            }
        }

        LaunchedEffect(onRequestFocus) {
            onKeyboardToggleAvailable(onRequestFocus)
        }

        var autoScrollEnabled by remember { mutableStateOf(true) }
        var isProgrammaticScroll by remember { mutableStateOf(false) }
        var forceScrollSignal by remember { mutableIntStateOf(0) }
        val lastHandledForceScrollSignal = remember { intArrayOf(0) }

        LaunchedEffect(scrollState, cellHeight) {
            val thresholdPx = (cellHeight * 2).toInt().coerceAtLeast(1)
            snapshotFlow {
                resolveAutoScrollStateOnScroll(
                    isScrollInProgress = scrollState.isScrollInProgress,
                    isProgrammaticScroll = isProgrammaticScroll,
                    currentValue = scrollState.value,
                    maxValue = scrollState.maxValue,
                    thresholdPx = thresholdPx,
                    currentAutoScrollEnabled = autoScrollEnabled,
                )
            }.collect { resolvedAutoScroll ->
                autoScrollEnabled = resolvedAutoScroll
            }
        }

        val cursorRow = terminalState.cursorRow
        val cursorVisible = terminalState.cursorVisible

        LaunchedEffect(
            cursorRow,
            scrollbackLineCount,
            scrollState.maxValue,
            cellHeight,
            availableHeightPx,
            cursorVisible,
            forceScrollSignal,
            autoScrollEnabled,
        ) {
            val shouldForceScrollToBottom = forceScrollSignal != lastHandledForceScrollSignal[0]
            lastHandledForceScrollSignal[0] = forceScrollSignal

            val cursorY = (cursorRow + scrollbackLineCount) * cellHeight
            val targetScroll = calculateTargetScrollOffset(
                autoScrollEnabled = autoScrollEnabled,
                shouldForceScrollToBottom = shouldForceScrollToBottom,
                cursorY = cursorY,
                cellHeight = cellHeight,
                viewportTop = scrollState.value,
                viewportHeight = availableHeightPx,
                maxScroll = scrollState.maxValue,
                cursorVisible = cursorVisible,
                enabled = enabled,
            )

            if (targetScroll != null && targetScroll != scrollState.value) {
                isProgrammaticScroll = true
                try {
                    scrollState.scrollTo(targetScroll)
                } finally {
                    isProgrammaticScroll = false
                }
            }
        }

        val handleSoftInput: (String) -> Unit =
            remember(onInput, modifierKeyState, onModifierStateChange, terminalState.kittyKeyboardFlags) {
                { input ->
                    forceScrollSignal++
                    autoScrollEnabled = true

                    if (modifierKeyState.ctrlPressed ||
                        modifierKeyState.altPressed ||
                        terminalState.kittyKeyboardFlags != 0
                    ) {
                        when {
                            modifierKeyState.ctrlPressed || modifierKeyState.altPressed -> {
                                val transformed = buildString(input.length) {
                                    for (i in 0 until input.length) {
                                        append(
                                            applyModifierToChar(
                                                char = input[i],
                                                modifierState = modifierKeyState,
                                                kittyKeyboardFlags = terminalState.kittyKeyboardFlags,
                                            ),
                                        )
                                    }
                                }
                                onInput(transformed)
                                onModifierStateChange(ModifierKeyState())
                            }
                            (
                                terminalState.kittyKeyboardFlags and
                                    KittyKeyboardProtocol.REPORT_ALL_KEYS_AS_ESCAPE_CODES
                            ) != 0 -> {
                                val transformed = buildString(input.length) {
                                    for (i in 0 until input.length) {
                                        append(
                                            applyModifierToChar(
                                                char = input[i],
                                                modifierState = modifierKeyState,
                                                kittyKeyboardFlags = terminalState.kittyKeyboardFlags,
                                            ),
                                        )
                                    }
                                }
                                onInput(transformed)
                            }
                            else -> onInput(input)
                        }
                    } else {
                        onInput(input)
                    }
                }
            }

        val handleArrowKey: (ArrowDirection, Boolean) -> Unit =
            remember(onArrowKey) {
                { direction, altPressed ->
                    forceScrollSignal++
                    autoScrollEnabled = true
                    onArrowKey(direction, altPressed)
                }
            }

        var focusInitialized by remember { mutableStateOf(false) }
        var isFocusedState by remember { mutableStateOf(false) }

        if (enabled && selectionState is SelectionState.None) {
            TerminalInputCapture(
                enabled = enabled,
                focusRequester = internalFocusRequester,
                showKeyboardSignal = effectiveShowKeyboardSignal,
                onInput = handleSoftInput,
                onArrowKey = handleArrowKey,
                onLog = onLog,
                modifier =
                    Modifier
                        .fillMaxSize()
                        .onFocusChanged {
                            if (!focusInitialized) {
                                focusInitialized = true
                                isFocusedState = it.isFocused
                            } else if (isFocusedState != it.isFocused) {
                                isFocusedState = it.isFocused
                                if (terminalState.focusReportingEnabled) {
                                    onInput(if (it.isFocused) "\u001B[I" else "\u001B[O")
                                }
                            }
                        },
                focusOnlySignal = localFocusOnlySignal,
                suppressSoftKeyboardForMouse = config.gestures.suppressSoftKeyboardForMouse,
                kittyKeyboardFlags = terminalState.kittyKeyboardFlags,
            )
        }

        val defaultOnMouseEvent: (com.johnan.terminal.core.MouseEvent, Int, Int) -> Unit =
            remember(onInput, terminalState.sgrMouseModeEnabled) {
                { event, row, col ->
                    val ansiRow = row + 1
                    val ansiCol = col + 1
                    val isSgr = terminalState.sgrMouseModeEnabled
                    val button =
                        when (event) {
                            com.johnan.terminal.core.MouseEvent.Press -> 0
                            com.johnan.terminal.core.MouseEvent.Release -> 3
                            com.johnan.terminal.core.MouseEvent.Drag -> 32
                            com.johnan.terminal.core.MouseEvent.WheelUp -> 64
                            com.johnan.terminal.core.MouseEvent.WheelDown -> 65
                        }

                    if (isSgr) {
                        val eventChar = if (event == com.johnan.terminal.core.MouseEvent.Release) 'm' else 'M'
                        val sgrButton = if (event == com.johnan.terminal.core.MouseEvent.Release) 0 else button
                        onInput("\u001B[<$sgrButton;$ansiCol;${ansiRow}$eventChar")
                    } else if (ansiCol <= 223 && ansiRow <= 223) {
                        val cb = (button + 32).toChar()
                        val cx = (ansiCol + 32).toChar()
                        val cy = (ansiRow + 32).toChar()
                        onInput("\u001B[M$cb$cx$cy")
                    }
                }
            }

        val effectiveOnMouseEvent = onMouseEvent ?: defaultOnMouseEvent

        val defaultOnPointerMouseEvent: (PointerMouseEvent) -> Unit =
            remember(onMouseEvent, onInput, terminalState.sgrMouseModeEnabled) {
                { event ->
                    if (onMouseEvent != null &&
                        (
                            event.button == MouseButton.LEFT ||
                                event.type == MouseEvent.WheelUp ||
                                event.type == MouseEvent.WheelDown
                        ) &&
                        !event.shiftPressed &&
                        !event.altPressed &&
                        !event.ctrlPressed
                    ) {
                        onMouseEvent(event.type, event.row, event.col)
                    } else {
                        event.encode(terminalState.sgrMouseModeEnabled)?.let(onInput)
                    }
                }
            }

        val effectiveOnPointerMouseEvent = onPointerMouseEvent ?: defaultOnPointerMouseEvent

        val effectiveSelectionController = selectionController ?: remember(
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
                onStartDirectTouchSelection = onStartDirectTouchSelection,
            )
        }

        TerminalCanvas(
            modifier = Modifier.fillMaxSize(),
            terminalState = terminalState,
            allRows = allRows,
            scrollbackLineCount = scrollbackLineCount,
            scrollState = scrollState,
            cellWidth = cellWidth,
            cellHeight = cellHeight,
            totalHeight = totalHeight,
            viewportHeightPx = availableHeightPx,
            isDark = isDark,
            cursorColor = cursorColor,
            cursorStyle = effectiveCursorStyle,
            showPromptMarks = config.render.showPromptMarks,
            baseTextStyle = baseTextStyle,
            textMeasurer = textMeasurer,
            enabled = enabled,
            onRequestFocus = onRequestFocus,
            colorScheme = effectiveColorScheme,
            selectionState = selectionState,
            searchState = searchState,
            touchScrollSendsWheelOnly = config.gestures.touchScrollSendsWheelOnly,
            gestureConfig = config.gestures,
            onSingleTap = onSingleTap,
            onStartDraggingStartCursor = onStartDraggingStartCursor,
            onUpdateStartCursor = onUpdateStartCursor,
            onFinalizeStartCursor = onFinalizeStartCursor,
            onStartDraggingEndCursor = onStartDraggingEndCursor,
            onUpdateEndCursor = onUpdateEndCursor,
            onFinalizeEndCursorAndCopy = onFinalizeEndCursorAndCopy,
            onExitCopyMode = onExitCopyMode,
            onLongPress = onLongPress,
            onUrlClick = onUrlClick,
            onMouseEvent = effectiveOnMouseEvent,
            onLog = onLog,
            selectionController = effectiveSelectionController,
            onStartDirectTouchSelection = onStartDirectTouchSelection,
            onRequestFocusOnly = onRequestFocusOnly,
            onPointerMouseEvent = effectiveOnPointerMouseEvent,
            isFocused = isFocusedState,
            cursorBlink = config.cursor.blink && (terminalState.cursorBlinkingOverride ?: true),
            cursorBlinkRateMs = config.cursor.blinkRateMs,
            contentPadding = contentPadding,
            cacheRowBatchCapacity = config.render.cacheRowBatchCapacity,
        )
    }
}

/**
 * Lightweight virtual view indexing scrollback and visible rows without ArrayList allocations.
 */
private class VirtualTerminalList(
    private val scrollback: List<Array<TerminalCell>>,
    private val visibleRows: List<Array<TerminalCell>>,
) : AbstractList<Array<TerminalCell>>() {
    override val size: Int
        get() = scrollback.size + visibleRows.size

    override fun get(index: Int): Array<TerminalCell> {
        if (index < scrollback.size) {
            return scrollback[index]
        }
        val visibleIndex = index - scrollback.size
        if (visibleIndex >= visibleRows.size) {
            throw IndexOutOfBoundsException("Index: $index, Size: $size")
        }
        return visibleRows[visibleIndex]
    }
}
