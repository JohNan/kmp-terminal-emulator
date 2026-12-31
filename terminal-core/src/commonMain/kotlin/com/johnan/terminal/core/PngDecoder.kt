package com.johnan.terminal.core

/**
 * Pure Kotlin PNG decoder supporting 1, 2, 4, 8, and 16-bit PNG images.
 */
object PngDecoder {
    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(),
        0x50.toByte(),
        0x4E.toByte(),
        0x47.toByte(),
        0x0D.toByte(),
        0x0A.toByte(),
        0x1A.toByte(),
        0x0A.toByte(),
    )

    data class DecodedPng(
        val width: Int,
        val height: Int,
        val rgbaBytes: ByteArray,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is DecodedPng) return false
            return width == other.width && height == other.height && rgbaBytes.contentEquals(other.rgbaBytes)
        }

        override fun hashCode(): Int {
            var result = width
            result = 31 * result + height
            result = 31 * result + rgbaBytes.contentHashCode()
            return result
        }
    }

    /**
     * Decodes PNG byte array into raw RGBA pixels.
     *
     * @param pngBytes Raw PNG file bytes.
     * @param maxOutputBytes Maximum allowed RGBA byte count (width * height * 4).
     * @return Decoded width, height, and RGBA pixel byte array.
     */
    fun decode(pngBytes: ByteArray, maxOutputBytes: Int = 32 * 1024 * 1024): DecodedPng {
        require(pngBytes.size >= 8) { "PNG file too short: ${pngBytes.size} bytes" }
        for (i in 0 until 8) {
            require(pngBytes[i] == PNG_SIGNATURE[i]) { "Invalid PNG signature" }
        }

        var offset = 8
        var width = 0
        var height = 0
        var bitDepth = 0
        var colorType = 0
        var plte: ByteArray? = null
        var trns: ByteArray? = null
        val idatChunks = mutableListOf<ByteArray>()
        var totalIdatBytes = 0

        while (offset + 8 <= pngBytes.size) {
            val length = readInt32(pngBytes, offset)
            require(length >= 0) { "Invalid PNG chunk length: $length" }
            offset += 4
            val type = (0 until 4).map { pngBytes[offset + it].toInt().toChar() }.joinToString("")
            offset += 4
            require(offset + length + 4 <= pngBytes.size) { "Premature end of PNG file in chunk $type" }

            when (type) {
                "IHDR" -> {
                    width = readInt32(pngBytes, offset)
                    height = readInt32(pngBytes, offset + 4)
                    bitDepth = pngBytes[offset + 8].toInt() and 0xFF
                    colorType = pngBytes[offset + 9].toInt() and 0xFF
                    val compression = pngBytes[offset + 10].toInt() and 0xFF
                    val filter = pngBytes[offset + 11].toInt() and 0xFF
                    val interlace = pngBytes[offset + 12].toInt() and 0xFF

                    require(width > 0 && height > 0) { "Invalid PNG dimensions: ${width}x$height" }
                    val validBitDepth = when (colorType) {
                        0 -> bitDepth in intArrayOf(1, 2, 4, 8, 16)
                        2 -> bitDepth in intArrayOf(8, 16)
                        3 -> bitDepth in intArrayOf(1, 2, 4, 8)
                        4 -> bitDepth in intArrayOf(8, 16)
                        6 -> bitDepth in intArrayOf(8, 16)
                        else -> throw IllegalArgumentException("Unsupported PNG color type: $colorType")
                    }
                    require(validBitDepth) {
                        "Unsupported PNG bit depth $bitDepth for color type $colorType"
                    }
                    require(compression == 0) { "Unsupported PNG compression method: $compression" }
                    require(filter == 0) { "Unsupported PNG filter method: $filter" }
                    require(interlace == 0) { "Interlaced PNG is not supported" }

                    if (width.toLong() * height.toLong() * 4L > maxOutputBytes.toLong()) {
                        throw IllegalArgumentException("PNG dimensions exceed maxOutputBytes")
                    }
                }
                "PLTE" -> {
                    plte = pngBytes.copyOfRange(offset, offset + length)
                }
                "tRNS" -> {
                    trns = pngBytes.copyOfRange(offset, offset + length)
                }
                "IDAT" -> {
                    val chunk = pngBytes.copyOfRange(offset, offset + length)
                    idatChunks.add(chunk)
                    totalIdatBytes += length
                }
                "IEND" -> {
                    offset += length + 4
                    break
                }
            }
            offset += length + 4
        }

        require(width > 0 && height > 0 && totalIdatBytes > 0) { "Incomplete PNG data" }

        val idatBytes = ByteArray(totalIdatBytes)
        var idatOffset = 0
        for (chunk in idatChunks) {
            chunk.copyInto(idatBytes, idatOffset)
            idatOffset += chunk.size
        }

        val channels = when (colorType) {
            0 -> 1
            2 -> 3
            3 -> 1
            4 -> 2
            6 -> 4
            else -> throw IllegalArgumentException("Unsupported color type: $colorType")
        }

        val bitsPerPixel = channels * bitDepth
        val filterStride = ((bitsPerPixel + 7) / 8).coerceAtLeast(1)
        val scanlineDataSizeLong = (width.toLong() * bitsPerPixel.toLong() + 7L) / 8L
        require(scanlineDataSizeLong in 1L..Int.MAX_VALUE.toLong()) {
            "Invalid PNG scanline size: $scanlineDataSizeLong"
        }
        val scanlineDataSize = scanlineDataSizeLong.toInt()
        val expectedScanlineLength = 1L + scanlineDataSizeLong
        val expectedTotalBytes = height.toLong() * expectedScanlineLength
        val maxInflateBytes = (maxOutputBytes.toLong() * 2L + height.toLong()).coerceAtMost(Int.MAX_VALUE.toLong())
        require(expectedTotalBytes in 1L..maxInflateBytes) {
            "PNG decompressed size exceeds maxOutputBytes budget: $expectedTotalBytes"
        }

        val decompressed = ZlibInflater.inflate(idatBytes, expectedTotalBytes.toInt())

        require(decompressed.size.toLong() == expectedTotalBytes) {
            "Decompressed PNG data size mismatch: expected $expectedTotalBytes, got ${decompressed.size}"
        }

        val rgbaBytes = ByteArray(width * height * 4)
        var prevScanline = ByteArray(scanlineDataSize)
        var currScanline = ByteArray(scanlineDataSize)
        var decompOffset = 0

        val trnsR = if (colorType == 2 && trns != null && trns.size >= 6) (trns[1].toInt() and 0xFF) else -1
        val trnsG = if (colorType == 2 && trns != null && trns.size >= 6) (trns[3].toInt() and 0xFF) else -1
        val trnsB = if (colorType == 2 && trns != null && trns.size >= 6) (trns[5].toInt() and 0xFF) else -1
        val trnsR16 = if (colorType == 2 && trns != null && trns.size >= 6) readUInt16(trns, 0) else -1
        val trnsG16 = if (colorType == 2 && trns != null && trns.size >= 6) readUInt16(trns, 2) else -1
        val trnsB16 = if (colorType == 2 && trns != null && trns.size >= 6) readUInt16(trns, 4) else -1
        val trnsGray16 = if (colorType == 0 && trns != null && trns.size >= 2) readUInt16(trns, 0) else -1

        for (y in 0 until height) {
            val filterType = decompressed[decompOffset++].toInt() and 0xFF
            for (x in 0 until scanlineDataSize) {
                val a = if (x >= filterStride) (currScanline[x - filterStride].toInt() and 0xFF) else 0
                val b = if (y > 0) (prevScanline[x].toInt() and 0xFF) else 0
                val c = if (x >= filterStride && y > 0) (prevScanline[x - filterStride].toInt() and 0xFF) else 0
                val raw = decompressed[decompOffset + x].toInt() and 0xFF
                val recon = when (filterType) {
                    0 -> raw
                    1 -> raw + a
                    2 -> raw + b
                    3 -> raw + (a + b) / 2
                    4 -> raw + paethPredictor(a, b, c)
                    else -> throw IllegalArgumentException("Unknown PNG filter type: $filterType")
                } and 0xFF
                currScanline[x] = recon.toByte()
            }
            decompOffset += scanlineDataSize

            val rowDstOffset = y * width * 4
            when (bitDepth) {
                8 -> decodeRow8Bit(
                    colorType = colorType,
                    width = width,
                    currScanline = currScanline,
                    scanlineDataSize = scanlineDataSize,
                    rgbaBytes = rgbaBytes,
                    rowDstOffset = rowDstOffset,
                    plte = plte,
                    trns = trns,
                    trnsR = trnsR,
                    trnsG = trnsG,
                    trnsB = trnsB,
                    trnsGray = trnsGray16,
                )
                16 -> decodeRow16Bit(
                    colorType = colorType,
                    width = width,
                    currScanline = currScanline,
                    rgbaBytes = rgbaBytes,
                    rowDstOffset = rowDstOffset,
                    trnsR16 = trnsR16,
                    trnsG16 = trnsG16,
                    trnsB16 = trnsB16,
                    trnsGray16 = trnsGray16,
                )
                else -> decodeRowSubByte(
                    colorType = colorType,
                    bitDepth = bitDepth,
                    width = width,
                    currScanline = currScanline,
                    rgbaBytes = rgbaBytes,
                    rowDstOffset = rowDstOffset,
                    plte = plte,
                    trns = trns,
                    trnsGray = trnsGray16,
                )
            }

            val temp = prevScanline
            prevScanline = currScanline
            currScanline = temp
        }

        return DecodedPng(width, height, rgbaBytes)
    }

    private fun decodeRow8Bit(
        colorType: Int,
        width: Int,
        currScanline: ByteArray,
        scanlineDataSize: Int,
        rgbaBytes: ByteArray,
        rowDstOffset: Int,
        plte: ByteArray?,
        trns: ByteArray?,
        trnsR: Int,
        trnsG: Int,
        trnsB: Int,
        trnsGray: Int,
    ) {
        when (colorType) {
            6 -> {
                currScanline.copyInto(rgbaBytes, rowDstOffset, 0, scanlineDataSize)
            }
            2 -> {
                for (x in 0 until width) {
                    val srcIdx = x * 3
                    val dstIdx = rowDstOffset + x * 4
                    val r = currScanline[srcIdx].toInt() and 0xFF
                    val g = currScanline[srcIdx + 1].toInt() and 0xFF
                    val b = currScanline[srcIdx + 2].toInt() and 0xFF
                    val isTrns = (r == trnsR && g == trnsG && b == trnsB)
                    rgbaBytes[dstIdx] = r.toByte()
                    rgbaBytes[dstIdx + 1] = g.toByte()
                    rgbaBytes[dstIdx + 2] = b.toByte()
                    rgbaBytes[dstIdx + 3] = if (isTrns) 0 else 0xFF.toByte()
                }
            }
            3 -> {
                requireNotNull(plte) { "Missing PLTE chunk for indexed-color PNG" }
                for (x in 0 until width) {
                    val idx = currScanline[x].toInt() and 0xFF
                    val plteIdx = idx * 3
                    require(plteIdx + 2 < plte.size) { "Palette index out of bounds: $idx" }
                    val dstIdx = rowDstOffset + x * 4
                    rgbaBytes[dstIdx] = plte[plteIdx]
                    rgbaBytes[dstIdx + 1] = plte[plteIdx + 1]
                    rgbaBytes[dstIdx + 2] = plte[plteIdx + 2]
                    rgbaBytes[dstIdx + 3] = if (trns != null && idx < trns.size) trns[idx] else 0xFF.toByte()
                }
            }
            4 -> {
                for (x in 0 until width) {
                    val gray = currScanline[x * 2]
                    val alpha = currScanline[x * 2 + 1]
                    val dstIdx = rowDstOffset + x * 4
                    rgbaBytes[dstIdx] = gray
                    rgbaBytes[dstIdx + 1] = gray
                    rgbaBytes[dstIdx + 2] = gray
                    rgbaBytes[dstIdx + 3] = alpha
                }
            }
            0 -> {
                for (x in 0 until width) {
                    val gray = currScanline[x].toInt() and 0xFF
                    val dstIdx = rowDstOffset + x * 4
                    val isTrns = (gray == trnsGray)
                    rgbaBytes[dstIdx] = gray.toByte()
                    rgbaBytes[dstIdx + 1] = gray.toByte()
                    rgbaBytes[dstIdx + 2] = gray.toByte()
                    rgbaBytes[dstIdx + 3] = if (isTrns) 0 else 0xFF.toByte()
                }
            }
        }
    }

    private fun decodeRowSubByte(
        colorType: Int,
        bitDepth: Int,
        width: Int,
        currScanline: ByteArray,
        rgbaBytes: ByteArray,
        rowDstOffset: Int,
        plte: ByteArray?,
        trns: ByteArray?,
        trnsGray: Int,
    ) {
        val maxVal = (1 shl bitDepth) - 1
        var bitPos = 0
        when (colorType) {
            0 -> {
                for (x in 0 until width) {
                    val byteIdx = bitPos ushr 3
                    val shift = 8 - bitDepth - (bitPos and 7)
                    val sample = ((currScanline[byteIdx].toInt() and 0xFF) ushr shift) and maxVal
                    bitPos += bitDepth
                    val gray = (sample * 255) / maxVal
                    val dstIdx = rowDstOffset + x * 4
                    rgbaBytes[dstIdx] = gray.toByte()
                    rgbaBytes[dstIdx + 1] = gray.toByte()
                    rgbaBytes[dstIdx + 2] = gray.toByte()
                    rgbaBytes[dstIdx + 3] = if (sample == trnsGray) 0 else 0xFF.toByte()
                }
            }
            3 -> {
                requireNotNull(plte) { "Missing PLTE chunk for indexed-color PNG" }
                for (x in 0 until width) {
                    val byteIdx = bitPos ushr 3
                    val shift = 8 - bitDepth - (bitPos and 7)
                    val idx = ((currScanline[byteIdx].toInt() and 0xFF) ushr shift) and maxVal
                    bitPos += bitDepth
                    val plteIdx = idx * 3
                    require(plteIdx + 2 < plte.size) { "Palette index out of bounds: $idx" }
                    val dstIdx = rowDstOffset + x * 4
                    rgbaBytes[dstIdx] = plte[plteIdx]
                    rgbaBytes[dstIdx + 1] = plte[plteIdx + 1]
                    rgbaBytes[dstIdx + 2] = plte[plteIdx + 2]
                    rgbaBytes[dstIdx + 3] = if (trns != null && idx < trns.size) trns[idx] else 0xFF.toByte()
                }
            }
        }
    }

    private fun decodeRow16Bit(
        colorType: Int,
        width: Int,
        currScanline: ByteArray,
        rgbaBytes: ByteArray,
        rowDstOffset: Int,
        trnsR16: Int,
        trnsG16: Int,
        trnsB16: Int,
        trnsGray16: Int,
    ) {
        when (colorType) {
            6 -> {
                for (x in 0 until width) {
                    val srcIdx = x * 8
                    val dstIdx = rowDstOffset + x * 4
                    rgbaBytes[dstIdx] = currScanline[srcIdx]
                    rgbaBytes[dstIdx + 1] = currScanline[srcIdx + 2]
                    rgbaBytes[dstIdx + 2] = currScanline[srcIdx + 4]
                    rgbaBytes[dstIdx + 3] = currScanline[srcIdx + 6]
                }
            }
            2 -> {
                for (x in 0 until width) {
                    val srcIdx = x * 6
                    val dstIdx = rowDstOffset + x * 4
                    val r16 = readUInt16(currScanline, srcIdx)
                    val g16 = readUInt16(currScanline, srcIdx + 2)
                    val b16 = readUInt16(currScanline, srcIdx + 4)
                    val isTrns = (r16 == trnsR16 && g16 == trnsG16 && b16 == trnsB16)
                    rgbaBytes[dstIdx] = currScanline[srcIdx]
                    rgbaBytes[dstIdx + 1] = currScanline[srcIdx + 2]
                    rgbaBytes[dstIdx + 2] = currScanline[srcIdx + 4]
                    rgbaBytes[dstIdx + 3] = if (isTrns) 0 else 0xFF.toByte()
                }
            }
            4 -> {
                for (x in 0 until width) {
                    val srcIdx = x * 4
                    val dstIdx = rowDstOffset + x * 4
                    val gray = currScanline[srcIdx]
                    rgbaBytes[dstIdx] = gray
                    rgbaBytes[dstIdx + 1] = gray
                    rgbaBytes[dstIdx + 2] = gray
                    rgbaBytes[dstIdx + 3] = currScanline[srcIdx + 2]
                }
            }
            0 -> {
                for (x in 0 until width) {
                    val srcIdx = x * 2
                    val dstIdx = rowDstOffset + x * 4
                    val gray16 = readUInt16(currScanline, srcIdx)
                    val gray = currScanline[srcIdx]
                    val isTrns = (gray16 == trnsGray16)
                    rgbaBytes[dstIdx] = gray
                    rgbaBytes[dstIdx + 1] = gray
                    rgbaBytes[dstIdx + 2] = gray
                    rgbaBytes[dstIdx + 3] = if (isTrns) 0 else 0xFF.toByte()
                }
            }
        }
    }

    private fun readUInt16(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)

    private fun readInt32(data: ByteArray, offset: Int): Int = ((data[offset].toInt() and 0xFF) shl 24) or
        ((data[offset + 1].toInt() and 0xFF) shl 16) or
        ((data[offset + 2].toInt() and 0xFF) shl 8) or
        (data[offset + 3].toInt() and 0xFF)

    private fun paethPredictor(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = kotlin.math.abs(p - a)
        val pb = kotlin.math.abs(p - b)
        val pc = kotlin.math.abs(p - c)
        return if (pa <= pb && pa <= pc) {
            a
        } else if (pb <= pc) {
            b
        } else {
            c
        }
    }
}
