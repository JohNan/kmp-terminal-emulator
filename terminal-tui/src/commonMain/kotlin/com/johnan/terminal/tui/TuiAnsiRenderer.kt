package com.johnan.terminal.tui

import com.johnan.terminal.core.CursorShape
import com.johnan.terminal.core.UnderlineStyle

/**
 * Low-allocation differential ANSI renderer converting [TuiSurface] states
 * into minimal ANSI escape sequences with TrueColor and synchronized updates.
 */
class TuiAnsiRenderer {
    private var previousSurface: TuiSurface? = null
    private var previousCursorShape: CursorShape? = null
    private val sb = StringBuilder(16384)

    /**
     * Resets internal differential state, forcing full redraw on next [render] call.
     */
    fun reset() {
        previousSurface = null
        previousCursorShape = null
    }

    /**
     * Renders [surface] into an ANSI escape string.
     * Diffs cells against previous frame unless [forceFullRedraw] is true.
     */
    fun render(surface: TuiSurface, forceFullRedraw: Boolean = false): String {
        sb.setLength(0)
        sb.append("\u001b[?2026h")

        val dimensionsChanged = previousSurface == null ||
            previousSurface?.rows != surface.rows ||
            previousSurface?.cols != surface.cols
        val isFull = forceFullRedraw || dimensionsChanged

        if (dimensionsChanged) {
            previousSurface = TuiSurface(surface.rows, surface.cols)
        }
        if (isFull) {
            sb.append("\u001b[2J\u001b[H")
        }

        val prev = previousSurface!!
        var currentFg = UNSET_COLOR
        var currentBg = UNSET_COLOR
        var currentStyle = -1
        var currentUlRgb = UNSET_COLOR
        var currentHyperlink: String? = null
        var lastCursorRow = -1
        var lastCursorCol = -1

        for (r in 0 until surface.rows) {
            for (c in 0 until surface.cols) {
                val char = surface.getChar(r, c)
                val cp = surface.getCodepoint(r, c)
                val extra = surface.getExtraCluster(r, c)
                val fg = surface.getFgRgb(r, c)
                val bg = surface.getBgRgb(r, c)
                val style = surface.getStyle(r, c)
                val ulRgb = surface.getUnderlineRgb(r, c)
                val link = surface.getHyperlink(r, c)

                val changed = isFull ||
                    char != prev.getChar(r, c) ||
                    cp != prev.getCodepoint(r, c) ||
                    extra != prev.getExtraCluster(r, c) ||
                    fg != prev.getFgRgb(r, c) ||
                    bg != prev.getBgRgb(r, c) ||
                    style != prev.getStyle(r, c) ||
                    ulRgb != prev.getUnderlineRgb(r, c) ||
                    link != prev.getHyperlink(r, c)

                if (changed) {
                    if (cp == 0) continue
                    if (r != lastCursorRow || c != lastCursorCol) {
                        if (currentHyperlink != null) {
                            sb.append("\u001b]8;;\u001b\\")
                            currentHyperlink = null
                        }
                        sb.append("\u001b[").append(r + 1).append(';').append(c + 1).append('H')
                        lastCursorRow = r
                        lastCursorCol = c
                    }

                    if (link != currentHyperlink) {
                        sb.append("\u001b]8;;").append(link ?: "").append("\u001b\\")
                        currentHyperlink = link
                    }

                    if (fg != currentFg || bg != currentBg || style != currentStyle || ulRgb != currentUlRgb) {
                        appendSgr(
                            sb = sb,
                            fg = fg,
                            bg = bg,
                            style = style,
                            ulRgb = ulRgb,
                            prevFg = currentFg,
                            prevBg = currentBg,
                            prevStyle = currentStyle,
                            prevUlRgb = currentUlRgb,
                        )
                        currentFg = fg
                        currentBg = bg
                        currentStyle = style
                        currentUlRgb = ulRgb
                    }

                    if (cp <= 0xFFFF) {
                        sb.append(cp.toChar())
                    } else {
                        val high = ((cp - 0x10000) shr 10) + 0xD800
                        val low = ((cp - 0x10000) and 0x3FF) + 0xDC00
                        sb.append(high.toChar()).append(low.toChar())
                    }
                    if (extra != null) {
                        sb.append(extra)
                    }
                    val advance = if (c + 1 < surface.cols && surface.getCodepoint(r, c + 1) == 0) 2 else 1
                    lastCursorCol += advance
                }
            }
        }

        if (currentHyperlink != null) {
            sb.append("\u001b]8;;\u001b\\")
        }

        if (currentStyle != -1 || currentFg != UNSET_COLOR || currentBg != UNSET_COLOR || currentUlRgb != UNSET_COLOR) {
            sb.append("\u001b[0m")
        }

        // Position cursor (1-indexed)
        sb.append("\u001b[").append(surface.cursorRow + 1).append(';').append(surface.cursorCol + 1).append('H')

        // Cursor shape (DECSCUSR)
        if (isFull || surface.cursorShape != previousCursorShape) {
            when (surface.cursorShape) {
                CursorShape.BLOCK -> sb.append("\u001b[2 q")
                CursorShape.UNDERLINE -> sb.append("\u001b[4 q")
                CursorShape.BEAM -> sb.append("\u001b[6 q")
            }
            previousCursorShape = surface.cursorShape
        }

        // Cursor visibility
        if (surface.cursorVisible) {
            sb.append("\u001b[?25h")
        } else {
            sb.append("\u001b[?25l")
        }

        sb.append("\u001b[?2026l")

        prev.copyFrom(surface)
        return sb.toString()
    }

