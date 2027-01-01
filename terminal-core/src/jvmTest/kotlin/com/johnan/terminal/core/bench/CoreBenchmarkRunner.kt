package com.johnan.terminal.core.bench

import com.johnan.terminal.core.Base64Codec
import com.johnan.terminal.core.PngDecoder
import com.johnan.terminal.core.ScreenBuffer
import com.johnan.terminal.core.TerminalCell
import com.johnan.terminal.core.TerminalEmulator
import com.johnan.terminal.core.TerminalPalette
import com.johnan.terminal.core.TerminalSelection
import com.johnan.terminal.core.terminalConfig
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.lang.ref.Reference
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.Deflater
import kotlin.math.abs

/**
 * Result of a single `terminal-core` microbenchmark workload.
 */
data class CoreBenchResult(
    val name: String,
    val medianMs: Double,
    val p95Ms: Double,
    val summary: String,
    val blackhole: Long,
)

/**
 * Reproducible JVM microbenchmark suite for `terminal-core` parser throughput, resize reflow,
 * zero-allocation grid packing, and compact SoA scrollback memory consumption.
 */
object CoreBenchmarks {
    private const val CHUNK_BYTES = 8192

    fun runAll(quick: Boolean = false): List<CoreBenchResult> = listOf(
        benchAsciiDense(quick),
        benchSgrTruecolor(quick),
        benchUnicodeGrapheme(quick),
        benchScrollingFullscreen(quick),
        benchResizeReflow(quick),
        benchPackGrid(quick),
        benchScrollbackMemory(quick),
        benchKittyPngDecode(quick),
        benchSelectionExtract(quick),
        benchUrlScan(quick),
    )

    private fun benchAsciiDense(quick: Boolean): CoreBenchResult {
        val totalBytes = if (quick) 256 * 1024 else 2 * 1024 * 1024
        val line = "0123456789abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ!@#$%^&*()-_=+\r\n"
        val chunks = buildChunkedPayload(line.encodeToByteArray(), totalBytes)
        val config = terminalConfig {
            initialRows = 24
            initialCols = 80
            maxScrollback = 10_000
        }
        val warmup = if (quick) 1 else 2
        val measured = if (quick) 2 else 5
        var sink = 0L

        val samplesMs = measureRuns(warmup, measured) {
            val emulator = TerminalEmulator(config).apply { headlessMode = true }
            for (i in chunks.indices) {
                val chunk = chunks[i]
                emulator.processOutputSync(chunk, chunk.size)
            }
            val sb = emulator.getScreenBuffer()
            sink = sink xor (
                sb.cursorRow.toLong() +
                    sb.scrollbackSize.toLong() * 31L +
                    sb.getCell(0, 0).codepoint.toLong() +
                    1L
            )
        }

        val medianMs = percentile(samplesMs, 0.50)
        val p95Ms = percentile(samplesMs, 0.95)
        val mb = totalBytes / (1024.0 * 1024.0)
        val mbPerSec = mb / (medianMs.coerceAtLeast(1e-6) / 1000.0)
        val summary = String.format(
            Locale.US,
            "%.1f MB/s (median=%.2f ms, p95=%.2f ms, %.2f MB)",
            mbPerSec,
            medianMs,
            p95Ms,
            mb,
        )
        return CoreBenchResult("vtebench/ascii-dense", medianMs, p95Ms, summary, sink or 1L)
    }

