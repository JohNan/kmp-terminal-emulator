package com.johnan.terminal.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TgkModesTest {
    @Test
    fun `decset decrst decrqm for mode 1016 and mutual exclusivity with 1006`() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20, mouseTrackingEnabled = true),
            onTerminalResponse = { responses.add(it) },
        )

        emulator.processOutputSync("\u001B[?1016\$p")
        assertEquals("\u001B[?1016;2\$y", responses.removeLast())

        emulator.processOutputSync("\u001B[?1006h")
        assertTrue(emulator.sgrMouseModeEnabled)
        assertFalse(emulator.sgrPixelsMouseModeEnabled)

        emulator.processOutputSync("\u001B[?1016h")
        assertFalse(emulator.sgrMouseModeEnabled)
        assertTrue(emulator.sgrPixelsMouseModeEnabled)
        assertTrue(emulator.screenState.value.sgrPixelsMouseModeEnabled)

        emulator.processOutputSync("\u001B[?1016\$p")
        assertEquals("\u001B[?1016;1\$y", responses.removeLast())

        emulator.processOutputSync("\u001B[?1006h")
        assertTrue(emulator.sgrMouseModeEnabled)
        assertFalse(emulator.sgrPixelsMouseModeEnabled)

        emulator.processOutputSync("\u001B[?1016h\u001B[?1016l")
        assertFalse(emulator.sgrPixelsMouseModeEnabled)
        assertFalse(emulator.screenState.value.sgrPixelsMouseModeEnabled)
    }

    @Test
    fun `decset decrst decrqm for mode 2048 and resize notifications`() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20),
            onTerminalResponse = { responses.add(it) },
        )
        emulator.setCellDimensionsPx(9, 18)

        emulator.processOutputSync("\u001B[?2048\$p")
        assertEquals("\u001B[?2048;2\$y", responses.removeLast())

        emulator.processOutputSync("\u001B[?2048h")
        assertTrue(emulator.inBandResizeEnabled)
        assertTrue(emulator.screenState.value.inBandResizeEnabled)
        assertEquals("\u001B[48;10;20;180;180t", responses.removeLast())

        // Repeat DECSET 2048 sends immediate report again
        emulator.processOutputSync("\u001B[?2048h")
        assertEquals("\u001B[48;10;20;180;180t", responses.removeLast())

        emulator.processOutputSync("\u001B[?2048\$p")
        assertEquals("\u001B[?2048;1\$y", responses.removeLast())

        // resizeSync triggers report
        assertTrue(emulator.resizeSync(12, 30))
        assertEquals("\u001B[48;12;30;216;270t", responses.removeLast())

        // setCellDimensionsPx triggers report only when changed
        emulator.setCellDimensionsPx(9, 18)
        assertTrue(responses.isEmpty())
        emulator.setCellDimensionsPx(10, 20)
        assertEquals("\u001B[48;12;30;240;300t", responses.removeLast())

        emulator.processOutputSync("\u001B[?2048l")
        assertFalse(emulator.inBandResizeEnabled)
        assertTrue(emulator.resizeSync(15, 25))
        assertTrue(responses.isEmpty())
    }

    @Test
    fun `decset decrst decrqm for mode 2033 dsr 998 and visibility dedup`() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20),
            onTerminalResponse = { responses.add(it) },
        )

        emulator.processOutputSync("\u001B[?2033\$p")
        assertEquals("\u001B[?2033;2\$y", responses.removeLast())

        // DSR 998 works even when reporting mode is off
        emulator.processOutputSync("\u001B[?998n")
        assertEquals("\u001B[?999;1n", responses.removeLast())

        // DECSET 2033 emits immediate report
        emulator.processOutputSync("\u001B[?2033h")
        assertTrue(emulator.visibilityReportingEnabled)
        assertTrue(emulator.screenState.value.visibilityReportingEnabled)
        assertEquals("\u001B[?999;1n", responses.removeLast())

        emulator.processOutputSync("\u001B[?2033\$p")
        assertEquals("\u001B[?2033;1\$y", responses.removeLast())

        // Deduplication when unchanged
        assertNull(emulator.reportVisibilityChanged(true))
        assertTrue(responses.isEmpty())

        // Transition to hidden emits report
        assertEquals("\u001B[?999;2n", emulator.reportVisibilityChanged(false))
        assertEquals("\u001B[?999;2n", responses.removeLast())
        assertFalse(emulator.isVisible)

        emulator.processOutputSync("\u001B[?998n")
        assertEquals("\u001B[?999;2n", responses.removeLast())

        // DECRST stops notifications
        emulator.processOutputSync("\u001B[?2033l")
        assertFalse(emulator.visibilityReportingEnabled)
        assertNull(emulator.reportVisibilityChanged(true))
        assertTrue(emulator.isVisible)
        assertTrue(responses.isEmpty())
    }

    @Test
    fun `decstr ris resetSync and copy parity for tgk modes`() {
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 8, initialCols = 16, mouseTrackingEnabled = true),
        )
        emulator.processOutputSync("\u001B[?1016h\u001B[?2033h\u001B[?2048h")
        emulator.reportVisibilityChanged(false)

        val clone = emulator.copy()
        assertTrue(clone.sgrPixelsMouseModeEnabled)
        assertTrue(clone.visibilityReportingEnabled)
        assertTrue(clone.inBandResizeEnabled)
        assertFalse(clone.isVisible)

        // DECSTR clears modes
        emulator.processOutputSync("\u001B[!p")
        assertFalse(emulator.sgrPixelsMouseModeEnabled)
        assertFalse(emulator.visibilityReportingEnabled)
        assertFalse(emulator.inBandResizeEnabled)

        // RIS clears modes
        emulator.processOutputSync("\u001B[?1016h\u001B[?2033h\u001B[?2048h\u001Bc")
        assertFalse(emulator.sgrPixelsMouseModeEnabled)
        assertFalse(emulator.visibilityReportingEnabled)
        assertFalse(emulator.inBandResizeEnabled)

        // resetSync clears modes on clone
        clone.resetSync()
        assertFalse(clone.sgrPixelsMouseModeEnabled)
        assertFalse(clone.visibilityReportingEnabled)
        assertFalse(clone.inBandResizeEnabled)
    }

    @Test
    fun `pointer mouse event encodes sgr pixels and hover motion`() {
        val press = PointerMouseEvent(
            type = MouseEvent.Press,
            button = MouseButton.LEFT,
            row = 2,
            col = 3,
            pixelX = 100,
            pixelY = 200,
        )
        assertEquals("\u001B[<0;101;201M", press.encode(sgrMode = false, sgrPixelsMode = true))

        val release = press.copy(type = MouseEvent.Release, shiftPressed = true)
        assertEquals("\u001B[<4;101;201m", release.encode(sgrMode = false, sgrPixelsMode = true))

        val hover = PointerMouseEvent(
            type = MouseEvent.Drag,
            button = MouseButton.NONE,
            row = 0,
            col = 0,
            pixelX = 49,
            pixelY = 74,
        )
        assertEquals("\u001B[<35;50;75M", hover.encode(sgrMode = false, sgrPixelsMode = true))
        assertEquals("\u001B[<35;1;1M", hover.encode(sgrMode = true, sgrPixelsMode = false))

        // Fallback to col/row when pixelX/pixelY are null
        val fallback = PointerMouseEvent(type = MouseEvent.Press, row = 4, col = 5)
        assertEquals("\u001B[<0;6;5M", fallback.encode(sgrMode = false, sgrPixelsMode = true))
    }
}
