package com.johnan.terminal.core

import kotlin.test.Test
import kotlin.test.assertEquals

class DecstbmTest {
    @Test
    fun `zero top margin selects the first row and homes the cursor`() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 6, initialCols = 20))
        val buffer = emulator.getScreenBuffer()

        emulator.processOutputSync("\u001B[3;4H\u001B[0;5r")

        assertEquals(0, buffer.scrollTop)
        assertEquals(4, buffer.scrollBottom)
        assertEquals(0, buffer.cursorRow)
        assertEquals(0, buffer.cursorCol)
    }

    @Test
    fun `zero bottom margin selects the last row`() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 6, initialCols = 20))
        val buffer = emulator.getScreenBuffer()

        emulator.processOutputSync("\u001B[2;0r")

        assertEquals(1, buffer.scrollTop)
        assertEquals(5, buffer.scrollBottom)
    }

    @Test
    fun `apt progress line stays on the reserved bottom row`() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 6, initialCols = 40))
        val buffer = emulator.getScreenBuffer()

        emulator.processOutputSync("\n\u001B7\u001B[0;5r\u001B8\u001B[1A")
        emulator.processOutputSync("Setting up first (1.0) ...\r\n")
        emulator.processOutputSync("\u001B7\u001B[6;0fProgress: [ 50%] [#####.....]\u001B8")
        emulator.processOutputSync("Setting up second (1.0) ...\r\n")

        assertEquals("Setting up first (1.0) ...", rowText(buffer, 0))
        assertEquals("Setting up second (1.0) ...", rowText(buffer, 1))
        assertEquals("Progress: [ 50%] [#####.....]", rowText(buffer, 5))
        assertEquals(2, buffer.cursorRow)
    }

    private fun rowText(buffer: ScreenBuffer, row: Int): String =
        buildString {
            for (col in 0 until buffer.cols) append(buffer.getCell(row, col).char)
        }.trimEnd()
}
