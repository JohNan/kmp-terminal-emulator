package com.johnan.terminal.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import com.johnan.terminal.core.TerminalImagePlacement
import kotlin.test.Test
import kotlin.test.assertEquals

class TgkUiTest {
    @Test
    fun computeKittyPlacementDestSizeDefaultsToSourcePixels() {
        val placement = TerminalImagePlacement(
            imageId = 1,
            placementId = 1,
            anchorLine = 0,
            col = 0,
            cols = 10,
            rows = 5,
            explicitCols = 0,
            explicitRows = 0,
        )
        assertEquals(
            IntSize(120, 80),
            computeKittyPlacementDestSize(placement, srcW = 120, srcH = 80, cellWidth = 10f, cellHeight = 20f),
        )
    }

    @Test
    fun computeKittyPlacementDestSizePreservesAspectRatioForExplicitCols() {
        val placement = TerminalImagePlacement(
            imageId = 1,
            placementId = 1,
            anchorLine = 0,
            col = 0,
            cols = 10,
            rows = 5,
            explicitCols = 6,
            explicitRows = 0,
        )
        // dstW = 6 * 10 = 60, dstH = 60 * 100 / 200 = 30
        assertEquals(
            IntSize(60, 30),
            computeKittyPlacementDestSize(placement, srcW = 200, srcH = 100, cellWidth = 10f, cellHeight = 20f),
        )
    }

    @Test
    fun computeKittyPlacementDestSizePreservesAspectRatioForExplicitRows() {
        val placement = TerminalImagePlacement(
            imageId = 1,
            placementId = 1,
            anchorLine = 0,
            col = 0,
            cols = 10,
            rows = 5,
            explicitCols = 0,
            explicitRows = 4,
        )
        // dstH = 4 * 20 = 80, dstW = 80 * 200 / 100 = 160
        assertEquals(
            IntSize(160, 80),
            computeKittyPlacementDestSize(placement, srcW = 200, srcH = 100, cellWidth = 10f, cellHeight = 20f),
        )
    }

    @Test
    fun computeKittyPlacementDestSizeUsesExplicitColsAndRows() {
        val placement = TerminalImagePlacement(
            imageId = 1,
            placementId = 1,
            anchorLine = 0,
            col = 0,
            cols = 10,
            rows = 5,
            explicitCols = 5,
            explicitRows = 3,
        )
        assertEquals(
            IntSize(50, 60),
            computeKittyPlacementDestSize(placement, srcW = 200, srcH = 100, cellWidth = 10f, cellHeight = 20f),
        )
    }

    @Test
    fun computeKittyPlacementDestSizeHandlesNonPositiveSourceDimensions() {
        val placement = TerminalImagePlacement(
            imageId = 1,
            placementId = 1,
            anchorLine = 0,
            col = 0,
            cols = 4,
            rows = 2,
            explicitCols = 4,
            explicitRows = 2,
        )
        assertEquals(
            IntSize(0, 0),
            computeKittyPlacementDestSize(placement, srcW = 0, srcH = 100, cellWidth = 10f, cellHeight = 20f),
        )
        assertEquals(
            IntSize(0, 0),
            computeKittyPlacementDestSize(placement, srcW = 100, srcH = -5, cellWidth = 10f, cellHeight = 20f),
        )
    }

    @Test
    fun computeViewportPixelCoordsSubtractsScrollbackAndClamps() {
        // Viewport: 20 cols * 10px = 200px wide (0..199), 10 rows * 20px = 200px tall (0..199)
        // Scrollback: 5 lines * 20px = 100px
        val inside = computeViewportPixelCoords(
            offset = Offset(45f, 130f),
            cellWidth = 10f,
            cellHeight = 20f,
            scrollbackLineCount = 5,
            visibleRows = 10,
            cols = 20,
        )
        assertEquals(Pair(45, 30), inside)

        val withVerticalOffset = computeViewportPixelCoords(
            offset = Offset(45f, 145f),
            cellWidth = 10f,
            cellHeight = 20f,
            scrollbackLineCount = 5,
            visibleRows = 10,
            cols = 20,
            verticalOffset = 15f,
        )
        assertEquals(Pair(45, 30), withVerticalOffset)

        val negativeClamped = computeViewportPixelCoords(
            offset = Offset(-12f, 50f),
            cellWidth = 10f,
            cellHeight = 20f,
            scrollbackLineCount = 5,
            visibleRows = 10,
            cols = 20,
        )
        assertEquals(Pair(0, 0), negativeClamped)

        val maxClamped = computeViewportPixelCoords(
            offset = Offset(500f, 900f),
            cellWidth = 10f,
            cellHeight = 20f,
            scrollbackLineCount = 5,
            visibleRows = 10,
            cols = 20,
        )
        assertEquals(Pair(199, 199), maxClamped)
    }

    @Test
    fun alternateScreenPlacementAlignsToViewportOrigin() {
        val visibleRange = calculateVisibleRowRange(
            scrollOffset = 0f,
            viewportHeight = 26 * 34f,
            cellHeight = 34f,
            totalRows = 26,
            overscanRows = 1,
        )
        assertEquals(0 until 26, visibleRange)

        val fullscreenPlacement = TerminalImagePlacement(
            imageId = 1,
            placementId = 1,
            anchorLine = 0,
            col = 0,
            cols = 120,
            rows = 26,
            explicitCols = 120,
            explicitRows = 26,
        )
        assertEquals(
            IntSize(1800, 884),
            computeKittyPlacementDestSize(
                placement = fullscreenPlacement,
                srcW = 1800,
                srcH = 884,
                cellWidth = 15f,
                cellHeight = 34f,
            ),
        )
    }
}
