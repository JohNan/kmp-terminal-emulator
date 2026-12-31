package com.johnan.terminal.core

/**
 * Pure-KMP RFC 4648 Base64 encoder and decoder shared across core and TUI modules.
 */
object Base64Codec {
    private const val BASE64_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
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
        val cleanSrc = src.filter { it != '\r' && it != '\n' && it != ' ' && it != '\t' }
        if (cleanSrc.isEmpty()) return ByteArray(0)

        var padding = 0
        while (padding < cleanSrc.length && cleanSrc[cleanSrc.length - 1 - padding] == '=') {
            padding++
        }
        if (padding > 2) {
            throw IllegalArgumentException("Invalid Base64 padding")
        }

        val effectiveLen = cleanSrc.length - padding
        if (effectiveLen % 4 == 1) {
            throw IllegalArgumentException("Invalid Base64 length")
        }
        if (effectiveLen == 0) return ByteArray(0)

        val byteLen = (effectiveLen * 3) / 4
        val result = ByteArray(byteLen)

        var byteIdx = 0
        var i = 0
        while (i + 3 < effectiveLen) {
            val c0 = decodeChar(cleanSrc[i])
            val c1 = decodeChar(cleanSrc[i + 1])
            val c2 = decodeChar(cleanSrc[i + 2])
            val c3 = decodeChar(cleanSrc[i + 3])

            val triplet = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            result[byteIdx++] = (triplet ushr 16).toByte()
            result[byteIdx++] = (triplet ushr 8).toByte()
            result[byteIdx++] = triplet.toByte()
            i += 4
        }

        val rem = effectiveLen - i
        if (rem == 2) {
            val c0 = decodeChar(cleanSrc[i])
            val c1 = decodeChar(cleanSrc[i + 1])
            result[byteIdx++] = ((c0 shl 2) or (c1 ushr 4)).toByte()
        } else if (rem == 3) {
            val c0 = decodeChar(cleanSrc[i])
            val c1 = decodeChar(cleanSrc[i + 1])
            val c2 = decodeChar(cleanSrc[i + 2])
            result[byteIdx++] = ((c0 shl 2) or (c1 ushr 4)).toByte()
            result[byteIdx++] = (((c1 and 0x0F) shl 4) or (c2 ushr 2)).toByte()
        }
        return result
    }

    private fun decodeChar(c: Char): Int {
        val code = c.code
        if (code >= 256 || c == '=') {
            throw IllegalArgumentException("Invalid Base64 character")
        }
        val value = DECODE_TABLE[code]
        if (value == -1) {
            throw IllegalArgumentException("Invalid Base64 character")
        }
        return value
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
        val end = (offset + length).coerceAtMost(bytes.size)
        var i = offset.coerceAtLeast(0)
        while (i < end) {
            val b0 = bytes[i++].toInt() and 0xFF
            val hasB1 = i < end
            val b1 = if (hasB1) bytes[i++].toInt() and 0xFF else 0
            val hasB2 = i < end
            val b2 = if (hasB2) bytes[i++].toInt() and 0xFF else 0

            out.append(BASE64_CHARS[b0 ushr 2])
            out.append(BASE64_CHARS[((b0 and 0x03) shl 4) or (b1 ushr 4)])
            if (hasB1) {
                out.append(BASE64_CHARS[((b1 and 0x0F) shl 2) or (b2 ushr 6)])
                out.append(if (hasB2) BASE64_CHARS[b2 and 0x3F] else '=')
            } else {
                out.append("==")
            }
        }
    }
}
