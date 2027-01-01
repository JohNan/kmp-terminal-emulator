package com.johnan.terminal.tui

import com.johnan.terminal.core.CursorShape
import com.johnan.terminal.core.KITTY_PLACEHOLDER_CODEPOINT
import com.johnan.terminal.core.KittyUnicodePlaceholders
import com.johnan.terminal.core.TerminalCell
import com.johnan.terminal.core.TerminalColor
import com.johnan.terminal.core.TerminalImage
import com.johnan.terminal.core.TerminalImagePlacement
import com.johnan.terminal.core.TerminalPalette
import com.johnan.terminal.core.TerminalScreenState
import com.johnan.terminal.core.UnderlineStyle
import com.johnan.terminal.core.UnicodeWidth

/**
 * Text styling attributes for TUI cells bitwise-OR'd together.
 */
object TuiCellStyle {
    const val NONE = 0
    const val BOLD = 1 shl 0
    const val DIM = 1 shl 1
    const val ITALIC = 1 shl 2
    const val UNDERLINE = 1 shl 3
    const val BLINK = 1 shl 4
    const val REVERSE = 1 shl 5
    const val STRIKETHROUGH = 1 shl 6
    const val OVERLINE = 1 shl 7

    const val UNDERLINE_STYLE_SHIFT = 8
    const val UNDERLINE_STYLE_MASK = 0x7 shl 8

    private val UNDERLINE_STYLES = UnderlineStyle.entries.toTypedArray()

    fun withUnderlineStyle(style: Int, underlineStyle: UnderlineStyle): Int =
        (style and UNDERLINE_STYLE_MASK.inv()) or ((underlineStyle.ordinal and 0x7) shl UNDERLINE_STYLE_SHIFT)

    fun getUnderlineStyle(style: Int): UnderlineStyle {
        val ord = (style and UNDERLINE_STYLE_MASK) ushr UNDERLINE_STYLE_SHIFT
        val base = if (ord in UNDERLINE_STYLES.indices) {
            UNDERLINE_STYLES[ord]
        } else if ((style and UNDERLINE) != 0) {
            UnderlineStyle.SINGLE
        } else {
            UnderlineStyle.NONE
        }
        return if (base == UnderlineStyle.NONE && (style and UNDERLINE) != 0) {
            UnderlineStyle.SINGLE
        } else {
            base
        }
    }
}

private val PALETTE_256_RGB: IntArray = IntArray(256) { idx ->
    TerminalColor.toRgbInt(
        TerminalColor.buildPalette256(idx),
        palette = null,
        isDark = true,
        isBackground = false,
    )
}

/**
 * High-performance offscreen 2D terminal grid surface supporting box drawing,
 * text rendering, and differential blitting from [TerminalScreenState].
 */