    private fun benchSgrTruecolor(quick: Boolean): CoreBenchResult {
        val totalBytes = if (quick) 256 * 1024 else 2 * 1024 * 1024
        val builder = StringBuilder(4096)
        for (i in 0 until 32) {
            val r = (i * 37) and 0xFF
            val g = (i * 73) and 0xFF
            val b = (i * 109) and 0xFF
            val br = (255 - r) and 0xFF
            val bg = (255 - g) and 0xFF
            val bb = (255 - b) and 0xFF
            builder.append("\u001B[1;38;2;").append(r).append(';').append(g).append(';').append(b)
            builder.append(";48;2;").append(br).append(';').append(bg).append(';').append(bb).append('m')
            builder.append("SGR-TrueColor-Run-").append(i % 10)
            if (i % 4 == 3) {
                builder.append("\u001B[0m\r\n")
            }
        }
        val chunks = buildChunkedPayload(builder.toString().encodeToByteArray(), totalBytes)
        val config = terminalConfig {
            initialRows = 24
            initialCols = 80
            maxScrollback = 10_000
        }
        val warmup = if (quick) 1 else 2
        val measured = if (quick) 2 else 5
        var sink = 0L

        val samplesMs = measureRuns(warmup, measured) {
            val emulator = TerminalEmulator(config).apply { headlessMode = true }
            for (i in chunks.indices) {
                val chunk = chunks[i]
                emulator.processOutputSync(chunk, chunk.size)
            }
            val sb = emulator.getScreenBuffer()
            sink = sink xor (
                sb.cursorCol.toLong() +
                    sb.scrollbackSize.toLong() * 17L +
                    sb.getCell(0, 0).codepoint.toLong() +
                    1L
            )
        }

        val medianMs = percentile(samplesMs, 0.50)
        val p95Ms = percentile(samplesMs, 0.95)
        val mb = totalBytes / (1024.0 * 1024.0)
        val mbPerSec = mb / (medianMs.coerceAtLeast(1e-6) / 1000.0)
        val summary = String.format(
            Locale.US,
            "%.1f MB/s (median=%.2f ms, p95=%.2f ms, %.2f MB)",
            mbPerSec,
            medianMs,
            p95Ms,
            mb,
        )
        return CoreBenchResult("vtebench/sgr-truecolor", medianMs, p95Ms, summary, sink or 1L)
    }

    private fun benchUnicodeGrapheme(quick: Boolean): CoreBenchResult {
        val totalBytes = if (quick) 128 * 1024 else 1024 * 1024
        val pattern = "漢字テスト cafe\u0301 " +
            "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67 " +
            "\uD83D\uDC4D\uD83C\uDFFD 日本語\r\n"
        val chunks = buildChunkedPayload(pattern.encodeToByteArray(), totalBytes)
        val config = terminalConfig {
            initialRows = 24
            initialCols = 80
            maxScrollback = 10_000
            graphemeClusteringDefault = true
        }
        val warmup = if (quick) 1 else 2
        val measured = if (quick) 2 else 5
        var sink = 0L

        val samplesMs = measureRuns(warmup, measured) {
            val emulator = TerminalEmulator(config).apply { headlessMode = true }
            for (i in chunks.indices) {
                val chunk = chunks[i]
                emulator.processOutputSync(chunk, chunk.size)
            }
            val sb = emulator.getScreenBuffer()
            sink = sink xor (
                sb.scrollbackSize.toLong() * 13L +
                    sb.getCell(0, 0).codepoint.toLong() +
                    1L
            )
        }

        val medianMs = percentile(samplesMs, 0.50)
        val p95Ms = percentile(samplesMs, 0.95)
        val mb = totalBytes / (1024.0 * 1024.0)
        val mbPerSec = mb / (medianMs.coerceAtLeast(1e-6) / 1000.0)
        val summary = String.format(
            Locale.US,
            "%.1f MB/s (median=%.2f ms, p95=%.2f ms, %.2f MB)",
            mbPerSec,
            medianMs,
            p95Ms,
            mb,
        )
        return CoreBenchResult("vtebench/unicode-grapheme", medianMs, p95Ms, summary, sink or 1L)
    }

