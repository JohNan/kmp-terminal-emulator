package com.johnan.terminal.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.colorspace.ColorSpace
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import com.johnan.terminal.core.TerminalConfig
import com.johnan.terminal.core.TerminalEmulator
import com.johnan.terminal.core.TerminalImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Base64

class KittyBitmapCacheTest {
    private class FakeImageBitmap(
        override val width: Int,
        override val height: Int,
    ) : ImageBitmap {
        val pixels = IntArray(width * height)
        override val config: ImageBitmapConfig = ImageBitmapConfig.Argb8888
        override val colorSpace: ColorSpace = ColorSpaces.Srgb
        override val hasAlpha: Boolean = true

        override fun readPixels(
            buffer: IntArray,
            startX: Int,
            startY: Int,
            width: Int,
            height: Int,
            bufferOffset: Int,
            stride: Int,
        ) {
            for (row in 0 until height) {
                val srcStart = (startY + row) * this.width + startX
                val dstStart = bufferOffset + row * stride
                pixels.copyInto(buffer, dstStart, srcStart, srcStart + width)
            }
        }

        override fun prepareToDraw() {}

        fun applyRectFrom(
            image: TerminalImage,
            frameIndex: Int,
            dirtyX: Int,
            dirtyY: Int,
            dirtyW: Int,
            dirtyH: Int,
        ) {
            val rgba = image.getFrameRgbaBytes(frameIndex)
            for (row in dirtyY until (dirtyY + dirtyH)) {
                for (col in dirtyX until (dirtyX + dirtyW)) {
                    val idx = (row * image.widthPx + col) * 4
                    val r = rgba[idx].toInt() and 0xFF
                    val g = rgba[idx + 1].toInt() and 0xFF
                    val b = rgba[idx + 2].toInt() and 0xFF
                    val a = rgba[idx + 3].toInt() and 0xFF
                    pixels[row * width + col] = (a shl 24) or (r shl 16) or (g shl 8) or b
                }
            }
        }
    }

    private data class UpdateCall(
        val x: Int,
        val y: Int,
        val w: Int,
        val h: Int,
    )

    private fun base64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    private fun solidRgba(
        width: Int,
        height: Int,
        r: Int,
        g: Int,
        b: Int,
        a: Int = 255,
    ): ByteArray {
        val out = ByteArray(width * height * 4)
        var i = 0
        while (i < out.size) {
            out[i] = r.toByte()
            out[i + 1] = g.toByte()
            out[i + 2] = b.toByte()
            out[i + 3] = a.toByte()
            i += 4
        }
        return out
    }

    private fun argb(
        r: Int,
        g: Int,
        b: Int,
        a: Int = 255,
    ): Int = ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun syncWithFake(
        cache: LinkedHashMap<Long, TerminalBitmapCacheEntry>,
        images: Map<Int, TerminalImage>,
        onCreate: () -> Unit = {},
        onUpdate: (UpdateCall) -> Unit = {},
    ) {
        syncImageBitmapCache(
            imageBitmapCache = cache,
            images = images,
            createBitmap = { image, frameIndex, _ ->
                onCreate()
                FakeImageBitmap(image.widthPx, image.heightPx).also {
                    it.applyRectFrom(image, frameIndex, 0, 0, image.widthPx, image.heightPx)
                }
            },
            updateBitmap = { existing, image, frameIndex, dx, dy, dw, dh, _ ->
                onUpdate(UpdateCall(dx, dy, dw, dh))
                (existing as FakeImageBitmap).applyRectFrom(image, frameIndex, dx, dy, dw, dh)
                existing
            },
        )
    }

