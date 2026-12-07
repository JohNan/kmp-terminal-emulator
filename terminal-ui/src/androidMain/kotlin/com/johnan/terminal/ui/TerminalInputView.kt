package com.johnan.terminal.ui

import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.text.InputType
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import com.johnan.terminal.core.ArrowDirection

internal fun resolveTerminalInputType(enableImeComposing: Boolean): Int =
    if (enableImeComposing) {
        InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    } else {
        InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    }

internal fun resolveTerminalImeOptions(sdkInt: Int = Build.VERSION.SDK_INT): Int {
    var options =
        EditorInfo.IME_ACTION_NONE or
            EditorInfo.IME_FLAG_NO_FULLSCREEN or
            EditorInfo.IME_FLAG_NO_EXTRACT_UI
    if (sdkInt >= Build.VERSION_CODES.O) {
        options = options or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
    }
    return options
}

/**
 * Native Android View managing [InputConnection] and soft keyboard interactions.
 */
class TerminalInputView(
    context: Context
) : View(context) {
    var onInput: ((String) -> Unit)? = null
    var onArrowKey: ((ArrowDirection, Boolean) -> Unit)? = null
    var onLog: ((String) -> Unit)? = null
    var onComposingTextChange: ((String) -> Unit)? = null
    var suppressSoftKeyboardForMouse: Boolean = true
    var kittyKeyboardFlags: Int = 0
    var enableImeComposing: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (activeComposingText.isNotEmpty()) {
                activeComposingText = ""
                onComposingTextChange?.invoke("")
            }
            if (isAttachedToWindow) {
                val imm =
                    context.getSystemService(
                        Context.INPUT_METHOD_SERVICE,
                    ) as? InputMethodManager
                imm?.restartInput(this)
            }
        }
    private var lastTouchWasMouse: Boolean = false
    private var activeComposingText: String = ""

    init {
        isFocusable = true
        isFocusableInTouchMode = true
    }

    fun showKeyboard() {
        post {
            requestFocus()
            val imm =
                context.getSystemService(
                    Context.INPUT_METHOD_SERVICE,
                ) as? InputMethodManager
            imm?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun focusOnly() {
        post {
            requestFocus()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        lastTouchWasMouse =
            (event.pointerCount > 0 && event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE) ||
            event.isFromSource(InputDevice.SOURCE_MOUSE)
        val handled = super.onTouchEvent(event)
        if (event.action == MotionEvent.ACTION_UP) {
            performClick()
        }
        onLog?.invoke("onTouchEvent: action=${event.action}, x=${event.x}, y=${event.y}")
        return handled
    }

    override fun performClick(): Boolean {
        super.performClick()
        if (suppressSoftKeyboardForMouse && lastTouchWasMouse) {
            requestFocus()
        } else {
            showKeyboard()
        }
        return true
    }

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onFocusChanged(
        gainFocus: Boolean,
        direction: Int,
        previouslyFocusedRect: Rect?,
    ) {
        onLog?.invoke("onFocusChanged: gainFocus=$gainFocus, direction=$direction")
        if (!gainFocus && activeComposingText.isNotEmpty()) {
            activeComposingText = ""
            onComposingTextChange?.invoke("")
        }
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = resolveTerminalInputType(enableImeComposing)
        outAttrs.initialCapsMode = 0
        outAttrs.imeOptions = resolveTerminalImeOptions()

        return object : BaseInputConnection(this, false) {
            override fun getCursorCapsMode(reqModes: Int): Int = 0

            override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
                activeComposingText = text?.toString() ?: ""
                onComposingTextChange?.invoke(activeComposingText)
                return true
            }

            override fun finishComposingText(): Boolean {
                if (activeComposingText.isNotEmpty()) {
                    onInput?.invoke(activeComposingText.replace("\n", "\r"))
                    activeComposingText = ""
                    onComposingTextChange?.invoke("")
                }
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                if (beforeLength > 0) {
                    if (activeComposingText.isNotEmpty()) {
                        val toDrop = minOf(beforeLength, activeComposingText.length)
                        val remainingDeletes = beforeLength - toDrop
                        activeComposingText = activeComposingText.dropLast(toDrop)
                        onComposingTextChange?.invoke(activeComposingText)
                        if (remainingDeletes > 0) {
                            onInput?.invoke(DELETE_CHAR.repeat(remainingDeletes))
                        }
                    } else {
                        onInput?.invoke(DELETE_CHAR.repeat(beforeLength))
                    }
                    return true
                }
                return super.deleteSurroundingText(beforeLength, afterLength)
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    if (event.keyCode == KeyEvent.KEYCODE_DEL) {
                        if (activeComposingText.isNotEmpty()) {
                            activeComposingText = activeComposingText.dropLast(1)
                            onComposingTextChange?.invoke(activeComposingText)
                        } else {
                            onInput?.invoke(DELETE_CHAR)
                        }
                        return true
                    } else if (event.keyCode == KeyEvent.KEYCODE_ENTER) {
                        if (activeComposingText.isNotEmpty()) {
                            onInput?.invoke(activeComposingText.replace("\n", "\r"))
                            activeComposingText = ""
                            onComposingTextChange?.invoke("")
                        }
                        onInput?.invoke("\r")
                        return true
                    }
                }
                return super.sendKeyEvent(event)
            }

            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                activeComposingText = ""
                onComposingTextChange?.invoke("")
                if (!text.isNullOrEmpty()) {
                    val normalized = text.toString().replace("\n", "\r")
                    onInput?.invoke(normalized)
                }
                return true
            }

            override fun performEditorAction(editorAction: Int): Boolean {
                if (activeComposingText.isNotEmpty()) {
                    onInput?.invoke(activeComposingText.replace("\n", "\r"))
                    activeComposingText = ""
                    onComposingTextChange?.invoke("")
                }
                onInput?.invoke("\r")
                return true
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (event == null) return super.onKeyDown(keyCode, event)

        var handled = handleAndroidHardwareKeyEvent(event, onInput, onArrowKey, kittyKeyboardFlags)

        if (!handled && event.action == KeyEvent.ACTION_DOWN) {
            val unicodeChar = event.unicodeChar
            if (shouldEmitFallbackUnicodeChar(
                    isCtrl = event.isCtrlPressed,
                    isMeta = event.isMetaPressed,
                    isAlt = event.isAltPressed,
                    isAltGrComposed = event.isAltGrComposed(),
                    unicodeChar = unicodeChar,
                )
            ) {
                onInput?.invoke(unicodeChar.toChar().toString())
                handled = true
            }
        }

        return if (handled) true else super.onKeyDown(keyCode, event)
    }
}
