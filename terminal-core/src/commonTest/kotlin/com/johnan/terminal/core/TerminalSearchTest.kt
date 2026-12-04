package com.johnan.terminal.core

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TerminalSearchTest {
    @Test
    fun testSearch() {
        val buffer = ScreenBuffer(initialRows = 24, initialCols = 80)

        // Helper to write string
        fun writeString(text: String) {
            for (char in text) {
                if (char == '\n') {
                    buffer.lineFeed()
                    buffer.carriageReturn()
                } else {
                    buffer.writeChar(char)
                }
            }
        }

        // 1. Setup: Populate buffer
        // Line 0: "Error: Connection failed..."
        writeString("Error: Connection failed...")
        buffer.lineFeed()
        buffer.carriageReturn()

        // Line 1: "Retrying..."
        writeString("Retrying...")
        buffer.lineFeed()
        buffer.carriageReturn()

        // Line 2: "Error: Retry"
        writeString("Error: Retry")

        // 2. Action: Search "Error"
        val matches = buffer.search("Error")

        // 3. Assertion
        assertEquals(2, matches.size)

        // First match: "Error" at (0, 0)
        assertEquals(TerminalMatch(0, 0, 0, 5), matches[0])

        // Second match: "Error" at (2, 0)
        assertEquals(TerminalMatch(2, 0, 2, 5), matches[1])
    }

    @Test
    fun testSearchIgnoreCase() {
        val buffer = ScreenBuffer(initialRows = 24, initialCols = 80)

        fun writeString(text: String) {
            for (char in text) {
                if (char == '\n') {
                    buffer.lineFeed()
                    buffer.carriageReturn()
                } else {
                    buffer.writeChar(char)
                }
            }
        }

        writeString("error: test")

        val matches = buffer.search("ERROR", ignoreCase = true)
        assertEquals(1, matches.size)
        assertEquals(TerminalMatch(0, 0, 0, 5), matches[0])
    }

    @Test
    fun testSearchWithScrollback() {
        // Create small buffer to force scrollback
        val buffer = ScreenBuffer(initialRows = 2, initialCols = 20)

        fun writeString(text: String) {
            for (char in text) {
                if (char == '\n') {
                    buffer.lineFeed()
                    buffer.carriageReturn()
                } else {
                    buffer.writeChar(char)
                }
            }
        }

        // Line 0 (will move to scrollback)
        writeString("Found match 1")
        buffer.lineFeed()
        buffer.carriageReturn()

        // Line 1 (will move to row 0)
        writeString("Processing...")
        buffer.lineFeed()
        buffer.carriageReturn()

        // Line 2 (at row 1)
        writeString("Found match 2")

        // Now:
        // Scrollback[0]: "Found match 1"
        // Row 0: "Processing..."
        // Row 1: "Found match 2"

        val matches = buffer.search("Found")

        assertEquals(2, matches.size)

        // Match 1 in scrollback (index 0)
        assertEquals(TerminalMatch(0, 0, 0, 5), matches[0])

        // Match 2 in visible buffer (index 2 = 1 scrollback + 1 visible)
        // Wait, rows are:
        // 0: scrollback item 0
        // 1: buffer row 0
        // 2: buffer row 1

        assertEquals(TerminalMatch(2, 0, 2, 5), matches[1])
    }

    @Test
    fun testMultiMatchInSameLine() {
        val buffer = ScreenBuffer(initialRows = 5, initialCols = 80)

        fun writeString(text: String) {
            for (char in text) {
                buffer.writeChar(char)
            }
        }

        writeString("foo bar foo")

        val matches = buffer.search("foo")
        assertEquals(2, matches.size)
        assertEquals(TerminalMatch(0, 0, 0, 3), matches[0])
        assertEquals(TerminalMatch(0, 8, 0, 11), matches[1])
    }

    @Test
    fun testRegexSearchCaseSensitivityAndAnchors() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 6, initialCols = 40))
        emulator.processOutputSync("err-123 ok ERR-456\r\nalpha mid omega")

        val caseInsensitive = emulator.searchSync(
            "ERR-[0-9]+",
            SearchOptions(ignoreCase = true, useRegex = true),
        )
        assertEquals(
            listOf(
                TerminalMatch(0, 0, 0, 7),
                TerminalMatch(0, 11, 0, 18),
            ),
            caseInsensitive,
        )

        val caseSensitive = emulator.searchSync(
            "ERR-[0-9]+",
            SearchOptions(ignoreCase = false, useRegex = true),
        )
        assertEquals(listOf(TerminalMatch(0, 11, 0, 18)), caseSensitive)

        val startAnchored = emulator.searchSync("^alpha", SearchOptions(useRegex = true))
        assertEquals(listOf(TerminalMatch(1, 0, 1, 5)), startAnchored)

        val endAnchored = emulator.searchSync("omega$", SearchOptions(useRegex = true))
        assertEquals(listOf(TerminalMatch(1, 10, 1, 15)), endAnchored)
    }

    @Test
    fun testInvalidAndZeroLengthRegexSafety() {
        val buffer = ScreenBuffer(initialRows = 4, initialCols = 20)
        "aba".forEach { buffer.writeChar(it) }

        val invalid = buffer.search("[unclosed", SearchOptions(useRegex = true))
        assertTrue(invalid.isEmpty())

        val zeroLenStar = buffer.search("a*", SearchOptions(useRegex = true))
        assertEquals(
            listOf(
                TerminalMatch(0, 0, 0, 1),
                TerminalMatch(0, 2, 0, 3),
            ),
            zeroLenStar,
        )

        val zeroLenAnchor = buffer.search("^", SearchOptions(useRegex = true))
        assertTrue(zeroLenAnchor.isEmpty())
    }

    @Test
    fun testWholeWordLiteralAndRegex() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 4, initialCols = 50))
        emulator.processOutputSync("cat scatter cat_1 (cat)\r\nerr12 err12x my_err12 (err34)")

        val literalWholeWord = emulator.searchSync(
            "cat",
            SearchOptions(ignoreCase = true, useRegex = false, wholeWord = true),
        )
        assertEquals(
            listOf(
                TerminalMatch(0, 0, 0, 3),
                TerminalMatch(0, 19, 0, 22),
            ),
            literalWholeWord,
        )

        val regexWholeWord = emulator.searchSync(
            "err\\d+",
            SearchOptions(ignoreCase = false, useRegex = true, wholeWord = true),
        )
        assertEquals(
            listOf(
                TerminalMatch(1, 0, 1, 5),
                TerminalMatch(1, 23, 1, 28),
            ),
            regexWholeWord,
        )
    }

    @Test
    fun testSoftWrappedNormalAndWideCharMatches() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 8))
        emulator.processOutputSync("hello world")

        val normalWrap = emulator.searchSync("world", SearchOptions())
        assertEquals(listOf(TerminalMatch(0, 6, 1, 3)), normalWrap)

        val wideWrapEmulator = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 5))
        wideWrapEmulator.processOutputSync("abcd中ef")

        val wideWrap = wideWrapEmulator.searchSync("d中e", SearchOptions())
        assertEquals(listOf(TerminalMatch(0, 3, 1, 3)), wideWrap)
    }

    @Test
    fun testScrollbackToBufferSoftWrappedMatch() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 2, initialCols = 6, maxScrollback = 10))
        emulator.processOutputSync("aaaa\r\n1234567890\r\nend")

        val matches = emulator.searchSync("5678", SearchOptions())
        assertEquals(listOf(TerminalMatch(1, 4, 2, 2)), matches)
    }

    @Test
    fun testWideCjkNonBmpEmojiZwjAndCombiningMarks() = runTest {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 6, initialCols = 30))
        emulator.processOutputSync("ab中文cd\r\nx😀y\r\na\uD83D\uDC69\u200D\uD83D\uDCBBz\r\ncafe\u0301 test")

        assertEquals(listOf(TerminalMatch(0, 2, 0, 6)), emulator.search("中文", SearchOptions()))
        assertEquals(listOf(TerminalMatch(0, 6, 0, 8)), emulator.search("cd", SearchOptions()))
        assertEquals(listOf(TerminalMatch(1, 1, 1, 3)), emulator.search("😀", SearchOptions()))
        assertEquals(listOf(TerminalMatch(1, 0, 1, 4)), emulator.search("x😀y", SearchOptions()))
        assertEquals(
            listOf(TerminalMatch(2, 1, 2, 3)),
            emulator.search("\uD83D\uDC69\u200D\uD83D\uDCBB", SearchOptions()),
        )
        assertEquals(listOf(TerminalMatch(2, 3, 2, 4)), emulator.search("z", SearchOptions()))
        assertEquals(listOf(TerminalMatch(3, 0, 3, 4)), emulator.search("cafe\u0301", SearchOptions()))
        assertEquals(listOf(TerminalMatch(3, 5, 3, 9)), emulator.search("test", SearchOptions()))
    }

    @Test
    fun testValidateSearchRegex() {
        assertNull(validateSearchRegex(""))
        assertNull(validateSearchRegex("foo[0-9]+"))
        assertNotNull(validateSearchRegex("[unclosed"))
    }
}
