package com.johnan.terminal.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OscPointerShapeTest {
    @Test
    fun `parses CSS3 X11 aliases and comma-separated fallback lists`() {
        assertEquals(TerminalPointerShape.HAND, TerminalPointerShape.parse("pointer"))
        assertEquals(TerminalPointerShape.HAND, TerminalPointerShape.parse("hand2"))
        assertEquals(TerminalPointerShape.TEXT, TerminalPointerShape.parse("xterm"))
        assertEquals(TerminalPointerShape.WAIT, TerminalPointerShape.parse("watch"))
        assertEquals(TerminalPointerShape.RESIZE_EW, TerminalPointerShape.parse("col-resize"))
        assertEquals(TerminalPointerShape.RESIZE_NS, TerminalPointerShape.parse("sb_v_double_arrow"))
        assertEquals(TerminalPointerShape.HAND, TerminalPointerShape.parse("unknown-cursor, pointer, default"))
        assertNull(TerminalPointerShape.parse("completely-unknown"))
    }

    @Test
    fun `OSC 22 sets resets pushes pops and queries pointer shape`() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            onTerminalResponse = { responses.add(it) },
        )

        assertNull(emulator.snapshotScreenState().pointerShape)

        emulator.processOutputSync("\u001B]22;pointer\u001B\\")
        assertEquals(TerminalPointerShape.HAND, emulator.snapshotScreenState().pointerShape)

        // Push crosshair onto stack
        emulator.processOutputSync("\u001B]22;>crosshair\u001B\\")
        assertEquals(TerminalPointerShape.CROSSHAIR, emulator.snapshotScreenState().pointerShape)

        // Query supported & unsupported shapes
        emulator.processOutputSync("\u001B]22;?ew-resize\u001B\\")
        emulator.processOutputSync("\u001B]22;?nonexistent\u001B\\")
        assertEquals(listOf("\u001B]22;1\u001B\\", "\u001B]22;0\u001B\\"), responses)

        // Pop restores previous HAND shape
        emulator.processOutputSync("\u001B]22;<\u001B\\")
        assertEquals(TerminalPointerShape.HAND, emulator.snapshotScreenState().pointerShape)

        // Copy preserves pointer shape and stack independently
        val clone = emulator.copy()
        assertEquals(TerminalPointerShape.HAND, clone.snapshotScreenState().pointerShape)

        // Reset via empty OSC 22; on original does not affect clone
        emulator.processOutputSync("\u001B]22;\u0007")
        assertNull(emulator.snapshotScreenState().pointerShape)
        assertEquals(TerminalPointerShape.HAND, clone.snapshotScreenState().pointerShape)
    }
}
