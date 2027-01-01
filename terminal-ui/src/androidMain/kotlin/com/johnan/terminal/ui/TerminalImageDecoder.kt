package com.johnan.terminal.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.johnan.terminal.core.TerminalImage
import com.johnan.terminal.core.TerminalImageDirtyTracker

private const val MAX_STRIP_PIXELS = 262_144
private const val MAX_SEQLOCK_ATTEMPTS = 8

private fun packRgbaRectToArgb(
    rgbaBytes: ByteArray,
    stridePx: Int,
    x: Int,
    y: Int,
    w: Int,
    h: Int,
    outArgb: IntArray,
) {
    var dstIdx = 0
    for (dy in 0 until h) {
        var srcIdx = ((y + dy) * stridePx + x) * 4
        for (dx in 0 until w) {
            val r = rgbaBytes[srcIdx].toInt() and 0xFF
            val g = rgbaBytes[srcIdx + 1].toInt() and 0xFF
            val b = rgbaBytes[srcIdx + 2].toInt() and 0xFF
            val a = rgbaBytes[srcIdx + 3].toInt() and 0xFF
            outArgb[dstIdx] = (a shl 24) or (r shl 16) or (g shl 8) or b
            srcIdx += 4
            dstIdx++
        }
    }
}

private fun uploadRgbaRectToBitmap(
    bitmap: Bitmap,
    rgbaBytes: ByteArray,
    widthPx: Int,
    heightPx: Int,
    x: Int,
    y: Int,
    w: Int,
    h: Int,
    scratch: TerminalBitmapScratch?,
    tracker: TerminalImageDirtyTracker,
) {
    if (w <= 0 || h <= 0 || x < 0 || y < 0 || x + w > widthPx || y + h > heightPx) return
    val maxStripRows = (MAX_STRIP_PIXELS / w).coerceAtLeast(1)
    var stripY = y
    val endY = y + h
    while (stripY < endY) {
        val stripH = minOf(maxStripRows, endY - stripY)
        val buf = scratch?.ensureArgbCapacity(w * stripH) ?: IntArray(w * stripH)
        var attempt = 0
        while (attempt < MAX_SEQLOCK_ATTEMPTS) {
            val seq = tracker.beginRead()
            if (seq < 0L && attempt < MAX_SEQLOCK_ATTEMPTS - 1) {
                attempt++
                continue
            }
            packRgbaRectToArgb(rgbaBytes, widthPx, x, stripY, w, stripH, buf)
            if (seq >= 0L && tracker.endRead(seq)) {
                break
            }
            attempt++
        }
        bitmap.setPixels(buf, 0, w, x, stripY, w, stripH)
        stripY += stripH
    }
}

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

    val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
    uploadRgbaRectToBitmap(
        bitmap = bitmap,
        rgbaBytes = rgbaBytes,
        widthPx = widthPx,
        heightPx = heightPx,
        x = 0,
        y = 0,
        w = widthPx,
        h = heightPx,
        scratch = scratch,
        tracker = image.getFrameDirtyTracker(frameIndex),
    )
    return bitmap.asImageBitmap()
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
): ImageBitmap? {
    val widthPx = image.widthPx
    val heightPx = image.heightPx
    if (widthPx <= 0 || heightPx <= 0) return null
    val androidBitmap = existing.asAndroidBitmap()
    if (!androidBitmap.isMutable || androidBitmap.width != widthPx || androidBitmap.height != heightPx) {
        return createTerminalImageBitmap(image, frameIndex, scratch)
    }

    val cx = dirtyX.coerceIn(0, widthPx)
    val cy = dirtyY.coerceIn(0, heightPx)
    val right = (dirtyX.toLong() + dirtyW.toLong()).coerceIn(cx.toLong(), widthPx.toLong()).toInt()
    val bottom = (dirtyY.toLong() + dirtyH.toLong()).coerceIn(cy.toLong(), heightPx.toLong()).toInt()
    val cw = right - cx
    val ch = bottom - cy
    if (cw <= 0 || ch <= 0) return existing

    val rgbaBytes = image.getFrameRgbaBytes(frameIndex)
    val pixelCountLong = widthPx.toLong() * heightPx.toLong()
    val byteCountLong = pixelCountLong * 4L
    if (pixelCountLong <= 0L || rgbaBytes.size.toLong() < byteCountLong || byteCountLong > Int.MAX_VALUE) {
        return null
    }

    uploadRgbaRectToBitmap(
        bitmap = androidBitmap,
        rgbaBytes = rgbaBytes,
        widthPx = widthPx,
        heightPx = heightPx,
        x = cx,
        y = cy,
        w = cw,
        h = ch,
        scratch = scratch,
        tracker = image.getFrameDirtyTracker(frameIndex),
    )
    return existing
}
