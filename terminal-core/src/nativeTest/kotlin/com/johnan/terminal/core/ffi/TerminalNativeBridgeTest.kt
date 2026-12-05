@file:OptIn(ExperimentalForeignApi::class, ExperimentalNativeApi::class)

package com.johnan.terminal.core.ffi

import com.johnan.terminal.core.TerminalEmulator
import com.johnan.terminal.core.TerminalPalette
import com.johnan.terminal.core.UnderlineStyle
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.MemScope
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.set
import kotlin.experimental.ExperimentalNativeApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TerminalNativeBridgeTest {
    private fun MemScope.allocBytes(bytes: ByteArray): CPointer<ByteVar> {
        val ptr = allocArray<ByteVar>(bytes.size)
        for (i in bytes.indices) {
            ptr[i] = bytes[i]
        }
        return ptr
    }

    private fun MemScope.allocString(str: String): CPointer<ByteVar> =
        allocBytes(str.encodeToByteArray())

    private fun MemScope.feedText(
        handle: COpaquePointer,
        text: String,
    ) {
        val bytes = text.encodeToByteArray()
        terminalProcessBytes(handle, allocBytes(bytes), bytes.size)
    }

    @Test
    fun testTerminalCreateAndProperties() {
        val handle = terminalCreate(rows = 24, cols = 80, maxScrollback = 100, osc52PolicyOrdinal = 1)
        try {
            assertEquals(24, terminalGetRows(handle))
            assertEquals(80, terminalGetCols(handle))
            assertEquals(0, terminalGetCursorRow(handle))
            assertEquals(0, terminalGetCursorCol(handle))
            assertEquals(1, terminalIsCursorVisible(handle))
            assertEquals(0L, terminalGetBellCount(handle))
            assertEquals(0L, terminalGetClipboardWriteCount(handle))
            assertEquals(0, terminalGetScrollbackSize(handle))
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalProcessBytesAndCursor() = memScoped {
        val handle = terminalCreate(rows = 10, cols = 40, maxScrollback = 50, osc52PolicyOrdinal = 0)
        try {
            val text = "Line 1\r\nLine 2"
            val bytes = text.encodeToByteArray()
            val ptr = allocBytes(bytes)

            terminalProcessBytes(handle, ptr, bytes.size)
            assertEquals(1, terminalGetCursorRow(handle))
            assertEquals(6, terminalGetCursorCol(handle))

            // Null pointer and zero length handling
            terminalProcessBytes(handle, null, 10)
            terminalProcessBytes(handle, ptr, 0)
            terminalProcessBytes(handle, ptr, -1)
            assertEquals(1, terminalGetCursorRow(handle))
            assertEquals(6, terminalGetCursorCol(handle))
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalResize() {
        val handle = terminalCreate(rows = 24, cols = 80, maxScrollback = 100, osc52PolicyOrdinal = 0)
        try {
            val resized = terminalResize(handle, rows = 30, cols = 100)
            assertEquals(1, resized)
            assertEquals(30, terminalGetRows(handle))
            assertEquals(100, terminalGetCols(handle))

            // Invalid dimensions
            assertEquals(0, terminalResize(handle, rows = 0, cols = 100))
            assertEquals(0, terminalResize(handle, rows = 30, cols = -1))
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalClearAndReset() = memScoped {
        val handle = terminalCreate(rows = 5, cols = 20, maxScrollback = 10, osc52PolicyOrdinal = 0)
        try {
            val text = "Hello"
            val ptr = allocString(text)
            terminalProcessBytes(handle, ptr, text.length)
            assertEquals(5, terminalGetCursorCol(handle))

            terminalClear(handle)
            assertEquals(0, terminalGetCursorRow(handle))
            assertEquals(0, terminalGetCursorCol(handle))

            terminalProcessBytes(handle, ptr, text.length)
            assertEquals(5, terminalGetCursorCol(handle))

            terminalReset(handle)
            assertEquals(0, terminalGetCursorRow(handle))
            assertEquals(0, terminalGetCursorCol(handle))
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalCopy() = memScoped {
        val handle = terminalCreate(rows = 10, cols = 30, maxScrollback = 20, osc52PolicyOrdinal = 0)
        try {
            val initial = "ABC"
            terminalProcessBytes(handle, allocString(initial), initial.length)

            val cloneHandle = terminalCopy(handle)
            try {
                assertEquals(10, terminalGetRows(cloneHandle))
                assertEquals(30, terminalGetCols(cloneHandle))
                assertEquals(3, terminalGetCursorCol(cloneHandle))

                // Mutating clone does not mutate original
                val more = "DEF"
                terminalProcessBytes(cloneHandle, allocString(more), more.length)
                assertEquals(6, terminalGetCursorCol(cloneHandle))
                assertEquals(3, terminalGetCursorCol(handle))
            } finally {
                terminalDestroy(cloneHandle)
            }
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalCursorVisibilityToggle() = memScoped {
        val handle = terminalCreate(rows = 5, cols = 20, maxScrollback = 10, osc52PolicyOrdinal = 0)
        try {
            assertEquals(1, terminalIsCursorVisible(handle))

            // Hide cursor DECTCSR: \u001B[?25l
            val hideSeq = "\u001B[?25l"
            terminalProcessBytes(handle, allocString(hideSeq), hideSeq.length)
            assertEquals(0, terminalIsCursorVisible(handle))

            // Show cursor DECTCSR: \u001B[?25h
            val showSeq = "\u001B[?25h"
            terminalProcessBytes(handle, allocString(showSeq), showSeq.length)
            assertEquals(1, terminalIsCursorVisible(handle))
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalBellCount() = memScoped {
        val handle = terminalCreate(rows = 5, cols = 20, maxScrollback = 10, osc52PolicyOrdinal = 0)
        try {
            assertEquals(0L, terminalGetBellCount(handle))

            // Send two BEL characters (ASCII 7)
            val belSeq = "\u0007\u0007"
            terminalProcessBytes(handle, allocString(belSeq), belSeq.length)
            assertEquals(2L, terminalGetBellCount(handle))
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalClipboardAndLastWrite() = memScoped {
        // osc52PolicyOrdinal = 1 -> ALWAYS_ALLOW
        val handle = terminalCreate(rows = 5, cols = 20, maxScrollback = 10, osc52PolicyOrdinal = 1)
        try {
            assertEquals(0L, terminalGetClipboardWriteCount(handle))
            assertEquals(-1, terminalGetLastClipboardWrite(handle, null, 0))

            // OSC 52 write: "Hello" in Base64 is "SGVsbG8="
            val osc52 = "\u001B]52;c;SGVsbG8=\u0007"
            terminalProcessBytes(handle, allocString(osc52), osc52.length)

            assertEquals(1L, terminalGetClipboardWriteCount(handle))

            // Query length with null buffer
            val len = terminalGetLastClipboardWrite(handle, null, 0)
            assertEquals(5, len)

            // Read into buffer
            val clipBuf = allocArray<ByteVar>(len)
            val written = terminalGetLastClipboardWrite(handle, clipBuf, len)
            assertEquals(5, written)
            assertEquals("Hello", clipBuf.readBytes(written).decodeToString())
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalScrollbackSize() = memScoped {
        val handle = terminalCreate(rows = 2, cols = 10, maxScrollback = 10, osc52PolicyOrdinal = 0)
        try {
            assertEquals(0, terminalGetScrollbackSize(handle))

            // Print 4 newlines to scroll text into scrollback
            val lines = "R1\r\nR2\r\nR3\r\nR4\r\n"
            terminalProcessBytes(handle, allocString(lines), lines.length)

            assertTrue(terminalGetScrollbackSize(handle) > 0)
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalReadGrid() = memScoped {
        val handle = terminalCreate(rows = 1, cols = 2, maxScrollback = 0, osc52PolicyOrdinal = 0)
        try {
            // Null buffer or non-positive capacity returns 0
            assertEquals(0, terminalReadGrid(handle, null, 2, 0))

            val gridBuf = allocArray<IntVar>(8)
            assertEquals(0, terminalReadGrid(handle, gridBuf, 0, 0))

            // Red FG (SGR 31), Green BG (SGR 42), Bold (SGR 1)
            val seq = "\u001B[31;42;1mXY"
            terminalProcessBytes(handle, allocString(seq), seq.length)

            val written = terminalReadGrid(handle, gridBuf, 2, paletteOrdinal = 0)
            assertEquals(2, written)

            // Cell 0 ('X')
            assertEquals('X'.code, gridBuf[0])
            assertEquals(TerminalPalette.DEFAULT.red, gridBuf[1])
            assertEquals(TerminalPalette.DEFAULT.green, gridBuf[2])
            assertTrue((gridBuf[3] and TerminalEmulator.ATTR_BOLD) != 0)

            // Cell 1 ('Y')
            assertEquals('Y'.code, gridBuf[4])
            assertEquals(TerminalPalette.DEFAULT.red, gridBuf[5])
            assertEquals(TerminalPalette.DEFAULT.green, gridBuf[6])
            assertTrue((gridBuf[7] and TerminalEmulator.ATTR_BOLD) != 0)

            // Test palette ordinal 2 (Solarized Light)
            terminalReadGrid(handle, gridBuf, 2, paletteOrdinal = 2)
            assertEquals(TerminalPalette.SOLARIZED_LIGHT.red, gridBuf[1])
            assertEquals(TerminalPalette.SOLARIZED_LIGHT.green, gridBuf[2])
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalExtractSelection() = memScoped {
        val handle = terminalCreate(rows = 2, cols = 20, maxScrollback = 0, osc52PolicyOrdinal = 0)
        try {
            val text = "SelectionTest"
            terminalProcessBytes(handle, allocString(text), text.length)

            // Query selection length with null buffer
            val selLen = terminalExtractSelection(handle, 0, 0, 0, 8, null, 0)
            assertEquals(9, selLen)

            // Read selection
            val selBuf = allocArray<ByteVar>(selLen)
            val written = terminalExtractSelection(handle, 0, 0, 0, 8, selBuf, selLen)
            assertEquals(9, written)
            assertEquals("Selection", selBuf.readBytes(written).decodeToString())
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalWindowTitle() = memScoped {
        val handle = terminalCreate(rows = 5, cols = 20, maxScrollback = 0, osc52PolicyOrdinal = 0)
        try {
            // Unset window title returns -1
            assertEquals(-1, terminalGetWindowTitle(handle, null, 0))

            // Set window title via OSC 0: \u001B]0;My Terminal\u0007
            val seq = "\u001B]0;My Terminal\u0007"
            terminalProcessBytes(handle, allocString(seq), seq.length)

            val titleLen = terminalGetWindowTitle(handle, null, 0)
            val expectedTitle = "My Terminal"
            assertEquals(expectedTitle.length, titleLen)

            val titleBuf = allocArray<ByteVar>(titleLen)
            val written = terminalGetWindowTitle(handle, titleBuf, titleLen)
            assertEquals(titleLen, written)
            assertEquals(expectedTitle, titleBuf.readBytes(written).decodeToString())
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalMouseTrackingAndSgr() = memScoped {
        val handle = terminalCreate(rows = 5, cols = 20, maxScrollback = 0, osc52PolicyOrdinal = 0)
        try {
            assertEquals(0, terminalGetMouseTrackingMode(handle))
            assertEquals(0, terminalIsSgrMouseModeEnabled(handle))

            // Normal tracking (1000h)
            val clickSeq = "\u001B[?1000h"
            terminalProcessBytes(handle, allocString(clickSeq), clickSeq.length)
            assertEquals(1, terminalGetMouseTrackingMode(handle))

            // Button event tracking (1002h)
            val buttonSeq = "\u001B[?1002h"
            terminalProcessBytes(handle, allocString(buttonSeq), buttonSeq.length)
            assertEquals(2, terminalGetMouseTrackingMode(handle))

            // Any event tracking (1003h)
            val anySeq = "\u001B[?1003h"
            terminalProcessBytes(handle, allocString(anySeq), anySeq.length)
            assertEquals(3, terminalGetMouseTrackingMode(handle))

            // SGR mouse mode (1006h)
            val sgrOn = "\u001B[?1006h"
            terminalProcessBytes(handle, allocString(sgrOn), sgrOn.length)
            assertEquals(1, terminalIsSgrMouseModeEnabled(handle))

            val sgrOff = "\u001B[?1006l"
            terminalProcessBytes(handle, allocString(sgrOff), sgrOff.length)
            assertEquals(0, terminalIsSgrMouseModeEnabled(handle))
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalReadViewportWithScrollbackAndRawColors() = memScoped {
        val handle = terminalCreate(rows = 2, cols = 4, maxScrollback = 10, osc52PolicyOrdinal = 0)
        try {
            // Write 3 lines: line 1 scrolled to scrollback, line 2 in scrollback, line 3 live
            val text = "\u001B[31mA\r\n\u001B[32mB\r\n\u001B[34mC"
            terminalProcessBytes(handle, allocString(text), text.length)

            assertTrue(terminalGetScrollbackSize(handle) >= 1)

            val maxCells = 8
            val viewBuf = allocArray<IntVar>(maxCells * 4)

            // Read with scrollbackOffset = 1 and paletteOrdinal = -1 (raw ANSI colors)
            val count = terminalReadViewport(handle, viewBuf, maxCells, scrollbackOffset = 1, paletteOrdinal = -1)
            assertEquals(8, count)

            // When offset = 1, startLine is sbSize - 1, which corresponds to the line with 'A'
            assertEquals('A'.code, viewBuf[0])
            // Standard Red (code 1): 0x0100_0000 or 1
            assertEquals(0x0100_0001, viewBuf[1])

            // Next row in viewport is live line 0 with 'B' (Standard Green: 0x0100_0002)
            val row1Offset = 4 * 4
            assertEquals('B'.code, viewBuf[row1Offset])
            assertEquals(0x0100_0002, viewBuf[row1Offset + 1])

            // Live viewport with scrollbackOffset = 0: shows 'B' and 'C'
            terminalReadViewport(handle, viewBuf, maxCells, scrollbackOffset = 0, paletteOrdinal = -1)
            assertEquals('B'.code, viewBuf[0])
            assertEquals(0x0100_0002, viewBuf[1])
            assertEquals('C'.code, viewBuf[row1Offset])
            assertEquals(0x0100_0004, viewBuf[row1Offset + 1])
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalReadViewportWideChar() = memScoped {
        val handle = terminalCreate(rows = 2, cols = 6, maxScrollback = 0, osc52PolicyOrdinal = 0)
        try {
            val text = "🚀漢"
            terminalProcessBytes(handle, allocString(text), text.encodeToByteArray().size)

            val maxCells = 12
            val viewBuf = allocArray<IntVar>(maxCells * 4)
            val count = terminalReadViewport(handle, viewBuf, maxCells, scrollbackOffset = 0, paletteOrdinal = 0)
            assertEquals(12, count)

            // Cell 0: Rocket emoji (0x1F680)
            assertEquals(0x1F680, viewBuf[0])
            assertTrue((viewBuf[3] and TerminalEmulator.ATTR_WIDE_CHAR) != 0)
            assertEquals(0, viewBuf[3] and TerminalEmulator.ATTR_WIDE_SPACER)

            // Cell 1: Wide spacer
            assertTrue((viewBuf[7] and TerminalEmulator.ATTR_WIDE_SPACER) != 0)
            assertEquals(0, viewBuf[7] and TerminalEmulator.ATTR_WIDE_CHAR)

            // Cell 2: CJK character (0x6F22)
            assertEquals(0x6F22, viewBuf[8])
            assertTrue((viewBuf[11] and TerminalEmulator.ATTR_WIDE_CHAR) != 0)
            assertEquals(0, viewBuf[11] and TerminalEmulator.ATTR_WIDE_SPACER)

            // Cell 3: Wide spacer
            assertTrue((viewBuf[15] and TerminalEmulator.ATTR_WIDE_SPACER) != 0)
            assertEquals(0, viewBuf[15] and TerminalEmulator.ATTR_WIDE_CHAR)
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalCursorShapeAndControlModes() = memScoped {
        val handle = terminalCreate(rows = 5, cols = 20, maxScrollback = 10, osc52PolicyOrdinal = 0)
        try {
            assertEquals(0, terminalGetCursorShape(handle))
            assertEquals(0, terminalIsCursorBlinking(handle))
            assertEquals(0, terminalIsSynchronizedOutputEnabled(handle))
            assertEquals(0, terminalIsFocusReportingEnabled(handle))

            // DECSCUSR 6: steady beam (shape = 2, blinking = 0)
            val beamSeq = "\u001B[6 q"
            terminalProcessBytes(handle, allocString(beamSeq), beamSeq.length)
            assertEquals(2, terminalGetCursorShape(handle))
            assertEquals(0, terminalIsCursorBlinking(handle))

            // DECSCUSR 3: blinking underline (shape = 1, blinking = 1)
            val underlineSeq = "\u001B[3 q"
            terminalProcessBytes(handle, allocString(underlineSeq), underlineSeq.length)
            assertEquals(1, terminalGetCursorShape(handle))
            assertEquals(1, terminalIsCursorBlinking(handle))

            // DEC mode 2026: Synchronized output
            val syncOn = "\u001B[?2026h"
            terminalProcessBytes(handle, allocString(syncOn), syncOn.length)
            assertEquals(1, terminalIsSynchronizedOutputEnabled(handle))

            val syncOff = "\u001B[?2026l"
            terminalProcessBytes(handle, allocString(syncOff), syncOff.length)
            assertEquals(0, terminalIsSynchronizedOutputEnabled(handle))

            // DEC mode 1004: Focus reporting
            val focusOn = "\u001B[?1004h"
            terminalProcessBytes(handle, allocString(focusOn), focusOn.length)
            assertEquals(1, terminalIsFocusReportingEnabled(handle))

            val focusOff = "\u001B[?1004l"
            terminalProcessBytes(handle, allocString(focusOff), focusOff.length)
            assertEquals(0, terminalIsFocusReportingEnabled(handle))
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalKittyKeyboardAndDrainResponse() = memScoped {
        val handle = terminalCreate(rows = 5, cols = 20, maxScrollback = 10, osc52PolicyOrdinal = 0)
        try {
            assertEquals(0, terminalGetKittyKeyboardFlags(handle))
            assertEquals(-1, terminalDrainResponse(handle, null, 0))

            // Push Kitty progressive keyboard flag: 1 (DISAMBIGUATE_ESCAPE_CODES)
            val pushFlagSeq = "\u001B[>1u"
            terminalProcessBytes(handle, allocString(pushFlagSeq), pushFlagSeq.length)
            assertEquals(1, terminalGetKittyKeyboardFlags(handle))

            // Query Kitty keyboard flags: \u001B[?u triggers response \u001B[?1u
            val querySeq = "\u001B[?u"
            terminalProcessBytes(handle, allocString(querySeq), querySeq.length)

            val respLen = terminalDrainResponse(handle, null, 0)
            assertEquals(5, respLen)

            val respBuf = allocArray<ByteVar>(respLen)
            val drainedLen = terminalDrainResponse(handle, respBuf, respLen)
            assertEquals(5, drainedLen)
            assertEquals("\u001B[?1u", respBuf.readBytes(drainedLen).decodeToString())

            // Buffer should now be cleared
            assertEquals(-1, terminalDrainResponse(handle, null, 0))

            // Test key event encoding for Escape (codepoint 27) with flag 1
            val encBuf = allocArray<ByteVar>(16)
            val encLen = terminalEncodeKeyEvent(
                handle = handle,
                codepoint = 27,
                modifiers = 0,
                eventTypeOrdinal = 1,
                outUtf8 = encBuf,
                capacity = 16,
            )
            assertEquals(5, encLen)
            assertEquals("\u001B[27u", encBuf.readBytes(encLen).decodeToString())
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalSemanticShellAndUnderlineStyleFfi() = memScoped {
        val handle = terminalCreate(rows = 5, cols = 30, maxScrollback = 10, osc52PolicyOrdinal = 0)
        try {
            // Working directory unset initially
            assertEquals(-1, terminalGetWorkingDirectory(handle, null, 0))
            assertEquals(-1, terminalGetLastExitCode(handle))
            assertEquals(0, terminalIsCommandRunning(handle))
            assertEquals(-1, terminalExtractLastCommandOutput(handle, null, 0))

            // Set working directory via OSC 7
            val osc7 = "\u001B]7;file://localhost/tmp/testdir\u0007"
            terminalProcessBytes(handle, allocString(osc7), osc7.length)

            val cwdLen = terminalGetWorkingDirectory(handle, null, 0)
            val expectedCwd = "/tmp/testdir"
            assertEquals(expectedCwd.length, cwdLen)

            val cwdBuf = allocArray<ByteVar>(cwdLen)
            val writtenCwd = terminalGetWorkingDirectory(handle, cwdBuf, cwdLen)
            assertEquals(cwdLen, writtenCwd)
            assertEquals(expectedCwd, cwdBuf.readBytes(writtenCwd).decodeToString())

            // Semantic command execution via OSC 133
            val startCmd = "\u001B]133;A\u0007$ \u001B]133;B\u0007echo hi\r\n\u001B]133;C\u0007hi\r\n"
            terminalProcessBytes(handle, allocString(startCmd), startCmd.length)
            assertEquals(1, terminalIsCommandRunning(handle))

            val cmdEnd = "\u001B]133;D;0\u0007"
            terminalProcessBytes(handle, allocString(cmdEnd), cmdEnd.length)
            assertEquals(0, terminalIsCommandRunning(handle))
            assertEquals(0, terminalGetLastExitCode(handle))

            val outLen = terminalExtractLastCommandOutput(handle, null, 0)
            assertTrue(outLen > 0)
            val outBuf = allocArray<ByteVar>(outLen)
            val writtenOut = terminalExtractLastCommandOutput(handle, outBuf, outLen)
            assertEquals(outLen, writtenOut)
            assertEquals("hi", outBuf.readBytes(writtenOut).decodeToString().trim())

            // Test UnderlineStyle FFI packing in readGrid / readViewport: SGR 4:3 (curly)
            terminalClear(handle)
            val curlySeq = "\u001B[4:3mCurly\u001B[0m"
            terminalProcessBytes(handle, allocString(curlySeq), curlySeq.length)

            val gridBuf = allocArray<IntVar>(20)
            val cellsRead = terminalReadGrid(handle, gridBuf, 5, paletteOrdinal = 0)
            assertTrue(cellsRead >= 5)

            // Cell 0 should have UnderlineStyle.CURLY (ordinal 3) packed into bits 12..14
            val attrs = gridBuf[3]
            val styleOrdinal = (attrs and TerminalEmulator.ATTR_UNDERLINE_STYLE_MASK) shr
                TerminalEmulator.ATTR_UNDERLINE_STYLE_SHIFT
            assertEquals(UnderlineStyle.CURLY.ordinal, styleOrdinal)
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalProgressFfi() = memScoped {
        val handle = terminalCreate(rows = 5, cols = 20, maxScrollback = 10, osc52PolicyOrdinal = 0)
        try {
            assertEquals(0, terminalGetProgressState(handle))
            assertEquals(-1, terminalGetProgressValue(handle))

            // Normal 50%
            feedText(handle, "\u001B]9;4;1;50\u0007")
            assertEquals(1, terminalGetProgressState(handle))
            assertEquals(50, terminalGetProgressValue(handle))

            // Error 75%
            feedText(handle, "\u001B]9;4;2;75\u0007")
            assertEquals(2, terminalGetProgressState(handle))
            assertEquals(75, terminalGetProgressValue(handle))

            // Indeterminate
            feedText(handle, "\u001B]9;4;3\u0007")
            assertEquals(3, terminalGetProgressState(handle))
            assertEquals(-1, terminalGetProgressValue(handle))

            // Paused 25%
            feedText(handle, "\u001B]9;4;4;25\u0007")
            assertEquals(4, terminalGetProgressState(handle))
            assertEquals(25, terminalGetProgressValue(handle))

            // Clear progress (state 0)
            feedText(handle, "\u001B]9;4;0\u0007")
            assertEquals(0, terminalGetProgressState(handle))
            assertEquals(-1, terminalGetProgressValue(handle))
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalThemeReportingFfi() = memScoped {
        val handle = terminalCreate(rows = 5, cols = 20, maxScrollback = 10, osc52PolicyOrdinal = 0)
        try {
            assertEquals(0, terminalIsThemeReportingEnabled(handle))
            assertEquals(1, terminalIsDarkTheme(handle))

            val outBuf = allocArray<ByteVar>(32)
            // When disabled, reportThemeChanged still updates isDarkTheme but returns -1
            assertEquals(-1, terminalReportThemeChanged(handle, 0, outBuf, 32))
            assertEquals(0, terminalIsDarkTheme(handle))
            assertEquals(-1, terminalDrainResponse(handle, null, 0))

            // Enable DEC 2031 theme reporting
            feedText(handle, "\u001B[?2031h")
            assertEquals(1, terminalIsThemeReportingEnabled(handle))

            // CSI ? 996 n queries current theme -> DSR ?997;2n (light)
            feedText(handle, "\u001B[?996n")
            val dsrLen = terminalDrainResponse(handle, outBuf, 32)
            assertEquals(9, dsrLen)
            assertEquals("\u001B[?997;2n", outBuf.readBytes(dsrLen).decodeToString())

            // Single call to terminalReportThemeChanged switches to dark and returns \u001B[?997;1n once
            val repLen = terminalReportThemeChanged(handle, 1, outBuf, 32)
            assertEquals(9, repLen)
            assertEquals("\u001B[?997;1n", outBuf.readBytes(repLen).decodeToString())
            assertEquals(1, terminalIsDarkTheme(handle))

            // Verify response buffer received exactly one sequence
            val drained = terminalDrainResponse(handle, outBuf, 32)
            assertEquals(9, drained)
            assertEquals("\u001B[?997;1n", outBuf.readBytes(drained).decodeToString())

            // Disable DEC 2031
            feedText(handle, "\u001B[?2031l")
            assertEquals(0, terminalIsThemeReportingEnabled(handle))
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalRegexAndMultilineSearchFfi() = memScoped {
        val handle = terminalCreate(rows = 6, cols = 4, maxScrollback = 10, osc52PolicyOrdinal = 0)
        try {
            val errBuf = allocArray<ByteVar>(256)
            val validPattern = "foo[0-9]+"
            val validBytes = validPattern.encodeToByteArray()
            assertEquals(
                -1,
                terminalValidateSearchRegex(allocBytes(validBytes), validBytes.size, errBuf, 256),
            )

            val invalidPattern = "[unclosed"
            val invalidBytes = invalidPattern.encodeToByteArray()
            val errLen = terminalValidateSearchRegex(
                allocBytes(invalidBytes),
                invalidBytes.size,
                errBuf,
                256,
            )
            assertTrue(errLen > 0)

            val matchBuf = allocArray<IntVar>(16 * 4)
            // Invalid regex with useRegex flag (2) returns -1
            assertEquals(
                -1,
                terminalSearch(handle, allocBytes(invalidBytes), invalidBytes.size, 2, matchBuf, 16),
            )

            // Row 0..1: "abcdef" wraps at col 4 -> row 0 "abcd" (wrapped), row 1 "ef"
            // Row 2..3: "foo1" + "23  " -> let's test simpler rows: resize to 10 cols
            terminalResize(handle, rows = 6, cols = 20)
            // Row 0: "word a_word word2"
            // Row 1..2: "12345678901234567890" wraps into "abcdef" (wait: 20 cols)
            feedText(handle, "word a_word Word2\r\n")
            // Resize back? Instead, write 20 chars to wrap onto row 2
            feedText(handle, "012345678901234567ab")
            feedText(handle, "cdef foo123 foo456")

            // Case-sensitive (flags = 0) vs ignore-case (flags = 1)
            val wordBytes = "WORD".encodeToByteArray()
            assertEquals(0, terminalSearch(handle, allocBytes(wordBytes), wordBytes.size, 0, matchBuf, 16))
            assertEquals(3, terminalSearch(handle, allocBytes(wordBytes), wordBytes.size, 1, matchBuf, 16))

            // Whole-word + ignore-case (flags = 1 | 4 = 5) matches only standalone "word" at (0,0..4)
            val wholeCount = terminalSearch(handle, allocBytes(wordBytes), wordBytes.size, 5, matchBuf, 16)
            assertEquals(1, wholeCount)
            assertEquals(0, matchBuf[0])
            assertEquals(0, matchBuf[1])
            assertEquals(0, matchBuf[2])
            assertEquals(4, matchBuf[3])

            // Regex search (flags = 2): "foo\\d+"
            val regexBytes = "foo\\d+".encodeToByteArray()
            val regexCount = terminalSearch(handle, allocBytes(regexBytes), regexBytes.size, 2, matchBuf, 16)
            assertEquals(2, regexCount)
            assertEquals(2, matchBuf[0])
            assertEquals(5, matchBuf[1])
            assertEquals(2, matchBuf[2])
            assertEquals(11, matchBuf[3])
            assertEquals(2, matchBuf[4])
            assertEquals(12, matchBuf[5])
            assertEquals(2, matchBuf[6])
            assertEquals(18, matchBuf[7])

            // Wrapped multi-line match spanning row 1 col 18..20 and row 2 col 0..4
            val multiBytes = "abcdef".encodeToByteArray()
            val multiCount = terminalSearch(handle, allocBytes(multiBytes), multiBytes.size, 0, matchBuf, 16)
            assertEquals(1, multiCount)
            assertEquals(1, matchBuf[0])
            assertEquals(18, matchBuf[1])
            assertEquals(2, matchBuf[2])
            assertEquals(4, matchBuf[3])
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalGraphemeClusterExtractionFfi() = memScoped {
        val handle = terminalCreate(rows = 2, cols = 10, maxScrollback = 10, osc52PolicyOrdinal = 0)
        try {
            assertEquals(1, terminalIsGraphemeClusteringEnabled(handle))

            val accent = "e\u0301"
            val zwjFamily = "👨\u200D👩\u200D👧"
            val rocket = "🚀"
            feedText(handle, "$accent$zwjFamily$rocket")

            val bufSize = 20 * 4
            val gridBuf = allocArray<IntVar>(bufSize)
            val viewBuf = allocArray<IntVar>(bufSize)
            assertEquals(20, terminalReadGrid(handle, gridBuf, 20, 0))
            assertEquals(20, terminalReadViewport(handle, viewBuf, 20, 0, 0))

            // Cell 0 ('e' + combining acute) has ATTR_HAS_EXTRA_CLUSTER
            assertTrue((gridBuf[3] and TerminalEmulator.ATTR_HAS_EXTRA_CLUSTER) != 0)
            assertTrue((viewBuf[3] and TerminalEmulator.ATTR_HAS_EXTRA_CLUSTER) != 0)
            // Cell 1 (ZWJ family emoji, wide) has ATTR_HAS_EXTRA_CLUSTER, cell 2 is spacer
            assertTrue((gridBuf[7] and TerminalEmulator.ATTR_HAS_EXTRA_CLUSTER) != 0)
            assertTrue((viewBuf[7] and TerminalEmulator.ATTR_HAS_EXTRA_CLUSTER) != 0)
            assertTrue((gridBuf[11] and TerminalEmulator.ATTR_WIDE_SPACER) != 0)
            // Cell 3 (rocket without extra cluster) does not have ATTR_HAS_EXTRA_CLUSTER
            assertEquals(0, gridBuf[15] and TerminalEmulator.ATTR_HAS_EXTRA_CLUSTER)

            val outUtf8 = allocArray<ByteVar>(64)
            val accentLen = terminalGetCellGrapheme(handle, 0, 0, 0, outUtf8, 64)
            assertEquals(accent.encodeToByteArray().size, accentLen)
            assertEquals(accent, outUtf8.readBytes(accentLen).decodeToString())

            val zwjLen = terminalGetCellGrapheme(handle, 0, 1, 0, outUtf8, 64)
            assertEquals(zwjFamily.encodeToByteArray().size, zwjLen)
            assertEquals(zwjFamily, outUtf8.readBytes(zwjLen).decodeToString())

            // Wide spacer cell returns 0
            assertEquals(0, terminalGetCellGrapheme(handle, 0, 2, 0, outUtf8, 64))

            // Out-of-bounds returns -1
            assertEquals(-1, terminalGetCellGrapheme(handle, -1, 0, 0, outUtf8, 64))
            assertEquals(-1, terminalGetCellGrapheme(handle, 2, 0, 0, outUtf8, 64))
            assertEquals(-1, terminalGetCellGrapheme(handle, 0, -1, 0, outUtf8, 64))
            assertEquals(-1, terminalGetCellGrapheme(handle, 0, 10, 0, outUtf8, 64))

            // Push row 0 into scrollback and verify scrollbackOffset lookup
            feedText(handle, "\r\nLine1\r\nLine2")
            assertTrue(terminalGetScrollbackSize(handle) >= 1)
            val sbLen = terminalGetCellGrapheme(handle, 0, 0, 1, outUtf8, 64)
            assertEquals(accent.encodeToByteArray().size, sbLen)
            assertEquals(accent, outUtf8.readBytes(sbLen).decodeToString())

            // Toggle DEC 2027 grapheme clustering off and back on
            feedText(handle, "\u001B[?2027l")
            assertEquals(0, terminalIsGraphemeClusteringEnabled(handle))
            feedText(handle, "\u001B[?2027h")
            assertEquals(1, terminalIsGraphemeClusteringEnabled(handle))
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalDynamicPaletteRgbFfi() = memScoped {
        val handle = terminalCreate(rows = 5, cols = 20, maxScrollback = 10, osc52PolicyOrdinal = 0)
        try {
            assertEquals(-1, terminalGetDynamicForegroundRgb(handle))
            assertEquals(-1, terminalGetDynamicBackgroundRgb(handle))
            assertEquals(-1, terminalGetDynamicCursorRgb(handle))
            assertEquals(-1, terminalGetDynamicPaletteRgb(handle, 1))
            assertEquals(-1, terminalGetEffectivePaletteRgb(handle, -1, 0))
            assertEquals(-1, terminalGetEffectivePaletteRgb(handle, 256, 0))

            assertEquals(TerminalPalette.DEFAULT.red, terminalGetEffectivePaletteRgb(handle, 1, 0))
            assertEquals(TerminalPalette.NORD.red, terminalGetEffectivePaletteRgb(handle, 1, 4))

            // Apply OSC 4, 10, 11, 12 overrides
            feedText(
                handle,
                "\u001B]4;1;rgb:12/34/56\u0007" +
                    "\u001B]10;rgb:aa/bb/cc\u0007" +
                    "\u001B]11;rgb:11/22/33\u0007" +
                    "\u001B]12;rgb:44/55/66\u0007",
            )
            assertEquals(0x123456, terminalGetDynamicPaletteRgb(handle, 1))
            assertEquals(0x123456, terminalGetEffectivePaletteRgb(handle, 1, 0))
            assertEquals(0x123456, terminalGetEffectivePaletteRgb(handle, 1, 4))
            assertEquals(0xAABBCC, terminalGetDynamicForegroundRgb(handle))
            assertEquals(0x112233, terminalGetDynamicBackgroundRgb(handle))
            assertEquals(0x445566, terminalGetDynamicCursorRgb(handle))

            // Reset via OSC 104, 110, 111, 112
            feedText(handle, "\u001B]104;1\u0007\u001B]110\u0007\u001B]111\u0007\u001B]112\u0007")
            assertEquals(-1, terminalGetDynamicPaletteRgb(handle, 1))
            assertEquals(TerminalPalette.DEFAULT.red, terminalGetEffectivePaletteRgb(handle, 1, 0))
            assertEquals(-1, terminalGetDynamicForegroundRgb(handle))
            assertEquals(-1, terminalGetDynamicBackgroundRgb(handle))
            assertEquals(-1, terminalGetDynamicCursorRgb(handle))
        } finally {
            terminalDestroy(handle)
        }
    }

    @Test
    fun testTerminalScrollbackWrappedFlagsFfi() = memScoped {
        val handle = terminalCreate(rows = 2, cols = 4, maxScrollback = 10, osc52PolicyOrdinal = 0)
        try {
            // "123456\r\n" creates wrapped line "1234" + unwrapped "56", then "ABCDEF" wraps on active screen
            // pushing "1234" (wrapped) and "56" (unwrapped) into scrollback.
            feedText(handle, "123456\r\nABCDEF")

            assertEquals(2, terminalGetScrollbackSize(handle))
            assertEquals(1, terminalIsScrollbackRowWrapped(handle, 0))
            assertEquals(0, terminalIsScrollbackRowWrapped(handle, 1))
            assertEquals(0, terminalIsScrollbackRowWrapped(handle, -1))
            assertEquals(0, terminalIsScrollbackRowWrapped(handle, 2))

            assertEquals(1, terminalIsRowWrapped(handle, 0))
            assertEquals(0, terminalIsRowWrapped(handle, 1))
            assertEquals(0, terminalIsRowWrapped(handle, -1))
            assertEquals(0, terminalIsRowWrapped(handle, 2))

            // Absolute lines: 0 ("1234", wrapped), 1 ("56", unwrapped), 2 ("ABCD", wrapped), 3 ("EF", unwrapped)
            assertEquals(1, terminalIsLineWrapped(handle, 0))
            assertEquals(0, terminalIsLineWrapped(handle, 1))
            assertEquals(1, terminalIsLineWrapped(handle, 2))
            assertEquals(0, terminalIsLineWrapped(handle, 3))
            assertEquals(0, terminalIsLineWrapped(handle, -1))
            assertEquals(0, terminalIsLineWrapped(handle, 4))

            // Viewport at scrollbackOffset = 2 starts at scrollback row 0 ("1234"), which has ATTR_ROW_WRAPPED
            val viewBuf = allocArray<IntVar>(8 * 4)
            assertEquals(8, terminalReadViewport(handle, viewBuf, 8, scrollbackOffset = 2, paletteOrdinal = 0))
            assertTrue((viewBuf[3] and TerminalEmulator.ATTR_ROW_WRAPPED) != 0)
            // Viewport row 1 ("56") is not wrapped
            assertEquals(0, viewBuf[4 * 4 + 3] and TerminalEmulator.ATTR_ROW_WRAPPED)
        } finally {
            terminalDestroy(handle)
        }
    }
}
