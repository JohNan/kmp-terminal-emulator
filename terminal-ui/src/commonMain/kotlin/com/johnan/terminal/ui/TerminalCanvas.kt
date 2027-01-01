package com.johnan.terminal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.johnan.terminal.core.KittyAnimationState
import com.johnan.terminal.core.MouseEvent
import com.johnan.terminal.core.PointerMouseEvent
import com.johnan.terminal.core.PromptMark
import com.johnan.terminal.core.PromptMarkType
import com.johnan.terminal.core.ScreenBuffer
import com.johnan.terminal.core.SearchState
import com.johnan.terminal.core.SelectionState
import com.johnan.terminal.core.TerminalCell
import com.johnan.terminal.core.TerminalColorScheme
import com.johnan.terminal.core.TerminalScreenState
import kotlinx.coroutines.delay

/**
 * Renders terminal character grid cells, cursor styles, highlights, and gesture overlays via hardware-accelerated Canvas.
 */
@Composable
fun TerminalCanvas(
    modifier: Modifier = Modifier,
    terminalState: TerminalScreenState,
    allRows: List<Array<TerminalCell>>,
    scrollbackLineCount: Int,
    scrollState: ScrollState,
    cellWidth: Float,
    cellHeight: Float,
    totalHeight: Dp,
    viewportHeightPx: Float = 0f,
    isDark: Boolean,
    cursorColor: Color,
    cursorStyle: TerminalCursorStyle = TerminalCursorStyle.BLOCK,
    showPromptMarks: Boolean = true,
    baseTextStyle: TextStyle,
    textMeasurer: TextMeasurer,
    enabled: Boolean,
    onRequestFocus: () -> Unit,
    colorScheme: TerminalColorScheme? = null,
    selectionState: SelectionState = SelectionState.None,
    searchState: SearchState = SearchState(),
    touchScrollSendsWheelOnly: Boolean = false,
    gestureConfig: TerminalGestureConfig = TerminalGestureConfig(
        touchScrollSendsWheelOnly = touchScrollSendsWheelOnly,
    ),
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
    showUrlHoverPill: Boolean = true,
    composingText: String = "",
    currentFontSizeSp: Float = 14f,
    onPinchFontSizeChange: ((Float) -> Unit)? = null,
    minZoomFontSizeSp: Float = 8f,
    maxZoomFontSizeSp: Float = 32f,
    enableAccessibilityLiveRegion: Boolean = true,
    accessibilityAnnouncementThrottleMs: Long = 500L,
) {
    val terminalCols = terminalState.cols
    val density = LocalDensity.current

    val onSingleTapState = rememberUpdatedState(onSingleTap)
    val onLongPressState = rememberUpdatedState(onLongPress)
    val onUrlClickState = rememberUpdatedState(onUrlClick)
    val onMouseEventState = rememberUpdatedState(onMouseEvent)
    val onPointerMouseEventState = rememberUpdatedState(onPointerMouseEvent)
    val onRequestFocusState = rememberUpdatedState(onRequestFocus)
    val onRequestFocusOnlyState = rememberUpdatedState(onRequestFocusOnly)

    val currentOnSingleTap by onSingleTapState
    val currentOnStartDraggingStartCursor by rememberUpdatedState(onStartDraggingStartCursor)
    val currentOnUpdateStartCursor by rememberUpdatedState(onUpdateStartCursor)
    val currentOnFinalizeStartCursor by rememberUpdatedState(onFinalizeStartCursor)
    val currentOnStartDraggingEndCursor by rememberUpdatedState(onStartDraggingEndCursor)
    val currentOnUpdateEndCursor by rememberUpdatedState(onUpdateEndCursor)
    val currentOnFinalizeEndCursorAndCopy by rememberUpdatedState(onFinalizeEndCursorAndCopy)
    val currentOnExitCopyMode by rememberUpdatedState(onExitCopyMode)

    val effectiveGestureConfig = remember(gestureConfig, touchScrollSendsWheelOnly) {
        gestureConfig.copy(
            touchScrollSendsWheelOnly = gestureConfig.touchScrollSendsWheelOnly || touchScrollSendsWheelOnly,
        )
    }
    val gestureConfigState = rememberUpdatedState(effectiveGestureConfig)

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
    val selectionControllerState = rememberUpdatedState(activeSelectionController)

    LaunchedEffect(searchState.currentMatchIndex, searchState.isVisible) {
        if (searchState.isVisible && searchState.matches.isNotEmpty() && searchState.currentMatchIndex >= 0) {
            val match = searchState.matches.getOrNull(searchState.currentMatchIndex) ?: return@LaunchedEffect
            if (scrollState.maxValue > 0) {
                val totalContentHeight = allRows.size * cellHeight
                val viewportHeight = totalContentHeight - scrollState.maxValue
                val matchY = match.startRow * cellHeight
                val targetScroll = (matchY - (viewportHeight / 2)).toInt()
                scrollState.animateScrollTo(targetScroll.coerceIn(0, scrollState.maxValue))
            }
        }
    }

    val stringBuilder = remember { StringBuilder() }
    val batchListBuilder = remember { ArrayList<RenderBatch>() }

    val terminalBackgroundColor =
        terminalState.dynamicBackgroundRgb?.let { Color(0xFF000000 or it.toLong()) }
            ?: colorScheme?.background
            ?: (if (isDark) Color(0xFF0D1117) else Color(0xFF1E1E1E))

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

    val ansiColors = remember(colorScheme, isDark, terminalState.dynamicPaletteOverrides) {
        calculateAnsiColors(colorScheme, isDark, terminalState.dynamicPaletteOverrides)
    }
    val glyphCache = remember(
        baseTextStyle.fontFamily,
        baseTextStyle.fontSize,
        baseTextStyle.letterSpacing,
        density,
    ) {
        TerminalGlyphCache<TextLayoutResult>()
    }
    val styleCache = remember(
        baseTextStyle.fontFamily,
        baseTextStyle.fontSize,
        baseTextStyle.letterSpacing,
    ) {
        TerminalStyleCache<TextStyle>()
    }
    val verticalOffset = 0f
    val isCopyMode = selectionState !is SelectionState.None

    val terminalColsState = rememberUpdatedState(terminalCols)
    val totalRowsState = rememberUpdatedState(allRows.size)
    val scrollbackLineCountState = rememberUpdatedState(scrollbackLineCount)
    val cellWidthState = rememberUpdatedState(cellWidth)
    val cellHeightState = rememberUpdatedState(cellHeight)
    val verticalOffsetState = rememberUpdatedState(verticalOffset)
    val terminalStateHolder = rememberUpdatedState(terminalState)
    val selectionStateHolder = rememberUpdatedState(selectionState)
    val allRowsState = rememberUpdatedState(allRows)

    var sgrBlinkVisible by remember { mutableStateOf(true) }
    val hasBlinkingText by remember(scrollState, cellHeight, viewportHeightPx) {
        derivedStateOf {
            val rows = allRowsState.value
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

    var hoveredUrl by remember { mutableStateOf<HoveredUrl?>(null) }

    LaunchedEffect(allRows) {
        val current = hoveredUrl ?: return@LaunchedEffect
        val rowData = allRows.getOrNull(current.row)
        if (rowData == null) {
            hoveredUrl = null
            return@LaunchedEffect
        }
        val ranges = ScreenBuffer.getUrlRanges(rowData)
        val stillValid = ranges.any { r ->
            r.startCol == current.startCol &&
                r.endCol == current.endCol &&
                (r.url ?: ScreenBuffer.extractUrl(rowData, r)) == current.url
        }
        if (!stillValid) {
            hoveredUrl = null
        }
    }

    val currentFontSizeSpState = rememberUpdatedState(currentFontSizeSp)
    val onPinchFontSizeChangeState = rememberUpdatedState(onPinchFontSizeChange)

    val composingLayout = remember(composingText, baseTextStyle) {
        if (composingText.isEmpty()) null else textMeasurer.measure(composingText, baseTextStyle)
    }

    val accessibilityVisibleRange by remember(scrollState, cellHeight, viewportHeightPx) {
        derivedStateOf {
            val rows = allRowsState.value
            val resolvedViewport = if (viewportHeightPx > 0f) {
                viewportHeightPx
            } else if (scrollState.viewportSize > 0) {
                scrollState.viewportSize.toFloat()
            } else {
                (cellHeight * rows.size - scrollState.maxValue).coerceAtLeast(cellHeight)
            }
            calculateVisibleRowRange(
                scrollOffset = scrollState.value.toFloat(),
                viewportHeight = resolvedViewport,
                cellHeight = cellHeight,
                totalRows = rows.size,
                overscanRows = 0,
            )
        }
    }

    val viewportAccessibilityText by remember {
        derivedStateOf {
            buildViewportAccessibilityText(allRowsState.value, accessibilityVisibleRange)
        }
    }

    val activeAnimationFrames = remember { mutableStateMapOf<Int, Int>() }
    LaunchedEffect(terminalState.images) {
        val keysToRemove = activeAnimationFrames.keys.filter { id ->
            val img = terminalState.images[id]
            img == null || img.animationState != KittyAnimationState.RUNNING || img.totalFrameCount <= 1
        }
        for (k in keysToRemove) {
            activeAnimationFrames.remove(k)
        }

        val runningIds = ArrayList<Int>()
        val remainingMs = HashMap<Int, Long>()
        val completedLoops = HashMap<Int, Int>()
        for ((id, img) in terminalState.images) {
            if (img.animationState == KittyAnimationState.RUNNING && img.totalFrameCount > 1) {
                val startFrame = (activeAnimationFrames[id] ?: img.currentFrameIndex)
                    .coerceIn(0, img.totalFrameCount - 1)
                activeAnimationFrames[id] = startFrame
                runningIds.add(id)
                remainingMs[id] = img.getFrameGapMs(startFrame).toLong().coerceAtLeast(16L)
                completedLoops[id] = 0
            }
        }
        while (remainingMs.isNotEmpty()) {
            var stepMs = Long.MAX_VALUE
            for ((_, rem) in remainingMs) {
                if (rem < stepMs) stepMs = rem
            }
            val delayMs = stepMs.coerceAtLeast(16L)
            delay(delayMs)
            for (i in 0 until runningIds.size) {
                val id = runningIds[i]
                val rem = remainingMs[id] ?: continue
                val img = terminalState.images[id] ?: run {
                    remainingMs.remove(id)
                    continue
                }
                val nextRem = rem - delayMs
                if (nextRem <= 0L) {
                    val curFrame = activeAnimationFrames[id] ?: img.currentFrameIndex
                    val nextFrame = (curFrame + 1) % img.totalFrameCount
                    if (nextFrame == 0 && img.loopCount > 1) {
                        val loops = (completedLoops[id] ?: 0) + 1
                        completedLoops[id] = loops
                        if (loops >= img.loopCount - 1) {
                            remainingMs.remove(id)
                            continue
                        }
                    }
                    activeAnimationFrames[id] = nextFrame
                    remainingMs[id] = img.getFrameGapMs(nextFrame).toLong().coerceAtLeast(16L)
                } else {
                    remainingMs[id] = nextRem
                }
            }
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(terminalBackgroundColor)
                .padding(contentPadding),
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .semantics {
                        contentDescription = "Terminal canvas"
                        stateDescription = buildCursorContextDescription(terminalStateHolder.value)
                        text = AnnotatedString(viewportAccessibilityText)
                    }
                    .then(
                        if (onPinchFontSizeChange != null) {
                            Modifier.terminalPinchToZoom(
                                gestureConfigState = gestureConfigState,
                                currentFontSizeSpState = currentFontSizeSpState,
                                minFontSizeSp = minZoomFontSizeSp,
                                maxFontSizeSp = maxZoomFontSizeSp,
                                onFontSizeChangeState = onPinchFontSizeChangeState,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .verticalScroll(
                        scrollState,
                        enabled =
                            selectionState is SelectionState.None ||
                                selectionState is SelectionState.CopyModeActive,
                    )
                    .background(terminalBackgroundColor)
                    .pointerHoverIcon(
                        resolveTerminalPointerIcon(
                            isHoveringUrl = hoveredUrl != null,
                            pointerShape = terminalState.pointerShape,
                        ),
                    )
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
                    .terminalStandardPointerInput(
                        mouseTrackingMode = terminalState.mouseTrackingMode,
                        effectiveGestureConfig = effectiveGestureConfig,
                        terminalState = terminalStateHolder,
                        allRowsState = allRowsState,
                        selectionState = selectionStateHolder,
                        gestureConfigState = gestureConfigState,
                        selectionControllerState = selectionControllerState,
                        cellWidthState = cellWidthState,
                        cellHeightState = cellHeightState,
                        verticalOffsetState = verticalOffsetState,
                        terminalColsState = terminalColsState,
                        totalRowsState = totalRowsState,
                        scrollbackLineCountState = scrollbackLineCountState,
                        onRequestFocusState = onRequestFocusState,
                        onRequestFocusOnlyState = onRequestFocusOnlyState,
                        onLongPressState = onLongPressState,
                        onUrlClickState = onUrlClickState,
                        onSingleTapState = onSingleTapState,
                        onMouseEventState = onMouseEventState,
                        onPointerMouseEventState = onPointerMouseEventState,
                    )
                    .terminalMouseWheelForwarding(
                        mouseTrackingMode = terminalState.mouseTrackingMode,
                        effectiveGestureConfig = effectiveGestureConfig,
                        terminalState = terminalStateHolder,
                        selectionState = selectionStateHolder,
                        gestureConfigState = gestureConfigState,
                        cellWidthState = cellWidthState,
                        cellHeightState = cellHeightState,
                        verticalOffsetState = verticalOffsetState,
                        terminalColsState = terminalColsState,
                        totalRowsState = totalRowsState,
                        scrollbackLineCountState = scrollbackLineCountState,
                        onMouseEventState = onMouseEventState,
                        onPointerMouseEventState = onPointerMouseEventState,
                    )
                    .terminalAllMotionHoverInput(
                        mouseTrackingMode = terminalState.mouseTrackingMode,
                        effectiveGestureConfig = effectiveGestureConfig,
                        terminalState = terminalStateHolder,
                        selectionState = selectionStateHolder,
                        cellWidthState = cellWidthState,
                        cellHeightState = cellHeightState,
                        verticalOffsetState = verticalOffsetState,
                        terminalColsState = terminalColsState,
                        totalRowsState = totalRowsState,
                        scrollbackLineCountState = scrollbackLineCountState,
                        onMouseEventState = onMouseEventState,
                        onPointerMouseEventState = onPointerMouseEventState,
                    )
                    .terminalUrlHoverDetection(
                        allRowsState = allRowsState,
                        gestureConfigState = gestureConfigState,
                        cellWidthState = cellWidthState,
                        cellHeightState = cellHeightState,
                        verticalOffsetState = verticalOffsetState,
                        terminalColsState = terminalColsState,
                        totalRowsState = totalRowsState,
                        scrollbackLineCountState = scrollbackLineCountState,
                        onHoveredUrlChanged = { next ->
                            if (hoveredUrl != next) {
                                hoveredUrl = next
                            }
                        },
                    ),
        ) {
            val imageBitmapCache = remember { LinkedHashMap<Long, TerminalBitmapCacheEntry>() }
            val bitmapScratch = remember { TerminalBitmapScratch() }
            syncImageBitmapCache(
                imageBitmapCache = imageBitmapCache,
                images = terminalState.images,
                activeAnimationFrames = activeAnimationFrames,
                scratch = bitmapScratch,
            )

            val reusablePath = remember { Path() }
            val visibleRowRenderData = remember { ArrayList<RowRenderData?>(64) }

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

                val placements = terminalState.imagePlacements
                val hasPlacements = placements.isNotEmpty()
                val vFirst = visibleRowRange.first
                val vLast = visibleRowRange.last
                val isVisibleRangeValid = !visibleRowRange.isEmpty()

                if (hasPlacements && isVisibleRangeValid) {
                    drawKittyPlacementsPass(
                        placements = placements,
                        images = terminalState.images,
                        imageBitmapCache = imageBitmapCache,
                        visibleFirst = vFirst,
                        visibleLast = vLast,
                        cellWidth = cellWidth,
                        cellHeight = cellHeight,
                        pass = KittyPlacementPass.UNDER_BG,
                        activeAnimationFrames = activeAnimationFrames,
                    )
                }

                visibleRowRenderData.clear()
                for (rowIndex in visibleRowRange) {
                    val row = allRows.getOrNull(rowIndex)
                    if (row == null) {
                        visibleRowRenderData.add(null)
                        continue
                    }
                    val y = rowIndex * cellHeight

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
                    visibleRowRenderData.add(cachedData)

                    val activeHover = hoveredUrl
                    if (activeHover != null && activeHover.row == rowIndex) {
                        val startX = activeHover.startCol * cellWidth
                        val endX = activeHover.endCol * cellWidth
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
                        val bgColor = batch.resolvedBg
                        if (bgColor != Color.Transparent &&
                            bgColor != terminalBackgroundColor &&
                            bgColor != Color.Unspecified
                        ) {
                            drawRect(
                                color = bgColor,
                                topLeft = Offset(batch.startCol * cellWidth, y),
                                size = Size(batch.length * cellWidth, cellHeight),
                            )
                        }
                    }

                    if (terminalState.images.isNotEmpty()) {
                        drawKittyUnicodePlaceholdersRow(
                            row = row,
                            y = y,
                            cellWidth = cellWidth,
                            cellHeight = cellHeight,
                            images = terminalState.images,
                            placements = placements,
                            imageBitmapCache = imageBitmapCache,
                            activeAnimationFrames = activeAnimationFrames,
                        )
                    }
                }

                if (hasPlacements && isVisibleRangeValid) {
                    drawKittyPlacementsPass(
                        placements = placements,
                        images = terminalState.images,
                        imageBitmapCache = imageBitmapCache,
                        visibleFirst = vFirst,
                        visibleLast = vLast,
                        cellWidth = cellWidth,
                        cellHeight = cellHeight,
                        pass = KittyPlacementPass.UNDER_TEXT,
                        activeAnimationFrames = activeAnimationFrames,
                    )
                }

                val strokeWidthLight = 1.dp.toPx()
                val strokeWidthHeavy = 2.5.dp.toPx()

                var visibleIdx = 0
                for (rowIndex in visibleRowRange) {
                    val cachedData = visibleRowRenderData[visibleIdx++] ?: continue
                    val y = rowIndex * cellHeight

                    for (i in 0 until cachedData.batches.size) {
                        val batch = cachedData.batches[i]
                        val x = batch.startCol * cellWidth
                        val batchWidth = batch.length * cellWidth

                        if (batch.text.isNotEmpty() && (!batch.blink || sgrBlinkVisible)) {
                            drawBatchGlyphs(
                                batch = batch,
                                x = x,
                                y = y,
                                cellWidth = cellWidth,
                                cellHeight = cellHeight,
                                strokeWidthLight = strokeWidthLight,
                                strokeWidthHeavy = strokeWidthHeavy,
                                baseTextStyle = baseTextStyle,
                                textMeasurer = textMeasurer,
                                glyphCache = glyphCache,
                                styleCache = styleCache,
                                reusablePath = reusablePath,
                            )
                        }

                        drawStyledUnderline(
                            batch = batch,
                            x = x,
                            y = y,
                            batchWidth = batchWidth,
                            cellHeight = cellHeight,
                            curlyUnderlinePath = reusablePath,
                        )

                        if (batch.overline) {
                            val overlineColor = if (batch.conceal) Color.Transparent else batch.resolvedFg
                            if (overlineColor != Color.Transparent) {
                                drawRect(
                                    color = overlineColor,
                                    topLeft = Offset(x, y),
                                    size = Size(batchWidth, strokeWidthLight),
                                )
                            }
                        }
                    }
                }
                visibleRowRenderData.clear()

                if (hasPlacements && isVisibleRangeValid) {
                    drawKittyPlacementsPass(
                        placements = placements,
                        images = terminalState.images,
                        imageBitmapCache = imageBitmapCache,
                        visibleFirst = vFirst,
                        visibleLast = vLast,
                        cellWidth = cellWidth,
                        cellHeight = cellHeight,
                        pass = KittyPlacementPass.OVER_TEXT,
                        activeAnimationFrames = activeAnimationFrames,
                    )
                }

                if (showPromptMarks && terminalState.promptMarks.isNotEmpty() && isVisibleRangeValid) {
                    val barWidth = 3.dp.toPx().coerceAtLeast(2f)
                    val barHeight = (cellHeight - 4f).coerceAtLeast(2f)
                    for (i in 0 until terminalState.promptMarks.size) {
                        val mark = terminalState.promptMarks[i]
                        if (mark.type != PromptMarkType.PROMPT_START) continue
                        if (mark.absoluteLine !in visibleRowRange) continue

                        var finishedMark: PromptMark? = null
                        for (j in (i + 1) until terminalState.promptMarks.size) {
                            val nextMark = terminalState.promptMarks[j]
                            if (nextMark.type == PromptMarkType.PROMPT_START) break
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

                        drawRect(
                            color = indicatorColor,
                            topLeft = Offset(0f, mark.absoluteLine * cellHeight + 2f),
                            size = Size(barWidth, barHeight),
                        )
                    }
                }

                val cursorRenderMode =
                    resolveCursorRenderMode(
                        cursorVisible = terminalState.cursorVisible,
                        enabled = enabled,
                        isFocused = isFocused,
                        cursorBlinkVisible = cursorBlinkVisible,
                        cursorStyle = cursorStyle,
                    )
                if (cursorRenderMode != CursorRenderMode.HIDDEN) {
                    val cursorX = terminalState.cursorCol * cellWidth
                    val cursorY = (terminalState.cursorRow + scrollbackLineCount) * cellHeight

                    when (cursorRenderMode) {
                        CursorRenderMode.HOLLOW_BLOCK -> {
                            drawRect(
                                color = cursorColor,
                                topLeft = Offset(cursorX, cursorY),
                                size = Size(cellWidth, cellHeight),
                                style = Stroke(width = 1.dp.toPx().coerceAtLeast(1f)),
                            )
                        }
                        CursorRenderMode.FILLED_BLOCK -> {
                            drawRect(
                                color = cursorColor,
                                topLeft = Offset(cursorX, cursorY),
                                size = Size(cellWidth, cellHeight),
                            )
                        }
                        CursorRenderMode.UNDERLINE -> {
                            val underlineHeight = 2.dp.toPx().coerceAtLeast(1f)
                            drawRect(
                                color = cursorColor,
                                topLeft = Offset(cursorX, cursorY + cellHeight - underlineHeight),
                                size = Size(cellWidth, underlineHeight),
                            )
                        }
                        CursorRenderMode.BEAM -> {
                            val beamWidth = 2.dp.toPx().coerceAtLeast(1f)
                            drawRect(
                                color = cursorColor,
                                topLeft = Offset(cursorX, cursorY),
                                size = Size(beamWidth, cellHeight),
                            )
                        }
                        CursorRenderMode.HIDDEN -> Unit
                    }
                }

                if (composingLayout != null && enabled) {
                    val cursorX = terminalState.cursorCol * cellWidth
                    val cursorY = (terminalState.cursorRow + scrollbackLineCount) * cellHeight
                    val compWidth = composingLayout.size.width.toFloat().coerceAtLeast(cellWidth)
                    val compHeight = cellHeight.coerceAtLeast(composingLayout.size.height.toFloat())
                    val maxDrawX = (size.width - compWidth).coerceAtLeast(0f)
                    val drawX = cursorX.coerceIn(0f, maxDrawX)

                    drawRect(
                        color = terminalBackgroundColor.copy(alpha = 0.92f),
                        topLeft = Offset(drawX, cursorY),
                        size = Size(compWidth, compHeight),
                    )
                    drawRect(
                        color = cursorColor.copy(alpha = 0.25f),
                        topLeft = Offset(drawX, cursorY),
                        size = Size(compWidth, compHeight),
                    )
                    drawText(
                        textLayoutResult = composingLayout,
                        topLeft = Offset(drawX, cursorY),
                    )
                    val underlineY = cursorY + cellHeight - 2f
                    drawLine(
                        color = Color(0xFF448AFF),
                        start = Offset(drawX, underlineY),
                        end = Offset((drawX + compWidth).coerceAtMost(size.width), underlineY),
                        strokeWidth = 2f,
                    )
                }
            }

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

            SearchOverlay(
                searchState = searchState,
                cellWidth = cellWidth,
                cellHeight = cellHeight,
                scrollbackLineCount = scrollbackLineCount,
                totalRows = allRows.size,
                scrollState = scrollState,
                viewportHeightPx = viewportHeightPx,
                cols = terminalCols,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(totalHeight),
            )
        }

        val currentHoveredUrl = hoveredUrl
        if (showUrlHoverPill && currentHoveredUrl != null) {
            Surface(
                modifier =
                    Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .widthIn(max = 420.dp),
                shape = RoundedCornerShape(6.dp),
                color = Color(0xCC161B22),
                contentColor = Color(0xFFE6EDF3),
                shadowElevation = 2.dp,
            ) {
                Text(
                    text = currentHoveredUrl.url,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        var liveAnnouncement by remember { mutableStateOf("") }
        if (enableAccessibilityLiveRegion) {
            val throttleMs = accessibilityAnnouncementThrottleMs.coerceAtLeast(100L)
            LaunchedEffect(enableAccessibilityLiveRegion, throttleMs) {
                var previousLines: List<String>? = null
                snapshotFlow { allRowsState.value to accessibilityVisibleRange }
                    .collect { (snapshotRows, snapshotRange) ->
                        val currentLines = extractViewportLines(snapshotRows, snapshotRange)
                        val prev = previousLines
                        if (prev == null) {
                            previousLines = currentLines
                            return@collect
                        }
                        val announcement = extractNewOutputAnnouncement(prev, currentLines)
                        if (!announcement.isNullOrBlank()) {
                            liveAnnouncement = announcement
                        }
                        previousLines = currentLines
                        delay(throttleMs)
                    }
            }
            Box(
                modifier =
                    Modifier
                        .size(1.dp)
                        .semantics {
                            liveRegion = LiveRegionMode.Polite
                            contentDescription = liveAnnouncement
                        },
            )
        }
    }
}

internal enum class CursorRenderMode {
    HIDDEN,
    HOLLOW_BLOCK,
    FILLED_BLOCK,
    UNDERLINE,
    BEAM,
}

internal fun resolveCursorRenderMode(
    cursorVisible: Boolean,
    enabled: Boolean,
    isFocused: Boolean,
    cursorBlinkVisible: Boolean,
    cursorStyle: TerminalCursorStyle,
): CursorRenderMode {
    if (!cursorVisible || !enabled) return CursorRenderMode.HIDDEN
    if (!isFocused && cursorStyle == TerminalCursorStyle.BLOCK) return CursorRenderMode.HOLLOW_BLOCK
    if (isFocused && !cursorBlinkVisible) return CursorRenderMode.HIDDEN
    return when (cursorStyle) {
        TerminalCursorStyle.BLOCK -> CursorRenderMode.FILLED_BLOCK
        TerminalCursorStyle.UNDERLINE -> CursorRenderMode.UNDERLINE
        TerminalCursorStyle.BEAM -> CursorRenderMode.BEAM
    }
}
