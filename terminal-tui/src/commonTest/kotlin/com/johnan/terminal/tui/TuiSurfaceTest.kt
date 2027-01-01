package com.johnan.terminal.tui

import com.johnan.terminal.core.CursorShape
import com.johnan.terminal.core.ScreenBuffer
import com.johnan.terminal.core.TerminalColor
import com.johnan.terminal.core.TerminalPalette
import com.johnan.terminal.core.TerminalScreenState
import com.johnan.terminal.core.UnderlineStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TuiSurfaceTest {
    @Test
    fun testInitializationAndClear() {
        val surface = TuiSurface(rows = 10, cols = 20)
        assertEquals(10, surface.rows)
        assertEquals(20, surface.cols)
        assertEquals(0, surface.cursorRow)
        assertEquals(0, surface.cursorCol)
        assertTrue(surface.cursorVisible)

        for (r in 0 until 10) {
            for (c in 0 until 20) {
                assertEquals(' ', surface.getChar(r, c))
                assertEquals(0xE2E8F0, surface.getFgRgb(r, c))
                assertEquals(0x090D16, surface.getBgRgb(r, c))
                assertEquals(TuiCellStyle.NONE, surface.getStyle(r, c))
            }
        }
    }

    @Test
    fun testSetCellAndBounds() {
        val surface = TuiSurface(rows = 5, cols = 5)
        surface.setCell(2, 2, 'X', 0xFF0000, 0x00FF00, TuiCellStyle.BOLD or TuiCellStyle.UNDERLINE)

        assertEquals('X', surface.getChar(2, 2))
        assertEquals(0xFF0000, surface.getFgRgb(2, 2))
        assertEquals(0x00FF00, surface.getBgRgb(2, 2))
        assertEquals(TuiCellStyle.BOLD or TuiCellStyle.UNDERLINE, surface.getStyle(2, 2))

        // Out of bounds sets should be safely ignored
        surface.setCell(-1, 0, 'Z', 0, 0)
        surface.setCell(0, -1, 'Z', 0, 0)
        surface.setCell(5, 0, 'Z', 0, 0)
        surface.setCell(0, 5, 'Z', 0, 0)

        // Out of bounds gets should return safe defaults
        assertEquals(' ', surface.getChar(-1, 0))
        assertEquals(' ', surface.getChar(5, 5))
        assertEquals(0, surface.getFgRgb(-1, -1))
        assertEquals(0, surface.getBgRgb(10, 10))
        assertEquals(TuiCellStyle.NONE, surface.getStyle(10, 10))
    }

    @Test
    fun testFillRect() {
        val surface = TuiSurface(rows = 6, cols = 8)
        surface.fillRect(row = 1, col = 2, height = 3, width = 4, char = '#', fgRgb = 0x112233, bgRgb = 0x445566)

        for (r in 1..3) {
            for (c in 2..5) {
                assertEquals('#', surface.getChar(r, c))
                assertEquals(0x112233, surface.getFgRgb(r, c))
                assertEquals(0x445566, surface.getBgRgb(r, c))
            }
        }

        // Surrounding cells should remain untouched
        assertEquals(' ', surface.getChar(0, 0))
        assertEquals(' ', surface.getChar(4, 2))
    }

    @Test
    fun testDrawText() {
        val surface = TuiSurface(rows = 4, cols = 10)
        surface.drawText(row = 1, col = 2, text = "HELLO", fgRgb = 0xFFFFFF, bgRgb = 0x000000)

        assertEquals('H', surface.getChar(1, 2))
        assertEquals('E', surface.getChar(1, 3))
        assertEquals('L', surface.getChar(1, 4))
        assertEquals('L', surface.getChar(1, 5))
        assertEquals('O', surface.getChar(1, 6))

        // Draw with maxWidth clipping
        surface.drawText(row = 2, col = 7, text = "WORLD", fgRgb = 0xFFFFFF, bgRgb = 0x000000, maxWidth = 2)
        assertEquals('W', surface.getChar(2, 7))
        assertEquals('O', surface.getChar(2, 8))
        assertEquals(' ', surface.getChar(2, 9))
    }

    @Test
    fun testDrawBox() {
        val surface = TuiSurface(rows = 5, cols = 10)
        surface.drawBox(
            row = 0,
            col = 0,
            height = 5,
            width = 10,
            title = "Test",
            borderFgRgb = 0xAAAAAA,
            bgRgb = 0x111111
        )

        assertEquals('╭', surface.getChar(0, 0))
        assertEquals('╮', surface.getChar(0, 9))
        assertEquals('╰', surface.getChar(4, 0))
        assertEquals('╯', surface.getChar(4, 9))
        assertEquals('│', surface.getChar(1, 0))
        assertEquals('│', surface.getChar(1, 9))
        assertEquals('─', surface.getChar(4, 5))

        // Check title rendered at row 0, col 2..7 (" Test ")
        val row0 = surface.extractRowText(0)
        assertTrue(row0.contains("Test"))
    }

    @Test
    fun testBlitScreenState() {
        val buffer = ScreenBuffer(initialRows = 5, initialCols = 10)
        buffer.writeText("Hello")
        buffer.carriageReturn()
        buffer.lineFeed()
        buffer.setTextAttributes(foreground = TerminalColor.Standard(1))
        buffer.writeText("Red")

        val state = TerminalScreenState.from(buffer)
        val surface = TuiSurface(rows = 10, cols = 20)

        surface.blitScreenState(
            state = state,
            destRow = 2,
            destCol = 3,
            height = 5,
            width = 10,
            palette = TerminalPalette.DEFAULT
        )

        assertEquals('H', surface.getChar(2, 3))
        assertEquals('e', surface.getChar(2, 4))
        assertEquals('l', surface.getChar(2, 5))
        assertEquals('l', surface.getChar(2, 6))
        assertEquals('o', surface.getChar(2, 7))

        assertEquals('R', surface.getChar(3, 3))
        assertEquals(TerminalPalette.DEFAULT.red, surface.getFgRgb(3, 3))

        // Cursor should be updated to blit destination + cursor position
        assertEquals(2 + state.cursorRow, surface.cursorRow)
        assertEquals(3 + state.cursorCol, surface.cursorCol)
    }

    @Test
    fun testBlitScreenStateWithSupplementaryCodepoint() {
        val buffer = ScreenBuffer(initialRows = 1, initialCols = 5)
        buffer.writeCodepoint(0xF06A9)
        buffer.writeText("A")

        val state = TerminalScreenState.from(buffer)
        val surface = TuiSurface(rows = 1, cols = 5)
        surface.blitScreenState(
            state = state,
            destRow = 0,
            destCol = 0,
            height = 1,
            width = 5,
        )

        assertEquals(' ', surface.getChar(0, 0))
        assertEquals(0xF06A9, surface.getCodepoint(0, 0))
        assertEquals('A', surface.getChar(0, 1))
        assertEquals('A'.code, surface.getCodepoint(0, 1))
    }

    @Test
    fun testBlitScreenStateWithScrollback() {
        val buffer = ScreenBuffer(initialRows = 3, initialCols = 10)
        for (i in 1..5) {
            buffer.writeText("Line $i")
            if (i < 5) {
                buffer.carriageReturn()
                buffer.lineFeed()
            }
        }

        val state = TerminalScreenState.from(buffer)
        assertTrue(state.scrollback.isNotEmpty())

        val surface = TuiSurface(rows = 3, cols = 10)
        // Scroll back by 2 lines
        surface.blitScreenState(
            state = state,
            destRow = 0,
            destCol = 0,
            height = 3,
            width = 10,
            scrollOffset = 2
        )

        assertFalse(surface.cursorVisible)
    }

    @Test
    fun testCopyFrom() {
        val s1 = TuiSurface(rows = 3, cols = 3)
        s1.setCell(1, 1, 'Q', 0x123456, 0x654321, TuiCellStyle.ITALIC)
        s1.cursorRow = 1
        s1.cursorCol = 2
        s1.cursorVisible = false

        val s2 = TuiSurface(rows = 3, cols = 3)
        s2.copyFrom(s1)

        assertEquals('Q', s2.getChar(1, 1))
        assertEquals(0x123456, s2.getFgRgb(1, 1))
        assertEquals(0x654321, s2.getBgRgb(1, 1))
        assertEquals(TuiCellStyle.ITALIC, s2.getStyle(1, 1))
        assertEquals(1, s2.cursorRow)
        assertEquals(2, s2.cursorCol)
        assertFalse(s2.cursorVisible)
    }

    @Test
    fun testBlitScreenStatePreservesUnderlineStyleColorOverlineAndHyperlink() {
        val buffer = ScreenBuffer(initialRows = 2, initialCols = 10)
        buffer.setTextAttributes(
            underlineStyle = UnderlineStyle.CURLY,
            underlineColor = TerminalColor.Rgb(255, 80, 80),
            overline = true,
        )
        buffer.setHyperlinkUrl("https://example.com")
        buffer.writeText("Link")

        val state = TerminalScreenState.from(buffer)
        val surface = TuiSurface(rows = 2, cols = 10)
        surface.blitScreenState(
            state = state,
            destRow = 0,
            destCol = 0,
            height = 2,
            width = 10,
        )

        assertEquals('L', surface.getChar(0, 0))
        val style = surface.getStyle(0, 0)
        assertTrue((style and TuiCellStyle.OVERLINE) != 0)
        assertTrue((style and TuiCellStyle.UNDERLINE) != 0)
        assertEquals(UnderlineStyle.CURLY, TuiCellStyle.getUnderlineStyle(style))
        assertEquals(0xFF5050, surface.getUnderlineRgb(0, 0))
        assertEquals("https://example.com", surface.getHyperlink(0, 0))
    }

    @Test
    fun testBlitScreenStateReverseVideoNoDoubleInversion() {
        val buffer = ScreenBuffer(initialRows = 1, initialCols = 4)
        buffer.setTextAttributes(
            foreground = TerminalColor.Standard(1),
            background = TerminalColor.Standard(4),
            reverse = true,
        )
        buffer.writeText("R")
        buffer.setTextAttributes(
            foreground = TerminalColor.Default,
            background = TerminalColor.Default,
            reverse = true,
        )
        buffer.writeText("D")

        val state = TerminalScreenState.from(buffer)
        val surface = TuiSurface(rows = 1, cols = 4)
        surface.blitScreenState(
            state = state,
            destRow = 0,
            destCol = 0,
            height = 1,
            width = 4,
            palette = TerminalPalette.DEFAULT,
        )

        assertEquals(TerminalPalette.DEFAULT.blue, surface.getFgRgb(0, 0))
        assertEquals(TerminalPalette.DEFAULT.red, surface.getBgRgb(0, 0))
        assertEquals(0, surface.getStyle(0, 0) and TuiCellStyle.REVERSE)

        assertEquals(TerminalPalette.DEFAULT.background, surface.getFgRgb(0, 1))
        assertEquals(TerminalPalette.DEFAULT.foreground, surface.getBgRgb(0, 1))
        assertEquals(0, surface.getStyle(0, 1) and TuiCellStyle.REVERSE)
    }

    @Test
    fun testBlitScreenStateDynamicOverrides() {
        val buffer = ScreenBuffer(initialRows = 1, initialCols = 4)
        buffer.writeText("A")
        buffer.setTextAttributes(
            foreground = TerminalColor.Standard(1),
            background = TerminalColor.Standard(2),
        )
        buffer.writeText("B")
        buffer.setTextAttributes(
            foreground = TerminalColor.Palette256(196),
            background = TerminalColor.Palette256(232),
        )
        buffer.writeText("C")

        val state = TerminalScreenState.from(buffer).copy(
            dynamicForegroundRgb = 0x123456,
            dynamicBackgroundRgb = 0x654321,
            dynamicPaletteOverrides = mapOf(
                1 to 0xAA0000,
                196 to 0x00BB00,
            ),
        )
        val surface = TuiSurface(rows = 1, cols = 4)
        surface.blitScreenState(
            state = state,
            destRow = 0,
            destCol = 0,
            height = 1,
            width = 4,
            palette = TerminalPalette.DEFAULT,
        )

        assertEquals(0x123456, surface.getFgRgb(0, 0))
        assertEquals(0x654321, surface.getBgRgb(0, 0))

        assertEquals(0xAA0000, surface.getFgRgb(0, 1))
        assertEquals(TerminalPalette.DEFAULT.green, surface.getBgRgb(0, 1))

        assertEquals(0x00BB00, surface.getFgRgb(0, 2))
        assertEquals(
            TerminalColor.toRgbInt(
                TerminalColor.Palette256(232),
                TerminalPalette.DEFAULT,
                isDark = true,
                isBackground = true
            ),
            surface.getBgRgb(0, 2),
        )
    }

    @Test
    fun testDrawTextWideCharClippingAndSurrogateEmoji() {
        val surface = TuiSurface(rows = 3, cols = 6)

        // CJK wide char + trailing ASCII
        surface.drawText(row = 0, col = 0, text = "中A", fgRgb = 0xFFFFFF, bgRgb = 0x000000)
        assertEquals('中', surface.getChar(0, 0))
        assertEquals('中'.code, surface.getCodepoint(0, 0))
        assertEquals(' ', surface.getChar(0, 1))
        assertEquals(0, surface.getCodepoint(0, 1))
        assertEquals('A', surface.getChar(0, 2))

        // Right-edge clipping: wide char at col 5 of 6-col surface must not be written
        surface.drawText(row = 0, col = 5, text = "中", fgRgb = 0xFFFFFF, bgRgb = 0x000000)
        assertEquals(' ', surface.getChar(0, 5))
        assertEquals(' '.code, surface.getCodepoint(0, 5))

        // maxWidth clipping before a wide char
        surface.drawText(row = 1, col = 0, text = "A中B", fgRgb = 0xFFFFFF, bgRgb = 0x000000, maxWidth = 2)
        assertEquals('A', surface.getChar(1, 0))
        assertEquals(' ', surface.getChar(1, 1))
        assertEquals(' '.code, surface.getCodepoint(1, 1))

        // Surrogate emoji (U+1F680 🚀, width 2) + '!'
        surface.drawText(row = 2, col = 0, text = "\uD83D\uDE80!", fgRgb = 0xFFFFFF, bgRgb = 0x000000)
        assertEquals(' ', surface.getChar(2, 0))
        assertEquals(0x1F680, surface.getCodepoint(2, 0))
        assertEquals(' ', surface.getChar(2, 1))
        assertEquals(0, surface.getCodepoint(2, 1))
        assertEquals('!', surface.getChar(2, 2))
        assertEquals('!'.code, surface.getCodepoint(2, 2))
    }

    @Test
    fun testCursorShapeBlitAndCopy() {
        val buffer = ScreenBuffer(initialRows = 2, initialCols = 4)
        val state = TerminalScreenState.from(buffer).copy(cursorShape = CursorShape.BEAM)

        val surface = TuiSurface(rows = 2, cols = 4)
        assertEquals(CursorShape.BLOCK, surface.cursorShape)

        surface.blitScreenState(
            state = state,
            destRow = 0,
            destCol = 0,
            height = 2,
            width = 4,
        )
        assertEquals(CursorShape.BEAM, surface.cursorShape)

        val copy = TuiSurface(rows = 2, cols = 4)
        copy.copyFrom(surface)
        assertEquals(CursorShape.BEAM, copy.cursorShape)
    }

    @Test
    fun testDrawTextGraphemeClustersAndExtractRowText() {
        val surface = TuiSurface(rows = 6, cols = 12)

        // Decomposed combining accent: "cafe\u0301"
        surface.drawText(row = 0, col = 0, text = "cafe\u0301", fgRgb = 0xFFFFFF, bgRgb = 0x000000)
        assertEquals('e'.code, surface.getCodepoint(0, 3))
        assertEquals("\u0301", surface.getExtraCluster(0, 3))
        assertEquals("e\u0301", surface.getGlyphString(0, 3))
        assertEquals(" ", surface.getGlyphString(0, 4))
        assertEquals("cafe\u0301        ", surface.extractRowText(0))

        // ZWJ family emoji: 👨‍👩‍👧‍👦 (width 2)
        val zwjEmoji = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
        surface.drawText(row = 1, col = 0, text = "${zwjEmoji}X", fgRgb = 0xFFFFFF, bgRgb = 0x000000)
        assertEquals(0x1F468, surface.getCodepoint(1, 0))
        assertEquals("\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66", surface.getExtraCluster(1, 0))
        assertEquals(zwjEmoji, surface.getGlyphString(1, 0))
        assertEquals(0, surface.getCodepoint(1, 1))
        assertNull(surface.getExtraCluster(1, 1))
        assertEquals("", surface.getGlyphString(1, 1))
        assertEquals("X", surface.getGlyphString(1, 2))
        assertEquals("${zwjEmoji}X         ", surface.extractRowText(1))

        // Skin-tone modifier: 👍🏽 (width 2)
        val thumbsUpTone = "\uD83D\uDC4D\uD83C\uDFFD"
        surface.drawText(row = 2, col = 0, text = thumbsUpTone, fgRgb = 0xFFFFFF, bgRgb = 0x000000)
        assertEquals(0x1F44D, surface.getCodepoint(2, 0))
        assertEquals("\uD83C\uDFFD", surface.getExtraCluster(2, 0))
        assertEquals(thumbsUpTone, surface.getGlyphString(2, 0))
        assertEquals(0, surface.getCodepoint(2, 1))

        // VS16 width promotion: ⚠️ (width 2)
        val warningEmoji = "\u26A0\uFE0F"
        surface.drawText(row = 3, col = 0, text = warningEmoji, fgRgb = 0xFFFFFF, bgRgb = 0x000000)
        assertEquals(0x26A0, surface.getCodepoint(3, 0))
        assertEquals("\uFE0F", surface.getExtraCluster(3, 0))
        assertEquals(warningEmoji, surface.getGlyphString(3, 0))
        assertEquals(0, surface.getCodepoint(3, 1))

        // Regional indicator flag: 🇸🇪 (width 2)
        val flagEmoji = "\uD83C\uDDF8\uD83C\uDDEA"
        surface.drawText(row = 4, col = 0, text = flagEmoji, fgRgb = 0xFFFFFF, bgRgb = 0x000000)
        assertEquals(0x1F1F8, surface.getCodepoint(4, 0))
        assertEquals("\uD83C\uDDEA", surface.getExtraCluster(4, 0))
        assertEquals(flagEmoji, surface.getGlyphString(4, 0))
        assertEquals(0, surface.getCodepoint(4, 1))
        assertEquals("$flagEmoji          ", surface.extractRowText(4))

        // maxWidth clipping must stop before splitting a wide cluster
        surface.drawText(row = 5, col = 0, text = "A${zwjEmoji}B", fgRgb = 0xFFFFFF, bgRgb = 0x000000, maxWidth = 2)
        assertEquals("A", surface.getGlyphString(5, 0))
        assertEquals(" ", surface.getGlyphString(5, 1))
        assertNull(surface.getExtraCluster(5, 1))
        assertEquals("", surface.getGlyphString(-1, 0))
        assertNull(surface.getExtraCluster(99, 99))
    }

    @Test
    fun testBlitScreenStateAndCopyFromPreserveExtraCluster() {
        val buffer = ScreenBuffer(initialRows = 2, initialCols = 10)
        val flagEmoji = "\uD83C\uDDF8\uD83C\uDDEA"
        buffer.writeText("cafe\u0301 $flagEmoji")

        val state = TerminalScreenState.from(buffer)
        val surface = TuiSurface(rows = 2, cols = 10)
        surface.blitScreenState(
            state = state,
            destRow = 0,
            destCol = 0,
            height = 2,
            width = 10,
        )

        assertEquals("\u0301", surface.getExtraCluster(0, 3))
        assertEquals("e\u0301", surface.getGlyphString(0, 3))
        assertEquals(0x1F1F8, surface.getCodepoint(0, 5))
        assertEquals("\uD83C\uDDEA", surface.getExtraCluster(0, 5))
        assertEquals(flagEmoji, surface.getGlyphString(0, 5))
        assertEquals(0, surface.getCodepoint(0, 6))
        assertNull(surface.getExtraCluster(0, 6))
        assertEquals("", surface.getGlyphString(0, 6))

        val copy = TuiSurface(rows = 2, cols = 10)
        copy.copyFrom(surface)
        assertEquals("\u0301", copy.getExtraCluster(0, 3))
        assertEquals("e\u0301", copy.getGlyphString(0, 3))
        assertEquals(flagEmoji, copy.getGlyphString(0, 5))

        copy.clear()
        assertNull(copy.getExtraCluster(0, 3))
        assertEquals(" ", copy.getGlyphString(0, 3))
    }

    @Test
    fun testDrawBoxWithWideAndClusterTitleClipsCleanly() {
        val surface = TuiSurface(rows = 3, cols = 7)
        val flagEmoji = "\uD83C\uDDF8\uD83C\uDDEA"
        // width=7 -> maxTitleWidth=3; titleText=" A🇸🇪 " -> " "(1) + "A"(1) fit; 🇸🇪(2) clipped cleanly
        surface.drawBox(
            row = 0,
            col = 0,
            height = 3,
            width = 7,
            title = "A$flagEmoji",
            borderFgRgb = 0xAAAAAA,
            bgRgb = 0x111111,
        )

        assertEquals('╭', surface.getChar(0, 0))
        assertEquals('─', surface.getChar(0, 1))
        assertEquals(' ', surface.getChar(0, 2))
        assertEquals('A', surface.getChar(0, 3))
        assertEquals('─', surface.getChar(0, 4))
        assertNull(surface.getExtraCluster(0, 4))
        assertEquals('╮', surface.getChar(0, 6))
    }

    @Test
    fun testBlitScreenStateNegativeClippingAndEmptyFastPath() {
        val buffer = ScreenBuffer(initialRows = 4, initialCols = 6)
        buffer.writeText("012345")
        buffer.carriageReturn()
        buffer.lineFeed()
        buffer.writeText("ABCDEF")
        buffer.carriageReturn()
        buffer.lineFeed()
        buffer.writeText("   XYZ")

        val state = TerminalScreenState.from(buffer)
        val surface = TuiSurface(rows = 2, cols = 4)
        surface.clear(fgRgb = 0x010203, bgRgb = 0x040506)

        // Negative destRow/destCol clips top row and left column cleanly
        surface.blitScreenState(
            state = state,
            destRow = -1,
            destCol = -2,
            height = 4,
            width = 6,
            palette = TerminalPalette.DEFAULT,
        )

        assertEquals('C', surface.getChar(0, 0))
        assertEquals('D', surface.getChar(0, 1))
        assertEquals('E', surface.getChar(0, 2))
        assertEquals('F', surface.getChar(0, 3))
        assertEquals(' ', surface.getChar(1, 0))
        assertEquals(TerminalPalette.DEFAULT.foreground, surface.getFgRgb(1, 0))
        assertEquals(TerminalPalette.DEFAULT.background, surface.getBgRgb(1, 0))
        assertEquals('X', surface.getChar(1, 1))
        assertEquals('Y', surface.getChar(1, 2))
        assertEquals('Z', surface.getChar(1, 3))

        // Zero/negative dimensions and out-of-bounds origins are no-ops
        val savedCursorRow = surface.cursorRow
        val savedCursorCol = surface.cursorCol
        surface.blitScreenState(state, destRow = 0, destCol = 0, height = 0, width = 4)
        surface.blitScreenState(state, destRow = 0, destCol = 0, height = 2, width = 0)
        surface.blitScreenState(state, destRow = 2, destCol = 0, height = 2, width = 4)
        surface.blitScreenState(state, destRow = 0, destCol = 4, height = 2, width = 4)
        surface.blitScreenState(state, destRow = -4, destCol = 0, height = 2, width = 4)
        surface.blitScreenState(state, destRow = 0, destCol = -4, height = 2, width = 2)
        assertEquals('C', surface.getChar(0, 0))
        assertEquals(savedCursorRow, surface.cursorRow)
        assertEquals(savedCursorCol, surface.cursorCol)
    }

    @Test
    fun testBlitScreenStateRgbReverseRunsAndDynamicPaletteOverrides() {
        val buffer = ScreenBuffer(initialRows = 1, initialCols = 8)
        buffer.setTextAttributes(
            foreground = TerminalColor.Rgb(0x12, 0x34, 0x56),
            background = TerminalColor.Rgb(0x78, 0x9A, 0xBC),
            reverse = true,
        )
        buffer.writeText("RR")
        buffer.setTextAttributes(
            foreground = TerminalColor.Rgb(0x12, 0x34, 0x56),
            background = TerminalColor.Rgb(0x78, 0x9A, 0xBC),
            reverse = false,
        )
        buffer.writeText("NN")
        buffer.setTextAttributes(
            foreground = TerminalColor.Standard(2),
            background = TerminalColor.Palette256(200),
            reverse = false,
        )
        buffer.writeText("SP")
        buffer.setTextAttributes(
            foreground = TerminalColor.Standard(2),
            background = TerminalColor.Palette256(200),
            reverse = true,
        )
        buffer.writeText("PS")

        val state = TerminalScreenState.from(buffer).copy(
            dynamicPaletteOverrides = mapOf(
                2 to 0x224466,
                200 to 0x664422,
            ),
        )
        val surface = TuiSurface(rows = 1, cols = 8)
        surface.blitScreenState(state, destRow = 0, destCol = 0, height = 1, width = 8)

        assertEquals(0x789ABC, surface.getFgRgb(0, 0))
        assertEquals(0x123456, surface.getBgRgb(0, 0))
        assertEquals(0x789ABC, surface.getFgRgb(0, 1))
        assertEquals(0x123456, surface.getBgRgb(0, 1))

        assertEquals(0x123456, surface.getFgRgb(0, 2))
        assertEquals(0x789ABC, surface.getBgRgb(0, 2))
        assertEquals(0x123456, surface.getFgRgb(0, 3))
        assertEquals(0x789ABC, surface.getBgRgb(0, 3))

        assertEquals(0x224466, surface.getFgRgb(0, 4))
        assertEquals(0x664422, surface.getBgRgb(0, 4))
        assertEquals(0x664422, surface.getFgRgb(0, 6))
        assertEquals(0x224466, surface.getBgRgb(0, 6))
    }

    @Test
    fun testFillRectClipsCleanlyAndClearsExtraMetadata() {
        val surface = TuiSurface(rows = 4, cols = 4)
        surface.setCell(
            row = 1,
            col = 1,
            char = 'e',
            fgRgb = 0xFFFFFF,
            bgRgb = 0x000000,
            underlineRgb = 0xFF0000,
            hyperlinkUrl = "https://example.com",
            extraCluster = "\u0301",
            kittyPlaceholderInfo = 42,
        )
        surface.fillRect(row = -1, col = -1, height = 3, width = 3, char = '.', fgRgb = 0x111111, bgRgb = 0x222222)
        assertEquals('.', surface.getChar(1, 1))
        assertEquals(0x111111, surface.getFgRgb(1, 1))
        assertEquals(0x222222, surface.getBgRgb(1, 1))
        assertEquals(-1, surface.getUnderlineRgb(1, 1))
        assertNull(surface.getHyperlink(1, 1))
        assertNull(surface.getExtraCluster(1, 1))
        assertEquals(0, surface.getKittyPlaceholderInfo(1, 1))
        assertEquals(' ', surface.getChar(2, 2))
    }

    @Test
    fun testGetUnderlineStyleCoversAllEntriesAndInvalidOrdinal() {
        for (entry in UnderlineStyle.entries) {
            val style = TuiCellStyle.withUnderlineStyle(TuiCellStyle.NONE, entry)
            assertEquals(entry, TuiCellStyle.getUnderlineStyle(style))
        }
        val invalidOrd = 7 shl TuiCellStyle.UNDERLINE_STYLE_SHIFT
        assertEquals(UnderlineStyle.NONE, TuiCellStyle.getUnderlineStyle(invalidOrd))
        assertEquals(
            UnderlineStyle.SINGLE,
            TuiCellStyle.getUnderlineStyle(invalidOrd or TuiCellStyle.UNDERLINE),
        )
    }
}
