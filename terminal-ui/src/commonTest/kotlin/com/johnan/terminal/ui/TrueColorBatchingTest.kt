package com.johnan.terminal.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import com.johnan.terminal.core.TerminalCell
import com.johnan.terminal.core.TerminalColor
import com.johnan.terminal.core.TerminalColorScheme
import com.johnan.terminal.core.UnderlineStyle
import com.johnan.terminal.core.toComposeColor
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrueColorBatchingTest {
    private fun batchOf(row: Array<TerminalCell>): ArrayList<RenderBatch> {
        val batches = ArrayList<RenderBatch>()
        calculateBatches(row, StringBuilder(), batches)
        return batches
    }

    private fun newBatch(
        fgColor: TerminalColor = TerminalColor.Default,
        bgColor: TerminalColor = TerminalColor.Default,
        reverse: Boolean = false,
        dim: Boolean = false,
        underline: Boolean = false,
        underlineColor: TerminalColor = TerminalColor.Default,
    ): RenderBatch = RenderBatch(
        startCol = 0,
        length = 1,
        text = "A",
        fgColor = fgColor,
        bgColor = bgColor,
        bold = false,
        underline = underline,
        reverse = reverse,
        strikethrough = false,
        overline = false,
        conceal = false,
        underlineStyle = if (underline) UnderlineStyle.SINGLE else UnderlineStyle.NONE,
        underlineColor = underlineColor,
        dim = dim,
    )

    private fun expectedXterm256Color(index: Int): Color {
        val standardHex = intArrayOf(
            0x000000,
            0xCD0000,
            0x00CD00,
            0xCDCD00,
            0x0000EE,
            0xCD00CD,
            0x00CDCD,
            0xE5E5E5,
            0x7F7F7F,
            0xFF0000,
            0x00FF00,
            0xFFFF00,
            0x5C5CFF,
            0xFF00FF,
            0x00FFFF,
            0xFFFFFF,
        )
        return when {
            index < 16 -> {
                val rgb = standardHex[index]
                Color((rgb shr 16) and 0xFF, (rgb shr 8) and 0xFF, rgb and 0xFF)
            }
            index < 232 -> {
                val idx = index - 16
                val r = (idx / 36) * 51
                val g = ((idx % 36) / 6) * 51
                val b = (idx % 6) * 51
                Color(r, g, b)
            }
            else -> {
                val gray = 8 + (index - 232) * 10
                Color(gray, gray, gray)
            }
        }
    }

    @Test
    fun mergesDistinctRgbInstancesInPathA() {
        val fg1 = TerminalColor.Rgb(12, 34, 56)
        val fg2 = TerminalColor.Rgb(12, 34, 56)
        val bg1 = TerminalColor.Rgb(200, 150, 100)
        val bg2 = TerminalColor.Rgb(200, 150, 100)
        val ul1 = TerminalColor.Rgb(10, 220, 30)
        val ul2 = TerminalColor.Rgb(10, 220, 30)
        assertNotSame(fg1, fg2)
        assertNotSame(bg1, bg2)
        assertNotSame(ul1, ul2)

        val row = arrayOf(
            TerminalCell(
                char = 'A',
                foregroundColor = fg1,
                backgroundColor = bg1,
                underline = true,
                underlineStyle = UnderlineStyle.CURLY,
                underlineColor = ul1,
            ),
            TerminalCell(
                char = 'B',
                foregroundColor = fg2,
                backgroundColor = bg2,
                underline = true,
                underlineStyle = UnderlineStyle.CURLY,
                underlineColor = ul2,
            ),
            TerminalCell(
                char = 'C',
                foregroundColor = TerminalColor.Rgb(12, 34, 56),
                backgroundColor = TerminalColor.Rgb(200, 150, 100),
                underline = true,
                underlineStyle = UnderlineStyle.CURLY,
                underlineColor = TerminalColor.Rgb(10, 220, 30),
            ),
        )

        val batches = batchOf(row)
        assertEquals(1, batches.size)
        assertEquals("ABC", batches[0].text)
        assertEquals(3, batches[0].length)
        assertEquals(TerminalColor.Rgb(12, 34, 56), batches[0].fgColor)
        assertEquals(TerminalColor.Rgb(200, 150, 100), batches[0].bgColor)
        assertEquals(TerminalColor.Rgb(10, 220, 30), batches[0].underlineColor)
    }

    @Test
    fun splitsPathAWhenAnyRgbChannelDiffersForFgBgOrUnderline() {
        val fgRow = arrayOf(
            TerminalCell(char = 'A', foregroundColor = TerminalColor.Rgb(10, 20, 30)),
            TerminalCell(char = 'B', foregroundColor = TerminalColor.Rgb(11, 20, 30)),
            TerminalCell(char = 'C', foregroundColor = TerminalColor.Rgb(11, 21, 30)),
            TerminalCell(char = 'D', foregroundColor = TerminalColor.Rgb(11, 21, 31)),
        )
        assertEquals(listOf("A", "B", "C", "D"), batchOf(fgRow).map { it.text })

        val bgRow = arrayOf(
            TerminalCell(char = 'A', backgroundColor = TerminalColor.Rgb(40, 50, 60)),
            TerminalCell(char = 'B', backgroundColor = TerminalColor.Rgb(41, 50, 60)),
            TerminalCell(char = 'C', backgroundColor = TerminalColor.Rgb(41, 51, 60)),
            TerminalCell(char = 'D', backgroundColor = TerminalColor.Rgb(41, 51, 61)),
        )
        assertEquals(listOf("A", "B", "C", "D"), batchOf(bgRow).map { it.text })

        val ulRow = arrayOf(
            TerminalCell(char = 'A', underline = true, underlineColor = TerminalColor.Rgb(70, 80, 90)),
            TerminalCell(char = 'B', underline = true, underlineColor = TerminalColor.Rgb(71, 80, 90)),
            TerminalCell(char = 'C', underline = true, underlineColor = TerminalColor.Rgb(71, 81, 90)),
            TerminalCell(char = 'D', underline = true, underlineColor = TerminalColor.Rgb(71, 81, 91)),
        )
        assertEquals(listOf("A", "B", "C", "D"), batchOf(ulRow).map { it.text })
    }

    @Test
    fun mergesAndSplitsDistinctRgbInstancesInPathB() {
        val fg1 = TerminalColor.Rgb(15, 25, 35)
        val fg2 = TerminalColor.Rgb(15, 25, 35)
        val bg1 = TerminalColor.Rgb(100, 110, 120)
        val bg2 = TerminalColor.Rgb(100, 110, 120)
        val ul1 = TerminalColor.Rgb(210, 220, 230)
        val ul2 = TerminalColor.Rgb(210, 220, 230)
        assertNotSame(fg1, fg2)
        assertNotSame(bg1, bg2)
        assertNotSame(ul1, ul2)

        val mergedBuildRow = arrayOf(
            TerminalCell(
                char = ' ',
                foregroundColor = fg1,
                backgroundColor = bg1,
                underline = true,
                underlineColor = ul1,
            ),
            TerminalCell(
                char = 'X',
                foregroundColor = fg2,
                backgroundColor = bg2,
                underline = true,
                underlineColor = ul2,
            ),
            TerminalCell(
                char = 'Y',
                foregroundColor = TerminalColor.Rgb(15, 25, 35),
                backgroundColor = TerminalColor.Rgb(100, 110, 120),
                underline = true,
                underlineColor = TerminalColor.Rgb(210, 220, 231),
            ),
        )
        val mergedBuildBatches = batchOf(mergedBuildRow)
        assertEquals(2, mergedBuildBatches.size)
        assertEquals(" X", mergedBuildBatches[0].text)
        assertEquals("Y", mergedBuildBatches[1].text)

        val emptyBatchRow = arrayOf(
            TerminalCell(
                char = ' ',
                backgroundColor = TerminalColor.Rgb(5, 6, 7),
                underline = true,
                underlineColor = TerminalColor.Rgb(8, 9, 10),
            ),
            TerminalCell(
                char = ' ',
                backgroundColor = TerminalColor.Rgb(5, 6, 7),
                underline = true,
                underlineColor = TerminalColor.Rgb(8, 9, 10),
            ),
            TerminalCell(
                char = ' ',
                backgroundColor = TerminalColor.Rgb(5, 6, 8),
                underline = true,
                underlineColor = TerminalColor.Rgb(8, 9, 10),
            ),
        )
        val emptyBatches = batchOf(emptyBatchRow)
        assertEquals(2, emptyBatches.size)
        assertEquals("", emptyBatches[0].text)
        assertEquals(2, emptyBatches[0].length)
        assertEquals("", emptyBatches[1].text)
        assertEquals(1, emptyBatches[1].length)
    }

    @Test
    fun mergesDistinctStandardAndPalette256InstancesByValue() {
        val std1 = TerminalColor.Standard(3)
        val std2 = TerminalColor.Standard(3)
        val pal1 = TerminalColor.Palette256(196)
        val pal2 = TerminalColor.Palette256(196)
        val ul1 = TerminalColor.Palette256(46)
        val ul2 = TerminalColor.Palette256(46)
        assertNotSame(std1, std2)
        assertNotSame(pal1, pal2)
        assertNotSame(ul1, ul2)

        val rowA = arrayOf(
            TerminalCell(
                char = 'H',
                foregroundColor = std1,
                backgroundColor = pal1,
                underline = true,
                underlineColor = ul1,
            ),
            TerminalCell(
                char = 'I',
                foregroundColor = std2,
                backgroundColor = pal2,
                underline = true,
                underlineColor = ul2,
            ),
            TerminalCell(
                char = '!',
                foregroundColor = TerminalColor.Standard(4),
                backgroundColor = pal2,
                underline = true,
                underlineColor = ul2,
            ),
        )
        val batchesA = batchOf(rowA)
        assertEquals(2, batchesA.size)
        assertEquals("HI", batchesA[0].text)
        assertEquals("!", batchesA[1].text)

        val rowB = arrayOf(
            TerminalCell(
                char = ' ',
                foregroundColor = TerminalColor.Palette256(202),
                backgroundColor = TerminalColor.Standard(2),
                underline = true,
                underlineColor = TerminalColor.Standard(5),
            ),
            TerminalCell(
                char = 'Z',
                foregroundColor = TerminalColor.Palette256(202),
                backgroundColor = TerminalColor.Standard(2),
                underline = true,
                underlineColor = TerminalColor.Standard(5),
            ),
            TerminalCell(
                char = ' ',
                foregroundColor = TerminalColor.Palette256(202),
                backgroundColor = TerminalColor.Standard(2),
                underline = true,
                underlineColor = TerminalColor.Standard(6),
            ),
        )
        val batchesB = batchOf(rowB)
        assertEquals(2, batchesB.size)
        assertEquals(" Z", batchesB[0].text)
        assertEquals("", batchesB[1].text)
        assertEquals(1, batchesB[1].length)
    }

    @Test
    fun singleClusterBatchContractAndMultiClusterPromotion() {
        val singleRowPathA = arrayOf(
            TerminalCell.createCodepoint(codepoint = 'e'.code, extraCluster = "\u0301"),
            TerminalCell(char = 'x'),
        )
        val singleBatchA = batchOf(singleRowPathA).single()
        val singleMapA = assertNotNull(singleBatchA.clusterGlyphs)
        val expectedA = mapOf(0 to "e\u0301")
        assertEquals(1, singleMapA.size)
        assertFalse(singleMapA.isEmpty())
        assertEquals("e\u0301", singleMapA[0])
        assertNull(singleMapA[1])
        assertTrue(singleMapA.containsKey(0))
        assertFalse(singleMapA.containsKey(1))
        assertEquals(expectedA.entries, singleMapA.entries)
        assertEquals(expectedA, singleMapA)
        assertEquals(singleMapA, expectedA)
        assertEquals(expectedA.hashCode(), singleMapA.hashCode())

        val singleRowPathB = arrayOf(
            TerminalCell(char = ' '),
            TerminalCell(char = ' '),
            TerminalCell.createCodepoint(codepoint = 'a'.code, extraCluster = "\u0308"),
        )
        val singleBatchB = batchOf(singleRowPathB).single()
        val singleMapB = assertNotNull(singleBatchB.clusterGlyphs)
        val expectedB = mapOf(2 to "a\u0308")
        assertEquals(1, singleMapB.size)
        assertFalse(singleMapB.isEmpty())
        assertEquals("a\u0308", singleMapB[2])
        assertNull(singleMapB[0])
        assertTrue(singleMapB.containsKey(2))
        assertFalse(singleMapB.containsKey(0))
        assertEquals(expectedB.entries, singleMapB.entries)
        assertEquals(expectedB, singleMapB)
        assertEquals(singleMapB, expectedB)
        assertEquals(expectedB.hashCode(), singleMapB.hashCode())

        val multiRow = arrayOf(
            TerminalCell.createCodepoint(codepoint = 'e'.code, extraCluster = "\u0301"),
            TerminalCell(char = '-'),
            TerminalCell.createCodepoint(codepoint = 'o'.code, extraCluster = "\u0302"),
            TerminalCell.createCodepoint(codepoint = 'u'.code, extraCluster = "\u0308"),
        )
        val multiBatch = batchOf(multiRow).single()
        val multiMap = assertNotNull(multiBatch.clusterGlyphs)
        val expectedMulti = mapOf(0 to "e\u0301", 2 to "o\u0302", 3 to "u\u0308")
        assertEquals(3, multiMap.size)
        assertEquals(expectedMulti, multiMap)
        assertEquals(expectedMulti.hashCode(), multiMap.hashCode())

        val multiRowPathB = arrayOf(
            TerminalCell(char = ' '),
            TerminalCell.createCodepoint(codepoint = 'c'.code, extraCluster = "\u0327"),
            TerminalCell.createCodepoint(codepoint = 'n'.code, extraCluster = "\u0303"),
        )
        val multiBatchB = batchOf(multiRowPathB).single()
        val multiMapB = assertNotNull(multiBatchB.clusterGlyphs)
        assertEquals(mapOf(1 to "c\u0327", 2 to "n\u0303"), multiMapB)
    }

    @Test
    fun toComposeColorParityAcrossAllPaletteStandardAndRgbColors() {
        for (i in 0..255) {
            val color = TerminalColor.Palette256(i)
            val expected = expectedXterm256Color(i)
            assertEquals(expected, TerminalColor.toComposeColor(color, null, isDark = true, isBackground = false))
            assertEquals(expected, TerminalColor.toComposeColor(color, null, isDark = false, isBackground = true))
            assertEquals(
                expected,
                TerminalColor.toComposeColor(color, TerminalColorScheme.SOLARIZED_DARK, isDark = true),
            )
        }

        val schemes = listOf(
            TerminalColorScheme.DEFAULT,
            TerminalColorScheme.SOLARIZED_DARK,
            TerminalColorScheme.SOLARIZED_LIGHT,
            TerminalColorScheme.MONOKAI,
            TerminalColorScheme.NORD,
        )
        for (code in 0..15) {
            val std = TerminalColor.Standard(code)
            val expectedNoScheme = expectedXterm256Color(code)
            assertEquals(expectedNoScheme, TerminalColor.toComposeColor(std, null, isDark = true))
            assertEquals(expectedNoScheme, TerminalColor.toComposeColor(std, null, isDark = false))
            for (scheme in schemes) {
                assertEquals(scheme.getAnsiColor(code), TerminalColor.toComposeColor(std, scheme, isDark = true))
                assertEquals(scheme.getAnsiColor(code), TerminalColor.toComposeColor(std, scheme, isDark = false))
            }
        }

        val rgbSamples = listOf(
            Triple(0, 0, 0),
            Triple(255, 255, 255),
            Triple(255, 0, 0),
            Triple(0, 255, 0),
            Triple(0, 0, 255),
            Triple(18, 52, 86),
            Triple(123, 200, 45),
            Triple(254, 1, 128),
        )
        for ((r, g, b) in rgbSamples) {
            val expected = Color(r, g, b)
            val rgb = TerminalColor.Rgb(r, g, b)
            assertEquals(expected, TerminalColor.toComposeColor(rgb, null, isDark = true, isBackground = false))
            assertEquals(
                expected,
                TerminalColor.toComposeColor(rgb, TerminalColorScheme.NORD, isDark = false, isBackground = true),
            )
        }
    }

    @Test
    fun resolveBatchColorsWithEmptyAndNonEmptyDynamicPaletteOverrides() {
        val scheme = TerminalColorScheme.DEFAULT
        val defaultFg = Color(0xFFE0E0E0)
        val defaultBg = Color(0xFF1E1E1E)
        val baseStyle = TextStyle(color = defaultFg)
        val ansiEmpty = calculateAnsiColors(scheme, isDark = true, dynamicPaletteOverrides = emptyMap())

        val overrides = mapOf(
            1 to 0x112233,
            4 to 0x445566,
            196 to 0xAA00BB,
            42 to 0x00CCDD,
        )
        val ansiOverridden = calculateAnsiColors(scheme, isDark = true, dynamicPaletteOverrides = overrides)

        // Default fg/bg/ul
        val defaultBatch = newBatch(underline = true)
        resolveBatchColors(defaultBatch, ansiEmpty, baseStyle, defaultBg, scheme, isDark = true, emptyMap())
        assertEquals(defaultFg, defaultBatch.resolvedFg)
        assertEquals(Color.Transparent, defaultBatch.resolvedBg)
        assertEquals(defaultFg, defaultBatch.resolvedUnderlineColor)

        // Standard + Palette256 + underlineColor with empty overrides
        val emptyOverrideBatch = newBatch(
            fgColor = TerminalColor.Standard(1),
            bgColor = TerminalColor.Palette256(196),
            underline = true,
            underlineColor = TerminalColor.Palette256(42),
        )
        resolveBatchColors(emptyOverrideBatch, ansiEmpty, baseStyle, defaultBg, scheme, isDark = true, emptyMap())
        assertEquals(scheme.getAnsiColor(1), emptyOverrideBatch.resolvedFg)
        assertEquals(expectedXterm256Color(196), emptyOverrideBatch.resolvedBg)
        assertEquals(expectedXterm256Color(42), emptyOverrideBatch.resolvedUnderlineColor)

        // Standard + Palette256 + underlineColor with non-empty overrides
        val overriddenBatch = newBatch(
            fgColor = TerminalColor.Standard(1),
            bgColor = TerminalColor.Palette256(196),
            underline = true,
            underlineColor = TerminalColor.Palette256(42),
        )
        resolveBatchColors(overriddenBatch, ansiOverridden, baseStyle, defaultBg, scheme, isDark = true, overrides)
        assertEquals(Color(0xFF112233), overriddenBatch.resolvedFg)
        assertEquals(Color(0xFFAA00BB), overriddenBatch.resolvedBg)
        assertEquals(Color(0xFF00CCDD), overriddenBatch.resolvedUnderlineColor)

        // Non-overridden Palette256 and Rgb remain exact with non-empty overrides map
        val mixedBatch = newBatch(
            fgColor = TerminalColor.Rgb(25, 130, 235),
            bgColor = TerminalColor.Palette256(100),
            underline = true,
            underlineColor = TerminalColor.Rgb(240, 120, 10),
        )
        resolveBatchColors(mixedBatch, ansiOverridden, baseStyle, defaultBg, scheme, isDark = true, overrides)
        assertEquals(Color(25, 130, 235), mixedBatch.resolvedFg)
        assertEquals(expectedXterm256Color(100), mixedBatch.resolvedBg)
        assertEquals(Color(240, 120, 10), mixedBatch.resolvedUnderlineColor)

        // Reverse + Default colors
        val reverseDefaultBatch = newBatch(reverse = true)
        resolveBatchColors(reverseDefaultBatch, ansiOverridden, baseStyle, defaultBg, scheme, isDark = true, overrides)
        assertEquals(defaultBg, reverseDefaultBatch.resolvedFg)
        assertEquals(defaultFg, reverseDefaultBatch.resolvedBg)
        assertEquals(defaultBg, reverseDefaultBatch.resolvedUnderlineColor)

        // Reverse + Dim + overridden Standard/Palette256 + Default underlineColor
        val reverseDimBatch = newBatch(
            fgColor = TerminalColor.Standard(4),
            bgColor = TerminalColor.Palette256(196),
            reverse = true,
            dim = true,
            underline = true,
            underlineColor = TerminalColor.Default,
        )
        resolveBatchColors(reverseDimBatch, ansiOverridden, baseStyle, defaultBg, scheme, isDark = true, overrides)
        val expectedDimmedFg = Color(0xFFAA00BB).copy(alpha = 0.6f)
        assertEquals(expectedDimmedFg, reverseDimBatch.resolvedFg)
        assertEquals(Color(0xFF445566), reverseDimBatch.resolvedBg)
        assertEquals(expectedDimmedFg, reverseDimBatch.resolvedUnderlineColor)

        // Dim does not alter non-default underlineColor
        val dimExplicitUlBatch = newBatch(
            fgColor = TerminalColor.Rgb(100, 150, 200),
            dim = true,
            underline = true,
            underlineColor = TerminalColor.Standard(1),
        )
        resolveBatchColors(dimExplicitUlBatch, ansiOverridden, baseStyle, defaultBg, scheme, isDark = true, overrides)
        assertEquals(Color(100, 150, 200).copy(alpha = 0.6f), dimExplicitUlBatch.resolvedFg)
        assertEquals(Color(0xFF112233), dimExplicitUlBatch.resolvedUnderlineColor)
    }
}
