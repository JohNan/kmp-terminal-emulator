package com.johnan.terminal.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.johnan.terminal.core.KITTY_PLACEHOLDER_CODEPOINT
import com.johnan.terminal.core.TerminalCell
import com.johnan.terminal.core.TerminalColor
import com.johnan.terminal.core.TerminalColorScheme
import com.johnan.terminal.core.UnderlineStyle
import com.johnan.terminal.core.UrlRange
import com.johnan.terminal.core.toComposeColor

/**
 * Batch of contiguous characters sharing identical styling and color attributes.
 */
data class RenderBatch(
    val startCol: Int,
    val length: Int,
    val text: String,
    val fgColor: TerminalColor,
    val bgColor: TerminalColor,
    val bold: Boolean,
    val underline: Boolean,
    val reverse: Boolean,
    val strikethrough: Boolean,
    val overline: Boolean,
    val conceal: Boolean,
    val underlineStyle: UnderlineStyle = if (underline) UnderlineStyle.SINGLE else UnderlineStyle.NONE,
    val underlineColor: TerminalColor = TerminalColor.Default,
    val italic: Boolean = false,
    val dim: Boolean = false,
    val blink: Boolean = false,
    val clusterGlyphs: Map<Int, String>? = null,
) {
    var textLayoutResult: TextLayoutResult? = null
    var charLayoutResults: Array<TextLayoutResult?>? = null
    var resolvedFg: Color = Color.Unspecified
    var resolvedBg: Color = Color.Unspecified
    var resolvedUnderlineColor: Color = Color.Unspecified
}

data class RowRenderData(
    val batches: List<RenderBatch>,
    val urls: List<UrlRange>,
)

private val SPACES = " ".repeat(1024)

internal fun calculateAnsiColors(
    colorScheme: TerminalColorScheme?,
    isDark: Boolean,
    dynamicPaletteOverrides: Map<Int, Int> = emptyMap(),
): Array<Color> = Array(16) { code ->
    val overrideRgb = dynamicPaletteOverrides[code]
    if (overrideRgb != null) {
        Color(0xFF000000 or overrideRgb.toLong())
    } else {
        TerminalColor.toComposeColor(
            TerminalColor.Standard(code),
            colorScheme,
            isDark,
            isBackground = false,
        )
    }
}

private fun isBlankCell(cell: TerminalCell): Boolean =
    cell.isWideSpacer || (cell.extraCluster == null && (cell.codepoint == 32 || cell.codepoint == 0))

private fun appendCellGlyph(
    sb: StringBuilder,
    cell: TerminalCell,
) {
    val cp = cell.codepoint
    if (cell.isWideSpacer || cp <= 0) {
        sb.append(' ')
    } else if (cp <= 0xFFFF) {
        sb.append(cp.toChar())
    } else {
        val high = ((cp - 0x10000) shr 10) + 0xD800
        val low = ((cp - 0x10000) and 0x3FF) + 0xDC00
        sb.append(high.toChar()).append(low.toChar())
    }
}

private fun hasDifferentBatchAttributes(
    first: TerminalCell,
    next: TerminalCell,
): Boolean =
    next !== first &&
        (
            next.backgroundColor !== first.backgroundColor ||
                next.foregroundColor !== first.foregroundColor ||
                next.bold != first.bold ||
                next.italic != first.italic ||
                next.dim != first.dim ||
                next.blink != first.blink ||
                next.underline != first.underline ||
                next.reverse != first.reverse ||
                next.strikethrough != first.strikethrough ||
                next.overline != first.overline ||
                next.conceal != first.conceal ||
                next.underlineStyle != first.underlineStyle ||
                next.underlineColor !== first.underlineColor
        )

/**
 * Groups contiguous row cells with matching visual attributes into render batches.
 */
