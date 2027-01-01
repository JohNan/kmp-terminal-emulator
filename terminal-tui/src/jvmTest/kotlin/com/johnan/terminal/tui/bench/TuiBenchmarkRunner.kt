package com.johnan.terminal.tui.bench

import com.johnan.terminal.core.TerminalConfig
import com.johnan.terminal.core.TerminalEmulator
import com.johnan.terminal.core.TerminalScreenState
import com.johnan.terminal.tui.TuiAnsiRenderer
import com.johnan.terminal.tui.TuiCellStyle
import com.johnan.terminal.tui.TuiSurface
import java.util.Locale

/**
 * Result of a single `terminal-tui` microbenchmark workload.
 */
data class TuiBenchResult(
    val name: String,
    val medianUs: Double,
    val p95Us: Double,
    val summary: String,
    val blackhole: Long,
)

/**
 * Reproducible JVM microbenchmark suite for `terminal-tui` screen blitting,
 * full ANSI rendering, and differential ANSI rendering.
 */
object TuiBenchmarks {
    const val ROWS = 48
    const val COLS = 160

    fun runAll(quick: Boolean = false): List<TuiBenchResult> {
        val state = buildPopulatedScreenState()
        return listOf(
            benchBlitScreen(state, quick),
            benchRenderFull(state, quick),
            benchRenderDiff5Pct(state, quick),
        )
    }

    private fun benchBlitScreen(state: TerminalScreenState, quick: Boolean): TuiBenchResult {
        val surface = TuiSurface(ROWS, COLS)
        val warmup = if (quick) 10 else 40
        val measured = if (quick) 40 else 200
        var sink = 0L

        val samplesUs = measureRunsUs(warmup, measured) {
            surface.blitScreenState(state, 0, 0, ROWS, COLS)
            val checksum = surface.getCodepoint(0, 0).toLong() +
                surface.getFgRgb(ROWS - 1, COLS - 1).toLong() +
                surface.cursorCol.toLong()
            sink = sink xor (checksum + 1L)
        }

        val medianUs = percentile(samplesUs, 0.50)
        val p95Us = percentile(samplesUs, 0.95)
        val fps = 1_000_000.0 / medianUs.coerceAtLeast(1e-3)
        val summary = String.format(
            Locale.US,
            "%.1f us/frame (p95=%.1f us, %.0f FPS)",
            medianUs,
            p95Us,
            fps,
        )
        return TuiBenchResult("tui/blit-screen-48x160", medianUs, p95Us, summary, sink or 1L)
    }

    private fun benchRenderFull(state: TerminalScreenState, quick: Boolean): TuiBenchResult {
        val surface = TuiSurface(ROWS, COLS)
        surface.blitScreenState(state, 0, 0, ROWS, COLS)
        val renderer = TuiAnsiRenderer()
        val warmup = if (quick) 10 else 30
        val measured = if (quick) 30 else 150
        var sink = 0L

        val samplesUs = measureRunsUs(warmup, measured) {
            val out = renderer.render(surface, forceFullRedraw = true)
            val checksum = out.length.toLong() + out[out.length - 1].code.toLong()
            sink = sink xor checksum
        }

        val medianUs = percentile(samplesUs, 0.50)
        val p95Us = percentile(samplesUs, 0.95)
        val fps = 1_000_000.0 / medianUs.coerceAtLeast(1e-3)
        val summary = String.format(
            Locale.US,
            "%.1f us/frame (p95=%.1f us, %.0f FPS)",
            medianUs,
            p95Us,
            fps,
        )
        return TuiBenchResult("tui/render-full-48x160", medianUs, p95Us, summary, sink or 1L)
    }

    private fun benchRenderDiff5Pct(state: TerminalScreenState, quick: Boolean): TuiBenchResult {
        val surfaceA = TuiSurface(ROWS, COLS)
        surfaceA.blitScreenState(state, 0, 0, ROWS, COLS)
        val surfaceB = TuiSurface(ROWS, COLS)
        surfaceB.copyFrom(surfaceA)
        mutateSurface5Pct(surfaceB)

        val renderer = TuiAnsiRenderer()
        renderer.render(surfaceA, forceFullRedraw = true)

        val warmup = if (quick) 10 else 40
        val measured = if (quick) 40 else 200
        var toggle = false
        var sink = 0L

        val samplesUs = measureRunsUs(warmup, measured) {
            toggle = !toggle
            val target = if (toggle) surfaceB else surfaceA
            val out = renderer.render(target, forceFullRedraw = false)
            sink = sink xor (out.length.toLong() + 1L)
        }

        val medianUs = percentile(samplesUs, 0.50)
        val p95Us = percentile(samplesUs, 0.95)
        val fps = 1_000_000.0 / medianUs.coerceAtLeast(1e-3)
        val summary = String.format(
            Locale.US,
            "%.1f us/frame (p95=%.1f us, %.0f FPS)",
            medianUs,
            p95Us,
            fps,
        )
        return TuiBenchResult("tui/render-diff-5pct-48x160", medianUs, p95Us, summary, sink or 1L)
    }

