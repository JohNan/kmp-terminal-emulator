package com.johnan.terminal.core

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import com.johnan.terminal.ui.MAX_WHEEL_STEPS_PER_EVENT
import com.johnan.terminal.ui.RenderBatch
import com.johnan.terminal.ui.calculateBatches
import com.johnan.terminal.ui.calculateVisibleRowRange
import com.johnan.terminal.ui.consumeWheelSteps
import com.johnan.terminal.ui.resolveBatchColors
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TerminalCanvasTest {
    @Test
    fun testCalculateVisibleRowRangeAtTopReturnsOnlyViewportRows() {
        val totalRows = 10_000
        val cellHeight = 40f
        val viewportHeight = 1000f
        val scrollOffset = 0f

        val range = calculateVisibleRowRange(
            scrollOffset = scrollOffset,
            viewportHeight = viewportHeight,
            cellHeight = cellHeight,
            totalRows = totalRows,
            overscanRows = 1,
        )

        assertEquals(0, range.first)
        // 1000 / 40 = 25 rows + 1 (partial) + 1 (overscan) = row index 27 exclusive (0 until 27 -> 27 rows)
        assertEquals(26, range.last)
        assertEquals(27, range.count())
        assertTrue(range.count() < 100, "Should only render visible rows plus overscan, never all $totalRows rows")
    }

    @Test
    fun testCalculateVisibleRowRangeInMiddleReturnsExactWindow() {
        val totalRows = 10_000
        val cellHeight = 40f
        val viewportHeight = 1000f
        val scrollOffset = 5000f // row 125

        val range = calculateVisibleRowRange(
            scrollOffset = scrollOffset,
            viewportHeight = viewportHeight,
            cellHeight = cellHeight,
            totalRows = totalRows,
            overscanRows = 1,
        )

        assertEquals(124, range.first) // 125 - 1 overscan
        assertEquals(151, range.last) // 125 + 25 + 1 + 1 = 152 exclusive -> last index 151
        assertEquals(28, range.count())
    }

    @Test
    fun testCalculateVisibleRowRangeAtBottomClampsToTotalRows() {
        val totalRows = 10_000
        val cellHeight = 40f
        val viewportHeight = 1000f
        val maxScroll = (totalRows * cellHeight) - viewportHeight // 399,000f

        val range = calculateVisibleRowRange(
            scrollOffset = maxScroll,
            viewportHeight = viewportHeight,
            cellHeight = cellHeight,
            totalRows = totalRows,
            overscanRows = 1,
        )

        assertEquals(9974, range.first)
        assertEquals(9999, range.last)
        assertEquals(26, range.count())
    }

    @Test
    fun testCalculateVisibleRowRangeEdgeCases() {
        // Zero rows
        assertTrue(calculateVisibleRowRange(0f, 1000f, 40f, 0).isEmpty())

        // Zero cell height
        assertTrue(calculateVisibleRowRange(0f, 1000f, 0f, 100).isEmpty())

        // Zero viewport height
        assertTrue(calculateVisibleRowRange(0f, 0f, 40f, 100).isEmpty())

        // Negative scroll offset should clamp to 0
        val negativeRange = calculateVisibleRowRange(-500f, 1000f, 40f, 100)
        assertEquals(0, negativeRange.first)
    }

    @Test
    fun testCalculateBatchesShouldUseRawColorsAndCaptureReverseFlag() {
        val row = arrayOf(
            TerminalCell(
                char = 'A',
                foregroundColor = TerminalColor.Standard(1),
                backgroundColor = TerminalColor.Standard(2),
                reverse = false
            ),
            TerminalCell(
                char = 'B',
                foregroundColor = TerminalColor.Standard(1),
                backgroundColor = TerminalColor.Standard(2),
                reverse = true
            )
        )
        val sb = StringBuilder()

        val batches = ArrayList<RenderBatch>()
        calculateBatches(row, sb, batches)

        assertEquals(2, batches.size)

        // Batch 1: Normal
        assertEquals("A", batches[0].text)
        assertEquals(TerminalColor.Standard(1), batches[0].fgColor)
        assertEquals(TerminalColor.Standard(2), batches[0].bgColor)
        assertEquals(false, batches[0].reverse)

        // Batch 2: Reversed
        assertEquals("B", batches[1].text)
        assertEquals(TerminalColor.Standard(1), batches[1].fgColor)
        assertEquals(TerminalColor.Standard(2), batches[1].bgColor)
        assertEquals(true, batches[1].reverse)
    }

    @Test
    fun testResolveBatchColorsShouldInvertColorsWhenReverseIsTrue() {
        val ansiColors = Array(16) { Color.Black }
        val baseTextStyle = TextStyle(color = Color.White)
        val terminalBackgroundColor = Color.Black

        // Case 1: Normal (Default Fg/Bg)
        val batchNormal = RenderBatch(
            startCol = 0,
            length = 1,
            text = "A",
            fgColor = TerminalColor.Default,
            bgColor = TerminalColor.Default,
            bold = false,
            underline = false,
            reverse = false,
            strikethrough = false,
            overline = false,
            conceal = false
        )

        resolveBatchColors(batchNormal, ansiColors, baseTextStyle, terminalBackgroundColor, null, true)

        assertEquals(baseTextStyle.color, batchNormal.resolvedFg)
        assertEquals(Color.Transparent, batchNormal.resolvedBg)

        // Case 2: Reversed (Default Fg/Bg) -> Should invert
        val batchReversed = RenderBatch(
            startCol = 0,
            length = 1,
            text = "A",
            fgColor = TerminalColor.Default,
            bgColor = TerminalColor.Default,
            bold = false,
            underline = false,
            reverse = true,
            strikethrough = false,
            overline = false,
            conceal = false
        )

        resolveBatchColors(batchReversed, ansiColors, baseTextStyle, terminalBackgroundColor, null, true)

        assertEquals(terminalBackgroundColor, batchReversed.resolvedFg)
        assertEquals(baseTextStyle.color, batchReversed.resolvedBg)
    }

    @Test
    fun testResolveBatchColorsShouldInvertExplicitColors() {
        val ansiColors = Array(16) {
            if (it == 1) {
                Color.Red
            } else if (it == 4) {
                Color.Blue
            } else {
                Color.Black
            }
        }
        val baseTextStyle = TextStyle(color = Color.White)
        val terminalBackgroundColor = Color.Black

        val batch = RenderBatch(
            startCol = 0,
            length = 1,
            text = "A",
            fgColor = TerminalColor.Standard(1),
            bgColor = TerminalColor.Standard(4),
            bold = false,
            underline = false,
            reverse = true,
            strikethrough = false,
            overline = false,
            conceal = false
        )

        resolveBatchColors(batch, ansiColors, baseTextStyle, terminalBackgroundColor, null, true)

        assertEquals(Color.Blue, batch.resolvedFg)
        assertEquals(Color.Red, batch.resolvedBg)
    }

    @Test
    fun testResolveBatchColorsScalesAlphaWhenDimIsTrue() {
        val ansiColors = Array(16) { if (it == 2) Color.Green else Color.Black }
        val baseTextStyle = TextStyle(color = Color.White)
        val terminalBackgroundColor = Color.Black

        val batch = RenderBatch(
            startCol = 0,
            length = 1,
            text = "D",
            fgColor = TerminalColor.Standard(2),
            bgColor = TerminalColor.Default,
            bold = false,
            underline = true,
            reverse = false,
            strikethrough = false,
            overline = false,
            conceal = false,
            dim = true,
        )

        resolveBatchColors(batch, ansiColors, baseTextStyle, terminalBackgroundColor, null, true)

        assertEquals(Color.Green.copy(alpha = 0.6f), batch.resolvedFg)
        assertEquals(Color.Transparent, batch.resolvedBg)
        assertEquals(Color.Green.copy(alpha = 0.6f), batch.resolvedUnderlineColor)
    }

    @Test
    fun testResolveBatchColorsAppliesDynamicPaletteOverridesForPalette256() {
        val ansiColors = Array(16) { if (it == 1) Color.Red else Color.Black }
        val baseTextStyle = TextStyle(color = Color.White)
        val terminalBackgroundColor = Color.Black
        val overrides = mapOf(
            42 to 0x112233,
            99 to 0x445566,
            150 to 0xAABBCC,
        )

        val batch = RenderBatch(
            startCol = 0,
            length = 1,
            text = "P",
            fgColor = TerminalColor.Palette256(42),
            bgColor = TerminalColor.Palette256(99),
            bold = false,
            underline = true,
            reverse = false,
            strikethrough = false,
            overline = false,
            conceal = false,
            underlineColor = TerminalColor.Palette256(150),
        )

        resolveBatchColors(
            batch = batch,
            ansiColors = ansiColors,
            baseTextStyle = baseTextStyle,
            terminalBackgroundColor = terminalBackgroundColor,
            colorScheme = null,
            isDark = true,
            dynamicPaletteOverrides = overrides,
        )

        assertEquals(Color(0xFF112233), batch.resolvedFg)
        assertEquals(Color(0xFF445566), batch.resolvedBg)
        assertEquals(Color(0xFFAABBCC), batch.resolvedUnderlineColor)

        val standardBatch = RenderBatch(
            startCol = 0,
            length = 1,
            text = "S",
            fgColor = TerminalColor.Standard(1),
            bgColor = TerminalColor.Default,
            bold = false,
            underline = false,
            reverse = false,
            strikethrough = false,
            overline = false,
            conceal = false,
        )

        resolveBatchColors(
            batch = standardBatch,
            ansiColors = ansiColors,
            baseTextStyle = baseTextStyle,
            terminalBackgroundColor = terminalBackgroundColor,
            colorScheme = null,
            isDark = true,
            dynamicPaletteOverrides = mapOf(1 to 0x123456),
        )

        assertEquals(Color.Red, standardBatch.resolvedFg)
    }

    @Test
    fun testConsumeWheelStepsUpwardSwipeDoesNotDoubleExponentially() {
        val threshold = 35f
        var accumulatedDeltaY = 0f
        var totalWheelDownSteps = 0

        repeat(50) {
            accumulatedDeltaY += -35f
            val step = consumeWheelSteps(accumulatedDeltaY, threshold)
            assertEquals(0, step.wheelUpSteps)
            assertEquals(1, step.wheelDownSteps)
            assertEquals(0f, step.remainingDeltaY)
            accumulatedDeltaY = step.remainingDeltaY
            totalWheelDownSteps += step.wheelDownSteps
        }

        assertEquals(50, totalWheelDownSteps)
    }

    @Test
    fun testConsumeWheelStepsDownwardSwipeEmitsLinearWheelUp() {
        val threshold = 35f
        var accumulatedDeltaY = 0f
        var totalWheelUpSteps = 0

        repeat(50) {
            accumulatedDeltaY += 35f
            val step = consumeWheelSteps(accumulatedDeltaY, threshold)
            assertEquals(1, step.wheelUpSteps)
            assertEquals(0, step.wheelDownSteps)
            assertEquals(0f, step.remainingDeltaY)
            accumulatedDeltaY = step.remainingDeltaY
            totalWheelUpSteps += step.wheelUpSteps
        }

        assertEquals(50, totalWheelUpSteps)
    }

    @Test
    fun testConsumeWheelStepsPreservesFractionalRemainder() {
        val threshold = 35f

        val frame1 = consumeWheelSteps(-20f, threshold)
        assertEquals(0, frame1.wheelUpSteps)
        assertEquals(0, frame1.wheelDownSteps)
        assertEquals(-20f, frame1.remainingDeltaY)

        val frame2 = consumeWheelSteps(frame1.remainingDeltaY + -20f, threshold)
        assertEquals(0, frame2.wheelUpSteps)
        assertEquals(1, frame2.wheelDownSteps)
        assertEquals(-5f, frame2.remainingDeltaY)
    }

    @Test
    fun testConsumeWheelStepsClampsPathologicalAndNonFiniteDeltas() {
        val threshold = 35f

        val nonFiniteDeltas = listOf(Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, Float.NaN)
        for (delta in nonFiniteDeltas) {
            val result = consumeWheelSteps(delta, threshold)
            assertTrue(result.wheelUpSteps <= MAX_WHEEL_STEPS_PER_EVENT)
            assertTrue(result.wheelDownSteps <= MAX_WHEEL_STEPS_PER_EVENT)
            assertEquals(0, result.wheelUpSteps)
            assertEquals(0, result.wheelDownSteps)
            assertTrue(result.remainingDeltaY.isFinite())
            assertEquals(0f, result.remainingDeltaY)
        }

        val extremeDeltas = listOf(-1e9f, -1e12f, 1e12f, -Float.MAX_VALUE)
        for (delta in extremeDeltas) {
            val result = consumeWheelSteps(delta, threshold)
            assertTrue(result.wheelUpSteps <= MAX_WHEEL_STEPS_PER_EVENT)
            assertTrue(result.wheelDownSteps <= MAX_WHEEL_STEPS_PER_EVENT)
            if (delta < 0f) {
                assertEquals(0, result.wheelUpSteps)
                assertEquals(MAX_WHEEL_STEPS_PER_EVENT, result.wheelDownSteps)
            } else {
                assertEquals(MAX_WHEEL_STEPS_PER_EVENT, result.wheelUpSteps)
                assertEquals(0, result.wheelDownSteps)
            }
            assertTrue(result.remainingDeltaY.isFinite())
            assertTrue(result.remainingDeltaY > -threshold && result.remainingDeltaY < threshold)
        }

        val zeroThreshold = consumeWheelSteps(-35f, 0f)
        assertTrue(zeroThreshold.wheelUpSteps <= MAX_WHEEL_STEPS_PER_EVENT)
        assertTrue(zeroThreshold.wheelDownSteps <= MAX_WHEEL_STEPS_PER_EVENT)
        assertEquals(0, zeroThreshold.wheelUpSteps)
        assertEquals(0, zeroThreshold.wheelDownSteps)
        assertTrue(zeroThreshold.remainingDeltaY.isFinite())
        assertEquals(0f, zeroThreshold.remainingDeltaY)
    }
}