fun calculateBatches(row: Array<TerminalCell>, sb: StringBuilder, batches: ArrayList<RenderBatch>) {
    var colIndex = 0
    val rowSize = row.size

    while (colIndex < rowSize) {
        val startCol = colIndex
        val cell = row[colIndex]

        val currentBg = cell.backgroundColor
        val currentFg = cell.foregroundColor
        val currentBold = cell.bold
        val currentItalic = cell.italic
        val currentDim = cell.dim
        val currentBlink = cell.blink
        val currentUnderline = cell.underline
        val currentReverse = cell.reverse
        val currentStrikethrough = cell.strikethrough
        val currentOverline = cell.overline
        val currentConceal = cell.conceal
        val currentUnderlineStyle = cell.underlineStyle
        val currentUnderlineColor = cell.underlineColor

        var k = colIndex + 1

        if (!isBlankCell(cell)) {
            // Path A: Content Start - optimized loop for content-heavy batches
            sb.setLength(0)
            appendCellGlyph(sb, cell)
            var clusterMap: HashMap<Int, String>? = null
            if (!cell.isWideSpacer && cell.codepoint != KITTY_PLACEHOLDER_CODEPOINT && cell.extraCluster != null) {
                clusterMap = HashMap<Int, String>(4).apply {
                    this[0] = cell.glyphString()
                }
            }

            while (k < rowSize) {
                val nextCell = row[k]
                if (hasDifferentBatchAttributes(cell, nextCell)) {
                    break
                }
                appendCellGlyph(sb, nextCell)
                if (!nextCell.isWideSpacer &&
                    nextCell.codepoint != KITTY_PLACEHOLDER_CODEPOINT &&
                    nextCell.extraCluster != null
                ) {
                    (clusterMap ?: HashMap<Int, String>(4).also { clusterMap = it })[k - startCol] =
                        nextCell.glyphString()
                }
                k++
            }

            batches.add(
                RenderBatch(
                    startCol = startCol,
                    length = k - startCol,
                    text = sb.toString(),
                    fgColor = currentFg,
                    bgColor = currentBg,
                    bold = currentBold,
                    underline = currentUnderline,
                    reverse = currentReverse,
                    strikethrough = currentStrikethrough,
                    overline = currentOverline,
                    conceal = currentConceal,
                    underlineStyle = currentUnderlineStyle,
                    underlineColor = currentUnderlineColor,
                    italic = currentItalic,
                    dim = currentDim,
                    blink = currentBlink,
                    clusterGlyphs = clusterMap,
                )
            )
        } else {
            // Path B: Space Start - optimized scanning loop
            var switchedToBuild = false

            while (k < rowSize) {
                val nextCell = row[k]
                if (hasDifferentBatchAttributes(cell, nextCell)) {
                    break
                }

                if (!isBlankCell(nextCell)) {
                    switchedToBuild = true
                    break
                }
                k++
            }

            if (switchedToBuild) {
                // Found content at k, backfill spaces and switch to build mode
                sb.setLength(0)
                val count = k - startCol

                // Efficiently backfill spaces
                var remaining = count
                while (remaining > 0) {
                    val chunk = minOf(remaining, SPACES.length)
                    sb.append(SPACES, 0, chunk)
                    remaining -= chunk
                }

                var clusterMap: HashMap<Int, String>? = null
                // Continue building from k
                while (k < rowSize) {
                    val nextCell = row[k]
                    if (hasDifferentBatchAttributes(cell, nextCell)) {
                        break
                    }
                    appendCellGlyph(sb, nextCell)
                    if (!nextCell.isWideSpacer &&
                        nextCell.codepoint != KITTY_PLACEHOLDER_CODEPOINT &&
                        nextCell.extraCluster != null
                    ) {
                        (clusterMap ?: HashMap<Int, String>(4).also { clusterMap = it })[k - startCol] =
                            nextCell.glyphString()
                    }
                    k++
                }

                batches.add(
                    RenderBatch(
                        startCol = startCol,
                        length = k - startCol,
                        text = sb.toString(),
                        fgColor = currentFg,
                        bgColor = currentBg,
                        bold = currentBold,
                        underline = currentUnderline,
                        reverse = currentReverse,
                        strikethrough = currentStrikethrough,
                        overline = currentOverline,
                        conceal = currentConceal,
                        underlineStyle = currentUnderlineStyle,
                        underlineColor = currentUnderlineColor,
                        italic = currentItalic,
                        dim = currentDim,
                        blink = currentBlink,
                        clusterGlyphs = clusterMap,
                    )
                )
            } else {
                // Batch ended without content (empty batch)
                // Optimization: Skip completely invisible batches to avoid object allocation and draw overhead.
                // An empty batch with default background, no reverse video, and no underline is completely invisible.
                // Bolt: Use fast-path reference equality (===) since TerminalColor.Default is a data object.
                // Strikethrough and overline might also be visible on empty spaces depending on terminal emulator.
                if (currentBg !== TerminalColor.Default ||
                    currentReverse ||
                    currentUnderline ||
                    currentStrikethrough ||
                    currentOverline
                ) {
                    batches.add(
                        RenderBatch(
                            startCol = startCol,
                            length = k - startCol,
                            text = "",
                            fgColor = currentFg,
                            bgColor = currentBg,
                            bold = currentBold,
                            underline = currentUnderline,
                            reverse = currentReverse,
                            strikethrough = currentStrikethrough,
                            overline = currentOverline,
                            conceal = currentConceal,
                            underlineStyle = currentUnderlineStyle,
                            underlineColor = currentUnderlineColor,
                            italic = currentItalic,
                            dim = currentDim,
                            blink = currentBlink,
                        )
                    )
                }
            }
        }
        colIndex = k
    }
}