    private fun buildPopulatedScreenState(): TerminalScreenState {
        val emulator = TerminalEmulator(
            TerminalConfig(
                initialRows = ROWS,
                initialCols = COLS,
                maxScrollback = 100,
            ),
        )
        val sb = StringBuilder(ROWS * COLS * 4)
        for (r in 0 until ROWS) {
            if (r > 0) {
                sb.append("\r\n")
            }
            var c = 0
            while (c < COLS) {
                val seg = (r + c / 20) % 4
                val segLen = minOf(20, COLS - c)
                when (seg) {
                    0 -> {
                        val fg = 31 + ((r + c) % 7)
                        val bg = 40 + (r % 8)
                        sb.append("\u001B[1;").append(fg).append(';').append(bg).append('m')
                    }
                    1 -> {
                        val fg256 = 16 + ((r * 7 + c) % 216)
                        sb.append("\u001B[3;38;5;").append(fg256).append('m')
                    }
                    2 -> {
                        val rr = (r * 37 + c) and 0xFF
                        val gg = (r * 19 + c * 3) and 0xFF
                        val bb = (r * 53 + c * 5) and 0xFF
                        sb.append("\u001B[4;38;2;").append(rr).append(';').append(gg).append(';').append(bb).append('m')
                    }
                    else -> {
                        val rr = (255 - r * 4) and 0xFF
                        val gg = (80 + c) and 0xFF
                        val bb = (140 + r * 2) and 0xFF
                        sb.append("\u001B[0;1;3;4;48;2;").append(rr).append(';').append(gg).append(';').append(bb)
                            .append('m')
                    }
                }
                for (i in 0 until segLen) {
                    sb.append(('A'.code + ((r + c + i) % 26)).toChar())
                }
                sb.append("\u001B[0m")
                c += segLen
            }
        }
        emulator.processOutputSync(sb.toString())
        return emulator.screenState.value
    }

    private fun mutateSurface5Pct(surface: TuiSurface) {
        val mutatedRowA = 10
        val mutatedRowB = 34
        for (c in 0 until COLS) {
            surface.setCell(
                row = mutatedRowA,
                col = c,
                char = ('0'.code + (c % 10)).toChar(),
                fgRgb = 0xFFAA33,
                bgRgb = 0x1E293B,
                style = TuiCellStyle.BOLD or TuiCellStyle.UNDERLINE,
            )
            surface.setCell(
                row = mutatedRowB,
                col = c,
                char = ('a'.code + (c % 26)).toChar(),
                fgRgb = 0x38BDF8,
                bgRgb = 0x0F172A,
                style = TuiCellStyle.ITALIC,
            )
        }

        // 60 scattered cells outside the two full mutated rows (320 + 60 = 380 / 7680 ~= 4.95%)
        var updated = 0
        var step = 0
        while (updated < 60) {
            val r = (step * 7 + 3) % ROWS
            val c = (step * 29 + 11) % COLS
            step++
            if (r == mutatedRowA || r == mutatedRowB) continue
            surface.setCell(
                row = r,
                col = c,
                char = ('!'.code + (updated % 14)).toChar(),
                fgRgb = 0xF472B6 xor (updated * 0x010203 and 0x00FFFFFF),
                bgRgb = 0x111827,
                style = if (updated % 2 == 0) TuiCellStyle.BOLD else TuiCellStyle.ITALIC or TuiCellStyle.UNDERLINE,
            )
            updated++
        }
    }

    private inline fun measureRunsUs(warmup: Int, measured: Int, block: () -> Unit): DoubleArray {
        repeat(warmup) { block() }
        val samples = DoubleArray(measured)
        for (i in 0 until measured) {
            val startNs = System.nanoTime()
            block()
            val elapsedNs = System.nanoTime() - startNs
            samples[i] = elapsedNs / 1000.0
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
    val results = TuiBenchmarks.runAll(quick = quick)

    if (asJson) {
        val sb = StringBuilder()
        sb.append("[\n")
        for (i in results.indices) {
            val r = results[i]
            val comma = if (i + 1 < results.size) "," else ""
            sb.append(
                String.format(
                    Locale.US,
                    "  {\"name\":\"%s\",\"medianUs\":%.4f,\"p95Us\":%.4f,\"summary\":\"%s\",\"blackhole\":%d}%s\n",
                    escapeJson(r.name),
                    r.medianUs,
                    r.p95Us,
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

    println("terminal-tui microbenchmarks (${if (quick) "quick" else "standard"})")
    println(String.format(Locale.US, "%-36s %10s %10s  %s", "Benchmark", "Median us", "P95 us", "Summary"))
    println("-".repeat(96))
    for (r in results) {
        println(
            String.format(
                Locale.US,
                "%-36s %10.2f %10.2f  %s",
                r.name,
                r.medianUs,
                r.p95Us,
                r.summary,
            ),
        )
    }
}

private fun escapeJson(value: String): String =
    value.replace("\\", "\\\\").replace("\"", "\\\"")
