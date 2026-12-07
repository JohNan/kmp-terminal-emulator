package com.johnan.terminal.ui

import android.os.Build
import android.text.InputType
import android.view.inputmethod.EditorInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class TerminalInputViewTest {
    @Test
    fun `resolveTerminalInputType disables predictions by default`() {
        val inputType = resolveTerminalInputType(enableImeComposing = false)

        assertEquals(
            InputType.TYPE_CLASS_TEXT,
            inputType and InputType.TYPE_MASK_CLASS,
        )
        assertEquals(
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            inputType and InputType.TYPE_MASK_VARIATION,
        )
        assertNotEquals(
            0,
            inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
        )
    }

    @Test
    fun `resolveTerminalInputType allows IME composing when opted in`() {
        val inputType = resolveTerminalInputType(enableImeComposing = true)

        assertEquals(
            InputType.TYPE_CLASS_TEXT,
            inputType and InputType.TYPE_MASK_CLASS,
        )
        assertEquals(
            InputType.TYPE_TEXT_VARIATION_NORMAL,
            inputType and InputType.TYPE_MASK_VARIATION,
        )
        assertNotEquals(
            0,
            inputType and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
        )
    }

    @Test
    fun `resolveTerminalImeOptions adds no personalized learning on API 26 plus`() {
        val imeOptions = resolveTerminalImeOptions(sdkInt = Build.VERSION_CODES.O)

        assertEquals(
            EditorInfo.IME_ACTION_NONE,
            imeOptions and EditorInfo.IME_MASK_ACTION,
        )
        assertNotEquals(0, imeOptions and EditorInfo.IME_FLAG_NO_FULLSCREEN)
        assertNotEquals(0, imeOptions and EditorInfo.IME_FLAG_NO_EXTRACT_UI)
        assertNotEquals(0, imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
    }

    @Test
    fun `resolveTerminalImeOptions omits no personalized learning before API 26`() {
        val imeOptions = resolveTerminalImeOptions(sdkInt = Build.VERSION_CODES.N)

        assertEquals(
            EditorInfo.IME_ACTION_NONE,
            imeOptions and EditorInfo.IME_MASK_ACTION,
        )
        assertNotEquals(0, imeOptions and EditorInfo.IME_FLAG_NO_FULLSCREEN)
        assertNotEquals(0, imeOptions and EditorInfo.IME_FLAG_NO_EXTRACT_UI)
        assertEquals(0, imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
    }
}
