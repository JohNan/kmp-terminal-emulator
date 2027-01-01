package com.johnan.terminal.ui

import androidx.compose.ui.graphics.ImageBitmap
import com.johnan.terminal.core.TerminalImage

internal class TerminalBitmapScratch {
    var argbPixels: IntArray = IntArray(0)
    val dirtyRect: IntArray = IntArray(4)

    fun ensureArgbCapacity(minSize: Int): IntArray {
        if (argbPixels.size < minSize) {
            argbPixels = IntArray(minSize)
        }
        return argbPixels
    }
}

internal expect fun createTerminalImageBitmap(
    image: TerminalImage,
    frameIndex: Int = 0,
    scratch: TerminalBitmapScratch? = null,
): ImageBitmap?

internal expect fun updateTerminalImageBitmap(
    existing: ImageBitmap,
    image: TerminalImage,
    frameIndex: Int,
    dirtyX: Int,
    dirtyY: Int,
    dirtyW: Int,
    dirtyH: Int,
    scratch: TerminalBitmapScratch,
): ImageBitmap?
