package com.johnan.terminal.core.bench

import com.johnan.terminal.core.TerminalEmulator
import com.johnan.terminal.core.TerminalPalette
import com.johnan.terminal.core.terminalConfig
import java.lang.ref.Reference
import java.util.Locale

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
