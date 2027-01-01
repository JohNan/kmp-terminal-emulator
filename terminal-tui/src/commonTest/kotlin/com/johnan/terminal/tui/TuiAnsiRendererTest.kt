package com.johnan.terminal.tui

import com.johnan.terminal.core.CursorShape
import com.johnan.terminal.core.TerminalConfig
import com.johnan.terminal.core.TerminalEmulator
import com.johnan.terminal.core.TerminalImage
import com.johnan.terminal.core.TerminalImagePlacement
import com.johnan.terminal.core.UnderlineStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TuiAnsiRendererTest {
    @Test
    fun testFullRenderOutputStructure() {
        val renderer = TuiAnsiRenderer()
        val surface = TuiSurface(rows = 3, cols = 5)
        surface.drawText(0, 0, "HI", 0xFF0000, 0x0000FF, TuiCellStyle.BOLD)
        surface.cursorRow = 1
        surface.cursorCol = 2
        surface.cursorVisible = true

        val output = renderer.render(surface)

        // Must start with synchronized update start and end with synchronized update end
        assertTrue(output.startsWith("\u001b[?2026h"))
        assertTrue(output.endsWith("\u001b[?2026l"))

        // Initial render must clear screen and home cursor
        assertTrue(output.contains("\u001b[2J\u001b[H"))

        // Must emit bold and TrueColor SGR
        assertTrue(output.contains(";1;38;2;255;0;0;48;2;0;0;255m"))

        // Must position cursor and show it
        assertTrue(output.contains("\u001b[2;3H"))
        assertTrue(output.contains("\u001b[?25h"))
    }

    @Test
    fun testDifferentialRendering() {
        val renderer = TuiAnsiRenderer()
        val surface = TuiSurface(rows = 4, cols = 4)
        surface.clear(0xFFFFFF, 0x000000)

        // Initial frame
        renderer.render(surface)

        // Frame 2: Modify single cell at row 2, col 2
        surface.setCell(2, 2, 'Z', 0x112233, 0x445566, TuiCellStyle.UNDERLINE)
        val diffOutput = renderer.render(surface)

        // Diff output must NOT clear screen
        assertFalse(diffOutput.contains("\u001b[2J"))

        // Must jump directly to row 3, col 3 (1-indexed)
        assertTrue(diffOutput.contains("\u001b[3;3H"))
        assertTrue(diffOutput.contains("Z"))

        // Frame 3: Identical frame without changes
        val noChangeOutput = renderer.render(surface)
        assertFalse(noChangeOutput.contains("\u001b[2J"))
        assertFalse(noChangeOutput.contains("Z"))
    }

    @Test
    fun testForceFullRedrawAndReset() {
        val renderer = TuiAnsiRenderer()
        val surface = TuiSurface(rows = 2, cols = 2)

        renderer.render(surface)

        // Force full redraw
        val fullOutput = renderer.render(surface, forceFullRedraw = true)
        assertTrue(fullOutput.contains("\u001b[2J\u001b[H"))

        // Reset
        renderer.reset()
        val afterResetOutput = renderer.render(surface)
        assertTrue(afterResetOutput.contains("\u001b[2J\u001b[H"))
    }

    @Test
    fun testCursorHidden() {
        val renderer = TuiAnsiRenderer()
        val surface = TuiSurface(rows = 2, cols = 2)
        surface.cursorVisible = false

        val output = renderer.render(surface)
        assertTrue(output.contains("\u001b[?25l"))
    }

    @Test
    fun testSupplementaryCodepointRendering() {
        val renderer = TuiAnsiRenderer()
        val surface = TuiSurface(rows = 1, cols = 4)
        surface.setCell(0, 0, ' ', 0xFFFFFF, 0x000000, codepoint = 0xF06A9)
        surface.setCell(0, 1, 'X', 0xFFFFFF, 0x000000)

        val output = renderer.render(surface)
        assertTrue(output.contains("\uDB81\uDEA9X"))
    }

    @Test
    fun testExtendedUnderlineOverlineAndHyperlinkRendering() {
        val renderer = TuiAnsiRenderer()
        val surface = TuiSurface(rows = 2, cols = 10)
        val style = TuiCellStyle.withUnderlineStyle(
            TuiCellStyle.UNDERLINE or TuiCellStyle.OVERLINE,
            UnderlineStyle.CURLY,
        )
        surface.setCell(
            row = 0,
            col = 0,
            char = 'A',
            fgRgb = 0xFFFFFF,
            bgRgb = 0x000000,
            style = style,
            underlineRgb = 0xFF5050,
            hyperlinkUrl = "https://example.com",
        )

        val output = renderer.render(surface)

        // Verifies curly underline SGR 4:3
        assertTrue(output.contains(";4:3"))
        // Verifies overline SGR 53
        assertTrue(output.contains(";53"))
        // Verifies underline TrueColor SGR 58;2;255;80;80
        assertTrue(output.contains(";58;2;255;80;80"))
        // Verifies OSC 8 hyperlink opening and closing sequences
        assertTrue(output.contains("\u001b]8;;https://example.com\u001b\\"))
        assertTrue(output.contains("\u001b]8;;\u001b\\"))
    }

    @Test
    fun testTransparentColorsEmitDefaultSgr() {
        val renderer = TuiAnsiRenderer()
        val surface = TuiSurface(rows = 1, cols = 3)
        surface.setCell(0, 0, 'T', fgRgb = -1, bgRgb = -1)
        surface.setCell(0, 1, 'C', fgRgb = 0x102030, bgRgb = -1)
        surface.setCell(0, 2, 'R', fgRgb = -1, bgRgb = 0x405060)

        val output = renderer.render(surface)

        assertTrue(output.contains("\u001b[0;39;49m"))
        assertTrue(output.contains("\u001b[38;2;16;32;48m"))
        assertTrue(output.contains("\u001b[39;48;2;64;80;96m"))
        assertFalse(output.contains("255;255;255"))
    }

    @Test
    fun testCursorShapeDecscusrEmission() {
        val renderer = TuiAnsiRenderer()
        val surface = TuiSurface(rows = 1, cols = 2)
        surface.cursorShape = CursorShape.BLOCK

        val frame1 = renderer.render(surface)
        assertTrue(frame1.contains("\u001b[2 q"))

        // Unchanged cursor shape in diff frame should not re-emit DECSCUSR
        surface.setCell(0, 0, 'A', 0xFFFFFF, 0x000000)
        val frame2 = renderer.render(surface)
        assertFalse(frame2.contains("\u001b[2 q"))
        assertFalse(frame2.contains("\u001b[4 q"))
        assertFalse(frame2.contains("\u001b[6 q"))

        surface.cursorShape = CursorShape.UNDERLINE
        val frame3 = renderer.render(surface)
        assertTrue(frame3.contains("\u001b[4 q"))

        surface.cursorShape = CursorShape.BEAM
        val frame4 = renderer.render(surface)
        assertTrue(frame4.contains("\u001b[6 q"))

        renderer.reset()
        val frame5 = renderer.render(surface)
        assertTrue(frame5.contains("\u001b[6 q"))
    }

    @Test
    fun testIncrementalSgrDiffs() {
        val renderer = TuiAnsiRenderer()
        val surface = TuiSurface(rows = 2, cols = 4)
        surface.setCell(0, 0, 'A', fgRgb = 0xFF0000, bgRgb = 0x000000, style = TuiCellStyle.BOLD)
        surface.setCell(0, 1, 'B', fgRgb = 0x00FF00, bgRgb = 0x000000, style = TuiCellStyle.BOLD)
        surface.setCell(0, 2, 'C', fgRgb = 0x00FF00, bgRgb = 0x000000, style = TuiCellStyle.BOLD or TuiCellStyle.ITALIC)
        surface.setCell(0, 3, 'D', fgRgb = 0x00FF00, bgRgb = 0x000000, style = TuiCellStyle.ITALIC)
        surface.setCell(
            row = 1,
            col = 0,
            char = 'E',
            fgRgb = 0xFFFFFF,
            bgRgb = 0x000000,
            style = TuiCellStyle.UNDERLINE,
            underlineRgb = 0x112233,
        )
        surface.setCell(
            row = 1,
            col = 1,
            char = 'F',
            fgRgb = 0xFFFFFF,
            bgRgb = 0x000000,
            style = TuiCellStyle.UNDERLINE,
            underlineRgb = -1,
        )

        val output = renderer.render(surface)

        assertTrue(output.contains("\u001b[0;1;38;2;255;0;0;48;2;0;0;0mA"))
        assertTrue(output.contains("\u001b[38;2;0;255;0mB"))
        assertTrue(output.contains("\u001b[3mC"))
        assertTrue(output.contains("\u001b[0;3;38;2;0;255;0;48;2;0;0;0mD"))
        assertTrue(output.contains("\u001b[0;4;38;2;255;255;255;48;2;0;0;0;58;2;17;34;51mE"))
        assertTrue(output.contains("\u001b[0;4;38;2;255;255;255;48;2;0;0;0mF"))
    }

    @Test
    fun testGraphemeClusterRendering() {
        val renderer = TuiAnsiRenderer()
        val surface = TuiSurface(rows = 2, cols = 8)
        val zwjEmoji = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
        val flagEmoji = "\uD83C\uDDF8\uD83C\uDDEA"
        surface.drawText(0, 0, "e\u0301 $zwjEmoji", 0xFFFFFF, 0x000000)
        surface.drawText(1, 0, flagEmoji, 0xFFFFFF, 0x000000)

        val output = renderer.render(surface)
        assertTrue(output.contains("e\u0301"))
        assertTrue(output.contains(zwjEmoji))
        assertTrue(output.contains(flagEmoji))
    }

    @Test
    fun testDifferentialRenderingExtraClusterChange() {
        val renderer = TuiAnsiRenderer()
        val surface = TuiSurface(rows = 1, cols = 4)
        surface.setCell(0, 0, 'e', 0xFFFFFF, 0x000000)
        renderer.render(surface)

        // Only extraCluster changes ('e' -> 'e\u0301')
        surface.setCell(0, 0, 'e', 0xFFFFFF, 0x000000, extraCluster = "\u0301")
        val diff = renderer.render(surface)
        assertFalse(diff.contains("\u001b[2J"))
        assertTrue(diff.contains("\u001b[1;1H"))
        assertTrue(diff.contains("e\u0301"))

        val noChange = renderer.render(surface)
        assertFalse(noChange.contains("e\u0301"))
        assertFalse(noChange.contains("\u0301"))
    }

    @Test
    fun testRoundTripWithTerminalEmulatorPreservesClusters() {
        val surface = TuiSurface(rows = 2, cols = 12)
        val zwjEmoji = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
        val flagEmoji = "\uD83C\uDDF8\uD83C\uDDEA"
        val warningEmoji = "\u26A0\uFE0F"
        surface.drawText(0, 0, "cafe\u0301 $flagEmoji", 0xFFFFFF, 0x000000)
        surface.drawText(1, 0, "$zwjEmoji $warningEmoji!", 0xFFFFFF, 0x000000)

        val ansi = TuiAnsiRenderer().render(surface)
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 2, initialCols = 12))
        emulator.processOutputSync(ansi)

        val state = emulator.screenState.value
        assertEquals("e\u0301", state.rows[0][3].glyphString())
        assertEquals(flagEmoji, state.rows[0][5].glyphString())
        assertTrue(state.rows[0][6].isWideSpacer)
        assertEquals(zwjEmoji, state.rows[1][0].glyphString())
        assertTrue(state.rows[1][1].isWideSpacer)
        assertEquals(warningEmoji, state.rows[1][3].glyphString())
        assertTrue(state.rows[1][4].isWideSpacer)
        assertEquals("!", state.rows[1][5].glyphString())
    }

    @Test
    fun testDiffWideCharSpacerToAsciiAndBackSyncsPrevSurface() {
        val renderer = TuiAnsiRenderer()
        val surface = TuiSurface(rows = 1, cols = 6)
        surface.drawText(0, 0, "AB", 0xFFFFFF, 0x000000)

        val outer = TerminalEmulator(TerminalConfig(initialRows = 1, initialCols = 6))
        outer.processOutputSync(renderer.render(surface))
        assertEquals(
            "AB",
            outer.snapshotScreenState().rows[0][0].glyphString() +
                outer.snapshotScreenState().rows[0][1].glyphString()
        )

        // Overwrite "AB" with wide char '中' (col 1 becomes spacer cp=0)
        surface.drawText(0, 0, "中", 0xFFFFFF, 0x000000)
        val diffToWide = renderer.render(surface)
        assertFalse(diffToWide.contains("\u001b[2J"))
        assertTrue(diffToWide.contains("中"))
        outer.processOutputSync(diffToWide)
        assertEquals("中", outer.snapshotScreenState().rows[0][0].glyphString())
        assertTrue(outer.snapshotScreenState().rows[0][1].isWideSpacer)

        // Identical frame must emit no redraw of '中'
        val noChangeWide = renderer.render(surface)
        assertFalse(noChangeWide.contains("中"))

        // Overwrite '中' spacer pair back to "XY" (verifies prev cp=0 was synced in-place)
        surface.drawText(0, 0, "XY", 0xFFFFFF, 0x000000)
        val diffToAscii = renderer.render(surface)
        assertFalse(diffToAscii.contains("\u001b[2J"))
        assertTrue(diffToAscii.contains("XY"))
        outer.processOutputSync(diffToAscii)
        assertEquals("X", outer.snapshotScreenState().rows[0][0].glyphString())
        assertEquals("Y", outer.snapshotScreenState().rows[0][1].glyphString())
        assertFalse(outer.snapshotScreenState().rows[0][1].isWideSpacer)

        // Verify unchanged diff after reverting from spacer emits nothing for col 1
        val noChangeAscii = renderer.render(surface)
        assertFalse(noChangeAscii.contains("Y"))
    }

    @Test
    fun testVirtualPlacementAddUpdateAndWildcardDeletePackedKeys() {
        val renderer = TuiAnsiRenderer()
        val surface = TuiSurface(rows = 2, cols = 6)
        val image = TerminalImage(
            id = 55,
            widthPx = 1,
            heightPx = 1,
            rgbaBytes = byteArrayOf(255.toByte(), 0, 0, 255.toByte()),
            version = 1L,
        )
        surface.setKittyImage(image)
        surface.addKittyVirtualPlacement(
            TerminalImagePlacement(
                imageId = 55,
                placementId = 0,
                anchorLine = 0,
                col = 0,
                cols = 2,
                rows = 1,
                isVirtual = true,
            ),
        )
        surface.addKittyVirtualPlacement(
            TerminalImagePlacement(
                imageId = 55,
                placementId = 7,
                anchorLine = 0,
                col = 0,
                cols = 3,
                rows = 2,
                isVirtual = true,
            ),
        )

        val frame1 = renderer.render(surface)
        assertTrue(frame1.contains("\u001b_Ga=p,U=1,q=2,i=55,c=2,r=1\u001b\\"))
        assertTrue(frame1.contains("\u001b_Ga=p,U=1,q=2,i=55,p=7,c=3,r=2\u001b\\"))

        // Update placement 7 size without touching wildcard placement 0
        surface.addKittyVirtualPlacement(
            TerminalImagePlacement(
                imageId = 55,
                placementId = 7,
                anchorLine = 0,
                col = 0,
                cols = 4,
                rows = 2,
                isVirtual = true,
            ),
        )
        val frame2 = renderer.render(surface)
        assertFalse(frame2.contains("\u001b_Ga=p,U=1,q=2,i=55,c=2,r=1\u001b\\"))
        assertTrue(frame2.contains("\u001b_Ga=p,U=1,q=2,i=55,p=7,c=4,r=2\u001b\\"))

        // Removing wildcard placement 0 deletes all placements for image 55 in transmittedVirtualPlacements
        surface.clearKittyGraphics()
        surface.setKittyImage(image)
        val frame3 = renderer.render(surface)
        assertTrue(frame3.contains("\u001b_Ga=d,d=i,q=2,i=55\u001b\\"))
        assertFalse(frame3.contains("\u001b_Ga=d,d=i,q=2,i=55,p=7\u001b\\"))
        assertFalse(frame3.contains("\u001b_Ga=d,d=I,q=2,i=55\u001b\\"))

        // Re-adding placement 7 must re-transmit it since wildcard delete cleared it from state
        surface.addKittyVirtualPlacement(
            TerminalImagePlacement(
                imageId = 55,
                placementId = 7,
                anchorLine = 0,
                col = 0,
                cols = 4,
                rows = 2,
                isVirtual = true,
            ),
        )
        val frame4 = renderer.render(surface)
        assertTrue(frame4.contains("\u001b_Ga=p,U=1,q=2,i=55,p=7,c=4,r=2\u001b\\"))
    }

    @Test
    fun testCursorPositionExceedingByteCacheFallback() {
        val renderer = TuiAnsiRenderer()
        val surface = TuiSurface(rows = 1, cols = 2)
        surface.cursorRow = 300
        surface.cursorCol = 260

        val output = renderer.render(surface)
        assertTrue(output.contains("\u001b[301;261H"))
    }
}
