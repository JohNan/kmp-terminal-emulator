package com.johnan.terminal.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ScrollbackRecyclingIsolationTest {
    @Test
    fun `scrollback snapshots and copy clones stay immutable across heavy eviction and recycling`() {
        val maxSb = 20
        val emulator = TerminalEmulator(
            TerminalConfig(initialRows = 4, initialCols = 32, maxScrollback = maxSb),
        )
        val sb = emulator.getScreenBuffer()

        fun writeLines(range: IntRange, tag: String) {
            val builder = StringBuilder()
            for (i in range) {
                val r = (i * 17) and 0xFF
                val g = (i * 41) and 0xFF
                val b = (i * 73) and 0xFF
                builder.append("\u001B[38;2;").append(r).append(';').append(g).append(';').append(b).append('m')
                builder.append(tag).append('-').append(i.toString().padStart(3, '0'))
                builder.append("\u001B[0m\r\n")
            }
            emulator.processOutputSync(builder.toString())
        }

        // Fill > 1x scrollback and capture snapshot A
        writeLines(0 until 30, "A")
        val snapA = sb.getScrollback()
        val snapAText = snapA.map { row -> row.take(5).joinToString("") { it.char.toString() } }
        val snapAColors = snapA.map { row -> row[0].foregroundColor }

        // Clone emulator before heavy eviction
        val clone = emulator.copy()
        val cloneScrollbackText = clone.getScreenBuffer().getScrollback()
            .map { row -> row.take(5).joinToString("") { it.char.toString() } }

        // Push > 3 * maxScrollback more lines to trigger extensive eviction and recycling
        writeLines(30 until 120, "B")
        val snapB = sb.getScrollback()
        val snapBText = snapB.map { row -> row.take(5).joinToString("") { it.char.toString() } }

        // Push another > 3 * maxScrollback lines
        writeLines(120 until 210, "C")

        // Previously captured snapshots and clone scrollback must remain 100% untouched
        assertEquals(snapAText, snapA.map { row -> row.take(5).joinToString("") { it.char.toString() } })
        assertEquals(snapAColors, snapA.map { row -> row[0].foregroundColor })
        assertEquals(
            cloneScrollbackText,
            clone.getScreenBuffer().getScrollback().map { row -> row.take(5).joinToString("") { it.char.toString() } },
        )
        assertEquals(snapBText, snapB.map { row -> row.take(5).joinToString("") { it.char.toString() } })
        assertEquals(maxSb, sb.scrollbackSize)
    }

    @Test
    fun `unexposed evicted scrollback rows are recycled safely without growing beyond bounds`() {
        val maxSb = 10
        val buffer = ScreenBuffer(initialRows = 3, initialCols = 20, maxScrollback = maxSb)
        // Never call getScrollback() or copy() — every evicted row is eligible for recycling
        for (i in 0 until 200) {
            buffer.writeText("Row-$i")
            buffer.carriageReturn()
            buffer.lineFeed()
        }
        assertEquals(maxSb, buffer.scrollbackSize)
        val snap = buffer.getScrollback()
        assertEquals(maxSb, snap.size)
        // First scrollback row should be around 188..190 depending on cursor bottom line
        val lastSbText = snap[maxSb - 1].take(7).joinToString("") { it.char.toString() }
        assertTrue(lastSbText.startsWith("Row-19"), "Unexpected last scrollback row: $lastSbText")
    }

    @Test
    fun `copyOf shares TerminalColor Rgb instances across contiguous TrueColor runs`() {
        val row = TerminalRow(12)
        val fgRaw = (0x12 shl 16) or (0x34 shl 8) or 0x56
        val bgRaw = (0xAA shl 16) or (0xBB shl 8) or 0xCC
        val ucRaw = (0xFE shl 16) or (0xDC shl 8) or 0xBA
        for (c in 0 until 6) {
            row.setPrimitiveCell(
                index = c,
                codepoint = 'A'.code + c,
                fgRawColor = fgRaw,
                bgRawColor = bgRaw,
                packedAttrs = TerminalRow.ATTR_UNDERLINE,
                underlineColorRaw = ucRaw,
            )
        }
        val otherFgRaw = (0x99 shl 16) or (0x88 shl 8) or 0x77
        for (c in 6 until 12) {
            row.setPrimitiveCell(
                index = c,
                codepoint = 'a'.code + (c - 6),
                fgRawColor = otherFgRaw,
                bgRawColor = bgRaw,
                packedAttrs = 0,
            )
        }

        val cells = row.copyOf()
        for (c in 1 until 6) {
            assertSame(cells[0].foregroundColor, cells[c].foregroundColor, "fg run 1 col $c")
            assertSame(cells[0].backgroundColor, cells[c].backgroundColor, "bg col $c")
            assertSame(cells[0].underlineColor, cells[c].underlineColor, "uc col $c")
        }
        for (c in 7 until 12) {
            assertSame(cells[6].foregroundColor, cells[c].foregroundColor, "fg run 2 col $c")
            assertSame(cells[0].backgroundColor, cells[c].backgroundColor, "bg run 2 col $c")
        }
        assertEquals(TerminalColor.Rgb(0x12, 0x34, 0x56), cells[0].foregroundColor)
        assertEquals(TerminalColor.Rgb(0x99, 0x88, 0x77), cells[6].foregroundColor)
    }
}