    private fun benchScrollingFullscreen(quick: Boolean): CoreBenchResult {
        val totalBytes = if (quick) 128 * 1024 else 1024 * 1024
        val frameBuilder = StringBuilder(2048)
        frameBuilder.append("\u001B[2;23r")
        for (row in 2..23) {
            val fg = 30 + (row % 8)
            frameBuilder.append("\u001B[").append(row).append(";1H\u001B[K")
            frameBuilder.append("\u001B[1;").append(fg).append('m')
            frameBuilder.append("PID ").append(1000 + row)
            frameBuilder.append("  user   20   0  412M  64M S  4.2  0.5  0:12.34 kmp-worker\u001B[0m")
        }
        frameBuilder.append("\u001B[23;1H\r\n")
        val chunks = buildChunkedPayload(frameBuilder.toString().encodeToByteArray(), totalBytes)
        val config = terminalConfig {
            initialRows = 24
            initialCols = 80
            maxScrollback = 10_000
        }
        val warmup = if (quick) 1 else 2
        val measured = if (quick) 2 else 5
        var sink = 0L

        val samplesMs = measureRuns(warmup, measured) {
            val emulator = TerminalEmulator(config).apply { headlessMode = true }
            for (i in chunks.indices) {
                val chunk = chunks[i]
                emulator.processOutputSync(chunk, chunk.size)
            }
            val sb = emulator.getScreenBuffer()
            sink = sink xor (
                sb.cursorRow.toLong() * 7L +
                    sb.scrollTop.toLong() +
                    sb.getCell(2, 0).codepoint.toLong() +
                    1L
            )
        }

        val medianMs = percentile(samplesMs, 0.50)
        val p95Ms = percentile(samplesMs, 0.95)
        val mb = totalBytes / (1024.0 * 1024.0)
        val mbPerSec = mb / (medianMs.coerceAtLeast(1e-6) / 1000.0)
        val summary = String.format(
            Locale.US,
            "%.1f MB/s (median=%.2f ms, p95=%.2f ms, %.2f MB)",
            mbPerSec,
            medianMs,
            p95Ms,
            mb,
        )
        return CoreBenchResult("vtebench/scrolling-fullscreen", medianMs, p95Ms, summary, sink or 1L)
    }

    private fun benchResizeReflow(quick: Boolean): CoreBenchResult {
        val lineCount = if (quick) 500 else 5_000
        val emulator = TerminalEmulator(
            terminalConfig {
                initialRows = 40
                initialCols = 120
                maxScrollback = 10_000
            },
        ).apply { headlessMode = true }

        val longText = "W".repeat(150)
        val shortText = "short line ok"
        val payload = StringBuilder(lineCount * 100)
        for (i in 0 until lineCount) {
            if (i % 2 == 0) {
                payload.append(longText)
            } else {
                payload.append(shortText)
            }
            if (i + 1 < lineCount) {
                payload.append("\r\n")
            }
        }
        emulator.processOutputSync(payload.toString())

        val warmup = if (quick) 1 else 3
        val measured = if (quick) 3 else 8
        var sink = 0L

        val samplesMs = measureRuns(warmup, measured) {
            val r1 = emulator.resizeSync(40, 80)
            val r2 = emulator.resizeSync(40, 120)
            val sb = emulator.getScreenBuffer()
            sink = sink xor (
                (if (r1) 1L else 0L) +
                    (if (r2) 2L else 0L) +
                    sb.cursorRow.toLong() +
                    sb.scrollbackSize.toLong()
            )
        }

        val medianMs = percentile(samplesMs, 0.50)
        val p95Ms = percentile(samplesMs, 0.95)
        val summary = String.format(
            Locale.US,
            "median=%.2f ms/round-trip, p95=%.2f ms/round-trip (%d lines)",
            medianMs,
            p95Ms,
            lineCount,
        )
        return CoreBenchResult("core/resize-reflow-5k", medianMs, p95Ms, summary, sink or 1L)
    }

