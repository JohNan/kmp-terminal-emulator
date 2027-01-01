package com.johnan.terminal.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AnsiParserByteStreamTest {
    @Test
    fun `valid 1 2 3 and 4 byte UTF-8 decodes directly without mangling`() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 4, initialCols = 40))
        val sample = "Aé漢😀Z"
        emulator.processOutputSync(sample.encodeToByteArray())

        val sb = emulator.getScreenBuffer()
        assertEquals('A'.code, sb.getCell(0, 0).codepoint)
        assertEquals('é'.code, sb.getCell(0, 1).codepoint)
        assertEquals('漢'.code, sb.getCell(0, 2).codepoint)
        assertTrue(sb.getCell(0, 3).isWideSpacer)
        assertEquals(0x1F600, sb.getCell(0, 4).codepoint)
        assertTrue(sb.getCell(0, 5).isWideSpacer)
        assertEquals('Z'.code, sb.getCell(0, 6).codepoint)
    }

    @Test
    fun `malformed UTF-8 matches Kotlin decodeToString replacement semantics`() {
        val cases = listOf(
            byteArrayOf('A'.code.toByte(), 0x80.toByte(), 'B'.code.toByte()), // lone continuation
            byteArrayOf(0xC0.toByte(), 0xAF.toByte(), 'X'.code.toByte()), // overlong 2-byte
            byteArrayOf(0xE0.toByte(), 0x80.toByte(), 0xAF.toByte(), 'Y'.code.toByte()), // overlong 3-byte
            byteArrayOf(0xED.toByte(), 0xA0.toByte(), 0x80.toByte(), 'S'.code.toByte()), // UTF-16 surrogate
            byteArrayOf(0xF4.toByte(), 0x90.toByte(), 0x80.toByte(), 0x80.toByte(), 'H'.code.toByte()), // > U+10FFFF
            byteArrayOf(
                0xC0.toByte(),
                0xAF.toByte(),
                0xC3.toByte(),
                0xA9.toByte(),
                'Z'.code.toByte(),
            ), // bad then valid
        )

        for (raw in cases) {
            val expectedText = raw.decodeToString()
            val emulator = TerminalEmulator(TerminalConfig(initialRows = 2, initialCols = 40))
            emulator.processOutputSync(raw)

            val sb = emulator.getScreenBuffer()
            for (i in expectedText.indices) {
                assertEquals(
                    expectedText[i].code,
                    sb.getCell(0, i).codepoint,
                    "Mismatch at index $i for ${raw.map { it.toInt() and 0xFF }}",
                )
            }
        }
    }

    @Test
    fun `dec special graphics charset maps line drawing bytes via LUT`() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 2, initialCols = 20))
        emulator.processOutputSync("\u001B(0lqqk\r\nx\u001B(Bhi\u001B(0a\u001B(B")

        val sb = emulator.getScreenBuffer()
        assertEquals('┌', sb.getCell(0, 0).char)
        assertEquals('─', sb.getCell(0, 1).char)
        assertEquals('─', sb.getCell(0, 2).char)
        assertEquals('┐', sb.getCell(0, 3).char)
        assertEquals('│', sb.getCell(1, 0).char)
        assertEquals('h', sb.getCell(1, 1).char)
        assertEquals('i', sb.getCell(1, 2).char)
        assertEquals('▒', sb.getCell(1, 3).char)
    }

    @Test
    fun `osc terminates on UTF-8 C1 ST 0xC2 0x9C and preserves supplementary title chars`() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 2, initialCols = 20))
        val prefix = "\u001B]0;Hi 🚀".encodeToByteArray()
        val st = byteArrayOf(0xC2.toByte(), 0x9C.toByte())
        val suffix = "after".encodeToByteArray()
        emulator.processOutputSync(prefix + st + suffix)

        assertEquals("Hi 🚀", emulator.windowTitle.value)
        val sb = emulator.getScreenBuffer()
        assertEquals("after", (0 until 5).joinToString("") { sb.getCell(0, it).char.toString() })
    }

    @Test
    fun `csi trailing semicolon 256 byte cap and colon subparams work identically`() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 20))
        // Trailing semicolon defaults second arg (col) to 1
        emulator.processOutputSync("\u001B[3;H!")
        assertEquals('!', emulator.getScreenBuffer().getCell(2, 0).char)

        // Colon subparams for underline style, fg truecolor, underline 256-color
        emulator.processOutputSync("\u001B[1;1H\u001B[4:3;38:2::12:34:56;58:5:196mC")
        val cell = emulator.getScreenBuffer().getCell(0, 0)
        assertEquals('C', cell.char)
        assertEquals(UnderlineStyle.CURLY, cell.underlineStyle)
        assertEquals(TerminalColor.Rgb(12, 34, 56), cell.foregroundColor)
        assertEquals(TerminalColor.Palette256(196), cell.underlineColor)

        // CSI exceeding 256 param bytes must not crash or overflow
        val hugeParams = "0;".repeat(200)
        emulator.processOutputSync("\u001B[${hugeParams}mOK")
        assertEquals('O', emulator.getScreenBuffer().getCell(0, 1).char)
        assertEquals('K', emulator.getScreenBuffer().getCell(0, 2).char)
    }

    @Test
    fun `byte-by-byte copy fork preserves incremental CSI and colon SGR state`() {
        val seq = "\u001B[1;38:2::200:100:50;4:3;58:2:10:20:30mHi\u001B[0;38;2;1;2;3;48;5;42m!"
        val bytes = seq.encodeToByteArray()
        val expected = TerminalEmulator(TerminalConfig(initialRows = 3, initialCols = 20)).also {
            it.processOutputSync(bytes)
        }
        val expectedRow = expected.getScreenBuffer().getRow(0).toList()

        for (split in 0..bytes.size) {
            val e1 = TerminalEmulator(TerminalConfig(initialRows = 3, initialCols = 20))
            e1.processOutputSync(bytes.copyOfRange(0, split))
            val e2 = e1.copy()
            e2.processOutputSync(bytes.copyOfRange(split, bytes.size))
            assertEquals(expectedRow, e2.getScreenBuffer().getRow(0).toList(), "split=$split")
            e1.processOutputSync(bytes.copyOfRange(split, bytes.size))
            assertEquals(expectedRow, e1.getScreenBuffer().getRow(0).toList(), "orig split=$split")
        }
    }

    @Test
    fun `wide character overwritten by ascii byte span clears paired spacer cleanly`() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 2, initialCols = 10))
        emulator.processOutputSync("漢漢漢")
        val sb = emulator.getScreenBuffer()
        assertTrue(sb.getCell(0, 1).isWideSpacer)
        assertTrue(sb.getCell(0, 3).isWideSpacer)

        // Overwrite starting on a wide spacer (col 1) through col 2
        emulator.processOutputSync("\u001B[1;2Hab")
        assertEquals(' ', sb.getCell(0, 0).char)
        assertFalse(sb.getCell(0, 0).isWideSpacer)
        assertEquals('a', sb.getCell(0, 1).char)
        assertEquals('b', sb.getCell(0, 2).char)
        assertEquals(' ', sb.getCell(0, 3).char)
        assertFalse(sb.getCell(0, 3).isWideSpacer)
    }
}
