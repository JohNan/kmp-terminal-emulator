package com.johnan.terminal.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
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
import com.johnan.terminal.core.PromptMarkType
import com.johnan.terminal.core.SearchOptions
import com.johnan.terminal.core.SearchState
import com.johnan.terminal.core.SelectionState
import com.johnan.terminal.core.TerminalCell
import com.johnan.terminal.core.TerminalColorScheme
import com.johnan.terminal.core.TerminalMatch
import com.johnan.terminal.core.TerminalProgressState
import com.johnan.terminal.core.TerminalScreenState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    onSearch: ((query: String, options: SearchOptions) -> List<TerminalMatch>)? = null,
    onSearchStateChange: ((SearchState) -> Unit)? = null,
    onSearchOpen: (() -> Unit)? = null,
    onThemeChanged: ((Boolean) -> Unit)? = null,
    isVisible: Boolean = true,
    onVisibilityChanged: ((Boolean) -> Unit)? = null,
    onCopyLastCommandOutput: ((String) -> Unit)? = null,
    onPromptActionsAvailable: ((TerminalPromptActions) -> Unit)? = null,
    onFontSizeChange: ((Float) -> Unit)? = null,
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

    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val coroutineScope = rememberCoroutineScope()

    val currentTerminalState by rememberUpdatedState(terminalState)
    val currentOnInput by rememberUpdatedState(onInput)
    val currentOnThemeChanged by rememberUpdatedState(onThemeChanged)
    val currentOnVisibilityChanged by rememberUpdatedState(onVisibilityChanged)
    val currentOnCopyLastCommandOutput by rememberUpdatedState(onCopyLastCommandOutput)

    var themeInitialized by remember { mutableStateOf(false) }
    var lastReportedDark by remember { mutableStateOf(isDark) }
    LaunchedEffect(isDark) {
        if (!themeInitialized) {
            themeInitialized = true
            lastReportedDark = isDark
            currentOnThemeChanged?.invoke(isDark)
        } else if (lastReportedDark != isDark) {
            lastReportedDark = isDark
            val callback = currentOnThemeChanged
            if (callback != null) {
                callback(isDark)
            } else if (currentTerminalState.themeReportingEnabled) {
                currentOnInput(if (isDark) "\u001B[?997;1n" else "\u001B[?997;2n")
            }
        }
    }

    var visibilityInitialized by remember { mutableStateOf(false) }
    var lastReportedVisible by remember { mutableStateOf(isVisible) }
    LaunchedEffect(isVisible) {
        if (!visibilityInitialized) {
            visibilityInitialized = true
            lastReportedVisible = isVisible
            currentOnVisibilityChanged?.invoke(isVisible)
        } else if (lastReportedVisible != isVisible) {
            lastReportedVisible = isVisible
            val callback = currentOnVisibilityChanged
            if (callback != null) {
                callback(isVisible)
            } else if (currentTerminalState.visibilityReportingEnabled) {
                currentOnInput(if (isVisible) "\u001B[?999;1n" else "\u001B[?999;2n")
            }
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (lastReportedVisible) {
                lastReportedVisible = false
                val callback = currentOnVisibilityChanged
                if (callback != null) {
                    callback(false)
                } else if (currentTerminalState.visibilityReportingEnabled) {
                    currentOnInput("\u001B[?999;2n")
                }
            }
        }
    }

    val externalFontSizeSp = if (fontSize != 14f) fontSize else config.typography.fontSize.value
    val defaultFontSizeSp = remember { externalFontSizeSp }
    var internalFontSizeSp by remember(externalFontSizeSp) { mutableFloatStateOf(externalFontSizeSp) }
    val currentFontSizeSp by rememberUpdatedState(internalFontSizeSp)
    val currentOnFontSizeChange by rememberUpdatedState(onFontSizeChange)

    val applyFontSize: (Float) -> Unit = { nextSp ->
        val minSp = minOf(config.gestures.minFontSizeSp, config.gestures.maxFontSizeSp)
        val maxSp = maxOf(config.gestures.minFontSizeSp, config.gestures.maxFontSizeSp)
        val clamped = nextSp.coerceIn(minSp, maxSp)
        if (clamped != internalFontSizeSp) {
            internalFontSizeSp = clamped
            currentOnFontSizeChange?.invoke(clamped)
        }
    }

    val baseFontSize = internalFontSizeSp.sp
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

    val currentCellHeight by rememberUpdatedState(cellHeight)
    var autoScrollEnabled by remember { mutableStateOf(true) }
    var isProgrammaticScroll by remember { mutableStateOf(false) }
    var forceScrollSignal by remember { mutableIntStateOf(0) }
    val lastHandledForceScrollSignal = remember { intArrayOf(0) }

    val jumpToPromptLine: (Int) -> Unit = { targetAbsLine ->
        val maxScroll = scrollState.maxValue
        val targetPx =
            calculatePromptScrollTargetPx(
                targetAbsLine = targetAbsLine,
                cellHeight = currentCellHeight,
                maxScroll = maxScroll,
            )
        autoScrollEnabled = maxScroll == 0 || targetPx >= maxScroll
        coroutineScope.launch {
            isProgrammaticScroll = true
            try {
                scrollState.animateScrollTo(targetPx)
            } finally {
                isProgrammaticScroll = false
            }
        }
    }

    val jumpToPreviousPrompt: () -> Boolean = {
        val currentTop = currentViewportTopLine(scrollState.value, currentCellHeight)
        val targetLine = findPreviousPromptLine(currentTerminalState.promptMarks, currentTop)
        if (targetLine != null) {
            jumpToPromptLine(targetLine)
            true
        } else {
            false
        }
    }

    val jumpToNextPrompt: () -> Boolean = {
        val currentTop = currentViewportTopLine(scrollState.value, currentCellHeight)
        val targetLine = findNextPromptLine(currentTerminalState.promptMarks, currentTop)
        if (targetLine != null) {
            jumpToPromptLine(targetLine)
            true
        } else {
            false
        }
    }

    val copyLastCommandOutput: () -> String? = {
        val output = currentTerminalState.extractLastCommandOutput()
        if (output != null) {
            val callback = currentOnCopyLastCommandOutput
            if (callback != null) {
                callback(output)
            } else {
                @Suppress("DEPRECATION")
                clipboardManager.setText(AnnotatedString(output))
            }
        }
        output
    }

    val promptActions =
        remember(scrollState, coroutineScope, clipboardManager) {
            TerminalPromptActions(
                jumpToPreviousPrompt = jumpToPreviousPrompt,
                jumpToNextPrompt = jumpToNextPrompt,
                copyLastCommandOutput = copyLastCommandOutput,
            )
        }
    LaunchedEffect(onPromptActionsAvailable, promptActions) {
        onPromptActionsAvailable?.invoke(promptActions)
    }

    val isSelfManagedSearch = onSearch != null && onSearchStateChange == null
    var internalSearchState by remember { mutableStateOf(searchState) }
    val effectiveSearchState = if (isSelfManagedSearch) internalSearchState else searchState
    val hasSearchHandler = onSearch != null || onSearchStateChange != null || onSearchOpen != null

    val currentSearchState by rememberUpdatedState(effectiveSearchState)
    val currentOnSearch by rememberUpdatedState(onSearch)
    val currentOnSearchStateChange by rememberUpdatedState(onSearchStateChange)

    val updateSearchState: (SearchState) -> Unit = { nextState ->
        if (isSelfManagedSearch) {
            internalSearchState = nextState
        }
        currentOnSearchStateChange?.invoke(nextState)
    }

    val openSearch: () -> Unit = {
        if (onSearchOpen != null) {
            onSearchOpen()
        } else {
            val opened = effectiveSearchState.copy(isVisible = true)
            val updated =
                if (onSearch != null && opened.query.isNotEmpty()) {
                    executeSearchState(opened, opened.query, opened.options, onSearch)
                } else {
                    opened
                }
            updateSearchState(updated)
        }
    }

    LaunchedEffect(
        terminalState.rows,
        terminalState.scrollback,
        effectiveSearchState.isVisible,
    ) {
        if (!currentSearchState.isVisible || currentSearchState.query.isEmpty() || currentOnSearch == null) {
            return@LaunchedEffect
        }
        delay(120L)
        val latestState = currentSearchState
        val searchFn = currentOnSearch ?: return@LaunchedEffect
        if (!latestState.isVisible || latestState.query.isEmpty()) {
            return@LaunchedEffect
        }
        val updated =
            executeSearchState(
                current = latestState,
                query = latestState.query,
                options = latestState.options,
                search = searchFn,
            )
        if (updated.matches != latestState.matches || updated.regexError != latestState.regexError) {
            val preservedIndex =
                when {
                    updated.matches.isEmpty() -> -1
                    latestState.currentMatchIndex in updated.matches.indices -> latestState.currentMatchIndex
                    else -> 0
                }
            val nextState = updated.copy(currentMatchIndex = preservedIndex)
            if (isSelfManagedSearch) {
                internalSearchState = nextState
            }
            currentOnSearchStateChange?.invoke(nextState)
        }
    }

    @Suppress("UnusedBoxWithConstraintsScope")
    BoxWithConstraints(
        modifier =
            modifier.onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }
                val shortcut =
                    resolveTerminalShortcut(
                        key = keyEvent.key,
                        isCtrl = keyEvent.isCtrlPressed,
                        isShift = keyEvent.isShiftPressed,
                        isAlt = keyEvent.isAltPressed,
                        isMeta = keyEvent.isMetaPressed,
                        hasSearchHandler = hasSearchHandler,
                        hasPromptMarks =
                            currentTerminalState.promptMarks.any { it.type == PromptMarkType.PROMPT_START },
                        enableZoomShortcuts = true,
                    )
                when (shortcut) {
                    TerminalShortcut.OPEN_SEARCH -> {
                        openSearch()
                        true
                    }
                    TerminalShortcut.JUMP_PREVIOUS_PROMPT -> {
                        jumpToPreviousPrompt()
                        true
                    }
                    TerminalShortcut.JUMP_NEXT_PROMPT -> {
                        jumpToNextPrompt()
                        true
                    }
                    TerminalShortcut.ZOOM_IN -> {
                        applyFontSize(
                            stepFontSizeSp(
                                currentSp = currentFontSizeSp,
                                deltaSp = 1f,
                                minSp = config.gestures.minFontSizeSp,
                                maxSp = config.gestures.maxFontSizeSp,
                            ),
                        )
                        true
                    }
                    TerminalShortcut.ZOOM_OUT -> {
                        applyFontSize(
                            stepFontSizeSp(
                                currentSp = currentFontSizeSp,
                                deltaSp = -1f,
                                minSp = config.gestures.minFontSizeSp,
                                maxSp = config.gestures.maxFontSizeSp,
                            ),
                        )
                        true
                    }
                    TerminalShortcut.ZOOM_RESET -> {
                        applyFontSize(defaultFontSizeSp)
                        true
                    }
                    null -> false
                }
            },
    ) {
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
            terminalState.isAlternateScreen,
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

            val targetScroll = if (terminalState.isAlternateScreen) {
                if (scrollState.value != 0) 0 else null
            } else {
                val cursorY = (cursorRow + scrollbackLineCount) * cellHeight
                calculateTargetScrollOffset(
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
            }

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
        var composingText by remember { mutableStateOf("") }

        LaunchedEffect(enabled, selectionState) {
            if (!enabled || selectionState !is SelectionState.None) {
                composingText = ""
            }
        }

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
                        .onFocusChanged { focusState ->
                            val transition =
                                resolveFocusTransition(
                                    hasFocus = focusState.hasFocus,
                                    focusInitialized = focusInitialized,
                                    previousFocused = isFocusedState,
                                    hasComposingText = composingText.isNotEmpty(),
                                    focusReportingEnabled = currentTerminalState.focusReportingEnabled,
                                )
                            focusInitialized = true
                            if (transition.shouldClearComposing) {
                                composingText = ""
                            }
                            isFocusedState = transition.isFocused
                            transition.focusReportSequence?.let(currentOnInput)
                        },
                focusOnlySignal = localFocusOnlySignal,
                suppressSoftKeyboardForMouse = config.gestures.suppressSoftKeyboardForMouse,
                kittyKeyboardFlags = terminalState.kittyKeyboardFlags,
                onComposingTextChange = { composingText = it },
                enableImeComposing = config.gestures.enableImeComposing,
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
            remember(
                onMouseEvent,
                onInput,
                terminalState.sgrMouseModeEnabled,
                terminalState.sgrPixelsMouseModeEnabled,
            ) {
                { event ->
                    if (terminalState.sgrPixelsMouseModeEnabled) {
                        event.encode(terminalState.sgrMouseModeEnabled, true)?.let(onInput)
                    } else if (onMouseEvent != null &&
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
                        event.encode(terminalState.sgrMouseModeEnabled, false)?.let(onInput)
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
            searchState = effectiveSearchState,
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
            showUrlHoverPill = config.render.showUrlHoverPill,
            composingText = composingText,
            currentFontSizeSp = internalFontSizeSp,
            onPinchFontSizeChange = applyFontSize,
            minZoomFontSizeSp = config.gestures.minFontSizeSp,
            maxZoomFontSizeSp = config.gestures.maxFontSizeSp,
            enableAccessibilityLiveRegion = config.render.enableAccessibilityLiveRegion,
            accessibilityAnnouncementThrottleMs = config.render.accessibilityAnnouncementThrottleMs,
        )

        val progressInfo = terminalState.progress
        if (config.render.showProgressBar && progressInfo != null) {
            val progressColor =
                when (progressInfo.state) {
                    TerminalProgressState.NORMAL,
                    TerminalProgressState.INDETERMINATE,
                    -> Color(0xFF29B6F6)
                    TerminalProgressState.ERROR -> Color(0xFFEF5350)
                    TerminalProgressState.PAUSED -> Color(0xFFFFB300)
                }
            val progressModifier =
                Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .height(3.dp)
            val progressValue = progressInfo.progress
            if (progressInfo.state != TerminalProgressState.INDETERMINATE && progressValue != null) {
                LinearProgressIndicator(
                    progress = { progressValue.coerceIn(0, 100) / 100f },
                    modifier = progressModifier,
                    color = progressColor,
                    trackColor = Color.Transparent,
                )
            } else {
                LinearProgressIndicator(
                    modifier = progressModifier,
                    color = progressColor,
                    trackColor = Color.Transparent,
                )
            }
        }

        if (effectiveSearchState.isVisible && (onSearch != null || onSearchStateChange != null)) {
            TerminalSearchBar(
                searchState = effectiveSearchState,
                onQueryChange = { newQuery ->
                    val nextState =
                        if (onSearch != null) {
                            executeSearchState(
                                current = effectiveSearchState,
                                query = newQuery,
                                options = effectiveSearchState.options,
                                search = onSearch,
                            )
                        } else {
                            effectiveSearchState.copy(query = newQuery)
                        }
                    updateSearchState(nextState)
                },
                onOptionsChange = { newOptions ->
                    val nextState =
                        if (onSearch != null) {
                            executeSearchState(
                                current = effectiveSearchState,
                                query = effectiveSearchState.query,
                                options = newOptions,
                                search = onSearch,
                            )
                        } else {
                            effectiveSearchState.copy(options = newOptions)
                        }
                    updateSearchState(nextState)
                },
                onNextMatch = {
                    val nextIndex =
                        stepSearchMatchIndex(
                            currentIndex = effectiveSearchState.currentMatchIndex,
                            matchCount = effectiveSearchState.matches.size,
                            forward = true,
                        )
                    updateSearchState(effectiveSearchState.copy(currentMatchIndex = nextIndex))
                },
                onPreviousMatch = {
                    val prevIndex =
                        stepSearchMatchIndex(
                            currentIndex = effectiveSearchState.currentMatchIndex,
                            matchCount = effectiveSearchState.matches.size,
                            forward = false,
                        )
                    updateSearchState(effectiveSearchState.copy(currentMatchIndex = prevIndex))
                },
                onClose = {
                    updateSearchState(effectiveSearchState.copy(isVisible = false))
                    onRequestFocusOnly()
                },
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
                colorScheme = effectiveColorScheme,
            )
        }
    }
}

internal data class FocusTransitionResult(
    val isFocused: Boolean,
    val shouldClearComposing: Boolean,
    val focusReportSequence: String?,
)

internal fun resolveFocusTransition(
    hasFocus: Boolean,
    focusInitialized: Boolean,
    previousFocused: Boolean,
    hasComposingText: Boolean,
    focusReportingEnabled: Boolean,
): FocusTransitionResult {
    val shouldClearComposing = !hasFocus && hasComposingText
    if (!focusInitialized) {
        return FocusTransitionResult(
            isFocused = hasFocus,
            shouldClearComposing = shouldClearComposing,
            focusReportSequence = null,
        )
    }
    if (previousFocused != hasFocus) {
        val report =
            if (focusReportingEnabled) {
                if (hasFocus) "\u001B[I" else "\u001B[O"
            } else {
                null
            }
        return FocusTransitionResult(
            isFocused = hasFocus,
            shouldClearComposing = shouldClearComposing,
            focusReportSequence = report,
        )
    }
    return FocusTransitionResult(
        isFocused = previousFocused,
        shouldClearComposing = shouldClearComposing,
        focusReportSequence = null,
    )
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