    private fun appendSgr(
        sb: StringBuilder,
        fg: Int,
        bg: Int,
        style: Int,
        ulRgb: Int,
        prevFg: Int,
        prevBg: Int,
        prevStyle: Int,
        prevUlRgb: Int,
    ) {
        val prevFlags = if (prevStyle == -1) 0 else (prevStyle and STYLE_FLAGS_MASK)
        val newFlags = style and STYLE_FLAGS_MASK
        val prevUlStyle = if (prevStyle == -1) UnderlineStyle.NONE else TuiCellStyle.getUnderlineStyle(prevStyle)
        val newUlStyle = TuiCellStyle.getUnderlineStyle(style)

        val needReset = prevStyle == -1 ||
            (prevFlags and newFlags.inv()) != 0 ||
            (prevUlStyle != UnderlineStyle.NONE && prevUlStyle != newUlStyle) ||
            (prevUlRgb >= 0 && ulRgb < 0)

        if (needReset) {
            sb.append("\u001b[0")
            if ((newFlags and TuiCellStyle.BOLD) != 0) sb.append(";1")
            if ((newFlags and TuiCellStyle.DIM) != 0) sb.append(";2")
            if ((newFlags and TuiCellStyle.ITALIC) != 0) sb.append(";3")
            appendUnderlineSgr(sb, newFlags, newUlStyle, leadingSemi = true)
            if ((newFlags and TuiCellStyle.BLINK) != 0) sb.append(";5")
            if ((newFlags and TuiCellStyle.REVERSE) != 0) sb.append(";7")
            if ((newFlags and TuiCellStyle.STRIKETHROUGH) != 0) sb.append(";9")
            if ((newFlags and TuiCellStyle.OVERLINE) != 0) sb.append(";53")

            sb.append(';')
            appendColorSgr(sb, fg, isBackground = false)
            sb.append(';')
            appendColorSgr(sb, bg, isBackground = true)

            if (ulRgb >= 0) {
                sb.append(';')
                appendTrueColorSgr(sb, 58, ulRgb)
            }
            sb.append('m')
            return
        }

        val startLen = sb.length
        sb.append("\u001b[")
        val paramStart = sb.length

        val addedFlags = newFlags and prevFlags.inv()
        if ((addedFlags and TuiCellStyle.BOLD) != 0) appendFlagParam(sb, paramStart, "1")
        if ((addedFlags and TuiCellStyle.DIM) != 0) appendFlagParam(sb, paramStart, "2")
        if ((addedFlags and TuiCellStyle.ITALIC) != 0) appendFlagParam(sb, paramStart, "3")
        if (prevUlStyle == UnderlineStyle.NONE &&
            (newUlStyle != UnderlineStyle.NONE || (addedFlags and TuiCellStyle.UNDERLINE) != 0)
        ) {
            if (sb.length > paramStart) sb.append(';')
            appendUnderlineSgr(sb, addedFlags, newUlStyle, leadingSemi = false)
        }
        if ((addedFlags and TuiCellStyle.BLINK) != 0) appendFlagParam(sb, paramStart, "5")
        if ((addedFlags and TuiCellStyle.REVERSE) != 0) appendFlagParam(sb, paramStart, "7")
        if ((addedFlags and TuiCellStyle.STRIKETHROUGH) != 0) appendFlagParam(sb, paramStart, "9")
        if ((addedFlags and TuiCellStyle.OVERLINE) != 0) appendFlagParam(sb, paramStart, "53")

        if (fg != prevFg) {
            if (sb.length > paramStart) sb.append(';')
            appendColorSgr(sb, fg, isBackground = false)
        }
        if (bg != prevBg) {
            if (sb.length > paramStart) sb.append(';')
            appendColorSgr(sb, bg, isBackground = true)
        }
        if (ulRgb != prevUlRgb && ulRgb >= 0) {
            if (sb.length > paramStart) sb.append(';')
            appendTrueColorSgr(sb, 58, ulRgb)
        }

        if (sb.length > paramStart) {
            sb.append('m')
        } else {
            sb.setLength(startLen)
        }
    }

    private fun appendFlagParam(sb: StringBuilder, paramStart: Int, code: String) {
        if (sb.length > paramStart) sb.append(';')
        sb.append(code)
    }

    private fun appendUnderlineSgr(
        sb: StringBuilder,
        flags: Int,
        ulStyle: UnderlineStyle,
        leadingSemi: Boolean,
    ) {
        if (ulStyle != UnderlineStyle.NONE) {
            if (leadingSemi) sb.append(';')
            if (ulStyle == UnderlineStyle.SINGLE) {
                sb.append('4')
            } else {
                sb.append("4:").append(ulStyle.ordinal)
            }
        } else if ((flags and TuiCellStyle.UNDERLINE) != 0) {
            if (leadingSemi) sb.append(';')
            sb.append('4')
        }
    }

    private fun appendColorSgr(sb: StringBuilder, rgb: Int, isBackground: Boolean) {
        if (rgb < 0) {
            sb.append(if (isBackground) "49" else "39")
        } else {
            appendTrueColorSgr(sb, if (isBackground) 48 else 38, rgb)
        }
    }

    private fun appendTrueColorSgr(sb: StringBuilder, sgrPrefix: Int, rgb: Int) {
        sb.append(sgrPrefix)
            .append(";2;")
            .append((rgb shr 16) and 0xFF)
            .append(';')
            .append((rgb shr 8) and 0xFF)
            .append(';')
            .append(rgb and 0xFF)
    }

    companion object {
        private const val STYLE_FLAGS_MASK = 0xFF
        private const val UNSET_COLOR = -2
    }
}
