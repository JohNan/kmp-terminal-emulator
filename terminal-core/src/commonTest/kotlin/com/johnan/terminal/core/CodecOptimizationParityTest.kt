package com.johnan.terminal.core

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CodecOptimizationParityTest {
    // --- Pure-KMP test helpers: CRC-32, Adler-32, BitWriter, Deflate, Zlib, PNG ---

    private object TestCrc32 {
        private val table = IntArray(256) { i ->
            var c = i
            for (k in 0 until 8) {
                c = if ((c and 1) != 0) 0xEDB88320L.toInt() xor (c ushr 1) else (c ushr 1)
            }
            c
        }

        fun compute(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset): Int {
            var crc = -1
            for (i in offset until offset + length) {
                crc = table[(crc xor (bytes[i].toInt() and 0xFF)) and 0xFF] xor (crc ushr 8)
            }
            return crc xor -1
        }
    }

    private class BitWriter {
        private val bytes = ArrayList<Byte>()
        private var bitBuffer = 0
        private var bitsInBuffer = 0

        fun writeBits(value: Int, count: Int) {
            var v = value
            var remaining = count
            while (remaining > 0) {
                val avail = 8 - bitsInBuffer
                val take = minOf(remaining, avail)
                val mask = (1 shl take) - 1
                bitBuffer = bitBuffer or ((v and mask) shl bitsInBuffer)
                bitsInBuffer += take
                v = v ushr take
                remaining -= take
                if (bitsInBuffer == 8) {
                    bytes.add(bitBuffer.toByte())
                    bitBuffer = 0
                    bitsInBuffer = 0
                }
            }
        }

        fun writeHuffmanCode(msbFirstCode: Int, bitLength: Int) {
            var reversed = 0
            var c = msbFirstCode
            for (i in 0 until bitLength) {
                reversed = (reversed shl 1) or (c and 1)
                c = c ushr 1
            }
            writeBits(reversed, bitLength)
        }

        fun alignToByte() {
            if (bitsInBuffer > 0) {
                bytes.add(bitBuffer.toByte())
                bitBuffer = 0
                bitsInBuffer = 0
            }
        }

        fun writeBytes(data: ByteArray, offset: Int = 0, length: Int = data.size - offset) {
            alignToByte()
            for (i in offset until offset + length) {
                bytes.add(data[i])
            }
        }

        fun toByteArray(): ByteArray {
            alignToByte()
            return bytes.toByteArray()
        }
    }

    private sealed interface DeflateToken {
        data class Literal(
            val value: Int
        ) : DeflateToken

        data class Match(
            val length: Int,
            val distance: Int
        ) : DeflateToken
    }

    private val lengthBase = intArrayOf(
        3,
        4,
        5,
        6,
        7,
        8,
        9,
        10,
        11,
        13,
        15,
        17,
        19,
        23,
        27,
        31,
        35,
        43,
        51,
        59,
        67,
        83,
        99,
        115,
        131,
        163,
        195,
        227,
        258,
    )
    private val lengthExtraBits = intArrayOf(
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        0,
        1,
        1,
        1,
        1,
        2,
        2,
        2,
        2,
        3,
        3,
        3,
        3,
        4,
        4,
        4,
        4,
        5,
        5,
        5,
        5,
        0,
    )
    private val distBase = intArrayOf(
        1,
        2,
        3,
        4,
        5,
        7,
        9,
        13,
        17,
        25,
        33,
        49,
        65,
        97,
        129,
        193,
        257,
        385,
        513,
        769,
        1025,
        1537,
        2049,
        3073,
        4097,
        6145,
        8193,
        12289,
        16385,
        24577,
    )
    private val distExtraBits = intArrayOf(
        0,
        0,
        0,
        0,
        1,
        1,
        2,
        2,
        3,
        3,
        4,
        4,
        5,
        5,
        6,
        6,
        7,
        7,
        8,
        8,
        9,
        9,
        10,
        10,
        11,
        11,
        12,
        12,
        13,
        13,
    )
    private val clCodeOrder = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)

    private val fixedLitLengths = IntArray(288) { i ->
        when (i) {
            in 0..143 -> 8
            in 144..255 -> 9
            in 256..279 -> 7
            else -> 8
        }
    }
    private val fixedDistLengths = IntArray(32) { 5 }

    private fun buildCanonicalCodes(codeLengths: IntArray): IntArray {
        val maxLen = codeLengths.maxOrNull() ?: 0
        val codes = IntArray(codeLengths.size)
        if (maxLen == 0) return codes
        val blCount = IntArray(maxLen + 1)
        for (len in codeLengths) {
            if (len > 0) blCount[len]++
        }
        val nextCode = IntArray(maxLen + 1)
        var code = 0
        for (bits in 1..maxLen) {
            code = (code + blCount[bits - 1]) shl 1
            nextCode[bits] = code
        }
        for (sym in codeLengths.indices) {
            val len = codeLengths[sym]
            if (len > 0) {
                codes[sym] = nextCode[len]++
            }
        }
        return codes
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

    private fun wrapZlib(deflateStream: ByteArray, adler: Int): ByteArray {
        val out = ByteArray(2 + deflateStream.size + 4)
        out[0] = 0x78.toByte()
        out[1] = 0x9C.toByte() // (0x78 * 256 + 0x9C) % 31 == 0
        deflateStream.copyInto(out, 2)
        val chkOff = 2 + deflateStream.size
        out[chkOff] = ((adler ushr 24) and 0xFF).toByte()
        out[chkOff + 1] = ((adler ushr 16) and 0xFF).toByte()
        out[chkOff + 2] = ((adler ushr 8) and 0xFF).toByte()
        out[chkOff + 3] = (adler and 0xFF).toByte()
        return out
    }

    private fun makeStoredZlib(data: ByteArray): ByteArray {
        val writer = BitWriter()
        var offset = 0
        do {
            val chunkLen = minOf(65535, data.size - offset)
            val isFinal = if (offset + chunkLen == data.size) 1 else 0
            writer.writeBits(isFinal, 1)
            writer.writeBits(0, 2) // BTYPE = 00 (stored)
            writer.alignToByte()
            val nlen = chunkLen xor 0xFFFF
            writer.writeBits(chunkLen and 0xFF, 8)
            writer.writeBits((chunkLen ushr 8) and 0xFF, 8)
            writer.writeBits(nlen and 0xFF, 8)
            writer.writeBits((nlen ushr 8) and 0xFF, 8)
            writer.writeBytes(data, offset, chunkLen)
            offset += chunkLen
        } while (offset < data.size)
        return wrapZlib(writer.toByteArray(), adler32(data))
    }

    private fun writeTokens(
        writer: BitWriter,
        tokens: List<DeflateToken>,
        litLengths: IntArray,
        litCodes: IntArray,
        distLengths: IntArray,
        distCodes: IntArray,
    ) {
        for (token in tokens) {
            when (token) {
                is DeflateToken.Literal -> {
                    val sym = token.value
                    writer.writeHuffmanCode(litCodes[sym], litLengths[sym])
                }
                is DeflateToken.Match -> {
                    val lenIdx = findBaseIndex(lengthBase, lengthExtraBits, token.length)
                    val lenSym = 257 + lenIdx
                    writer.writeHuffmanCode(litCodes[lenSym], litLengths[lenSym])
                    val lenExtra = lengthExtraBits[lenIdx]
                    if (lenExtra > 0) {
                        writer.writeBits(token.length - lengthBase[lenIdx], lenExtra)
                    }
                    val distIdx = findBaseIndex(distBase, distExtraBits, token.distance)
                    writer.writeHuffmanCode(distCodes[distIdx], distLengths[distIdx])
                    val distExtra = distExtraBits[distIdx]
                    if (distExtra > 0) {
                        writer.writeBits(token.distance - distBase[distIdx], distExtra)
                    }
                }
            }
        }
        writer.writeHuffmanCode(litCodes[256], litLengths[256])
    }

    private fun findBaseIndex(base: IntArray, extraBits: IntArray, value: Int): Int {
        for (i in base.indices) {
            val max = base[i] + ((1 shl extraBits[i]) - 1)
            if (value in base[i]..max) return i
        }
        throw IllegalArgumentException("Value out of Deflate table range: $value")
    }

    private fun makeFixedHuffmanZlib(tokens: List<DeflateToken>, expected: ByteArray): ByteArray {
        val writer = BitWriter()
        writer.writeBits(1, 1) // BFINAL = 1
        writer.writeBits(1, 2) // BTYPE = 01 (fixed Huffman)
        val litCodes = buildCanonicalCodes(fixedLitLengths)
        val distCodes = buildCanonicalCodes(fixedDistLengths)
        writeTokens(writer, tokens, fixedLitLengths, litCodes, fixedDistLengths, distCodes)
        return wrapZlib(writer.toByteArray(), adler32(expected))
    }

    private fun makeDynamicHuffmanZlib(
        tokens: List<DeflateToken>,
        litLengths: IntArray,
        distLengths: IntArray,
        expected: ByteArray,
    ): ByteArray {
        val writer = BitWriter()
        writer.writeBits(1, 1) // BFINAL = 1
        writer.writeBits(2, 2) // BTYPE = 10 (dynamic Huffman)

        val hlit = litLengths.size
        val hdist = distLengths.size
        val clLengths = IntArray(19) { sym -> if (sym <= 15) 4 else 0 }
        val clCodes = buildCanonicalCodes(clLengths)
        val hclen = 19

        writer.writeBits(hlit - 257, 5)
        writer.writeBits(hdist - 1, 5)
        writer.writeBits(hclen - 4, 4)
        for (i in 0 until hclen) {
            writer.writeBits(clLengths[clCodeOrder[i]], 3)
        }
        for (len in litLengths) {
            writer.writeHuffmanCode(clCodes[len], clLengths[len])
        }
        for (len in distLengths) {
            writer.writeHuffmanCode(clCodes[len], clLengths[len])
        }

        val litCodes = buildCanonicalCodes(litLengths)
        val distCodes = buildCanonicalCodes(distLengths)
        writeTokens(writer, tokens, litLengths, litCodes, distLengths, distCodes)
        return wrapZlib(writer.toByteArray(), adler32(expected))
    }

    private fun paethPredictor(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = abs(p - a)
        val pb = abs(p - b)
        val pc = abs(p - c)
        return if (pa <= pb && pa <= pc) {
            a
        } else if (pb <= pc) {
            b
        } else {
            c
        }
    }

    private fun encodeFilteredScanlines(
        rawRows: ByteArray,
        height: Int,
        rowBytes: Int,
        filterStride: Int,
        filterForRow: (Int) -> Int,
    ): ByteArray {
        val out = ByteArray(height * (1 + rowBytes))
        var dst = 0
        for (y in 0 until height) {
            val filterType = filterForRow(y)
            out[dst++] = filterType.toByte()
            val rowOff = y * rowBytes
            val prevOff = (y - 1) * rowBytes
            for (x in 0 until rowBytes) {
                val raw = rawRows[rowOff + x].toInt() and 0xFF
                val a = if (x >= filterStride) rawRows[rowOff + x - filterStride].toInt() and 0xFF else 0
                val b = if (y > 0) rawRows[prevOff + x].toInt() and 0xFF else 0
                val c = if (x >= filterStride && y > 0) {
                    rawRows[prevOff + x - filterStride].toInt() and 0xFF
                } else {
                    0
                }
                val filtered = when (filterType) {
                    0 -> raw
                    1 -> raw - a
                    2 -> raw - b
                    3 -> raw - ((a + b) ushr 1)
                    4 -> raw - paethPredictor(a, b, c)
                    else -> throw IllegalArgumentException("Unsupported filter: $filterType")
                } and 0xFF
                out[dst++] = filtered.toByte()
            }
        }
        return out
    }

    private fun writeChunk(
        out: ArrayList<Byte>,
        type: String,
        data: ByteArray,
        off: Int = 0,
        len: Int = data.size - off,
    ) {
        out.add(((len ushr 24) and 0xFF).toByte())
        out.add(((len ushr 16) and 0xFF).toByte())
        out.add(((len ushr 8) and 0xFF).toByte())
        out.add((len and 0xFF).toByte())
        val startForCrc = out.size
        for (ch in type) out.add(ch.code.toByte())
        for (i in off until off + len) out.add(data[i])
        val crcBytes = ByteArray(4 + len)
        for (i in crcBytes.indices) crcBytes[i] = out[startForCrc + i]
        val crc = TestCrc32.compute(crcBytes)
        out.add(((crc ushr 24) and 0xFF).toByte())
        out.add(((crc ushr 16) and 0xFF).toByte())
        out.add(((crc ushr 8) and 0xFF).toByte())
        out.add((crc and 0xFF).toByte())
    }

    private fun makePng(
        width: Int,
        height: Int,
        colorType: Int,
        scanlineBytes: ByteArray,
        bitDepth: Int = 8,
        plte: ByteArray? = null,
        trns: ByteArray? = null,
        idatChunkSize: Int = Int.MAX_VALUE,
        insertEmptyIdat: Boolean = false,
    ): ByteArray {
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
        ihdr[8] = bitDepth.toByte()
        ihdr[9] = colorType.toByte()
        writeChunk(out, "IHDR", ihdr)
        if (plte != null) writeChunk(out, "PLTE", plte)
        if (trns != null) writeChunk(out, "tRNS", trns)

        val zlib = makeStoredZlib(scanlineBytes)
        var off = 0
        var insertedEmpty = false
        while (off < zlib.size) {
            val take = minOf(idatChunkSize, zlib.size - off)
            writeChunk(out, "IDAT", zlib, off, take)
            off += take
            if (insertEmptyIdat && !insertedEmpty && off < zlib.size) {
                writeChunk(out, "IDAT", ByteArray(0))
                insertedEmpty = true
            }
        }
        writeChunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    // --- 1. Base64Codec tests ---

    @Test
    fun `Base64Codec decodes empty whitespace padded unpadded and interspersed whitespace`() {
        assertContentEquals(ByteArray(0), Base64Codec.decode(""))
        assertContentEquals(ByteArray(0), Base64Codec.decode("  \r\n\t "))

        // 1 and 2 '=' padding, plus unpadded equivalents
        assertContentEquals("f".encodeToByteArray(), Base64Codec.decode("Zg=="))
        assertContentEquals("f".encodeToByteArray(), Base64Codec.decode("Zg"))
        assertContentEquals("fo".encodeToByteArray(), Base64Codec.decode("Zm8="))
        assertContentEquals("fo".encodeToByteArray(), Base64Codec.decode("Zm8"))
        assertContentEquals("foo".encodeToByteArray(), Base64Codec.decode("Zm9v"))
        assertContentEquals("foob".encodeToByteArray(), Base64Codec.decode("Zm9vYg=="))
        assertContentEquals("foob".encodeToByteArray(), Base64Codec.decode("Zm9vYg"))
        assertContentEquals("fooba".encodeToByteArray(), Base64Codec.decode("Zm9vYmE="))
        assertContentEquals("fooba".encodeToByteArray(), Base64Codec.decode("Zm9vYmE"))
        assertContentEquals("foobar".encodeToByteArray(), Base64Codec.decode("Zm9vYmFy"))

        // Interspersed CR/LF/space/tab including around padding
        assertContentEquals("foobar".encodeToByteArray(), Base64Codec.decode(" Z\rm\n9\tv Y\r\nm\tFy "))
        assertContentEquals("f".encodeToByteArray(), Base64Codec.decode("Z\rg\n=\t= "))
        assertContentEquals("fo".encodeToByteArray(), Base64Codec.decode("\tZm\r\n8= \n"))

        // Symbols '+' and '/'
        val binary5 = byteArrayOf(0xFB.toByte(), 0xEF.toByte(), 0xBE.toByte(), 0xFF.toByte(), 0xFF.toByte())
        assertEquals("++++//8=", Base64Codec.encode(binary5))
        assertContentEquals(binary5, Base64Codec.decode("++++//8="))
        assertContentEquals(byteArrayOf(0xFB.toByte(), 0xFF.toByte(), 0xBF.toByte()), Base64Codec.decode("+/+/"))
    }

    @Test
    fun `Base64Codec rejects invalid padding length interior equals non-ASCII and invalid chars`() {
        for (invalid in listOf("===", "====", "A===", "AB===", "AA===")) {
            assertFailsWith<IllegalArgumentException>("Expected failure for padding: $invalid") {
                Base64Codec.decode(invalid)
            }
        }
        for (invalid in listOf("A", "A==", "AAAAA", "AAAAA==")) {
            assertFailsWith<IllegalArgumentException>("Expected failure for length: $invalid") {
                Base64Codec.decode(invalid)
            }
        }
        for (invalid in listOf("AB=C", "=AAA", "AA=A")) {
            assertFailsWith<IllegalArgumentException>("Expected failure for interior '=': $invalid") {
                Base64Codec.decode(invalid)
            }
        }
        for (invalid in listOf("AB\u0100C", "AB\u00E9C")) {
            assertFailsWith<IllegalArgumentException>("Expected failure for non-ASCII: $invalid") {
                Base64Codec.decode(invalid)
            }
        }
        for (invalid in listOf("AB!C", "AB-C", "AB_C", "AB.C", "A\n", "===\n", "AB\nCDE")) {
            assertFailsWith<IllegalArgumentException>("Expected failure for invalid char/ws: $invalid") {
                Base64Codec.decode(invalid)
            }
        }
        assertContentEquals(byteArrayOf(0x00, 0x10), Base64Codec.decode("AB\nC"))
        assertContentEquals(byteArrayOf(0x00, 0x10, 0x83.toByte()), Base64Codec.decode("AB\nCD"))
        assertContentEquals("A".encodeToByteArray(), Base64Codec.decode("QQ==\n"))
        assertContentEquals("A".encodeToByteArray(), Base64Codec.decode("Q\nQ=="))
    }

    @Test
    fun `Base64Codec encode and appendEncoded round-trip non-zero slices for lengths 0 to 67`() {
        val backing = ByteArray(84) { i -> ((i * 53 + 0x1B) and 0xFF).toByte() }
        backing[3] = 0x00
        backing[4] = 0x7F
        backing[5] = 0x80.toByte()
        backing[6] = 0xFF.toByte()

        for (len in 0..67) {
            val offset = 3 + (len % 5)
            val expectedSlice = backing.copyOfRange(offset, offset + len)
            val encoded = Base64Codec.encode(backing, offset, len)
            val sb = StringBuilder("prefix:")
            Base64Codec.appendEncoded(backing, sb, offset, len)

            assertEquals("prefix:$encoded", sb.toString())
            if (len == 0) {
                assertEquals("", encoded)
            } else {
                assertEquals(((len + 2) / 3) * 4, encoded.length)
                when (len % 3) {
                    0 -> assertEquals(false, encoded.endsWith("="))
                    1 -> assertEquals(true, encoded.endsWith("=="))
                    2 -> assertEquals(true, encoded.endsWith("=") && !encoded.endsWith("=="))
                }
            }
            assertContentEquals(expectedSlice, Base64Codec.decode(encoded))
            assertContentEquals(expectedSlice, Base64Codec.decode(encoded.trimEnd('=')))
        }
    }

    // --- 2. ZlibInflater tests ---

    @Test
    fun `ZlibInflater decodes stored block and large payload across Adler-32 NMAX boundary`() {
        val small = "Hello, stored Zlib!".encodeToByteArray()
        assertContentEquals(small, ZlibInflater.inflate(makeStoredZlib(small)))

        // 11200 bytes > 2 * 5552 (NMAX) to verify deferred-modulo Adler-32 accumulation
        val large = ByteArray(11200) { i -> ((i * 37 + 0xA5) and 0xFF).toByte() }
        assertContentEquals(large, ZlibInflater.inflate(makeStoredZlib(large)))
    }

    @Test
    fun `ZlibInflater decodes fixed Huffman covering all bit-length classes and LZ77 cases`() {
        val expectedList = ArrayList<Byte>()
        val tokens = ArrayList<DeflateToken>()

        // Literals across 0..143 (8-bit) and 144..255 (9-bit)
        val header = byteArrayOf(0x00, 0x41, 0x7F, 0x80.toByte(), 0x90.toByte(), 0xFE.toByte(), 0xFF.toByte())
        for (b in header) {
            tokens.add(DeflateToken.Literal(b.toInt() and 0xFF))
            expectedList.add(b)
        }
        // distance == 1 (RLE fill)
        tokens.add(DeflateToken.Literal('X'.code))
        expectedList.add('X'.code.toByte())
        tokens.add(DeflateToken.Match(length = 50, distance = 1))
        repeat(50) { expectedList.add('X'.code.toByte()) }

        // 1 < distance < length, distance <= 16 (overlapping repeat)
        for (b in byteArrayOf('a'.code.toByte(), 'b'.code.toByte(), 'c'.code.toByte())) {
            tokens.add(DeflateToken.Literal(b.toInt() and 0xFF))
            expectedList.add(b)
        }
        tokens.add(DeflateToken.Match(length = 40, distance = 3))
        repeat(40) { expectedList.add(expectedList[expectedList.size - 3]) }

        // 1 < distance < length, distance > 16 (overlapping repeat exercising doubling copyInto)
        for (i in 0 until 20) {
            val v = (0x20 + i).toByte()
            tokens.add(DeflateToken.Literal(v.toInt() and 0xFF))
            expectedList.add(v)
        }
        tokens.add(DeflateToken.Match(length = 75, distance = 20))
        repeat(75) { expectedList.add(expectedList[expectedList.size - 20]) }

        // distance == 17, length == 35 (partial final doubling step)
        for (i in 0 until 17) {
            val v = (0x60 + i).toByte()
            tokens.add(DeflateToken.Literal(v.toInt() and 0xFF))
            expectedList.add(v)
        }
        tokens.add(DeflateToken.Match(length = 35, distance = 17))
        repeat(35) { expectedList.add(expectedList[expectedList.size - 17]) }

        // distance >= length (non-overlapping copyInto)
        tokens.add(DeflateToken.Match(length = 16, distance = 16))
        repeat(16) { expectedList.add(expectedList[expectedList.size - 16]) }
        tokens.add(DeflateToken.Match(length = 10, distance = 25))
        repeat(10) { expectedList.add(expectedList[expectedList.size - 25]) }

        val expected = expectedList.toByteArray()
        val zlib = makeFixedHuffmanZlib(tokens, expected)
        assertContentEquals(expected, ZlibInflater.inflate(zlib))
    }

    @Test
    fun `ZlibInflater decodes dynamic Huffman with code lengths at least 10 bits in lit and dist trees`() {
        // Caterpillar literal/length tree: lengths 1..11 (Kraft sum = 1.0)
        // Exercises slow-tree fallback beyond 9-bit primary LUT for symbols 'J' (10), 'K' (11), and EOB (11).
        val litOnlyLengths = IntArray(257)
        litOnlyLengths['A'.code] = 1
        litOnlyLengths['B'.code] = 2
        litOnlyLengths['C'.code] = 3
        litOnlyLengths['D'.code] = 4
        litOnlyLengths['E'.code] = 5
        litOnlyLengths['F'.code] = 6
        litOnlyLengths['G'.code] = 7
        litOnlyLengths['H'.code] = 8
        litOnlyLengths['I'.code] = 9
        litOnlyLengths['J'.code] = 10
        litOnlyLengths['K'.code] = 11
        litOnlyLengths[256] = 11

        val litOnlyText = "ABCDEFGHIJKKJIHGFEDCBA"
        val litOnlyExpected = litOnlyText.encodeToByteArray()
        val litOnlyTokens = litOnlyText.map { DeflateToken.Literal(it.code) }
        val litOnlyZlib = makeDynamicHuffmanZlib(
            tokens = litOnlyTokens,
            litLengths = litOnlyLengths,
            distLengths = IntArray(2) { 1 },
            expected = litOnlyExpected,
        )
        assertContentEquals(litOnlyExpected, ZlibInflater.inflate(litOnlyZlib))

        // Second dynamic Huffman block: 10-bit distance code (dist=1) + 10-bit literal + LZ77 match
        val litLengthsWithMatch = IntArray(260)
        litLengthsWithMatch['A'.code] = 1
        litLengthsWithMatch['B'.code] = 2
        litLengthsWithMatch['C'.code] = 3
        litLengthsWithMatch['D'.code] = 4
        litLengthsWithMatch['E'.code] = 5
        litLengthsWithMatch['F'.code] = 6
        litLengthsWithMatch['G'.code] = 7
        litLengthsWithMatch['H'.code] = 8
        litLengthsWithMatch[259] = 9 // length = 5
        litLengthsWithMatch['J'.code] = 10
        litLengthsWithMatch[256] = 10 // EOB

        val distLengths = IntArray(11)
        distLengths[0] = 10 // distance = 1
        for (s in 1..9) distLengths[s] = s
        distLengths[10] = 10 // unused, completes Kraft sum = 1.0

        val matchTokens = listOf(
            DeflateToken.Literal('A'.code),
            DeflateToken.Literal('J'.code),
            DeflateToken.Match(length = 5, distance = 1),
            DeflateToken.Literal('H'.code),
        )
        val matchExpected = "AJJJJJJH".encodeToByteArray()
        val matchZlib = makeDynamicHuffmanZlib(matchTokens, litLengthsWithMatch, distLengths, matchExpected)
        assertContentEquals(matchExpected, ZlibInflater.inflate(matchZlib))
    }

    @Test
    fun `ZlibInflater validates checksum truncation maxOutputBytes and slice boundaries`() {
        val payload = "Slice and error check payload 1234567890".encodeToByteArray()
        val valid = makeStoredZlib(payload)

        // Bad Adler-32
        val badAdler = valid.copyOf()
        badAdler[badAdler.lastIndex] = (badAdler[badAdler.lastIndex].toInt() xor 0xFF).toByte()
        assertFailsWith<IllegalArgumentException> { ZlibInflater.inflate(badAdler) }

        // Truncated streams
        assertFailsWith<IllegalArgumentException> { ZlibInflater.inflate(valid.copyOf(valid.size - 1)) }
        assertFailsWith<IllegalArgumentException> { ZlibInflater.inflate(valid.copyOf(valid.size - 5)) }
        assertFailsWith<IllegalArgumentException> { ZlibInflater.inflate(byteArrayOf(0x78, 0x9C.toByte(), 0x01)) }

        // maxOutputBytes overflow (stored & Huffman)
        assertFailsWith<IllegalArgumentException> { ZlibInflater.inflate(valid, maxOutputBytes = payload.size - 1) }
        val huffTokens = payload.map { DeflateToken.Literal(it.toInt() and 0xFF) }
        val huffValid = makeFixedHuffmanZlib(huffTokens, payload)
        assertFailsWith<IllegalArgumentException> { ZlibInflater.inflate(huffValid, maxOutputBytes = payload.size - 1) }

        // Non-zero startOffset with leading and trailing garbage bytes
        val leading = byteArrayOf(0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte(), 0x11, 0x22, 0x33)
        val trailing = byteArrayOf(0x44, 0x55, 0x66, 0x77, 0x88.toByte(), 0x99.toByte(), 0xAA.toByte(), 0xBB.toByte())
        val padded = ByteArray(leading.size + valid.size + trailing.size)
        leading.copyInto(padded, 0)
        valid.copyInto(padded, leading.size)
        trailing.copyInto(padded, leading.size + valid.size)

        assertContentEquals(
            payload,
            ZlibInflater.inflate(padded, leading.size, valid.size, payload.size + 16),
        )
        // Truncated slice must fail even when trailing garbage bytes exist after startOffset + length
        assertFailsWith<IllegalArgumentException> {
            ZlibInflater.inflate(padded, leading.size, valid.size - 1, payload.size + 16)
        }
    }

    // --- 3. PngDecoder tests ---

    @Test
    fun `PngDecoder decodes all 5 filter types on y == 0 and y greater than 0 for RGBA and RGB`() {
        val width = 4
        val height = 3
        val rgba = ByteArray(width * height * 4) { i -> ((i * 73 + 29) and 0xFF).toByte() }
        // Ensure some low/high wrap-around and Paeth a/b/c branches
        rgba[0] = 0x10
        rgba[4] = 0xF0.toByte()
        rgba[8] = 0x05
        rgba[12] = 0xAA.toByte()
        rgba[16] = 0xE0.toByte()
        rgba[20] = 0x20
        rgba[24] = 0xF5.toByte()
        rgba[28] = 0x15

        for (filterType in 0..4) {
            val scanlines = encodeFilteredScanlines(rgba, height, width * 4, filterStride = 4) { filterType }
            val png = makePng(width, height, colorType = 6, scanlineBytes = scanlines)
            val decoded = PngDecoder.decode(png)
            assertEquals(width, decoded.width)
            assertEquals(height, decoded.height)
            assertContentEquals(rgba, decoded.rgbaBytes)
        }

        // Mixed filters across 5 rows on 8-bit RGB (filterStride = 3)
        val rgbHeight = 5
        val rgb = ByteArray(width * rgbHeight * 3) { i -> ((i * 47 + 11) and 0xFF).toByte() }
        val expectedRgba = ByteArray(width * rgbHeight * 4)
        for (p in 0 until width * rgbHeight) {
            expectedRgba[p * 4] = rgb[p * 3]
            expectedRgba[p * 4 + 1] = rgb[p * 3 + 1]
            expectedRgba[p * 4 + 2] = rgb[p * 3 + 2]
            expectedRgba[p * 4 + 3] = 0xFF.toByte()
        }
        val rgbScanlines = encodeFilteredScanlines(rgb, rgbHeight, width * 3, filterStride = 3) { y -> y }
        val rgbPng = makePng(width, rgbHeight, colorType = 2, scanlineBytes = rgbScanlines)
        assertContentEquals(expectedRgba, PngDecoder.decode(rgbPng).rgbaBytes)
    }

    @Test
    fun `PngDecoder decodes RGB tRNS indexed PLTE tRNS grayscale 16-bit RGBA 4-bit gray and multi-IDAT`() {
        // 8-bit RGB + tRNS
        val rgbRaw = byteArrayOf(
            10,
            20,
            30, // matches tRNS -> alpha 0
            10,
            20,
            31, // differs -> alpha 255
        )
        val trnsRgb = byteArrayOf(0, 10, 0, 20, 0, 30)
        val rgbTrnsScan = encodeFilteredScanlines(rgbRaw, height = 1, rowBytes = 6, filterStride = 3) { 0 }
        val rgbTrnsPng = makePng(2, 1, colorType = 2, scanlineBytes = rgbTrnsScan, trns = trnsRgb)
        assertContentEquals(
            byteArrayOf(10, 20, 30, 0, 10, 20, 31, 0xFF.toByte()),
            PngDecoder.decode(rgbTrnsPng).rgbaBytes,
        )

        // 8-bit indexed PLTE + partial tRNS
        val plte = byteArrayOf(
            1,
            2,
            3,
            4,
            5,
            6,
            7,
            8,
            9,
            10,
            11,
            12,
        )
        val trnsIdx = byteArrayOf(0x00, 0x80.toByte()) // indices 2 & 3 default to 0xFF
        val idxRaw = byteArrayOf(0, 1, 2, 3)
        val idxScan = encodeFilteredScanlines(idxRaw, height = 1, rowBytes = 4, filterStride = 1) { 0 }
        val idxPng = makePng(4, 1, colorType = 3, scanlineBytes = idxScan, plte = plte, trns = trnsIdx)
        assertContentEquals(
            byteArrayOf(
                1,
                2,
                3,
                0x00,
                4,
                5,
                6,
                0x80.toByte(),
                7,
                8,
                9,
                0xFF.toByte(),
                10,
                11,
                12,
                0xFF.toByte(),
            ),
            PngDecoder.decode(idxPng).rgbaBytes,
        )

        // Multi-IDAT matches single-IDAT, and malformed chunk lengths fail cleanly
        val overflowChunkPng = byteArrayOf(
            0x89.toByte(),
            0x50,
            0x4E,
            0x47,
            0x0D,
            0x0A,
            0x1A,
            0x0A,
            0x7F,
            0xFF.toByte(),
            0xFF.toByte(),
            0xFD.toByte(), // Int.MAX_VALUE - 2
            'I'.code.toByte(),
            'H'.code.toByte(),
            'D'.code.toByte(),
            'R'.code.toByte(),
            0,
            0,
            0,
            0,
        )
        assertFailsWith<IllegalArgumentException> { PngDecoder.decode(overflowChunkPng) }

        val truncatedIhdr = byteArrayOf(
            0x89.toByte(),
            0x50,
            0x4E,
            0x47,
            0x0D,
            0x0A,
            0x1A,
            0x0A,
            0,
            0,
            0,
            8,
            'I'.code.toByte(),
            'H'.code.toByte(),
            'D'.code.toByte(),
            'R'.code.toByte(),
            0,
            0,
            0,
            1,
            0,
            0,
            0,
            1,
            0,
            0,
            0,
            0,
        )
        assertFailsWith<IllegalArgumentException> { PngDecoder.decode(truncatedIhdr) }

        // 8-bit grayscale
        val grayRaw = byteArrayOf(0, 64, 128.toByte(), 255.toByte())
        val grayScan = encodeFilteredScanlines(grayRaw, height = 1, rowBytes = 4, filterStride = 1) { 0 }
        val grayPng = makePng(4, 1, colorType = 0, scanlineBytes = grayScan)
        assertContentEquals(
            byteArrayOf(
                0,
                0,
                0,
                0xFF.toByte(),
                64,
                64,
                64,
                0xFF.toByte(),
                128.toByte(),
                128.toByte(),
                128.toByte(),
                0xFF.toByte(),
                0xFF.toByte(),
                0xFF.toByte(),
                0xFF.toByte(),
                0xFF.toByte(),
            ),
            PngDecoder.decode(grayPng).rgbaBytes,
        )

        // 16-bit RGBA (2x2 with Sub on row 0 and Up on row 1; verifies high bytes extracted)
        val rgba16Raw = byteArrayOf(
            0x11,
            0x22,
            0x33,
            0x44,
            0x55,
            0x66,
            0x77,
            0x88.toByte(),
            0x99.toByte(),
            0xAA.toByte(),
            0xBB.toByte(),
            0xCC.toByte(),
            0xDD.toByte(),
            0xEE.toByte(),
            0xFF.toByte(),
            0x01,
            0x10,
            0x02,
            0x20,
            0x03,
            0x30,
            0x04,
            0x40,
            0x05,
            0x50,
            0x06,
            0x60,
            0x07,
            0x70,
            0x08,
            0x80.toByte(),
            0x09,
        )
        val rgba16Scan = encodeFilteredScanlines(rgba16Raw, height = 2, rowBytes = 16, filterStride = 8) { y -> y + 1 }
        val rgba16Png = makePng(2, 2, colorType = 6, scanlineBytes = rgba16Scan, bitDepth = 16)
        assertContentEquals(
            byteArrayOf(
                0x11,
                0x33,
                0x55,
                0x77,
                0x99.toByte(),
                0xBB.toByte(),
                0xDD.toByte(),
                0xFF.toByte(),
                0x10,
                0x20,
                0x30,
                0x40,
                0x50,
                0x60,
                0x70,
                0x80.toByte(),
            ),
            PngDecoder.decode(rgba16Png).rgbaBytes,
        )

        // 4-bit grayscale with odd width (5x2) to verify trailing nibble padding ignored
        val gray4Raw = byteArrayOf(
            0x05,
            0xAC.toByte(),
            0xF0.toByte(), // samples: 0, 5, 10, 12, 15
            0xF3.toByte(),
            0x71,
            0x80.toByte(), // samples: 15, 3, 7, 1, 8
        )
        val gray4Scan = encodeFilteredScanlines(gray4Raw, height = 2, rowBytes = 3, filterStride = 1) { 0 }
        val gray4Png = makePng(5, 2, colorType = 0, scanlineBytes = gray4Scan, bitDepth = 4)
        val gray4Samples = intArrayOf(0, 5, 10, 12, 15, 15, 3, 7, 1, 8)
        val expectedGray4 = ByteArray(gray4Samples.size * 4)
        for (p in gray4Samples.indices) {
            val g = ((gray4Samples[p] * 255) / 15).toByte()
            expectedGray4[p * 4] = g
            expectedGray4[p * 4 + 1] = g
            expectedGray4[p * 4 + 2] = g
            expectedGray4[p * 4 + 3] = 0xFF.toByte()
        }
        assertContentEquals(expectedGray4, PngDecoder.decode(gray4Png).rgbaBytes)

        // Single-IDAT vs multi-IDAT split (3-byte chunks with an empty IDAT in between)
        val singlePng = makePng(4, 3, colorType = 6, scanlineBytes = makeRgba4x3Scanlines())
        val multiPng = makePng(
            4,
            3,
            colorType = 6,
            scanlineBytes = makeRgba4x3Scanlines(),
            idatChunkSize = 3,
            insertEmptyIdat = true,
        )
        assertContentEquals(PngDecoder.decode(singlePng).rgbaBytes, PngDecoder.decode(multiPng).rgbaBytes)
    }

    private fun makeRgba4x3Scanlines(): ByteArray {
        val raw = ByteArray(4 * 3 * 4) { i -> ((i * 31 + 7) and 0xFF).toByte() }
        return encodeFilteredScanlines(raw, height = 3, rowBytes = 16, filterStride = 4) { y -> y % 5 }
    }

    // --- 4. SixelDecoder tests ---

    @Test
    fun `SixelDecoder handles register selection RGB HLS and more than 8 trailing params`() {
        // Default VT340 register 1 (blue), RGB reg 5, HLS reg 6, clamped high reg 9999
        val decoded = SixelDecoder.decode(
            data = "#1@#5;2;100;50;0@#6;1;120;50;100@#9999;2;0;100;100@",
            backgroundSelect = 1,
        )
        assertNotNull(decoded)
        assertEquals(4, decoded.widthPx)
        assertEquals(6, decoded.heightPx)
        assertPixelRgba(decoded, 0, 0, 0x33, 0x33, 0xCC, 0xFF)
        assertPixelRgba(decoded, 1, 0, 0xFF, 0x80, 0x00, 0xFF)
        assertPixelRgba(decoded, 2, 0, 0xFF, 0x00, 0x00, 0xFF)
        assertPixelRgba(decoded, 3, 0, 0x00, 0xFF, 0xFF, 0xFF)

        // > 8 trailing params on both '"' (12 params) and '#' (15 params)
        val trailing = SixelDecoder.decode(
            data = "\"1;1;4;6;9;10;11;12;13;14;15;16#2;2;100;0;0;1;2;3;4;5;6;7;8;9;10!2~#3;;;;;;;;;;@",
            backgroundSelect = 0,
            backgroundRgb = 0x112233,
        )
        assertNotNull(trailing)
        assertEquals(4, trailing.widthPx)
        assertEquals(6, trailing.heightPx)
        assertPixelRgba(trailing, 0, 0, 0xFF, 0x00, 0x00, 0xFF)
        assertPixelRgba(trailing, 1, 5, 0xFF, 0x00, 0x00, 0xFF)
        // Register 3 with trailing semicolons keeps VT340 default green (0x33CC33)
        assertPixelRgba(trailing, 2, 0, 0x33, 0xCC, 0x33, 0xFF)
        assertPixelRgba(trailing, 3, 0, 0x11, 0x22, 0x33, 0xFF)
    }

    @Test
    fun `SixelDecoder handles repeats carriage return next band backgrounds and budget overflow`() {
        // !5~ draws 5x6 red, $ returns to x=0, !0@ and !@ each draw 1 pixel in green/blue,
        // '-' advances to band y=6 where '_' sets only y=11 (bit 5 = 32).
        val decoded = SixelDecoder.decode(
            data = "#1;2;100;0;0!5~$#2;2;0;100;0!0@#3;2;0;0;100!@-#4;2;100;100;0_",
            backgroundSelect = 1,
        )
        assertNotNull(decoded)
        assertEquals(5, decoded.widthPx)
        assertEquals(12, decoded.heightPx)
        assertEquals(6, decoded.finalCursorY)
        assertPixelRgba(decoded, 0, 0, 0x00, 0xFF, 0x00, 0xFF)
        assertPixelRgba(decoded, 1, 0, 0x00, 0x00, 0xFF, 0xFF)
        assertPixelRgba(decoded, 2, 0, 0xFF, 0x00, 0x00, 0xFF)
        assertPixelRgba(decoded, 4, 5, 0xFF, 0x00, 0x00, 0xFF)
        // Unset pixel in band 1 with backgroundSelect = 1 is transparent
        assertPixelRgba(decoded, 0, 6, 0x00, 0x00, 0x00, 0x00)
        // '_' = bit 5 -> y = 6 + 5 = 11 is yellow
        assertPixelRgba(decoded, 0, 11, 0xFF, 0xFF, 0x00, 0xFF)

        // Opaque vs transparent background
        val opaque = SixelDecoder.decode(data = "#1;2;100;0;0@", backgroundSelect = 0, backgroundRgb = 0x203040)
        assertNotNull(opaque)
        assertPixelRgba(opaque, 0, 1, 0x20, 0x30, 0x40, 0xFF)

        val transparent = SixelDecoder.decode(data = "#1;2;100;0;0@", backgroundSelect = 1, backgroundRgb = 0x203040)
        assertNotNull(transparent)
        assertPixelRgba(transparent, 0, 1, 0x00, 0x00, 0x00, 0x00)

        // Budget overflow & empty inputs return null
        assertNull(SixelDecoder.decode(data = "", maxImageMemoryBytes = 1024))
        assertNull(SixelDecoder.decode(data = "@", maxImageMemoryBytes = 0))
        assertNull(SixelDecoder.decode(data = "!10000~", maxImageMemoryBytes = 1024))
        assertNull(SixelDecoder.decode(data = "\"1;1;100;100#1@", maxImageMemoryBytes = 1024))
        assertNull(SixelDecoder.decode(data = "!4~" + "-!4~".repeat(20), maxImageMemoryBytes = 1024))
    }

    private fun assertPixelRgba(img: DecodedSixelImage, x: Int, y: Int, r: Int, g: Int, b: Int, a: Int) {
        val off = (y * img.widthPx + x) * 4
        assertEquals(r, img.rgbaBytes[off].toInt() and 0xFF, "R mismatch at ($x, $y)")
        assertEquals(g, img.rgbaBytes[off + 1].toInt() and 0xFF, "G mismatch at ($x, $y)")
        assertEquals(b, img.rgbaBytes[off + 2].toInt() and 0xFF, "B mismatch at ($x, $y)")
        assertEquals(a, img.rgbaBytes[off + 3].toInt() and 0xFF, "A mismatch at ($x, $y)")
    }
}