private fun resolveNonDefaultColor(
    color: TerminalColor,
    ansiColors: Array<Color>,
    colorScheme: TerminalColorScheme?,
    isDark: Boolean,
    isBackground: Boolean,
    dynamicPaletteOverrides: Map<Int, Int>,
): Color = when (color) {
    is TerminalColor.Standard -> ansiColors[color.code]
    is TerminalColor.Palette256 -> {
        val overrideRgb = dynamicPaletteOverrides[color.code]
        if (overrideRgb != null) {
            Color(0xFF000000 or overrideRgb.toLong())
        } else {
            TerminalColor.toComposeColor(
                color,
                colorScheme,
                isDark,
                isBackground = isBackground,
            )
        }
    }
    else -> TerminalColor.toComposeColor(
        color,
        colorScheme,
        isDark,
        isBackground = isBackground,
    )
}

fun resolveBatchColors(
    batch: RenderBatch,
    ansiColors: Array<Color>,
    baseTextStyle: TextStyle,
    terminalBackgroundColor: Color,
    colorScheme: TerminalColorScheme?,
    isDark: Boolean,
    dynamicPaletteOverrides: Map<Int, Int> = emptyMap(),
) {
    val isReverse = batch.reverse
    val rawFg = batch.fgColor
    val rawBg = batch.bgColor

    // Determine effective colors to draw
    val effectiveFg = if (isReverse) rawBg else rawFg
    val effectiveBg = if (isReverse) rawFg else rawBg

    // Resolve Foreground
    // Bolt: Use fast-path reference equality (===) since TerminalColor.Default is a data object
    batch.resolvedFg = if (effectiveFg === TerminalColor.Default) {
        if (isReverse) terminalBackgroundColor else baseTextStyle.color
    } else {
        resolveNonDefaultColor(
            color = effectiveFg,
            ansiColors = ansiColors,
            colorScheme = colorScheme,
            isDark = isDark,
            isBackground = false,
            dynamicPaletteOverrides = dynamicPaletteOverrides,
        )
    }
    if (batch.dim) {
        batch.resolvedFg = batch.resolvedFg.copy(alpha = batch.resolvedFg.alpha * 0.6f)
    }

    // Resolve Background
    // Bolt: Use fast-path reference equality (===) since TerminalColor.Default is a data object
    batch.resolvedBg = if (effectiveBg === TerminalColor.Default) {
        if (isReverse) baseTextStyle.color else Color.Transparent
    } else {
        resolveNonDefaultColor(
            color = effectiveBg,
            ansiColors = ansiColors,
            colorScheme = colorScheme,
            isDark = isDark,
            isBackground = true,
            dynamicPaletteOverrides = dynamicPaletteOverrides,
        )
    }

    // Resolve Underline Color
    val rawUl = batch.underlineColor
    batch.resolvedUnderlineColor = if (rawUl === TerminalColor.Default) {
        batch.resolvedFg
    } else {
        resolveNonDefaultColor(
            color = rawUl,
            ansiColors = ansiColors,
            colorScheme = colorScheme,
            isDark = isDark,
            isBackground = false,
            dynamicPaletteOverrides = dynamicPaletteOverrides,
        )
    }
}

