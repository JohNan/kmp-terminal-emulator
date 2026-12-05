package com.johnan.terminal.ui

import androidx.compose.ui.input.pointer.PointerIcon
import com.johnan.terminal.core.TerminalPointerShape
import java.awt.Cursor

internal actual fun resolvePlatformPointerIcon(shape: TerminalPointerShape): PointerIcon {
    val cursorType = when (shape) {
        TerminalPointerShape.DEFAULT -> Cursor.DEFAULT_CURSOR
        TerminalPointerShape.TEXT -> Cursor.TEXT_CURSOR
        TerminalPointerShape.HAND -> Cursor.HAND_CURSOR
        TerminalPointerShape.CROSSHAIR -> Cursor.CROSSHAIR_CURSOR
        TerminalPointerShape.WAIT -> Cursor.WAIT_CURSOR
        TerminalPointerShape.MOVE -> Cursor.MOVE_CURSOR
        TerminalPointerShape.RESIZE_EW -> Cursor.E_RESIZE_CURSOR
        TerminalPointerShape.RESIZE_NS -> Cursor.N_RESIZE_CURSOR
        TerminalPointerShape.HELP,
        TerminalPointerShape.NOT_ALLOWED,
        TerminalPointerShape.NONE,
        -> Cursor.DEFAULT_CURSOR
    }
    return PointerIcon(Cursor.getPredefinedCursor(cursorType))
}
