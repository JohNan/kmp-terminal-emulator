package com.johnan.terminal.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CompactRowStorageTest {
    @Test
    fun `fromRawColorInt round-trips all TerminalColor variants`() {
        val samples = listOf(
            TerminalColor.Default,
            TerminalColor.buildStandard(0),
            TerminalColor.buildStandard(15),
            TerminalColor.buildPalette256(42),
            TerminalColor.buildPalette256(255),
            TerminalColor.Rgb(0x12, 0xAB, 0xEF),
            TerminalColor.Rgb(0, 0, 0),
        )
        for (color in samples) {
            val raw = TerminalColor.toRawColorInt(color)
            assertEquals(color, TerminalColor.fromRawColorInt(raw))
        }
        assertEquals(TerminalColor.RAW_COLOR_DEFAULT, TerminalColor.toRawColorInt(TerminalColor.Default))
    }

    @Test
    fun `TerminalRow round-trips full attributes non-BMP glyphs and sparse side tables`() {
        val row = TerminalRow(12)
        val cell = TerminalCell(
            char = ' ',
            foregroundColor = TerminalColor.Rgb(0xAA, 0xBB, 0xCC),
            backgroundColor = TerminalColor.buildPalette256(200),
            bold = true,
            italic = true,
            underline = true,
            reverse = true,
            dim = true,
            blink = true,
            strikethrough = true,
            overline = true,
            conceal = true,
            codepoint = 0x1F680,
            width = 2,
            isWideSpacer = false,
            underlineColor = TerminalColor.buildStandard(9),
            kittyPlaceholderInfo = 123,
            underlineStyle = UnderlineStyle.CURLY,
            hyperlinkUrl = "https://example.com/docs",
        )
        val spacer = TerminalCell(
            char = ' ',
            foregroundColor = TerminalColor.Rgb(0xAA, 0xBB, 0xCC),
            backgroundColor = TerminalColor.buildPalette256(200),
            codepoint = ' '.code,
            width = 0,
            isWideSpacer = true,
        )

        row[0] = cell
        row[1] = spacer

        assertEquals(2, row.nonDefaultCells)
        assertEquals(cell, row[0])
        assertEquals(spacer, row[1])
        assertNull(row[2].hyperlinkUrl)
        assertEquals(TerminalCell.EMPTY, row[2])

        // Clearing removes sparse maps and restores empty state
        assertTrue(row.clearCells(0, 2))
        assertEquals(0, row.nonDefaultCells)
        assertTrue(row.isEmpty())
        assertNull(row.underlineColors)
        assertNull(row.kittyPlaceholderInfos)
        assertNull(row.hyperlinks)
    }

    @Test
    fun `copyCellFrom handles overlapping same-row shifts and preserves side tables`() {
        val row = TerminalRow(6)
        row[1] = TerminalCell(
            char = 'A',
            foregroundColor = TerminalColor.buildStandard(2),
            underlineColor = TerminalColor.Rgb(255, 0, 128),
            hyperlinkUrl = "https://example.com/1",
        )
        row[2] = TerminalCell(
            char = 'B',
            kittyPlaceholderInfo = 7,
        )

        // Shift right by 1 within the same row (right-to-left)
        row.copyCellFrom(3, row, 2)
        row.copyCellFrom(2, row, 1)
        row.clearCells(1, 2)

        assertEquals(TerminalCell.EMPTY, row[1])
        assertEquals('A', row[2].char)
        assertEquals("https://example.com/1", row[2].hyperlinkUrl)
        assertEquals(TerminalColor.Rgb(255, 0, 128), row[2].underlineColor)
        assertEquals('B', row[3].char)
        assertEquals(7, row[3].kittyPlaceholderInfo)

        // Deep copy must remain independent
        val clone = row.copy()
        clone[2] = TerminalCell.EMPTY
        assertEquals('A', row[2].char)
        assertEquals("https://example.com/1", row[2].hyperlinkUrl)
        assertEquals(TerminalCell.EMPTY, clone[2])
    }

    @Test
    fun `LazyScrollbackList stays snapshot-isolated and evicts bounded row cache safely`() {
        val buffer = ScreenBuffer(initialRows = 3, initialCols = 20, maxScrollback = 400)
        for (i in 0 until 320) {
            buffer.writeText("Row-$i")
            buffer.carriageReturn()
            buffer.lineFeed()
        }

        val snapshot = buffer.getScrollback()
        val snapshotSize = snapshot.size
        assertTrue(snapshotSize >= 300)

        // Advance scrollback further after taking snapshot
        for (i in 320 until 360) {
            buffer.writeText("Row-$i")
            buffer.carriageReturn()
            buffer.lineFeed()
        }

        // Snapshot size must remain unchanged
        assertEquals(snapshotSize, snapshot.size)

        // Verify LRU promotion retains frequently accessed row across eviction
        val firstRowRef = snapshot[0]
        for (i in 1 until 256) {
            assertEquals("Row-$i", snapshot[i].take("Row-$i".length).map { it.char }.joinToString(""))
        }
        // Promote row 0 to MRU before inserting key 256
        assertSame(firstRowRef, snapshot[0])
        assertEquals("Row-256", snapshot[256].take("Row-256".length).map { it.char }.joinToString(""))
        assertSame(firstRowRef, snapshot[0])

        // Index across all rows (> 256 maxCachedRows) to verify eviction & rematerialization
        for (i in 0 until snapshotSize) {
            val expectedPrefix = "Row-$i"
            val rowText = snapshot[i].take(expectedPrefix.length).map { it.char }.joinToString("")
            assertEquals(expectedPrefix, rowText)
        }
    }

    @Test
    fun `promptMarksVersion caches promptMarks list across text frames and invalidates on updates`() {
        val emulator = TerminalEmulator(
            TerminalConfig(initialRows = 4, initialCols = 30, maxScrollback = 5),
        )
        emulator.processOutputSync("\u001B]133;A\u0007$ ")
        val stateAfterPrompt = emulator.screenState.value
        assertEquals(1, stateAfterPrompt.promptMarks.size)

        // Plain output without prompt marks reuses the exact cached list instance
        emulator.processOutputSync("echo hi")
        val stateAfterText = emulator.screenState.value
        assertSame(stateAfterPrompt.promptMarks, stateAfterText.promptMarks)

        // Recording a new mark invalidates the version cache
        emulator.processOutputSync("\r\n\u001B]133;C\u0007")
        val stateAfterExec = emulator.screenState.value
        assertEquals(2, stateAfterExec.promptMarks.size)
        assertNotEquals(stateAfterText.promptMarks.size, stateAfterExec.promptMarks.size)

        // Clearing scrollback via CSI 3 J invalidates promptMarksVersion when marks shift/drop
        emulator.processOutputSync("l1\r\nl2\r\nl3\r\nl4\r\nl5\r\n")
        val preClearMarks = emulator.screenState.value.promptMarks
        emulator.processOutputSync("\u001B[3J")
        val postClearMarks = emulator.screenState.value.promptMarks
        assertTrue(postClearMarks.size < preClearMarks.size || postClearMarks != preClearMarks)
    }

    @Test
    fun `10k colored scrollback stress works with packViewportCells and reverse video`() {
        val emulator = TerminalEmulator(
            TerminalConfig(initialRows = 5, initialCols = 16, maxScrollback = 10_000),
        )
        val sb = StringBuilder()
        for (i in 0 until 10_004) {
            sb.append("\u001B[38;5;").append(i % 256).append('m')
            if (i == 9_995) {
                sb.append("\u001B[7mREV\u001B[27m ")
            }
            sb.append("L").append(i).append("\r\n")
        }
        emulator.processOutputSync(sb.toString())

        val buffer = emulator.getScreenBuffer()
        assertEquals(10_000, buffer.scrollbackSize)

        // Pack visible viewport scrolled into scrollback with reverse video row (sb[9995] = sbSize - 5)
        val out = IntArray(5 * 16 * TerminalEmulator.PACKED_CELL_INTS)
        val written = emulator.packViewportCells(
            maxCells = 5 * 16,
            scrollbackOffset = 5,
            palette = TerminalPalette.DEFAULT,
            isDark = true,
        ) { off, cp, fg, bg, attrs ->
            out[off] = cp
            out[off + 1] = fg
            out[off + 2] = bg
            out[off + 3] = attrs
        }
        assertEquals(80, written)

        // Verify 'R' on row 0 (line 9995, reverse palette256 fg vs default bg)
        assertEquals('R'.code, out[0])
        assertNotEquals(0, out[3] and TerminalEmulator.ATTR_REVERSE)

        // Widen terminal so historical narrower scrollback row triggers bounds-safe padding in packViewportCells
        buffer.resize(5, 24)
        val wideOut = IntArray(5 * 24 * TerminalEmulator.PACKED_CELL_INTS)
        val wideWritten = emulator.packViewportCells(
            maxCells = 5 * 24,
            scrollbackOffset = 10,
            palette = null,
            isDark = true,
        ) { off, cp, fg, bg, attrs ->
            wideOut[off] = cp
            wideOut[off + 1] = fg
            wideOut[off + 2] = bg
            wideOut[off + 3] = attrs
        }
        assertEquals(120, wideWritten)
        assertFalse(wideOut.isEmpty())
    }
}
