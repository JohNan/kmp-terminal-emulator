package com.johnan.terminal.core

/**
 * Pure Kotlin RFC 1950 (Zlib) and RFC 1951 (Deflate) decompressor.
 */
object ZlibInflater {
    private val CL_CODE_ORDER = intArrayOf(16, 17, 18, 0, 8, 7, 9, 6, 10, 5, 11, 4, 12, 3, 13, 2, 14, 1, 15)

    private val LENGTH_BASE = intArrayOf(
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
    private val LENGTH_EXTRA_BITS = intArrayOf(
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

    private val DIST_BASE = intArrayOf(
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
    private val DIST_EXTRA_BITS = intArrayOf(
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

    private val FIXED_LIT_LENGTHS = IntArray(288) { i ->
        when (i) {
            in 0..143 -> 8
            in 144..255 -> 9
            in 256..279 -> 7
            in 280..287 -> 8
            else -> 0
        }
    }
    private val FIXED_DIST_LENGTHS = IntArray(32) { 5 }

    private val FIXED_LIT_TREE by lazy { HuffmanTree(FIXED_LIT_LENGTHS) }
    private val FIXED_DIST_TREE by lazy { HuffmanTree(FIXED_DIST_LENGTHS) }

    private const val ADLER_MOD = 65521L
    private const val ADLER_NMAX = 5552

    /**
     * Inflates an RFC 1950 zlib-compressed payload.
     *
     * @param input Raw zlib-compressed bytes.
     * @param maxOutputBytes Maximum allowed decompressed byte count.
     * @return Decompressed byte array.
     */
    fun inflate(input: ByteArray, maxOutputBytes: Int = 32 * 1024 * 1024): ByteArray =
        inflate(input, 0, input.size, maxOutputBytes)

    internal fun inflate(
        input: ByteArray,
        startOffset: Int,
        length: Int,
        maxOutputBytes: Int = 32 * 1024 * 1024,
        expectedOutputBytes: Int = -1,
    ): ByteArray {
        require(maxOutputBytes >= 0) { "Invalid maxOutputBytes: $maxOutputBytes" }
        require(startOffset >= 0 && length >= 0 && startOffset.toLong() + length.toLong() <= input.size.toLong()) {
            "Invalid Zlib input range: startOffset=$startOffset, length=$length, size=${input.size}"
        }
        require(length >= 6) { "Zlib input too short: $length bytes" }

        val endOffset = startOffset + length
        val cmf = input[startOffset].toInt() and 0xFF
        val flg = input[startOffset + 1].toInt() and 0xFF
        require((cmf * 256 + flg) % 31 == 0) { "Invalid Zlib header checksum" }

        val cm = cmf and 0x0F
        require(cm == 8) { "Unsupported compression method: $cm" }

        val fdict = (flg and 0x20) != 0
        var offset = startOffset + 2
        if (fdict) {
            offset += 4
        }

        val reader = BitReader(input, offset, endOffset)
        val initialCap = if (expectedOutputBytes > 0) {
            minOf(expectedOutputBytes, maxOutputBytes)
        } else {
            minOf(length.toLong() * 2L, maxOutputBytes.toLong()).toInt().coerceAtLeast(1024)
        }
        val out = InflateOutput(ByteArray(initialCap), 0, maxOutputBytes)

        var isFinal = false
        while (!isFinal) {
            val bfinal = reader.readBits(1)
            isFinal = bfinal == 1
            val btype = reader.readBits(2)

            when (btype) {
                0 -> {
                    // Uncompressed block
                    reader.alignToByte()
                    val len = reader.readByte() or (reader.readByte() shl 8)
                    val nlen = reader.readByte() or (reader.readByte() shl 8)
                    require((len xor nlen) == 0xFFFF) { "Invalid uncompressed block length: len=$len, nlen=$nlen" }
                    out.ensureCapacity(len)
                    reader.readBytes(out.data, out.size, len)
                    out.size += len
                }
                1 -> {
                    // Compressed with fixed Huffman codes
                    decodeHuffmanBlock(reader, FIXED_LIT_TREE, FIXED_DIST_TREE, out)
                }
                2 -> {
                    // Compressed with dynamic Huffman codes
                    val hlit = reader.readBits(5) + 257
                    val hdist = reader.readBits(5) + 1
                    val hclen = reader.readBits(4) + 4

                    val clLengths = IntArray(19)
                    for (i in 0 until hclen) {
                        clLengths[CL_CODE_ORDER[i]] = reader.readBits(3)
                    }
                    val clTree = HuffmanTree(clLengths)

                    val totalCodes = hlit + hdist
                    val codeLengths = IntArray(totalCodes)
                    var i = 0
                    while (i < totalCodes) {
                        val sym = clTree.decode(reader)
                        when (sym) {
                            in 0..15 -> codeLengths[i++] = sym
                            16 -> {
                                require(i > 0) { "Repeat previous length at index 0" }
                                val prev = codeLengths[i - 1]
                                val repeatCount = reader.readBits(2) + 3
                                require(i + repeatCount <= totalCodes) { "Code length repeat overflow" }
                                repeat(repeatCount) { codeLengths[i++] = prev }
                            }
                            17 -> {
                                val repeatCount = reader.readBits(3) + 3
                                require(i + repeatCount <= totalCodes) { "Code length repeat overflow" }
                                repeat(repeatCount) { codeLengths[i++] = 0 }
                            }
                            18 -> {
                                val repeatCount = reader.readBits(7) + 11
                                require(i + repeatCount <= totalCodes) { "Code length repeat overflow" }
                                repeat(repeatCount) { codeLengths[i++] = 0 }
                            }
                            else -> throw IllegalArgumentException("Invalid code length symbol: $sym")
                        }
                    }

                    val litTree = HuffmanTree(codeLengths, 0, hlit)
                    val distTree = HuffmanTree(codeLengths, hlit, hdist)

                    decodeHuffmanBlock(reader, litTree, distTree, out)
                }
                else -> throw IllegalArgumentException("Unsupported Deflate block type: $btype")
            }
        }

        // Validate Adler-32 checksum (4 bytes big-endian)
        reader.alignToByte()
        val chk0 = reader.readByte()
        val chk1 = reader.readByte()
        val chk2 = reader.readByte()
        val chk3 = reader.readByte()
        val expectedAdler = (chk0 shl 24) or (chk1 shl 16) or (chk2 shl 8) or chk3
        val actualAdler = computeAdler32(out.data, out.size)
        require(expectedAdler == actualAdler) {
            "Adler-32 checksum mismatch: expected $expectedAdler, got $actualAdler"
        }

        return if (out.data.size == out.size) out.data else out.data.copyOf(out.size)
    }

    private class InflateOutput(
        var data: ByteArray,
        var size: Int,
        val maxBytes: Int,
    ) {
        fun ensureCapacity(additional: Int) {
            if (additional < 0 || additional > maxBytes - size) {
                throw IllegalArgumentException("Decompressed payload exceeds maxOutputBytes")
            }
            val needed = size + additional
            if (needed > data.size) {
                val newCap = (data.size.toLong() * 2L).coerceAtMost(maxBytes.toLong()).toInt()
                data = data.copyOf(maxOf(newCap, needed))
            }
        }
    }

    private fun decodeHuffmanBlock(
        reader: BitReader,
        litTree: HuffmanTree,
        distTree: HuffmanTree,
        out: InflateOutput,
    ) {
        var output = out.data
        var outputSize = out.size
        val maxOutputBytes = out.maxBytes

        val src = reader.data
        val endOff = reader.endOffset
        var byteOff = reader.byteOffset
        var bitBuf = reader.bitBuffer
        var bitsInBuf = reader.bitsInBuffer

        val litLut = litTree.lut
        val litMask = litTree.lutMask
        val litHasLong = litTree.hasLongCodes
        val distLut = distTree.lut
        val distMask = distTree.lutMask
        val distHasLong = distTree.hasLongCodes
        val lenBase = LENGTH_BASE
        val lenExtra = LENGTH_EXTRA_BITS
        val distBase = DIST_BASE
        val distExtra = DIST_EXTRA_BITS

        while (true) {
            if (bitsInBuf < 15) {
                if (byteOff + 4 <= endOff) {
                    val chunk = (src[byteOff].toLong() and 0xFFL) or
                        ((src[byteOff + 1].toLong() and 0xFFL) shl 8) or
                        ((src[byteOff + 2].toLong() and 0xFFL) shl 16) or
                        ((src[byteOff + 3].toLong() and 0xFFL) shl 24)
                    bitBuf = bitBuf or (chunk shl bitsInBuf)
                    bitsInBuf += 32
                    byteOff += 4
                } else {
                    while (bitsInBuf <= 56 && byteOff < endOff) {
                        bitBuf = bitBuf or ((src[byteOff++].toLong() and 0xFFL) shl bitsInBuf)
                        bitsInBuf += 8
                    }
                }
            }

            val litEntry = litLut[(bitBuf and litMask).toInt()]
            val sym: Int
            if (litEntry != 0) {
                val codeLen = litEntry and 0xF
                if (codeLen > bitsInBuf) {
                    throw IllegalArgumentException("Unexpected end of compressed stream")
                }
                bitBuf = bitBuf ushr codeLen
                bitsInBuf -= codeLen
                sym = litEntry ushr 4
            } else {
                if (bitsInBuf == 0) {
                    throw IllegalArgumentException("Unexpected end of compressed stream")
                }
                if (!litHasLong) {
                    throw IllegalArgumentException("Invalid Huffman code in stream")
                }
                reader.bitBuffer = bitBuf
                reader.bitsInBuffer = bitsInBuf
                reader.byteOffset = byteOff
                sym = litTree.decodeSlow(reader)
                bitBuf = reader.bitBuffer
                bitsInBuf = reader.bitsInBuffer
                byteOff = reader.byteOffset
            }

            if (sym < 256) {
                if (outputSize >= maxOutputBytes) {
                    throw IllegalArgumentException("Decompressed payload exceeds maxOutputBytes")
                }
                if (outputSize == output.size) {
                    val newCap = (output.size.toLong() * 2L).coerceAtMost(maxOutputBytes.toLong()).toInt()
                    output = output.copyOf(maxOf(newCap, outputSize + 1))
                }
                output[outputSize++] = sym.toByte()
            } else if (sym == 256) {
                break
            } else if (sym in 257..285) {
                val lenIdx = sym - 257
                val extraLenBits = lenExtra[lenIdx]
                val length = if (extraLenBits == 0) {
                    lenBase[lenIdx]
                } else if (bitsInBuf >= extraLenBits) {
                    val extraVal = (bitBuf and ((1L shl extraLenBits) - 1L)).toInt()
                    bitBuf = bitBuf ushr extraLenBits
                    bitsInBuf -= extraLenBits
                    lenBase[lenIdx] + extraVal
                } else {
                    reader.bitBuffer = bitBuf
                    reader.bitsInBuffer = bitsInBuf
                    reader.byteOffset = byteOff
                    val extraVal = reader.readBits(extraLenBits)
                    bitBuf = reader.bitBuffer
                    bitsInBuf = reader.bitsInBuffer
                    byteOff = reader.byteOffset
                    lenBase[lenIdx] + extraVal
                }

                if (bitsInBuf < 24) {
                    if (byteOff + 4 <= endOff) {
                        val chunk = (src[byteOff].toLong() and 0xFFL) or
                            ((src[byteOff + 1].toLong() and 0xFFL) shl 8) or
                            ((src[byteOff + 2].toLong() and 0xFFL) shl 16) or
                            ((src[byteOff + 3].toLong() and 0xFFL) shl 24)
                        bitBuf = bitBuf or (chunk shl bitsInBuf)
                        bitsInBuf += 32
                        byteOff += 4
                    } else {
                        while (bitsInBuf <= 56 && byteOff < endOff) {
                            bitBuf = bitBuf or ((src[byteOff++].toLong() and 0xFFL) shl bitsInBuf)
                            bitsInBuf += 8
                        }
                    }
                }

                val distEntry = distLut[(bitBuf and distMask).toInt()]
                val distSym: Int
                if (distEntry != 0) {
                    val codeLen = distEntry and 0xF
                    if (codeLen > bitsInBuf) {
                        throw IllegalArgumentException("Unexpected end of compressed stream")
                    }
                    bitBuf = bitBuf ushr codeLen
                    bitsInBuf -= codeLen
                    distSym = distEntry ushr 4
                } else {
                    if (bitsInBuf == 0) {
                        throw IllegalArgumentException("Unexpected end of compressed stream")
                    }
                    if (!distHasLong) {
                        throw IllegalArgumentException("Invalid Huffman code in stream")
                    }
                    reader.bitBuffer = bitBuf
                    reader.bitsInBuffer = bitsInBuf
                    reader.byteOffset = byteOff
                    distSym = distTree.decodeSlow(reader)
                    bitBuf = reader.bitBuffer
                    bitsInBuf = reader.bitsInBuffer
                    byteOff = reader.byteOffset
                }

                require(distSym in 0..29) { "Invalid distance symbol: $distSym" }
                val extraDistBits = distExtra[distSym]
                val distance = if (extraDistBits == 0) {
                    distBase[distSym]
                } else if (bitsInBuf >= extraDistBits) {
                    val extraVal = (bitBuf and ((1L shl extraDistBits) - 1L)).toInt()
                    bitBuf = bitBuf ushr extraDistBits
                    bitsInBuf -= extraDistBits
                    distBase[distSym] + extraVal
                } else {
                    reader.bitBuffer = bitBuf
                    reader.bitsInBuffer = bitsInBuf
                    reader.byteOffset = byteOff
                    val extraVal = reader.readBits(extraDistBits)
                    bitBuf = reader.bitBuffer
                    bitsInBuf = reader.bitsInBuffer
                    byteOff = reader.byteOffset
                    distBase[distSym] + extraVal
                }

                require(distance in 1..outputSize) {
                    "Invalid backward distance: $distance with current size $outputSize"
                }
                if (length > maxOutputBytes - outputSize) {
                    throw IllegalArgumentException("Decompressed payload exceeds maxOutputBytes")
                }
                val needed = outputSize + length
                if (needed > output.size) {
                    val newCap = (output.size.toLong() * 2L).coerceAtMost(maxOutputBytes.toLong()).toInt()
                    output = output.copyOf(maxOf(newCap, needed))
                }
                val srcPos = outputSize - distance
                if (distance >= length) {
                    output.copyInto(output, outputSize, srcPos, srcPos + length)
                    outputSize += length
                } else if (distance == 1) {
                    output.fill(output[srcPos], outputSize, needed)
                    outputSize = needed
                } else if (length <= 16) {
                    for (k in 0 until length) {
                        output[outputSize] = output[outputSize - distance]
                        outputSize++
                    }
                } else {
                    val dstStart = outputSize
                    output.copyInto(output, dstStart, srcPos, dstStart)
                    var copied = distance
                    var rem = length - distance
                    outputSize += distance
                    while (rem > 0) {
                        val span = if (copied < rem) copied else rem
                        output.copyInto(output, outputSize, dstStart, dstStart + span)
                        outputSize += span
                        copied += span
                        rem -= span
                    }
                }
            } else {
                throw IllegalArgumentException("Invalid literal/length symbol: $sym")
            }
        }
        reader.bitBuffer = bitBuf
        reader.bitsInBuffer = bitsInBuf
        reader.byteOffset = byteOff
        out.data = output
        out.size = outputSize
    }

    private fun computeAdler32(data: ByteArray, length: Int): Int {
        var s1 = 1L
        var s2 = 0L
        var index = 0
        while (index < length) {
            val chunkEnd = minOf(index + ADLER_NMAX, length)
            while (index < chunkEnd) {
                s1 += (data[index++].toInt() and 0xFF)
                s2 += s1
            }
            s1 %= ADLER_MOD
            s2 %= ADLER_MOD
        }
        return ((s2 shl 16) or s1).toInt()
    }

    private class BitReader(
        internal val data: ByteArray,
        internal var byteOffset: Int,
        internal val endOffset: Int,
    ) {
        var bitBuffer: Long = 0L
        var bitsInBuffer: Int = 0

        fun fillBits() {
            while (bitsInBuffer <= 32 && byteOffset + 4 <= endOffset) {
                val chunk = (data[byteOffset].toLong() and 0xFFL) or
                    ((data[byteOffset + 1].toLong() and 0xFFL) shl 8) or
                    ((data[byteOffset + 2].toLong() and 0xFFL) shl 16) or
                    ((data[byteOffset + 3].toLong() and 0xFFL) shl 24)
                bitBuffer = bitBuffer or (chunk shl bitsInBuffer)
                bitsInBuffer += 32
                byteOffset += 4
            }
            while (bitsInBuffer <= 56 && byteOffset < endOffset) {
                bitBuffer = bitBuffer or ((data[byteOffset++].toLong() and 0xFFL) shl bitsInBuffer)
                bitsInBuffer += 8
            }
        }

        fun consumeBits(n: Int) {
            bitBuffer = bitBuffer ushr n
            bitsInBuffer -= n
        }

        fun readBits(n: Int): Int {
            if (n == 0) return 0
            if (bitsInBuffer < n) {
                fillBits()
                if (bitsInBuffer < n) {
                    throw IllegalArgumentException("Unexpected end of compressed stream")
                }
            }
            val result = (bitBuffer and ((1L shl n) - 1L)).toInt()
            consumeBits(n)
            return result
        }

        fun alignToByte() {
            byteOffset -= (bitsInBuffer ushr 3)
            bitBuffer = 0L
            bitsInBuffer = 0
        }

        fun readByte(): Int {
            alignToByte()
            if (byteOffset >= endOffset) {
                throw IllegalArgumentException("Unexpected end of compressed stream")
            }
            return data[byteOffset++].toInt() and 0xFF
        }

        fun readBytes(out: ByteArray, outOffset: Int, count: Int) {
            alignToByte()
            if (count > endOffset - byteOffset) {
                throw IllegalArgumentException("Unexpected end of compressed stream")
            }
            data.copyInto(out, outOffset, byteOffset, byteOffset + count)
            byteOffset += count
        }
    }

    private class HuffmanTree(
        codeLengths: IntArray,
        start: Int = 0,
        count: Int = codeLengths.size,
    ) {
        private val maxLen: Int
        private val lutBits: Int
        val lut: IntArray
        val lutMask: Long
        val hasLongCodes: Boolean
        private val blCount: IntArray?
        private val firstCode: IntArray?
        private val firstSymOffset: IntArray?
        private val sortedSymbols: IntArray?

        init {
            val end = start + count
            var foundMaxLen = 0
            var totalUsed = 0
            for (i in start until end) {
                val len = codeLengths[i]
                if (len > 0) {
                    totalUsed++
                    if (len > foundMaxLen) foundMaxLen = len
                }
            }

            maxLen = foundMaxLen
            lutBits = if (foundMaxLen == 0) 1 else minOf(foundMaxLen, MAX_LUT_BITS)
            val lutSize = 1 shl lutBits
            lut = IntArray(lutSize)
            lutMask = (lutSize - 1).toLong()
            hasLongCodes = foundMaxLen > lutBits

            if (foundMaxLen > 0) {
                val counts = IntArray(foundMaxLen + 1)
                for (i in start until end) {
                    val len = codeLengths[i]
                    if (len > 0) counts[len]++
                }
                val nextCode = IntArray(foundMaxLen + 1)
                val firstCodes = if (hasLongCodes) IntArray(foundMaxLen + 1) else null
                val offsets = if (hasLongCodes) IntArray(foundMaxLen + 1) else null
                var code = 0
                var symOffset = 0
                for (bits in 1..foundMaxLen) {
                    code = (code + counts[bits - 1]) shl 1
                    nextCode[bits] = code
                    if (hasLongCodes) {
                        firstCodes!![bits] = code
                        offsets!![bits] = symOffset
                        symOffset += counts[bits]
                    }
                }
                val syms = if (hasLongCodes) IntArray(totalUsed) else null
                val writePos = if (hasLongCodes) offsets!!.copyOf() else null
                for (sym in 0 until count) {
                    val len = codeLengths[start + sym]
                    if (len > 0) {
                        val c = nextCode[len]++
                        if (len <= lutBits) {
                            val rev = reverseBits(c, len)
                            val entry = (sym shl 4) or len
                            val step = 1 shl len
                            var idx = rev
                            while (idx < lutSize) {
                                lut[idx] = entry
                                idx += step
                            }
                        }
                        if (hasLongCodes) {
                            syms!![writePos!![len]++] = sym
                        }
                    }
                }
                blCount = if (hasLongCodes) counts else null
                firstCode = firstCodes
                firstSymOffset = offsets
                sortedSymbols = syms
            } else {
                blCount = null
                firstCode = null
                firstSymOffset = null
                sortedSymbols = null
            }
        }

        fun decode(reader: BitReader): Int {
            if (reader.bitsInBuffer < lutBits) {
                reader.fillBits()
            }
            if (reader.bitsInBuffer == 0) {
                throw IllegalArgumentException("Unexpected end of compressed stream")
            }
            val entry = lut[(reader.bitBuffer and lutMask).toInt()]
            if (entry != 0) {
                val len = entry and 0xF
                if (len > reader.bitsInBuffer) {
                    throw IllegalArgumentException("Unexpected end of compressed stream")
                }
                reader.consumeBits(len)
                return entry ushr 4
            }
            if (!hasLongCodes) {
                throw IllegalArgumentException("Invalid Huffman code in stream")
            }
            return decodeSlow(reader)
        }

        fun decodeSlow(reader: BitReader): Int {
            val counts = blCount!!
            val fCodes = firstCode!!
            val fOffsets = firstSymOffset!!
            val syms = sortedSymbols!!
            var code = 0
            for (len in 1..maxLen) {
                code = (code shl 1) or reader.readBits(1)
                val countAtLen = counts[len]
                if (countAtLen > 0) {
                    val diff = code - fCodes[len]
                    if (diff >= 0 && diff < countAtLen) {
                        return syms[fOffsets[len] + diff]
                    }
                }
            }
            throw IllegalArgumentException("Invalid Huffman code in stream")
        }

        companion object {
            private const val MAX_LUT_BITS = 10

            private fun reverseBits(code: Int, len: Int): Int {
                var c = code
                var rev = 0
                for (i in 0 until len) {
                    rev = (rev shl 1) or (c and 1)
                    c = c ushr 1
                }
                return rev
            }
        }
    }
}
