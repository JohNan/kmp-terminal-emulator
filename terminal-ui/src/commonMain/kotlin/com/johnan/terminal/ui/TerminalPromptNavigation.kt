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
    ZOOM_IN,
    ZOOM_OUT,
    ZOOM_RESET,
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
    enableZoomShortcuts: Boolean = false,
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
        enableZoomShortcuts && !isAlt && ((isCtrl && !isMeta) || (isMeta && !isCtrl)) ->
            when (key) {
                Key.Equals, Key.Plus, Key.NumPadAdd -> TerminalShortcut.ZOOM_IN
                Key.Minus, Key.NumPadSubtract -> TerminalShortcut.ZOOM_OUT
                Key.Zero, Key.NumPad0 -> TerminalShortcut.ZOOM_RESET
                else -> null
            }
        else -> null
    }

/**
 * Steps font size in sp by [deltaSp] and clamps to [[minSp], [maxSp]].
 */
fun stepFontSizeSp(
    currentSp: Float,
    deltaSp: Float,
    minSp: Float = 8f,
    maxSp: Float = 32f,
): Float {
    val low = minOf(minSp, maxSp)
    val high = maxOf(minSp, maxSp)
    if (!currentSp.isFinite()) return low
    if (!deltaSp.isFinite()) return currentSp.coerceIn(low, high)
    return (currentSp + deltaSp).coerceIn(low, high)
}

/**
 * Scales [baseSp] by [zoomFactor], quantizes to the nearest [stepSp], and clamps to [[minSp], [maxSp]].
 */
fun calculatePinchedFontSizeSp(
    baseSp: Float,
    zoomFactor: Float,
    minSp: Float = 8f,
    maxSp: Float = 32f,
    stepSp: Float = 0.5f,
): Float {
    val low = minOf(minSp, maxSp)
    val high = maxOf(minSp, maxSp)
    if (!baseSp.isFinite()) return low
    if (!zoomFactor.isFinite() || zoomFactor <= 0f) return baseSp.coerceIn(low, high)
    val raw = baseSp * zoomFactor
    val quantized = if (stepSp.isFinite() && stepSp > 0f) {
        (raw / stepSp).roundToInt() * stepSp
    } else {
        raw
    }
    return quantized.coerceIn(low, high)
}
