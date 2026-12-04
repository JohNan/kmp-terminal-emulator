package com.johnan.terminal.core

import com.johnan.terminal.ui.RenderBatch
import com.johnan.terminal.ui.calculateBatches
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TerminalRenderBatchTest {
    @Test
    fun testCompletelyInvisibleEmptyBatchIsSkipped() {
        val row = Array(5) { TerminalCell(char = ' ') }
        val sb = StringBuilder()
        val batches = ArrayList<RenderBatch>()
        calculateBatches(row, sb, batches)

        assertEquals(0, batches.size)
    }

    @Test
    fun testVisibleEmptyBatchIsAdded() {
        val redBg = TerminalColor.Standard(1)
        val row = Array(5) { TerminalCell(char = ' ', backgroundColor = redBg) }
        val sb = StringBuilder()
        val batches = ArrayList<RenderBatch>()
        calculateBatches(row, sb, batches)

        assertEquals(1, batches.size)
        assertEquals("", batches[0].text)
        assertEquals(5, batches[0].length)
        assertEquals(0, batches[0].startCol)
        assertEquals(redBg, batches[0].bgColor)
    }

    @Test
    fun testSingleCharContent() {
        val row = Array(1) { TerminalCell(char = 'A') }
        val sb = StringBuilder()
        val batches = ArrayList<RenderBatch>()
        calculateBatches(row, sb, batches)

        assertEquals(1, batches.size)
        assertEquals("A", batches[0].text)
        assertEquals(1, batches[0].length)
    }

    @Test
    fun testMultipleCharsContent() {
        val row = Array(3) {
            when (it) {
                0 -> TerminalCell(char = 'A')
                1 -> TerminalCell(char = 'B')
                else -> TerminalCell(char = 'C')
            }
        }
        val sb = StringBuilder()
        val batches = ArrayList<RenderBatch>()
        calculateBatches(row, sb, batches)

        assertEquals(1, batches.size)
        assertEquals("ABC", batches[0].text)
        assertEquals(3, batches[0].length)
    }

    @Test
    fun testLeadingSpacesInContent() {
        val row = Array(3) {
            when (it) {
                2 -> TerminalCell(char = 'A')
                else -> TerminalCell(char = ' ')
            }
        }
        val sb = StringBuilder()
        val batches = ArrayList<RenderBatch>()
        calculateBatches(row, sb, batches)

        assertEquals(1, batches.size)
        assertEquals("  A", batches[0].text)
        assertEquals(3, batches[0].length)
    }

    @Test
    fun testTrailingSpacesInContent() {
        val row = Array(3) {
            when (it) {
                0 -> TerminalCell(char = 'A')
                else -> TerminalCell(char = ' ')
            }
        }
        val sb = StringBuilder()
        val batches = ArrayList<RenderBatch>()
        calculateBatches(row, sb, batches)

        assertEquals(1, batches.size)
        assertEquals("A  ", batches[0].text)
        assertEquals(3, batches[0].length)
    }

    @Test
    fun testMixedContentAndSpaces() {
        val row = Array(5) {
            when (it) {
                1 -> TerminalCell(char = 'A')
                3 -> TerminalCell(char = 'B')
                else -> TerminalCell(char = ' ')
            }
        }
        val sb = StringBuilder()
        val batches = ArrayList<RenderBatch>()
        calculateBatches(row, sb, batches)

        assertEquals(1, batches.size)
        assertEquals(" A B ", batches[0].text)
        assertEquals(5, batches[0].length)
    }

    @Test
    fun testMultipleBatchesDueToColorChange() {
        val red = TerminalColor.Standard(1)
        val blue = TerminalColor.Standard(4)

        val row = Array(2) {
            when (it) {
                0 -> TerminalCell(char = 'A', foregroundColor = red)
                else -> TerminalCell(char = 'B', foregroundColor = blue)
            }
        }
        val sb = StringBuilder()
        val batches = ArrayList<RenderBatch>()
        calculateBatches(row, sb, batches)

        assertEquals(2, batches.size)

        assertEquals("A", batches[0].text)
        assertEquals(red, batches[0].fgColor)

        assertEquals("B", batches[1].text)
        assertEquals(blue, batches[1].fgColor)
    }

    @Test
    fun testInvisibleWhitespaceBatchAmongContentBatchesIsSkipped() {
        val red = TerminalColor.Standard(1)
        val blue = TerminalColor.Standard(4)

        val row = Array(3) {
            when (it) {
                0 -> TerminalCell(char = 'A', foregroundColor = red)
                1 -> TerminalCell(char = ' ', foregroundColor = blue)
                else -> TerminalCell(char = 'B', foregroundColor = red)
            }
        }
        val sb = StringBuilder()
        val batches = ArrayList<RenderBatch>()
        calculateBatches(row, sb, batches)

        assertEquals(2, batches.size)

        assertEquals("A", batches[0].text)
        assertEquals(red, batches[0].fgColor)
        assertEquals(0, batches[0].startCol)

        assertEquals("B", batches[1].text)
        assertEquals(red, batches[1].fgColor)
        assertEquals(2, batches[1].startCol)
    }

    @Test
    fun testSupplementaryCodepointContent() {
        val robotCodepoint = 0xF06A9 // Nerd Font md-robot (Plane 15)
        val row = Array(3) {
            when (it) {
                0 -> TerminalCell.createCodepoint(codepoint = robotCodepoint)
                1 -> TerminalCell(char = ' ')
                else -> TerminalCell(char = 'A')
            }
        }
        val sb = StringBuilder()
        val batches = ArrayList<RenderBatch>()
        calculateBatches(row, sb, batches)

        assertEquals(1, batches.size)
        assertEquals("\uDB81\uDEA9 A", batches[0].text)
        assertEquals(3, batches[0].length)
    }

    @Test
    fun testCombiningAccentClusterBatch() {
        val row = Array(1) {
            TerminalCell.createCodepoint(codepoint = 'e'.code, extraCluster = "\u0301")
        }
        val sb = StringBuilder()
        val batches = ArrayList<RenderBatch>()
        calculateBatches(row, sb, batches)

        assertEquals(1, batches.size)
        assertEquals("e", batches[0].text)
        assertEquals(1, batches[0].length)
        assertEquals(mapOf(0 to "e\u0301"), batches[0].clusterGlyphs)
    }

    @Test
    fun testZwjEmojiWithWideSpacerClusterBatch() {
        val zwjCluster = "\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"
        val familyEmoji = "\uD83D\uDC68$zwjCluster"
        val row = Array(3) {
            when (it) {
                0 -> TerminalCell.createCodepoint(codepoint = 0x1F468, extraCluster = zwjCluster)
                1 -> TerminalCell(char = ' ', isWideSpacer = true)
                else -> TerminalCell(char = 'A')
            }
        }
        val sb = StringBuilder()
        val batches = ArrayList<RenderBatch>()
        calculateBatches(row, sb, batches)

        assertEquals(1, batches.size)
        assertEquals(3, batches[0].length)
        assertEquals("\uD83D\uDC68 A", batches[0].text)
        assertEquals(mapOf(0 to familyEmoji), batches[0].clusterGlyphs)
    }

    @Test
    fun testSpaceWithCombiningMarkIsNotSkipped() {
        val singleRow = Array(1) {
            TerminalCell.createCodepoint(codepoint = ' '.code, extraCluster = "\u0301")
        }
        val sb = StringBuilder()
        val singleBatches = ArrayList<RenderBatch>()
        calculateBatches(singleRow, sb, singleBatches)

        assertEquals(1, singleBatches.size)
        assertEquals(" ", singleBatches[0].text)
        assertEquals(1, singleBatches[0].length)
        assertEquals(mapOf(0 to " \u0301"), singleBatches[0].clusterGlyphs)

        val leadingSpaceRow = Array(2) {
            when (it) {
                0 -> TerminalCell(char = ' ')
                else -> TerminalCell.createCodepoint(codepoint = ' '.code, extraCluster = "\u0301")
            }
        }
        val leadingBatches = ArrayList<RenderBatch>()
        calculateBatches(leadingSpaceRow, sb, leadingBatches)

        assertEquals(1, leadingBatches.size)
        assertEquals("  ", leadingBatches[0].text)
        assertEquals(2, leadingBatches[0].length)
        assertEquals(mapOf(1 to " \u0301"), leadingBatches[0].clusterGlyphs)
    }

    @Test
    fun testPlainSingleCodepointCellsHaveNullClusterGlyphs() {
        val row = Array(3) {
            when (it) {
                0 -> TerminalCell(char = 'A')
                1 -> TerminalCell.createCodepoint(codepoint = 0xF06A9)
                else -> TerminalCell(char = ' ')
            }
        }
        val sb = StringBuilder()
        val batches = ArrayList<RenderBatch>()
        calculateBatches(row, sb, batches)

        assertEquals(1, batches.size)
        assertNull(batches[0].clusterGlyphs)
    }
}
