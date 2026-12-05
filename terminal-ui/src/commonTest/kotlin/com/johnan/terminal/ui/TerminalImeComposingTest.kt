package com.johnan.terminal.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TerminalImeComposingTest {
    @Test
    fun `processComposeImeChange retains composing text and suppresses PTY commit`() {
        val start = processComposeImeChange(
            oldValue = TextFieldValue(""),
            newValue = TextFieldValue("ni", selection = TextRange(2), composition = TextRange(0, 2)),
        )
        assertEquals("ni", start.composingText)
        assertNull(start.committedInput)
        assertEquals("ni", start.nextValue.text)
        assertEquals(TextRange(0, 2), start.nextValue.composition)

        val update = processComposeImeChange(
            oldValue = start.nextValue,
            newValue = TextFieldValue("に", selection = TextRange(1), composition = TextRange(0, 1)),
        )
        assertEquals("に", update.composingText)
        assertNull(update.committedInput)
        assertEquals(TextRange(0, 1), update.nextValue.composition)

        val collapsed = processComposeImeChange(
            oldValue = TextFieldValue(""),
            newValue = TextFieldValue("あ", selection = TextRange(1), composition = TextRange(1, 1)),
        )
        assertEquals("あ", collapsed.composingText)
        assertNull(collapsed.committedInput)
    }

    @Test
    fun `processComposeImeChange handles cancellation, identical commit, and conversion`() {
        val composing = TextFieldValue("にほん", selection = TextRange(3), composition = TextRange(0, 3))

        val cancelled = processComposeImeChange(
            oldValue = composing,
            newValue = TextFieldValue("", selection = TextRange(0), composition = null),
        )
        assertNull(cancelled.committedInput)
        assertEquals("", cancelled.composingText)
        assertEquals("", cancelled.nextValue.text)

        val identicalCommit = processComposeImeChange(
            oldValue = TextFieldValue("か", selection = TextRange(1), composition = TextRange(0, 1)),
            newValue = TextFieldValue("か", selection = TextRange(1), composition = null),
        )
        assertEquals("か", identicalCommit.committedInput)
        assertEquals("", identicalCommit.composingText)
        assertEquals("", identicalCommit.nextValue.text)

        val convertedCommit = processComposeImeChange(
            oldValue = composing,
            newValue = TextFieldValue("日本", selection = TextRange(2), composition = null),
        )
        assertEquals("日本", convertedCommit.committedInput)
        assertEquals("", convertedCommit.composingText)
        assertEquals("", convertedCommit.nextValue.text)
    }

    @Test
    fun `processComposeImeChange handles direct input and backspace`() {
        val typed = processComposeImeChange(
            oldValue = TextFieldValue(""),
            newValue = TextFieldValue("a", selection = TextRange(1)),
        )
        assertEquals("a", typed.committedInput)
        assertEquals("", typed.composingText)
        assertEquals("", typed.nextValue.text)

        val prefixed = processComposeImeChange(
            oldValue = TextFieldValue("a"),
            newValue = TextFieldValue("ab"),
        )
        assertEquals("b", prefixed.committedInput)
        assertEquals("", prefixed.nextValue.text)

        val backspace = processComposeImeChange(
            oldValue = TextFieldValue(" "),
            newValue = TextFieldValue(""),
        )
        assertEquals(DELETE_CHAR, backspace.committedInput)
        assertEquals("", backspace.composingText)
        assertEquals("", backspace.nextValue.text)
    }

    @Test
    fun `processWasmImeChange handles sentinel, composition, and space trimming`() {
        val sentinel = TextFieldValue(" ", selection = TextRange(1))

        val direct = processWasmImeChange(
            oldValue = sentinel,
            newValue = TextFieldValue(" x", selection = TextRange(2)),
        )
        assertEquals("x", direct.committedInput)
        assertEquals("", direct.composingText)
        assertEquals(sentinel, direct.nextValue)

        val trimmed = processWasmImeChange(
            oldValue = sentinel,
            newValue = TextFieldValue(" hi ", selection = TextRange(3)),
        )
        assertEquals("hi", trimmed.committedInput)
        assertEquals(sentinel, trimmed.nextValue)

        val backspace = processWasmImeChange(
            oldValue = sentinel,
            newValue = TextFieldValue("", selection = TextRange(0)),
        )
        assertEquals(DELETE_CHAR, backspace.committedInput)
        assertEquals(sentinel, backspace.nextValue)

        val composing = processWasmImeChange(
            oldValue = sentinel,
            newValue = TextFieldValue(" に", selection = TextRange(2), composition = TextRange(1, 2)),
        )
        assertNull(composing.committedInput)
        assertEquals("に", composing.composingText)
        assertEquals(TextRange(1, 2), composing.nextValue.composition)

        val cancelled = processWasmImeChange(
            oldValue = composing.nextValue,
            newValue = sentinel,
        )
        assertNull(cancelled.committedInput)
        assertEquals("", cancelled.composingText)
        assertEquals(sentinel, cancelled.nextValue)

        val committed = processWasmImeChange(
            oldValue = composing.nextValue,
            newValue = TextFieldValue(" 日", selection = TextRange(2), composition = null),
        )
        assertEquals("日", committed.committedInput)
        assertEquals("", committed.composingText)
        assertEquals(sentinel, committed.nextValue)
    }
}
