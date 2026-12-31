package com.johnan.terminal.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.johnan.terminal.core.TerminalImage
import java.nio.ByteBuffer

internal actual fun createTerminalImageBitmap(image: TerminalImage): ImageBitmap? {
    if (image.widthPx <= 0 || image.heightPx <= 0) return null
    val pixelCountLong = image.widthPx.toLong() * image.heightPx.toLong()
    val byteCountLong = pixelCountLong * 4L
    if (pixelCountLong <= 0L || image.rgbaBytes.size.toLong() < byteCountLong || byteCountLong > Int.MAX_VALUE) {
        return null
    }

    val byteCount = byteCountLong.toInt()
    var allOpaque = true
    var alphaIdx = 3
    while (alphaIdx < byteCount) {
        if ((image.rgbaBytes[alphaIdx].toInt() and 0xFF) != 0xFF) {
            allOpaque = false
            break
        }
        alphaIdx += 4
    }

    val uploadBytes = if (allOpaque) {
        image.rgbaBytes
    } else {
        val premultiplied = ByteArray(byteCount)
        var idx = 0
        while (idx < byteCount) {
            val a = image.rgbaBytes[idx + 3].toInt() and 0xFF
            val r = image.rgbaBytes[idx].toInt() and 0xFF
            val g = image.rgbaBytes[idx + 1].toInt() and 0xFF
            val b = image.rgbaBytes[idx + 2].toInt() and 0xFF
            premultiplied[idx] = ((r * a + 127) / 255).toByte()
            premultiplied[idx + 1] = ((g * a + 127) / 255).toByte()
            premultiplied[idx + 2] = ((b * a + 127) / 255).toByte()
            premultiplied[idx + 3] = a.toByte()
            idx += 4
        }
        premultiplied
    }

    val bitmap = Bitmap.createBitmap(image.widthPx, image.heightPx, Bitmap.Config.ARGB_8888)
    bitmap.copyPixelsFromBuffer(ByteBuffer.wrap(uploadBytes, 0, byteCount))
    return bitmap.asImageBitmap()
}
