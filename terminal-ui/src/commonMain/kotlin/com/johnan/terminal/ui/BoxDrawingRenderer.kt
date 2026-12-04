package com.johnan.terminal.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

private enum class LineType { NONE, LIGHT, HEAVY, DOUBLE }

internal fun isVectorGlyph(codepoint: Int): Boolean =
    codepoint in 0x2500..0x257F ||
        codepoint in 0x2580..0x259F ||
        codepoint in 0x2800..0x28FF ||
        codepoint in 0xE0B0..0xE0B3

internal fun decodeBrailleDotMask(c: Char): Int {
    val code = c.code
    return if (code in 0x2800..0x28FF) code - 0x2800 else 0
}

internal fun DrawScope.drawBraillePattern(
    c: Char,
    x: Float,
    y: Float,
    cellWidth: Float,
    cellHeight: Float,
    color: Color,
) {
    val mask = decodeBrailleDotMask(c)
    if (mask == 0) return

    val dotW = (cellWidth * 0.32f).coerceAtLeast(1f)
    val dotH = (cellHeight * 0.16f).coerceAtLeast(1f)
    val dotSize = Size(dotW, dotH)

    val leftX = x + cellWidth * 0.12f
    val rightX = x + cellWidth * 0.56f

    val r0 = y + cellHeight * 0.06f
    val r1 = y + cellHeight * 0.29f
    val r2 = y + cellHeight * 0.52f
    val r3 = y + cellHeight * 0.75f

    if ((mask and 0x01) != 0) drawRect(color = color, topLeft = Offset(leftX, r0), size = dotSize)
    if ((mask and 0x02) != 0) drawRect(color = color, topLeft = Offset(leftX, r1), size = dotSize)
    if ((mask and 0x04) != 0) drawRect(color = color, topLeft = Offset(leftX, r2), size = dotSize)
    if ((mask and 0x40) != 0) drawRect(color = color, topLeft = Offset(leftX, r3), size = dotSize)

    if ((mask and 0x08) != 0) drawRect(color = color, topLeft = Offset(rightX, r0), size = dotSize)
    if ((mask and 0x10) != 0) drawRect(color = color, topLeft = Offset(rightX, r1), size = dotSize)
    if ((mask and 0x20) != 0) drawRect(color = color, topLeft = Offset(rightX, r2), size = dotSize)
    if ((mask and 0x80) != 0) drawRect(color = color, topLeft = Offset(rightX, r3), size = dotSize)
}

internal fun DrawScope.drawPowerlineGlyph(
    c: Char,
    x: Float,
    y: Float,
    cellWidth: Float,
    cellHeight: Float,
    color: Color,
    strokeWidth: Float,
    path: Path,
) {
    path.reset()
    when (c) {
        '\uE0B0' -> {
            path.moveTo(x, y)
            path.lineTo(x + cellWidth, y + cellHeight / 2f)
            path.lineTo(x, y + cellHeight)
            path.close()
            drawPath(path, color)
        }
        '\uE0B1' -> {
            path.moveTo(x, y)
            path.lineTo(x + cellWidth, y + cellHeight / 2f)
            path.lineTo(x, y + cellHeight)
            drawPath(path, color, style = Stroke(width = strokeWidth))
        }
        '\uE0B2' -> {
            path.moveTo(x + cellWidth, y)
            path.lineTo(x, y + cellHeight / 2f)
            path.lineTo(x + cellWidth, y + cellHeight)
            path.close()
            drawPath(path, color)
        }
        '\uE0B3' -> {
            path.moveTo(x + cellWidth, y)
            path.lineTo(x, y + cellHeight / 2f)
            path.lineTo(x + cellWidth, y + cellHeight)
            drawPath(path, color, style = Stroke(width = strokeWidth))
        }
    }
}