class TuiSurface(
    val rows: Int,
    val cols: Int,
) {
    internal val totalCells = rows * cols
    internal val chars = CharArray(totalCells)
    internal val codepoints = IntArray(totalCells)
    internal val fgRgbArray = IntArray(totalCells)
    internal val bgRgbArray = IntArray(totalCells)
    internal val styleArray = IntArray(totalCells)
    internal val underlineRgbArray = IntArray(totalCells) { -1 }
    internal val hyperlinkArray = arrayOfNulls<String>(totalCells)
    internal val extraClusterArray = arrayOfNulls<String>(totalCells)
    internal val kittyPlaceholderInfoArray = IntArray(totalCells)
    internal val kittyImages = LinkedHashMap<Int, TerminalImage>()
    internal val kittyVirtualPlacements = ArrayList<TerminalImagePlacement>()
    private val blitAnsiRgbScratch = IntArray(16)

    var cursorRow: Int = 0
    var cursorCol: Int = 0
    var cursorVisible: Boolean = true
    var cursorShape: CursorShape = CursorShape.BLOCK

    init {
        clear()
    }

    /**
     * Clears the entire surface with the specified default colors.
     */
    fun clear(fgRgb: Int = 0xE2E8F0, bgRgb: Int = 0x090D16) {
        chars.fill(' ')
        codepoints.fill(' '.code)
        fgRgbArray.fill(fgRgb)
        bgRgbArray.fill(bgRgb)
        styleArray.fill(TuiCellStyle.NONE)
        underlineRgbArray.fill(-1)
        hyperlinkArray.fill(null)
        extraClusterArray.fill(null)
        kittyPlaceholderInfoArray.fill(0)
        clearKittyGraphics()
    }

    /**
     * Sets cell content and styling at [row] and [col], ignoring out-of-bounds coordinates.
     */
    fun setCell(
        row: Int,
        col: Int,
        char: Char,
        fgRgb: Int,
        bgRgb: Int,
        style: Int = TuiCellStyle.NONE,
        codepoint: Int = char.code,
        underlineRgb: Int = -1,
        hyperlinkUrl: String? = null,
        extraCluster: String? = null,
        kittyPlaceholderInfo: Int = 0,
    ) {
        if (row in 0 until rows && col in 0 until cols) {
            val index = row * cols + col
            chars[index] = char
            codepoints[index] = codepoint
            fgRgbArray[index] = fgRgb
            bgRgbArray[index] = bgRgb
            styleArray[index] = style
            underlineRgbArray[index] = underlineRgb
            hyperlinkArray[index] = hyperlinkUrl
            extraClusterArray[index] = extraCluster
            kittyPlaceholderInfoArray[index] = kittyPlaceholderInfo
        }
    }

    fun getChar(row: Int, col: Int): Char =
        if (row in 0 until rows && col in 0 until cols) chars[row * cols + col] else ' '

    fun getCodepoint(row: Int, col: Int): Int =
        if (row in 0 until rows && col in 0 until cols) codepoints[row * cols + col] else ' '.code

    fun getFgRgb(row: Int, col: Int): Int =
        if (row in 0 until rows && col in 0 until cols) fgRgbArray[row * cols + col] else 0

    fun getBgRgb(row: Int, col: Int): Int =
        if (row in 0 until rows && col in 0 until cols) bgRgbArray[row * cols + col] else 0

    fun getStyle(row: Int, col: Int): Int =
        if (row in 0 until rows && col in 0 until cols) styleArray[row * cols + col] else TuiCellStyle.NONE

    fun getUnderlineRgb(row: Int, col: Int): Int =
        if (row in 0 until rows && col in 0 until cols) underlineRgbArray[row * cols + col] else -1

    fun getHyperlink(row: Int, col: Int): String? =
        if (row in 0 until rows && col in 0 until cols) hyperlinkArray[row * cols + col] else null

    fun getExtraCluster(row: Int, col: Int): String? =
        if (row in 0 until rows && col in 0 until cols) extraClusterArray[row * cols + col] else null

    fun getKittyPlaceholderInfo(row: Int, col: Int): Int =
        if (row in 0 until rows && col in 0 until cols) kittyPlaceholderInfoArray[row * cols + col] else 0

    fun setKittyImage(image: TerminalImage) {
        kittyImages[image.id] = image
    }

    fun addKittyVirtualPlacement(placement: TerminalImagePlacement) {
        kittyVirtualPlacements.removeAll {
            it.imageId == placement.imageId && it.placementId == placement.placementId
        }
        kittyVirtualPlacements.add(placement)
    }

    fun getKittyImages(): Map<Int, TerminalImage> =
        if (kittyImages.isEmpty()) emptyMap() else LinkedHashMap(kittyImages)

    fun getKittyVirtualPlacements(): List<TerminalImagePlacement> =
        if (kittyVirtualPlacements.isEmpty()) emptyList() else kittyVirtualPlacements.toList()

    fun clearKittyGraphics() {
        kittyImages.clear()
        kittyVirtualPlacements.clear()
    }

    fun getGlyphString(row: Int, col: Int): String {
        if (row !in 0 until rows || col !in 0 until cols) return ""
        val index = row * cols + col
        val cp = codepoints[index]
        if (cp == 0) return ""
        val extra = extraClusterArray[index]
        if (cp <= 0xFFFF && extra == null) {
            return cp.toChar().toString()
        }
        val sb = StringBuilder(if (extra != null) 2 + extra.length else 2)
        UnicodeWidth.appendCodepoint(sb, cp)
        if (extra != null) {
            sb.append(extra)
        }
        return sb.toString()
    }

    /**
     * Fills a rectangular region of the surface.
     */
    fun fillRect(
        row: Int,
        col: Int,
        height: Int,
        width: Int,
        char: Char = ' ',
        fgRgb: Int,
        bgRgb: Int,
        style: Int = TuiCellStyle.NONE,
    ) {
        val startRow = maxOf(0, row)
        val endRow = minOf(rows, row + height)
        val startCol = maxOf(0, col)
        val endCol = minOf(cols, col + width)
        if (startRow >= endRow || startCol >= endCol) return
        val cp = char.code
        val surfaceCols = cols
        for (r in startRow until endRow) {
            val rowStart = r * surfaceCols + startCol
            val rowEnd = r * surfaceCols + endCol
            chars.fill(char, rowStart, rowEnd)
            codepoints.fill(cp, rowStart, rowEnd)
            fgRgbArray.fill(fgRgb, rowStart, rowEnd)
            bgRgbArray.fill(bgRgb, rowStart, rowEnd)
            styleArray.fill(style, rowStart, rowEnd)
            underlineRgbArray.fill(-1, rowStart, rowEnd)
            hyperlinkArray.fill(null, rowStart, rowEnd)
            extraClusterArray.fill(null, rowStart, rowEnd)
            kittyPlaceholderInfoArray.fill(0, rowStart, rowEnd)
        }
    }

    /**
     * Draws a line of text at [row] and [col] clipped by [maxWidth] and surface boundaries.
     * Iterates UAX #29 grapheme clusters via [UnicodeWidth.forEachGraphemeCluster], storing
     * combining/ZWJ/modifier tails in `extraCluster`, emitting wide spacer cells (`codepoint = 0`)
     * for double-width clusters, and clipping cleanly on display column boundaries.
     */
    fun drawText(
        row: Int,
        col: Int,
        text: String,
        fgRgb: Int,
        bgRgb: Int,
        style: Int = TuiCellStyle.NONE,
        maxWidth: Int = cols - col,
    ) {
        if (row !in 0 until rows || col >= cols || maxWidth <= 0) return
        var curCol = col
        var usedCols = 0
        UnicodeWidth.forEachGraphemeCluster(text) { cp, extra, w ->
            if (usedCols + w > maxWidth || curCol + w > cols) {
                return@forEachGraphemeCluster false
            }
            val cellChar = if (cp <= 0xFFFF) cp.toChar() else ' '
            setCell(row, curCol, cellChar, fgRgb, bgRgb, style, codepoint = cp, extraCluster = extra)
            if (w == 2) {
                setCell(row, curCol + 1, ' ', fgRgb, bgRgb, style, codepoint = 0)
            }
            curCol += w
            usedCols += w
            true
        }
    }

    /**
     * Draws a bordered box with rounded corners and an optional title.
     */
    fun drawBox(
        row: Int,
        col: Int,
        height: Int,
        width: Int,
        title: String? = null,
        borderFgRgb: Int,
        bgRgb: Int,
        titleFgRgb: Int = borderFgRgb,
    ) {
        if (height < 2 || width < 2) return

        // Corners
        setCell(row, col, '╭', borderFgRgb, bgRgb)
        setCell(row, col + width - 1, '╮', borderFgRgb, bgRgb)
        setCell(row + height - 1, col, '╰', borderFgRgb, bgRgb)
        setCell(row + height - 1, col + width - 1, '╯', borderFgRgb, bgRgb)

        // Top and bottom horizontal borders
        for (c in col + 1 until col + width - 1) {
            setCell(row, c, '─', borderFgRgb, bgRgb)
            setCell(row + height - 1, c, '─', borderFgRgb, bgRgb)
        }

        // Left and right vertical borders and inner fill
        for (r in row + 1 until row + height - 1) {
            setCell(r, col, '│', borderFgRgb, bgRgb)
            for (c in col + 1 until col + width - 1) {
                setCell(r, c, ' ', borderFgRgb, bgRgb)
            }
            setCell(r, col + width - 1, '│', borderFgRgb, bgRgb)
        }

        // Draw title if present
        if (!title.isNullOrEmpty() && width > 4) {
            val titleText = " $title "
            val maxTitleWidth = width - 4
            drawText(row, col + 2, titleText, titleFgRgb, bgRgb, maxWidth = maxTitleWidth)
        }
    }

    /**
     * Blits a [TerminalScreenState] snapshot into this surface at [destRow], [destCol].
     */
    fun blitScreenState(
        state: TerminalScreenState,
        destRow: Int,
        destCol: Int,
        height: Int,
        width: Int,
        palette: TerminalPalette = TerminalPalette.DEFAULT,
        scrollOffset: Int = 0,
    ) {
        if (height <= 0 || width <= 0 || destRow >= rows || destCol >= cols) return
        val rStart = if (destRow < 0) -destRow else 0
        val cStart = if (destCol < 0) -destCol else 0
        val renderHeight = minOf(height, rows - destRow)
        val renderWidth = minOf(width, cols - destCol)
        if (rStart >= renderHeight || cStart >= renderWidth) return

        val sbList = state.scrollback
        val sbSize = sbList.size
        val visRows = state.rows
        val visSize = visRows.size
        val startLine = maxOf(0, sbSize - scrollOffset)
        var referencedKittyImageIds: HashSet<Int>? = null

        val paletteBg = palette.background
        val defaultFg = state.dynamicForegroundRgb ?: palette.foreground
        val rawDefaultBg = state.dynamicBackgroundRgb ?: paletteBg
        val defaultBg = if (rawDefaultBg == TerminalColor.TRANSPARENT_RGB) paletteBg else rawDefaultBg
        val dynOverrides = state.dynamicPaletteOverrides
        val hasDynOverrides = dynOverrides.isNotEmpty()
        val ansiRgb = blitAnsiRgbScratch
        for (i in 0 until 16) {
            val overrideRgb = if (hasDynOverrides) dynOverrides[i] else null
            ansiRgb[i] = overrideRgb ?: palette.getAnsiRgb(i)
        }

        val dstChars = chars
        val dstCodepoints = codepoints
        val dstFg = fgRgbArray
        val dstBg = bgRgbArray
        val dstStyle = styleArray
        val dstUl = underlineRgbArray
        val dstLink = hyperlinkArray
        val dstExtra = extraClusterArray
        val dstKitty = kittyPlaceholderInfoArray
        val surfaceCols = cols

        var lastFgColor: TerminalColor? = null
        var lastBgColor: TerminalColor? = null
        var lastReverse = false
        var lastFgRgb = 0
        var lastBgRgb = 0

        for (r in rStart until renderHeight) {
            val lineIndex = startLine + r
            val terminalRow = when {
                lineIndex < sbSize -> sbList[lineIndex]
                else -> {
                    val visIdx = lineIndex - sbSize
                    if (visIdx < visSize) visRows[visIdx] else null
                }
            }
            val rowSize = terminalRow?.size ?: 0
            var idx = (destRow + r) * surfaceCols + destCol + cStart

            for (c in cStart until renderWidth) {
                val cell = if (terminalRow != null && c < rowSize) terminalRow[c] else TerminalCell.EMPTY
                if (cell === TerminalCell.EMPTY) {
                    dstChars[idx] = ' '
                    dstCodepoints[idx] = ' '.code
                    dstFg[idx] = defaultFg
                    dstBg[idx] = defaultBg
                    dstStyle[idx] = TuiCellStyle.NONE
                    dstUl[idx] = -1
                    dstLink[idx] = null
                    dstExtra[idx] = null
                    dstKitty[idx] = 0
                    idx++
                    continue
                }

                val isWideSpacer = cell.isWideSpacer
                val rawCp = cell.codepoint
                val isPlaceholder = !isWideSpacer && rawCp == KITTY_PLACEHOLDER_CODEPOINT
                val rawFg = cell.foregroundColor
                val rawBg = cell.backgroundColor
                val rev = cell.reverse
                val fg: Int
                val bg: Int

                if (isPlaceholder) {
                    val imageId = KittyUnicodePlaceholders.resolveImageId(
                        rawFg,
                        cell.kittyPlaceholderInfo,
                    )
                    if (imageId > 0) {
                        val ids = referencedKittyImageIds
                            ?: HashSet<Int>().also { referencedKittyImageIds = it }
                        ids.add(imageId)
                    }
                    fg = imageId and 0x00FF_FFFF
                    bg = resolveBlitColorFast(
                        color = if (rev) rawFg else rawBg,
                        isBackground = !rev,
                        defaultFg = defaultFg,
                        defaultBg = defaultBg,
                        palette = palette,
                        paletteBg = paletteBg,
                        ansiRgb = ansiRgb,
                        dynOverrides = dynOverrides,
                        hasDynOverrides = hasDynOverrides,
                    )
                } else if (rawFg === lastFgColor && rawBg === lastBgColor && rev == lastReverse) {
                    fg = lastFgRgb
                    bg = lastBgRgb
                } else {
                    fg = resolveBlitColorFast(
                        color = if (rev) rawBg else rawFg,
                        isBackground = rev,
                        defaultFg = defaultFg,
                        defaultBg = defaultBg,
                        palette = palette,
                        paletteBg = paletteBg,
                        ansiRgb = ansiRgb,
                        dynOverrides = dynOverrides,
                        hasDynOverrides = hasDynOverrides,
                    )
                    bg = resolveBlitColorFast(
                        color = if (rev) rawFg else rawBg,
                        isBackground = !rev,
                        defaultFg = defaultFg,
                        defaultBg = defaultBg,
                        palette = palette,
                        paletteBg = paletteBg,
                        ansiRgb = ansiRgb,
                        dynOverrides = dynOverrides,
                        hasDynOverrides = hasDynOverrides,
                    )
                    lastFgColor = rawFg
                    lastBgColor = rawBg
                    lastReverse = rev
                    lastFgRgb = fg
                    lastBgRgb = bg
                }

                var style = TuiCellStyle.NONE
                if (cell.bold) style = style or TuiCellStyle.BOLD
                if (cell.dim) style = style or TuiCellStyle.DIM
                if (cell.italic) style = style or TuiCellStyle.ITALIC
                if (cell.underline) {
                    style = style or TuiCellStyle.UNDERLINE
                    val ulStyle = cell.underlineStyle
                    if (ulStyle != UnderlineStyle.NONE) {
                        style = TuiCellStyle.withUnderlineStyle(style, ulStyle)
                    }
                }
                if (cell.blink) style = style or TuiCellStyle.BLINK
                if (cell.strikethrough) style = style or TuiCellStyle.STRIKETHROUGH
                if (cell.overline) style = style or TuiCellStyle.OVERLINE

                val ulColor = cell.underlineColor
                val ulRgb = if (isPlaceholder) {
                    val placementId = KittyUnicodePlaceholders.resolvePlacementId(ulColor)
                    if (placementId > 0) (placementId and 0x00FF_FFFF) else -1
                } else if (ulColor === TerminalColor.Default) {
                    -1
                } else {
                    resolveBlitColorFast(
                        color = ulColor,
                        isBackground = false,
                        defaultFg = defaultFg,
                        defaultBg = defaultBg,
                        palette = palette,
                        paletteBg = paletteBg,
                        ansiRgb = ansiRgb,
                        dynOverrides = dynOverrides,
                        hasDynOverrides = hasDynOverrides,
                    )
                }

                val cp = if (isWideSpacer) {
                    0
                } else if (rawCp <= 0) {
                    ' '.code
                } else {
                    rawCp
                }
                val ch = if (cp in 1..0xFFFF) cp.toChar() else ' '
                dstChars[idx] = ch
                dstCodepoints[idx] = cp
                dstFg[idx] = fg
                dstBg[idx] = bg
                dstStyle[idx] = style
                dstUl[idx] = ulRgb
                dstLink[idx] = cell.hyperlinkUrl
                dstExtra[idx] = if (isWideSpacer) null else cell.extraCluster
                dstKitty[idx] = if (isPlaceholder) cell.kittyPlaceholderInfo else 0
                idx++
            }
        }

        if (state.imagePlacements.isNotEmpty()) {
            for (i in 0 until state.imagePlacements.size) {
                val p = state.imagePlacements[i]
                if (p.isVirtual) {
                    addKittyVirtualPlacement(p)
                    state.images[p.imageId]?.let { setKittyImage(it) }
                }
            }
        }
        referencedKittyImageIds?.forEach { imgId ->
            state.images[imgId]?.let { setKittyImage(it) }
        }

        if (scrollOffset == 0 && state.cursorVisible) {
            cursorRow = destRow + state.cursorRow
            cursorCol = destCol + state.cursorCol
            cursorVisible = true
            cursorShape = state.cursorShape
        } else if (scrollOffset > 0) {
            cursorVisible = false
        }
    }

    private fun resolveBlitColorFast(
        color: TerminalColor,
        isBackground: Boolean,
        defaultFg: Int,
        defaultBg: Int,
        palette: TerminalPalette,
        paletteBg: Int,
        ansiRgb: IntArray,
        dynOverrides: Map<Int, Int>,
        hasDynOverrides: Boolean,
    ): Int {
        val rawRgb = when (color) {
            is TerminalColor.Default -> if (isBackground) defaultBg else defaultFg
            is TerminalColor.Standard -> {
                val code = color.code
                if (code in 0..15) {
                    ansiRgb[code]
                } else if (hasDynOverrides) {
                    dynOverrides[code] ?: palette.getAnsiRgb(code)
                } else {
                    palette.getAnsiRgb(code)
                }
            }
            is TerminalColor.Palette256 -> {
                val code = color.code
                if (hasDynOverrides) {
                    dynOverrides[code] ?: if (code in 0..255) PALETTE_256_RGB[code] else 0xE0E0E0
                } else if (code in 0..255) {
                    PALETTE_256_RGB[code]
                } else {
                    0xE0E0E0
                }
            }
            is TerminalColor.Rgb -> ((color.r and 0xFF) shl 16) or ((color.g and 0xFF) shl 8) or (color.b and 0xFF)
        }
        return if (isBackground && rawRgb == TerminalColor.TRANSPARENT_RGB) paletteBg else rawRgb
    }

    /**
     * Extracts row text as a String, reconstructing supplementary codepoints and
     * multi-codepoint grapheme clusters while omitting wide-character spacer cells.
     */
    fun extractRowText(row: Int): String {
        if (row !in 0 until rows) return ""
        val start = row * cols
        val end = start + cols
        var hasSpecial = false
        for (idx in start until end) {
            val cp = codepoints[idx]
            if (extraClusterArray[idx] != null || cp > 0xFFFF || cp == 0) {
                hasSpecial = true
                break
            }
        }
        if (!hasSpecial) {
            return chars.concatToString(start, end)
        }
        val sb = StringBuilder(cols)
        for (idx in start until end) {
            val cp = codepoints[idx]
            if (cp == 0) continue
            UnicodeWidth.appendCodepoint(sb, cp)
            val extra = extraClusterArray[idx]
            if (extra != null) {
                sb.append(extra)
            }
        }
        return sb.toString()
    }

    /**
     * Copies all cells and cursor state from [other] into this surface.
     */
    fun copyFrom(other: TuiSurface) {
        val count = minOf(totalCells, other.totalCells)
        other.chars.copyInto(chars, 0, 0, count)
        other.codepoints.copyInto(codepoints, 0, 0, count)
        other.fgRgbArray.copyInto(fgRgbArray, 0, 0, count)
        other.bgRgbArray.copyInto(bgRgbArray, 0, 0, count)
        other.styleArray.copyInto(styleArray, 0, 0, count)
        other.underlineRgbArray.copyInto(underlineRgbArray, 0, 0, count)
        other.hyperlinkArray.copyInto(hyperlinkArray, 0, 0, count)
        other.extraClusterArray.copyInto(extraClusterArray, 0, 0, count)
        other.kittyPlaceholderInfoArray.copyInto(kittyPlaceholderInfoArray, 0, 0, count)
        if (kittyImages.isNotEmpty()) kittyImages.clear()
        if (other.kittyImages.isNotEmpty()) kittyImages.putAll(other.kittyImages)
        if (kittyVirtualPlacements.isNotEmpty()) kittyVirtualPlacements.clear()
        if (other.kittyVirtualPlacements.isNotEmpty()) kittyVirtualPlacements.addAll(other.kittyVirtualPlacements)
        cursorRow = other.cursorRow
        cursorCol = other.cursorCol
        cursorVisible = other.cursorVisible
        cursorShape = other.cursorShape
    }
}
