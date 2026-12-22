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
    fun `zero bottom margin selects the last row and homes the cursor`() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 6, initialCols = 20))
        val buffer = emulator.getScreenBuffer()

        emulator.processOutputSync("\u001B[3;4H\u001B[2;0r")

        assertEquals(1, buffer.scrollTop)
        assertEquals(5, buffer.scrollBottom)
        assertEquals(0, buffer.cursorRow)
        assertEquals(0, buffer.cursorCol)
    }

    @Test
    fun `omitted margins use the first and last rows`() {
        val topOmitted = TerminalEmulator(TerminalConfig(initialRows = 6, initialCols = 20))
        val topOmittedBuffer = topOmitted.getScreenBuffer()

        topOmitted.processOutputSync("\u001B[3;4H\u001B[;5r")

        assertEquals(0, topOmittedBuffer.scrollTop)
        assertEquals(4, topOmittedBuffer.scrollBottom)
        assertEquals(0, topOmittedBuffer.cursorRow)
        assertEquals(0, topOmittedBuffer.cursorCol)

        val bottomOmitted = TerminalEmulator(TerminalConfig(initialRows = 6, initialCols = 20))
        val bottomOmittedBuffer = bottomOmitted.getScreenBuffer()

        bottomOmitted.processOutputSync("\u001B[3;4H\u001B[2;r")

        assertEquals(1, bottomOmittedBuffer.scrollTop)
        assertEquals(5, bottomOmittedBuffer.scrollBottom)
        assertEquals(0, bottomOmittedBuffer.cursorRow)
        assertEquals(0, bottomOmittedBuffer.cursorCol)
    }

    @Test
    fun `apt progress line stays on the reserved bottom row`() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 6, initialCols = 40))
        val buffer = emulator.getScreenBuffer()

        emulator.processOutputSync("\n\u001B7\u001B[0;5r\u001B8\u001B[1A")
        emulator.processOutputSync("Setting up first (1.0) ...\r\n")
        emulator.processOutputSync("\u001B7\u001B[6;0fProgress: [ 50%] [#####.....]\u001B8")
        for (i in 2..7) {
            val terminator = if (i == 7) "" else "\r\n"
            emulator.processOutputSync("Setting up pkg$i (1.0) ...$terminator")
        }

        assertEquals("Setting up pkg3 (1.0) ...", rowText(buffer, 0))
        assertEquals("Setting up pkg4 (1.0) ...", rowText(buffer, 1))
        assertEquals("Setting up pkg5 (1.0) ...", rowText(buffer, 2))
        assertEquals("Setting up pkg6 (1.0) ...", rowText(buffer, 3))
        assertEquals("Setting up pkg7 (1.0) ...", rowText(buffer, 4))
        assertEquals("Progress: [ 50%] [#####.....]", rowText(buffer, 5))
        assertEquals(4, buffer.cursorRow)
    }

    private fun rowText(buffer: ScreenBuffer, row: Int): String =
        buildString {
            for (col in 0 until buffer.cols) append(buffer.getCell(row, col).char)
        }.trimEnd()
}
