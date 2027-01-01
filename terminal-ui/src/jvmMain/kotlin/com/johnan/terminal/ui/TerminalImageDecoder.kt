package com.johnan.terminal.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import com.johnan.terminal.core.TerminalImage
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo

private const val MAX_SEQLOCK_ATTEMPTS = 8

internal actual fun createTerminalImageBitmap(
    image: TerminalImage,
    frameIndex: Int,
    scratch: TerminalBitmapScratch?,
): ImageBitmap? {
    val widthPx = image.widthPx
    val heightPx = image.heightPx
    if (widthPx <= 0 || heightPx <= 0) return null
    val rgbaBytes = image.getFrameRgbaBytes(frameIndex)
    val pixelCountLong = widthPx.toLong() * heightPx.toLong()
    val byteCountLong = pixelCountLong * 4L
    if (pixelCountLong <= 0L || rgbaBytes.size.toLong() < byteCountLong || byteCountLong > Int.MAX_VALUE) {
        return null
    }

    val byteCount = byteCountLong.toInt()
    val tracker = image.getFrameDirtyTracker(frameIndex)
    val snapshot = ByteArray(byteCount)
    var attempt = 0
    while (attempt < MAX_SEQLOCK_ATTEMPTS) {
        val seq = tracker.beginRead()
        if (seq < 0L && attempt < MAX_SEQLOCK_ATTEMPTS - 1) {
            attempt++
            continue
        }
        rgbaBytes.copyInto(snapshot, destinationOffset = 0, startIndex = 0, endIndex = byteCount)
        if (seq >= 0L && tracker.endRead(seq)) {
            break
        }
        attempt++
    }

    val info = ImageInfo(widthPx, heightPx, ColorType.RGBA_8888, ColorAlphaType.UNPREMUL)
    val bitmap = Bitmap()
    bitmap.allocPixels(info)
    bitmap.installPixels(info, snapshot, widthPx * 4)
    return bitmap.asComposeImageBitmap()
}

internal actual fun updateTerminalImageBitmap(
    existing: ImageBitmap,
    image: TerminalImage,
    frameIndex: Int,
    dirtyX: Int,
    dirtyY: Int,
    dirtyW: Int,
    dirtyH: Int,
    scratch: TerminalBitmapScratch,
): ImageBitmap? = createTerminalImageBitmap(image, frameIndex, scratch)
