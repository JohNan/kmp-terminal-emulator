package com.johnan.terminal.core

/**
 * Pure-KMP RFC 4648 Base64 encoder and decoder shared across core and TUI modules.
 */
object Base64Codec {
    private const val BASE64_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    private val ENCODE_TABLE: CharArray = BASE64_CHARS.toCharArray()
    private val DECODE_TABLE = IntArray(256) { -1 }.apply {
        for (i in BASE64_CHARS.indices) {
            this[BASE64_CHARS[i].code] = i
        }
    }

    /**
     * Decodes a Base64-encoded string (padded or unpadded RFC 4648), ignoring ASCII whitespace.
     *
     * @throws IllegalArgumentException if [src] contains invalid Base64 characters, padding, or length.
     */
    fun decode(src: String): ByteArray {
        val srcLen = src.length
        if (srcLen == 0) return ByteArray(0)
        if (isAsciiWhitespace(src[srcLen - 1])) {
            return decodeWithWhitespace(src)
        }
        return decodeStringDirect(src)
    }

    private fun isAsciiWhitespace(c: Char): Boolean = c == ' ' || c == '\n' || c == '\r' || c == '\t'

    private fun containsAsciiWhitespace(src: String): Boolean {
        for (k in 0 until src.length) {
            if (isAsciiWhitespace(src[k])) return true
        }
        return false
    }

    private fun fallbackOrThrow(src: String, errorMessage: String): ByteArray = if (containsAsciiWhitespace(src)) {
        decodeWithWhitespace(src)
    } else {
        throw IllegalArgumentException(errorMessage)
    }

    private fun decodeWithWhitespace(src: String): ByteArray {
        val srcLen = src.length
        var cleanLen = 0
        for (k in 0 until srcLen) {
            if (!isAsciiWhitespace(src[k])) {
                cleanLen++
            }
        }
        if (cleanLen == 0) return ByteArray(0)

        val clean = CharArray(cleanLen)
        var outIdx = 0
        for (k in 0 until srcLen) {
            val c = src[k]
            if (!isAsciiWhitespace(c)) {
                clean[outIdx++] = c
            }
        }
        return decodeChars(clean, cleanLen)
    }

    private fun decodeStringDirect(src: String): ByteArray {
        val len = src.length
        var padding = 0
        while (padding < len && src[len - 1 - padding] == '=') {
            padding++
        }
        if (padding > 2) {
            return fallbackOrThrow(src, "Invalid Base64 padding")
        }

        val effectiveLen = len - padding
        if (effectiveLen % 4 == 1) {
            return fallbackOrThrow(src, "Invalid Base64 length")
        }
        if (effectiveLen == 0) return ByteArray(0)

        val table = DECODE_TABLE
        val result = ByteArray((effectiveLen * 3) / 4)
        var byteIdx = 0
        var i = 0
        while (i + 3 < effectiveLen) {
            val ch0 = src[i].code
            val ch1 = src[i + 1].code
            val ch2 = src[i + 2].code
            val ch3 = src[i + 3].code
            val c0 = if (ch0 < 256) table[ch0] else -1
            val c1 = if (ch1 < 256) table[ch1] else -1
            val c2 = if (ch2 < 256) table[ch2] else -1
            val c3 = if (ch3 < 256) table[ch3] else -1
            if ((c0 or c1 or c2 or c3) < 0) {
                return fallbackOrThrow(src, "Invalid Base64 character")
            }

            val triplet = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            result[byteIdx++] = (triplet ushr 16).toByte()
            result[byteIdx++] = (triplet ushr 8).toByte()
            result[byteIdx++] = triplet.toByte()
            i += 4
        }

        val rem = effectiveLen - i
        if (rem == 2) {
            val ch0 = src[i].code
            val ch1 = src[i + 1].code
            val c0 = if (ch0 < 256) table[ch0] else -1
            val c1 = if (ch1 < 256) table[ch1] else -1
            if ((c0 or c1) < 0) {
                return fallbackOrThrow(src, "Invalid Base64 character")
            }
            result[byteIdx] = ((c0 shl 2) or (c1 ushr 4)).toByte()
        } else if (rem == 3) {
            val ch0 = src[i].code
            val ch1 = src[i + 1].code
            val ch2 = src[i + 2].code
            val c0 = if (ch0 < 256) table[ch0] else -1
            val c1 = if (ch1 < 256) table[ch1] else -1
            val c2 = if (ch2 < 256) table[ch2] else -1
            if ((c0 or c1 or c2) < 0) {
                return fallbackOrThrow(src, "Invalid Base64 character")
            }
            result[byteIdx++] = ((c0 shl 2) or (c1 ushr 4)).toByte()
            result[byteIdx] = (((c1 and 0x0F) shl 4) or (c2 ushr 2)).toByte()
        }
        return result
    }