    private fun benchPackGrid(quick: Boolean): CoreBenchResult {
        val rows = 48
        val cols = 160
        val emulator = TerminalEmulator(
            terminalConfig {
                initialRows = rows
                initialCols = cols
                maxScrollback = 1000
            },
        ).apply { headlessMode = true }

        val sb = StringBuilder(rows * cols * 2)
        for (r in 0 until rows) {
            val fg = 31 + (r % 7)
            val bg = 40 + ((r / 2) % 7)
            sb.append("\u001B[1;3;4;").append(fg).append(';').append(bg).append('m')
            for (c in 0 until cols) {
                sb.append(('A'.code + ((r + c) % 26)).toChar())
            }
            sb.append("\u001B[0m")
            if (r + 1 < rows) {
                sb.append("\r\n")
            }
        }
        emulator.processOutputSync(sb.toString())

        val outBuffer = IntArray(rows * cols * TerminalEmulator.PACKED_CELL_INTS)
        val warmup = if (quick) 10 else 30
        val measured = if (quick) 50 else 300
        var sink = 0L

        val samplesMs = measureRuns(warmup, measured) {
            val written = emulator.packGridToBuffer(outBuffer, TerminalPalette.DEFAULT, true)
            sink = sink xor (written.toLong() + outBuffer[0].toLong() + outBuffer[outBuffer.size - 1].toLong())
        }

        val medianMs = percentile(samplesMs, 0.50)
        val p95Ms = percentile(samplesMs, 0.95)
        val medianUs = medianMs * 1000.0
        val fps = 1000.0 / medianMs.coerceAtLeast(1e-6)
        val summary = String.format(
            Locale.US,
            "%.1f us/frame (p95=%.1f us, %.0f FPS)",
            medianUs,
            p95Ms * 1000.0,
            fps,
        )
        return CoreBenchResult("core/pack-grid-48x160", medianMs, p95Ms, summary, sink or 1L)
    }

    private fun benchScrollbackMemory(quick: Boolean): CoreBenchResult {
        val targetRows = if (quick) 1_000 else 10_000
        val visibleRows = 24
        val cols = 80

        val linePayload = buildColoredScrollbackPayload(targetRows + visibleRows, cols)
        val beforeHeap = settledUsedHeapBytes()

        val startNs = System.nanoTime()
        val emulator = TerminalEmulator(
            terminalConfig {
                initialRows = visibleRows
                initialCols = cols
                maxScrollback = targetRows
            },
        ).apply { headlessMode = true }
        emulator.processOutputSync(linePayload)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0

        val afterHeap = settledUsedHeapBytes()
        val screenBuffer = emulator.getScreenBuffer()
        val rowCount = screenBuffer.scrollbackSize
        var soaPayloadBytes = 0L
        var sink = rowCount.toLong()

        for (i in 0 until rowCount) {
            val row = screenBuffer.getScrollbackTerminalRow(i)
            soaPayloadBytes += 16L * row.cols
            val sideTables = (if (row.underlineColors != null) 1L else 0L) +
                (if (row.kittyPlaceholderInfos != null) 1L else 0L) +
                (if (row.hyperlinks != null) 1L else 0L) +
                (if (row.extraClusters != null) 1L else 0L)
            soaPayloadBytes += sideTables * 32L
            sink = sink xor row.codepoints[0].toLong()
        }
        Reference.reachabilityFence(emulator)

        val heapDeltaBytes = maxOf(0L, afterHeap - beforeHeap)
        val heapMb = heapDeltaBytes / (1024.0 * 1024.0)
        val heapBytesPerRow = if (rowCount > 0) heapDeltaBytes.toDouble() / rowCount else 0.0
        val soaMb = soaPayloadBytes / (1024.0 * 1024.0)
        val soaBytesPerRow = if (rowCount > 0) soaPayloadBytes.toDouble() / rowCount else 0.0

        val summary = String.format(
            Locale.US,
            "heap=%.2f MB (%.0f B/row), soa=%.2f MB (%.0f B/row) [%d rows]",
            heapMb,
            heapBytesPerRow,
            soaMb,
            soaBytesPerRow,
            rowCount,
        )
        return CoreBenchResult(
            name = "core/scrollback-memory-10k",
            medianMs = elapsedMs,
            p95Ms = elapsedMs,
            summary = summary,
            blackhole = sink or 1L,
        )
    }

