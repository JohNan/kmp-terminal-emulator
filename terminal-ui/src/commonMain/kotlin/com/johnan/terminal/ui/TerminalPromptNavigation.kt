package com.johnan.terminal.ui

import androidx.compose.ui.input.key.Key
import com.johnan.terminal.core.PromptMark
import com.johnan.terminal.core.PromptMarkType
import kotlin.math.roundToInt

/**
 * Host-accessible actions for OSC 133 semantic prompt navigation and command output extraction.
 */
data class TerminalPromptActions(
    val jumpToPreviousPrompt: () -> Boolean,
    val jumpToNextPrompt: () -> Boolean,
    val copyLastCommandOutput: () -> String?,
)

/**
 * High-level terminal UI shortcuts intercepted before hardware key forwarding.
 */
enum class TerminalShortcut {
    OPEN_SEARCH,
    JUMP_PREVIOUS_PROMPT,
    JUMP_NEXT_PROMPT,
}

/**
 * Finds the nearest `PROMPT_START` absolute line strictly above [fromAbsLine], or `null` if none exists.
 */
fun findPreviousPromptLine(
    promptMarks: List<PromptMark>,
    fromAbsLine: Int,
): Int? {
    var best: Int? = null
    for (i in promptMarks.indices) {
        val mark = promptMarks[i]
        if (mark.type == PromptMarkType.PROMPT_START && mark.absLine < fromAbsLine) {
            if (best == null || mark.absLine > best) {
                best = mark.absLine
            }
        }
    }
    return best
}

/**
 * Finds the nearest `PROMPT_START` absolute line strictly below [fromAbsLine], or `null` if none exists.
 */
fun findNextPromptLine(
    promptMarks: List<PromptMark>,
    fromAbsLine: Int,
): Int? {
    var best: Int? = null
    for (i in promptMarks.indices) {
        val mark = promptMarks[i]
        if (mark.type == PromptMarkType.PROMPT_START && mark.absLine > fromAbsLine) {
            if (best == null || mark.absLine < best) {
                best = mark.absLine
            }
        }
    }
    return best
}

/**
 * Resolves the 0-based absolute terminal line at the top of the current scroll viewport.
 */
fun currentViewportTopLine(
    scrollValuePx: Int,
    cellHeight: Float,
): Int {
    if (cellHeight <= 0f) return 0
    return (scrollValuePx / cellHeight).roundToInt().coerceAtLeast(0)
}

/**
 * Computes the clamped scroll target in pixels for jumping to [targetAbsLine].
 */
fun calculatePromptScrollTargetPx(
    targetAbsLine: Int,
    cellHeight: Float,
    maxScroll: Int,
): Int {
    if (cellHeight <= 0f) return 0
    return (targetAbsLine * cellHeight).roundToInt().coerceIn(0, maxScroll.coerceAtLeast(0))
}

/**
 * Resolves a hardware keyboard chord into a [TerminalShortcut] if enabled and matching, or `null` to pass through.
 */
fun resolveTerminalShortcut(
    key: Key,
    isCtrl: Boolean,
    isShift: Boolean,
    isAlt: Boolean,
    isMeta: Boolean,
    hasSearchHandler: Boolean,
    hasPromptMarks: Boolean,
): TerminalShortcut? =
    when {
        hasSearchHandler &&
            key == Key.F &&
            !isAlt &&
            ((isCtrl && !isMeta) || (isMeta && !isCtrl && !isShift)) ->
            TerminalShortcut.OPEN_SEARCH
        hasPromptMarks && isCtrl && isShift && !isAlt && !isMeta && key == Key.DirectionUp ->
            TerminalShortcut.JUMP_PREVIOUS_PROMPT
        hasPromptMarks && isCtrl && isShift && !isAlt && !isMeta && key == Key.DirectionDown ->
            TerminalShortcut.JUMP_NEXT_PROMPT
        else -> null
    }
