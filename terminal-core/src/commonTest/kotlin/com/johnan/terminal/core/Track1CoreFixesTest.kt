package com.johnan.terminal.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class Track1CoreFixesTest {
    @Test
    fun `terminal version constant matches xtversion response`() {
        assertTrue(TerminalEmulator.TERMINAL_VERSION.isNotBlank())
        assertTrue(Regex("""\d+\.\d+\.\d+.*""").matches(TerminalEmulator.TERMINAL_VERSION))
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(onTerminalResponse = { responses.add(it) })
        emulator.processOutputSync("\u001B[>0q")
        assertEquals(listOf("\u001BP>|kmp-terminal(${TerminalEmulator.TERMINAL_VERSION})\u001B\\"), responses)
    }

    @Test
    fun `autoWrapDefault and tabStopInterval are wired from config`() {
        val emulator = TerminalEmulator(
            TerminalConfig(
                initialRows = 4,
                initialCols = 12,
                autoWrapDefault = false,
                tabStopInterval = 4,
            ),
        )
        assertFalse(emulator.getScreenBuffer().autoWrapMode)
        emulator.processOutputSync("0123456789ABCDEF")
        assertEquals(0, emulator.getScreenBuffer().cursorRow)
        assertEquals(11, emulator.getScreenBuffer().cursorCol)

        emulator.processOutputSync("\r\t")
        assertEquals(4, emulator.getScreenBuffer().cursorCol)
        emulator.processOutputSync("\t")
        assertEquals(8, emulator.getScreenBuffer().cursorCol)
    }

    @Test
    fun `programmable tab stops HTS TBC CHT CBT and resize copy reset`() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 4, initialCols = 20))
        // Clear all tab stops, then set custom stops at col 3 and col 11
        emulator.processOutputSync("\u001B[3g\u001B[1;4H\u001BH\u001B[1;12H\u001BH")
        emulator.processOutputSync("\r\t")
        assertEquals(3, emulator.getScreenBuffer().cursorCol)
        emulator.processOutputSync("\t")
        assertEquals(11, emulator.getScreenBuffer().cursorCol)

        // CHT from col 0 by 2 -> col 11
        emulator.processOutputSync("\r\u001B[2I")
        assertEquals(11, emulator.getScreenBuffer().cursorCol)

        // CBT by 1 -> col 3, by 1 -> col 0
        emulator.processOutputSync("\u001B[Z")
        assertEquals(3, emulator.getScreenBuffer().cursorCol)
        emulator.processOutputSync("\u001B[Z")
        assertEquals(0, emulator.getScreenBuffer().cursorCol)

        // TBC mode 0 clears stop at current col 3
        emulator.processOutputSync("\u001B[1;4H\u001B[0g\r\t")
        assertEquals(11, emulator.getScreenBuffer().cursorCol)

        // Resize preserves stop at 11 and adds default stops >= 20 (i.e. 24)
        val copy = emulator.copy()
        assertTrue(emulator.resizeSync(4, 30))
        emulator.processOutputSync("\r\t")
        assertEquals(11, emulator.getScreenBuffer().cursorCol)
        emulator.processOutputSync("\u001B[1I")
        assertEquals(24, emulator.getScreenBuffer().cursorCol)
        emulator.processOutputSync("\r\u001B[2I")
        assertEquals(24, emulator.getScreenBuffer().cursorCol)
        emulator.processOutputSync("\u001B[I")
        assertEquals(29, emulator.getScreenBuffer().cursorCol)

        // Copy remained independent (width 20, stop at 11)
        copy.processOutputSync("\r\t")
        assertEquals(11, copy.getScreenBuffer().cursorCol)

        // Alternate screen resize also updates tabStops
        emulator.processOutputSync("\u001B[?1049h")
        assertTrue(emulator.resizeSync(4, 35))
        emulator.processOutputSync("\r\u001B[3I")
        assertEquals(32, emulator.getScreenBuffer().cursorCol)
        emulator.processOutputSync("\u001B[?1049l")

        // resetSync restores default tab stops
        emulator.resetSync()
        emulator.processOutputSync("\t")
        assertEquals(8, emulator.getScreenBuffer().cursorCol)
    }

    @Test
    fun `cursor blinking default override and shape override lifecycle`() {
        val emulator = TerminalEmulator(
            TerminalConfig(initialRows = 4, initialCols = 10, cursorBlinkingDefault = true),
        )
        assertTrue(emulator.cursorBlinking)
        assertNull(emulator.cursorBlinkingOverride)
        assertFalse(emulator.cursorShapeOverridden)
        assertTrue(emulator.screenState.value.cursorBlinking)
        assertNull(emulator.screenState.value.cursorBlinkingOverride)
        assertFalse(emulator.screenState.value.cursorShapeOverridden)

        // DECSCUSR 4 -> underline steady
        emulator.processOutputSync("\u001B[4 q")
        assertEquals(CursorShape.UNDERLINE, emulator.cursorShape)
        assertFalse(emulator.cursorBlinking)
        assertEquals(false, emulator.cursorBlinkingOverride)
        assertTrue(emulator.cursorShapeOverridden)
        assertEquals(false, emulator.screenState.value.cursorBlinkingOverride)
        assertTrue(emulator.screenState.value.cursorShapeOverridden)

        val copy = emulator.copy()
        assertEquals(false, copy.cursorBlinkingOverride)
        assertTrue(copy.cursorShapeOverridden)

        // DECSCUSR 0 -> block, clears overrides
        emulator.processOutputSync("\u001B[0 q")
        assertEquals(CursorShape.BLOCK, emulator.cursorShape)
        assertTrue(emulator.cursorBlinking)
        assertNull(emulator.cursorBlinkingOverride)
        assertFalse(emulator.cursorShapeOverridden)

        // DEC mode 12 sets override
        emulator.processOutputSync("\u001B[?12l")
        assertFalse(emulator.cursorBlinking)
        assertEquals(false, emulator.cursorBlinkingOverride)
        emulator.processOutputSync("\u001B[?12h")
        assertTrue(emulator.cursorBlinking)
        assertEquals(true, emulator.cursorBlinkingOverride)

        // DECSTR restores cursorBlinkingDefault and clears overrides
        emulator.processOutputSync("\u001B[6 q\u001B[!p")
        assertEquals(CursorShape.BLOCK, emulator.cursorShape)
        assertTrue(emulator.cursorBlinking)
        assertNull(emulator.cursorBlinkingOverride)
        assertFalse(emulator.cursorShapeOverridden)

        // RIS restores cursorBlinkingDefault and clears overrides
        emulator.processOutputSync("\u001B[2 q\u001Bc")
        assertEquals(CursorShape.BLOCK, emulator.cursorShape)
        assertTrue(emulator.cursorBlinking)
        assertNull(emulator.cursorBlinkingOverride)
        assertFalse(emulator.cursorShapeOverridden)

        // resetSync on copy clears overrides
        copy.resetSync()
        assertEquals(CursorShape.BLOCK, copy.cursorShape)
        assertTrue(copy.cursorBlinking)
        assertNull(copy.cursorBlinkingOverride)
        assertFalse(copy.cursorShapeOverridden)
    }

    @Test
    fun `bellBehavior ignore suppresses bellCount`() {
        val ignored = TerminalEmulator(TerminalConfig(bellBehavior = BellBehavior.IGNORE))
        ignored.processOutputSync("\u0007\u0007")
        assertEquals(0L, ignored.bellCount)

        val visual = TerminalEmulator(TerminalConfig(bellBehavior = BellBehavior.VISUAL))
        visual.processOutputSync("\u0007")
        assertEquals(1L, visual.bellCount)
    }

    @Test
    fun `formatPaste strips bracketed paste escape sequences`() {
        val emulator = TerminalEmulator(TerminalConfig(bracketedPasteEnabled = true))
        emulator.processOutputSync("\u001B[?2004h")
        val formatted = emulator.formatPaste("hello\u001B[201~evil\u001B[200~world")
        assertEquals("\u001B[200~helloevilworld\u001B[201~", formatted)
    }

    @Test
    fun `mouseTrackingEnabled false blocks mouse DECSET modes`() {
        val emulator = TerminalEmulator(TerminalConfig(mouseTrackingEnabled = false))
        emulator.processOutputSync("\u001B[?1000h\u001B[?1002h\u001B[?1003h\u001B[?1006h")
        assertEquals(MouseTrackingMode.None, emulator.mouseTrackingMode)
        assertFalse(emulator.sgrMouseModeEnabled)
    }

    @Test
    fun `alternate screen scrolling does not leak into primary scrollback`() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 3, initialCols = 10, maxScrollback = 20))
        emulator.processOutputSync("p1\r\np2\r\np3\r\np4")
        val primarySbCount = emulator.getScreenBuffer().scrollbackSize
        assertEquals(1, primarySbCount)

        emulator.processOutputSync("\u001B[?1049h")
        emulator.processOutputSync("a1\r\na2\r\na3\r\na4\r\na5\r\na6")
        assertEquals(primarySbCount, emulator.getScreenBuffer().scrollbackSize)

        emulator.processOutputSync("\u001B[?1049l")
        assertEquals(primarySbCount, emulator.getScreenBuffer().scrollbackSize)
    }

    @Test
    fun `scrollbackWrapped tracks soft wraps into scrollback and packs wrapped flag`() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 3, initialCols = 5, maxScrollback = 20))
        // "1234567" wraps row 0 -> row 1, then newlines push row 0 (wrapped) and row 1 (not wrapped) into scrollback
        emulator.processOutputSync("1234567\r\nA\r\nB\r\nC")
        val buffer = emulator.getScreenBuffer()
        assertEquals(2, buffer.scrollbackSize)
        assertTrue(buffer.isScrollbackRowWrapped(0))
        assertFalse(buffer.isScrollbackRowWrapped(1))

        val copyBuf = emulator.copy().getScreenBuffer()
        assertTrue(copyBuf.isScrollbackRowWrapped(0))
        assertFalse(copyBuf.isScrollbackRowWrapped(1))

        val packed = IntArray(3 * 5 * TerminalEmulator.PACKED_CELL_INTS)
        emulator.packViewportCells(
            maxCells = 15,
            scrollbackOffset = 2,
            palette = TerminalPalette.DEFAULT,
            isDark = true,
        ) { offset, codepoint, fgRgb, bgRgb, attrs ->
            packed[offset] = codepoint
            packed[offset + 1] = fgRgb
            packed[offset + 2] = bgRgb
            packed[offset + 3] = attrs
        }
        val row0Attrs = packed[3]
        val row1Attrs = packed[5 * TerminalEmulator.PACKED_CELL_INTS + 3]
        assertTrue((row0Attrs and TerminalEmulator.ATTR_ROW_WRAPPED) != 0)
        assertEquals(0, row1Attrs and TerminalEmulator.ATTR_ROW_WRAPPED)
    }

    @Test
    fun `csi 3 J clears scrollback and shifts prompt marks and placements`() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 3, initialCols = 10, maxScrollback = 20))
        emulator.processOutputSync("L1\r\nL2\r\nL3\r\nL4\r\nL5")
        val buf = emulator.getScreenBuffer()
        assertEquals(2, buf.scrollbackSize)

        // Record prompt mark on visible line (absLine = 2 + 2 = 4) and add an older one via copy/order
        emulator.processOutputSync("\u001B]133;A\u0007")
        val initialMarks = emulator.getPromptMarks()
        assertEquals(1, initialMarks.size)
        assertEquals(4, initialMarks[0].absLine)

        // Add image placement at anchorLine = 0 (inside scrollback, rows=1 -> dropped) and anchorLine = 3 (shifted to 1)
        val img = TerminalImage(1, 0, 1, 1, byteArrayOf(0, 0, 0, -1), version = 1L)
        assertTrue(buf.storeImage(img))
        buf.addPlacement(
            TerminalImagePlacement(imageId = 1, placementId = 1, anchorLine = 0, col = 0, cols = 1, rows = 1)
        )
        buf.addPlacement(
            TerminalImagePlacement(imageId = 1, placementId = 2, anchorLine = 3, col = 0, cols = 1, rows = 1)
        )
        val prevSbVer = buf.scrollbackVersion
        val prevGfxVer = buf.graphicsVersion

        emulator.processOutputSync("\u001B[3J")
        assertEquals(0, buf.scrollbackSize)
        assertFalse(buf.isScrollbackRowWrapped(0))
        assertEquals(prevSbVer + 1, buf.scrollbackVersion)
        assertEquals(prevGfxVer + 1, buf.graphicsVersion)
        assertEquals(listOf(PromptMark(PromptMarkType.PROMPT_START, absLine = 2, col = 2)), emulator.getPromptMarks())
        val remainingPlacements = buf.getPlacements()
        assertEquals(1, remainingPlacements.size)
        assertEquals(2, remainingPlacements[0].placementId)
        assertEquals(1, remainingPlacements[0].anchorLine)
    }

    @Test
    fun `dsr 5 and extended csi cursor movements`() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 6, initialCols = 20),
            onTerminalResponse = { responses.add(it) },
        )
        emulator.processOutputSync("\u001B[5n")
        assertEquals(listOf("\u001B[0n"), responses)

        val buf = emulator.getScreenBuffer()
        emulator.processOutputSync("\u001B[2;6H")
        assertEquals(1 to 5, buf.cursorRow to buf.cursorCol)

        // CNL (E) -> down 2, col 0
        emulator.processOutputSync("\u001B[2E")
        assertEquals(3 to 0, buf.cursorRow to buf.cursorCol)

        // HPA (`) -> col 8 (1-based 9)
        emulator.processOutputSync("\u001B[9`")
        assertEquals(3 to 8, buf.cursorRow to buf.cursorCol)

        // CPL (F) -> up 1, col 0
        emulator.processOutputSync("\u001B[1F")
        assertEquals(2 to 0, buf.cursorRow to buf.cursorCol)

        // HPR (a) -> forward 4
        emulator.processOutputSync("\u001B[4a")
        assertEquals(2 to 4, buf.cursorRow to buf.cursorCol)

        // VPR (e) -> down 2
        emulator.processOutputSync("\u001B[2e")
        assertEquals(4 to 4, buf.cursorRow to buf.cursorCol)

        // VPB (k) -> up 3
        emulator.processOutputSync("\u001B[3k")
        assertEquals(1 to 4, buf.cursorRow to buf.cursorCol)
    }

    @Test
    fun `decrqss sgr reflects active attributes and colors`() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(onTerminalResponse = { responses.add(it) })

        emulator.processOutputSync("\u001BP\$qm\u001B\\")
        assertEquals("\u001BP1\$r0m\u001B\\", responses.removeLast())

        emulator.processOutputSync("\u001B[1;3;4:3;31;48;2;10;20;30;58;5;196m")
        emulator.processOutputSync("\u001BP\$qm\u001B\\")
        assertEquals("\u001BP1\$r0;1;3;4:3;31;48;2;10;20;30;58;5;196m\u001B\\", responses.removeLast())
    }

    @Test
    fun `decstr ris and resetSync clear saved cursor and extra modes`() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 6, initialCols = 20))
        emulator.processOutputSync("\u001B[4;10H\u001B7\u001B[2;5r\u001B[?25l\u001B[>3u\u001B]8;;https://a.b\u0007")
        emulator.processOutputSync("\u001B[!p")

        val buf = emulator.getScreenBuffer()
        assertEquals(0, buf.scrollTop)
        assertEquals(5, buf.scrollBottom)
        assertTrue(buf.cursorVisible)
        assertEquals(0, emulator.kittyKeyboardFlags)
        assertNull(buf.currentHyperlinkUrl)

        // Saved cursor was reset to (0, 0)
        emulator.processOutputSync("\u001B[3;3H\u001B8")
        assertEquals(0 to 0, buf.cursorRow to buf.cursorCol)

        // RIS resets saved cursor too
        emulator.processOutputSync("\u001B[5;5H\u001B7\u001Bc\u001B[4;4H\u001B8")
        assertEquals(0 to 0, buf.cursorRow to buf.cursorCol)

        // resetSync resets saved cursor too
        emulator.processOutputSync("\u001B[5;5H\u001B7")
        emulator.resetSync()
        emulator.processOutputSync("\u001B[4;4H\u001B8")
        assertEquals(0 to 0, buf.cursorRow to buf.cursorCol)
    }

    @Test
    fun `packGridToBuffer honors dynamic foreground background and palette overrides`() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 2, initialCols = 4))
        emulator.processOutputSync("\u001B]10;#112233\u0007\u001B]11;#445566\u0007\u001B]4;1;#abcdef\u0007")
        emulator.processOutputSync("A\u001B[31mB\u001B[7mC")

        assertEquals(mapOf(1 to 0xABCDEF), emulator.screenState.value.dynamicPaletteOverrides)

        val buf = IntArray(2 * 4 * TerminalEmulator.PACKED_CELL_INTS)
        emulator.packGridToBuffer(buf, TerminalPalette.DEFAULT, isDark = true)

        // Cell 0 ('A'): default fg -> 0x112233, default bg -> 0x445566
        assertEquals(0x112233, buf[1])
        assertEquals(0x445566, buf[2])

        // Cell 1 ('B'): standard(1) fg -> 0xABCDEF, default bg -> 0x445566
        val c1 = TerminalEmulator.PACKED_CELL_INTS
        assertEquals(0xABCDEF, buf[c1 + 1])
        assertEquals(0x445566, buf[c1 + 2])

        // Cell 2 ('C'): reverse with fg=standard(1), bg=default -> effective fg=0x445566 (bg), effective bg=0xABCDEF (fg)
        val c2 = 2 * TerminalEmulator.PACKED_CELL_INTS
        assertEquals(0x445566, buf[c2 + 1])
        assertEquals(0xABCDEF, buf[c2 + 2])
    }
}