    private fun benchKittyPngDecode(quick: Boolean): CoreBenchResult {
        val size = if (quick) 64 else 256
        val pngBytes = buildSyntheticRgbaPng(size)
        val b64 = Base64Codec.encode(pngBytes)
        val warmup = if (quick) 2 else 5
        val measured = if (quick) 5 else 15
        var sink = 0L

        val samplesMs = measureRuns(warmup, measured) {
            val raw = Base64Codec.decode(b64)
            val decoded = PngDecoder.decode(raw)
            sink = sink xor (
                decoded.width.toLong() * 31L +
                    decoded.height.toLong() * 17L +
                    decoded.rgbaBytes[0].toLong() +
                    decoded.rgbaBytes[decoded.rgbaBytes.size - 1].toLong()
            )
        }

        val medianMs = percentile(samplesMs, 0.50)
        val p95Ms = percentile(samplesMs, 0.95)
        val summary = String.format(
            Locale.US,
            "%.2f ms/img (p95=%.2f ms, %dx%d RGBA)",
            medianMs,
            p95Ms,
            size,
            size,
        )
        return CoreBenchResult("core/kitty-png-decode", medianMs, p95Ms, summary, sink or 1L)
    }

    private fun benchSelectionExtract(quick: Boolean): CoreBenchResult {
        val targetRows = if (quick) 1_000 else 10_000
        val visibleRows = 24
        val cols = 80
        val totalLines = targetRows + visibleRows
        val payload = StringBuilder(totalLines * 60)
        for (i in 0 until totalLines) {
            payload.append("Line-")
            payload.append(i.toString().padStart(5, '0'))
            payload.append(" benchmark scrollback extraction payload line")
            if (i + 1 < totalLines) {
                payload.append("\r\n")
            }
        }

        val emulator = TerminalEmulator(
            terminalConfig {
                initialRows = visibleRows
                initialCols = cols
                maxScrollback = targetRows
            },
        ).apply { headlessMode = true }
        emulator.processOutputSync(payload.toString())

        val sb = emulator.getScreenBuffer()
        val selection = TerminalSelection(
            startRow = sb.scrollbackSize - 10,
            startCol = 4,
            endRow = sb.scrollbackSize - 6,
            endCol = 60,
        )
        val warmup = if (quick) 2 else 10
        val measured = if (quick) 5 else 30
        var sink = 0L

        val samplesMs = measureRuns(warmup, measured) {
            val text = selection.extractText(sb)
            sink = sink xor (
                text.length.toLong() +
                    (if (text.isNotEmpty()) text[0].code.toLong() else 0L)
            )
        }

        val medianMs = percentile(samplesMs, 0.50)
        val p95Ms = percentile(samplesMs, 0.95)
        val summary = String.format(
            Locale.US,
            "%.1f us/extract (p95=%.1f us, %d scrollback rows)",
            medianMs * 1000.0,
            p95Ms * 1000.0,
            sb.scrollbackSize,
        )
        return CoreBenchResult("core/selection-extract-10k", medianMs, p95Ms, summary, sink or 1L)
    }

    private fun benchUrlScan(quick: Boolean): CoreBenchResult {
        val frameCount = 24
        val rows = 48
        val cols = 160
        val frames = Array(frameCount) { f ->
            Array(rows) { r ->
                val line = if (r % 6 == 0) {
                    "See https://github.com/JohNan/kmp-terminal-emulator/pull/132 for details " +
                        "on frame $f row $r (ref=${f * rows + r})"
                } else {
                    "fun process(index: Int): Int { return index * 2 + 1 } // frame $f row $r"
                }
                Array(cols) { c ->
                    TerminalCell.create(char = if (c < line.length) line[c] else ' ')
                }
            }
        }

        val warmup = if (quick) 5 else 30
        val measured = if (quick) 10 else 100
        var frameIdx = 0
        var sink = 0L

        val samplesMs = measureRuns(warmup, measured) {
            val frame = frames[frameIdx]
            frameIdx = (frameIdx + 1) % frameCount
            var totalRanges = 0
            for (r in 0 until rows) {
                totalRanges += ScreenBuffer.getUrlRanges(frame[r]).size
            }
            sink = sink xor (totalRanges.toLong() + frameIdx.toLong())
        }

        val medianMs = percentile(samplesMs, 0.50)
        val p95Ms = percentile(samplesMs, 0.95)
        val summary = String.format(
            Locale.US,
            "%.1f us/frame (p95=%.1f us, 48x160 uncached)",
            medianMs * 1000.0,
            p95Ms * 1000.0,
        )
        return CoreBenchResult("core/url-scan-48x160", medianMs, p95Ms, summary, sink or 1L)
    }

