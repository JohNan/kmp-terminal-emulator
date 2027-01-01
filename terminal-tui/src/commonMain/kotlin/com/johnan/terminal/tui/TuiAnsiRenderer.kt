package com.johnan.terminal.tui

import com.johnan.terminal.core.Base64Codec
import com.johnan.terminal.core.CursorShape
import com.johnan.terminal.core.KITTY_PLACEHOLDER_CODEPOINT
import com.johnan.terminal.core.KittyUnicodePlaceholders
import com.johnan.terminal.core.TerminalImage
import com.johnan.terminal.core.TerminalImagePlacement
import com.johnan.terminal.core.UnderlineStyle
import com.johnan.terminal.core.UnicodeWidth

/**
 * Low-allocation differential ANSI renderer converting [TuiSurface] states
 * into minimal ANSI escape sequences with TrueColor and synchronized updates.
 */
class TuiAnsiRenderer {
    private var previousSurface: TuiSurface? = null
    private var previousCursorShape: CursorShape? = null
    private val transmittedImages = LinkedHashMap<Int, Long>()
    private val transmittedVirtualPlacements = LinkedHashMap<Long, TerminalImagePlacement>()
    private val activePlacementScratch = LinkedHashMap<Long, TerminalImagePlacement>()
    private val sb = StringBuilder(16384)

    /**
     * Resets internal differential state, forcing full redraw on next [render] call.
     */
    fun reset() {
        previousSurface = null
        previousCursorShape = null
        transmittedImages.clear()
        transmittedVirtualPlacements.clear()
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
            transmittedImages.clear()
            transmittedVirtualPlacements.clear()
        }
        appendKittyGraphicsUpdates(sb, surface)

        val prev = previousSurface!!
        val rows = surface.rows
        val cols = surface.cols
        val curChars = surface.chars
        val curCp = surface.codepoints
        val curExtra = surface.extraClusterArray
        val curFg = surface.fgRgbArray
        val curBg = surface.bgRgbArray
        val curStyle = surface.styleArray
        val curUl = surface.underlineRgbArray
        val curLink = surface.hyperlinkArray
        val curKitty = surface.kittyPlaceholderInfoArray
        val prevChars = prev.chars
        val prevCp = prev.codepoints
        val prevExtra = prev.extraClusterArray
        val prevFg = prev.fgRgbArray
        val prevBg = prev.bgRgbArray
        val prevStyle = prev.styleArray
        val prevUl = prev.underlineRgbArray
        val prevLink = prev.hyperlinkArray
        val prevKitty = prev.kittyPlaceholderInfoArray

        var currentFg = UNSET_COLOR
        var currentBg = UNSET_COLOR
        var currentStyle = -1
        var currentUlRgb = UNSET_COLOR
        var currentHyperlink: String? = null
        var lastCursorRow = -1
        var lastCursorCol = -1

