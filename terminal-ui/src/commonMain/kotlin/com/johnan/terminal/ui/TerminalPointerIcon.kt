package com.johnan.terminal.ui

import androidx.compose.ui.input.pointer.PointerIcon
import com.johnan.terminal.core.TerminalPointerShape

internal expect fun resolvePlatformPointerIcon(shape: TerminalPointerShape): PointerIcon

internal fun resolveTerminalPointerIcon(
    isHoveringUrl: Boolean,
    pointerShape: TerminalPointerShape?,
): PointerIcon =
    if (isHoveringUrl) {
        PointerIcon.Hand
    } else {
        pointerShape?.let(::resolvePlatformPointerIcon) ?: PointerIcon.Text
    }
