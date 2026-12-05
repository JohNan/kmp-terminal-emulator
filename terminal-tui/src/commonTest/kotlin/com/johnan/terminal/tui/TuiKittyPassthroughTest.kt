package com.johnan.terminal.tui

import com.johnan.terminal.core.Base64Codec
import com.johnan.terminal.core.KITTY_PLACEHOLDER_CODEPOINT
import com.johnan.terminal.core.KittyUnicodePlaceholders
import com.johnan.terminal.core.TerminalConfig
import com.johnan.terminal.core.TerminalEmulator
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TuiKittyPassthroughTest {
    private object TestCrc32 {
        private val table = IntArray(256) { i ->
            var c = i
            for (k in 0 until 8) {
                c = if ((c and 1) != 0) -0x12477465 xor (c ushr 1) else (c ushr 1)
            }
            c
        }

        fun compute(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset): Int {
            var crc = -1
            for (i in offset until offset + length) {
                val b = bytes[i].toInt() and 0xFF
                crc = table[(crc xor b) and 0xFF] xor (crc ushr 8)
            }
            return crc xor -1
        }
    }

    private fun adler32(data: ByteArray): Int {
        var s1 = 1L
        var s2 = 0L
        for (b in data) {
            s1 = (s1 + (b.toInt() and 0xFF)) % 65521L
            s2 = (s2 + s1) % 65521L
        }
        return ((s2 shl 16) or s1).toInt()
    }

    private fun makeUncompressedZlib(data: ByteArray): ByteArray {
        val out = ArrayList<Byte>(data.size + 11)
        out.add(0x78.toByte())
        out.add(0x01.toByte())
        out.add(0x01.toByte())
        val len = data.size
        out.add((len and 0xFF).toByte())
        out.add(((len ushr 8) and 0xFF).toByte())
        val nlen = len xor 0xFFFF
        out.add((nlen and 0xFF).toByte())
        out.add(((nlen ushr 8) and 0xFF).toByte())
        for (b in data) out.add(b)
        val chk = adler32(data)
        out.add(((chk ushr 24) and 0xFF).toByte())
        out.add(((chk ushr 16) and 0xFF).toByte())
        out.add(((chk ushr 8) and 0xFF).toByte())
        out.add((chk and 0xFF).toByte())
        return out.toByteArray()
    }

    private fun writePngChunk(out: ArrayList<Byte>, type: String, data: ByteArray) {
        val len = data.size
        out.add(((len ushr 24) and 0xFF).toByte())
        out.add(((len ushr 16) and 0xFF).toByte())
        out.add(((len ushr 8) and 0xFF).toByte())
        out.add((len and 0xFF).toByte())
        val typeBytes = type.encodeToByteArray()
        for (b in typeBytes) out.add(b)
        for (b in data) out.add(b)
        val crcInput = ByteArray(4 + data.size)
        typeBytes.copyInto(crcInput, 0)
        data.copyInto(crcInput, 4)
        val crc = TestCrc32.compute(crcInput)
        out.add(((crc ushr 24) and 0xFF).toByte())
        out.add(((crc ushr 16) and 0xFF).toByte())
        out.add(((crc ushr 8) and 0xFF).toByte())
        out.add((crc and 0xFF).toByte())
    }

    private fun makeRgbaPng(width: Int, height: Int, rgba: ByteArray): ByteArray {
        val scanlines = ByteArray(height * (1 + width * 4))
        for (y in 0 until height) {
            val dstRowStart = y * (1 + width * 4)
            scanlines[dstRowStart] = 0 // Filter: None
            rgba.copyInto(
                destination = scanlines,
                destinationOffset = dstRowStart + 1,
                startIndex = y * width * 4,
                endIndex = (y + 1) * width * 4,
            )
        }
        val out = ArrayList<Byte>()
        val sig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        for (b in sig) out.add(b)

        val ihdr = ByteArray(13)
        ihdr[0] = ((width ushr 24) and 0xFF).toByte()
        ihdr[1] = ((width ushr 16) and 0xFF).toByte()
        ihdr[2] = ((width ushr 8) and 0xFF).toByte()
        ihdr[3] = (width and 0xFF).toByte()
        ihdr[4] = ((height ushr 24) and 0xFF).toByte()
        ihdr[5] = ((height ushr 16) and 0xFF).toByte()
        ihdr[6] = ((height ushr 8) and 0xFF).toByte()
        ihdr[7] = (height and 0xFF).toByte()
        ihdr[8] = 8
        ihdr[9] = 6 // RGBA
        writePngChunk(out, "IHDR", ihdr)
        writePngChunk(out, "IDAT", makeUncompressedZlib(scanlines))
        writePngChunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    @Test
    fun testRoundTripPassthroughRgbaPngAndPlaceholders() {
        val child = TerminalEmulator(TerminalConfig(initialRows = 4, initialCols = 12))

        // Image 1: RGBA with MSB in ID (id = (2 shl 24) or 0x0C2238)
        val rgbaImageId = (2 shl 24) or 0x0C2238
        val rgbaPixels = byteArrayOf(
            10,
            20,
            30,
            255.toByte(),
            40,
            50,
            60,
            255.toByte(),
            70,
            80,
            90,
            255.toByte(),
            100,
            110,
            120,
            255.toByte(),
        )
        val placementId1 = 0x010203
        child.processOutputSync(
            "\u001b_Ga=t,f=32,s=2,v=2,i=$rgbaImageId,q=2;${Base64Codec.encode(rgbaPixels)}\u001b\\",
        )
        child.processOutputSync(
            "\u001b_Ga=p,U=1,i=$rgbaImageId,p=$placementId1,c=3,r=2,q=2\u001b\\",
        )

        // Image 2: PNG image (id = 42, addressed via 38;5;42 Palette256 foreground)
        val pngRgbaPixels = byteArrayOf(
            200.toByte(),
            10,
            20,
            255.toByte(),
            30,
            210.toByte(),
            40,
            255.toByte(),
            50,
            60,
            220.toByte(),
            255.toByte(),
            255.toByte(),
            255.toByte(),
            0,
            255.toByte(),
        )
        val pngBytes = makeRgbaPng(width = 2, height = 2, rgba = pngRgbaPixels)
        child.processOutputSync(
            "\u001b_Ga=t,f=100,i=42,q=2;${Base64Codec.encode(pngBytes)}\u001b\\",
        )
        child.processOutputSync(
            "\u001b_Ga=p,U=1,i=42,c=2,r=1,x=1,y=1,w=1,h=1,z=5,q=2\u001b\\",
        )

        // Write placeholder cells into child:
        // Cell (0, 0): 38;2;12;34;56 + 58;2;1;2;3 + U+10EEEE + 3 diacritics (\u0305\u030D\u030E -> row=0, col=1, msb=2)
        // Cell (0, 1): 38;5;42 + 59 (default underline color) + U+10EEEE + 1 diacritic (\u030D -> row=1)
        child.processOutputSync(
            "\u001b[38;2;12;34;56m\u001b[58;2;1;2;3m\uDBFB\uDEEE\u0305\u030D\u030E" +
                "\u001b[38;5;42m\u001b[59m\uDBFB\uDEEE\u030D\u001b[0m",
        )

        val surface = TuiSurface(rows = 6, cols = 16)
        surface.blitScreenState(
            state = child.snapshotScreenState(),
            destRow = 1,
            destCol = 2,
            height = 4,
            width = 12,
        )

        val renderer = TuiAnsiRenderer()
        val ansiFrame1 = renderer.render(surface)
        assertTrue(ansiFrame1.contains("\u001b_Ga=t,q=2,i=$rgbaImageId,f=32,s=2,v=2;"))
        assertTrue(ansiFrame1.contains("\u001b_Ga=t,q=2,i=42,f=100;"))
        assertTrue(ansiFrame1.contains("\u001b_Ga=p,U=1,q=2,i=$rgbaImageId,p=$placementId1,c=3,r=2\u001b\\"))
        assertTrue(ansiFrame1.contains("\u001b_Ga=p,U=1,q=2,i=42,c=2,r=1,x=1,y=1,w=1,h=1,z=5\u001b\\"))

        val outer = TerminalEmulator(TerminalConfig(initialRows = 6, initialCols = 16))
        outer.processOutputSync(ansiFrame1)

        val outerState = outer.snapshotScreenState()

        // Verify reconstructed images in outer emulator
        val outerImg1 = outerState.images[rgbaImageId]
        assertNotNull(outerImg1)
        assertEquals(2, outerImg1.widthPx)
        assertEquals(2, outerImg1.heightPx)
        assertContentEquals(rgbaPixels, outerImg1.rgbaBytes)

        val outerImg2 = outerState.images[42]
        assertNotNull(outerImg2)
        assertEquals(2, outerImg2.widthPx)
        assertEquals(2, outerImg2.heightPx)
        assertContentEquals(pngRgbaPixels, outerImg2.rgbaBytes)
        assertContentEquals(pngBytes, outerImg2.encodedPngBytes)

        // Verify virtual placements in outer emulator
        val outerP1 = outerState.imagePlacements.firstOrNull {
            it.imageId == rgbaImageId && it.placementId == placementId1
        }
        assertNotNull(outerP1)
        assertTrue(outerP1.isVirtual)
        assertEquals(3, outerP1.cols)
        assertEquals(2, outerP1.rows)

        val outerP2 = outerState.imagePlacements.firstOrNull { it.imageId == 42 }
        assertNotNull(outerP2)
        assertTrue(outerP2.isVirtual)
        assertEquals(0, outerP2.placementId)
        assertEquals(2, outerP2.cols)
        assertEquals(1, outerP2.rows)
        assertEquals(1, outerP2.srcX)
        assertEquals(1, outerP2.srcY)
        assertEquals(1, outerP2.srcWidth)
        assertEquals(1, outerP2.srcHeight)
        assertEquals(5, outerP2.zIndex)

        // Verify placeholder cells at blitted coordinates (row=1, col=2 and col=3)
        val cell0 = outerState.rows[1][2]
        assertEquals(KITTY_PLACEHOLDER_CODEPOINT, cell0.codepoint)
        assertEquals(3, KittyUnicodePlaceholders.getDiacriticCount(cell0.kittyPlaceholderInfo))
        assertEquals(0, KittyUnicodePlaceholders.getRowIndex(cell0.kittyPlaceholderInfo))
        assertEquals(1, KittyUnicodePlaceholders.getColIndex(cell0.kittyPlaceholderInfo))
        assertEquals(2, KittyUnicodePlaceholders.getIdMsb(cell0.kittyPlaceholderInfo))
        assertEquals(
            rgbaImageId,
            KittyUnicodePlaceholders.resolveImageId(cell0.foregroundColor, cell0.kittyPlaceholderInfo),
        )
        assertEquals(placementId1, KittyUnicodePlaceholders.resolvePlacementId(cell0.underlineColor))

        val cell1 = outerState.rows[1][3]
        assertEquals(KITTY_PLACEHOLDER_CODEPOINT, cell1.codepoint)
        assertEquals(1, KittyUnicodePlaceholders.getDiacriticCount(cell1.kittyPlaceholderInfo))
        assertEquals(1, KittyUnicodePlaceholders.getRowIndex(cell1.kittyPlaceholderInfo))
        assertEquals(-1, KittyUnicodePlaceholders.getColIndex(cell1.kittyPlaceholderInfo))
        assertEquals(-1, KittyUnicodePlaceholders.getIdMsb(cell1.kittyPlaceholderInfo))
        assertEquals(
            42,
            KittyUnicodePlaceholders.resolveImageId(cell1.foregroundColor, cell1.kittyPlaceholderInfo),
        )
        assertEquals(0, KittyUnicodePlaceholders.resolvePlacementId(cell1.underlineColor))
    }

    @Test
    fun testDifferentialNonRetransmissionAndDeleteCleanup() {
        val child = TerminalEmulator(TerminalConfig(initialRows = 3, initialCols = 8))
        val rgba = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16)
        child.processOutputSync(
            "\u001b_Ga=t,f=32,s=2,v=2,i=7,q=2;${Base64Codec.encode(rgba)}\u001b\\",
        )
        child.processOutputSync("\u001b_Ga=p,U=1,i=7,p=9,c=2,r=1,q=2\u001b\\")
        child.processOutputSync("\u001b[38;2;0;0;7m\u001b[58;2;0;0;9m\uDBFB\uDEEE\u0305\u0305\u001b[0m")

        val surface = TuiSurface(rows = 3, cols = 8)
        surface.blitScreenState(child.snapshotScreenState(), destRow = 0, destCol = 0, height = 3, width = 8)

        val renderer = TuiAnsiRenderer()
        val outer = TerminalEmulator(TerminalConfig(initialRows = 3, initialCols = 8))

        // Frame 1: transmits image & placement
        val frame1 = renderer.render(surface)
        assertTrue(frame1.contains("\u001b_Ga=t,"))
        assertTrue(frame1.contains("\u001b_Ga=p,U=1,"))
        outer.processOutputSync(frame1)
        assertEquals(1, outer.snapshotScreenState().images.size)
        assertEquals(1, outer.snapshotScreenState().imagePlacements.size)

        // Frame 2: unchanged surface (or unrelated text cell change) must NOT re-transmit a=t or a=p
        surface.setCell(2, 0, 'X', 0xFFFFFF, 0x000000)
        val frame2 = renderer.render(surface)
        assertFalse(frame2.contains("\u001b_Ga=t"))
        assertFalse(frame2.contains("\u001b_Ga=p"))
        assertFalse(frame2.contains("\u001b_Ga=d"))
        outer.processOutputSync(frame2)
        assertEquals(1, outer.snapshotScreenState().images.size)
        assertEquals(1, outer.snapshotScreenState().imagePlacements.size)

        // Frame 3: clearing surface clears Kitty graphics and emits a=d cleanup
        surface.clear()
        val frame3 = renderer.render(surface)
        assertTrue(frame3.contains("\u001b_Ga=d,d=i,q=2,i=7,p=9\u001b\\"))
        assertTrue(frame3.contains("\u001b_Ga=d,d=I,q=2,i=7\u001b\\"))
        outer.processOutputSync(frame3)
        assertTrue(outer.snapshotScreenState().images.isEmpty())
        assertTrue(outer.snapshotScreenState().imagePlacements.isEmpty())
        assertEquals(' '.code, outer.snapshotScreenState().rows[0][0].codepoint)
        assertEquals(0, outer.snapshotScreenState().rows[0][0].kittyPlaceholderInfo)
    }

    @Test
    fun testChunkedLargeImageTransmissionAndFullRedrawReset() {
        val child = TerminalEmulator(TerminalConfig(initialRows = 2, initialCols = 4))
        // 32x32 RGBA = 4096 bytes -> Base64 length > 4096 (multi-chunk transmission)
        val width = 32
        val height = 32
        val rgba = ByteArray(width * height * 4) { idx -> (idx * 31 and 0xFF).toByte() }
        child.processOutputSync(
            "\u001b_Ga=t,f=32,s=$width,v=$height,i=99,q=2;${Base64Codec.encode(rgba)}\u001b\\",
        )
        child.processOutputSync("\u001b_Ga=p,U=1,i=99,c=2,r=1,q=2\u001b\\")
        child.processOutputSync("\u001b[38;2;0;0;99m\uDBFB\uDEEE\u0305\u0305\u001b[0m")

        val surface = TuiSurface(rows = 2, cols = 4)
        surface.blitScreenState(child.snapshotScreenState(), destRow = 0, destCol = 0, height = 2, width = 4)

        val renderer = TuiAnsiRenderer()
        val frame1 = renderer.render(surface)
        assertTrue(frame1.contains("\u001b_Ga=t,q=2,i=99,f=32,s=32,v=32,m=1;"))
        assertTrue(frame1.contains("\u001b_Ga=t,q=2,i=99,m=0;"))

        val outer = TerminalEmulator(TerminalConfig(initialRows = 2, initialCols = 4))
        outer.processOutputSync(frame1)
        val outerImg = outer.snapshotScreenState().images[99]
        assertNotNull(outerImg)
        assertContentEquals(rgba, outerImg.rgbaBytes)

        // Force full redraw must re-transmit after screen clear
        val fullFrame = renderer.render(surface, forceFullRedraw = true)
        assertTrue(fullFrame.contains("\u001b[2J\u001b[H"))
        assertTrue(fullFrame.contains("\u001b_Ga=t,q=2,i=99,f=32,s=32,v=32,m=1;"))
        assertTrue(fullFrame.contains("\u001b_Ga=p,U=1,q=2,i=99,c=2,r=1\u001b\\"))
    }
}