    private fun buildSyntheticRgbaPng(size: Int): ByteArray {
        val rowBytes = size * 4
        val pixels = ByteArray(size * rowBytes)
        for (y in 0 until size) {
            val blockY = (y / 16) and 1
            for (x in 0 until size) {
                val blockX = (x / 16) and 1
                val offset = y * rowBytes + x * 4
                if ((blockX xor blockY) == 0) {
                    pixels[offset] = ((x * 255) / size).toByte()
                    pixels[offset + 1] = ((y * 255) / size).toByte()
                    pixels[offset + 2] = (((x + y) * 127) / size).toByte()
                    pixels[offset + 3] = 0xFF.toByte()
                } else {
                    val lx = x and 15
                    val ly = y and 15
                    pixels[offset] = (lx * 17).toByte()
                    pixels[offset + 1] = (ly * 17).toByte()
                    pixels[offset + 2] = ((lx xor ly) * 17).toByte()
                    pixels[offset + 3] = (0xC0 + ((lx + ly) and 0x3F)).toByte()
                }
            }
        }

        val filtered = ByteArray(size * (1 + rowBytes))
        var dst = 0
        for (y in 0 until size) {
            val filterType = y % 5
            filtered[dst++] = filterType.toByte()
            val rowStart = y * rowBytes
            val prevRowStart = (y - 1) * rowBytes
            for (x in 0 until rowBytes) {
                val raw = pixels[rowStart + x].toInt() and 0xFF
                val a = if (x >= 4) pixels[rowStart + x - 4].toInt() and 0xFF else 0
                val b = if (y > 0) pixels[prevRowStart + x].toInt() and 0xFF else 0
                val c = if (x >= 4 && y > 0) pixels[prevRowStart + x - 4].toInt() and 0xFF else 0
                val filt = when (filterType) {
                    0 -> raw
                    1 -> raw - a
                    2 -> raw - b
                    3 -> raw - ((a + b) / 2)
                    else -> raw - paeth(a, b, c)
                } and 0xFF
                filtered[dst++] = filt.toByte()
            }
        }

        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
        val idat = try {
            deflater.setInput(filtered)
            deflater.finish()
            val compressedOut = ByteArrayOutputStream(filtered.size / 2 + 64)
            val buf = ByteArray(8192)
            while (!deflater.finished()) {
                val n = deflater.deflate(buf)
                if (n > 0) {
                    compressedOut.write(buf, 0, n)
                }
            }
            compressedOut.toByteArray()
        } finally {
            deflater.end()
        }

        val ihdr = ByteArrayOutputStream(13).let { baos ->
            DataOutputStream(baos).use { dos ->
                dos.writeInt(size)
                dos.writeInt(size)
                dos.writeByte(8) // bit depth
                dos.writeByte(6) // color type: RGBA
                dos.writeByte(0) // compression
                dos.writeByte(0) // filter
                dos.writeByte(0) // interlace
            }
            baos.toByteArray()
        }

        val pngOut = ByteArrayOutputStream(idat.size + 128)
        DataOutputStream(pngOut).use { dos ->
            dos.write(
                byteArrayOf(
                    0x89.toByte(),
                    0x50.toByte(),
                    0x4E.toByte(),
                    0x47.toByte(),
                    0x0D.toByte(),
                    0x0A.toByte(),
                    0x1A.toByte(),
                    0x0A.toByte(),
                ),
            )
            writePngChunk(dos, "IHDR", ihdr)
            writePngChunk(dos, "IDAT", idat)
            writePngChunk(dos, "IEND", ByteArray(0))
        }
        return pngOut.toByteArray()
    }

    private fun writePngChunk(out: DataOutputStream, type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        out.writeInt(data.size)
        out.write(typeBytes)
        out.write(data)
        val crc = CRC32()
        crc.update(typeBytes)
        crc.update(data)
        out.writeInt(crc.value.toInt())
    }

    private fun paeth(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = abs(p - a)
        val pb = abs(p - b)
        val pc = abs(p - c)
        return when {
            pa <= pb && pa <= pc -> a
            pb <= pc -> b
            else -> c
        }
    }

