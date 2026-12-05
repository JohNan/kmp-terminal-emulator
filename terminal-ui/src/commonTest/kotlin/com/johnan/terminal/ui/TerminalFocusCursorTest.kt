package com.johnan.terminal.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TerminalFocusCursorTest {
    @Test
    fun `initial unfocused callback sets isFocused false without focus report`() {
        val result =
            resolveFocusTransition(
                hasFocus = false,
                focusInitialized = false,
                previousFocused = false,
                hasComposingText = true,
                focusReportingEnabled = true,
            )
        assertFalse(result.isFocused)
        assertTrue(result.shouldClearComposing)
        assertNull(result.focusReportSequence)
    }

    @Test
    fun `initial focused callback such as AndroidView ActiveParent sets isFocused true without focus report`() {
        val result =
            resolveFocusTransition(
                hasFocus = true,
                focusInitialized = false,
                previousFocused = false,
                hasComposingText = true,
                focusReportingEnabled = true,
            )
        assertTrue(result.isFocused)
        assertFalse(result.shouldClearComposing)
        assertNull(result.focusReportSequence)
    }

    @Test
    fun `transition from unfocused to focused emits DEC 1004 focus in when enabled`() {
        val withReporting =
            resolveFocusTransition(
                hasFocus = true,
                focusInitialized = true,
                previousFocused = false,
                hasComposingText = false,
                focusReportingEnabled = true,
            )
        assertTrue(withReporting.isFocused)
        assertFalse(withReporting.shouldClearComposing)
        assertEquals("\u001B[I", withReporting.focusReportSequence)

        val withoutReporting =
            resolveFocusTransition(
                hasFocus = true,
                focusInitialized = true,
                previousFocused = false,
                hasComposingText = false,
                focusReportingEnabled = false,
            )
        assertTrue(withoutReporting.isFocused)
        assertNull(withoutReporting.focusReportSequence)
    }

    @Test
    fun `transition from focused to unfocused clears composing and emits DEC 1004 focus out when enabled`() {
        val withReporting =
            resolveFocusTransition(
                hasFocus = false,
                focusInitialized = true,
                previousFocused = true,
                hasComposingText = true,
                focusReportingEnabled = true,
            )
        assertFalse(withReporting.isFocused)
        assertTrue(withReporting.shouldClearComposing)
        assertEquals("\u001B[O", withReporting.focusReportSequence)

        val withoutReporting =
            resolveFocusTransition(
                hasFocus = false,
                focusInitialized = true,
                previousFocused = true,
                hasComposingText = false,
                focusReportingEnabled = false,
            )
        assertFalse(withoutReporting.isFocused)
        assertFalse(withoutReporting.shouldClearComposing)
        assertNull(withoutReporting.focusReportSequence)
    }

    @Test
    fun `repeated same-state focus callbacks do not emit duplicate focus reports`() {
        val repeatedFocused =
            resolveFocusTransition(
                hasFocus = true,
                focusInitialized = true,
                previousFocused = true,
                hasComposingText = false,
                focusReportingEnabled = true,
            )
        assertTrue(repeatedFocused.isFocused)
        assertFalse(repeatedFocused.shouldClearComposing)
        assertNull(repeatedFocused.focusReportSequence)

        val repeatedUnfocused =
            resolveFocusTransition(
                hasFocus = false,
                focusInitialized = true,
                previousFocused = false,
                hasComposingText = false,
                focusReportingEnabled = true,
            )
        assertFalse(repeatedUnfocused.isFocused)
        assertFalse(repeatedUnfocused.shouldClearComposing)
        assertNull(repeatedUnfocused.focusReportSequence)
    }

    @Test
    fun `resolveCursorRenderMode renders filled block when focused and visible and hollow block when unfocused`() {
        assertEquals(
            CursorRenderMode.FILLED_BLOCK,
            resolveCursorRenderMode(
                cursorVisible = true,
                enabled = true,
                isFocused = true,
                cursorBlinkVisible = true,
                cursorStyle = TerminalCursorStyle.BLOCK,
            ),
        )
        assertEquals(
            CursorRenderMode.HIDDEN,
            resolveCursorRenderMode(
                cursorVisible = true,
                enabled = true,
                isFocused = true,
                cursorBlinkVisible = false,
                cursorStyle = TerminalCursorStyle.BLOCK,
            ),
        )
        assertEquals(
            CursorRenderMode.HOLLOW_BLOCK,
            resolveCursorRenderMode(
                cursorVisible = true,
                enabled = true,
                isFocused = false,
                cursorBlinkVisible = true,
                cursorStyle = TerminalCursorStyle.BLOCK,
            ),
        )
        assertEquals(
            CursorRenderMode.HOLLOW_BLOCK,
            resolveCursorRenderMode(
                cursorVisible = true,
                enabled = true,
                isFocused = false,
                cursorBlinkVisible = false,
                cursorStyle = TerminalCursorStyle.BLOCK,
            ),
        )
    }

    @Test
    fun `resolveCursorRenderMode blinks underline and beam when focused and stays steady when unfocused`() {
        assertEquals(
            CursorRenderMode.UNDERLINE,
            resolveCursorRenderMode(
                cursorVisible = true,
                enabled = true,
                isFocused = true,
                cursorBlinkVisible = true,
                cursorStyle = TerminalCursorStyle.UNDERLINE,
            ),
        )
        assertEquals(
            CursorRenderMode.HIDDEN,
            resolveCursorRenderMode(
                cursorVisible = true,
                enabled = true,
                isFocused = true,
                cursorBlinkVisible = false,
                cursorStyle = TerminalCursorStyle.UNDERLINE,
            ),
        )
        assertEquals(
            CursorRenderMode.UNDERLINE,
            resolveCursorRenderMode(
                cursorVisible = true,
                enabled = true,
                isFocused = false,
                cursorBlinkVisible = false,
                cursorStyle = TerminalCursorStyle.UNDERLINE,
            ),
        )

        assertEquals(
            CursorRenderMode.BEAM,
            resolveCursorRenderMode(
                cursorVisible = true,
                enabled = true,
                isFocused = true,
                cursorBlinkVisible = true,
                cursorStyle = TerminalCursorStyle.BEAM,
            ),
        )
        assertEquals(
            CursorRenderMode.HIDDEN,
            resolveCursorRenderMode(
                cursorVisible = true,
                enabled = true,
                isFocused = true,
                cursorBlinkVisible = false,
                cursorStyle = TerminalCursorStyle.BEAM,
            ),
        )
        assertEquals(
            CursorRenderMode.BEAM,
            resolveCursorRenderMode(
                cursorVisible = true,
                enabled = true,
                isFocused = false,
                cursorBlinkVisible = false,
                cursorStyle = TerminalCursorStyle.BEAM,
            ),
        )
    }

    @Test
    fun `resolveCursorRenderMode hides cursor when cursorVisible or enabled is false`() {
        for (style in TerminalCursorStyle.entries) {
            assertEquals(
                CursorRenderMode.HIDDEN,
                resolveCursorRenderMode(
                    cursorVisible = false,
                    enabled = true,
                    isFocused = true,
                    cursorBlinkVisible = true,
                    cursorStyle = style,
                ),
            )
            assertEquals(
                CursorRenderMode.HIDDEN,
                resolveCursorRenderMode(
                    cursorVisible = true,
                    enabled = false,
                    isFocused = true,
                    cursorBlinkVisible = true,
                    cursorStyle = style,
                ),
            )
        }
    }
}
