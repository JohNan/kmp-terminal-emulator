package com.johnan.terminal.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

internal data class ImeTextUpdate(
    val nextValue: TextFieldValue,
    val committedInput: String?,
    val composingText: String,
)

/**
 * Processes Compose [TextFieldValue] changes while preserving active IME composition spans.
 */
internal fun processComposeImeChange(
    oldValue: TextFieldValue,
    newValue: TextFieldValue,
): ImeTextUpdate {
    val comp = newValue.composition
    if (comp != null) {
        val len = newValue.text.length
        val start = minOf(comp.start, comp.end).coerceIn(0, len)
        val end = maxOf(comp.start, comp.end).coerceIn(0, len)
        val extracted = newValue.text.substring(start, end)
        val composingText =
            if (extracted.isEmpty() && newValue.text.isNotEmpty() && oldValue.text.isEmpty()) {
                newValue.text
            } else {
                extracted
            }
        return ImeTextUpdate(
            nextValue = newValue,
            committedInput = null,
            composingText = composingText,
        )
    }

    val resetValue = TextFieldValue("")
    if (oldValue.composition != null) {
        val committed = newValue.text.ifEmpty { null }
        return ImeTextUpdate(
            nextValue = resetValue,
            committedInput = committed,
            composingText = "",
        )
    }

    val oldText = oldValue.text
    val newText = newValue.text
    val committed = when {
        newText.length > oldText.length -> {
            if (oldText.isNotEmpty() && newText.startsWith(oldText)) {
                newText.substring(oldText.length)
            } else {
                newText
            }
        }
        newText.length < oldText.length -> DELETE_CHAR
        newText.isNotEmpty() -> newText
        else -> null
    }
    return ImeTextUpdate(
        nextValue = resetValue,
        committedInput = committed,
        composingText = "",
    )
}

/**
 * Processes WasmJs [TextFieldValue] changes around the single-space backspace sentinel.
 */
internal fun processWasmImeChange(
    oldValue: TextFieldValue,
    newValue: TextFieldValue,
): ImeTextUpdate {
    val sentinelValue = TextFieldValue(" ", selection = TextRange(1))
    val comp = newValue.composition
    if (comp != null) {
        val len = newValue.text.length
        val start = minOf(comp.start, comp.end).coerceIn(0, len)
        val end = maxOf(comp.start, comp.end).coerceIn(0, len)
        val composingText =
            if (start < end) {
                newValue.text.substring(start, end)
            } else {
                stripWasmSentinel(newValue.text)
            }
        return ImeTextUpdate(
            nextValue = newValue,
            committedInput = null,
            composingText = composingText,
        )
    }

    val newText = newValue.text
    val oldSentinel = " "
    if (oldValue.composition != null) {
        if (newText.isEmpty() || newText == oldSentinel) {
            return ImeTextUpdate(
                nextValue = sentinelValue,
                committedInput = null,
                composingText = "",
            )
        }
        val added = extractWasmAddedText(newText, oldSentinel)
        return ImeTextUpdate(
            nextValue = sentinelValue,
            committedInput = added.ifEmpty { null },
            composingText = "",
        )
    }

    val committed = when {
        newText.length > oldSentinel.length -> extractWasmAddedText(newText, oldSentinel)
        newText.length < oldSentinel.length -> DELETE_CHAR
        newText != oldSentinel -> newText
        else -> null
    }
    return ImeTextUpdate(
        nextValue = sentinelValue,
        committedInput = committed,
        composingText = "",
    )
}

private fun extractWasmAddedText(
    newText: String,
    sentinel: String,
): String {
    var added = when {
        newText.startsWith(sentinel) -> newText.substring(sentinel.length)
        newText.endsWith(sentinel) -> newText.substring(0, newText.length - sentinel.length)
        else -> newText
    }
    if (added.length > 1 && added.endsWith(" ") && added.trim().isNotEmpty()) {
        added = added.substring(0, added.length - 1)
    }
    return added
}

private fun stripWasmSentinel(text: String): String {
    if (text == " ") return ""
    return extractWasmAddedText(text, " ")
}