    private fun buildColoredScrollbackPayload(totalLines: Int, cols: Int): ByteArray {
        val sb = StringBuilder(totalLines * (cols + 28))
        val textSpan = "0123456789abcdef".repeat(5).substring(0, cols)
        for (i in 0 until totalLines) {
            val r = (i * 19) and 0xFF
            val g = (i * 53) and 0xFF
            val b = (i * 97) and 0xFF
            sb.append("\u001B[38;2;").append(r).append(';').append(g).append(';').append(b).append('m')
            sb.append(textSpan)
            if (i + 1 < totalLines) {
                sb.append("\r\n")
            }
        }
        return sb.toString().encodeToByteArray()
    }

    private fun settledUsedHeapBytes(): Long {
        val runtime = Runtime.getRuntime()
        repeat(2) {
            System.gc()
            try {
                Thread.sleep(20)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        return runtime.totalMemory() - runtime.freeMemory()
    }

    private fun buildChunkedPayload(pattern: ByteArray, totalBytes: Int): List<ByteArray> {
        val full = ByteArray(totalBytes)
        var offset = 0
        while (offset < totalBytes) {
            val copyLen = minOf(pattern.size, totalBytes - offset)
            System.arraycopy(pattern, 0, full, offset, copyLen)
            offset += copyLen
        }
        val chunks = ArrayList<ByteArray>((totalBytes + CHUNK_BYTES - 1) / CHUNK_BYTES)
        var pos = 0
        while (pos < totalBytes) {
            val end = minOf(pos + CHUNK_BYTES, totalBytes)
            chunks.add(full.copyOfRange(pos, end))
            pos = end
        }
        return chunks
    }

    private inline fun measureRuns(warmup: Int, measured: Int, block: () -> Unit): DoubleArray {
        repeat(warmup) { block() }
        val samples = DoubleArray(measured)
        for (i in 0 until measured) {
            val startNs = System.nanoTime()
            block()
            val elapsedNs = System.nanoTime() - startNs
            samples[i] = elapsedNs / 1_000_000.0
        }
        samples.sort()
        return samples
    }

    private fun percentile(sorted: DoubleArray, p: Double): Double {
        if (sorted.isEmpty()) return 0.0
        if (sorted.size == 1) return sorted[0]
        val rank = (p * (sorted.size - 1)).coerceIn(0.0, (sorted.size - 1).toDouble())
        val low = rank.toInt()
        val high = minOf(low + 1, sorted.size - 1)
        val frac = rank - low
        return sorted[low] + (sorted[high] - sorted[low]) * frac
    }
}

fun main(args: Array<String>) {
    val quick = args.contains("--quick")
    val asJson = args.contains("--json")
    val results = CoreBenchmarks.runAll(quick = quick)

    if (asJson) {
        val sb = StringBuilder()
        sb.append("[\n")
        for (i in results.indices) {
            val r = results[i]
            val comma = if (i + 1 < results.size) "," else ""
            sb.append(
                String.format(
                    Locale.US,
                    "  {\"name\":\"%s\",\"medianMs\":%.4f,\"p95Ms\":%.4f,\"summary\":\"%s\",\"blackhole\":%d}%s\n",
                    escapeJson(r.name),
                    r.medianMs,
                    r.p95Ms,
                    escapeJson(r.summary),
                    r.blackhole,
                    comma,
                ),
            )
        }
        sb.append("]")
        println(sb.toString())
        return
    }

    println("terminal-core microbenchmarks (${if (quick) "quick" else "standard"})")
    println(String.format(Locale.US, "%-30s %10s %10s  %s", "Benchmark", "Median ms", "P95 ms", "Summary"))
    println("-".repeat(96))
    for (r in results) {
        println(
            String.format(
                Locale.US,
                "%-30s %10.2f %10.2f  %s",
                r.name,
                r.medianMs,
                r.p95Ms,
                r.summary,
            ),
        )
    }
}

private fun escapeJson(value: String): String =
    value.replace("\\", "\\\\").replace("\"", "\\\"")