internal fun DrawScope.drawBoxDrawing(
    c: Char,
    x: Float,
    y: Float,
    cellWidth: Float,
    cellHeight: Float,
    color: Color,
    strokeWidthLight: Float,
    strokeWidthHeavy: Float,
) {
    val centerX = x + cellWidth / 2f
    val centerY = y + cellHeight / 2f

    // Determine Top, Bottom, Left, Right line styles
    var top = LineType.NONE
    var bottom = LineType.NONE
    var left = LineType.NONE
    var right = LineType.NONE

    when (c) {
        // Horizontal
        '\u2500', '─' -> {
            left = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u2501', '━' -> {
            left = LineType.HEAVY
            right = LineType.HEAVY
        }
        // Vertical
        '\u2502', '│' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
        }
        '\u2503', '┃' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
        }
        // Dashed horizontal
        '\u2504', '┄', '\u2508', '┈', '\u254c', '╌' -> {
            left = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u2505', '┅', '\u2509', '┉', '\u254d', '╍' -> {
            left = LineType.HEAVY
            right = LineType.HEAVY
        }
        // Dashed vertical
        '\u2506', '┆', '\u250a', '┊', '\u254e', '╎' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
        }
        '\u2507', '┇', '\u250a', '┋', '\u254e', '╏' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
        }

        // Corners: Down and Right
        '\u250c', '┌' -> {
            bottom = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u250d', '┍' -> {
            bottom = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u250e', '┎' -> {
            bottom = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u250f', '┏' -> {
            bottom = LineType.HEAVY
            right = LineType.HEAVY
        }

        // Corners: Down and Left
        '\u2510', '┐' -> {
            bottom = LineType.LIGHT
            left = LineType.LIGHT
        }
        '\u2511', '┑' -> {
            bottom = LineType.LIGHT
            left = LineType.HEAVY
        }
        '\u2512', '┒' -> {
            bottom = LineType.HEAVY
            left = LineType.LIGHT
        }
        '\u2513', '┓' -> {
            bottom = LineType.HEAVY
            left = LineType.HEAVY
        }

        // Corners: Up and Right
        '\u2514', '└' -> {
            top = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u2515', '┕' -> {
            top = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u2516', '┖' -> {
            top = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u2517', '┗' -> {
            top = LineType.HEAVY
            right = LineType.HEAVY
        }

        // Corners: Up and Left
        '\u2518', '┘' -> {
            top = LineType.LIGHT
            left = LineType.LIGHT
        }
        '\u2519', '┙' -> {
            top = LineType.LIGHT
            left = LineType.HEAVY
        }
        '\u251a', '┚' -> {
            top = LineType.HEAVY
            left = LineType.LIGHT
        }
        '\u251b', '┛' -> {
            top = LineType.HEAVY
            left = LineType.HEAVY
        }

        // Junctions: Vertical and Right
        '\u251c', '├' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u251d', '┝' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u251e', '┞' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u251f', '┟' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u2520', '┠' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u2521', '┡' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u2522', '┢' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
            right = LineType.HEAVY
        }
        '\u2523', '┣' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
            right = LineType.HEAVY
        }

        // Junctions: Vertical and Left
        '\u2524', '┤' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            left = LineType.LIGHT
        }
        '\u2525', '┥' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            left = LineType.HEAVY
        }
        '\u2526', '┦' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
            left = LineType.LIGHT
        }
        '\u2527', '┧' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
            left = LineType.LIGHT
        }
        '\u2528', '┨' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
            left = LineType.LIGHT
        }
        '\u2529', '┩' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
            left = LineType.HEAVY
        }
        '\u252a', '┪' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
            left = LineType.HEAVY
        }
        '\u252b', '┫' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
            left = LineType.HEAVY
        }

        // Junctions: Horizontal and Down
        '\u252c', '┬' -> {
            left = LineType.LIGHT
            right = LineType.LIGHT
            bottom = LineType.LIGHT
        }
        '\u252d', '┭' -> {
            left = LineType.LIGHT
            right = LineType.HEAVY
            bottom = LineType.LIGHT
        }
        '\u252e', '┮' -> {
            left = LineType.HEAVY
            right = LineType.LIGHT
            bottom = LineType.LIGHT
        }
        '\u252f', '┯' -> {
            left = LineType.HEAVY
            right = LineType.HEAVY
            bottom = LineType.LIGHT
        }
        '\u2530', '┰' -> {
            left = LineType.LIGHT
            right = LineType.LIGHT
            bottom = LineType.HEAVY
        }
        '\u2531', '┱' -> {
            left = LineType.LIGHT
            right = LineType.HEAVY
            bottom = LineType.HEAVY
        }
        '\u2532', '┲' -> {
            left = LineType.HEAVY
            right = LineType.LIGHT
            bottom = LineType.HEAVY
        }
        '\u2533', '┳' -> {
            left = LineType.HEAVY
            right = LineType.HEAVY
            bottom = LineType.HEAVY
        }

        // Junctions: Horizontal and Up
        '\u2534', '┴' -> {
            left = LineType.LIGHT
            right = LineType.LIGHT
            top = LineType.LIGHT
        }
        '\u2535', '┵' -> {
            left = LineType.LIGHT
            right = LineType.HEAVY
            top = LineType.LIGHT
        }
        '\u2536', '┶' -> {
            left = LineType.HEAVY
            right = LineType.LIGHT
            top = LineType.LIGHT
        }
        '\u2537', '┷' -> {
            left = LineType.HEAVY
            right = LineType.HEAVY
            top = LineType.LIGHT
        }
        '\u2538', '┸' -> {
            left = LineType.LIGHT
            right = LineType.LIGHT
            top = LineType.HEAVY
        }
        '\u2539', '┹' -> {
            left = LineType.LIGHT
            right = LineType.HEAVY
            top = LineType.HEAVY
        }
        '\u253a', '┺' -> {
            left = LineType.HEAVY
            right = LineType.LIGHT
            top = LineType.HEAVY
        }
        '\u253b', '┻' -> {
            left = LineType.HEAVY
            right = LineType.HEAVY
            top = LineType.HEAVY
        }

        // Junctions: Vertical and Horizontal
        '\u253c', '┼' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            left = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u253d', '┽' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            left = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u253e', '┾' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            left = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u253f', '┿' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            left = LineType.HEAVY
            right = LineType.HEAVY
        }
        '\u2540', '╀' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
            left = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u2541', '╁' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
            left = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u2542', '╂' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
            left = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u2543', '╃' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
            left = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u2544', '╄' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
            left = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u2545', '╅' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
            left = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u2546', '╆' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
            left = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u2547', '╇' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
            left = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u2548', '╈' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
            left = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u2549', '╉' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
            left = LineType.HEAVY
            right = LineType.HEAVY
        }
        '\u254a', '╊' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
            left = LineType.HEAVY
            right = LineType.HEAVY
        }
        '\u254b', '╋' -> {
            top = LineType.HEAVY
            bottom = LineType.HEAVY
            left = LineType.HEAVY
            right = LineType.HEAVY
        }

        // Double lines and mixed double/single lines
        '\u2550', '═' -> {
            left = LineType.DOUBLE
            right = LineType.DOUBLE
        }
        '\u2551', '║' -> {
            top = LineType.DOUBLE
            bottom = LineType.DOUBLE
        }
        '\u2552', '╒' -> {
            bottom = LineType.LIGHT
            right = LineType.DOUBLE
        }
        '\u2553', '╓' -> {
            bottom = LineType.DOUBLE
            right = LineType.LIGHT
        }
        '\u2554', '╔' -> {
            bottom = LineType.DOUBLE
            right = LineType.DOUBLE
        }
        '\u2555', '╕' -> {
            bottom = LineType.LIGHT
            left = LineType.DOUBLE
        }
        '\u2556', '╖' -> {
            bottom = LineType.DOUBLE
            left = LineType.LIGHT
        }
        '\u2557', '╗' -> {
            bottom = LineType.DOUBLE
            left = LineType.DOUBLE
        }
        '\u2558', '╘' -> {
            top = LineType.LIGHT
            right = LineType.DOUBLE
        }
        '\u2559', '╙' -> {
            top = LineType.DOUBLE
            right = LineType.LIGHT
        }
        '\u255a', '╚' -> {
            top = LineType.DOUBLE
            right = LineType.DOUBLE
        }
        '\u255b', '╛' -> {
            top = LineType.LIGHT
            left = LineType.DOUBLE
        }
        '\u255c', '╜' -> {
            top = LineType.DOUBLE
            left = LineType.LIGHT
        }
        '\u255d', '╝' -> {
            top = LineType.DOUBLE
            left = LineType.DOUBLE
        }
        '\u255e', '╞' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            right = LineType.DOUBLE
        }
        '\u255f', '╟' -> {
            top = LineType.DOUBLE
            bottom = LineType.DOUBLE
            right = LineType.LIGHT
        }
        '\u2560', '╠' -> {
            top = LineType.DOUBLE
            bottom = LineType.DOUBLE
            right = LineType.DOUBLE
        }
        '\u2561', '╡' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            left = LineType.DOUBLE
        }
        '\u2562', '╢' -> {
            top = LineType.DOUBLE
            bottom = LineType.DOUBLE
            left = LineType.LIGHT
        }
        '\u2563', '╣' -> {
            top = LineType.DOUBLE
            bottom = LineType.DOUBLE
            left = LineType.DOUBLE
        }
        '\u2564', '╤' -> {
            left = LineType.DOUBLE
            right = LineType.DOUBLE
            bottom = LineType.LIGHT
        }
        '\u2565', '╥' -> {
            left = LineType.LIGHT
            right = LineType.LIGHT
            bottom = LineType.DOUBLE
        }
        '\u2566', '╦' -> {
            left = LineType.DOUBLE
            right = LineType.DOUBLE
            bottom = LineType.DOUBLE
        }
        '\u2567', '╧' -> {
            left = LineType.DOUBLE
            right = LineType.DOUBLE
            top = LineType.LIGHT
        }
        '\u2568', '╨' -> {
            left = LineType.LIGHT
            right = LineType.LIGHT
            top = LineType.DOUBLE
        }
        '\u2569', '╩' -> {
            left = LineType.DOUBLE
            right = LineType.DOUBLE
            top = LineType.DOUBLE
        }
        '\u256a', '╪' -> {
            top = LineType.LIGHT
            bottom = LineType.LIGHT
            left = LineType.DOUBLE
            right = LineType.DOUBLE
        }
        '\u256b', '╫' -> {
            top = LineType.DOUBLE
            bottom = LineType.DOUBLE
            left = LineType.LIGHT
            right = LineType.LIGHT
        }
        '\u256c', '╬' -> {
            top = LineType.DOUBLE
            bottom = LineType.DOUBLE
            left = LineType.DOUBLE
            right = LineType.DOUBLE
        }

        // Single lines to center
        '\u2574', '╴' -> {
            left = LineType.LIGHT
        }
        '\u2575', '╵' -> {
            top = LineType.LIGHT
        }
        '\u2576', '╶' -> {
            right = LineType.LIGHT
        }
        '\u2577', '╷' -> {
            bottom = LineType.LIGHT
        }
        '\u2578', '╸' -> {
            left = LineType.HEAVY
        }
        '\u2579', '╹' -> {
            top = LineType.HEAVY
        }
        '\u257a', '╺' -> {
            right = LineType.HEAVY
        }
        '\u257b', '╻' -> {
            bottom = LineType.HEAVY
        }
        '\u257c', '╼' -> {
            left = LineType.LIGHT
            right = LineType.HEAVY
        }
        '\u257d', '╽' -> {
            top = LineType.LIGHT
            bottom = LineType.HEAVY
        }
        '\u257e', '╾' -> {
            left = LineType.HEAVY
            right = LineType.LIGHT
        }
        '\u257f', '╿' -> {
            top = LineType.HEAVY
            bottom = LineType.LIGHT
        }
    }

    fun drawSegment(
        direction: String,
        type: LineType,
    ) {
        if (type == LineType.NONE) return

        val width = when (type) {
            LineType.LIGHT -> strokeWidthLight
            LineType.HEAVY -> strokeWidthHeavy
            LineType.DOUBLE -> strokeWidthLight
        }

        when (direction) {
            "top" -> {
                if (type == LineType.DOUBLE) {
                    val offset = strokeWidthLight * 1.5f
                    drawLine(color, Offset(centerX - offset, centerY), Offset(centerX - offset, y), strokeWidthLight)
                    drawLine(color, Offset(centerX + offset, centerY), Offset(centerX + offset, y), strokeWidthLight)
                } else {
                    drawLine(color, Offset(centerX, centerY), Offset(centerX, y), width)
                }
            }
            "bottom" -> {
                if (type == LineType.DOUBLE) {
                    val offset = strokeWidthLight * 1.5f
                    drawLine(
                        color,
                        Offset(centerX - offset, centerY),
                        Offset(centerX - offset, y + cellHeight),
                        strokeWidthLight,
                    )
                    drawLine(
                        color,
                        Offset(centerX + offset, centerY),
                        Offset(centerX + offset, y + cellHeight),
                        strokeWidthLight,
                    )
                } else {
                    drawLine(color, Offset(centerX, centerY), Offset(centerX, y + cellHeight), width)
                }
            }
            "left" -> {
                if (type == LineType.DOUBLE) {
                    val offset = strokeWidthLight * 1.5f
                    drawLine(color, Offset(centerX, centerY - offset), Offset(x, centerY - offset), strokeWidthLight)
                    drawLine(color, Offset(centerX, centerY + offset), Offset(x, centerY + offset), strokeWidthLight)
                } else {
                    drawLine(color, Offset(centerX, centerY), Offset(x, centerY), width)
                }
            }
            "right" -> {
                if (type == LineType.DOUBLE) {
                    val offset = strokeWidthLight * 1.5f
                    drawLine(
                        color,
                        Offset(centerX, centerY - offset),
                        Offset(x + cellWidth, centerY - offset),
                        strokeWidthLight,
                    )
                    drawLine(
                        color,
                        Offset(centerX, centerY + offset),
                        Offset(x + cellWidth, centerY + offset),
                        strokeWidthLight,
                    )
                } else {
                    drawLine(color, Offset(centerX, centerY), Offset(x + cellWidth, centerY), width)
                }
            }
        }
    }

    drawSegment("top", top)
    drawSegment("bottom", bottom)
    drawSegment("left", left)
    drawSegment("right", right)
}

