package com.johnan.terminal.core

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.math.min
import kotlin.time.Clock

/**
 * ANSI / VT100 / xterm escape sequence parser that executes control codes and SGR attributes on [ScreenBuffer].
 */
class AnsiParser(
    private val terminalEmulator: TerminalEmulator,
    private val screenBuffer: ScreenBuffer,
    private val logCallback: ((String) -> Unit)? = null,
) {
    private enum class State {
        NORMAL,
        ESC,
        CSI,
        OSC,
        APC,
        DCS,
        PM,
        SOS,
        CHARSET,
    }

    private var state = State.NORMAL
    private var escapeInStringState: State? = null
    private val paramBuffer = StringBuilder()
    private var leftoverBytes = ByteArray(0)

    private val paramValues = IntArray(64)
    private val subParamCounts = IntArray(64)
    private val subParamValues = IntArray(64 * 8)
    private var paramCount = 0
    private var prevParamCount = 0
    private var paramsParsed = false

    private var csiFirstChar: Char = '\u0000'
    private var csiLastChar: Char = '\u0000'
    private var csiRawLen: Int = 0
    private var csiParamIdx: Int = 0
    private var csiCurVal: Int = 0
    private var csiHasDigit: Boolean = false
    private var csiInSubParam: Boolean = false
    private var csiSubIdx: Int = 0
    private var csiStoppedParams: Boolean = false
    private var csiHasAnyParamChar: Boolean = false
    private var csiFinalized: Boolean = false

    private var g0Charset = 'B'
    private var g1Charset = 'B'
    private var activeCharset = 0
    private var charsetTarget = 0

    private val currentCharset: Char get() = if (activeCharset == 0) g0Charset else g1Charset
    private var lastPrintableCodepoint: Int? = null
    private var pendingHighSurrogate: Char? = null

    private var kittyChunkHeader: Map<String, String>? = null
    private val kittyChunkPayload = StringBuilder()
    private var kittyChunkOverflowed: Boolean = false

    /**
     * Creates a copy of this parser bound to [terminalEmulator] and [screenBuffer], including any partially
     * parsed escape sequence, buffered parameters and incomplete UTF-8 bytes.
     *
     * Every mutable field is copied; the immutable constructor references are replaced by the arguments.
     */
    internal fun copy(
        terminalEmulator: TerminalEmulator,
        screenBuffer: ScreenBuffer,
        logCallback: ((String) -> Unit)? = null,
    ): AnsiParser {
        val clone = AnsiParser(terminalEmulator, screenBuffer, logCallback)
        clone.state = state
        clone.paramBuffer.append(paramBuffer)
        clone.leftoverBytes = leftoverBytes.copyOf()
        paramValues.copyInto(clone.paramValues)
        subParamCounts.copyInto(clone.subParamCounts)
        subParamValues.copyInto(clone.subParamValues)
        clone.paramCount = paramCount
        clone.prevParamCount = prevParamCount
        clone.paramsParsed = paramsParsed
        clone.csiFirstChar = csiFirstChar
        clone.csiLastChar = csiLastChar
        clone.csiRawLen = csiRawLen
        clone.csiParamIdx = csiParamIdx
        clone.csiCurVal = csiCurVal
        clone.csiHasDigit = csiHasDigit
        clone.csiInSubParam = csiInSubParam
        clone.csiSubIdx = csiSubIdx
        clone.csiStoppedParams = csiStoppedParams
        clone.csiHasAnyParamChar = csiHasAnyParamChar
        clone.csiFinalized = csiFinalized
        clone.g0Charset = g0Charset
        clone.g1Charset = g1Charset
        clone.activeCharset = activeCharset
        clone.charsetTarget = charsetTarget
        clone.lastPrintableCodepoint = lastPrintableCodepoint
        clone.pendingHighSurrogate = pendingHighSurrogate
        clone.escapeInStringState = escapeInStringState
        clone.kittyChunkHeader = kittyChunkHeader?.toMap()
        clone.kittyChunkPayload.append(kittyChunkPayload)
        clone.kittyChunkOverflowed = kittyChunkOverflowed
        return clone
    }

    companion object {
        const val MAX_OSC52_PAYLOAD_SIZE = 65536
        const val MAX_CONTROL_STRING_SIZE = 16 * 1024 * 1024

        private val DEC_SPECIAL_CHARSET = IntArray(128) { it }.apply {
            this['j'.code] = '┘'.code
            this['k'.code] = '┐'.code
            this['l'.code] = '┌'.code
            this['m'.code] = '└'.code
            this['n'.code] = '┼'.code
            this['q'.code] = '─'.code
            this['t'.code] = '├'.code
            this['u'.code] = '┤'.code
            this['v'.code] = '┴'.code
            this['w'.code] = '┬'.code
            this['x'.code] = '│'.code
            this['a'.code] = '▒'.code
        }
    }

    private inline fun log(
        operation: String,
        crossinline params: () -> String,
    ) {
        if (logCallback != null) {
            val now = Clock.System.now()
            val dt = now.toLocalDateTime(TimeZone.currentSystemDefault())
            val h = dt.hour.toString().padStart(2, '0')
            val m = dt.minute.toString().padStart(2, '0')
            val s = dt.second.toString().padStart(2, '0')
            val ms = (dt.nanosecond / 1_000_000).toString().padStart(3, '0')
            val timestamp = "$h:$m:$s.$ms"
            val message = "[$timestamp][terminal] $operation ${params()}"
            logCallback.invoke(message)
        }
    }

    private fun log(
        operation: String,
        params: String = "",
    ) {
        if (logCallback != null) {
            log(operation) { params }
        }
    }

    /**
     * Decodes and parses incoming UTF-8 byte stream, buffering incomplete multi-byte sequences across chunks.
     */
    fun processBytes(bytes: ByteArray, length: Int = bytes.size) {
        val len = length.coerceIn(0, bytes.size)
        if (len == 0 && leftoverBytes.isEmpty()) return

        val combinedBytes = if (leftoverBytes.isNotEmpty()) {
            val combined = ByteArray(leftoverBytes.size + len)
            leftoverBytes.copyInto(combined, 0)
            bytes.copyInto(combined, leftoverBytes.size, 0, len)
            leftoverBytes = ByteArray(0)
            combined
        } else {
            bytes
        }

        val totalLen = if (combinedBytes === bytes) len else combinedBytes.size
        var validLen = totalLen
        for (i in 1..min(3, totalLen)) {
            val byte = combinedBytes[totalLen - i].toInt()
            if ((byte and 0xC0) == 0xC0) {
                val expectedLen = when {
                    (byte and 0xE0) == 0xC0 -> 2
                    (byte and 0xF0) == 0xE0 -> 3
                    (byte and 0xF8) == 0xF0 -> 4
                    else -> 1
                }
                if (expectedLen > i) {
                    val splitPoint = totalLen - i
                    leftoverBytes = combinedBytes.copyOfRange(splitPoint, totalLen)
                    validLen = splitPoint
                }
                break
            }
        }

        if (validLen == 0) return

        var pos = 0
        while (pos < validLen) {
            val b0 = combinedBytes[pos].toInt() and 0xFF
            when (state) {
                State.NORMAL -> {
                    if (b0 in 0x20..0x7E) {
                        var runEnd = pos + 1
                        while (runEnd < validLen) {
                            val next = combinedBytes[runEnd].toInt() and 0xFF
                            if (next in 0x20..0x7E) {
                                runEnd++
                            } else {
                                break
                            }
                        }
                        pendingHighSurrogate = null
                        if (currentCharset == '0') {
                            for (k in pos until runEnd) {
                                val mapped = DEC_SPECIAL_CHARSET[combinedBytes[k].toInt() and 0x7F]
                                screenBuffer.writeCodepoint(mapped)
                                lastPrintableCodepoint = mapped
                            }
                        } else {
                            screenBuffer.writeAsciiBytes(combinedBytes, pos, runEnd)
                            lastPrintableCodepoint = combinedBytes[runEnd - 1].toInt() and 0xFF
                        }
                        pos = runEnd
                    } else if (b0 < 0x80) {
                        pendingHighSurrogate = null
                        when (b0) {
                            0x1B -> {
                                if (logCallback == null &&
                                    pos + 1 < validLen &&
                                    combinedBytes[pos + 1] == '['.code.toByte()
                                ) {
                                    var p = pos + 2
                                    val limit = min(validLen, p + 256)
                                    val pVals = paramValues
                                    var pIdx = 0
                                    var cur = 0
                                    var hasDig = false
                                    var handled = false
                                    while (p < limit) {
                                        val c = combinedBytes[p].toInt() and 0xFF
                                        if (c in 0x30..0x39) {
                                            cur = cur * 10 + (c - 0x30)
                                            hasDig = true
                                            p++
                                        } else if (c == 0x3B) { // ';'
                                            if (pIdx >= pVals.size) break
                                            pVals[pIdx++] = if (hasDig) cur else 0
                                            cur = 0
                                            hasDig = false
                                            p++
                                        } else if (c == 0x6D) { // 'm'
                                            if (hasDig || pIdx > 0) {
                                                if (pIdx < pVals.size) {
                                                    pVals[pIdx++] = if (hasDig) cur else 0
                                                }
                                                screenBuffer.applySgrNoSubParams(pVals, pIdx)
                                            } else {
                                                screenBuffer.resetTextAttributes()
                                            }
                                            pos = p + 1
                                            handled = true
                                            break
                                        } else if (c == 0x48 || c == 0x66) { // 'H' or 'f'
                                            if (hasDig || pIdx > 0) {
                                                if (pIdx < pVals.size) {
                                                    pVals[pIdx++] = if (hasDig) cur else 0
                                                }
                                            }
                                            val row = (if (pIdx > 0) pVals[0] else 1) - 1
                                            val col = (if (pIdx > 1) pVals[1] else 1) - 1
                                            screenBuffer.setCursorPosition(
                                                row,
                                                col,
                                                terminalEmulator.originModeEnabled,
                                            )
                                            pos = p + 1
                                            handled = true
                                            break
                                        } else if (c == 0x4B) { // 'K'
                                            val mode = if (pIdx > 0) {
                                                pVals[0]
                                            } else if (hasDig) {
                                                cur
                                            } else {
                                                0
                                            }
                                            when (mode) {
                                                0 -> screenBuffer.clearToEndOfLine()
                                                1 -> screenBuffer.clearToStartOfLine()
                                                2 -> screenBuffer.clearLine()
                                            }
                                            pos = p + 1
                                            handled = true
                                            break
                                        } else {
                                            break
                                        }
                                    }
                                    if (handled) {
                                        continue
                                    }
                                    state = State.CSI
                                    resetCsiState()
                                    pos += 2
                                    continue
                                }
                                state = State.ESC
                                paramBuffer.setLength(0)
                                paramsParsed = false
                            }
                            0x0D -> screenBuffer.carriageReturn()
                            0x0A -> screenBuffer.lineFeed()
                            0x08 -> screenBuffer.moveCursor(0, -1)
                            0x09 -> screenBuffer.nextTabStop(1)
                            0x0E -> activeCharset = 1
                            0x0F -> activeCharset = 0
                            0x07 -> terminalEmulator.triggerBell()
                        }
                        pos++
                    } else {
                        pos = processUtf8ByteSequence(combinedBytes, pos, validLen, b0)
                    }
                }
                State.CSI -> {
                    if (b0 < 0x80) {
                        processCsi(b0.toChar())
                        pos++
                    } else {
                        pos = processUtf8ByteSequence(combinedBytes, pos, validLen, b0)
                    }
                }
                State.OSC -> {
                    if (b0 in 0x20..0x7E) {
                        var runEnd = pos + 1
                        while (runEnd < validLen) {
                            val next = combinedBytes[runEnd].toInt() and 0xFF
                            if (next in 0x20..0x7E) {
                                runEnd++
                            } else {
                                break
                            }
                        }
                        val remaining = MAX_CONTROL_STRING_SIZE - paramBuffer.length
                        if (remaining > 0) {
                            val appendEnd = minOf(runEnd, pos + remaining)
                            for (k in pos until appendEnd) {
                                paramBuffer.append((combinedBytes[k].toInt() and 0x7F).toChar())
                            }
                        }
                        pos = runEnd
                    } else if (b0 < 0x80) {
                        processOsc(b0.toChar())
                        pos++
                    } else {
                        pos = processUtf8ByteSequence(combinedBytes, pos, validLen, b0)
                    }
                }
                State.APC, State.DCS, State.PM, State.SOS -> {
                    if (b0 in 0x20..0x7E) {
                        var runEnd = pos + 1
                        while (runEnd < validLen) {
                            val next = combinedBytes[runEnd].toInt() and 0xFF
                            if (next in 0x20..0x7E) {
                                runEnd++
                            } else {
                                break
                            }
                        }
                        val remaining = MAX_CONTROL_STRING_SIZE - paramBuffer.length
                        if (remaining > 0) {
                            val appendEnd = minOf(runEnd, pos + remaining)
                            for (k in pos until appendEnd) {
                                paramBuffer.append((combinedBytes[k].toInt() and 0x7F).toChar())
                            }
                        }
                        pos = runEnd
                    } else if (b0 < 0x80) {
                        processControlString(b0.toChar())
                        pos++
                    } else {
                        pos = processUtf8ByteSequence(combinedBytes, pos, validLen, b0)
                    }
                }
                State.ESC, State.CHARSET -> {
                    if (b0 < 0x80) {
                        processChar(b0.toChar())
                        pos++
                    } else {
                        pos = processUtf8ByteSequence(combinedBytes, pos, validLen, b0)
                    }
                }
            }
        }
    }

    private fun processUtf8ByteSequence(
        bytes: ByteArray,
        pos: Int,
        validLen: Int,
        b0: Int,
    ): Int {
        val cp: Int
        val seqLen: Int
        when {
            b0 in 0xC2..0xDF && pos + 1 < validLen -> {
                val b1 = bytes[pos + 1].toInt() and 0xFF
                if ((b1 and 0xC0) != 0x80) {
                    return fallbackDecodeUtf8(bytes, pos, validLen)
                }
                cp = ((b0 and 0x1F) shl 6) or (b1 and 0x3F)
                seqLen = 2
            }
            b0 in 0xE0..0xEF && pos + 2 < validLen -> {
                val b1 = bytes[pos + 1].toInt() and 0xFF
                val b2 = bytes[pos + 2].toInt() and 0xFF
                if ((b1 and 0xC0) != 0x80 ||
                    (b2 and 0xC0) != 0x80 ||
                    (b0 == 0xE0 && b1 < 0xA0) ||
                    (b0 == 0xED && b1 >= 0xA0)
                ) {
                    return fallbackDecodeUtf8(bytes, pos, validLen)
                }
                cp = ((b0 and 0x0F) shl 12) or ((b1 and 0x3F) shl 6) or (b2 and 0x3F)
                seqLen = 3
            }
            b0 in 0xF0..0xF4 && pos + 3 < validLen -> {
                val b1 = bytes[pos + 1].toInt() and 0xFF
                val b2 = bytes[pos + 2].toInt() and 0xFF
                val b3 = bytes[pos + 3].toInt() and 0xFF
                if ((b1 and 0xC0) != 0x80 ||
                    (b2 and 0xC0) != 0x80 ||
                    (b3 and 0xC0) != 0x80 ||
                    (b0 == 0xF0 && b1 < 0x90) ||
                    (b0 == 0xF4 && b1 >= 0x90)
                ) {
                    return fallbackDecodeUtf8(bytes, pos, validLen)
                }
                cp = ((b0 and 0x07) shl 18) or ((b1 and 0x3F) shl 12) or ((b2 and 0x3F) shl 6) or (b3 and 0x3F)
                seqLen = 4
            }
            else -> return fallbackDecodeUtf8(bytes, pos, validLen)
        }

        if (state == State.NORMAL) {
            pendingHighSurrogate = null
            if (cp >= 0xA0) {
                lastPrintableCodepoint = cp
                screenBuffer.writeCodepoint(cp)
            }
        } else if (cp <= 0xFFFF) {
            processChar(cp.toChar())
        } else {
            val high = (((cp - 0x10000) shr 10) + 0xD800).toChar()
            val low = (((cp - 0x10000) and 0x3FF) + 0xDC00).toChar()
            processChar(high)
            processChar(low)
        }
        return pos + seqLen
    }

    private fun fallbackDecodeUtf8(
        bytes: ByteArray,
        pos: Int,
        validLen: Int,
    ): Int {
        var end = pos + 1
        while (end < validLen && (bytes[end].toInt() and 0x80) != 0) {
            end++
        }
        val decoded = bytes.decodeToString(startIndex = pos, endIndex = end)
        for (i in 0 until decoded.length) {
            processChar(decoded[i])
        }
        return end
    }

    private fun resetCsiState() {
        for (k in 0 until prevParamCount) {
            subParamCounts[k] = 0
        }
        prevParamCount = 0
        paramCount = 0
        paramsParsed = false
        csiFirstChar = '\u0000'
        csiLastChar = '\u0000'
        csiRawLen = 0
        csiParamIdx = 0
        csiCurVal = 0
        csiHasDigit = false
        csiInSubParam = false
        csiSubIdx = 0
        csiStoppedParams = false
        csiHasAnyParamChar = false
        csiFinalized = false
        if (logCallback != null) {
            paramBuffer.setLength(0)
        }
    }

    private fun feedCsiParamChar(char: Char) {
        if (csiRawLen >= 256) return
        if (csiRawLen == 0) {
            csiFirstChar = char
        }
        csiLastChar = char
        csiRawLen++
        if (logCallback != null) {
            paramBuffer.append(char)
        }
        if (csiRawLen == 1 && (char == '?' || char == '>' || char == '<' || char == '=')) {
            return
        }
        if (csiStoppedParams) return
        if (char == ' ' || char == '$' || char == '!') {
            csiStoppedParams = true
            return
        }
        csiHasAnyParamChar = true
        when (char) {
            in '0'..'9' -> {
                csiCurVal = csiCurVal * 10 + (char - '0')
                csiHasDigit = true
            }
            ':' -> {
                if (csiParamIdx < paramValues.size) {
                    if (!csiInSubParam) {
                        paramValues[csiParamIdx] = if (csiHasDigit) csiCurVal else 0
                        csiInSubParam = true
                    } else if (csiSubIdx < 8) {
                        subParamValues[csiParamIdx * 8 + csiSubIdx] = if (csiHasDigit) csiCurVal else -1
                        csiSubIdx++
                    }
                }
                csiCurVal = 0
                csiHasDigit = false
            }
            ';' -> {
                if (csiParamIdx < paramValues.size) {
                    if (!csiInSubParam) {
                        paramValues[csiParamIdx] = if (csiHasDigit) csiCurVal else 0
                    } else if (csiSubIdx < 8) {
                        subParamValues[csiParamIdx * 8 + csiSubIdx] = if (csiHasDigit) csiCurVal else -1
                        csiSubIdx++
                    }
                    subParamCounts[csiParamIdx] = csiSubIdx
                    csiParamIdx++
                }
                csiCurVal = 0
                csiHasDigit = false
                csiInSubParam = false
                csiSubIdx = 0
            }
        }
    }

    private fun processChar(char: Char) {
        when (state) {
            State.NORMAL -> processNormal(char)
            State.ESC -> processEscape(char)
            State.CSI -> processCsi(char)
            State.OSC -> processOsc(char)
            State.APC, State.DCS, State.PM, State.SOS -> processControlString(char)
            State.CHARSET -> processCharset(char)
        }
    }

    private fun mapCharset(char: Char, charset: Char): Char {
        if (charset != '0' || char.code >= 128) return char
        return DEC_SPECIAL_CHARSET[char.code].toChar()
    }

    private fun processNormal(char: Char) {
        when (char) {
            '\u001B' -> {
                pendingHighSurrogate = null
                state = State.ESC
                paramBuffer.clear()
                paramsParsed = false
            }
            '\r' -> {
                pendingHighSurrogate = null
                screenBuffer.carriageReturn()
            }
            '\n' -> {
                pendingHighSurrogate = null
                screenBuffer.lineFeed()
            }
            '\b' -> {
                pendingHighSurrogate = null
                screenBuffer.moveCursor(0, -1)
            }
            '\t' -> {
                pendingHighSurrogate = null
                screenBuffer.nextTabStop(1)
            }
            '\u000E' -> {
                pendingHighSurrogate = null
                activeCharset = 1
            }
            '\u000F' -> {
                pendingHighSurrogate = null
                activeCharset = 0
            }
            '\u0007' -> {
                pendingHighSurrogate = null
                terminalEmulator.triggerBell()
            }
            in '\u0020'..'\u007E', in '\u00A0'..'\uFFFF' -> {
                if (char.isHighSurrogate()) {
                    pendingHighSurrogate = char
                } else if (char.isLowSurrogate()) {
                    val high = pendingHighSurrogate
                    pendingHighSurrogate = null
                    if (high != null) {
                        val codepoint = ((high.code - 0xD800) shl 10) + (char.code - 0xDC00) + 0x10000
                        lastPrintableCodepoint = codepoint
                        screenBuffer.writeCodepoint(codepoint)
                    } else {
                        lastPrintableCodepoint = char.code
                        screenBuffer.writeCodepoint(char.code)
                    }
                } else {
                    pendingHighSurrogate = null
                    val mapped = mapCharset(char, currentCharset)
                    lastPrintableCodepoint = mapped.code
                    screenBuffer.writeCodepoint(mapped.code)
                }
            }
        }
    }

    private fun processEscape(char: Char) {
        if (escapeInStringState != null) {
            val prev = escapeInStringState
            escapeInStringState = null
            if (char == '\\') {
                if (prev == State.OSC) {
                    finishOsc()
                } else if (prev == State.APC) {
                    finishApc()
                } else if (prev == State.DCS) {
                    finishDcs()
                } else if (prev != null) {
                    log(prev.name) { "len=${paramBuffer.length}" }
                }
                state = State.NORMAL
                paramBuffer.clear()
                paramsParsed = false
                return
            }
            if (prev == State.OSC) {
                finishOsc()
            }
            paramBuffer.clear()
            paramsParsed = false
        }

        when (char) {
            '[' -> {
                state = State.CSI
                resetCsiState()
            }
            ']' -> {
                state = State.OSC
                paramBuffer.clear()
                paramsParsed = false
            }
            '_' -> {
                state = State.APC
                paramBuffer.clear()
                paramsParsed = false
            }
            'P' -> {
                state = State.DCS
                paramBuffer.clear()
                paramsParsed = false
            }
            '^' -> {
                state = State.PM
                paramBuffer.clear()
                paramsParsed = false
            }
            'X' -> {
                state = State.SOS
                paramBuffer.clear()
                paramsParsed = false
            }
            '(' -> {
                state = State.CHARSET
                paramBuffer.clear()
                paramsParsed = false
                charsetTarget = 0
            }
            ')' -> {
                state = State.CHARSET
                paramBuffer.clear()
                paramsParsed = false
                charsetTarget = 1
            }
            'M' -> {
                log("RI", "Reverse Index")
                screenBuffer.cursorUp()
                state = State.NORMAL
            }
            '\\' -> {
                log("ST", "String Terminator")
                state = State.NORMAL
            }
            'D' -> {
                log("IND", "Index")
                screenBuffer.lineFeed()
                state = State.NORMAL
            }
            'E' -> {
                log("NEL", "Next Line")
                screenBuffer.carriageReturn()
                screenBuffer.lineFeed()
                state = State.NORMAL
            }
            '7' -> {
                log("DECSC", "Save Cursor")
                screenBuffer.saveCursor()
                state = State.NORMAL
            }
            '8' -> {
                log("DECRC", "Restore Cursor")
                screenBuffer.restoreCursor()
                state = State.NORMAL
            }
            'H' -> {
                log("HTS", "Horizontal Tab Set")
                screenBuffer.setTabStop()
                state = State.NORMAL
            }
            'c' -> {
                log("RIS", "Reset Initial State")
                screenBuffer.clearScreen()
                screenBuffer.setCursorPosition(0, 0)
                screenBuffer.resetSavedCursor()
                screenBuffer.resetTextAttributes()
                screenBuffer.setHyperlinkUrl(null)
                screenBuffer.clearPromptMarks()
                screenBuffer.resetTabStops()
                terminalEmulator.resetSemanticShellState()
                terminalEmulator.synchronizedOutputEnabled = false
                terminalEmulator.focusReportingEnabled = false
                terminalEmulator.cursorShape = CursorShape.BLOCK
                terminalEmulator.cursorShapeOverridden = false
                terminalEmulator.cursorBlinking = terminalEmulator.config.cursorBlinkingDefault
                terminalEmulator.cursorBlinkingOverride = null
                screenBuffer.setGraphemeClusteringEnabled(terminalEmulator.config.graphemeClusteringDefault)
                screenBuffer.resetKittyKeyboardFlags()
                terminalEmulator.resetAllDynamicColors()
                terminalEmulator.updateProgress(null)
                terminalEmulator.themeReportingEnabled = false
                terminalEmulator.sgrPixelsMouseModeEnabled = false
                terminalEmulator.visibilityReportingEnabled = false
                terminalEmulator.inBandResizeEnabled = false
                state = State.NORMAL
            }
            '=' -> {
                log("DECKPAM", "Enabled")
                terminalEmulator.applicationKeypadModeEnabled = true
                state = State.NORMAL
            }
            '>' -> {
                log("DECKPNM", "Disabled (Normal)")
                terminalEmulator.applicationKeypadModeEnabled = false
                state = State.NORMAL
            }
            else -> {
                log("UNKNOWN_ESC") { "char=$char" }
                state = State.NORMAL
            }
        }
    }

    private fun processCsi(char: Char) {
        when (char) {
            in '0'..'9', ';', ':', '?', '>', '<', '=', ' ', '$', '!' -> {
                feedCsiParamChar(char)
            }
            'd' -> {
                val row = parseParam(0, 1) - 1
                log("VPA") { "row=${row + 1}" }
                screenBuffer.setCursorPosition(row, screenBuffer.cursorCol, terminalEmulator.originModeEnabled)
                state = State.NORMAL
            }
            'G' -> {
                val col = parseParam(0, 1) - 1
                log("CHA") { "col=${col + 1}" }
                screenBuffer.setCursorPosition(screenBuffer.cursorRow, col, terminalEmulator.originModeEnabled)
                state = State.NORMAL
            }
            't' -> {
                val mode = parseParam(0, 0)
                log("WindowManipulation") { "mode=$mode" }
                when (mode) {
                    14 -> terminalEmulator.sendResponse(
                        "\u001B[4;${screenBuffer.rows * terminalEmulator.cellHeightPx};" +
                            "${screenBuffer.cols * terminalEmulator.cellWidthPx}t",
                    )
                    16 -> terminalEmulator.sendResponse(
                        "\u001B[6;${terminalEmulator.cellHeightPx};${terminalEmulator.cellWidthPx}t",
                    )
                    18 -> terminalEmulator.sendResponse("\u001B[8;${screenBuffer.rows};${screenBuffer.cols}t")
                    22 -> terminalEmulator.pushWindowTitle()
                    23 -> terminalEmulator.popWindowTitle()
                }
                state = State.NORMAL
            }
            'A' -> {
                val count = parseParam(0, 1)
                log("CUU") { "count=$count" }
                screenBuffer.cursorUp(count)
                state = State.NORMAL
            }
            'B' -> {
                val count = parseParam(0, 1)
                log("CUD") { "count=$count" }
                screenBuffer.cursorDown(count)
                state = State.NORMAL
            }
            'C' -> {
                val count = parseParam(0, 1)
                log("CUF") { "count=$count" }
                screenBuffer.cursorForward(count)
                state = State.NORMAL
            }
            'D' -> {
                val count = parseParam(0, 1)
                log("CUB") { "count=$count" }
                screenBuffer.cursorBackward(count)
                state = State.NORMAL
            }
            'E' -> {
                val count = parseParam(0, 1)
                log("CNL") { "count=$count" }
                screenBuffer.cursorDown(count)
                screenBuffer.carriageReturn()
                state = State.NORMAL
            }
            'F' -> {
                val count = parseParam(0, 1)
                log("CPL") { "count=$count" }
                screenBuffer.cursorUp(count)
                screenBuffer.carriageReturn()
                state = State.NORMAL
            }
            '`' -> {
                val col = parseParam(0, 1) - 1
                log("HPA") { "col=${col + 1}" }
                screenBuffer.setCursorPosition(screenBuffer.cursorRow, col, terminalEmulator.originModeEnabled)
                state = State.NORMAL
            }
            'a' -> {
                val count = parseParam(0, 1)
                log("HPR") { "count=$count" }
                screenBuffer.cursorForward(count)
                state = State.NORMAL
            }
            'e' -> {
                val count = parseParam(0, 1)
                log("VPR") { "count=$count" }
                screenBuffer.cursorDown(count)
                state = State.NORMAL
            }
            'k' -> {
                val count = parseParam(0, 1)
                log("VPB") { "count=$count" }
                screenBuffer.cursorUp(count)
                state = State.NORMAL
            }
            'I' -> {
                val count = parseParam(0, 1)
                log("CHT") { "count=$count" }
                screenBuffer.nextTabStop(count)
                state = State.NORMAL
            }
            'Z' -> {
                val count = parseParam(0, 1)
                log("CBT") { "count=$count" }
                screenBuffer.previousTabStop(count)
                state = State.NORMAL
            }
            'g' -> {
                val mode = parseParam(0, 0)
                log("TBC") { "mode=$mode" }
                screenBuffer.clearTabStop(mode)
                state = State.NORMAL
            }
            'S' -> {
                val lines = parseParam(0, 1)
                log("SU") { "lines=$lines" }
                screenBuffer.scrollUp(lines)
                state = State.NORMAL
            }
            'T' -> {
                val lines = parseParam(0, 1)
                log("SD") { "lines=$lines" }
                screenBuffer.scrollDown(lines)
                state = State.NORMAL
            }
            'b' -> {
                val count = parseParam(0, 1)
                val cpToRepeat = lastPrintableCodepoint ?: ' '.code
                log("REP") { "codepoint=$cpToRepeat, count=$count" }
                repeat(count) { screenBuffer.writeCodepoint(cpToRepeat) }
                state = State.NORMAL
            }
            'H', 'f' -> {
                parseParamsToBuffer()
                val row = (if (paramCount > 0) paramValues[0] else 1) - 1
                val col = (if (paramCount > 1) paramValues[1] else 1) - 1
                log("CUP") { "row=${row + 1}, col=${col + 1}, originMode=${terminalEmulator.originModeEnabled}" }
                screenBuffer.setCursorPosition(row, col, terminalEmulator.originModeEnabled)
                state = State.NORMAL
            }
            'c' -> {
                val param = parseParam(0, 0)
                val prefix = if (csiRawLen > 0) csiFirstChar else ' '
                log("DA") { "prefix=$prefix, param=$param" }
                if (prefix == '>') {
                    if (param == 0) {
                        terminalEmulator.sendResponse("\u001B[>0;10;0c")
                    }
                } else if (prefix != '<' && prefix != '=' && param == 0) {
                    terminalEmulator.sendResponse("\u001B[?1;0c")
                }
                state = State.NORMAL
            }
            'n' -> {
                val param = parseParam(0, 0)
                val isPrivate = csiRawLen > 0 && csiFirstChar == '?'
                log("DSR") { "isPrivate=$isPrivate, param=$param" }
                if (isPrivate) {
                    when (param) {
                        996 -> {
                            val mode = if (terminalEmulator.isDarkTheme) 1 else 2
                            terminalEmulator.sendResponse("\u001B[?997;${mode}n")
                        }
                        998 -> terminalEmulator.sendVisibilityReport()
                    }
                } else {
                    when (param) {
                        5 -> terminalEmulator.sendResponse("\u001B[0n")
                        6 -> {
                            val row = screenBuffer.cursorRow + 1
                            val col = screenBuffer.cursorCol + 1
                            terminalEmulator.sendResponse("\u001B[$row;${col}R")
                        }
                    }
                }
                state = State.NORMAL
            }
            'J' -> {
                val mode = parseParam(0, 0)
                log("ED") { "mode=$mode, cursor=${screenBuffer.cursorRow + 1}:${screenBuffer.cursorCol + 1}" }
                when (mode) {
                    0 -> screenBuffer.clearToEndOfScreen()
                    1 -> screenBuffer.clearToStartOfScreen()
                    2 -> screenBuffer.clearScreen()
                    3 -> screenBuffer.clearScrollback()
                }
                state = State.NORMAL
            }
            'K' -> {
                val mode = parseParam(0, 0)
                log("EL") { "mode=$mode, cursor=${screenBuffer.cursorRow + 1}:${screenBuffer.cursorCol + 1}" }
                when (mode) {
                    0 -> screenBuffer.clearToEndOfLine()
                    1 -> screenBuffer.clearToStartOfLine()
                    2 -> screenBuffer.clearLine()
                }
                state = State.NORMAL
            }
            'm' -> {
                parseParamsToBuffer()
                processSgr(paramCount)
                state = State.NORMAL
            }
            'h' -> {
                parseParamsToBuffer()
                setMode(paramCount)
                state = State.NORMAL
            }
            'l' -> {
                parseParamsToBuffer()
                resetMode(paramCount)
                state = State.NORMAL
            }
            's' -> {
                log("SCOSC", "Save Cursor")
                screenBuffer.saveCursor()
                state = State.NORMAL
            }
            'u' -> {
                when {
                    csiRawLen == 0 -> {
                        log("SCORC", "Restore Cursor")
                        screenBuffer.restoreCursor()
                    }
                    csiFirstChar == '?' -> {
                        log("KITTY_KBD_QUERY") { "flags=${screenBuffer.kittyKeyboardFlags}" }
                        terminalEmulator.sendResponse("\u001B[?${screenBuffer.kittyKeyboardFlags}u")
                    }
                    csiFirstChar == '>' -> {
                        val flags = parseParam(0, 0)
                        log("KITTY_KBD_PUSH") { "flags=$flags" }
                        screenBuffer.pushKittyKeyboardFlags(flags)
                    }
                    csiFirstChar == '<' -> {
                        val count = parseParam(0, 1)
                        log("KITTY_KBD_POP") { "count=$count" }
                        screenBuffer.popKittyKeyboardFlags(count)
                    }
                    csiFirstChar == '=' -> {
                        parseParamsToBuffer()
                        val flags = if (paramCount > 0) paramValues[0] else 0
                        val mode = if (paramCount > 1 && paramValues[1] != 0) paramValues[1] else 1
                        log("KITTY_KBD_SET") { "flags=$flags, mode=$mode" }
                        screenBuffer.setKittyKeyboardFlags(flags, mode)
                    }
                }
                state = State.NORMAL
            }
            'r' -> {
                parseParamsToBuffer()
                val top = (if (paramCount > 0 && paramValues[0] != 0) paramValues[0] else 1) - 1
                val bottom = (if (paramCount > 1 && paramValues[1] != 0) paramValues[1] else screenBuffer.rows) - 1

                log("DECSTBM") { "top=${top + 1}, bottom=${bottom + 1}, bufferRows=${screenBuffer.rows}" }

                if (top >= 0 && bottom < screenBuffer.rows && top < bottom) {
                    screenBuffer.setScrollingRegion(top, bottom)
                    screenBuffer.setCursorPosition(0, 0, terminalEmulator.originModeEnabled)
                } else {
                    screenBuffer.resetScrollingRegion()
                }
                state = State.NORMAL
            }
            'L' -> {
                val count = parseParam(0, 1)
                log("IL") { "count=$count" }
                screenBuffer.insertLines(count)
                state = State.NORMAL
            }
            'M' -> {
                val count = parseParam(0, 1)
                log("DL") { "count=$count" }
                screenBuffer.deleteLines(count)
                state = State.NORMAL
            }
            'P' -> {
                val count = parseParam(0, 1)
                log("DCH") { "count=$count" }
                screenBuffer.deleteCharacters(count)
                state = State.NORMAL
            }
            '@' -> {
                val count = parseParam(0, 1)
                log("ICH") { "count=$count" }
                screenBuffer.insertCharacters(count)
                state = State.NORMAL
            }
            'X' -> {
                val count = parseParam(0, 1)
                log("ECH") { "count=$count" }
                screenBuffer.eraseCharacters(count)
                state = State.NORMAL
            }
            'q' -> {
                val param = parseParam(0, 0)
                if (csiRawLen > 0 && csiFirstChar == '>') {
                    if (param == 0) {
                        terminalEmulator.sendResponse(
                            "\u001BP>|kmp-terminal(${TerminalEmulator.TERMINAL_VERSION})\u001B\\",
                        )
                    }
                } else if (csiRawLen > 0 && csiLastChar == ' ') {
                    when (param) {
                        0, 1 -> {
                            terminalEmulator.cursorShape = CursorShape.BLOCK
                            terminalEmulator.cursorBlinking = true
                        }
                        2 -> {
                            terminalEmulator.cursorShape = CursorShape.BLOCK
                            terminalEmulator.cursorBlinking = false
                        }
                        3 -> {
                            terminalEmulator.cursorShape = CursorShape.UNDERLINE
                            terminalEmulator.cursorBlinking = true
                        }
                        4 -> {
                            terminalEmulator.cursorShape = CursorShape.UNDERLINE
                            terminalEmulator.cursorBlinking = false
                        }
                        5 -> {
                            terminalEmulator.cursorShape = CursorShape.BEAM
                            terminalEmulator.cursorBlinking = true
                        }
                        6 -> {
                            terminalEmulator.cursorShape = CursorShape.BEAM
                            terminalEmulator.cursorBlinking = false
                        }
                    }
                    if (param in 0..6) {
                        terminalEmulator.cursorShapeOverridden = (param != 0)
                        terminalEmulator.cursorBlinkingOverride = when (param) {
                            0 -> null
                            1, 3, 5 -> true
                            2, 4, 6 -> false
                            else -> terminalEmulator.cursorBlinkingOverride
                        }
                    }
                }
                state = State.NORMAL
            }
            'p' -> {
                if (csiRawLen == 1 && csiFirstChar == '!') {
                    log("DECSTR", "Soft Terminal Reset")
                    screenBuffer.resetTextAttributes()
                    terminalEmulator.originModeEnabled = false
                    screenBuffer.setAutoWrapMode(true)
                    screenBuffer.resetScrollingRegion()
                    screenBuffer.cursorVisible = true
                    screenBuffer.resetSavedCursor()
                    screenBuffer.resetKittyKeyboardFlags()
                    screenBuffer.setHyperlinkUrl(null)
                    terminalEmulator.cursorShape = CursorShape.BLOCK
                    terminalEmulator.cursorShapeOverridden = false
                    terminalEmulator.cursorBlinking = terminalEmulator.config.cursorBlinkingDefault
                    terminalEmulator.cursorBlinkingOverride = null
                    screenBuffer.setGraphemeClusteringEnabled(terminalEmulator.config.graphemeClusteringDefault)
                    terminalEmulator.updateProgress(null)
                    terminalEmulator.themeReportingEnabled = false
                    terminalEmulator.sgrPixelsMouseModeEnabled = false
                    terminalEmulator.visibilityReportingEnabled = false
                    terminalEmulator.inBandResizeEnabled = false
                } else if (csiRawLen > 0 && csiFirstChar == '?' && csiLastChar == '$') {
                    val mode = parseParam(0, 0)
                    log("DECRQM") { "mode=$mode" }
                    val status = when (mode) {
                        1 -> if (terminalEmulator.applicationCursorKeysEnabled) 1 else 2
                        5 -> if (terminalEmulator.invertScreenColors) 1 else 2
                        6 -> if (terminalEmulator.originModeEnabled) 1 else 2
                        7 -> if (screenBuffer.autoWrapMode) 1 else 2
                        12 -> if (terminalEmulator.cursorBlinking) 1 else 2
                        25 -> if (screenBuffer.cursorVisible) 1 else 2
                        47, 1047, 1049 -> if (screenBuffer.isUsingAlternateScreen()) 1 else 2
                        1000 -> if (terminalEmulator.mouseTrackingMode == MouseTrackingMode.Click) 1 else 2
                        1002 -> if (terminalEmulator.mouseTrackingMode == MouseTrackingMode.CellMotion) 1 else 2
                        1003 -> if (terminalEmulator.mouseTrackingMode == MouseTrackingMode.AllMotion) 1 else 2
                        1004 -> if (terminalEmulator.focusReportingEnabled) 1 else 2
                        1006 -> if (terminalEmulator.sgrMouseModeEnabled) 1 else 2
                        1016 -> if (terminalEmulator.sgrPixelsMouseModeEnabled) 1 else 2
                        2004 -> if (terminalEmulator.bracketedPasteModeEnabled) 1 else 2
                        2026 -> if (terminalEmulator.synchronizedOutputEnabled) 1 else 2
                        2027 -> if (screenBuffer.graphemeClusteringEnabled) 1 else 2
                        2031 -> if (terminalEmulator.themeReportingEnabled) 1 else 2
                        2033 -> if (terminalEmulator.visibilityReportingEnabled) 1 else 2
                        2048 -> if (terminalEmulator.inBandResizeEnabled) 1 else 2
                        else -> 0
                    }
                    terminalEmulator.sendResponse("\u001B[?$mode;${status}\$y")
                }
                state = State.NORMAL
            }
            else -> {
                log("UNKNOWN_CSI") { "char=$char, params=$paramBuffer" }
                state = State.NORMAL
            }
        }
    }

    private fun processOsc(char: Char) {
        when (char) {
            '\u0007', '\u009C' -> {
                finishOsc()
                paramBuffer.clear()
                paramsParsed = false
                state = State.NORMAL
            }
            '\u001B' -> {
                escapeInStringState = State.OSC
                state = State.ESC
            }
            else -> {
                if (paramBuffer.length < MAX_CONTROL_STRING_SIZE) {
                    paramBuffer.append(char)
                }
            }
        }
    }

    private fun finishOsc() {
        val oscData = paramBuffer.toString()
        val semicolonIndex = oscData.indexOf(';')

        if (semicolonIndex != -1) {
            val command = oscData.substring(0, semicolonIndex)
            val value = oscData.substring(semicolonIndex + 1)

            when (command) {
                "4" -> {
                    val parts = value.split(';')
                    for (i in 0 until parts.size - 1 step 2) {
                        val idx = parts[i].trim().toIntOrNull() ?: continue
                        if (idx !in 0..255) continue
                        val spec = parts[i + 1].trim()
                        if (spec == "?") {
                            val rgb = terminalEmulator.getEffectivePaletteRgb(idx)
                            terminalEmulator.sendResponse(
                                "\u001B]4;$idx;${TerminalPalette.formatOscRgbResponse(rgb)}\u001B\\",
                            )
                        } else {
                            val parsed = TerminalPalette.parseOscColorSpec(spec)
                            if (parsed != null) {
                                terminalEmulator.setDynamicPaletteColor(idx, parsed)
                            }
                        }
                    }
                }

                "10", "11", "12" -> {
                    val baseCode = command.toInt()
                    val specs = value.split(';')
                    for ((offset, rawSpec) in specs.withIndex()) {
                        val targetCode = baseCode + offset
                        if (targetCode !in 10..12) break
                        val spec = rawSpec.trim()
                        if (spec == "?") {
                            val rgb = when (targetCode) {
                                10 -> terminalEmulator.getEffectiveForegroundRgb()
                                11 -> terminalEmulator.getEffectiveBackgroundRgb()
                                else -> terminalEmulator.getEffectiveCursorRgb()
                            }
                            terminalEmulator.sendResponse(
                                "\u001B]$targetCode;${TerminalPalette.formatOscRgbResponse(rgb)}\u001B\\",
                            )
                        } else {
                            val parsed = TerminalPalette.parseOscColorSpec(spec) ?: continue
                            when (targetCode) {
                                10 -> terminalEmulator.dynamicForegroundRgb = parsed
                                11 -> terminalEmulator.dynamicBackgroundRgb = parsed
                                12 -> terminalEmulator.dynamicCursorRgb = parsed
                            }
                        }
                    }
                }

                "52" -> {
                    val parts = value.split(";")
                    if (parts.size == 2) {
                        val pd = parts[1]
                        if (pd == "?") {
                            log("OSC 52") { "Read request ignored for security" }
                        } else {
                            if (pd.length > MAX_OSC52_PAYLOAD_SIZE) {
                                log("OSC 52") {
                                    "Write payload exceeds limit ($MAX_OSC52_PAYLOAD_SIZE bytes)"
                                }
                            } else {
                                try {
                                    val decodedBytes = Base64Codec.decode(pd)
                                    val decodedString = decodedBytes.decodeToString()
                                    terminalEmulator.handleOsc52Write(decodedString)
                                } catch (e: Exception) {
                                    log("OSC 52") { "Failed to decode base64 payload: ${e.message}" }
                                }
                            }
                        }
                    } else {
                        log("OSC 52") { "Invalid payload format" }
                    }
                }

                "0", "2" -> {
                    terminalEmulator.setWindowTitle(value)
                    log("OSC") { "Set window title: $value" }
                }

                "7" -> {
                    val cwd = decodeOsc7WorkingDirectory(value)
                    if (cwd != null) {
                        terminalEmulator.updateWorkingDirectory(cwd)
                        log("OSC 7") { "CWD: $cwd" }
                    }
                }

                "8" -> {
                    val semi = value.indexOf(';')
                    if (semi != -1) {
                        val uri = value.substring(semi + 1).trim()
                        if (uri.isEmpty()) {
                            screenBuffer.setHyperlinkUrl(null)
                        } else if (uri.length <= 2048) {
                            screenBuffer.setHyperlinkUrl(uri)
                        }
                        log("OSC 8") { "Hyperlink: $uri" }
                    }
                }

                "9" -> {
                    if (value == "4" || value.startsWith("4;")) {
                        val payload = if (value.length > 2) value.substring(2) else ""
                        val parts = payload.split(';')
                        val stateCode = parts.getOrNull(0)?.trim()?.toIntOrNull()
                        val rawProgress =
                            parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.toIntOrNull()?.coerceIn(0, 100)
                        when (stateCode) {
                            null, 0 -> terminalEmulator.updateProgress(null)
                            1 -> terminalEmulator.updateProgress(
                                TerminalProgress(TerminalProgressState.NORMAL, rawProgress ?: 0),
                            )
                            2 -> terminalEmulator.updateProgress(
                                TerminalProgress(
                                    TerminalProgressState.ERROR,
                                    rawProgress ?: terminalEmulator.progress.value?.progress,
                                ),
                            )
                            3 -> terminalEmulator.updateProgress(
                                TerminalProgress(TerminalProgressState.INDETERMINATE, null),
                            )
                            4 -> terminalEmulator.updateProgress(
                                TerminalProgress(
                                    TerminalProgressState.PAUSED,
                                    rawProgress ?: terminalEmulator.progress.value?.progress,
                                ),
                            )
                            else -> Unit
                        }
                        log("OSC 9;4") { "Progress: $payload" }
                    } else if (value.startsWith("9;")) {
                        val rawPath = value.substring(2).trim().removeSurrounding("\"")
                        if (rawPath.isNotEmpty()) {
                            terminalEmulator.updateWorkingDirectory(rawPath)
                            log("OSC 9;9") { "CWD: $rawPath" }
                        }
                    } else {
                        terminalEmulator.triggerNotification("Terminal Notification", value)
                        log("OSC 9") { "Notification: $value" }
                    }
                }

                "133" -> {
                    val parts = value.split(';')
                    val markCode = parts.firstOrNull()?.trim()?.firstOrNull()
                    when (markCode) {
                        'A' -> terminalEmulator.handlePromptMark(PromptMarkType.PROMPT_START)
                        'B' -> terminalEmulator.handlePromptMark(PromptMarkType.COMMAND_START)
                        'C' -> terminalEmulator.handlePromptMark(PromptMarkType.OUTPUT_START)
                        'D' -> {
                            val exitCode = parts.getOrNull(1)?.trim()?.toIntOrNull()
                            terminalEmulator.handlePromptMark(PromptMarkType.COMMAND_FINISHED, exitCode)
                        }
                    }
                    log("OSC 133") { "Semantic prompt: $value" }
                }

                "777" -> {
                    val parts = value.split(";", limit = 3)
                    if (parts.isNotEmpty() && parts[0] == "notify") {
                        val title = parts.getOrElse(1) { "" }
                        val body = parts.getOrElse(2) { "" }
                        terminalEmulator.triggerNotification(title, body)
                        log("OSC 777") { "Notification: title='$title', body='$body'" }
                    }
                }

                "104" -> {
                    if (value.isBlank()) {
                        terminalEmulator.resetDynamicPaletteColor(null)
                    } else {
                        val parts = value.split(';')
                        for (part in parts) {
                            part.trim().toIntOrNull()?.let {
                                terminalEmulator.resetDynamicPaletteColor(it)
                            }
                        }
                    }
                }

                "110" -> terminalEmulator.dynamicForegroundRgb = null
                "111" -> terminalEmulator.dynamicBackgroundRgb = null
                "112" -> terminalEmulator.dynamicCursorRgb = null

                "22" -> {
                    val trimmed = value.trim()
                    when {
                        trimmed.isEmpty() || trimmed.equals("default", ignoreCase = true) -> {
                            terminalEmulator.updatePointerShape(null)
                        }
                        trimmed == "<" -> {
                            terminalEmulator.popPointerShape()
                        }
                        trimmed.startsWith(">") -> {
                            val spec = trimmed.substring(1).trim()
                            val shape = if (spec.isEmpty() || spec.equals("default", ignoreCase = true)) {
                                null
                            } else {
                                TerminalPointerShape.parse(spec)
                            }
                            terminalEmulator.pushPointerShape(shape)
                        }
                        trimmed.startsWith("?") -> {
                            val spec = trimmed.substring(1).trim()
                            val supported = spec.equals("default", ignoreCase = true) ||
                                TerminalPointerShape.parse(spec) != null
                            terminalEmulator.sendResponse("\u001B]22;${if (supported) 1 else 0}\u001B\\")
                        }
                        else -> {
                            val parsed = TerminalPointerShape.parse(trimmed)
                            if (parsed != null) {
                                terminalEmulator.updatePointerShape(parsed)
                            }
                        }
                    }
                }
            }
        } else {
            when (oscData.trim()) {
                "104" -> terminalEmulator.resetDynamicPaletteColor(null)
                "110" -> terminalEmulator.dynamicForegroundRgb = null
                "111" -> terminalEmulator.dynamicBackgroundRgb = null
                "112" -> terminalEmulator.dynamicCursorRgb = null
                "22" -> terminalEmulator.updatePointerShape(null)
            }
        }
    }

    private fun processControlString(char: Char) {
        if (char == '\u009C' || (char == '\u0007' && state == State.APC)) {
            if (state == State.APC) {
                finishApc()
            } else if (state == State.DCS && char == '\u009C') {
                finishDcs()
            }
            paramBuffer.clear()
            paramsParsed = false
            state = State.NORMAL
        } else if (char == '\u001B') {
            escapeInStringState = state
            state = State.ESC
        } else {
            if (paramBuffer.length < MAX_CONTROL_STRING_SIZE) {
                paramBuffer.append(char)
            }
        }
    }

    private fun finishApc() {
        log("APC") { "len=${paramBuffer.length}" }
        if (paramBuffer.isNotEmpty() && paramBuffer[0] == 'G' && terminalEmulator.config.kittyGraphicsEnabled) {
            processKittyApc(paramBuffer.substring(1))
        }
    }

    private fun finishDcs() {
        val dcsData = paramBuffer.toString()
        if (dcsData.startsWith("+q")) {
            val queryStr = dcsData.substring(2)
            val parts = queryStr.split(';').filter { it.isNotEmpty() }
            for (hexKey in parts) {
                val capName = decodeHexToAscii(hexKey)
                if (capName == null) {
                    terminalEmulator.sendResponse("\u001BP0+r\u001B\\")
                    continue
                }
                val capValue = when (capName) {
                    "TN", "name" -> "xterm-256color"
                    "Co", "colors" -> "256"
                    "RGB", "Tc" -> ""
                    "Smulx" -> "\u001B[4:%p1%dm"
                    "Setulc" -> "\u001B[58:2::%p1%{65536}%/%d:%p1%{256}%/%{255}%&%d:%p1%{255}%&%dm"
                    "Sync" -> "\u001B[?2026%?%p1%{1}%-%tl%eh%;"
                    "Ms" -> "\u001B]52;%p1%s;%p2%s\u0007"
                    else -> null
                }
                if (capValue == null) {
                    terminalEmulator.sendResponse("\u001BP0+r\u001B\\")
                } else if (capName == "RGB" || capName == "Tc") {
                    val encodedKey = encodeStringToHex(capName)
                    terminalEmulator.sendResponse("\u001BP1+r$encodedKey\u001B\\")
                } else {
                    val encodedKey = encodeStringToHex(capName)
                    val encodedVal = encodeStringToHex(capValue)
                    terminalEmulator.sendResponse("\u001BP1+r$encodedKey=$encodedVal\u001B\\")
                }
            }
        } else if (dcsData.startsWith("\$q")) {
            val req = dcsData.substring(2)
            when (req) {
                "m" -> terminalEmulator.sendResponse("\u001BP1\$r${screenBuffer.formatCurrentSgr()}m\u001B\\")
                "r" -> {
                    val top = screenBuffer.scrollTop + 1
                    val bottom = screenBuffer.scrollBottom + 1
                    terminalEmulator.sendResponse("\u001BP1\$r$top;${bottom}r\u001B\\")
                }
                " q" -> {
                    val ps = when (terminalEmulator.cursorShape) {
                        CursorShape.BLOCK -> if (terminalEmulator.cursorBlinking) 1 else 2
                        CursorShape.UNDERLINE -> if (terminalEmulator.cursorBlinking) 3 else 4
                        CursorShape.BEAM -> if (terminalEmulator.cursorBlinking) 5 else 6
                    }
                    terminalEmulator.sendResponse("\u001BP1\$r$ps q\u001B\\")
                }
                else -> terminalEmulator.sendResponse("\u001BP0\$r\u001B\\")
            }
        } else {
            processDcsSixel(dcsData)
        }
    }

    private fun processDcsSixel(dcsData: String) {
        if (!terminalEmulator.config.sixelGraphicsEnabled) return
        var qIdx = -1
        for (i in 0 until dcsData.length) {
            val ch = dcsData[i]
            if (ch == 'q') {
                qIdx = i
                break
            }
            if (ch !in '0'..'9' && ch != ';') {
                return
            }
        }
        if (qIdx < 0) return

        val paramStr = dcsData.substring(0, qIdx)
        val params = if (paramStr.isEmpty()) emptyList() else paramStr.split(';')
        val p2 = params.getOrNull(1)?.toIntOrNull() ?: 0
        val payload = dcsData.substring(qIdx + 1)
        val decoded = SixelDecoder.decode(
            data = payload,
            backgroundSelect = p2,
            backgroundRgb = terminalEmulator.getEffectiveBackgroundRgb(),
            maxImageMemoryBytes = terminalEmulator.config.maxImageMemoryBytes,
        ) ?: return

        val imageId = screenBuffer.allocateInternalImageId()
        val img = TerminalImage(
            id = imageId,
            widthPx = decoded.widthPx,
            heightPx = decoded.heightPx,
            rgbaBytes = decoded.rgbaBytes,
            version = screenBuffer.nextVersion(),
        )
        if (!screenBuffer.storeImage(img)) return

        val cellW = terminalEmulator.cellWidthPx.coerceAtLeast(1)
        val cellH = terminalEmulator.cellHeightPx.coerceAtLeast(1)
        val cols = ((img.widthPx + cellW - 1) / cellW).coerceAtLeast(1)
        val rows = ((img.heightPx + cellH - 1) / cellH).coerceAtLeast(1)
        val anchorLine = (if (screenBuffer.isUsingAlternateScreen()) 0 else screenBuffer.scrollbackSize) +
            screenBuffer.cursorRow

        val placement = TerminalImagePlacement(
            imageId = imageId,
            anchorLine = anchorLine,
            col = screenBuffer.cursorCol,
            cols = cols,
            rows = rows,
            isVirtual = false,
        )
        screenBuffer.addPlacement(placement)

        val lineAdvance = maxOf(rows - 1, decoded.finalCursorY / cellH)
        repeat(lineAdvance) {
            screenBuffer.lineFeed()
        }
        screenBuffer.setCursorPosition(screenBuffer.cursorRow, 0, terminalEmulator.originModeEnabled)
    }

    private fun decodeHexToAscii(hex: String): String? {
        if (hex.length % 2 != 0 || hex.isEmpty()) return null
        val sb = StringBuilder(hex.length / 2)
        for (i in 0 until hex.length step 2) {
            val b1 = hex[i]
            val b2 = hex[i + 1]
            if (b1 !in '0'..'9' && b1 !in 'a'..'f' && b1 !in 'A'..'F') return null
            if (b2 !in '0'..'9' && b2 !in 'a'..'f' && b2 !in 'A'..'F') return null
            val byteVal = hex.substring(i, i + 2).toInt(16)
            sb.append(byteVal.toChar())
        }
        return sb.toString()
    }

    private fun encodeStringToHex(str: String): String {
        val bytes = str.encodeToByteArray()
        val sb = StringBuilder(bytes.size * 2)
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            val hex = v.toString(16).uppercase()
            if (hex.length == 1) {
                sb.append('0')
            }
            sb.append(hex)
        }
        return sb.toString()
    }

    private fun parseKittyU32(raw: String?): Int {
        val v = raw?.toLongOrNull() ?: return 0
        return if (v in 1L..0xFFFF_FFFFL) v.toInt() else 0
    }

    private fun formatKittyKeys(
        resolvedId: Int,
        imageNumber: Int,
        placementId: Int,
        frameNumber: Int = 0,
    ): String {
        val keys = ArrayList<String>(4)
        if (resolvedId != 0) keys.add("i=${resolvedId.toUInt()}")
        if (imageNumber != 0) keys.add("I=${imageNumber.toUInt()}")
        if (placementId != 0) keys.add("p=${placementId.toUInt()}")
        if (frameNumber > 0) keys.add("r=$frameNumber")
        return if (keys.isNotEmpty()) keys.joinToString(",") + ";" else ";"
    }

    private fun processKittyApc(content: String) {
        val semiIdx = content.indexOf(';')
        val headerStr = if (semiIdx >= 0) content.substring(0, semiIdx) else content
        val payloadChunk = if (semiIdx >= 0) content.substring(semiIdx + 1) else ""

        val currentHeader = mutableMapOf<String, String>()
        if (headerStr.isNotEmpty()) {
            val pairs = headerStr.split(',')
            for (pair in pairs) {
                val eqIdx = pair.indexOf('=')
                if (eqIdx >= 0) {
                    val key = pair.substring(0, eqIdx).trim()
                    val value = pair.substring(eqIdx + 1).trim()
                    currentHeader[key] = value
                }
            }
        }

        if (currentHeader["a"] == "q" && currentHeader.containsKey("e")) {
            handleKittyFeatureQuery(currentHeader)
            return
        }

        val isChunked = currentHeader["m"] == "1"
        val maxChunkBase64 = maxOf(
            MAX_CONTROL_STRING_SIZE.toLong(),
            (terminalEmulator.config.maxImageMemoryBytes.toLong() * 4L) / 3L + 4096L,
        )

        if (kittyChunkOverflowed) {
            if (isChunked) {
                return
            }
            val overflowHeader = kittyChunkHeader?.toMutableMap() ?: mutableMapOf()
            overflowHeader.putAll(currentHeader)
            kittyChunkOverflowed = false
            kittyChunkHeader = null
            kittyChunkPayload.clear()
            val quiet = overflowHeader["q"]?.toIntOrNull() ?: 0
            if (quiet < 2) {
                val keyStr = formatKittyKeys(
                    resolvedId = parseKittyU32(overflowHeader["i"]),
                    imageNumber = parseKittyU32(overflowHeader["I"]),
                    placementId = parseKittyU32(overflowHeader["p"]),
                )
                terminalEmulator.sendResponse(
                    "\u001B_G${keyStr}ENOMEM:Chunked payload exceeds maxImageMemoryBytes\u001B\\",
                )
            }
            return
        }

        if (!isChunked &&
            kittyChunkHeader != null &&
            currentHeader["m"] == null &&
            currentHeader["a"] != null &&
            currentHeader["a"] != kittyChunkHeader!!["a"]
        ) {
            kittyChunkHeader = null
            kittyChunkPayload.clear()
        }

        val fullHeader: Map<String, String>
        val fullPayload: String

        if (isChunked) {
            val existingHeader = kittyChunkHeader?.toMutableMap() ?: mutableMapOf()
            existingHeader.putAll(currentHeader)
            kittyChunkHeader = existingHeader
            if (kittyChunkPayload.length.toLong() + payloadChunk.length.toLong() > maxChunkBase64) {
                kittyChunkOverflowed = true
                kittyChunkPayload.clear()
                return
            }
            kittyChunkPayload.append(payloadChunk)
            return
        } else if (kittyChunkHeader != null) {
            val existingHeader = kittyChunkHeader!!.toMutableMap()
            existingHeader.putAll(currentHeader)
            if (kittyChunkPayload.length.toLong() + payloadChunk.length.toLong() > maxChunkBase64) {
                kittyChunkHeader = null
                kittyChunkPayload.clear()
                val quiet = existingHeader["q"]?.toIntOrNull() ?: 0
                if (quiet < 2) {
                    val keyStr = formatKittyKeys(
                        resolvedId = parseKittyU32(existingHeader["i"]),
                        imageNumber = parseKittyU32(existingHeader["I"]),
                        placementId = parseKittyU32(existingHeader["p"]),
                    )
                    terminalEmulator.sendResponse(
                        "\u001B_G${keyStr}ENOMEM:Chunked payload exceeds maxImageMemoryBytes\u001B\\",
                    )
                }
                return
            }
            kittyChunkPayload.append(payloadChunk)
            fullHeader = existingHeader
            fullPayload = kittyChunkPayload.toString()
            kittyChunkHeader = null
            kittyChunkPayload.clear()
        } else {
            fullHeader = currentHeader
            fullPayload = payloadChunk
        }

        val action = fullHeader["a"]?.firstOrNull() ?: 'T'
        val medium = fullHeader["t"] ?: "d"
        val quiet = fullHeader["q"]?.toIntOrNull() ?: 0
        val id = parseKittyU32(fullHeader["i"])
        val imageNumber = parseKittyU32(fullHeader["I"])
        val placementId = parseKittyU32(fullHeader["p"])

        fun sendError(message: String, resolvedId: Int = id) {
            if (quiet < 2) {
                val keyStr = formatKittyKeys(resolvedId, imageNumber, placementId, 0)
                terminalEmulator.sendResponse("\u001B_G$keyStr$message\u001B\\")
            }
        }

        fun sendOk(resolvedId: Int = id, frameNumber: Int = 0, forceRespond: Boolean = false) {
            if (quiet == 0 && (forceRespond || id != 0 || imageNumber != 0)) {
                val keyStr = formatKittyKeys(resolvedId, imageNumber, placementId, frameNumber)
                terminalEmulator.sendResponse("\u001B_G${keyStr}OK\u001B\\")
            }
        }

        if (medium != "d") {
            sendError("EBADF:Unsupported transmission medium")
            return
        }

        when (action) {
            'q' -> {
                if (fullPayload.isNotEmpty()) {
                    decodeKittyImagePayload(fullHeader, fullPayload) { sendError(it) } ?: return
                }
                sendOk(resolvedId = id, forceRespond = true)
                return
            }
            't', 'T' -> {
                var targetImage: TerminalImage? = null
                if (fullPayload.isNotEmpty()) {
                    val decodedImage = decodeKittyImagePayload(fullHeader, fullPayload) { sendError(it) } ?: return

                    val imageId = if (id != 0) id else screenBuffer.allocateInternalImageId()
                    val version = screenBuffer.nextVersion()
                    val isTransient = ((parseKittyUnsigned(fullHeader["N"]) ?: 0L) and 1L) != 0L
                    val img = TerminalImage(
                        id = imageId,
                        imageNumber = imageNumber,
                        widthPx = decodedImage.widthPx,
                        heightPx = decodedImage.heightPx,
                        rgbaBytes = decodedImage.rgbaBytes,
                        encodedPngBytes = decodedImage.encodedPng,
                        version = version,
                        isTransient = isTransient,
                    )
                    if (!screenBuffer.storeImage(img)) {
                        sendError("ENOMEM:Image exceeds maxImageMemoryBytes")
                        return
                    }
                    targetImage = img
                }

                if (action == 't') {
                    sendOk(resolvedId = targetImage?.id ?: id)
                    return
                }

                // If action == 'T'
                val resolvedTarget = targetImage ?: resolveKittyTargetImage(id, imageNumber)
                if (resolvedTarget == null) {
                    sendError("ENOENT:Image not found")
                    return
                }

                if (!placeKittyImage(resolvedTarget, fullHeader, placementId) { sendError(it, resolvedTarget.id) }) {
                    return
                }
                sendOk(resolvedId = resolvedTarget.id)
            }
            'p' -> {
                val targetImage = resolveKittyTargetImage(id, imageNumber)
                if (targetImage == null) {
                    sendError("ENOENT:Image not found")
                    return
                }

                if (!placeKittyImage(targetImage, fullHeader, placementId) { sendError(it, targetImage.id) }) return
                sendOk(resolvedId = targetImage.id)
            }
            'f' -> {
                val targetImage = resolveKittyTargetImage(id, imageNumber)
                if (targetImage == null) {
                    sendError("ENOENT:Image not found")
                    return
                }
                val rootW = targetImage.widthPx
                val rootH = targetImage.heightPx
                if (rootW <= 0 || rootH <= 0) {
                    sendError("EINVAL:Target image has invalid dimensions", targetImage.id)
                    return
                }
                val baseFrameNum = fullHeader["c"]?.toIntOrNull() ?: 0
                val editFrameNum = fullHeader["r"]?.toIntOrNull() ?: 0
                val dstX = fullHeader["x"]?.toIntOrNull() ?: 0
                val dstY = fullHeader["y"]?.toIntOrNull() ?: 0
                val composeMode = fullHeader["X"]?.toIntOrNull() ?: 0
                val gapMs = fullHeader["z"]?.toIntOrNull()
                val bgFillRgba = fullHeader["Y"]?.toLongOrNull()

                val decodedFrame = if (fullPayload.isNotEmpty()) {
                    decodeKittyImagePayload(fullHeader, fullPayload) { sendError(it, targetImage.id) } ?: return
                } else {
                    null
                }

                val canvasSize = rootW.toLong() * rootH.toLong() * 4L
                if (canvasSize > terminalEmulator.config.maxImageMemoryBytes.toLong()) {
                    sendError("ENOMEM:Animation frame exceeds maxImageMemoryBytes", targetImage.id)
                    return
                }
                val frameIsTransient = ((parseKittyUnsigned(fullHeader["N"]) ?: 0L) and 1L) != 0L
                val isEditingExisting = editFrameNum in 1..targetImage.totalFrameCount
                var resultingFrameNum = 0
                val stored = if (isEditingExisting) {
                    val existingFrameIdx = editFrameNum - 1
                    val existingBytes = targetImage.getFrameRgbaBytes(existingFrameIdx)
                    val existingTracker = targetImage.getFrameDirtyTracker(existingFrameIdx)
                    val needsCopyFromOtherBase =
                        baseFrameNum in 1..targetImage.totalFrameCount && baseFrameNum != editFrameNum
                    if (!existingTracker.isShared) {
                        var pixelsMutated = false
                        if (needsCopyFromOtherBase) {
                            pixelsMutated = true
                            val baseBytes = targetImage.getFrameRgbaBytes(baseFrameNum - 1)
                            existingTracker.mutatePixels(0, 0, rootW, rootH) {
                                baseBytes.copyInto(existingBytes)
                                if (decodedFrame != null) {
                                    compositeRgbaFrame(
                                        dst = existingBytes,
                                        dstW = rootW,
                                        dstH = rootH,
                                        src = decodedFrame.rgbaBytes,
                                        srcW = decodedFrame.widthPx,
                                        srcH = decodedFrame.heightPx,
                                        offsetX = dstX,
                                        offsetY = dstY,
                                        replace = composeMode == 1,
                                    )
                                }
                            }
                        } else if (decodedFrame != null) {
                            val startX = dstX.coerceAtLeast(0)
                            val startY = dstY.coerceAtLeast(0)
                            val endX = minOf(rootW, dstX + decodedFrame.widthPx)
                            val endY = minOf(rootH, dstY + decodedFrame.heightPx)
                            val dirtyW = (endX - startX).coerceAtLeast(0)
                            val dirtyH = (endY - startY).coerceAtLeast(0)
                            if (dirtyW > 0 && dirtyH > 0) {
                                pixelsMutated = true
                                existingTracker.mutatePixels(startX, startY, dirtyW, dirtyH) {
                                    compositeRgbaFrame(
                                        dst = existingBytes,
                                        dstW = rootW,
                                        dstH = rootH,
                                        src = decodedFrame.rgbaBytes,
                                        srcW = decodedFrame.widthPx,
                                        srcH = decodedFrame.heightPx,
                                        offsetX = dstX,
                                        offsetY = dstY,
                                        replace = composeMode == 1,
                                    )
                                }
                            }
                        }
                        screenBuffer.updateImageAnimation(targetImage.id) { current ->
                            val nextVersion = screenBuffer.nextVersion()
                            val mergedTransient = current.isTransient || frameIsTransient
                            if (editFrameNum == 1) {
                                resultingFrameNum = 1
                                current.copyWithInPlaceEdit(
                                    rgbaBytes = existingBytes,
                                    rootDirtyTracker = existingTracker,
                                    rootGapMs = gapMs ?: current.rootGapMs,
                                    version = nextVersion,
                                    isTransient = mergedTransient,
                                    clearEncodedPng = pixelsMutated,
                                )
                            } else {
                                resultingFrameNum = editFrameNum
                                val updatedFrames = current.frames.toMutableList()
                                val prevFrame = updatedFrames[editFrameNum - 2]
                                updatedFrames[editFrameNum - 2] = TerminalImageFrame(
                                    frameNumber = editFrameNum,
                                    widthPx = rootW,
                                    heightPx = rootH,
                                    rgbaBytes = existingBytes,
                                    gapMs = gapMs ?: prevFrame.gapMs,
                                    dirtyTracker = existingTracker,
                                )
                                current.copyWithInPlaceEdit(
                                    frames = updatedFrames,
                                    version = nextVersion,
                                    isTransient = mergedTransient,
                                )
                            }
                        }
                    } else {
                        val baseBytes = if (needsCopyFromOtherBase) {
                            targetImage.getFrameRgbaBytes(baseFrameNum - 1)
                        } else {
                            existingBytes
                        }
                        val canvas = baseBytes.copyOf()
                        if (decodedFrame != null) {
                            compositeRgbaFrame(
                                dst = canvas,
                                dstW = rootW,
                                dstH = rootH,
                                src = decodedFrame.rgbaBytes,
                                srcW = decodedFrame.widthPx,
                                srcH = decodedFrame.heightPx,
                                offsetX = dstX,
                                offsetY = dstY,
                                replace = composeMode == 1,
                            )
                        }
                        screenBuffer.updateImageAnimation(targetImage.id) { current ->
                            val nextVersion = screenBuffer.nextVersion()
                            val mergedTransient = current.isTransient || frameIsTransient
                            if (editFrameNum == 1) {
                                resultingFrameNum = 1
                                current.copyWithInPlaceEdit(
                                    rgbaBytes = canvas,
                                    rootDirtyTracker = TerminalImageDirtyTracker(),
                                    rootGapMs = gapMs ?: current.rootGapMs,
                                    version = nextVersion,
                                    isTransient = mergedTransient,
                                    clearEncodedPng = true,
                                )
                            } else {
                                resultingFrameNum = editFrameNum
                                val updatedFrames = current.frames.toMutableList()
                                val prevFrame = updatedFrames[editFrameNum - 2]
                                updatedFrames[editFrameNum - 2] = TerminalImageFrame(
                                    frameNumber = editFrameNum,
                                    widthPx = rootW,
                                    heightPx = rootH,
                                    rgbaBytes = canvas,
                                    gapMs = gapMs ?: prevFrame.gapMs,
                                )
                                current.copyWithInPlaceEdit(
                                    frames = updatedFrames,
                                    version = nextVersion,
                                    isTransient = mergedTransient,
                                )
                            }
                        }
                    }
                } else {
                    val canvas = if (baseFrameNum in 1..targetImage.totalFrameCount) {
                        targetImage.getFrameRgbaBytes(baseFrameNum - 1).copyOf()
                    } else {
                        ByteArray(canvasSize.toInt()).also { buf ->
                            if (bgFillRgba != null && bgFillRgba != 0L) {
                                val r = ((bgFillRgba ushr 24) and 0xFF).toByte()
                                val g = ((bgFillRgba ushr 16) and 0xFF).toByte()
                                val b = ((bgFillRgba ushr 8) and 0xFF).toByte()
                                val a = (bgFillRgba and 0xFF).toByte()
                                var p = 0
                                while (p < buf.size) {
                                    buf[p++] = r
                                    buf[p++] = g
                                    buf[p++] = b
                                    buf[p++] = a
                                }
                            }
                        }
                    }
                    if (decodedFrame != null) {
                        compositeRgbaFrame(
                            dst = canvas,
                            dstW = rootW,
                            dstH = rootH,
                            src = decodedFrame.rgbaBytes,
                            srcW = decodedFrame.widthPx,
                            srcH = decodedFrame.heightPx,
                            offsetX = dstX,
                            offsetY = dstY,
                            replace = composeMode == 1,
                        )
                    }
                    screenBuffer.updateImageAnimation(targetImage.id) { current ->
                        val nextVersion = screenBuffer.nextVersion()
                        val mergedTransient = current.isTransient || frameIsTransient
                        val updatedFrames = current.frames.toMutableList()
                        val newFrameNum = current.totalFrameCount + 1
                        resultingFrameNum = newFrameNum
                        updatedFrames.add(
                            TerminalImageFrame(
                                frameNumber = newFrameNum,
                                widthPx = rootW,
                                heightPx = rootH,
                                rgbaBytes = canvas,
                                gapMs = gapMs ?: 40,
                            ),
                        )
                        current.copyWithInPlaceEdit(
                            frames = updatedFrames,
                            version = nextVersion,
                            isTransient = mergedTransient,
                        )
                    }
                }
                if (!stored) {
                    sendError("ENOMEM:Animation frame exceeds maxImageMemoryBytes", targetImage.id)
                    return
                }
                sendOk(resolvedId = targetImage.id, frameNumber = resultingFrameNum)
            }
            'c' -> {
                val targetImage = resolveKittyTargetImage(id, imageNumber)
                if (targetImage == null) {
                    sendError("ENOENT:Image not found")
                    return
                }
                val rootW = targetImage.widthPx
                val rootH = targetImage.heightPx
                if (rootW <= 0 || rootH <= 0) {
                    sendError("EINVAL:Target image has invalid dimensions", targetImage.id)
                    return
                }
                val srcFrameNum = fullHeader["r"]?.toIntOrNull() ?: 0
                val dstFrameNum = fullHeader["c"]?.toIntOrNull() ?: 0
                if (srcFrameNum !in 1..targetImage.totalFrameCount || dstFrameNum !in 1..targetImage.totalFrameCount) {
                    sendError("ENOENT:Frame not found", targetImage.id)
                    return
                }
                val srcX = (fullHeader["X"]?.toIntOrNull() ?: 0).coerceAtLeast(0)
                val srcY = (fullHeader["Y"]?.toIntOrNull() ?: 0).coerceAtLeast(0)
                val dstX = (fullHeader["x"]?.toIntOrNull() ?: 0).coerceAtLeast(0)
                val dstY = (fullHeader["y"]?.toIntOrNull() ?: 0).coerceAtLeast(0)
                val reqW = fullHeader["w"]?.toIntOrNull() ?: 0
                val reqH = fullHeader["h"]?.toIntOrNull() ?: 0
                val replace = (fullHeader["C"]?.toIntOrNull() ?: 0) == 1

                val maxSrcW = (rootW - srcX).coerceAtLeast(0)
                val maxSrcH = (rootH - srcY).coerceAtLeast(0)
                val maxDstW = (rootW - dstX).coerceAtLeast(0)
                val maxDstH = (rootH - dstY).coerceAtLeast(0)
                val copyW = (if (reqW > 0) minOf(reqW, maxSrcW) else maxSrcW).coerceAtMost(maxDstW)
                val copyH = (if (reqH > 0) minOf(reqH, maxSrcH) else maxSrcH).coerceAtMost(maxDstH)

                if (copyW > 0 && copyH > 0) {
                    val srcBytes = targetImage.getFrameRgbaBytes(srcFrameNum - 1)
                    val dstFrameIdx = dstFrameNum - 1
                    val existingDstBytes = targetImage.getFrameRgbaBytes(dstFrameIdx)
                    val existingDstTracker = targetImage.getFrameDirtyTracker(dstFrameIdx)
                    val rowBytes = copyW * 4
                    val rectBuf = if (srcFrameNum == dstFrameNum) {
                        ByteArray(rowBytes * copyH).also { buf ->
                            for (row in 0 until copyH) {
                                val srcRowStart = ((srcY + row) * rootW + srcX) * 4
                                srcBytes.copyInto(
                                    destination = buf,
                                    destinationOffset = row * rowBytes,
                                    startIndex = srcRowStart,
                                    endIndex = srcRowStart + rowBytes,
                                )
                            }
                        }
                    } else {
                        null
                    }
                    val stored = if (!existingDstTracker.isShared) {
                        existingDstTracker.mutatePixels(dstX, dstY, copyW, copyH) {
                            if (rectBuf != null) {
                                compositeRgbaFrame(
                                    dst = existingDstBytes,
                                    dstW = rootW,
                                    dstH = rootH,
                                    src = rectBuf,
                                    srcW = copyW,
                                    srcH = copyH,
                                    offsetX = dstX,
                                    offsetY = dstY,
                                    replace = replace,
                                )
                            } else {
                                compositeRgbaSubRect(
                                    dst = existingDstBytes,
                                    dstW = rootW,
                                    src = srcBytes,
                                    srcW = rootW,
                                    srcX = srcX,
                                    srcY = srcY,
                                    dstX = dstX,
                                    dstY = dstY,
                                    copyW = copyW,
                                    copyH = copyH,
                                    replace = replace,
                                )
                            }
                        }
                        screenBuffer.updateImageAnimation(targetImage.id) { current ->
                            val nextVersion = screenBuffer.nextVersion()
                            if (dstFrameNum == 1) {
                                current.copyWithInPlaceEdit(
                                    rgbaBytes = existingDstBytes,
                                    rootDirtyTracker = existingDstTracker,
                                    version = nextVersion,
                                    clearEncodedPng = true,
                                )
                            } else {
                                val updatedFrames = current.frames.toMutableList()
                                val prevFrame = updatedFrames[dstFrameNum - 2]
                                updatedFrames[dstFrameNum - 2] = TerminalImageFrame(
                                    frameNumber = dstFrameNum,
                                    widthPx = rootW,
                                    heightPx = rootH,
                                    rgbaBytes = existingDstBytes,
                                    gapMs = prevFrame.gapMs,
                                    dirtyTracker = existingDstTracker,
                                )
                                current.copyWithInPlaceEdit(frames = updatedFrames, version = nextVersion)
                            }
                        }
                    } else {
                        val dstCanvas = existingDstBytes.copyOf()
                        if (rectBuf != null) {
                            compositeRgbaFrame(
                                dst = dstCanvas,
                                dstW = rootW,
                                dstH = rootH,
                                src = rectBuf,
                                srcW = copyW,
                                srcH = copyH,
                                offsetX = dstX,
                                offsetY = dstY,
                                replace = replace,
                            )
                        } else {
                            compositeRgbaSubRect(
                                dst = dstCanvas,
                                dstW = rootW,
                                src = srcBytes,
                                srcW = rootW,
                                srcX = srcX,
                                srcY = srcY,
                                dstX = dstX,
                                dstY = dstY,
                                copyW = copyW,
                                copyH = copyH,
                                replace = replace,
                            )
                        }
                        screenBuffer.updateImageAnimation(targetImage.id) { current ->
                            val nextVersion = screenBuffer.nextVersion()
                            if (dstFrameNum == 1) {
                                current.copyWithInPlaceEdit(
                                    rgbaBytes = dstCanvas,
                                    rootDirtyTracker = TerminalImageDirtyTracker(),
                                    version = nextVersion,
                                    clearEncodedPng = true,
                                )
                            } else {
                                val updatedFrames = current.frames.toMutableList()
                                val prevFrame = updatedFrames[dstFrameNum - 2]
                                updatedFrames[dstFrameNum - 2] = TerminalImageFrame(
                                    frameNumber = dstFrameNum,
                                    widthPx = rootW,
                                    heightPx = rootH,
                                    rgbaBytes = dstCanvas,
                                    gapMs = prevFrame.gapMs,
                                )
                                current.copyWithInPlaceEdit(frames = updatedFrames, version = nextVersion)
                            }
                        }
                    }
                    if (!stored) {
                        sendError("ENOMEM:Animation frame exceeds maxImageMemoryBytes", targetImage.id)
                        return
                    }
                }
                sendOk(resolvedId = targetImage.id)
            }
            'a' -> {
                val targetImage = resolveKittyTargetImage(id, imageNumber)
                if (targetImage == null) {
                    sendError("ENOENT:Image not found")
                    return
                }
                val stateCode = fullHeader["s"]?.toIntOrNull()
                val loopVal = fullHeader["v"]?.toIntOrNull()
                val currentFrameParam = fullHeader["c"]?.toIntOrNull()
                val targetFrameParam = fullHeader["r"]?.toIntOrNull()
                val gapVal = fullHeader["z"]?.toIntOrNull()

                screenBuffer.updateImageAnimation(targetImage.id) { current ->
                    val nextState = when (stateCode) {
                        1 -> KittyAnimationState.STOPPED
                        2 -> KittyAnimationState.LOADING
                        3 -> KittyAnimationState.RUNNING
                        else -> current.animationState
                    }
                    val nextLoop = if (loopVal != null && loopVal > 0) loopVal else current.loopCount
                    val nextCurIdx = if (currentFrameParam != null && currentFrameParam >= 1) {
                        (currentFrameParam - 1).coerceIn(0, current.totalFrameCount - 1)
                    } else {
                        current.currentFrameIndex
                    }
                    var nextRootGap = current.rootGapMs
                    var nextFrames = current.frames
                    if (gapVal != null && targetFrameParam != null) {
                        if (targetFrameParam == 1) {
                            nextRootGap = gapVal.coerceAtLeast(0)
                        } else if (targetFrameParam in 2..current.totalFrameCount) {
                            val list = current.frames.toMutableList()
                            val existingFrame = list[targetFrameParam - 2]
                            list[targetFrameParam - 2] = TerminalImageFrame(
                                frameNumber = existingFrame.frameNumber,
                                widthPx = existingFrame.widthPx,
                                heightPx = existingFrame.heightPx,
                                rgbaBytes = existingFrame.rgbaBytes,
                                gapMs = gapVal.coerceAtLeast(0),
                            )
                            nextFrames = list
                        }
                    }
                    current.copyWithAnimation(
                        frames = nextFrames,
                        rootGapMs = nextRootGap,
                        currentFrameIndex = nextCurIdx,
                        animationState = nextState,
                        loopCount = nextLoop,
                        version = screenBuffer.nextVersion(),
                    )
                }
                sendOk(resolvedId = targetImage.id)
            }
            'd' -> {
                val deleteMode = fullHeader["d"]?.firstOrNull() ?: 'a'
                val x = if (deleteMode.lowercaseChar() == 'r') {
                    parseKittyU32(fullHeader["x"])
                } else {
                    fullHeader["x"]?.toIntOrNull() ?: 0
                }
                val y = if (deleteMode.lowercaseChar() == 'r') {
                    parseKittyU32(fullHeader["y"])
                } else {
                    fullHeader["y"]?.toIntOrNull() ?: 0
                }
                val z = fullHeader["z"]?.toIntOrNull() ?: 0
                screenBuffer.deleteKittyGraphics(
                    mode = deleteMode,
                    id = id,
                    imageNumber = imageNumber,
                    placementId = placementId,
                    x = x,
                    y = y,
                    z = z,
                )
            }
        }
    }

    private fun parseKittyUnsigned(raw: String?): Long? {
        if (raw.isNullOrEmpty()) return null
        var acc = 0L
        for (i in 0 until raw.length) {
            val ch = raw[i]
            if (ch !in '0'..'9') return null
            acc = acc * 10L + (ch - '0')
            if (acc > 0xFFFF_FFFFL) return null
        }
        return acc
    }

    private fun parseKittyPositiveInt(raw: String?): Int? =
        parseKittyUnsigned(raw)?.takeIf { it in 1L..Int.MAX_VALUE.toLong() }?.toInt()

    private fun parseKittyPositiveU32(raw: String?): Long? =
        parseKittyUnsigned(raw)?.takeIf { it in 1L..0xFFFF_FFFFL }

    private fun parseKittySignedNonZeroInt(raw: String?): Int? {
        if (raw.isNullOrEmpty()) return null
        val start = if (raw[0] == '-') 1 else 0
        if (start == raw.length) return null
        for (i in start until raw.length) {
            if (raw[i] !in '0'..'9') return null
        }
        val parsed = raw.toIntOrNull() ?: return null
        return if (parsed != 0) parsed else null
    }

    private fun handleKittyFeatureQuery(header: Map<String, String>) {
        val id = parseKittyU32(header["i"])
        val quiet = header["q"]?.toIntOrNull() ?: 0
        if (id == 0 || quiet != 0) return

        val queriedAction = header["e"]?.takeIf { it.length == 1 }?.firstOrNull()
        val supportedActions = "tTpdfacq"
        if (queriedAction == null || queriedAction !in supportedActions) {
            terminalEmulator.sendResponse("\u001B_Gi=${id.toUInt()};OK\u001B\\")
            return
        }

        val replyParts = mutableListOf("i=${id.toUInt()}", "e=$queriedAction")
        for ((key, value) in header) {
            if (key == "a" || key == "e" || key == "i" || key == "I" || key == "m" || key == "q") continue
            val supportedValue = supportedKittyFeatureValue(queriedAction, key, value)
            if (supportedValue != null) {
                replyParts.add("$key=$supportedValue")
            }
        }
        terminalEmulator.sendResponse("\u001B_G${replyParts.joinToString(",")};OK\u001B\\")
    }

    private fun supportedKittyTransmitValue(
        key: String,
        value: String,
        allowUsageHints: Boolean,
    ): String? = when (key) {
        "f" -> parseKittyUnsigned(value)?.takeIf { it == 24L || it == 100L }?.toString()
        "o" -> if (value == "z") "z" else null
        "s", "v" -> parseKittyPositiveInt(value)?.toString()
        "N" -> if (allowUsageHints) {
            parseKittyUnsigned(value)?.let { it and 1L }?.takeIf { it != 0L }?.toString()
        } else {
            null
        }
        "t" -> null
        else -> null
    }

    private fun supportedKittyPlacementValue(
        key: String,
        value: String,
    ): String? = when (key) {
        "p", "P", "Q" -> parseKittyPositiveU32(value)?.toString()
        "x", "y", "w", "h", "X", "Y", "c", "r" -> parseKittyPositiveInt(value)?.toString()
        "z", "H", "V" -> parseKittySignedNonZeroInt(value)?.toString()
        "C", "U" -> parseKittyUnsigned(value)?.takeIf { it == 1L }?.toString()
        else -> null
    }

    private fun supportedKittyFeatureValue(
        action: Char,
        key: String,
        value: String,
    ): String? = when (action) {
        't' -> supportedKittyTransmitValue(key, value, allowUsageHints = true)
        'T' -> supportedKittyTransmitValue(key, value, allowUsageHints = true)
            ?: supportedKittyPlacementValue(key, value)
        'p' -> supportedKittyPlacementValue(key, value)
        'q' -> supportedKittyTransmitValue(key, value, allowUsageHints = false)
        'f' -> supportedKittyTransmitValue(key, value, allowUsageHints = true)
            ?: when (key) {
                "x", "y", "c", "r" -> parseKittyPositiveInt(value)?.toString()
                "z" -> parseKittySignedNonZeroInt(value)?.toString()
                "X" -> parseKittyUnsigned(value)?.takeIf { it == 1L }?.toString()
                "Y" -> parseKittyPositiveU32(value)?.toString()
                else -> null
            }
        'c' -> when (key) {
            "r", "c", "x", "y", "X", "Y", "w", "h" -> parseKittyPositiveInt(value)?.toString()
            "C" -> parseKittyUnsigned(value)?.takeIf { it == 1L }?.toString()
            else -> null
        }
        'a' -> when (key) {
            "s" -> parseKittyUnsigned(value)?.takeIf { it in 1L..3L }?.toString()
            "v", "c", "r" -> parseKittyPositiveInt(value)?.toString()
            "z" -> parseKittySignedNonZeroInt(value)?.toString()
            else -> null
        }
        'd' -> when (key) {
            "d" -> value.takeIf { it.length == 1 && it[0] in "AiInNcCpPqQrRxXyYzZfF" }
            "p", "x", "y" -> parseKittyPositiveU32(value)?.toString()
            "z" -> parseKittySignedNonZeroInt(value)?.toString()
            else -> null
        }
        else -> null
    }

    private class DecodedKittyPayload(
        val widthPx: Int,
        val heightPx: Int,
        val rgbaBytes: ByteArray,
        val encodedPng: ByteArray?,
    )

    private fun resolveKittyTargetImage(id: Int, imageNumber: Int): TerminalImage? = when {
        id != 0 -> screenBuffer.getImage(id)
        imageNumber != 0 -> screenBuffer.findLatestImageByNumber(imageNumber)
        else -> null
    }

    private fun decodeKittyImagePayload(
        fullHeader: Map<String, String>,
        fullPayload: String,
        sendError: (String) -> Unit,
    ): DecodedKittyPayload? {
        val rawBytes: ByteArray
        try {
            var decoded = Base64Codec.decode(fullPayload)
            if (fullHeader["o"] == "z") {
                decoded = ZlibInflater.inflate(decoded, terminalEmulator.config.maxImageMemoryBytes)
            }
            rawBytes = decoded
        } catch (e: Exception) {
            sendError("EINVAL:Failed to decode payload: ${e.message}")
            return null
        }

        val formatCode = fullHeader["f"]?.toIntOrNull() ?: 32
        val widthPx: Int
        val heightPx: Int
        val rgbaBytes: ByteArray
        var encodedPng: ByteArray? = null

        try {
            when (formatCode) {
                100 -> {
                    val decodedPng = PngDecoder.decode(
                        rawBytes,
                        terminalEmulator.config.maxImageMemoryBytes,
                    )
                    widthPx = decodedPng.width
                    heightPx = decodedPng.height
                    rgbaBytes = decodedPng.rgbaBytes
                    encodedPng = rawBytes
                }
                32 -> {
                    val s = fullHeader["s"]?.toIntOrNull() ?: 0
                    val v = fullHeader["v"]?.toIntOrNull() ?: 0
                    val totalPixels = s.toLong() * v.toLong()
                    val maxBytes = terminalEmulator.config.maxImageMemoryBytes.toLong()
                    require(
                        s > 0 &&
                            v > 0 &&
                            totalPixels * 4L <= maxBytes &&
                            rawBytes.size.toLong() >= totalPixels * 4L,
                    ) {
                        "Invalid RGBA payload dimensions"
                    }
                    widthPx = s
                    heightPx = v
                    rgbaBytes = if (rawBytes.size == (totalPixels * 4L).toInt()) {
                        rawBytes
                    } else {
                        rawBytes.copyOf((totalPixels * 4L).toInt())
                    }
                }
                24 -> {
                    val s = fullHeader["s"]?.toIntOrNull() ?: 0
                    val v = fullHeader["v"]?.toIntOrNull() ?: 0
                    val totalPixels = s.toLong() * v.toLong()
                    val maxBytes = terminalEmulator.config.maxImageMemoryBytes.toLong()
                    require(
                        s > 0 &&
                            v > 0 &&
                            totalPixels * 4L <= maxBytes &&
                            rawBytes.size.toLong() >= totalPixels * 3L,
                    ) {
                        "Invalid RGB payload dimensions"
                    }
                    widthPx = s
                    heightPx = v
                    val pixelCount = totalPixels.toInt()
                    val rgba = ByteArray(pixelCount * 4)
                    for (p in 0 until pixelCount) {
                        val src = p * 3
                        val dst = p * 4
                        rgba[dst] = rawBytes[src]
                        rgba[dst + 1] = rawBytes[src + 1]
                        rgba[dst + 2] = rawBytes[src + 2]
                        rgba[dst + 3] = 0xFF.toByte()
                    }
                    rgbaBytes = rgba
                }
                else -> {
                    sendError("EINVAL:Unsupported image format: $formatCode")
                    return null
                }
            }
        } catch (e: Exception) {
            sendError("EINVAL:Invalid image data: ${e.message}")
            return null
        }

        return DecodedKittyPayload(widthPx, heightPx, rgbaBytes, encodedPng)
    }

    private fun compositeRgbaFrame(
        dst: ByteArray,
        dstW: Int,
        dstH: Int,
        src: ByteArray,
        srcW: Int,
        srcH: Int,
        offsetX: Int,
        offsetY: Int,
        replace: Boolean,
    ) {
        val startX = offsetX.coerceAtLeast(0)
        val startY = offsetY.coerceAtLeast(0)
        val endX = minOf(dstW, offsetX + srcW)
        val endY = minOf(dstH, offsetY + srcH)
        if (startX >= endX || startY >= endY) return
        val copyW = endX - startX
        val copyH = endY - startY
        compositeRgbaSubRect(
            dst = dst,
            dstW = dstW,
            src = src,
            srcW = srcW,
            srcX = startX - offsetX,
            srcY = startY - offsetY,
            dstX = startX,
            dstY = startY,
            copyW = copyW,
            copyH = copyH,
            replace = replace,
        )
    }

    private fun compositeRgbaSubRect(
        dst: ByteArray,
        dstW: Int,
        src: ByteArray,
        srcW: Int,
        srcX: Int,
        srcY: Int,
        dstX: Int,
        dstY: Int,
        copyW: Int,
        copyH: Int,
        replace: Boolean,
    ) {
        if (copyW <= 0 || copyH <= 0) return
        if (replace) {
            val rowBytes = copyW * 4
            for (row in 0 until copyH) {
                val sRowStart = ((srcY + row) * srcW + srcX) * 4
                val dRowStart = ((dstY + row) * dstW + dstX) * 4
                src.copyInto(
                    destination = dst,
                    destinationOffset = dRowStart,
                    startIndex = sRowStart,
                    endIndex = sRowStart + rowBytes,
                )
            }
            return
        }

        for (row in 0 until copyH) {
            val sRowBase = ((srcY + row) * srcW + srcX) * 4
            val dRowBase = ((dstY + row) * dstW + dstX) * 4
            for (col in 0 until copyW) {
                val sOff = sRowBase + col * 4
                val dOff = dRowBase + col * 4
                val sa = src[sOff + 3].toInt() and 0xFF
                if (sa == 0) continue
                if (sa == 255) {
                    dst[dOff] = src[sOff]
                    dst[dOff + 1] = src[sOff + 1]
                    dst[dOff + 2] = src[sOff + 2]
                    dst[dOff + 3] = 0xFF.toByte()
                } else {
                    val sr = src[sOff].toInt() and 0xFF
                    val sg = src[sOff + 1].toInt() and 0xFF
                    val sb = src[sOff + 2].toInt() and 0xFF
                    val dr = dst[dOff].toInt() and 0xFF
                    val dg = dst[dOff + 1].toInt() and 0xFF
                    val db = dst[dOff + 2].toInt() and 0xFF
                    val da = dst[dOff + 3].toInt() and 0xFF
                    val invA = 255 - sa
                    val outA = sa + (da * invA + 127) / 255
                    if (outA == 0) {
                        dst[dOff] = 0
                        dst[dOff + 1] = 0
                        dst[dOff + 2] = 0
                        dst[dOff + 3] = 0
                    } else {
                        dst[dOff] = ((sr * sa + dr * da * invA / 255) / outA).coerceIn(0, 255).toByte()
                        dst[dOff + 1] = ((sg * sa + dg * da * invA / 255) / outA).coerceIn(0, 255).toByte()
                        dst[dOff + 2] = ((sb * sa + db * da * invA / 255) / outA).coerceIn(0, 255).toByte()
                        dst[dOff + 3] = outA.coerceIn(0, 255).toByte()
                    }
                }
            }
        }
    }

    private fun placeKittyImage(
        image: TerminalImage,
        header: Map<String, String>,
        placementId: Int,
        sendError: (String) -> Unit,
    ): Boolean {
        val cellW = terminalEmulator.cellWidthPx.coerceAtLeast(1)
        val cellH = terminalEmulator.cellHeightPx.coerceAtLeast(1)

        val srcX = header["x"]?.toIntOrNull() ?: 0
        val srcY = header["y"]?.toIntOrNull() ?: 0
        val srcW = header["w"]?.toIntOrNull() ?: 0
        val srcH = header["h"]?.toIntOrNull() ?: 0
        val cellOffsetX = (header["X"]?.toIntOrNull() ?: 0).coerceIn(0, (cellW - 1).coerceAtLeast(0))
        val cellOffsetY = (header["Y"]?.toIntOrNull() ?: 0).coerceIn(0, (cellH - 1).coerceAtLeast(0))
        val explicitCols = (header["c"]?.toIntOrNull() ?: 0).coerceAtLeast(0)
        val explicitRows = (header["r"]?.toIntOrNull() ?: 0).coerceAtLeast(0)
        val zIndex = header["z"]?.toIntOrNull() ?: 0
        val isVirtual = header["U"]?.toIntOrNull() == 1
        val cursorPolicy = header["C"]?.toIntOrNull() ?: 0

        val parentImageId = parseKittyU32(header["P"])
        val parentPlacementId = parseKittyU32(header["Q"])
        val relH = header["H"]?.toIntOrNull() ?: 0
        val relV = header["V"]?.toIntOrNull() ?: 0

        val effWidthPx = if (srcW > 0) srcW else image.widthPx
        val effHeightPx = if (srcH > 0) srcH else image.heightPx

        val cols = when {
            explicitCols > 0 -> explicitCols
            explicitRows > 0 && effHeightPx > 0 -> {
                val scaledW = ((explicitRows * cellH * effWidthPx.toLong()) / effHeightPx).toInt().coerceAtLeast(1)
                ((scaledW + cellOffsetX + cellW - 1) / cellW).coerceAtLeast(1)
            }
            else -> ((effWidthPx + cellOffsetX + cellW - 1) / cellW).coerceAtLeast(1)
        }
        val rows = when {
            explicitRows > 0 -> explicitRows
            explicitCols > 0 && effWidthPx > 0 -> {
                val scaledH = ((explicitCols * cellW * effHeightPx.toLong()) / effWidthPx).toInt().coerceAtLeast(1)
                ((scaledH + cellOffsetY + cellH - 1) / cellH).coerceAtLeast(1)
            }
            else -> ((effHeightPx + cellOffsetY + cellH - 1) / cellH).coerceAtLeast(1)
        }

        val anchorLine: Int
        val col: Int
        val isRelative = parentImageId != 0
        if (isRelative) {
            if (isVirtual) {
                sendError("EINVAL:Relative placement cannot be virtual")
                return false
            }
            val parent = screenBuffer.findPlacement(parentImageId, parentPlacementId)
            if (parent == null) {
                sendError("ENOENT:Parent placement not found")
                return false
            }
            if (screenBuffer.wouldCreatePlacementCycle(image.id, placementId, parentImageId, parentPlacementId)) {
                sendError("EINVAL:Circular relative placement")
                return false
            }
            anchorLine = parent.anchorLine + relV
            col = parent.col + relH
        } else {
            anchorLine = (if (screenBuffer.isUsingAlternateScreen()) 0 else screenBuffer.scrollbackSize) +
                screenBuffer.cursorRow
            col = screenBuffer.cursorCol
        }

        val placement = TerminalImagePlacement(
            imageId = image.id,
            placementId = placementId,
            anchorLine = anchorLine,
            col = col,
            cols = cols,
            rows = rows,
            srcX = srcX,
            srcY = srcY,
            srcWidth = srcW,
            srcHeight = srcH,
            cellOffsetX = cellOffsetX,
            cellOffsetY = cellOffsetY,
            zIndex = zIndex,
            isVirtual = isVirtual,
            parentImageId = parentImageId,
            parentPlacementId = parentPlacementId,
            relativeColOffset = if (isRelative) relH else 0,
            relativeRowOffset = if (isRelative) relV else 0,
            explicitCols = explicitCols,
            explicitRows = explicitRows,
        )
        screenBuffer.addPlacement(placement)

        if (!isVirtual && !isRelative && cursorPolicy == 0) {
            val startCol = col
            repeat(rows - 1) {
                screenBuffer.lineFeed()
            }
            screenBuffer.setCursorPosition(
                screenBuffer.cursorRow,
                (startCol + cols).coerceAtMost(screenBuffer.cols - 1),
                terminalEmulator.originModeEnabled,
            )
        }
        return true
    }

    private fun processCharset(char: Char) {
        if (charsetTarget == 0) {
            g0Charset = char
        } else {
            g1Charset = char
        }
        state = State.NORMAL
    }

    private fun parseParamsToBuffer(): Int {
        if (csiFinalized) return paramCount
        csiFinalized = true
        paramsParsed = true
        if (!csiHasAnyParamChar) {
            paramCount = 0
            prevParamCount = 0
            return 0
        }
        if (csiParamIdx < paramValues.size) {
            if (!csiInSubParam) {
                paramValues[csiParamIdx] = if (csiHasDigit) csiCurVal else 0
            } else if (csiSubIdx < 8) {
                subParamValues[csiParamIdx * 8 + csiSubIdx] = if (csiHasDigit) csiCurVal else -1
                csiSubIdx++
            }
            subParamCounts[csiParamIdx] = csiSubIdx
            csiParamIdx++
        }
        paramCount = csiParamIdx
        prevParamCount = csiParamIdx
        return paramCount
    }

    private fun parseParam(
        index: Int,
        default: Int,
    ): Int {
        parseParamsToBuffer()
        return if (index < paramCount) paramValues[index] else default
    }

    private fun processSgr(count: Int) {
        if (count == 0) {
            screenBuffer.resetTextAttributes()
            return
        }

        val values = paramValues
        val subCounts = subParamCounts
        val subValues = subParamValues
        var i = 0
        while (i < count) {
            when (val code = values[i]) {
                0 -> screenBuffer.resetTextAttributes()
                1 -> screenBuffer.setAttrBit(TerminalRow.ATTR_BOLD)
                2 -> screenBuffer.setAttrBit(TerminalRow.ATTR_DIM)
                3 -> screenBuffer.setAttrBit(TerminalRow.ATTR_ITALIC)
                4 -> {
                    if (subCounts[i] > 0) {
                        val sub = subValues[i * 8].coerceAtLeast(0)
                        screenBuffer.setUnderlineStyleFast(UnderlineStyle.fromSubParam(sub))
                    } else {
                        screenBuffer.setUnderlineStyleFast(UnderlineStyle.SINGLE)
                    }
                }
                5, 6 -> screenBuffer.setAttrBit(TerminalRow.ATTR_BLINK)
                7 -> screenBuffer.setAttrBit(TerminalRow.ATTR_REVERSE)
                8 -> screenBuffer.setAttrBit(TerminalRow.ATTR_CONCEAL)
                9 -> screenBuffer.setAttrBit(TerminalRow.ATTR_STRIKETHROUGH)
                21 -> screenBuffer.setUnderlineStyleFast(UnderlineStyle.DOUBLE)
                22 -> screenBuffer.clearAttrBit(TerminalRow.ATTR_BOLD or TerminalRow.ATTR_DIM)
                23 -> screenBuffer.clearAttrBit(TerminalRow.ATTR_ITALIC)
                24 -> screenBuffer.setUnderlineStyleFast(UnderlineStyle.NONE)
                25 -> screenBuffer.clearAttrBit(TerminalRow.ATTR_BLINK)
                27 -> screenBuffer.clearAttrBit(TerminalRow.ATTR_REVERSE)
                28 -> screenBuffer.clearAttrBit(TerminalRow.ATTR_CONCEAL)
                29 -> screenBuffer.clearAttrBit(TerminalRow.ATTR_STRIKETHROUGH)
                53 -> screenBuffer.setAttrBit(TerminalRow.ATTR_OVERLINE)
                55 -> screenBuffer.clearAttrBit(TerminalRow.ATTR_OVERLINE)

                in 30..37 -> screenBuffer.setForegroundRaw(0x0100_0000 or ((code - 30) and 0xFF))
                in 90..97 -> screenBuffer.setForegroundRaw(0x0100_0000 or ((code - 90 + 8) and 0xFF))
                39 -> screenBuffer.setForegroundRaw(TerminalColor.RAW_COLOR_DEFAULT)

                in 40..47 -> screenBuffer.setBackgroundRaw(0x0100_0000 or ((code - 40) and 0xFF))
                in 100..107 -> screenBuffer.setBackgroundRaw(0x0100_0000 or ((code - 100 + 8) and 0xFF))
                49 -> screenBuffer.setBackgroundRaw(TerminalColor.RAW_COLOR_DEFAULT)

                38 -> {
                    val packed = parseSgrRawColor(i, count)
                    if (packed != -1L) {
                        screenBuffer.setForegroundRaw(packed.toInt())
                        i += (packed ushr 32).toInt()
                    }
                }
                48 -> {
                    val packed = parseSgrRawColor(i, count)
                    if (packed != -1L) {
                        screenBuffer.setBackgroundRaw(packed.toInt())
                        i += (packed ushr 32).toInt()
                    }
                }
                58 -> {
                    val packed = parseSgrRawColor(i, count)
                    if (packed != -1L) {
                        screenBuffer.setUnderlineColorRaw(packed.toInt())
                        i += (packed ushr 32).toInt()
                    }
                }
                59 -> screenBuffer.setUnderlineColorRaw(TerminalColor.RAW_COLOR_DEFAULT)
            }
            i++
        }
    }

    private fun parseSgrRawColor(
        i: Int,
        count: Int,
    ): Long {
        val subCount = subParamCounts[i]
        if (subCount > 0) {
            val base = i * 8
            val kind = subParamValues[base]
            if (kind == 5 && subCount >= 2) {
                val colorCode = subParamValues[base + 1].coerceAtLeast(0)
                val raw = 0x0200_0000 or (colorCode and 0xFF)
                return raw.toLong() and 0xFFFF_FFFFL
            }
            if (kind == 2) {
                val r: Int
                val g: Int
                val b: Int
                if (subCount >= 5) {
                    r = subParamValues[base + 2]
                    g = subParamValues[base + 3]
                    b = subParamValues[base + 4]
                } else if (subCount == 4) {
                    r = subParamValues[base + 1]
                    g = subParamValues[base + 2]
                    b = subParamValues[base + 3]
                } else {
                    return -1L
                }
                val raw = (r.coerceIn(0, 255) shl 16) or
                    (g.coerceIn(0, 255) shl 8) or
                    b.coerceIn(0, 255)
                return raw.toLong() and 0xFFFF_FFFFL
            }
            return -1L
        }
        if (i + 2 < count && paramValues[i + 1] == 5) {
            val colorCode = paramValues[i + 2]
            val raw = if (colorCode < 16) {
                0x0100_0000 or (colorCode and 0xFF)
            } else {
                0x0200_0000 or (colorCode and 0xFF)
            }
            return (2L shl 32) or (raw.toLong() and 0xFFFF_FFFFL)
        }
        if (i + 4 < count && paramValues[i + 1] == 2) {
            val r = paramValues[i + 2] and 0xFF
            val g = paramValues[i + 3] and 0xFF
            val b = paramValues[i + 4] and 0xFF
            val raw = (r shl 16) or (g shl 8) or b
            return (4L shl 32) or (raw.toLong() and 0xFFFF_FFFFL)
        }
        return -1L
    }

    private fun setMode(count: Int) {
        val isPrivate = csiRawLen > 0 && csiFirstChar == '?'

        if (isPrivate) {
            for (i in 0 until count) {
                when (val mode = paramValues[i]) {
                    1 -> {
                        log("DECCKM", "Enabled")
                        terminalEmulator.applicationCursorKeysEnabled = true
                    }
                    3 -> log("DECCOLM", "132 column mode ignored")
                    4 -> log("DECSCLM", "Smooth scroll mode ignored")
                    5 -> {
                        log("DECSCNM", "Enabled (Reverse Video)")
                        terminalEmulator.invertScreenColors = true
                    }
                    6 -> {
                        log("DECOM", "Enabled (Origin Mode)")
                        terminalEmulator.originModeEnabled = true
                        screenBuffer.setCursorPosition(0, 0, true)
                    }
                    7 -> {
                        log("DECAWM", "Enabled (Auto Wrap)")
                        screenBuffer.setAutoWrapMode(true)
                    }
                    12 -> {
                        log("CursorBlinking", "Enabled")
                        terminalEmulator.cursorBlinking = true
                        terminalEmulator.cursorBlinkingOverride = true
                    }
                    25 -> {
                        log("DECTCEM", "Show Cursor")
                        screenBuffer.cursorVisible = true
                    }
                    47, 1047, 1049 -> {
                        log("Screen", "Use Alternate Buffer ($mode)")
                        screenBuffer.useAlternateScreen()
                    }
                    1000 -> {
                        if (terminalEmulator.config.mouseTrackingEnabled) {
                            log("MouseTracking", "Click (1000)")
                            terminalEmulator.mouseTrackingMode = MouseTrackingMode.Click
                        }
                    }
                    1002 -> {
                        if (terminalEmulator.config.mouseTrackingEnabled) {
                            log("MouseTracking", "CellMotion (1002)")
                            terminalEmulator.mouseTrackingMode = MouseTrackingMode.CellMotion
                        }
                    }
                    1003 -> {
                        if (terminalEmulator.config.mouseTrackingEnabled) {
                            log("MouseTracking", "AllMotion (1003)")
                            terminalEmulator.mouseTrackingMode = MouseTrackingMode.AllMotion
                        }
                    }
                    1004 -> {
                        log("FocusReporting", "Enabled (1004)")
                        terminalEmulator.focusReportingEnabled = true
                    }
                    1006 -> {
                        if (terminalEmulator.config.mouseTrackingEnabled) {
                            log("MouseTracking", "SGR Format (1006)")
                            terminalEmulator.sgrMouseModeEnabled = true
                            terminalEmulator.sgrPixelsMouseModeEnabled = false
                        }
                    }
                    1016 -> {
                        if (terminalEmulator.config.mouseTrackingEnabled) {
                            log("MouseTracking", "SGR Pixels Format (1016)")
                            terminalEmulator.sgrPixelsMouseModeEnabled = true
                            terminalEmulator.sgrMouseModeEnabled = false
                        }
                    }
                    2004 -> {
                        log("BracketedPaste", "Enabled")
                        terminalEmulator.bracketedPasteModeEnabled = true
                    }
                    2026 -> {
                        log("SynchronizedOutput", "Enabled (2026)")
                        terminalEmulator.synchronizedOutputEnabled = true
                    }
                    2027 -> {
                        log("GraphemeClustering", "Enabled (2027)")
                        screenBuffer.setGraphemeClusteringEnabled(true)
                    }
                    2031 -> {
                        log("ThemeReporting", "Enabled (2031)")
                        terminalEmulator.themeReportingEnabled = true
                    }
                    2033 -> {
                        log("VisibilityReporting", "Enabled (2033)")
                        terminalEmulator.visibilityReportingEnabled = true
                        terminalEmulator.sendVisibilityReport()
                    }
                    2048 -> {
                        log("InBandResize", "Enabled (2048)")
                        terminalEmulator.inBandResizeEnabled = true
                        terminalEmulator.sendInBandResizeReport()
                    }
                    else -> log("UNKNOWN_DEC_SET") { "mode=$mode" }
                }
            }
        } else {
            for (i in 0 until count) {
                when (val mode = paramValues[i]) {
                    4 -> log("IRM", "Insert Mode")
                    20 -> log("LNM", "Line Feed/New Line Mode")
                    else -> log("UNKNOWN_ANSI_SET") { "mode=$mode" }
                }
            }
        }
    }

    private fun resetMode(count: Int) {
        val isPrivate = csiRawLen > 0 && csiFirstChar == '?'

        if (isPrivate) {
            for (i in 0 until count) {
                when (val mode = paramValues[i]) {
                    1 -> {
                        log("DECCKM", "Disabled")
                        terminalEmulator.applicationCursorKeysEnabled = false
                    }
                    3 -> log("DECCOLM", "80 column mode ignored")
                    4 -> log("DECSCLM", "Jump scroll mode ignored")
                    5 -> {
                        log("DECSCNM", "Disabled (Normal Video)")
                        terminalEmulator.invertScreenColors = false
                    }
                    6 -> {
                        log("DECOM", "Disabled (Absolute Origin)")
                        terminalEmulator.originModeEnabled = false
                        screenBuffer.setCursorPosition(0, 0, false)
                    }
                    7 -> {
                        log("DECAWM", "Disabled (No Auto Wrap)")
                        screenBuffer.setAutoWrapMode(false)
                    }
                    12 -> {
                        log("CursorBlinking", "Disabled")
                        terminalEmulator.cursorBlinking = false
                        terminalEmulator.cursorBlinkingOverride = false
                    }
                    25 -> {
                        log("DECTCEM", "Hide Cursor")
                        screenBuffer.cursorVisible = false
                    }
                    47, 1047, 1049 -> {
                        log("Screen", "Use Primary Buffer ($mode)")
                        screenBuffer.usePrimaryScreen()
                    }
                    1000, 1002, 1003 -> {
                        log("MouseTracking", "Disabled")
                        terminalEmulator.mouseTrackingMode = MouseTrackingMode.None
                    }
                    1004 -> {
                        log("FocusReporting", "Disabled (1004)")
                        terminalEmulator.focusReportingEnabled = false
                    }
                    1006 -> {
                        log("MouseTracking", "SGR Format Disabled (1006)")
                        terminalEmulator.sgrMouseModeEnabled = false
                    }
                    1016 -> {
                        log("MouseTracking", "SGR Pixels Format Disabled (1016)")
                        terminalEmulator.sgrPixelsMouseModeEnabled = false
                    }
                    2004 -> {
                        log("BracketedPaste", "Disabled")
                        terminalEmulator.bracketedPasteModeEnabled = false
                    }
                    2026 -> {
                        log("SynchronizedOutput", "Disabled (2026)")
                        terminalEmulator.synchronizedOutputEnabled = false
                    }
                    2027 -> {
                        log("GraphemeClustering", "Disabled (2027)")
                        screenBuffer.setGraphemeClusteringEnabled(false)
                    }
                    2031 -> {
                        log("ThemeReporting", "Disabled (2031)")
                        terminalEmulator.themeReportingEnabled = false
                    }
                    2033 -> {
                        log("VisibilityReporting", "Disabled (2033)")
                        terminalEmulator.visibilityReportingEnabled = false
                    }
                    2048 -> {
                        log("InBandResize", "Disabled (2048)")
                        terminalEmulator.inBandResizeEnabled = false
                    }
                    else -> log("UNKNOWN_DEC_RESET") { "mode=$mode" }
                }
            }
        } else {
            for (i in 0 until count) {
                when (val mode = paramValues[i]) {
                    4 -> log("IRM", "Replace Mode")
                    20 -> log("LNM", "Normal Line Feed")
                    else -> log("UNKNOWN_ANSI_RESET") { "mode=$mode" }
                }
            }
        }
    }
}