        for (r in 0 until rows) {
            var idx = r * cols
            for (c in 0 until cols) {
                val cellIdx = idx++
                val char = curChars[cellIdx]
                val cp = curCp[cellIdx]
                val extra = curExtra[cellIdx]
                val fg = curFg[cellIdx]
                val bg = curBg[cellIdx]
                val style = curStyle[cellIdx]
                val ulRgb = curUl[cellIdx]
                val link = curLink[cellIdx]
                val placeholderInfo = curKitty[cellIdx]

                val changed = isFull ||
                    char != prevChars[cellIdx] ||
                    cp != prevCp[cellIdx] ||
                    (extra !== prevExtra[cellIdx] && extra != prevExtra[cellIdx]) ||
                    fg != prevFg[cellIdx] ||
                    bg != prevBg[cellIdx] ||
                    style != prevStyle[cellIdx] ||
                    ulRgb != prevUl[cellIdx] ||
                    (link !== prevLink[cellIdx] && link != prevLink[cellIdx]) ||
                    placeholderInfo != prevKitty[cellIdx]

                if (changed) {
                    if (!isFull) {
                        prevChars[cellIdx] = char
                        prevCp[cellIdx] = cp
                        prevExtra[cellIdx] = extra
                        prevFg[cellIdx] = fg
                        prevBg[cellIdx] = bg
                        prevStyle[cellIdx] = style
                        prevUl[cellIdx] = ulRgb
                        prevLink[cellIdx] = link
                        prevKitty[cellIdx] = placeholderInfo
                    }
                    if (cp == 0) continue
                    if (r != lastCursorRow || c != lastCursorCol) {
                        if (currentHyperlink != null) {
                            sb.append("\u001b]8;;\u001b\\")
                            currentHyperlink = null
                        }
                        appendCursorPos(sb, r + 1, c + 1)
                        lastCursorRow = r
                        lastCursorCol = c
                    }

                    if (link !== currentHyperlink && link != currentHyperlink) {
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
                    if (cp == KITTY_PLACEHOLDER_CODEPOINT && placeholderInfo != 0) {
                        appendPlaceholderDiacritics(sb, placeholderInfo)
                    }
                    if (extra != null) {
                        sb.append(extra)
                    }
                    val advance = if (c + 1 < cols && curCp[cellIdx + 1] == 0) 2 else 1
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
        appendCursorPos(sb, surface.cursorRow + 1, surface.cursorCol + 1)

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

        if (isFull) {
            prev.copyFrom(surface)
        } else {
            if (prev.kittyImages.isNotEmpty() || surface.kittyImages.isNotEmpty()) {
                prev.kittyImages.clear()
                if (surface.kittyImages.isNotEmpty()) {
                    prev.kittyImages.putAll(surface.kittyImages)
                }
            }
            if (prev.kittyVirtualPlacements.isNotEmpty() || surface.kittyVirtualPlacements.isNotEmpty()) {
                prev.kittyVirtualPlacements.clear()
                if (surface.kittyVirtualPlacements.isNotEmpty()) {
                    prev.kittyVirtualPlacements.addAll(surface.kittyVirtualPlacements)
                }
            }
            prev.cursorRow = surface.cursorRow
            prev.cursorCol = surface.cursorCol
            prev.cursorVisible = surface.cursorVisible
            prev.cursorShape = surface.cursorShape
        }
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
                appendTrueColorSgr(sb, "58;2;", ulRgb)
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
            appendTrueColorSgr(sb, "58;2;", ulRgb)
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

    private fun appendCursorPos(sb: StringBuilder, row1: Int, col1: Int) {
        sb.append("\u001b[")
        if (row1 in 0..255) sb.append(BYTE_STRINGS[row1]) else sb.append(row1)
        sb.append(';')
        if (col1 in 0..255) sb.append(BYTE_STRINGS[col1]) else sb.append(col1)
        sb.append('H')
    }

    private fun appendColorSgr(sb: StringBuilder, rgb: Int, isBackground: Boolean) {
        if (rgb < 0) {
            sb.append(if (isBackground) "49" else "39")
        } else {
            appendTrueColorSgr(sb, if (isBackground) "48;2;" else "38;2;", rgb)
        }
    }

    private fun appendTrueColorSgr(sb: StringBuilder, prefix: String, rgb: Int) {
        sb.append(prefix)
            .append(BYTE_STRINGS[(rgb shr 16) and 0xFF])
            .append(';')
            .append(BYTE_STRINGS[(rgb shr 8) and 0xFF])
            .append(';')
            .append(BYTE_STRINGS[rgb and 0xFF])
    }

    private fun packPlacementKey(imageId: Int, placementId: Int): Long =
        (imageId.toLong() shl 32) or (placementId.toLong() and 0xFFFF_FFFFL)

    private fun appendKittyGraphicsUpdates(sb: StringBuilder, surface: TuiSurface) {
        val activeImages = surface.kittyImages
        val activePlacements = surface.kittyVirtualPlacements
        if (activeImages.isEmpty() &&
            activePlacements.isEmpty() &&
            transmittedImages.isEmpty() &&
            transmittedVirtualPlacements.isEmpty()
        ) {
            return
        }

        val activePlacementMap: Map<Long, TerminalImagePlacement>
        if (activePlacements.isEmpty()) {
            activePlacementMap = emptyMap()
        } else {
            activePlacementScratch.clear()
            for (i in 0 until activePlacements.size) {
                val p = activePlacements[i]
                activePlacementScratch[packPlacementKey(p.imageId, p.placementId)] = p
            }
            activePlacementMap = activePlacementScratch
        }

        // a) Delete virtual placements no longer present on surface
        if (transmittedVirtualPlacements.isNotEmpty()) {
            var deletedKeys: ArrayList<Long>? = null
            for (key in transmittedVirtualPlacements.keys) {
                if (key !in activePlacementMap) {
                    if (deletedKeys == null) deletedKeys = ArrayList()
                    deletedKeys.add(key)
                }
            }
            if (deletedKeys != null) {
                for (i in 0 until deletedKeys.size) {
                    val key = deletedKeys[i]
                    if (transmittedVirtualPlacements.remove(key) == null) continue
                    val imageId = (key ushr 32).toInt()
                    val placementId = key.toInt()
                    sb.append("\u001b_Ga=d,d=i,q=2,i=").append(imageId)
                    if (placementId > 0) {
                        sb.append(",p=").append(placementId)
                    }
                    sb.append("\u001b\\")
                    if (placementId == 0) {
                        val iter = transmittedVirtualPlacements.keys.iterator()
                        while (iter.hasNext()) {
                            if ((iter.next() ushr 32).toInt() == imageId) {
                                iter.remove()
                            }
                        }
                    }
                }
            }
        }

        // b) Delete images no longer present on surface
        if (transmittedImages.isNotEmpty()) {
            val imgIter = transmittedImages.entries.iterator()
            while (imgIter.hasNext()) {
                val entry = imgIter.next()
                val id = entry.key
                if (id !in activeImages) {
                    sb.append("\u001b_Ga=d,d=I,q=2,i=").append(id).append("\u001b\\")
                    imgIter.remove()
                }
            }
        }

        // c) Transmit new or version-changed images
        for ((id, img) in activeImages) {
            if (transmittedImages[id] != img.version) {
                appendImageTransmission(sb, img)
                transmittedImages[id] = img.version
            }
        }

        // d) Emit new or changed virtual placements
        for ((key, p) in activePlacementMap) {
            if (transmittedVirtualPlacements[key] != p) {
                appendVirtualPlacement(sb, p)
                transmittedVirtualPlacements[key] = p
            }
        }

        if (activePlacementScratch.isNotEmpty()) {
            activePlacementScratch.clear()
        }
    }

    private fun appendImageTransmission(sb: StringBuilder, img: TerminalImage) {
        val pngBytes = img.encodedPngBytes
        val payloadBytes = pngBytes ?: img.rgbaBytes
        if (payloadBytes.isEmpty()) return

        var offset = 0
        var isFirst = true
        while (offset < payloadBytes.size) {
            val chunkBytes = minOf(KITTY_RAW_CHUNK_BYTES, payloadBytes.size - offset)
            val hasMore = offset + chunkBytes < payloadBytes.size
            sb.append("\u001b_Ga=t,q=2,i=").append(img.id)
            if (isFirst) {
                if (pngBytes != null) {
                    sb.append(",f=100")
                } else {
                    sb.append(",f=32,s=").append(img.widthPx).append(",v=").append(img.heightPx)
                }
                if (hasMore) {
                    sb.append(",m=1")
                }
            } else {
                sb.append(",m=").append(if (hasMore) 1 else 0)
            }
            sb.append(';')
            Base64Codec.appendEncoded(payloadBytes, sb, offset, chunkBytes)
            sb.append("\u001b\\")
            offset += chunkBytes
            isFirst = false
        }
    }

    private fun appendVirtualPlacement(sb: StringBuilder, p: TerminalImagePlacement) {
        sb.append("\u001b_Ga=p,U=1,q=2,i=").append(p.imageId)
        if (p.placementId > 0) {
            sb.append(",p=").append(p.placementId)
        }
        sb.append(",c=").append(p.cols).append(",r=").append(p.rows)
        if (p.srcX != 0) sb.append(",x=").append(p.srcX)
        if (p.srcY != 0) sb.append(",y=").append(p.srcY)
        if (p.srcWidth != 0) sb.append(",w=").append(p.srcWidth)
        if (p.srcHeight != 0) sb.append(",h=").append(p.srcHeight)
        if (p.zIndex != 0) sb.append(",z=").append(p.zIndex)
        sb.append("\u001b\\")
    }

    private fun appendPlaceholderDiacritics(sb: StringBuilder, placeholderInfo: Int) {
        val diagCount = KittyUnicodePlaceholders.getDiacriticCount(placeholderInfo)
        if (diagCount >= 1) {
            val rowCp = KittyUnicodePlaceholders.indexToDiacritic(
                KittyUnicodePlaceholders.getRowIndex(placeholderInfo),
            )
            if (rowCp > 0) UnicodeWidth.appendCodepoint(sb, rowCp)
        }
        if (diagCount >= 2) {
            val colCp = KittyUnicodePlaceholders.indexToDiacritic(
                KittyUnicodePlaceholders.getColIndex(placeholderInfo),
            )
            if (colCp > 0) UnicodeWidth.appendCodepoint(sb, colCp)
        }
        if (diagCount >= 3) {
            val msbCp = KittyUnicodePlaceholders.indexToDiacritic(
                KittyUnicodePlaceholders.getIdMsb(placeholderInfo),
            )
            if (msbCp > 0) UnicodeWidth.appendCodepoint(sb, msbCp)
        }
    }

    companion object {
        private const val STYLE_FLAGS_MASK = 0xFF
        private const val UNSET_COLOR = -2
        private const val KITTY_RAW_CHUNK_BYTES = 3072
        private val BYTE_STRINGS = Array(256) { it.toString() }
    }
}