    private fun decodeChars(src: CharArray, len: Int): ByteArray {
        var padding = 0
        while (padding < len && src[len - 1 - padding] == '=') {
            padding++
        }
        if (padding > 2) {
            throw IllegalArgumentException("Invalid Base64 padding")
        }

        val effectiveLen = len - padding
        if (effectiveLen % 4 == 1) {
            throw IllegalArgumentException("Invalid Base64 length")
        }
        if (effectiveLen == 0) return ByteArray(0)

        val table = DECODE_TABLE
        val result = ByteArray((effectiveLen * 3) / 4)
        var byteIdx = 0
        var i = 0
        while (i + 3 < effectiveLen) {
            val ch0 = src[i].code
            val ch1 = src[i + 1].code
            val ch2 = src[i + 2].code
            val ch3 = src[i + 3].code
            val c0 = if (ch0 < 256) table[ch0] else -1
            val c1 = if (ch1 < 256) table[ch1] else -1
            val c2 = if (ch2 < 256) table[ch2] else -1
            val c3 = if (ch3 < 256) table[ch3] else -1
            if ((c0 or c1 or c2 or c3) < 0) {
                throw IllegalArgumentException("Invalid Base64 character")
            }

            val triplet = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            result[byteIdx++] = (triplet ushr 16).toByte()
            result[byteIdx++] = (triplet ushr 8).toByte()
            result[byteIdx++] = triplet.toByte()
            i += 4
        }

        val rem = effectiveLen - i
        if (rem == 2) {
            val ch0 = src[i].code
            val ch1 = src[i + 1].code
            val c0 = if (ch0 < 256) table[ch0] else -1
            val c1 = if (ch1 < 256) table[ch1] else -1
            if ((c0 or c1) < 0) {
                throw IllegalArgumentException("Invalid Base64 character")
            }
            result[byteIdx] = ((c0 shl 2) or (c1 ushr 4)).toByte()
        } else if (rem == 3) {
            val ch0 = src[i].code
            val ch1 = src[i + 1].code
            val ch2 = src[i + 2].code
            val c0 = if (ch0 < 256) table[ch0] else -1
            val c1 = if (ch1 < 256) table[ch1] else -1
            val c2 = if (ch2 < 256) table[ch2] else -1
            if ((c0 or c1 or c2) < 0) {
                throw IllegalArgumentException("Invalid Base64 character")
            }
            result[byteIdx++] = ((c0 shl 2) or (c1 ushr 4)).toByte()
            result[byteIdx] = (((c1 and 0x0F) shl 4) or (c2 ushr 2)).toByte()
        }
        return result
    }

    /**
     * Encodes [bytes] as a standard padded Base64 string.
     */
    fun encode(bytes: ByteArray, offset: Int = 0, length: Int = bytes.size - offset): String {
        if (length <= 0) return ""
        val sb = StringBuilder(((length + 2) / 3) * 4)
        appendEncoded(bytes, sb, offset, length)
        return sb.toString()
    }

    /**
     * Appends Base64-encoded [bytes] slice directly into [out] without intermediate string allocations.
     */
    fun appendEncoded(
        bytes: ByteArray,
        out: StringBuilder,
        offset: Int = 0,
        length: Int = bytes.size - offset,
    ) {
        if (length <= 0) return
        val start = offset.coerceAtLeast(0)
        val end = (offset + length).coerceAtMost(bytes.size)
        val actualLen = end - start
        if (actualLen <= 0) return

        out.ensureCapacity(out.length + ((actualLen + 2) / 3) * 4)
        val table = ENCODE_TABLE
        var i = start
        while (i + 2 < end) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = bytes[i + 1].toInt() and 0xFF
            val b2 = bytes[i + 2].toInt() and 0xFF
            i += 3
            out.append(table[b0 ushr 2])
            out.append(table[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            out.append(table[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
            out.append(table[b2 and 0x3F])
        }

        val rem = end - i
        if (rem == 1) {
            val b0 = bytes[i].toInt() and 0xFF
            out.append(table[b0 ushr 2])
            out.append(table[(b0 and 0x03) shl 4])
            out.append("==")
        } else if (rem == 2) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = bytes[i + 1].toInt() and 0xFF
            out.append(table[b0 ushr 2])
            out.append(table[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            out.append(table[(b1 and 0x0F) shl 2])
            out.append('=')
        }
    }
}
