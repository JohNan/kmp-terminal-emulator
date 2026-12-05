package com.johnan.terminal.ui

import androidx.compose.ui.input.key.Key
import com.johnan.terminal.core.PromptMark
import com.johnan.terminal.core.PromptMarkType
import com.johnan.terminal.core.SearchOptions
import com.johnan.terminal.core.SearchState
import com.johnan.terminal.core.TerminalMatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TerminalPromptNavigationTest {
    @Test
    fun `findPreviousPromptLine finds nearest PROMPT_START strictly above fromAbsLine`() {
        assertNull(findPreviousPromptLine(emptyList(), fromAbsLine = 10))

        val marks =
            listOf(
                PromptMark(PromptMarkType.PROMPT_START, absLine = 25, col = 0),
                PromptMark(PromptMarkType.COMMAND_START, absLine = 18, col = 4),
                PromptMark(PromptMarkType.OUTPUT_START, absLine = 19, col = 0),
                PromptMark(PromptMarkType.PROMPT_START, absLine = 5, col = 0),
                PromptMark(PromptMarkType.COMMAND_FINISHED, absLine = 14, col = 0, exitCode = 0),
                PromptMark(PromptMarkType.PROMPT_START, absLine = 15, col = 0),
            )

        assertEquals(25, findPreviousPromptLine(marks, fromAbsLine = 30))
        assertEquals(15, findPreviousPromptLine(marks, fromAbsLine = 25))
        assertEquals(15, findPreviousPromptLine(marks, fromAbsLine = 20))
        assertEquals(5, findPreviousPromptLine(marks, fromAbsLine = 15))
        assertNull(findPreviousPromptLine(marks, fromAbsLine = 5))
        assertNull(findPreviousPromptLine(marks, fromAbsLine = 0))
    }

    @Test
    fun `findNextPromptLine finds nearest PROMPT_START strictly below fromAbsLine`() {
        assertNull(findNextPromptLine(emptyList(), fromAbsLine = 0))

        val marks =
            listOf(
                PromptMark(PromptMarkType.PROMPT_START, absLine = 25, col = 0),
                PromptMark(PromptMarkType.OUTPUT_START, absLine = 10, col = 0),
                PromptMark(PromptMarkType.PROMPT_START, absLine = 5, col = 0),
                PromptMark(PromptMarkType.COMMAND_FINISHED, absLine = 20, col = 0, exitCode = 1),
                PromptMark(PromptMarkType.PROMPT_START, absLine = 15, col = 0),
            )

        assertEquals(5, findNextPromptLine(marks, fromAbsLine = 0))
        assertEquals(15, findNextPromptLine(marks, fromAbsLine = 5))
        assertEquals(15, findNextPromptLine(marks, fromAbsLine = 12))
        assertEquals(25, findNextPromptLine(marks, fromAbsLine = 15))
        assertNull(findNextPromptLine(marks, fromAbsLine = 25))
        assertNull(findNextPromptLine(marks, fromAbsLine = 40))
    }

    @Test
    fun `currentViewportTopLine converts scroll pixels to rounded line index`() {
        assertEquals(0, currentViewportTopLine(scrollValuePx = 100, cellHeight = 0f))
        assertEquals(0, currentViewportTopLine(scrollValuePx = 100, cellHeight = -20f))
        assertEquals(0, currentViewportTopLine(scrollValuePx = 0, cellHeight = 20f))
        assertEquals(1, currentViewportTopLine(scrollValuePx = 22, cellHeight = 20f))
        assertEquals(2, currentViewportTopLine(scrollValuePx = 38, cellHeight = 20f))
        assertEquals(0, currentViewportTopLine(scrollValuePx = -10, cellHeight = 20f))

        val targetPx = calculatePromptScrollTargetPx(targetAbsLine = 50, cellHeight = 17.33f, maxScroll = 2000)
        assertEquals(867, targetPx)
        assertEquals(50, currentViewportTopLine(scrollValuePx = targetPx, cellHeight = 17.33f))
        assertEquals(50, currentViewportTopLine(scrollValuePx = 866, cellHeight = 17.33f))
    }

    @Test
    fun `calculatePromptScrollTargetPx clamps pixel offset to valid scroll bounds`() {
        assertEquals(0, calculatePromptScrollTargetPx(targetAbsLine = 10, cellHeight = 0f, maxScroll = 500))
        assertEquals(0, calculatePromptScrollTargetPx(targetAbsLine = 10, cellHeight = 20f, maxScroll = 0))
        assertEquals(0, calculatePromptScrollTargetPx(targetAbsLine = 10, cellHeight = 20f, maxScroll = -10))
        assertEquals(200, calculatePromptScrollTargetPx(targetAbsLine = 10, cellHeight = 20f, maxScroll = 500))
        assertEquals(500, calculatePromptScrollTargetPx(targetAbsLine = 40, cellHeight = 20f, maxScroll = 500))
        assertEquals(0, calculatePromptScrollTargetPx(targetAbsLine = -2, cellHeight = 20f, maxScroll = 500))
    }

    @Test
    fun `resolveTerminalShortcut matches search and prompt chords and passes through others`() {
        assertEquals(
            TerminalShortcut.OPEN_SEARCH,
            resolveTerminalShortcut(
                key = Key.F,
                isCtrl = true,
                isShift = false,
                isAlt = false,
                isMeta = false,
                hasSearchHandler = true,
                hasPromptMarks = false,
            ),
        )
        assertEquals(
            TerminalShortcut.OPEN_SEARCH,
            resolveTerminalShortcut(
                key = Key.F,
                isCtrl = true,
                isShift = true,
                isAlt = false,
                isMeta = false,
                hasSearchHandler = true,
                hasPromptMarks = false,
            ),
        )
        assertEquals(
            TerminalShortcut.OPEN_SEARCH,
            resolveTerminalShortcut(
                key = Key.F,
                isCtrl = false,
                isShift = false,
                isAlt = false,
                isMeta = true,
                hasSearchHandler = true,
                hasPromptMarks = false,
            ),
        )
        assertNull(
            resolveTerminalShortcut(
                key = Key.F,
                isCtrl = true,
                isShift = false,
                isAlt = false,
                isMeta = false,
                hasSearchHandler = false,
                hasPromptMarks = true,
            ),
        )
        assertNull(
            resolveTerminalShortcut(
                key = Key.F,
                isCtrl = false,
                isShift = true,
                isAlt = false,
                isMeta = true,
                hasSearchHandler = true,
                hasPromptMarks = true,
            ),
        )
        assertNull(
            resolveTerminalShortcut(
                key = Key.F,
                isCtrl = true,
                isShift = false,
                isAlt = true,
                isMeta = false,
                hasSearchHandler = true,
                hasPromptMarks = true,
            ),
        )
        assertNull(
            resolveTerminalShortcut(
                key = Key.F,
                isCtrl = true,
                isShift = false,
                isAlt = false,
                isMeta = true,
                hasSearchHandler = true,
                hasPromptMarks = true,
            ),
        )

        assertEquals(
            TerminalShortcut.JUMP_PREVIOUS_PROMPT,
            resolveTerminalShortcut(
                key = Key.DirectionUp,
                isCtrl = true,
                isShift = true,
                isAlt = false,
                isMeta = false,
                hasSearchHandler = false,
                hasPromptMarks = true,
            ),
        )
        assertEquals(
            TerminalShortcut.JUMP_NEXT_PROMPT,
            resolveTerminalShortcut(
                key = Key.DirectionDown,
                isCtrl = true,
                isShift = true,
                isAlt = false,
                isMeta = false,
                hasSearchHandler = false,
                hasPromptMarks = true,
            ),
        )
        assertNull(
            resolveTerminalShortcut(
                key = Key.DirectionUp,
                isCtrl = true,
                isShift = true,
                isAlt = false,
                isMeta = false,
                hasSearchHandler = true,
                hasPromptMarks = false,
            ),
        )
        assertNull(
            resolveTerminalShortcut(
                key = Key.DirectionDown,
                isCtrl = true,
                isShift = false,
                isAlt = false,
                isMeta = false,
                hasSearchHandler = true,
                hasPromptMarks = true,
            ),
        )
        assertNull(
            resolveTerminalShortcut(
                key = Key.DirectionUp,
                isCtrl = true,
                isShift = true,
                isAlt = true,
                isMeta = false,
                hasSearchHandler = true,
                hasPromptMarks = true,
            ),
        )
        assertNull(
            resolveTerminalShortcut(
                key = Key.DirectionDown,
                isCtrl = true,
                isShift = true,
                isAlt = false,
                isMeta = true,
                hasSearchHandler = true,
                hasPromptMarks = true,
            ),
        )
        assertNull(
            resolveTerminalShortcut(
                key = Key.C,
                isCtrl = true,
                isShift = true,
                isAlt = false,
                isMeta = false,
                hasSearchHandler = true,
                hasPromptMarks = true,
            ),
        )
    }

    @Test
    fun `stepSearchMatchIndex wraps around forward and backward`() {
        assertEquals(-1, stepSearchMatchIndex(currentIndex = 0, matchCount = 0, forward = true))
        assertEquals(-1, stepSearchMatchIndex(currentIndex = 0, matchCount = -3, forward = false))

        assertEquals(0, stepSearchMatchIndex(currentIndex = -1, matchCount = 3, forward = true))
        assertEquals(1, stepSearchMatchIndex(currentIndex = 0, matchCount = 3, forward = true))
        assertEquals(2, stepSearchMatchIndex(currentIndex = 1, matchCount = 3, forward = true))
        assertEquals(0, stepSearchMatchIndex(currentIndex = 2, matchCount = 3, forward = true))

        assertEquals(2, stepSearchMatchIndex(currentIndex = -1, matchCount = 3, forward = false))
        assertEquals(2, stepSearchMatchIndex(currentIndex = 0, matchCount = 3, forward = false))
        assertEquals(1, stepSearchMatchIndex(currentIndex = 2, matchCount = 3, forward = false))
        assertEquals(0, stepSearchMatchIndex(currentIndex = 1, matchCount = 3, forward = false))

        assertEquals(0, stepSearchMatchIndex(currentIndex = 0, matchCount = 1, forward = true))
        assertEquals(0, stepSearchMatchIndex(currentIndex = 0, matchCount = 1, forward = false))
    }

    @Test
    fun `executeSearchState handles empty queries, matches, and invalid regex`() {
        val initial =
            SearchState(
                isVisible = true,
                query = "prev",
                matches = listOf(TerminalMatch(0, 0, 0, 4)),
                currentMatchIndex = 0,
                options = SearchOptions(ignoreCase = true, useRegex = false, wholeWord = false),
            )

        var searchCalled = false
        val cleared =
            executeSearchState(initial, query = "", options = initial.options) { _, _ ->
                searchCalled = true
                emptyList()
            }
        assertFalse(searchCalled)
        assertEquals("", cleared.query)
        assertTrue(cleared.matches.isEmpty())
        assertEquals(-1, cleared.currentMatchIndex)
        assertNull(cleared.regexError)

        val expectedMatches = listOf(TerminalMatch(1, 2, 1, 6), TerminalMatch(3, 0, 3, 4))
        val found =
            executeSearchState(cleared, query = "test", options = initial.options) { q, opts ->
                assertEquals("test", q)
                assertEquals(initial.options, opts)
                expectedMatches
            }
        assertEquals("test", found.query)
        assertEquals(expectedMatches, found.matches)
        assertEquals(0, found.currentMatchIndex)
        assertNull(found.regexError)

        val noMatches =
            executeSearchState(found, query = "missing", options = initial.options) { _, _ ->
                emptyList()
            }
        assertTrue(noMatches.matches.isEmpty())
        assertEquals(-1, noMatches.currentMatchIndex)
        assertNull(noMatches.regexError)

        val regexOptions = SearchOptions(ignoreCase = false, useRegex = true, wholeWord = false)
        var regexSearchCalled = false
        val invalidRegex =
            executeSearchState(found, query = "[", options = regexOptions) { _, _ ->
                regexSearchCalled = true
                expectedMatches
            }
        assertFalse(regexSearchCalled)
        assertEquals("[", invalidRegex.query)
        assertEquals(regexOptions, invalidRegex.options)
        assertTrue(invalidRegex.matches.isEmpty())
        assertEquals(-1, invalidRegex.currentMatchIndex)
        assertNotNull(invalidRegex.regexError)

        val validRegex =
            executeSearchState(invalidRegex, query = "err.*\\d+", options = regexOptions) { q, opts ->
                assertEquals("err.*\\d+", q)
                assertTrue(opts.useRegex)
                expectedMatches
            }
        assertEquals(expectedMatches, validRegex.matches)
        assertEquals(0, validRegex.currentMatchIndex)
        assertNull(validRegex.regexError)
    }

    @Test
    fun `resolveTerminalShortcut matches zoom chords only when enabled`() {
        assertNull(
            resolveTerminalShortcut(
                key = Key.Equals,
                isCtrl = true,
                isShift = false,
                isAlt = false,
                isMeta = false,
                hasSearchHandler = false,
                hasPromptMarks = false,
                enableZoomShortcuts = false,
            ),
        )

        val zoomInKeys = listOf(Key.Equals, Key.Plus, Key.NumPadAdd)
        for (k in zoomInKeys) {
            assertEquals(
                TerminalShortcut.ZOOM_IN,
                resolveTerminalShortcut(
                    key = k,
                    isCtrl = true,
                    isShift = k == Key.Equals,
                    isAlt = false,
                    isMeta = false,
                    hasSearchHandler = false,
                    hasPromptMarks = false,
                    enableZoomShortcuts = true,
                ),
            )
            assertEquals(
                TerminalShortcut.ZOOM_IN,
                resolveTerminalShortcut(
                    key = k,
                    isCtrl = false,
                    isShift = false,
                    isAlt = false,
                    isMeta = true,
                    hasSearchHandler = false,
                    hasPromptMarks = false,
                    enableZoomShortcuts = true,
                ),
            )
        }

        for (k in listOf(Key.Minus, Key.NumPadSubtract)) {
            assertEquals(
                TerminalShortcut.ZOOM_OUT,
                resolveTerminalShortcut(
                    key = k,
                    isCtrl = true,
                    isShift = false,
                    isAlt = false,
                    isMeta = false,
                    hasSearchHandler = false,
                    hasPromptMarks = false,
                    enableZoomShortcuts = true,
                ),
            )
        }

        for (k in listOf(Key.Zero, Key.NumPad0)) {
            assertEquals(
                TerminalShortcut.ZOOM_RESET,
                resolveTerminalShortcut(
                    key = k,
                    isCtrl = false,
                    isShift = false,
                    isAlt = false,
                    isMeta = true,
                    hasSearchHandler = false,
                    hasPromptMarks = false,
                    enableZoomShortcuts = true,
                ),
            )
        }

        assertNull(
            resolveTerminalShortcut(
                key = Key.Equals,
                isCtrl = true,
                isShift = false,
                isAlt = true,
                isMeta = false,
                hasSearchHandler = false,
                hasPromptMarks = false,
                enableZoomShortcuts = true,
            ),
        )
        assertNull(
            resolveTerminalShortcut(
                key = Key.Minus,
                isCtrl = true,
                isShift = false,
                isAlt = false,
                isMeta = true,
                hasSearchHandler = false,
                hasPromptMarks = false,
                enableZoomShortcuts = true,
            ),
        )
    }

    @Test
    fun `stepFontSizeSp and calculatePinchedFontSizeSp clamp and quantize`() {
        assertEquals(15f, stepFontSizeSp(14f, 1f))
        assertEquals(13f, stepFontSizeSp(14f, -1f))
        assertEquals(32f, stepFontSizeSp(31.5f, 2f, minSp = 8f, maxSp = 32f))
        assertEquals(8f, stepFontSizeSp(8.5f, -2f, minSp = 8f, maxSp = 32f))
        assertEquals(8f, stepFontSizeSp(Float.NaN, 1f, minSp = 8f, maxSp = 32f))

        assertEquals(15.5f, calculatePinchedFontSizeSp(14f, 1.1f))
        assertEquals(14f, calculatePinchedFontSizeSp(14f, 1.01f))
        assertEquals(32f, calculatePinchedFontSizeSp(20f, 3.0f, minSp = 8f, maxSp = 32f))
        assertEquals(8f, calculatePinchedFontSizeSp(12f, 0.2f, minSp = 8f, maxSp = 32f))
        assertEquals(14f, calculatePinchedFontSizeSp(14f, Float.NaN, minSp = 8f, maxSp = 32f))
        assertEquals(14f, calculatePinchedFontSizeSp(14f, -1f, minSp = 8f, maxSp = 32f))
    }
}