internal fun DrawScope.drawStyledUnderline(
    batch: RenderBatch,
    x: Float,
    y: Float,
    batchWidth: Float,
    cellHeight: Float,
    curlyUnderlinePath: Path,
) {
    if (batch.underline &&
        (
            batch.underlineStyle != UnderlineStyle.SINGLE ||
                batch.underlineColor !== TerminalColor.Default
        ) &&
        !batch.conceal
    ) {
        val ulY = y + cellHeight - 2f
        val ulColor = batch.resolvedUnderlineColor
        when (batch.underlineStyle) {
            UnderlineStyle.NONE -> {}
            UnderlineStyle.SINGLE -> {
                drawLine(
                    color = ulColor,
                    start = Offset(x, ulY),
                    end = Offset(x + batchWidth, ulY),
                    strokeWidth = 1.5f,
                )
            }
            UnderlineStyle.DOUBLE -> {
                drawLine(
                    color = ulColor,
                    start = Offset(x, ulY - 2f),
                    end = Offset(x + batchWidth, ulY - 2f),
                    strokeWidth = 1f,
                )
                drawLine(
                    color = ulColor,
                    start = Offset(x, ulY),
                    end = Offset(x + batchWidth, ulY),
                    strokeWidth = 1f,
                )
            }
            UnderlineStyle.DOTTED -> {
                var segX = x
                val endX = x + batchWidth
                while (segX < endX) {
                    val segEnd = minOf(segX + 2f, endX)
                    drawLine(
                        color = ulColor,
                        start = Offset(segX, ulY),
                        end = Offset(segEnd, ulY),
                        strokeWidth = 1.5f,
                    )
                    segX += 4f
                }
            }
            UnderlineStyle.DASHED -> {
                var dashX = x
                val endX = x + batchWidth
                while (dashX < endX) {
                    val dashEnd = minOf(dashX + 5f, endX)
                    drawLine(
                        color = ulColor,
                        start = Offset(dashX, ulY),
                        end = Offset(dashEnd, ulY),
                        strokeWidth = 1.5f,
                    )
                    dashX += 8f
                }
            }
            UnderlineStyle.CURLY -> {
                curlyUnderlinePath.reset()
                curlyUnderlinePath.moveTo(x, ulY - 1f)
                val endX = x + batchWidth
                var currX = x
                var waveUp = true
                while (currX < endX) {
                    val nextX = minOf(currX + 4f, endX)
                    val targetY = if (waveUp) ulY - 1f - 1.5f else ulY - 1f + 1.5f
                    val midX = (currX + nextX) / 2f
                    curlyUnderlinePath.quadraticTo(
                        midX,
                        targetY,
                        nextX,
                        ulY - 1f,
                    )
                    currX = nextX
                    waveUp = !waveUp
                }
                drawPath(
                    path = curlyUnderlinePath,
                    color = ulColor,
                    style = Stroke(width = 1.2f),
                )
            }
        }
    }
}