    @Test
    fun initialUploadCreatesCacheEntryMatchingVersions() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 10, initialCols = 20))
        val blue = solidRgba(2, 2, 0, 0, 255)
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=2,v=2,i=1,q=2;${base64(blue)}\u001B\\")

        val images = emulator.snapshotScreenState().images
        val img = images[1]!!
        val tracker = img.getFrameDirtyTracker(0)
        val cache = LinkedHashMap<Long, TerminalBitmapCacheEntry>()
        var creates = 0
        var updates = 0
        syncWithFake(cache, images, onCreate = { creates++ }, onUpdate = { updates++ })

        assertEquals(1, creates)
        assertEquals(0, updates)
        val entry = cache[kittyFrameCacheKey(1, 0)]!!
        assertEquals(img.version, entry.imageVersion)
        assertEquals(tracker.pixelVersion, entry.pixelVersion)
        assertSame(img.getFrameRgbaBytes(0), entry.pixelBuffer)
        assertEquals(2, entry.widthPx)
        assertEquals(2, entry.heightPx)

        val pixels = IntArray(4)
        entry.imageBitmap.readPixels(pixels)
        for (px in pixels) {
            assertEquals(argb(0, 0, 255), px)
        }
    }

    @Test
    fun metadataOnlyAnimationUpdateReusesEntryAndBitmapWithoutUpload() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 10, initialCols = 20))
        val blue = solidRgba(2, 2, 0, 0, 255)
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=2,v=2,i=2,q=2;${base64(blue)}\u001B\\")

        val cache = LinkedHashMap<Long, TerminalBitmapCacheEntry>()
        syncWithFake(cache, emulator.snapshotScreenState().images)

        val key = kittyFrameCacheKey(2, 0)
        val entryBefore = cache[key]!!
        val bitmapBefore = entryBefore.imageBitmap
        val pixelVersionBefore = entryBefore.pixelVersion
        val imageVersionBefore = entryBefore.imageVersion

        emulator.processOutputSync("\u001B_Ga=a,i=2,s=3,v=2,r=1,z=80,q=2\u001B\\")
        val updatedImages = emulator.snapshotScreenState().images
        val updatedImg = updatedImages[2]!!
        assertTrue(updatedImg.version > imageVersionBefore)
        assertEquals(pixelVersionBefore, updatedImg.getFrameDirtyTracker(0).pixelVersion)

        var creates = 0
        var updates = 0
        syncWithFake(cache, updatedImages, onCreate = { creates++ }, onUpdate = { updates++ })

        assertEquals(0, creates)
        assertEquals(0, updates)
        val entryAfter = cache[key]!!
        assertSame(entryBefore, entryAfter)
        assertSame(bitmapBefore, entryAfter.imageBitmap)
        assertEquals(updatedImg.version, entryAfter.imageVersion)
        assertEquals(pixelVersionBefore, entryAfter.pixelVersion)
    }

    @Test
    fun inPlaceFrameDirtyRectEditPatchesOnlyDirtyBoundsAndReusesEntry() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 10, initialCols = 20))
        val blue = solidRgba(2, 2, 0, 0, 255)
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=2,v=2,i=3,q=2;${base64(blue)}\u001B\\")

        val cache = LinkedHashMap<Long, TerminalBitmapCacheEntry>()
        syncWithFake(cache, emulator.snapshotScreenState().images)

        val key = kittyFrameCacheKey(3, 0)
        val entryBefore = cache[key]!!
        val bitmapBefore = entryBefore.imageBitmap
        val pixelVersionBefore = entryBefore.pixelVersion

        val redPixel = solidRgba(1, 1, 255, 0, 0)
        emulator.processOutputSync("\u001B_Ga=f,f=32,s=1,v=1,i=3,r=1,x=1,y=1,X=1,q=2;${base64(redPixel)}\u001B\\")

        val updatedImages = emulator.snapshotScreenState().images
        val updatedImg = updatedImages[3]!!
        val tracker = updatedImg.getFrameDirtyTracker(0)
        assertTrue(tracker.pixelVersion > pixelVersionBefore)

        var creates = 0
        val recordedUpdates = mutableListOf<UpdateCall>()
        syncWithFake(cache, updatedImages, onCreate = { creates++ }, onUpdate = { recordedUpdates.add(it) })

        assertEquals(0, creates)
        assertEquals(listOf(UpdateCall(1, 1, 1, 1)), recordedUpdates)
        val entryAfter = cache[key]!!
        assertSame(entryBefore, entryAfter)
        assertSame(bitmapBefore, entryAfter.imageBitmap)
        assertEquals(tracker.pixelVersion, entryAfter.pixelVersion)
        assertEquals(updatedImg.version, entryAfter.imageVersion)

        val pixels = IntArray(4)
        entryAfter.imageBitmap.readPixels(pixels)
        assertEquals(argb(0, 0, 255), pixels[0])
        assertEquals(argb(0, 0, 255), pixels[1])
        assertEquals(argb(0, 0, 255), pixels[2])
        assertEquals(argb(255, 0, 0), pixels[3])
    }

    @Test
    fun moreThanSixteenConsecutiveFrameEditsOverflowRingAndFallbackToFullUpdate() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 10, initialCols = 20))
        val width = 20
        val black = solidRgba(width, 1, 0, 0, 0)
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=$width,v=1,i=4,q=2;${base64(black)}\u001B\\")

        val cache = LinkedHashMap<Long, TerminalBitmapCacheEntry>()
        syncWithFake(cache, emulator.snapshotScreenState().images)
        val key = kittyFrameCacheKey(4, 0)
        val entryBefore = cache[key]!!

        for (col in 0 until width) {
            val patch = solidRgba(1, 1, 100 + col * 5, 50, 25)
            emulator.processOutputSync("\u001B_Ga=f,f=32,s=1,v=1,i=4,r=1,x=$col,y=0,X=1,q=2;${base64(patch)}\u001B\\")
        }

        val updatedImages = emulator.snapshotScreenState().images
        val updatedImg = updatedImages[4]!!
        val recordedUpdates = mutableListOf<UpdateCall>()
        syncWithFake(cache, updatedImages, onUpdate = { recordedUpdates.add(it) })

        assertEquals(listOf(UpdateCall(0, 0, width, 1)), recordedUpdates)
        val entryAfter = cache[key]!!
        assertSame(entryBefore, entryAfter)
        assertEquals(updatedImg.getFrameDirtyTracker(0).pixelVersion, entryAfter.pixelVersion)

        val pixels = IntArray(width)
        entryAfter.imageBitmap.readPixels(pixels)
        for (col in 0 until width) {
            assertEquals(argb(100 + col * 5, 50, 25), pixels[col])
        }
    }

    @Test
    fun deletingOrReplacingImageEvictsStaleCacheEntry() {
        val emulator = TerminalEmulator(TerminalConfig(initialRows = 10, initialCols = 20))
        val blue = solidRgba(2, 2, 0, 0, 255)
        val green = solidRgba(1, 1, 0, 255, 0)
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=2,v=2,i=5,q=2;${base64(blue)}\u001B\\")
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=1,v=1,i=6,q=2;${base64(green)}\u001B\\")

        val cache = LinkedHashMap<Long, TerminalBitmapCacheEntry>()
        syncWithFake(cache, emulator.snapshotScreenState().images)
        val key5 = kittyFrameCacheKey(5, 0)
        val key6 = kittyFrameCacheKey(6, 0)
        val oldEntry5 = cache[key5]!!
        assertNotNull(cache[key6])

        val red = solidRgba(2, 2, 255, 0, 0)
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=2,v=2,i=5,q=2;${base64(red)}\u001B\\")
        emulator.processOutputSync("\u001B_Ga=d,d=I,i=6,q=2\u001B\\")

        val updatedImages = emulator.snapshotScreenState().images
        syncWithFake(cache, updatedImages)

        assertNull(cache[key6])
        val newEntry5 = cache[key5]!!
        assertTrue(newEntry5 !== oldEntry5)
        assertSame(updatedImages[5]!!.getFrameRgbaBytes(0), newEntry5.pixelBuffer)

        val pixels = IntArray(4)
        newEntry5.imageBitmap.readPixels(pixels)
        for (px in pixels) {
            assertEquals(argb(255, 0, 0), px)
        }
    }
}
