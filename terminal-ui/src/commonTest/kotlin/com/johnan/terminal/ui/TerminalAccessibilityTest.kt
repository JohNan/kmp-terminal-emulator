package com.johnan.terminal.ui

import com.johnan.terminal.core.TerminalCell
import com.johnan.terminal.core.TerminalScreenState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TerminalAccessibilityTest {
    private fun rowOf(text: String, cols: Int = text.length): Array<TerminalCell> =
        Array(cols) { i ->
            if (i < text.length) TerminalCell.create(text[i]) else TerminalCell.EMPTY
        }

    @Test
    fun `extractViewportLines trims trailing spaces and skips wide spacers`() {
        val wideRow = arrayOf(
            TerminalCell.createCodepoint(0x4E2D, width = 2),
            TerminalCell.createCodepoint(' '.code, width = 1, isWideSpacer = true),
            TerminalCell.create('A'),
            TerminalCell.EMPTY,
        )
        val rows = listOf(
            rowOf("hello   ", cols = 10),
            rowOf("   ", cols = 10),
            wideRow,
        )

        val lines = extractViewportLines(rows, 0..2)
        assertEquals(listOf("hello", "", "中A"), lines)
        assertEquals(emptyList(), extractViewportLines(rows, IntRange.EMPTY))
        assertEquals(listOf("中A"), extractViewportLines(rows, 2..10))
    }

    @Test
    fun `buildViewportAccessibilityText skips blank lines and enforces maxChars`() {
        val rows = listOf(
            rowOf("first line", cols = 15),
            rowOf("          ", cols = 15),
            rowOf("second line", cols = 15),
            rowOf("third line", cols = 15),
        )

        val full = buildViewportAccessibilityText(rows, 0..3)
        assertEquals("first line\nsecond line\nthird line", full)

        val capped = buildViewportAccessibilityText(rows, 0..3, maxChars = 18)
        assertEquals("first line\nsecond ", capped)
        assertTrue(capped.length <= 18)
        assertEquals("", buildViewportAccessibilityText(rows, 0..3, maxChars = 0))
    }

    @Test
    fun `buildCursorContextDescription formats 1-based cursor and caps snippet`() {
        val longLine = "x".repeat(150)
        val state = TerminalScreenState(
            rows = listOf(rowOf(longLine), rowOf("   ", cols = 10)),
            cols = 150,
            terminalRows = 24,
            cursorRow = 0,
            cursorCol = 4,
            cursorVisible = true,
            scrollback = emptyList(),
        )
        val desc = buildCursorContextDescription(state)
        assertEquals("Row 1 of 24, column 5 of 150: ${"x".repeat(120)}", desc)

        val blankRowState = state.copy(cursorRow = 1, cursorCol = 0)
        assertEquals("Row 2 of 24, column 1 of 150", buildCursorContextDescription(blankRowState))
    }

    @Test
    fun `extractNewOutputAnnouncement computes suffix-prefix overlap and caps length`() {
        assertNull(
            extractNewOutputAnnouncement(
                previousLines = listOf("prompt", "ls", ""),
                currentLines = listOf("prompt", "ls"),
            ),
        )

        val scrolled = extractNewOutputAnnouncement(
            previousLines = listOf("line1", "line2", "line3"),
            currentLines = listOf("line2", "line3", "line4", "", "line5"),
        )
        assertEquals("line4\nline5", scrolled)

        val disjoint = extractNewOutputAnnouncement(
            previousLines = listOf("old"),
            currentLines = listOf("new1", "new2"),
            maxChars = 7,
        )
        assertEquals("new1\nne", disjoint)
    }
}
