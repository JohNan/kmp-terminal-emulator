package com.johnan.terminal.ui

import androidx.compose.ui.input.pointer.PointerIcon
import com.johnan.terminal.core.TerminalPointerShape

internal actual fun resolvePlatformPointerIcon(shape: TerminalPointerShape): PointerIcon =
    when (shape) {
        TerminalPointerShape.HAND -> PointerIcon.Hand
        TerminalPointerShape.TEXT -> PointerIcon.Text
        TerminalPointerShape.CROSSHAIR -> PointerIcon.Crosshair
        TerminalPointerShape.DEFAULT,
        TerminalPointerShape.WAIT,
        TerminalPointerShape.HELP,
        TerminalPointerShape.MOVE,
        TerminalPointerShape.NOT_ALLOWED,
        TerminalPointerShape.RESIZE_EW,
        TerminalPointerShape.RESIZE_NS,
        TerminalPointerShape.NONE,
        -> PointerIcon.Default
    }
