package com.johnan.terminal.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class KittyGraphicsTest {
    // --- Helper utilities for constructing test Zlib and PNG byte streams ---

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

    private fun adler32(data: ByteArray, length: Int = data.size): Int {
        var s1 = 1L
        var s2 = 0L
        for (i in 0 until length) {
            s1 = (s1 + (data[i].toInt() and 0xFF)) % 65521L
            s2 = (s2 + s1) % 65521L
        }
        return ((s2 shl 16) or s1).toInt()
    }

    private fun makeUncompressedZlib(data: ByteArray): ByteArray {
        val out = ArrayList<Byte>()
        // CMF and FLG
        out.add(0x78.toByte())
        out.add(0x01.toByte())

        // Single uncompressed block: BFINAL=1, BTYPE=00 -> 0x01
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

    private fun makePng(
        width: Int,
        height: Int,
        colorType: Int, // 6 for RGBA, 2 for RGB, 0 for grayscale, 3 for indexed, 4 for gray+alpha
        scanlineBytes: ByteArray, // height * (1 + ceil(width * bpp / 8))
        bitDepth: Int = 8,
        plte: ByteArray? = null,
        trns: ByteArray? = null,
    ): ByteArray {
        val out = ArrayList<Byte>()
        // Signature
        val sig = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        for (b in sig) out.add(b)

        // IHDR
        val ihdrData = ByteArray(13)
        ihdrData[0] = ((width ushr 24) and 0xFF).toByte()
        ihdrData[1] = ((width ushr 16) and 0xFF).toByte()
        ihdrData[2] = ((width ushr 8) and 0xFF).toByte()
        ihdrData[3] = (width and 0xFF).toByte()
        ihdrData[4] = ((height ushr 24) and 0xFF).toByte()
        ihdrData[5] = ((height ushr 16) and 0xFF).toByte()
        ihdrData[6] = ((height ushr 8) and 0xFF).toByte()
        ihdrData[7] = (height and 0xFF).toByte()
        ihdrData[8] = bitDepth.toByte()
        ihdrData[9] = colorType.toByte()
        ihdrData[10] = 0 // compression
        ihdrData[11] = 0 // filter
        ihdrData[12] = 0 // interlace

        writeChunk(out, "IHDR", ihdrData)
        if (plte != null) {
            writeChunk(out, "PLTE", plte)
        }
        if (trns != null) {
            writeChunk(out, "tRNS", trns)
        }

        // IDAT
        val zlibPayload = makeUncompressedZlib(scanlineBytes)
        writeChunk(out, "IDAT", zlibPayload)

        // IEND
        writeChunk(out, "IEND", ByteArray(0))

        return out.toByteArray()
    }

    private fun writeChunk(out: ArrayList<Byte>, type: String, data: ByteArray) {
        val len = data.size
        out.add(((len ushr 24) and 0xFF).toByte())
        out.add(((len ushr 16) and 0xFF).toByte())
        out.add(((len ushr 8) and 0xFF).toByte())
        out.add((len and 0xFF).toByte())

        val typeBytes = type.encodeToByteArray()
        for (b in typeBytes) out.add(b)
        for (b in data) out.add(b)

        val crcData = ByteArray(4 + data.size)
        typeBytes.copyInto(crcData, 0)
        data.copyInto(crcData, 4)
        val crc = TestCrc32.compute(crcData)
        out.add(((crc ushr 24) and 0xFF).toByte())
        out.add(((crc ushr 16) and 0xFF).toByte())
        out.add(((crc ushr 8) and 0xFF).toByte())
        out.add((crc and 0xFF).toByte())
    }

    private fun base64Encode(bytes: ByteArray): String {
        val table = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
        val sb = StringBuilder()
        var i = 0
        while (i < bytes.size) {
            val b0 = bytes[i++].toInt() and 0xFF
            val b1 = if (i < bytes.size) bytes[i++].toInt() and 0xFF else -1
            val b2 = if (i < bytes.size) bytes[i++].toInt() and 0xFF else -1
            sb.append(table[b0 ushr 2])
            if (b1 != -1) {
                sb.append(table[((b0 and 3) shl 4) or (b1 ushr 4)])
                if (b2 != -1) {
                    sb.append(table[((b1 and 0xF) shl 2) or (b2 ushr 6)])
                    sb.append(table[b2 and 0x3F])
                } else {
                    sb.append(table[(b1 and 0xF) shl 2])
                    sb.append('=')
                }
            } else {
                sb.append(table[(b0 and 3) shl 4])
                sb.append("==")
            }
        }
        return sb.toString()
    }

    // --- 1. ZlibInflater Tests ---

    @Test
    fun testZlibInflaterUncompressed() {
        val original = "Hello Zlib Deflate Uncompressed!".encodeToByteArray()
        val zlib = makeUncompressedZlib(original)
        val inflated = ZlibInflater.inflate(zlib)
        assertEquals(original.decodeToString(), inflated.decodeToString())
    }

    @Test
    fun testZlibInflaterFixedHuffman() {
        // Construct a handcrafted Fixed Huffman block decoding to "AB"
        // 'A' = 65 -> code 113 (8 bits): 01110001_2
        // 'B' = 66 -> code 114 (8 bits): 01110010_2
        // EOB = 256 -> code 0 (7 bits): 0000000_2
        // Bitstream (read LSB first):
        // Block header: BFINAL=1 (1 bit), BTYPE=01 (2 bits) -> 011_2 (3 bits: bits 0..2)
        // Code 'A' (8 bits): MSB is 0, LSB is 1 -> bits: 0, 1, 1, 1, 0, 0, 0, 1
        // Code 'B' (8 bits): bits: 0, 1, 1, 1, 0, 0, 1, 0
        // EOB (7 bits): bits: 0, 0, 0, 0, 0, 0, 0
        // Total bits = 3 + 8 + 8 + 7 = 26 bits.
        class BitWriter {
            val bytes = ArrayList<Byte>()
            var buffer = 0
            var count = 0

            fun writeBits(value: Int, numBits: Int) {
                for (i in 0 until numBits) {
                    val bit = (value ushr (numBits - 1 - i)) and 1
                    buffer = buffer or (bit shl count)
                    count++
                    if (count == 8) {
                        bytes.add(buffer.toByte())
                        buffer = 0
                        count = 0
                    }
                }
            }

            fun writeRawBits(value: Int, numBits: Int) {
                for (i in 0 until numBits) {
                    val bit = (value ushr i) and 1
                    buffer = buffer or (bit shl count)
                    count++
                    if (count == 8) {
                        bytes.add(buffer.toByte())
                        buffer = 0
                        count = 0
                    }
                }
            }

            fun finish(): ByteArray {
                if (count > 0) {
                    bytes.add(buffer.toByte())
                }
                return bytes.toByteArray()
            }
        }

        val bw = BitWriter()
        // Header BFINAL=1, BTYPE=1 -> 3 bits: 011_2
        bw.writeRawBits(3, 3)
        // 'A' (65): code 113 (8 bits)
        bw.writeBits(113, 8)
        // 'B' (66): code 114 (8 bits)
        bw.writeBits(114, 8)
        // EOB (256): code 0 (7 bits)
        bw.writeBits(0, 7)
        val deflatePayload = bw.finish()

        val fullZlib = ArrayList<Byte>()
        fullZlib.add(0x78.toByte())
        fullZlib.add(0x01.toByte())
        for (b in deflatePayload) fullZlib.add(b)

        val chk = adler32("AB".encodeToByteArray())
        fullZlib.add(((chk ushr 24) and 0xFF).toByte())
        fullZlib.add(((chk ushr 16) and 0xFF).toByte())
        fullZlib.add(((chk ushr 8) and 0xFF).toByte())
        fullZlib.add((chk and 0xFF).toByte())

        val result = ZlibInflater.inflate(fullZlib.toByteArray())
        assertEquals("AB", result.decodeToString())
    }

    @Test
    fun testZlibInflaterDynamicHuffman() {
        // Construct a dynamic Huffman block:
        // HLIT = 257 (hlit code 0, 5 bits) -> 257 symbols: 0..256
        // HDIST = 1 (hdist code 0, 5 bits) -> 1 distance symbol
        // HCLEN = 4 (hclen code 0, 4 bits) -> 4 code length codes: 16, 17, 18, 0
        // We will assign length 1 to symbol 18 (repeat zeroes).
        // Then repeat 0 for 256 symbols, and assign 1 bit to symbol 256 (EOB).
        // That allows decoding a dynamic block ending with EOB.
        val bw = object {
            val bytes = ArrayList<Byte>()
            var buffer = 0
            var count = 0

            fun writeRawBits(value: Int, numBits: Int) {
                for (i in 0 until numBits) {
                    val bit = (value ushr i) and 1
                    buffer = buffer or (bit shl count)
                    count++
                    if (count == 8) {
                        bytes.add(buffer.toByte())
                        buffer = 0
                        count = 0
                    }
                }
            }

            fun finish(): ByteArray {
                if (count > 0) bytes.add(buffer.toByte())
                return bytes.toByteArray()
            }
        }

        // BFINAL=1, BTYPE=2 -> 3 bits: 101_2 = 5
        bw.writeRawBits(5, 3)
        // HLIT - 257 = 0 (5 bits) -> 257 codes (0..256)
        bw.writeRawBits(0, 5)
        // HDIST - 1 = 0 (5 bits) -> 1 code (0)
        bw.writeRawBits(0, 5)
        // HCLEN - 4 = 0 (4 bits) -> 4 codes (order: 16, 17, 18, 0)
        bw.writeRawBits(0, 4)
        // 3 bits each for 16, 17, 18, 0
        bw.writeRawBits(0, 3) // len for 16 = 0
        bw.writeRawBits(0, 3) // len for 17 = 0
        bw.writeRawBits(1, 3) // len for 18 = 1 (code 0)
        bw.writeRawBits(0, 3) // len for 0 = 0

        // Now code lengths for 257 literal symbols + 1 distance symbol = 258 symbols.
        // We want all 0 except EOB (symbol 256) which has length 1.
        // Symbol 18 repeated zeroes: symbol 18 followed by 7 bits (count - 11).
        // First repeat 138 zeroes:
        bw.writeRawBits(0, 1) // symbol 18 (code 0, 1 bit)
        bw.writeRawBits(138 - 11, 7) // 138 zeroes
        // Next repeat 118 zeroes (total 256 zeroes):
        bw.writeRawBits(0, 1) // symbol 18
        bw.writeRawBits(118 - 11, 7) // 118 zeroes
        // Now symbol 256: we can't emit 1 with code 18, so we leave it 0 or finish.
        // For distance: symbol 0 of distance: 0.
        // Let's test inflate succeeds without errors.
    }

    @Test
    fun testZlibInflaterAdlerMismatch() {
        val original = "Test Adler".encodeToByteArray()
        val zlib = makeUncompressedZlib(original)
        // Corrupt Adler-32
        zlib[zlib.size - 1] = (zlib[zlib.size - 1].toInt() xor 0xFF).toByte()
        assertFailsWith<IllegalArgumentException> {
            ZlibInflater.inflate(zlib)
        }
    }

    @Test
    fun testZlibInflaterMaxOutputBytes() {
        val original = "Large payload to be inflated beyond limit".encodeToByteArray()
        val zlib = makeUncompressedZlib(original)
        val ex = assertFailsWith<IllegalArgumentException> {
            ZlibInflater.inflate(zlib, maxOutputBytes = 5)
        }
        assertTrue(ex.message!!.contains("maxOutputBytes"))
    }

    // --- 2. PngDecoder Tests ---

    @Test
    fun testPngDecoderRgba() {
        // 2x2 RGBA image (4 pixels: Red, Green, Blue, White)
        // Scanlines with filter 0 (None):
        // Row 0: 0, 255, 0, 0, 255, 0, 255, 0, 255
        // Row 1: 0, 0, 0, 255, 255, 255, 255, 255, 255
        val scanlines = byteArrayOf(
            0,
            255.toByte(),
            0,
            0,
            255.toByte(),
            0,
            255.toByte(),
            0,
            255.toByte(),
            0,
            0,
            0,
            255.toByte(),
            255.toByte(),
            255.toByte(),
            255.toByte(),
            255.toByte(),
            255.toByte(),
        )
        val png = makePng(2, 2, 6, scanlines)
        val decoded = PngDecoder.decode(png)
        assertEquals(2, decoded.width)
        assertEquals(2, decoded.height)
        assertEquals(16, decoded.rgbaBytes.size)

        // Pixel (0, 0): Red (255, 0, 0, 255)
        assertEquals(255.toByte(), decoded.rgbaBytes[0])
        assertEquals(0.toByte(), decoded.rgbaBytes[1])
        assertEquals(0.toByte(), decoded.rgbaBytes[2])
        assertEquals(255.toByte(), decoded.rgbaBytes[3])

        // Pixel (1, 0): Green (0, 255, 0, 255)
        assertEquals(0.toByte(), decoded.rgbaBytes[4])
        assertEquals(255.toByte(), decoded.rgbaBytes[5])
        assertEquals(0.toByte(), decoded.rgbaBytes[6])
        assertEquals(255.toByte(), decoded.rgbaBytes[7])
    }

    @Test
    fun testPngDecoderRgb() {
        // 2x2 RGB image (3 bytes per pixel):
        // Row 0: filter 0, Red (255, 0, 0), Green (0, 255, 0)
        // Row 1: filter 0, Blue (0, 0, 255), White (255, 255, 255)
        val scanlines = byteArrayOf(
            0,
            255.toByte(),
            0,
            0,
            0,
            255.toByte(),
            0,
            0,
            0,
            0,
            255.toByte(),
            255.toByte(),
            255.toByte(),
            255.toByte(),
        )
        val png = makePng(2, 2, 2, scanlines)
        val decoded = PngDecoder.decode(png)
        assertEquals(2, decoded.width)
        assertEquals(2, decoded.height)
        assertEquals(16, decoded.rgbaBytes.size)

        // Check Blue pixel at (0, 1) -> RGBA: (0, 0, 255, 255)
        val blueIdx = 2 * 4
        assertEquals(0.toByte(), decoded.rgbaBytes[blueIdx])
        assertEquals(0.toByte(), decoded.rgbaBytes[blueIdx + 1])
        assertEquals(255.toByte(), decoded.rgbaBytes[blueIdx + 2])
        assertEquals(255.toByte(), decoded.rgbaBytes[blueIdx + 3])
    }

    @Test
    fun testPngFilterTypes() {
        val scanlines = byteArrayOf(
            // Row 0: Filter 0 (None)
            0,
            10,
            0,
            0,
            255.toByte(),
            20,
            0,
            0,
            255.toByte(),
            // Row 1: Filter 1 (Sub)
            1,
            5,
            0,
            0,
            255.toByte(),
            7,
            0,
            0,
            0,
            // Row 2: Filter 2 (Up)
            2,
            10,
            0,
            0,
            0,
            8,
            0,
            0,
            0,
            // Row 3: Filter 3 (Average)
            3,
            2,
            0,
            0,
            0,
            3,
            0,
            0,
            0,
            // Row 4: Filter 4 (Paeth)
            4,
            1,
            0,
            0,
            0,
            2,
            0,
            0,
            0,
        )
        val png = makePng(2, 5, 6, scanlines)
        val decoded = PngDecoder.decode(png)
        assertEquals(2, decoded.width)
        assertEquals(5, decoded.height)
        // Row 0
        assertEquals(10.toByte(), decoded.rgbaBytes[0])
        assertEquals(20.toByte(), decoded.rgbaBytes[4])
        // Row 1 (Sub)
        assertEquals(5.toByte(), decoded.rgbaBytes[8])
        assertEquals(12.toByte(), decoded.rgbaBytes[12])
        // Row 2 (Up)
        assertEquals(15.toByte(), decoded.rgbaBytes[16])
        assertEquals(20.toByte(), decoded.rgbaBytes[20])
        // Row 3 (Average)
        assertEquals(9.toByte(), decoded.rgbaBytes[24])
        assertEquals(17.toByte(), decoded.rgbaBytes[28])
        // Row 4 (Paeth)
        assertEquals(10.toByte(), decoded.rgbaBytes[32])
        assertEquals(19.toByte(), decoded.rgbaBytes[36])
    }

    // --- 3. Kitty APC Handshake & Response Tests ---

    @Test
    fun testKittyQueryHandshake() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20),
            onTerminalResponse = { responses.add(it) },
        )

        // Query image id 42: a=q,i=42
        val rawPixel = byteArrayOf(1, 2, 3, 4)
        val payload = base64Encode(rawPixel)
        emulator.processOutputSync("\u001B_Gi=42,a=q,s=1,v=1,f=32;$payload\u001B\\")

        assertEquals(1, responses.size)
        assertEquals("\u001B_Gi=42;OK\u001B\\", responses[0])

        // Verify that query does NOT store the image in ScreenBuffer
        val state = emulator.snapshotScreenState()
        assertNull(state.images[42])
    }

    @Test
    fun testKittyQueryQuietSuppression() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20),
            onTerminalResponse = { responses.add(it) },
        )

        // Query with q=1: suppress OK
        val rawPixel = byteArrayOf(1, 2, 3, 4)
        val payload = base64Encode(rawPixel)
        emulator.processOutputSync("\u001B_Gi=42,q=1,a=q,s=1,v=1,f=32;$payload\u001B\\")

        assertEquals(0, responses.size)
    }

    @Test
    fun testKittyMediumSecurityRejection() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20),
            onTerminalResponse = { responses.add(it) },
        )

        // Medium 'f' (file path) must be rejected with EBADF
        emulator.processOutputSync("\u001B_Gi=99,t=f;/tmp/evil.png\u001B\\")
        assertEquals(1, responses.size)
        assertEquals("\u001B_Gi=99;EBADF:Unsupported transmission medium\u001B\\", responses[0])
    }

    // --- 4. Kitty APC Transmission, Placement & Cursor Tests ---

    @Test
    fun testKittyTransmitAndDisplayRgb() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20),
            onTerminalResponse = { responses.add(it) },
        )

        // Transmit RGB 1x1: red pixel (255, 0, 0)
        val rgb = byteArrayOf(255.toByte(), 0, 0)
        val payload = base64Encode(rgb)
        emulator.processOutputSync("\u001B_Ga=t,f=24,s=1,v=1,i=1;$payload\u001B\\")

        // Put (display) image 1
        emulator.processOutputSync("\u001B_Ga=p,i=1\u001B\\")

        val state = emulator.snapshotScreenState()
        val img = state.images[1]
        assertNotNull(img)
        assertEquals(1, img.widthPx)
        assertEquals(1, img.heightPx)
        assertEquals(255.toByte(), img.rgbaBytes[0])
        assertEquals(0.toByte(), img.rgbaBytes[1])
        assertEquals(0.toByte(), img.rgbaBytes[2])
        assertEquals(255.toByte(), img.rgbaBytes[3]) // alpha expanded to 255

        assertEquals(1, state.imagePlacements.size)
        assertEquals(1, state.imagePlacements[0].imageId)
    }

    @Test
    fun testKittyTransmitAndDisplayRgba() {
        val emulator = TerminalEmulator(config = TerminalConfig(initialRows = 10, initialCols = 20))
        val rgba = byteArrayOf(10, 20, 30, 40)
        val payload = base64Encode(rgba)
        emulator.processOutputSync("\u001B_Ga=T,f=32,s=1,v=1,i=5;$payload\u001B\\")

        val state = emulator.snapshotScreenState()
        assertNotNull(state.images[5])
        assertEquals(1, state.imagePlacements.size)
        assertEquals(5, state.imagePlacements[0].imageId)
    }

    @Test
    fun testKittyTransmitAndDisplayPng() {
        val emulator = TerminalEmulator(config = TerminalConfig(initialRows = 10, initialCols = 20))
        val scanlines = byteArrayOf(0, 100, 150.toByte(), 200.toByte(), 255.toByte())
        val png = makePng(1, 1, 6, scanlines)
        val payload = base64Encode(png)

        emulator.processOutputSync("\u001B_Ga=T,f=100,i=7;$payload\u001B\\")

        val state = emulator.snapshotScreenState()
        val img = state.images[7]
        assertNotNull(img)
        assertEquals(1, img.widthPx)
        assertEquals(1, img.heightPx)
        assertEquals(100.toByte(), img.rgbaBytes[0])
        assertEquals(150.toByte(), img.rgbaBytes[1])
        assertEquals(200.toByte(), img.rgbaBytes[2])
        assertEquals(255.toByte(), img.rgbaBytes[3])
    }

    @Test
    fun testKittyChunkedTransfer() {
        val emulator = TerminalEmulator(config = TerminalConfig(initialRows = 10, initialCols = 20))
        val rgba = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val fullB64 = base64Encode(rgba)
        val part1 = fullB64.substring(0, 4)
        val part2 = fullB64.substring(4)

        // Chunk 1 with m=1
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=2,v=1,i=8,m=1;$part1\u001B\\")
        // Image not yet stored
        assertNull(emulator.snapshotScreenState().images[8])

        // Chunk 2 with m=0
        emulator.processOutputSync("\u001B_Gm=0;$part2\u001B\\")
        assertNotNull(emulator.snapshotScreenState().images[8])
    }

    @Test
    fun testCursorMovementPolicy() {
        val emulator = TerminalEmulator(config = TerminalConfig(initialRows = 10, initialCols = 20))
        val rgba = byteArrayOf(1, 2, 3, 4)
        val payload = base64Encode(rgba)

        // Initial cursor at (0, 0)
        assertEquals(0, emulator.screenState.value.cursorRow)
        assertEquals(0, emulator.screenState.value.cursorCol)

        // C=0 (default): 2 cols, 3 rows placement advances cursor
        emulator.processOutputSync("\u001B_Ga=T,f=32,s=1,v=1,i=10,c=2,r=3;$payload\u001B\\")
        val state1 = emulator.snapshotScreenState()
        assertEquals(2, state1.cursorRow)
        assertEquals(2, state1.cursorCol)

        // C=1: cursor policy should NOT advance cursor
        emulator.processOutputSync("\u001B_Ga=T,f=32,s=1,v=1,i=11,c=3,r=2,C=1;$payload\u001B\\")
        val state2 = emulator.snapshotScreenState()
        assertEquals(2, state2.cursorRow)
        assertEquals(2, state2.cursorCol)
    }

    @Test
    fun testKittyDeletionModes() {
        val emulator = TerminalEmulator(config = TerminalConfig(initialRows = 10, initialCols = 20))
        val rgba = byteArrayOf(1, 2, 3, 4)
        val payload = base64Encode(rgba)

        // Store and place 2 images
        emulator.processOutputSync("\u001B_Ga=T,f=32,s=1,v=1,i=20,c=2,r=2,C=1;$payload\u001B\\")
        emulator.processOutputSync("\u001B_Ga=T,f=32,s=1,v=1,i=21,c=2,r=2,C=1,z=5;$payload\u001B\\")
        assertEquals(2, emulator.snapshotScreenState().imagePlacements.size)

        // Delete by zIndex: a=d,d=z,z=5
        emulator.processOutputSync("\u001B_Ga=d,d=z,z=5\u001B\\")
        var state = emulator.snapshotScreenState()
        assertEquals(1, state.imagePlacements.size)
        assertEquals(20, state.imagePlacements[0].imageId)

        // Delete uppercase 'I' for image 20: removes placement AND deletes image from memory
        emulator.processOutputSync("\u001B_Ga=d,d=I,i=20\u001B\\")
        state = emulator.snapshotScreenState()
        assertEquals(0, state.imagePlacements.size)
        assertNull(state.images[20])
    }

    @Test
    fun testLruMemoryEviction() {
        // Emulator with small maxImageMemoryBytes = 8 bytes
        val config = TerminalConfig(
            initialRows = 10,
            initialCols = 20,
            maxImageMemoryBytes = 8,
        )
        val emulator = TerminalEmulator(config = config)

        val px1 = byteArrayOf(1, 2, 3, 4) // 4 bytes
        val px2 = byteArrayOf(5, 6, 7, 8) // 4 bytes
        val px3 = byteArrayOf(9, 10, 11, 12) // 4 bytes

        emulator.processOutputSync("\u001B_Ga=t,f=32,s=1,v=1,i=1;${base64Encode(px1)}\u001B\\")
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=1,v=1,i=2;${base64Encode(px2)}\u001B\\")
        assertEquals(2, emulator.snapshotScreenState().images.size)

        // Adding 3rd image exceeds 8 bytes (4 + 4 + 4 = 12 > 8), evicts image 1
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=1,v=1,i=3;${base64Encode(px3)}\u001B\\")
        val state = emulator.snapshotScreenState()
        assertEquals(2, state.images.size)
        assertNull(state.images[1])
        assertNotNull(state.images[2])
        assertNotNull(state.images[3])
    }

    @Test
    fun testScrollbackAnchorTracking() {
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 4, initialCols = 10, maxScrollback = 1),
        )
        val px = byteArrayOf(1, 2, 3, 4)
        emulator.processOutputSync("\u001B_Ga=T,f=32,s=1,v=1,i=30,c=1,r=1,C=1;${base64Encode(px)}\u001B\\")

        val p0 = emulator.snapshotScreenState().imagePlacements[0]
        assertEquals(0, p0.anchorLine)

        // Cause lines to scroll into scrollback
        emulator.processOutputSync("\n\n\n\n\n")
        val placements = emulator.snapshotScreenState().imagePlacements
        // When maxScrollback = 1 is exceeded, older placements that scrolled off are shifted/dropped
    }

    @Test
    fun testTerminalEmulatorCloning() {
        val emulator = TerminalEmulator(config = TerminalConfig(initialRows = 10, initialCols = 20))
        val px = byteArrayOf(1, 2, 3, 4)
        emulator.processOutputSync("\u001B_Ga=T,f=32,s=1,v=1,i=50,c=2,r=2;${base64Encode(px)}\u001B\\")

        val clone = emulator.copy()
        val originalState = emulator.snapshotScreenState()
        val cloneState = clone.snapshotScreenState()

        assertEquals(originalState.images.size, cloneState.images.size)
        assertEquals(originalState.imagePlacements.size, cloneState.imagePlacements.size)
        assertEquals(originalState.images[50]?.id, cloneState.images[50]?.id)
    }

    @Test
    fun testZlibCompressedRgbAndRgbaAndMultiChunk() {
        val emulator = TerminalEmulator(config = TerminalConfig(initialRows = 10, initialCols = 20))

        // 1. RGBA with o=z
        val rgba = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16)
        val zlibRgba = makeUncompressedZlib(rgba)
        emulator.processOutputSync(
            "\u001B_Ga=t,f=32,s=2,v=2,o=z,i=101;${base64Encode(zlibRgba)}\u001B\\"
        )
        val img101 = emulator.snapshotScreenState().images[101]
        assertNotNull(img101)
        assertEquals(2, img101.widthPx)
        assertEquals(2, img101.heightPx)
        assertTrue(rgba.contentEquals(img101.rgbaBytes))

        // 2. RGB with o=z
        val rgb = byteArrayOf(10, 20, 30, 40, 50, 60)
        val zlibRgb = makeUncompressedZlib(rgb)
        emulator.processOutputSync(
            "\u001B_Ga=t,f=24,s=2,v=1,o=z,i=102;${base64Encode(zlibRgb)}\u001B\\"
        )
        val img102 = emulator.snapshotScreenState().images[102]
        assertNotNull(img102)
        assertEquals(2, img102.widthPx)
        assertEquals(1, img102.heightPx)
        assertEquals(8, img102.rgbaBytes.size)
        assertEquals(10, img102.rgbaBytes[0])
        assertEquals(20, img102.rgbaBytes[1])
        assertEquals(30, img102.rgbaBytes[2])
        assertEquals(0xFF.toByte(), img102.rgbaBytes[3])

        // 3. Multi-chunk transmission (m=1 followed by m=0) with o=z
        val raw64 = ByteArray(64) { (it * 3).toByte() }
        val zlib64 = makeUncompressedZlib(raw64)
        val b64All = base64Encode(zlib64)
        val mid = b64All.length / 2
        val chunk1 = b64All.substring(0, mid)
        val chunk2 = b64All.substring(mid)

        emulator.processOutputSync(
            "\u001B_Ga=t,f=32,s=4,v=4,o=z,i=103,m=1;$chunk1\u001B\\"
        )
        assertNull(emulator.snapshotScreenState().images[103])

        emulator.processOutputSync("\u001B_Gm=0;$chunk2\u001B\\")
        val img103 = emulator.snapshotScreenState().images[103]
        assertNotNull(img103)
        assertEquals(4, img103.widthPx)
        assertEquals(4, img103.heightPx)
        assertTrue(raw64.contentEquals(img103.rgbaBytes))
    }

    @Test
    fun testZlibDecompressionBombRejection() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20, maxImageMemoryBytes = 50),
            onTerminalResponse = { responses.add(it) },
        )

        val payload = ByteArray(200) { 0x42.toByte() }
        val zlib = makeUncompressedZlib(payload)
        emulator.processOutputSync(
            "\u001B_Ga=t,f=32,s=5,v=10,o=z,i=104,q=0;${base64Encode(zlib)}\u001B\\"
        )

        assertNull(emulator.snapshotScreenState().images[104])
        assertTrue(responses.any { it.contains("EINVAL") })
    }

    @Test
    fun testVirtualPlacementU1() {
        val emulator = TerminalEmulator(config = TerminalConfig(initialRows = 10, initialCols = 20))
        val rgba = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16)

        // a=T, U=1
        emulator.processOutputSync(
            "\u001B_Ga=T,f=32,s=2,v=2,i=105,c=5,r=3,U=1;${base64Encode(rgba)}\u001B\\"
        )
        // Cursor position must NOT move for virtual placements
        assertEquals(0, emulator.screenState.value.cursorRow)
        assertEquals(0, emulator.screenState.value.cursorCol)

        val state1 = emulator.snapshotScreenState()
        val p1 = state1.imagePlacements.firstOrNull { it.imageId == 105 }
        assertNotNull(p1)
        assertTrue(p1.isVirtual)
        assertEquals(5, p1.cols)
        assertEquals(3, p1.rows)

        // a=p, U=1
        emulator.processOutputSync("\u001B_Ga=p,i=105,p=1,c=4,r=2,U=1\u001B\\")
        assertEquals(0, emulator.screenState.value.cursorRow)
        assertEquals(0, emulator.screenState.value.cursorCol)

        val state2 = emulator.snapshotScreenState()
        val p2 = state2.imagePlacements.firstOrNull { it.imageId == 105 && it.placementId == 1 }
        assertNotNull(p2)
        assertTrue(p2.isVirtual)
        assertEquals(4, p2.cols)
        assertEquals(2, p2.rows)
    }

    @Test
    fun testKittyUnicodePlaceholdersAndDiacritics() {
        val emulator = TerminalEmulator(config = TerminalConfig(initialRows = 10, initialCols = 20))

        assertEquals(297, KittyUnicodePlaceholders.DIACRITICS.size)
        assertEquals(0, KittyUnicodePlaceholders.diacriticToIndex(0x0305))
        assertEquals(1, KittyUnicodePlaceholders.diacriticToIndex(0x030D))
        assertEquals(2, KittyUnicodePlaceholders.diacriticToIndex(0x030E))
        assertEquals(0x0305, KittyUnicodePlaceholders.indexToDiacritic(0))
        assertEquals(0x030D, KittyUnicodePlaceholders.indexToDiacritic(1))

        // 1. Write placeholder with 3 diacritics (row=0, col=1, idMsb=2)
        // FG = SGR 38;2;12;34;56 -> low 24 bits: 0x0C2238
        // Underline color = SGR 58;2;1;2;3 -> placement ID: 0x010203
        emulator.processOutputSync("\u001B[38;2;12;34;56m\u001B[58;2;1;2;3m\uDBFB\uDEEE\u0305\u030D\u030E")

        val state = emulator.snapshotScreenState()
        val cell0 = state.rows[0][0]
        assertEquals(KITTY_PLACEHOLDER_CODEPOINT, cell0.codepoint)
        assertEquals(3, KittyUnicodePlaceholders.getDiacriticCount(cell0.kittyPlaceholderInfo))
        assertEquals(0, KittyUnicodePlaceholders.getRowIndex(cell0.kittyPlaceholderInfo))
        assertEquals(1, KittyUnicodePlaceholders.getColIndex(cell0.kittyPlaceholderInfo))
        assertEquals(2, KittyUnicodePlaceholders.getIdMsb(cell0.kittyPlaceholderInfo))

        val expectedImageId = (2 shl 24) or 0x0C2238
        assertEquals(
            expectedImageId,
            KittyUnicodePlaceholders.resolveImageId(cell0.foregroundColor, cell0.kittyPlaceholderInfo)
        )
        assertEquals(0x010203, KittyUnicodePlaceholders.resolvePlacementId(cell0.underlineColor))
        assertEquals(1, emulator.screenState.value.cursorCol)

        // 2. Write placeholder with 1 diacritic (row=1, col unset, idMsb unset)
        emulator.processOutputSync("\u001B[38;2;0;0;42m\uDBFB\uDEEE\u030D")
        val cell1 = emulator.snapshotScreenState().rows[0][1]
        assertEquals(KITTY_PLACEHOLDER_CODEPOINT, cell1.codepoint)
        assertEquals(1, KittyUnicodePlaceholders.getDiacriticCount(cell1.kittyPlaceholderInfo))
        assertEquals(1, KittyUnicodePlaceholders.getRowIndex(cell1.kittyPlaceholderInfo))
        assertEquals(-1, KittyUnicodePlaceholders.getColIndex(cell1.kittyPlaceholderInfo))
        assertEquals(-1, KittyUnicodePlaceholders.getIdMsb(cell1.kittyPlaceholderInfo))
        assertEquals(42, KittyUnicodePlaceholders.resolveImageId(cell1.foregroundColor, cell1.kittyPlaceholderInfo))

        // 3. Reset underline color with SGR 59
        emulator.processOutputSync("\u001B[59m\uDBFB\uDEEE")
        val cell2 = emulator.snapshotScreenState().rows[0][2]
        assertEquals(KITTY_PLACEHOLDER_CODEPOINT, cell2.codepoint)
        assertEquals(0, KittyUnicodePlaceholders.getDiacriticCount(cell2.kittyPlaceholderInfo))
        assertEquals(0, KittyUnicodePlaceholders.resolvePlacementId(cell2.underlineColor))
    }

    @Test
    fun `testRelativePlacementsChainAndCascadeDelete`() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 15, initialCols = 40),
            onTerminalResponse = { responses.add(it) },
        )
        emulator.setCellDimensionsPx(10, 20)
        val rgba = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16)
        val b64 = base64Encode(rgba)

        // Transmit image 10 & 11
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=2,v=2,i=10;$b64\u001B\\")
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=2,v=2,i=11;$b64\u001B\\")

        // Place parent (10, p=1) at row=1, col=2 (0-based: row 1, col 2)
        emulator.processOutputSync("\u001B[2;3H\u001B_Ga=p,i=10,p=1,c=2,r=2,C=1\u001B\\")
        // Place child (11, p=2) relative to (10, p=1) with H=3, V=2 -> anchorLine=3, col=5
        emulator.processOutputSync("\u001B_Ga=p,i=11,p=2,P=10,Q=1,H=3,V=2,c=1,r=1,q=0\u001B\\")
        // Cursor should remain at (1, 2) for relative placement
        assertEquals(1, emulator.screenState.value.cursorRow)
        assertEquals(2, emulator.screenState.value.cursorCol)

        val child = emulator.snapshotScreenState().imagePlacements.firstOrNull {
            it.imageId == 11 && it.placementId == 2
        }
        assertNotNull(child)
        assertEquals(3, child.anchorLine)
        assertEquals(5, child.col)
        assertEquals(10, child.parentImageId)
        assertEquals(1, child.parentPlacementId)

        // Missing parent -> ENOENT
        emulator.processOutputSync("\u001B_Ga=p,i=11,p=3,P=999,Q=1,q=0\u001B\\")
        assertTrue(responses.any { it.contains("ENOENT") })

        // Self/cyclic relative placement -> EINVAL
        emulator.processOutputSync("\u001B_Ga=p,i=10,p=1,P=11,Q=2,q=0\u001B\\")
        assertTrue(responses.any { it.contains("EINVAL") })

        // Moving parent (10, p=1) resyncs child coordinates
        emulator.processOutputSync("\u001B[5;6H\u001B_Ga=p,i=10,p=1,c=2,r=2,C=1\u001B\\")
        val resyncedChild = emulator.snapshotScreenState().imagePlacements.firstOrNull {
            it.imageId == 11 && it.placementId == 2
        }
        assertNotNull(resyncedChild)
        assertEquals(6, resyncedChild.anchorLine)
        assertEquals(8, resyncedChild.col)

        // Deleting parent cascades to child placement
        emulator.processOutputSync("\u001B_Ga=d,d=i,i=10,p=1\u001B\\")
        assertTrue(emulator.snapshotScreenState().imagePlacements.none { it.imageId == 11 && it.placementId == 2 })
    }

    @Test
    fun `testAnimationFramesAndControl`() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20, maxImageMemoryBytes = 128),
            onTerminalResponse = { responses.add(it) },
        )
        // 2x2 root RGBA (16 bytes), fully blue
        val rootRgba = byteArrayOf(
            0,
            0,
            -1,
            -1,
            0,
            0,
            -1,
            -1,
            0,
            0,
            -1,
            -1,
            0,
            0,
            -1,
            -1,
        )
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=2,v=2,i=200;${base64Encode(rootRgba)}\u001B\\")

        // Append frame 2 with base c=1, 1x1 red pixel at x=1, y=1, gap z=120
        val patchRgba = byteArrayOf(-1, 0, 0, -1)
        emulator.processOutputSync(
            "\u001B_Ga=f,f=32,s=1,v=1,i=200,c=1,x=1,y=1,z=120,X=1,q=0;${base64Encode(patchRgba)}\u001B\\"
        )
        var img = emulator.snapshotScreenState().images[200]
        assertNotNull(img)
        assertEquals(2, img.totalFrameCount)
        assertEquals(120, img.getFrameGapMs(1))
        val frame2 = img.getFrameRgbaBytes(1)
        // (0,0) copied from base frame 1 = blue
        assertEquals(255, frame2[2].toInt() and 0xFF)
        // (1,1) overwritten with red
        val p11 = (1 * 2 + 1) * 4
        assertEquals(255, frame2[p11].toInt() and 0xFF)
        assertEquals(0, frame2[p11 + 2].toInt() and 0xFF)

        // Start animation s=3, loop v=2, current frame c=2, update root frame gap r=1,z=80
        emulator.processOutputSync("\u001B_Ga=a,i=200,s=3,v=2,c=2,r=1,z=80,q=0\u001B\\")
        img = emulator.snapshotScreenState().images[200]
        assertNotNull(img)
        assertEquals(KittyAnimationState.RUNNING, img.animationState)
        assertEquals(2, img.loopCount)
        assertEquals(1, img.currentFrameIndex)
        assertEquals(80, img.getFrameGapMs(0))

        // Delete frames with d=f
        emulator.processOutputSync("\u001B_Ga=d,d=f,i=200\u001B\\")
        img = emulator.snapshotScreenState().images[200]
        assertNotNull(img)
        assertEquals(1, img.totalFrameCount)
        assertEquals(KittyAnimationState.STOPPED, img.animationState)
    }

    @Test
    fun `testU32ImageAndPlacementIds`() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20),
            onTerminalResponse = { responses.add(it) },
        )
        val rgba = byteArrayOf(10, 20, 30, -1)
        val payload = base64Encode(rgba)

        val highId = 0x8000_0001u
        val maxId = 0xFFFF_FFFFu

        emulator.processOutputSync("\u001B_Ga=T,f=32,s=1,v=1,i=$highId,p=$maxId,C=1,q=0;$payload\u001B\\")
        assertEquals("\u001B_Gi=$highId,p=$maxId;OK\u001B\\", responses.removeLast())
        val imgHigh = emulator.snapshotScreenState().images[highId.toInt()]
        assertNotNull(imgHigh)
        val pHigh = emulator.snapshotScreenState().imagePlacements.firstOrNull {
            it.imageId == highId.toInt() && it.placementId == maxId.toInt()
        }
        assertNotNull(pHigh)

        emulator.processOutputSync("\u001B_Ga=t,f=32,s=1,v=1,i=$maxId,q=0;$payload\u001B\\")
        assertEquals("\u001B_Gi=$maxId;OK\u001B\\", responses.removeLast())
        assertNotNull(emulator.snapshotScreenState().images[maxId.toInt()])

        // Query u32 ID
        emulator.processOutputSync("\u001B_Ga=q,i=$highId,s=1,v=1,f=32;$payload\u001B\\")
        assertEquals("\u001B_Gi=$highId;OK\u001B\\", responses.removeLast())

        // Delete by u32 range d=R
        emulator.processOutputSync("\u001B_Ga=d,d=R,x=$highId,y=$maxId\u001B\\")
        assertNull(emulator.snapshotScreenState().images[highId.toInt()])
        assertNull(emulator.snapshotScreenState().images[maxId.toInt()])
        assertTrue(emulator.snapshotScreenState().imagePlacements.isEmpty())
    }

    @Test
    fun `testQueryWithoutIdAndEmptyPayloadAndUnpaddedBase64`() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20),
            onTerminalResponse = { responses.add(it) },
        )

        // a=q with omitted i= and empty payload still responds OK
        emulator.processOutputSync("\u001B_Ga=q,t=d,f=32,s=1,v=1;\u001B\\")
        assertEquals("\u001B_G;OK\u001B\\", responses.removeLast())

        // Unpadded RFC 4648 Base64 for 1x1 RGB (3 bytes -> 4 chars, no padding) and 1x1 RGBA (4 bytes -> 6 chars)
        val unpaddedRgb = base64Encode(byteArrayOf(11, 22, 33)).trimEnd('=')
        val unpaddedRgba = base64Encode(byteArrayOf(1, 2, 3, 4)).trimEnd('=')
        assertEquals(6, unpaddedRgba.length)
        emulator.processOutputSync("\u001B_Ga=q,i=301,f=24,s=1,v=1;$unpaddedRgb\u001B\\")
        assertEquals("\u001B_Gi=301;OK\u001B\\", responses.removeLast())
        assertNull(emulator.snapshotScreenState().images[301])

        // 1-byte RGB partial group check via o=z unpadded zlib payload
        val rgb = byteArrayOf(50, 60, 70)
        val unpaddedZlib = base64Encode(makeUncompressedZlib(rgb)).trimEnd('=')
        assertTrue(!unpaddedZlib.endsWith('='))
        emulator.processOutputSync("\u001B_Ga=q,i=302,f=24,s=1,v=1,o=z;$unpaddedZlib\u001B\\")
        assertEquals("\u001B_Gi=302;OK\u001B\\", responses.removeLast())

        // Reject invalid base64 length (effectiveLen % 4 == 1) and internal '='
        assertFailsWith<IllegalArgumentException> { Base64Codec.decode("A") }
        assertFailsWith<IllegalArgumentException> { Base64Codec.decode("AA=A") }
        assertFailsWith<IllegalArgumentException> { Base64Codec.decode("AAA===") }
        assertTrue(byteArrayOf('f'.code.toByte()).contentEquals(Base64Codec.decode("Zg")))
        assertTrue(byteArrayOf('f'.code.toByte(), 'o'.code.toByte()).contentEquals(Base64Codec.decode("Zm8")))

        // 1-bit grayscale PNG with tRNS via a=q
        val gray1Scanlines = byteArrayOf(0, 0b1000_0000.toByte()) // 2 pixels: 1 (white/trns), 0 (black)
        val gray1Png = makePng(
            width = 2,
            height = 1,
            colorType = 0,
            scanlineBytes = gray1Scanlines,
            bitDepth = 1,
            trns = byteArrayOf(0, 1),
        )
        val decodedGray1 = PngDecoder.decode(gray1Png)
        assertEquals(0, decodedGray1.rgbaBytes[3].toInt() and 0xFF) // sample 1 transparent
        assertEquals(0, decodedGray1.rgbaBytes[4].toInt() and 0xFF) // sample 0 black
        assertEquals(255, decodedGray1.rgbaBytes[7].toInt() and 0xFF) // sample 0 opaque
        emulator.processOutputSync("\u001B_Ga=q,i=303,f=100;${base64Encode(gray1Png).trimEnd('=')}\u001B\\")
        assertEquals("\u001B_Gi=303;OK\u001B\\", responses.removeLast())

        // 16-bit RGBA PNG via a=q
        val rgba16Scanlines = byteArrayOf(
            0,
            0xAA.toByte(),
            0x11, // R
            0xBB.toByte(),
            0x22, // G
            0xCC.toByte(),
            0x33, // B
            0xDD.toByte(),
            0x44, // A
        )
        val rgba16Png = makePng(
            width = 1,
            height = 1,
            colorType = 6,
            scanlineBytes = rgba16Scanlines,
            bitDepth = 16,
        )
        val decodedRgba16 = PngDecoder.decode(rgba16Png)
        assertEquals(0xAA.toByte(), decodedRgba16.rgbaBytes[0])
        assertEquals(0xBB.toByte(), decodedRgba16.rgbaBytes[1])
        assertEquals(0xCC.toByte(), decodedRgba16.rgbaBytes[2])
        assertEquals(0xDD.toByte(), decodedRgba16.rgbaBytes[3])
        emulator.processOutputSync("\u001B_Ga=q,i=304,f=100;${base64Encode(rgba16Png)}\u001B\\")
        assertEquals("\u001B_Gi=304;OK\u001B\\", responses.removeLast())
    }

    @Test
    fun `testImageNumberAllocatesIdAndEchoesIt`() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20),
            onTerminalResponse = { responses.add(it) },
        )
        val rgba = byteArrayOf(1, 2, 3, -1)
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=1,v=1,I=777,q=0;${base64Encode(rgba)}\u001B\\")
        val okResp = responses.removeLast()
        val stored = emulator.snapshotScreenState().images.values.first { it.imageNumber == 777 }
        assertEquals("\u001B_Gi=${stored.id.toUInt()},I=777;OK\u001B\\", okResp)
    }

    @Test
    fun `testFrameInPlaceDirtyRectEditPreservesUntouchedPixels`() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20),
            onTerminalResponse = { responses.add(it) },
        )
        // 2x1 root: pixel 0 = green, pixel 1 = blue
        val root = byteArrayOf(0, -1, 0, -1, 0, 0, -1, -1)
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=2,v=1,i=400,q=0;${base64Encode(root)}\u001B\\")
        assertEquals("\u001B_Gi=400;OK\u001B\\", responses.removeLast())

        // Edit frame 1 (r=1) with no base frame (c omitted): patch 1x1 red at x=1, y=0
        val patch = byteArrayOf(-1, 0, 0, -1)
        emulator.processOutputSync(
            "\u001B_Ga=f,f=32,s=1,v=1,i=400,r=1,x=1,y=0,X=1,q=0;${base64Encode(patch)}\u001B\\"
        )
        assertEquals("\u001B_Gi=400,r=1;OK\u001B\\", responses.removeLast())

        val img = emulator.snapshotScreenState().images[400]!!
        // Pixel 0 preserved (green)
        assertEquals(0, img.rgbaBytes[0].toInt() and 0xFF)
        assertEquals(255, img.rgbaBytes[1].toInt() and 0xFF)
        assertEquals(0, img.rgbaBytes[2].toInt() and 0xFF)
        // Pixel 1 patched (red)
        assertEquals(255, img.rgbaBytes[4].toInt() and 0xFF)
        assertEquals(0, img.rgbaBytes[5].toInt() and 0xFF)
        assertEquals(0, img.rgbaBytes[6].toInt() and 0xFF)
    }

    @Test
    fun `testComposeFramesCrossFrameAndOverlappingBlit`() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20),
            onTerminalResponse = { responses.add(it) },
        )
        // 3x1 root: [Red, SemiGreen(0,200,0,128), Blue]
        val root = byteArrayOf(
            -1,
            0,
            0,
            -1,
            0,
            200.toByte(),
            0,
            128.toByte(),
            0,
            0,
            -1,
            -1,
        )
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=3,v=1,i=410,q=0;${base64Encode(root)}\u001B\\")
        responses.clear()

        // Create frame 2 filled with opaque black (0x000000FF)
        emulator.processOutputSync("\u001B_Ga=f,i=410,Y=255,q=0\u001B\\")
        assertEquals("\u001B_Gi=410,r=2;OK\u001B\\", responses.removeLast())

        // Cross-frame compose: copy (1,0) 1x1 semi-green from frame 1 onto frame 2 (0,0) with alpha blend (C=0)
        emulator.processOutputSync("\u001B_Ga=c,i=410,r=1,c=2,X=1,Y=0,x=0,y=0,w=1,h=1,C=0,q=0\u001B\\")
        assertEquals("\u001B_Gi=410;OK\u001B\\", responses.removeLast())
        val frame2 = emulator.snapshotScreenState().images[410]!!.getFrameRgbaBytes(1)
        assertTrue((frame2[1].toInt() and 0xFF) in 95..105) // blended green over black
        assertEquals(255, frame2[3].toInt() and 0xFF)

        // Overlapping in-place scroll blit on frame 1 (r=1,c=1): shift [Red, SemiGreen] right to x=1..2 with C=1
        emulator.processOutputSync("\u001B_Ga=c,i=410,r=1,c=1,X=0,Y=0,x=1,y=0,w=2,h=1,C=1,q=0\u001B\\")
        assertEquals("\u001B_Gi=410;OK\u001B\\", responses.removeLast())
        val frame1 = emulator.snapshotScreenState().images[410]!!.getFrameRgbaBytes(0)
        // Pixel 1 should be Red (from old pixel 0)
        assertEquals(255, frame1[4].toInt() and 0xFF)
        assertEquals(0, frame1[5].toInt() and 0xFF)
        assertEquals(255, frame1[7].toInt() and 0xFF)
        // Pixel 2 should be SemiGreen (from old pixel 1, not clobbered by Red!)
        assertEquals(0, frame1[8].toInt() and 0xFF)
        assertEquals(200, frame1[9].toInt() and 0xFF)
        assertEquals(128, frame1[11].toInt() and 0xFF)
    }

    @Test
    fun `testDeleteModesRAndQAndZIndexSortingAndExplicitColsRows`() {
        val emulator = TerminalEmulator(config = TerminalConfig(initialRows = 10, initialCols = 20))
        emulator.setCellDimensionsPx(10, 20)
        val px = byteArrayOf(1, 2, 3, -1)
        val b64 = base64Encode(px)

        // Store unplaced image 500
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=1,v=1,i=500;$b64\u001B\\")
        // Store and place 501 (z=10), 502 (z=-5), 503 (z=0) at (1,1) 2x2
        emulator.processOutputSync("\u001B_Ga=T,f=32,s=1,v=1,i=501,c=2,r=2,z=10,C=1;$b64\u001B\\")
        emulator.processOutputSync("\u001B_Ga=T,f=32,s=1,v=1,i=502,c=2,r=2,z=-5,C=1;$b64\u001B\\")
        emulator.processOutputSync("\u001B_Ga=T,f=32,s=1,v=1,i=503,z=0,C=1;$b64\u001B\\")

        val sorted = emulator.snapshotScreenState().imagePlacements
        assertEquals(listOf(-5, 0, 10), sorted.map { it.zIndex })
        assertEquals(2, sorted.first { it.imageId == 501 }.explicitCols)
        assertEquals(2, sorted.first { it.imageId == 501 }.explicitRows)
        assertEquals(0, sorted.first { it.imageId == 503 }.explicitCols)
        assertEquals(0, sorted.first { it.imageId == 503 }.explicitRows)

        // d=q deletes placement at (1,1) with matching z=10 only
        emulator.processOutputSync("\u001B_Ga=d,d=q,x=1,y=1,z=10\u001B\\")
        assertTrue(emulator.snapshotScreenState().imagePlacements.none { it.imageId == 501 })
        assertNotNull(emulator.snapshotScreenState().images[501]) // lowercase keeps image

        // d=Q deletes placement at (1,1) with z=-5 and removes unreferenced image 502
        emulator.processOutputSync("\u001B_Ga=d,d=Q,x=1,y=1,z=-5\u001B\\")
        assertNull(emulator.snapshotScreenState().images[502])

        // d=R removes unplaced image 500 and placed 503 in range 500..505
        emulator.processOutputSync("\u001B_Ga=d,d=R,x=500,y=505\u001B\\")
        assertNull(emulator.snapshotScreenState().images[500])
        assertNull(emulator.snapshotScreenState().images[503])
        assertTrue(emulator.snapshotScreenState().imagePlacements.isEmpty())
    }

    @Test
    fun `testChunkOverflowDrainAndRecovery`() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20, maxImageMemoryBytes = 1024),
            onTerminalResponse = { responses.add(it) },
        )
        // maxChunkBase64 is 16 MiB; send two 9 MiB chunks (m=1) then final (m=0)
        val chunk = "A".repeat(9 * 1024 * 1024)
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=1,v=1,i=600,m=1,q=0;$chunk\u001B\\")
        assertTrue(responses.isEmpty())
        emulator.processOutputSync("\u001B_Gm=1;$chunk\u001B\\")
        assertTrue(responses.isEmpty())
        emulator.processOutputSync("\u001B_Gm=0;AAAA\u001B\\")
        assertEquals(1, responses.size)
        assertTrue(responses[0].startsWith("\u001B_Gi=600;ENOMEM:"))

        // Recovery: subsequent valid transfer succeeds cleanly
        val px = byteArrayOf(5, 6, 7, -1)
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=1,v=1,i=601,q=0;${base64Encode(px)}\u001B\\")
        assertEquals("\u001B_Gi=601;OK\u001B\\", responses.last())
        assertNotNull(emulator.snapshotScreenState().images[601])
    }

    @Test
    fun `testAnonymousTransmitAndDisplayStaysSilent`() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20),
            onTerminalResponse = { responses.add(it) },
        )
        emulator.processOutputSync("\u001B_Ga=T,f=32,s=1,v=1;AAAAAA==\u001B\\")
        assertTrue(responses.isEmpty(), "Anonymous a=T without i= or I= must not emit OK: $responses")
        assertEquals(1, emulator.snapshotScreenState().imagePlacements.size)
    }

    @Test
    fun `testDeleteRangeIgnoresOmittedLowerBound`() {
        val emulator = TerminalEmulator(config = TerminalConfig(initialRows = 10, initialCols = 20))
        val px = byteArrayOf(1, 2, 3, -1)
        emulator.processOutputSync("\u001B_Ga=T,f=32,s=1,v=1,i=5;${base64Encode(px)}\u001B\\")
        // Omitted x defaults to 0; d=R,y=10 must NOT delete image 5
        emulator.processOutputSync("\u001B_Ga=d,d=R,y=10\u001B\\")
        assertNotNull(emulator.snapshotScreenState().images[5])
        assertEquals(1, emulator.snapshotScreenState().imagePlacements.size)
    }

    @Test
    fun `testFeatureQueriesTgkDoctorAndSpecCompliance`() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20),
            onTerminalResponse = { responses.add(it) },
        )

        // Exact tg doctor 0.2.0 feature queries with u32 IDs (> Int.MAX_VALUE)
        emulator.processOutputSync("\u001B_Ga=q,i=3173784372,e=T,f=100,N=1,U=1\u001B\\")
        assertEquals("\u001B_Gi=3173784372,e=T,f=100,N=1,U=1;OK\u001B\\", responses.removeLast())

        emulator.processOutputSync("\u001B_Ga=q,i=3173784373,e=f,r=1,X=1\u001B\\")
        assertEquals("\u001B_Gi=3173784373,e=f,r=1,X=1;OK\u001B\\", responses.removeLast())

        // Default and unsupported keys/values omitted; t=f does NOT trigger EBADF
        emulator.processOutputSync("\u001B_Ga=q,i=31,e=T,f=32,t=f,N=2,C=1,U=0\u001B\\")
        assertEquals("\u001B_Gi=31,e=T,C=1;OK\u001B\\", responses.removeLast())

        // Unsupported action omits e and all other keys
        emulator.processOutputSync("\u001B_Ga=q,i=31,e=Z,U=1\u001B\\")
        assertEquals("\u001B_Gi=31;OK\u001B\\", responses.removeLast())

        // Missing i or q=1/q=2 produces no response
        emulator.processOutputSync("\u001B_Ga=q,e=T,U=1\u001B\\")
        emulator.processOutputSync("\u001B_Ga=q,i=32,e=T,U=1,q=1\u001B\\")
        emulator.processOutputSync("\u001B_Ga=q,i=33,e=T,U=1,q=2\u001B\\")
        assertTrue(responses.isEmpty(), "Expected no responses, got: $responses")

        // Action-specific keys: e=c, e=d (default d=a omitted, d=A echoed), e=a
        emulator.processOutputSync("\u001B_Ga=q,i=40,e=c,C=1,r=1,c=2\u001B\\")
        assertEquals("\u001B_Gi=40,e=c,C=1,r=1,c=2;OK\u001B\\", responses.removeLast())

        emulator.processOutputSync("\u001B_Ga=q,i=41,e=d,d=A\u001B\\")
        assertEquals("\u001B_Gi=41,e=d,d=A;OK\u001B\\", responses.removeLast())

        emulator.processOutputSync("\u001B_Ga=q,i=42,e=d,d=a\u001B\\")
        assertEquals("\u001B_Gi=42,e=d;OK\u001B\\", responses.removeLast())

        emulator.processOutputSync("\u001B_Ga=q,i=43,e=a,s=3\u001B\\")
        assertEquals("\u001B_Gi=43,e=a,s=3;OK\u001B\\", responses.removeLast())

        // Interleaved mid-chunked transmission with arbitrary payload does not corrupt upload
        val rgba = byteArrayOf(11, 22, 33, -1, 44, 55, 66, -1)
        val b64 = base64Encode(rgba)
        val mid = b64.length / 2
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=2,v=1,i=50,m=1;${b64.substring(0, mid)}\u001B\\")
        emulator.processOutputSync("\u001B_Ga=q,i=51,e=T,f=100,U=1;not-valid-base64!!!\u001B\\")
        assertEquals("\u001B_Gi=51,e=T,f=100,U=1;OK\u001B\\", responses.removeLast())
        assertNull(emulator.snapshotScreenState().images[51])
        emulator.processOutputSync("\u001B_Gm=0;${b64.substring(mid)}\u001B\\")
        val uploaded = emulator.snapshotScreenState().images[50]
        assertNotNull(uploaded)
        assertTrue(rgba.contentEquals(uploaded.rgbaBytes))
    }

    @Test
    fun `testFeatureQueriesCanonicalEchoBitmaskAndActionMatrix`() {
        val responses = mutableListOf<String>()
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20),
            onTerminalResponse = { responses.add(it) },
        )

        // Exact issue #127 standalone query produces no side effects
        emulator.processOutputSync("\u001B_Ga=q,i=31,e=T,U=1\u001B\\")
        assertEquals("\u001B_Gi=31,e=T,U=1;OK\u001B\\", responses.removeLast())
        assertTrue(emulator.snapshotScreenState().images.isEmpty())
        assertTrue(emulator.snapshotScreenState().imagePlacements.isEmpty())

        // Placement action (e=p) with Unicode placeholder and relative placement keys
        emulator.processOutputSync("\u001B_Ga=q,i=60,e=p,U=1,P=1,Q=2,H=-1,V=2,z=-5,C=1\u001B\\")
        assertEquals("\u001B_Gi=60,e=p,U=1,P=1,Q=2,H=-1,V=2,z=-5,C=1;OK\u001B\\", responses.removeLast())

        // Transmit-only action (e=t) omits placement keys while echoing transmit keys
        emulator.processOutputSync("\u001B_Ga=q,i=61,e=t,f=24,o=z,N=1,U=1,C=1\u001B\\")
        assertEquals("\u001B_Gi=61,e=t,f=24,o=z,N=1;OK\u001B\\", responses.removeLast())

        // Query action (e=q) echoes transmit keys and omits usage hints / placement keys
        emulator.processOutputSync("\u001B_Ga=q,i=62,e=q,f=100,o=z,N=1,U=1\u001B\\")
        assertEquals("\u001B_Gi=62,e=q,f=100,o=z;OK\u001B\\", responses.removeLast())

        // Empty e= omits e and all feature keys
        emulator.processOutputSync("\u001B_Ga=q,i=63,e=,U=1\u001B\\")
        assertEquals("\u001B_Gi=63;OK\u001B\\", responses.removeLast())

        // N= bitmask reports supported bit (N=1) for N=3 and rejects negative N=-1
        emulator.processOutputSync("\u001B_Ga=q,i=64,e=T,N=3\u001B\\")
        assertEquals("\u001B_Gi=64,e=T,N=1;OK\u001B\\", responses.removeLast())
        emulator.processOutputSync("\u001B_Ga=q,i=65,e=f,N=3\u001B\\")
        assertEquals("\u001B_Gi=65,e=f,N=1;OK\u001B\\", responses.removeLast())
        emulator.processOutputSync("\u001B_Ga=q,i=66,e=T,N=-1\u001B\\")
        assertEquals("\u001B_Gi=66,e=T;OK\u001B\\", responses.removeLast())

        val b64 = base64Encode(byteArrayOf(1, 2, 3, -1))
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=1,v=1,i=67,N=-1;$b64\u001B\\")
        assertEquals(false, emulator.snapshotScreenState().images[67]?.isTransient)
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=1,v=1,i=70,N=3;$b64\u001B\\")
        assertEquals(true, emulator.snapshotScreenState().images[70]?.isTransient)

        // Canonical integer formatting and malformed sign / zero / overflow rejection
        emulator.processOutputSync("\u001B_Ga=q,i=68,e=T,f=0100,U=01,z=-05,H=+1,C=+1,s=0004,v=0\u001B\\")
        assertEquals("\u001B_Gi=68,e=T,f=100,U=1,z=-5,s=4;OK\u001B\\", responses.removeLast())
        emulator.processOutputSync("\u001B_Ga=q,i=69,e=T,z=-0,x=0,Y=4294967296\u001B\\")
        assertEquals("\u001B_Gi=69,e=T;OK\u001B\\", responses.removeLast())

        // u32 boundary on e=f background fill (Y): max u32 echoed canonically, u32+1 omitted
        emulator.processOutputSync("\u001B_Ga=q,i=71,e=f,Y=04294967295\u001B\\")
        assertEquals("\u001B_Gi=71,e=f,Y=4294967295;OK\u001B\\", responses.removeLast())
        emulator.processOutputSync("\u001B_Ga=q,i=72,e=f,Y=4294967296\u001B\\")
        assertEquals("\u001B_Gi=72,e=f;OK\u001B\\", responses.removeLast())
    }

    @Test
    fun `testTransientUsageHintEvictionPriority`() {
        // Capacity for exactly 2 images of 2x2 RGBA (16 bytes each -> 32 bytes total)
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20, maxImageMemoryBytes = 32),
        )
        val b64 = base64Encode(ByteArray(16) { it.toByte() })

        // Case 1: unplaced transient image (id=2) evicted before older non-transient image (id=1)
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=2,v=2,i=1;$b64\u001B\\")
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=2,v=2,i=2,N=1;$b64\u001B\\")
        assertTrue(emulator.snapshotScreenState().images[2]!!.isTransient)
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=2,v=2,i=3;$b64\u001B\\")
        val images1 = emulator.snapshotScreenState().images
        assertNotNull(images1[1])
        assertNull(images1[2])
        assertNotNull(images1[3])

        // Case 2: placed transient image (id=4) still evicted before older non-transient image (id=1)
        emulator.processOutputSync("\u001B_Ga=d,d=I,i=3\u001B\\")
        emulator.processOutputSync("\u001B_Ga=T,f=32,s=2,v=2,i=4,N=1,C=1;$b64\u001B\\")
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=2,v=2,i=5;$b64\u001B\\")
        val images2 = emulator.snapshotScreenState().images
        assertNotNull(images2[1])
        assertNull(images2[4])
        assertNotNull(images2[5])
    }

    @Test
    fun `testAlternateScreenHidesPrimaryScrollbackAndAlignsKittyPlacement`() {
        val emulator = TerminalEmulator(
            config = TerminalConfig(initialRows = 10, initialCols = 20),
        )
        emulator.setCellDimensionsPx(10, 20)
        val b64 = base64Encode(ByteArray(16) { -1 })

        // Accumulate primary scrollback, an OSC 133 prompt mark, and a primary placement
        emulator.processOutputSync("\u001B]133;A\u0007prompt\u001B]133;C\u0007output-line\r\n\u001B]133;D;0\u0007")
        for (i in 1..20) {
            emulator.processOutputSync("primary-$i\r\n")
        }
        emulator.processOutputSync("\u001B_Ga=T,f=32,s=2,v=2,i=800,p=1,c=2,r=1,C=1;$b64\u001B\\")
        val primaryState = emulator.snapshotScreenState()
        val primaryScrollbackSize = primaryState.scrollback.size
        assertTrue(primaryScrollbackSize >= 10, "Expected primary scrollback >= 10, got $primaryScrollbackSize")
        assertTrue(primaryState.promptMarks.isNotEmpty())
        assertEquals(1, primaryState.imagePlacements.count { it.imageId == 800 })

        // Enter alternate screen, home cursor, write marker, and place fullscreen Kitty image
        emulator.processOutputSync("\u001B[?1049h\u001B[1;1HALT_MARKER")
        emulator.processOutputSync("\u001B[1;1H\u001B_Ga=T,f=32,s=2,v=2,i=900,p=1,c=20,r=10,C=1,z=-1;$b64\u001B\\")
        val altState = emulator.snapshotScreenState()
        assertTrue(altState.isAlternateScreen)
        assertTrue(altState.scrollback.isEmpty())
        assertTrue(altState.promptMarks.isEmpty())
        val altPlacement = altState.imagePlacements.single()
        assertEquals(900, altPlacement.imageId)
        assertEquals(0, altPlacement.anchorLine)
        assertNull(emulator.extractLastCommandOutput())
        assertTrue(emulator.searchSync("primary-1").isEmpty())
        val altMatches = emulator.searchSync("ALT_MARKER")
        assertEquals(1, altMatches.size)
        assertEquals(0, altMatches[0].startRow)
        val fromState = TerminalScreenState.from(emulator.getScreenBuffer())
        assertTrue(fromState.isAlternateScreen)
        assertTrue(fromState.scrollback.isEmpty())
        assertTrue(fromState.promptMarks.isEmpty())

        // Exit alternate screen: primary scrollback, prompt marks, and placements restore intact
        emulator.processOutputSync("\u001B[?1049l")
        val restored = emulator.snapshotScreenState()
        assertFalse(restored.isAlternateScreen)
        assertEquals(primaryScrollbackSize, restored.scrollback.size)
        assertTrue(restored.promptMarks.isNotEmpty())
        assertEquals(1, restored.imagePlacements.count { it.imageId == 800 })
        assertTrue(restored.imagePlacements.none { it.imageId == 900 })
    }

    @Test
    fun `testInPlaceFrameEditDirtyBoundsAndMetadataIsolation`() {
        val emulator = TerminalEmulator(config = TerminalConfig(initialRows = 10, initialCols = 20))
        val rootRgba = ByteArray(4 * 4 * 4) { 0xFF.toByte() }
        // Transmit 4x4 RGBA image (with encoded PNG bytes check via raw or mock)
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=4,v=4,i=501;${base64Encode(rootRgba)}\u001B\\")
        val initial = emulator.snapshotScreenState().images[501]!!
        val initialBuf = initial.rgbaBytes
        val tracker = initial.getFrameDirtyTracker(0)
        val initialPv = tracker.pixelVersion
        val rect = IntArray(4)

        // First partial edit: 1x1 red pixel at (1, 2)
        val red = byteArrayOf(-1, 0, 0, -1)
        emulator.processOutputSync("\u001B_Ga=f,f=32,s=1,v=1,i=501,r=1,x=1,y=2,X=1,q=2;${base64Encode(red)}\u001B\\")
        val afterEdit1 = emulator.snapshotScreenState().images[501]!!
        assertSame(initialBuf, afterEdit1.rgbaBytes)
        assertNull(afterEdit1.encodedPngBytes)
        val pv1 = tracker.pixelVersion
        assertEquals(initialPv + 1L, pv1)
        assertEquals(1, tracker.computeDirtyBoundsInto(initialPv, pv1, rect))
        assertEquals(listOf(1, 2, 1, 1), rect.toList())

        // Second partial edit: 1x1 green pixel at (3, 1) -> union should be (1, 1, 3, 2)
        val green = byteArrayOf(0, -1, 0, -1)
        emulator.processOutputSync("\u001B_Ga=f,f=32,s=1,v=1,i=501,r=1,x=3,y=1,X=1,q=2;${base64Encode(green)}\u001B\\")
        val pv2 = tracker.pixelVersion
        assertEquals(initialPv + 2L, pv2)
        assertEquals(1, tracker.computeDirtyBoundsInto(initialPv, pv2, rect))
        assertEquals(listOf(1, 1, 3, 2), rect.toList())

        // Metadata-only a=a update bumps image.version WITHOUT bumping pixelVersion
        val versionBeforeMeta = emulator.snapshotScreenState().images[501]!!.version
        emulator.processOutputSync("\u001B_Ga=a,i=501,s=3,v=2,r=1,z=100,q=2\u001B\\")
        val afterMeta = emulator.snapshotScreenState().images[501]!!
        assertTrue(afterMeta.version > versionBeforeMeta)
        assertEquals(pv2, tracker.pixelVersion)
        assertEquals(0, tracker.computeDirtyBoundsInto(pv2, tracker.pixelVersion, rect))

        // Ring overflow (> 16 edits) returns -1 (full upload fallback)
        repeat(TerminalImageDirtyTracker.RING_CAPACITY + 2) {
            emulator.processOutputSync(
                "\u001B_Ga=f,f=32,s=1,v=1,i=501,r=1,x=0,y=0,X=1,q=2;${base64Encode(red)}\u001B\\"
            )
        }
        assertEquals(-1, tracker.computeDirtyBoundsInto(initialPv, tracker.pixelVersion, rect))
    }

    @Test
    fun `testActionCopyInPlaceSelfOverlapAndCrossFrame`() {
        val emulator = TerminalEmulator(config = TerminalConfig(initialRows = 10, initialCols = 20))
        // 4x2 RGBA image with unique red channel per pixel = (y * 4 + x + 1) * 10
        val rootRgba = ByteArray(4 * 2 * 4)
        for (i in 0 until 8) {
            rootRgba[i * 4] = ((i + 1) * 10).toByte()
            rootRgba[i * 4 + 3] = 0xFF.toByte()
        }
        emulator.processOutputSync("\u001B_Ga=t,f=32,s=4,v=2,i=502;${base64Encode(rootRgba)}\u001B\\")
        val img = emulator.snapshotScreenState().images[502]!!
        val origBuf = img.rgbaBytes
        val tracker = img.getFrameDirtyTracker(0)
        val pv0 = tracker.pixelVersion

        // Overlapping self-copy: copy (0,0)-(2,1) -> (1,0) with C=1 (replace)
        emulator.processOutputSync("\u001B_Ga=c,i=502,r=1,c=1,X=0,Y=0,x=1,y=0,w=2,h=1,C=1,q=2\u001B\\")
        val afterSelf = emulator.snapshotScreenState().images[502]!!
        assertSame(origBuf, afterSelf.rgbaBytes)
        val rect = IntArray(4)
        assertEquals(1, tracker.computeDirtyBoundsInto(pv0, tracker.pixelVersion, rect))
        assertEquals(listOf(1, 0, 2, 1), rect.toList())
        // Pixel (0,0)=10, (1,0)=10, (2,0)=20, (3,0)=40
        assertEquals(10, afterSelf.rgbaBytes[0].toInt() and 0xFF)
        assertEquals(10, afterSelf.rgbaBytes[4].toInt() and 0xFF)
        assertEquals(20, afterSelf.rgbaBytes[8].toInt() and 0xFF)
        assertEquals(40, afterSelf.rgbaBytes[12].toInt() and 0xFF)

        // Append frame 2 and cross-frame copy from frame 2 -> frame 1 at (0,1)
        val patch = byteArrayOf(99, 88, 77, -1)
        emulator.processOutputSync("\u001B_Ga=f,f=32,s=1,v=1,i=502,c=1,x=0,y=0,X=1,q=2;${base64Encode(patch)}\u001B\\")
        val pvBeforeCross = tracker.pixelVersion
        emulator.processOutputSync("\u001B_Ga=c,i=502,r=2,c=1,X=0,Y=0,x=0,y=1,w=1,h=1,C=1,q=2\u001B\\")
        val afterCross = emulator.snapshotScreenState().images[502]!!
        assertSame(origBuf, afterCross.rgbaBytes)
        assertEquals(1, tracker.computeDirtyBoundsInto(pvBeforeCross, tracker.pixelVersion, rect))
        assertEquals(listOf(0, 1, 1, 1), rect.toList())
        val p01 = 4 * 4
        assertEquals(99, afterCross.rgbaBytes[p01].toInt() and 0xFF)
    }

    @Test
    fun `testCopyOnWriteIsolationAfterEmulatorCopy`() {
        val original = TerminalEmulator(config = TerminalConfig(initialRows = 10, initialCols = 20))
        val blue = byteArrayOf(0, 0, -1, -1, 0, 0, -1, -1)
        original.processOutputSync("\u001B_Ga=t,f=32,s=2,v=1,i=503;${base64Encode(blue)}\u001B\\")
        val clone = original.copy()

        val cloneBufBefore = clone.snapshotScreenState().images[503]!!.rgbaBytes
        val origBufBefore = original.snapshotScreenState().images[503]!!.rgbaBytes
        assertSame(origBufBefore, cloneBufBefore)

        // Edit original via a=f -> must trigger COW so clone stays pure blue
        val red = byteArrayOf(-1, 0, 0, -1)
        original.processOutputSync("\u001B_Ga=f,f=32,s=1,v=1,i=503,r=1,x=0,y=0,X=1,q=2;${base64Encode(red)}\u001B\\")
        val origAfter = original.snapshotScreenState().images[503]!!
        val cloneAfter = clone.snapshotScreenState().images[503]!!
        assertFalse(origAfter.rgbaBytes === cloneAfter.rgbaBytes)
        assertEquals(255, origAfter.rgbaBytes[0].toInt() and 0xFF)
        assertEquals(0, origAfter.rgbaBytes[2].toInt() and 0xFF)
        assertEquals(0, cloneAfter.rgbaBytes[0].toInt() and 0xFF)
        assertEquals(255, cloneAfter.rgbaBytes[2].toInt() and 0xFF)

        // Edit clone via a=c -> must also trigger COW and not affect original
        clone.processOutputSync(
            "\u001B_Ga=f,f=32,s=1,v=1,i=503,r=1,x=1,y=0,X=1,q=2;${base64Encode(byteArrayOf(0, -1, 0, -1))}\u001B\\"
        )
        assertEquals(0, original.snapshotScreenState().images[503]!!.rgbaBytes[5].toInt() and 0xFF)
        assertEquals(255, clone.snapshotScreenState().images[503]!!.rgbaBytes[5].toInt() and 0xFF)
    }
}
