package com.johnan.terminal.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GraphemeClusterTest {
    private fun rowText(buffer: ScreenBuffer, row: Int, endCol: Int = buffer.cols): String {
        val sb = StringBuilder()
        val termRow = buffer.getTerminalRow(row)
        for (c in 0 until endCol.coerceAtMost(buffer.cols)) {
            termRow.appendGlyphTo(c, sb)
        }
        return sb.toString()
    }

    @Test
    fun `combining accents attach to base cell without advancing cursor`() {
        val emu = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 20))
        emu.processOutputSync("e\u0301x")

        val buf = emu.getScreenBuffer()
        assertEquals(0, buf.cursorRow)
        assertEquals(2, buf.cursorCol)

        val cell0 = buf.getCell(0, 0)
        assertEquals('e'.code, cell0.codepoint)
        assertEquals("\u0301", cell0.extraCluster)
        assertEquals("e\u0301", cell0.glyphString())
        assertEquals(1, cell0.width)

        val cell1 = buf.getCell(0, 1)
        assertEquals('x'.code, cell1.codepoint)
        assertNull(cell1.extraCluster)
        assertEquals("x", cell1.glyphString())
    }

    @Test
    fun `stacked combining marks attach in order and respect max cluster cap`() {
        val emu = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 20))
        emu.processOutputSync("a\u0300\u0323\u0302")

        val buf = emu.getScreenBuffer()
        val stacked = buf.getCell(0, 0)
        assertEquals("a\u0300\u0323\u0302", stacked.glyphString())
        assertEquals(1, buf.cursorCol)

        // Zalgo cap + surrogate pair boundary safety
        val emu2 = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 20))
        val bmpMarks = "\u0301".repeat(UnicodeWidth.MAX_EXTRA_CLUSTER_CHARS - 1)
        val tagChar = "\uDB40\uDC67" // U+E0067 (2 UTF-16 chars)
        emu2.processOutputSync("Z$bmpMarks$tagChar")

        val capped = emu2.getScreenBuffer().getCell(0, 0)
        val extra = capped.extraCluster
        assertNotNull(extra)
        assertTrue(extra.length <= UnicodeWidth.MAX_EXTRA_CLUSTER_CHARS)
        // Must not leave an unpaired high surrogate at the end
        assertFalse(extra.last().isHighSurrogate())
        assertEquals(UnicodeWidth.MAX_EXTRA_CLUSTER_CHARS - 1, extra.length)
    }

    @Test
    fun `kitty placeholder diacritics pack into placeholder info while normal cells use extraCluster`() {
        val emu = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 20))
        val placeholder = "\uDBFB\uDEEE" // U+10EEEE
        emu.processOutputSync("$placeholder\u0305e\u0305")

        val buf = emu.getScreenBuffer()
        val pCell = buf.getCell(0, 0)
        assertEquals(KITTY_PLACEHOLDER_CODEPOINT, pCell.codepoint)
        assertTrue(pCell.kittyPlaceholderInfo != 0)
        assertNull(pCell.extraCluster)

        val eCell = buf.getCell(0, 1)
        assertEquals('e'.code, eCell.codepoint)
        assertEquals(0, eCell.kittyPlaceholderInfo)
        assertEquals("\u0305", eCell.extraCluster)
        assertEquals("e\u0305", eCell.glyphString())
    }

    @Test
    fun `lone leading combining mark is ignored without modifying grid or cursor`() {
        val emu = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 20))
        emu.processOutputSync("\u0301A")

        val buf = emu.getScreenBuffer()
        assertEquals('A'.code, buf.getCell(0, 0).codepoint)
        assertNull(buf.getCell(0, 0).extraCluster)
        assertEquals(1, buf.cursorCol)

        // Also after explicit cursor movement
        emu.processOutputSync("\u001B[2;3H\u0301B")
        assertEquals('B'.code, buf.getCell(1, 2).codepoint)
        assertNull(buf.getCell(1, 2).extraCluster)
        assertEquals(1, buf.cursorRow)
        assertEquals(3, buf.cursorCol)
    }

    @Test
    fun `zwj emoji sequences join into single width-2 cluster`() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
        val technologist = "\uD83D\uDC69\u200D\uD83D\uDCBB"
        val healthWorker = "\uD83D\uDC69\u200D\u2695\uFE0F"
        val heartOnFire = "\u2764\uFE0F\u200D\uD83D\uDD25"
        val rainbowFlag = "\uD83C\uDFF3\uFE0F\u200D\uD83C\uDF08"
        val holdingHands = "\uD83E\uDDD1\uD83C\uDFFD\u200D\uD83E\uDD1D\u200D\uD83E\uDDD1\uD83C\uDFFB"

        val sequences = listOf(family, technologist, healthWorker, heartOnFire, rainbowFlag, holdingHands)
        for (seq in sequences) {
            val emu = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 20))
            emu.processOutputSync("${seq}X")
            val buf = emu.getScreenBuffer()
            val lead = buf.getCell(0, 0)
            val spacer = buf.getCell(0, 1)
            val after = buf.getCell(0, 2)

            assertEquals(2, lead.width, "Expected width 2 for $seq")
            assertEquals(seq, lead.glyphString(), "Expected joined glyphString for $seq")
            assertTrue(spacer.isWideSpacer, "Expected spacer at col 1 for $seq")
            assertEquals('X'.code, after.codepoint, "Expected X at col 2 after $seq")
            assertEquals(3, buf.cursorCol)
        }
    }

    @Test
    fun `zwj followed by non-pictographic character breaks cluster`() {
        val emu = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 20))
        val man = "\uD83D\uDC68"
        emu.processOutputSync("$man\u200DA")

        val buf = emu.getScreenBuffer()
        assertEquals("$man\u200D", buf.getCell(0, 0).glyphString())
        assertEquals(2, buf.getCell(0, 0).width)
        assertTrue(buf.getCell(0, 1).isWideSpacer)
        assertEquals('A'.code, buf.getCell(0, 2).codepoint)
        assertEquals(3, buf.cursorCol)
    }

    @Test
    fun `skin tone modifiers attach to modifier bases and promote width-1 base`() {
        val thumbsUpTone = "\uD83D\uDC4D\uD83C\uDFFD"
        val victoryTone = "\u270C\uD83C\uDFFD"
        val victoryVs16Tone = "\u270C\uFE0F\uD83C\uDFFD"

        val emu = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 20))
        emu.processOutputSync("$thumbsUpTone$victoryTone${victoryVs16Tone}A\uD83C\uDFFD")

        val buf = emu.getScreenBuffer()
        assertEquals(thumbsUpTone, buf.getCell(0, 0).glyphString())
        assertEquals(2, buf.getCell(0, 0).width)
        assertTrue(buf.getCell(0, 1).isWideSpacer)

        assertEquals(victoryTone, buf.getCell(0, 2).glyphString())
        assertEquals(2, buf.getCell(0, 2).width)
        assertTrue(buf.getCell(0, 3).isWideSpacer)

        assertEquals(victoryVs16Tone, buf.getCell(0, 4).glyphString())
        assertEquals(2, buf.getCell(0, 4).width)
        assertTrue(buf.getCell(0, 5).isWideSpacer)

        // 'A' is not an Emoji_Modifier_Base, so skin tone stays separate at col 7..8
        assertEquals('A'.code, buf.getCell(0, 6).codepoint)
        assertEquals(1, buf.getCell(0, 6).width)
        assertEquals("\uD83C\uDFFD", buf.getCell(0, 7).glyphString())
        assertEquals(2, buf.getCell(0, 7).width)
        assertTrue(buf.getCell(0, 8).isWideSpacer)
        assertEquals(9, buf.cursorCol)
    }

    @Test
    fun `vs16 promotes width and vs15 demotes width`() {
        val emu = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 20))
        emu.processOutputSync("\u2764\uFE0F1\uFE0F\u20E3\u26A1\uFE0EX")

        val buf = emu.getScreenBuffer()
        // Heart + VS16 -> width 2
        assertEquals("\u2764\uFE0F", buf.getCell(0, 0).glyphString())
        assertEquals(2, buf.getCell(0, 0).width)
        assertTrue(buf.getCell(0, 1).isWideSpacer)

        // Keycap 1 + VS16 + 20E3 -> width 2
        assertEquals("1\uFE0F\u20E3", buf.getCell(0, 2).glyphString())
        assertEquals(2, buf.getCell(0, 2).width)
        assertTrue(buf.getCell(0, 3).isWideSpacer)

        // Lightning (wide=2) + VS15 -> demoted to width 1, spacer cleared, X at col 5
        assertEquals("\u26A1\uFE0E", buf.getCell(0, 4).glyphString())
        assertEquals(1, buf.getCell(0, 4).width)
        assertEquals('X'.code, buf.getCell(0, 5).codepoint)
        assertFalse(buf.getCell(0, 5).isWideSpacer)
        assertEquals(6, buf.cursorCol)
    }

    @Test
    fun `vs16 promotion at right margin wraps cleanly with decawm on and stays narrow with decawm off`() {
        val emu = TerminalEmulator(TerminalConfig(initialRows = 3, initialCols = 4))
        emu.processOutputSync("ABC\u2764\uFE0FZ")

        val buf = emu.getScreenBuffer()
        assertTrue(buf.isRowWrapped(0))
        assertTrue(buf.getTerminalRow(0).wrappedForWideChar)
        assertTrue(buf.getTerminalRow(0).isCellDefault(3))
        assertEquals("ABC", rowText(buf, 0, 3))
        assertEquals("\u2764\uFE0F", buf.getCell(1, 0).glyphString())
        assertEquals(2, buf.getCell(1, 0).width)
        assertTrue(buf.getCell(1, 1).isWideSpacer)
        assertEquals('Z'.code, buf.getCell(1, 2).codepoint)

        // Also when promotion happens on bottom row and causes scrollUp
        val emuScroll = TerminalEmulator(TerminalConfig(initialRows = 2, initialCols = 4))
        emuScroll.processOutputSync("1234ABC\u2764\uFE0F\u200D\uD83D\uDD25")
        val scrollBuf = emuScroll.getScreenBuffer()
        assertEquals(1, scrollBuf.scrollbackSize)
        assertEquals("ABC", rowText(scrollBuf, 0, 3))
        assertTrue(scrollBuf.getTerminalRow(0).wrappedForWideChar)
        assertEquals("\u2764\uFE0F\u200D\uD83D\uDD25", scrollBuf.getCell(1, 0).glyphString())
        assertEquals(2, scrollBuf.getCell(1, 0).width)

        // DECAWM off: stays narrow at last column without wrapping
        val emuNoWrap = TerminalEmulator(TerminalConfig(initialRows = 3, initialCols = 4))
        emuNoWrap.processOutputSync("\u001B[?7lABC\u2764\uFE0F")
        val noWrapBuf = emuNoWrap.getScreenBuffer()
        assertFalse(noWrapBuf.isRowWrapped(0))
        assertEquals("\u2764\uFE0F", noWrapBuf.getCell(0, 3).glyphString())
        assertEquals(1, noWrapBuf.getCell(0, 3).width)
        assertEquals(0, noWrapBuf.cursorRow)
        assertEquals(3, noWrapBuf.cursorCol)
    }

    @Test
    fun `regional indicator pairs and tag flags form single clusters`() {
        val se = "\uD83C\uDDF8\uD83C\uDDEA"
        val us = "\uD83C\uDDFA\uD83C\uDDF8"
        val england = "\uD83C\uDFF4\uDB40\uDC67\uDB40\uDC62\uDB40\uDC65\uDB40\uDC6E\uDB40\uDC67\uDB40\uDC7F"

        val emu = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 20))
        emu.processOutputSync("$se$us\uD83C\uDDF8A$england")

        val buf = emu.getScreenBuffer()
        assertEquals(se, buf.getCell(0, 0).glyphString())
        assertEquals(2, buf.getCell(0, 0).width)
        assertTrue(buf.getCell(0, 1).isWideSpacer)

        assertEquals(us, buf.getCell(0, 2).glyphString())
        assertEquals(2, buf.getCell(0, 2).width)
        assertTrue(buf.getCell(0, 3).isWideSpacer)

        // Odd RI followed by 'A' breaks
        assertEquals("\uD83C\uDDF8", buf.getCell(0, 4).glyphString())
        assertEquals(2, buf.getCell(0, 4).width)
        assertEquals('A'.code, buf.getCell(0, 6).codepoint)

        // England tag sequence
        assertEquals(england, buf.getCell(0, 7).glyphString())
        assertEquals(2, buf.getCell(0, 7).width)
        assertTrue(buf.getCell(0, 8).isWideSpacer)
        assertEquals(9, buf.cursorCol)
    }

    @Test
    fun `dec mode 2027 toggles grapheme clustering and decrqm reports state`() {
        val responses = mutableListOf<String>()
        val emu = TerminalEmulator(
            config = TerminalConfig(initialRows = 5, initialCols = 30),
            onTerminalResponse = { responses.add(it) },
        )

        assertTrue(emu.graphemeClusteringEnabled)
        assertTrue(emu.screenState.value.graphemeClusteringEnabled)
        emu.processOutputSync("\u001B[?2027\$p")
        assertEquals("\u001B[?2027;1\$y", responses.removeAt(0))

        // Disable mode 2027
        emu.processOutputSync("\u001B[?2027l")
        assertFalse(emu.graphemeClusteringEnabled)
        assertFalse(emu.screenState.value.graphemeClusteringEnabled)
        emu.processOutputSync("\u001B[?2027\$p")
        assertEquals("\u001B[?2027;2\$y", responses.removeAt(0))

        // ZWJ, skin tone, RI pairs split; combining mark still attaches; VS16/VS15 don't resize
        emu.processOutputSync("\uD83D\uDC68\u200D\uD83D\uDC69") // 👨\u200D + 👩 (width 4)
        emu.processOutputSync("\uD83D\uDC4D\uD83C\uDFFD") // 👍 + 🏽 (width 4)
        emu.processOutputSync("\uD83C\uDDF8\uD83C\uDDEA") // 🇸 + 🇪 (width 4)
        emu.processOutputSync("\u2764\uFE0F") // ❤\uFE0F stays width 1
        emu.processOutputSync("\u26A1\uFE0E") // ⚡\uFE0E stays width 2
        emu.processOutputSync("e\u0301") // é still attaches

        val buf = emu.getScreenBuffer()
        assertEquals(16, buf.cursorCol)
        assertEquals("\uD83D\uDC68\u200D", buf.getCell(0, 0).glyphString())
        assertEquals("\uD83D\uDC69", buf.getCell(0, 2).glyphString())
        assertEquals("\uD83D\uDC4D", buf.getCell(0, 4).glyphString())
        assertEquals("\uD83C\uDFFD", buf.getCell(0, 6).glyphString())
        assertEquals("\uD83C\uDDF8", buf.getCell(0, 8).glyphString())
        assertEquals("\uD83C\uDDEA", buf.getCell(0, 10).glyphString())
        assertEquals(1, buf.getCell(0, 12).width)
        assertEquals(2, buf.getCell(0, 13).width)
        assertEquals("e\u0301", buf.getCell(0, 15).glyphString())

        // Re-enable mode 2027
        emu.processOutputSync("\u001B[?2027h")
        assertTrue(emu.graphemeClusteringEnabled)

        // Disable then reset via DECSTR, RIS, and resetSync
        emu.processOutputSync("\u001B[?2027l\u001B[!p")
        assertTrue(emu.graphemeClusteringEnabled)
        emu.processOutputSync("\u001B[?2027l\u001Bc")
        assertTrue(emu.graphemeClusteringEnabled)
        emu.processOutputSync("\u001B[?2027l")
        emu.resetSync()
        assertTrue(emu.graphemeClusteringEnabled)

        // Custom config with graphemeClusteringDefault = false
        val disabledByDefault = TerminalEmulator(
            TerminalConfig(initialRows = 5, initialCols = 20, graphemeClusteringDefault = false),
        )
        assertFalse(disabledByDefault.graphemeClusteringEnabled)
        disabledByDefault.processOutputSync("\u001B[?2027h")
        assertTrue(disabledByDefault.graphemeClusteringEnabled)
        disabledByDefault.processOutputSync("\u001Bc")
        assertFalse(disabledByDefault.graphemeClusteringEnabled)
    }

    @Test
    fun `copy and chunked utf8 across ascii fast path preserve grapheme state`() {
        val emu = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 20))
        // ASCII fast path followed by combining accent in next chunk
        emu.processOutputSync("e")
        emu.processOutputSync("\u0301")
        // ASCII fast path '1' followed by VS16 + keycap
        emu.processOutputSync("1")
        emu.processOutputSync("\uFE0F\u20E3")

        // Mid-ZWJ copy test
        val manZwjBytes = "\uD83D\uDC68\u200D".encodeToByteArray()
        emu.processOutputSync(manZwjBytes.copyOfRange(0, 3)) // split UTF-8 byte sequence
        emu.processOutputSync(manZwjBytes.copyOfRange(3, manZwjBytes.size))

        val copyEmu = emu.copy()
        val womanBytes = "\uD83D\uDC69".encodeToByteArray()
        emu.processOutputSync(womanBytes)
        copyEmu.processOutputSync(womanBytes)

        for (e in listOf(emu, copyEmu)) {
            val buf = e.getScreenBuffer()
            assertEquals("e\u0301", buf.getCell(0, 0).glyphString())
            assertEquals("1\uFE0F\u20E3", buf.getCell(0, 1).glyphString())
            assertEquals(2, buf.getCell(0, 1).width)
            assertEquals("\uD83D\uDC68\u200D\uD83D\uDC69", buf.getCell(0, 3).glyphString())
            assertEquals(2, buf.getCell(0, 3).width)
            assertEquals(5, buf.cursorCol)
        }
    }

    @Test
    fun `overwrite dch ich ech and el clean up extraCluster and paired halves`() {
        val emu = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 10))
        emu.processOutputSync("e\u0301\uD83D\uDC4D\uD83C\uDFFDXY")

        // Overwrite col 0 ('é') with 'Z'
        emu.processOutputSync("\u001B[1;1HZ")
        val buf = emu.getScreenBuffer()
        assertEquals("Z", buf.getCell(0, 0).glyphString())
        assertNull(buf.getCell(0, 0).extraCluster)

        // Overwrite spacer at col 2 of 👍🏽 -> clears lead at col 1
        emu.processOutputSync("\u001B[1;3HQ")
        assertTrue(buf.getCell(0, 1).isDefault())
        assertNull(buf.getCell(0, 1).extraCluster)
        assertEquals("Q", buf.getCell(0, 2).glyphString())

        // DCH / ICH / ECH / EL cleanup
        val emu2 = TerminalEmulator(TerminalConfig(initialRows = 5, initialCols = 8))
        emu2.processOutputSync("A\uD83D\uDC68\u200D\uD83D\uDC69B")
        // ICH at col 2 (the spacer of 👨‍👩) -> splits wide cluster cleanly
        emu2.processOutputSync("\u001B[1;3H\u001B[1@")
        val buf2 = emu2.getScreenBuffer()
        assertTrue(buf2.getCell(0, 1).isDefault())
        assertNull(buf2.getCell(0, 1).extraCluster)

        // EL to end of line
        emu2.processOutputSync("\u001B[1;1He\u0301\uD83D\uDC4D\uD83C\uDFFD")
        emu2.processOutputSync("\u001B[1;3H\u001B[0K")
        assertTrue(buf2.getCell(0, 1).isDefault())
        assertNull(buf2.getCell(0, 1).extraCluster)

        // DCH at col 0 deletes 'é' and shifts remaining cells left without leaking extraCluster
        emu2.processOutputSync("\u001B[1;1He\u0301\uD83D\uDC4D\uD83C\uDFFD")
        emu2.processOutputSync("\u001B[1;1H\u001B[1P")
        assertEquals("\uD83D\uDC4D\uD83C\uDFFD", buf2.getCell(0, 0).glyphString())
        assertEquals(2, buf2.getCell(0, 0).width)

        // ECH at col 1 (spacer) clears lead at col 0 too
        emu2.processOutputSync("\u001B[1;2H\u001B[1X")
        assertTrue(buf2.getCell(0, 0).isDefault())
        assertNull(buf2.getCell(0, 0).extraCluster)
    }

    @Test
    fun `resize reflow preserves grapheme clusters wide-wrap padding and cursor`() {
        val emu = TerminalEmulator(TerminalConfig(initialRows = 4, initialCols = 4))
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
        // "ABC" + family wraps at col 3 -> row 0: "ABC " (wrappedForWideChar), row 1: family + "X"
        emu.processOutputSync("ABC${family}X")
        val buf = emu.getScreenBuffer()
        assertEquals(1, buf.cursorRow)
        assertEquals(3, buf.cursorCol)
        assertTrue(buf.getTerminalRow(0).wrappedForWideChar)

        // Widen to 8 cols: synthetic pad at row 0 col 3 must be omitted, cursor moves to (0, 6)
        emu.resizeSync(4, 8)
        assertEquals(0, buf.cursorRow)
        assertEquals(6, buf.cursorCol)
        assertEquals("ABC${family}X", rowText(buf, 0, 6))
        assertFalse(buf.isRowWrapped(0))

        // Narrow back to 4 cols: family wraps cleanly onto row 1 again
        emu.resizeSync(4, 4)
        assertEquals(1, buf.cursorRow)
        assertEquals(3, buf.cursorCol)
        assertTrue(buf.getTerminalRow(0).wrappedForWideChar)
        assertEquals("ABC", rowText(buf, 0, 3))
        assertEquals("${family}X", rowText(buf, 1, 3))

        // Resize alternate screen narrower truncating a wide cluster at boundary
        emu.processOutputSync("\u001B[?1049h")
        emu.processOutputSync("AB\uD83D\uDC4D\uD83C\uDFFD")
        emu.resizeSync(4, 3)
        assertTrue(buf.getCell(0, 2).isDefault())
        assertNull(buf.getCell(0, 2).extraCluster)

        // Scrollback overflow during narrowing reflow preserves grapheme clusters in scrollback
        val emuSb = TerminalEmulator(TerminalConfig(initialRows = 2, initialCols = 8, maxScrollback = 10))
        emuSb.processOutputSync("e\u0301${family}Z\r\nOK")
        emuSb.resizeSync(2, 3)
        val sbBuf = emuSb.getScreenBuffer()
        assertEquals(1, sbBuf.scrollbackSize)
        val sbRow0 = sbBuf.getScrollbackTerminalRow(0)
        assertEquals("e\u0301", sbRow0[0].glyphString())
        assertEquals(family, sbRow0[1].glyphString())
    }

    @Test
    fun `extractLastCommandOutput and search handle grapheme clusters`() {
        val emu = TerminalEmulator(TerminalConfig(initialRows = 6, initialCols = 30))
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
        emu.processOutputSync(
            "\u001B]133;A\u0007$ \u001B]133;B\u0007cmd\r\n" +
                "\u001B]133;C\u0007cafe\u0301 $family \uD83C\uDDF8\uD83C\uDDEA\r\n" +
                "\u001B]133;D;0\u0007",
        )

        val output = emu.extractLastCommandOutput()
        assertEquals("cafe\u0301 $family \uD83C\uDDF8\uD83C\uDDEA", output)

        // Search ASCII fast path
        val asciiMatches = emu.searchSync("cmd")
        assertEquals(listOf(TerminalMatch(0, 2, 0, 5)), asciiMatches)

        // Search combining mark query
        val accentMatches = emu.searchSync("cafe\u0301")
        assertEquals(listOf(TerminalMatch(1, 0, 1, 4)), accentMatches)

        // Search wide ZWJ cluster (col 5..7 half-open)
        val familyMatches = emu.searchSync(family)
        assertEquals(listOf(TerminalMatch(1, 5, 1, 7)), familyMatches)

        // Search flag cluster (col 8..10 half-open)
        val flagMatches = emu.searchSync("\uD83C\uDDF8\uD83C\uDDEA")
        assertEquals(listOf(TerminalMatch(1, 8, 1, 10)), flagMatches)
    }

    @Test
    fun `unicodeWidth forEachGraphemeCluster and clusterWidth work consistently`() {
        val sample = "e\u0301\uD83D\uDC68\u200D\uD83D\uDC69\uD83C\uDDF8\uD83C\uDDEA\u2764\uFE0F\u26A1\uFE0E"
        val clusters = mutableListOf<Triple<Int, String?, Int>>()
        UnicodeWidth.forEachGraphemeCluster(sample, graphemeClusteringEnabled = true) { cp, extra, w ->
            clusters.add(Triple(cp, extra, w))
            true
        }
        assertEquals(5, clusters.size)
        assertEquals(1, clusters[0].third) // é
        assertEquals(2, clusters[1].third) // 👨‍👩
        assertEquals(2, clusters[2].third) // 🇸🇪
        assertEquals(2, clusters[3].third) // ❤️
        assertEquals(1, clusters[4].third) // ⚡︎
        assertEquals(8, UnicodeWidth.clusterWidth(sample, graphemeClusteringEnabled = true))

        // Disabled mode
        assertEquals(12, UnicodeWidth.clusterWidth(sample, graphemeClusteringEnabled = false))

        // Early stop
        var count = 0
        UnicodeWidth.forEachGraphemeCluster("abc") { _, _, _ ->
            count++
            count < 2
        }
        assertEquals(2, count)

        // Control chars skipped safely without emitting 0-width clusters
        assertEquals(2, UnicodeWidth.clusterWidth("\u0000\n\u001Ba\u007Fb"))
    }

    @Test
    fun `vs15 after zwj keeps wide width and kitty placeholder rejects non-kitty marks`() {
        val emu = TerminalEmulator(TerminalConfig(initialRows = 2, initialCols = 10))
        // 👩‍⚕️ with VS15 text presentation at end (U+1F469 U+200D U+2695 U+FE0E) must stay width 2
        val doctorText = "\uD83D\uDC69\u200D\u2695\uFE0E"
        emu.processOutputSync("${doctorText}A")

        val buf = emu.getScreenBuffer()
        val cell0 = buf.getCell(0, 0)
        assertEquals(0x1F469, cell0.codepoint)
        assertEquals(2, cell0.width)
        assertEquals(doctorText, cell0.glyphString())
        assertTrue(buf.getCell(0, 1).isWideSpacer)
        assertEquals("A", buf.getCell(0, 2).glyphString())
        assertEquals(2, UnicodeWidth.clusterWidth(doctorText))

        // Non-Kitty combining mark U+0301 after Kitty placeholder U+10EEEE must not attach to extraCluster
        buf.setCursorPosition(1, 0)
        buf.writeCodepoint(KITTY_PLACEHOLDER_CODEPOINT)
        buf.writeCodepoint(0x0301)
        val placeholderCell = buf.getCell(1, 0)
        assertEquals(KITTY_PLACEHOLDER_CODEPOINT, placeholderCell.codepoint)
        assertNull(placeholderCell.extraCluster)
    }
}