internal fun DrawScope.drawBatchGlyphs(
    batch: RenderBatch,
    x: Float,
    y: Float,
    cellWidth: Float,
    cellHeight: Float,
    strokeWidthLight: Float,
    strokeWidthHeavy: Float,
    baseTextStyle: TextStyle,
    textMeasurer: TextMeasurer,
    glyphCache: TerminalGlyphCache<TextLayoutResult>,
    styleCache: TerminalStyleCache<TextStyle>,
    reusablePath: Path,
) {
    if (batch.conceal) return
    val textColor = batch.resolvedFg
    val ulSingleDefault = batch.underline &&
        batch.underlineStyle == UnderlineStyle.SINGLE &&
        batch.underlineColor === TerminalColor.Default

    val textStyle: TextStyle
    val colorArgb: Int
    val styleFlags: Int
    if (batch.fgColor === TerminalColor.Default &&
        !batch.bold &&
        !batch.italic &&
        !batch.dim &&
        !batch.underline &&
        !batch.reverse &&
        !batch.strikethrough &&
        !batch.conceal
    ) {
        textStyle = baseTextStyle
        colorArgb = baseTextStyle.color.toArgb()
        styleFlags = 0
    } else {
        colorArgb = textColor.toArgb()
        styleFlags = GlyphStyleFlags.encode(
            bold = batch.bold,
            italic = batch.italic,
            underlineSingleDefault = ulSingleDefault,
            strikethrough = batch.strikethrough,
        )
        textStyle = styleCache.getOrPut(colorArgb, styleFlags) {
            baseTextStyle.copy(
                color = textColor,
                fontWeight = if (batch.bold) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (batch.italic) FontStyle.Italic else FontStyle.Normal,
                textDecoration = resolveTextDecoration(ulSingleDefault, batch.strikethrough),
            )
        }
    }

    var charIdx = 0
    var colIdx = 0
    val textLen = batch.text.length
    while (colIdx < batch.length && charIdx < textLen) {
        val c = batch.text[charIdx]
        val hasLow = c.isHighSurrogate() &&
            charIdx + 1 < textLen &&
            batch.text[charIdx + 1].isLowSurrogate()
        val codepoint = if (hasLow) {
            0x10000 + ((c.code - 0xD800) shl 10) + (batch.text[charIdx + 1].code - 0xDC00)
        } else {
            c.code
        }
        val charX = x + colIdx * cellWidth

        val clusterText = if (codepoint == KITTY_PLACEHOLDER_CODEPOINT) null else batch.clusterGlyphs?.get(colIdx)
        if (clusterText != null) {
            val clusterLayout = glyphCache.getOrPutCluster(
                cluster = clusterText,
                colorArgb = colorArgb,
                styleFlags = styleFlags,
            ) {
                textMeasurer.measure(
                    text = clusterText,
                    style = textStyle,
                )
            }
            drawText(
                textLayoutResult = clusterLayout,
                topLeft = Offset(charX, y),
            )
        } else {
            when {
                codepoint in 0x2500..0x257F -> {
                    drawBoxDrawing(
                        c = c,
                        x = charX,
                        y = y,
                        cellWidth = cellWidth,
                        cellHeight = cellHeight,
                        color = textColor,
                        strokeWidthLight = strokeWidthLight,
                        strokeWidthHeavy = strokeWidthHeavy,
                    )
                }
                codepoint in 0x2580..0x259F -> {
                    drawBlockElement(c, charX, y, cellWidth, cellHeight, textColor)
                }
                codepoint in 0x2800..0x28FF -> {
                    drawBraillePattern(c, charX, y, cellWidth, cellHeight, textColor)
                }
                codepoint in 0xE0B0..0xE0B3 -> {
                    drawPowerlineGlyph(
                        c = c,
                        x = charX,
                        y = y,
                        cellWidth = cellWidth,
                        cellHeight = cellHeight,
                        color = textColor,
                        strokeWidth = strokeWidthLight,
                        path = reusablePath,
                    )
                }
                codepoint == KITTY_PLACEHOLDER_CODEPOINT -> Unit
                codepoint != 32 -> {
                    val charLayout = glyphCache.getOrPut(
                        codepoint = codepoint,
                        colorArgb = colorArgb,
                        styleFlags = styleFlags,
                    ) {
                        val glyphText = if (hasLow) {
                            batch.text.substring(charIdx, charIdx + 2)
                        } else {
                            c.toString()
                        }
                        textMeasurer.measure(
                            text = glyphText,
                            style = textStyle,
                        )
                    }
                    drawText(
                        textLayoutResult = charLayout,
                        topLeft = Offset(charX, y),
                    )
                }
            }
        }
        charIdx += if (hasLow) 2 else 1
        colIdx++
    }
}