internal fun DrawScope.drawBlockElement(
    c: Char,
    x: Float,
    y: Float,
    cellWidth: Float,
    cellHeight: Float,
    color: Color,
) {
    when (c) {
        '\u2588', '█' -> {
            drawRect(color, Offset(x, y), Size(cellWidth, cellHeight))
        }
        '\u2581', ' ' -> {
            val h = cellHeight / 8f
            drawRect(color, Offset(x, y + cellHeight - h), Size(cellWidth, h))
        }
        '\u2582', '▂' -> {
            val h = cellHeight * 2f / 8f
            drawRect(color, Offset(x, y + cellHeight - h), Size(cellWidth, h))
        }
        '\u2583', '▃' -> {
            val h = cellHeight * 3f / 8f
            drawRect(color, Offset(x, y + cellHeight - h), Size(cellWidth, h))
        }
        '\u2584', '▄' -> {
            val h = cellHeight * 4f / 8f
            drawRect(color, Offset(x, y + cellHeight - h), Size(cellWidth, h))
        }
        '\u2585', '▅' -> {
            val h = cellHeight * 5f / 8f
            drawRect(color, Offset(x, y + cellHeight - h), Size(cellWidth, h))
        }
        '\u2586', '▆' -> {
            val h = cellHeight * 6f / 8f
            drawRect(color, Offset(x, y + cellHeight - h), Size(cellWidth, h))
        }
        '\u2587', '▇' -> {
            val h = cellHeight * 7f / 8f
            drawRect(color, Offset(x, y + cellHeight - h), Size(cellWidth, h))
        }
        '\u2580', '▀' -> {
            val h = cellHeight / 2f
            drawRect(color, Offset(x, y), Size(cellWidth, h))
        }
        '\u258f', '▏' -> {
            val w = cellWidth / 8f
            drawRect(color, Offset(x, y), Size(w, cellHeight))
        }
        '\u258e', '▎' -> {
            val w = cellWidth * 2f / 8f
            drawRect(color, Offset(x, y), Size(w, cellHeight))
        }
        '\u258d', '▍' -> {
            val w = cellWidth * 3f / 8f
            drawRect(color, Offset(x, y), Size(w, cellHeight))
        }
        '\u258c', '▌' -> {
            val w = cellWidth * 4f / 8f
            drawRect(color, Offset(x, y), Size(w, cellHeight))
        }
        '\u258b', '▋' -> {
            val w = cellWidth * 5f / 8f
            drawRect(color, Offset(x, y), Size(w, cellHeight))
        }
        '\u258a', '▊' -> {
            val w = cellWidth * 6f / 8f
            drawRect(color, Offset(x, y), Size(w, cellHeight))
        }
        '\u2589', '▉' -> {
            val w = cellWidth * 7f / 8f
            drawRect(color, Offset(x, y), Size(w, cellHeight))
        }
        '\u2595', '▕' -> {
            val w = cellWidth / 8f
            drawRect(color, Offset(x + cellWidth - w, y), Size(w, cellHeight))
        }
        '\u2590', '▐' -> {
            val w = cellWidth / 2f
            drawRect(color, Offset(x + cellWidth - w, y), Size(w, cellHeight))
        }
        '\u2591', '░' -> {
            drawRect(color.copy(alpha = 0.25f), Offset(x, y), Size(cellWidth, cellHeight))
        }
        '\u2592', '▒' -> {
            drawRect(color.copy(alpha = 0.5f), Offset(x, y), Size(cellWidth, cellHeight))
        }
        '\u2593', '▓' -> {
            drawRect(color.copy(alpha = 0.75f), Offset(x, y), Size(cellWidth, cellHeight))
        }
    }
}
