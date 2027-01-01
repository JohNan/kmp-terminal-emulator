package com.johnan.terminal.ui.bench

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import com.johnan.terminal.core.TerminalCell
import com.johnan.terminal.core.TerminalColor
import com.johnan.terminal.core.TerminalColorScheme
import com.johnan.terminal.core.TerminalEmulator
import com.johnan.terminal.core.UnderlineStyle
import com.johnan.terminal.core.terminalConfig
import com.johnan.terminal.ui.GlyphStyleFlags
import com.johnan.terminal.ui.RenderBatch
import com.johnan.terminal.ui.TerminalGlyphCache
import com.johnan.terminal.ui.TerminalStyleCache
import com.johnan.terminal.ui.calculateAnsiColors
import com.johnan.terminal.ui.calculateBatches
import com.johnan.terminal.ui.resolveBatchColors
import java.util.Locale

/**
 * Result of a single `terminal-ui` microbenchmark workload.
 */
data class UiBenchResult(
    val name: String,
    val medianUs: Double,
    val p95Us: Double,
    val summary: String,
    val blackhole: Long,
)

/**
 * Reproducible JVM microbenchmark suite for `terminal-ui` draw-loop batching, color resolution,
 * and bounded glyph / style LRU caches.
 */
object UiBenchmarks {
    private const val ROWS = 48
    private const val COLS = 160
    private const val CELLS_PER_FRAME = ROWS * COLS

    fun runAll(quick: Boolean = false): List<UiBenchResult> = listOf(
        benchBatchingSyntax(quick),
        benchBatchingGrapheme(quick),
        benchGlyphCacheSteady(quick),
        benchGlyphCacheClusterStyle(quick),
        benchBatchingTruecolor(quick),
    )

    private fun benchBatchingSyntax(quick: Boolean): UiBenchResult {
        val scheme = TerminalColorScheme.NORD
        val ansiColors = calculateAnsiColors(scheme, isDark = true)
        val baseStyle = TextStyle(color = scheme.foreground, fontSize = 14.sp)
        val bgColor = scheme.background
        val grid = buildSyntaxGrid()
        val sb = StringBuilder(COLS + 16)
        val batches = ArrayList<RenderBatch>(16)

        val warmup = if (quick) 20 else 100
        val measured = if (quick) 60 else 400
        var sink = 0L

        val samplesUs = measureRunsUs(warmup, measured) {
            var frameBatches = 0L
            for (r in 0 until ROWS) {
                batches.clear()
                calculateBatches(grid[r], sb, batches)
                for (i in 0 until batches.size) {
                    val batch = batches[i]
                    resolveBatchColors(
                        batch = batch,
                        ansiColors = ansiColors,
                        baseTextStyle = baseStyle,
                        terminalBackgroundColor = bgColor,
                        colorScheme = scheme,
                        isDark = true,
                    )
                    frameBatches += batch.resolvedFg.value.toLong()
                }
            }
            sink = sink xor (frameBatches + 1L)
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
        return UiBenchResult("ui/batching-syntax-48x160", medianUs, p95Us, summary, sink or 1L)
    }

    private fun benchBatchingGrapheme(quick: Boolean): UiBenchResult {
        val scheme = TerminalColorScheme.DEFAULT
        val ansiColors = calculateAnsiColors(scheme, isDark = true)
        val baseStyle = TextStyle(color = scheme.foreground, fontSize = 14.sp)
        val bgColor = scheme.background
        val grid = buildGraphemeGrid()
        val sb = StringBuilder(COLS + 16)
        val batches = ArrayList<RenderBatch>(32)

        val warmup = if (quick) 20 else 100
        val measured = if (quick) 60 else 400
        var sink = 0L

        val samplesUs = measureRunsUs(warmup, measured) {
            var frameCount = 0L
            for (r in 0 until ROWS) {
                batches.clear()
                calculateBatches(grid[r], sb, batches)
                for (i in 0 until batches.size) {
                    val batch = batches[i]
                    resolveBatchColors(
                        batch = batch,
                        ansiColors = ansiColors,
                        baseTextStyle = baseStyle,
                        terminalBackgroundColor = bgColor,
                        colorScheme = scheme,
                        isDark = true,
                    )
                    frameCount += (batch.clusterGlyphs?.size ?: 0) + 1L
                }
            }
            sink = sink xor frameCount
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
        return UiBenchResult("ui/batching-grapheme-48x160", medianUs, p95Us, summary, sink or 1L)
    }

    private fun benchGlyphCacheSteady(quick: Boolean): UiBenchResult {
        val cache = TerminalGlyphCache<Any>()
        val paletteArgbs = intArrayOf(
            0xFFE0E0E0.toInt(),
            0xFF88C0D0.toInt(),
            0xFFA3BE8C.toInt(),
            0xFFBF616A.toInt(),
            0xFFEBCB8B.toInt(),
            0xFFB48EAD.toInt(),
        )
        val codepoints = IntArray(CELLS_PER_FRAME)
        val argbs = IntArray(CELLS_PER_FRAME)
        val flags = IntArray(CELLS_PER_FRAME)
        val sentinel = Any()

        for (i in 0 until CELLS_PER_FRAME) {
            val cp = 33 + (i % 90)
            val argb = paletteArgbs[(i / 20) % paletteArgbs.size]
            val fl = i and 0x3
            codepoints[i] = cp
            argbs[i] = argb
            flags[i] = fl
            cache.getOrPut(cp, argb, fl) { sentinel }
        }

        val warmup = if (quick) 20 else 100
        val measured = if (quick) 60 else 400
        var sink = 0L

        val samplesUs = measureRunsUs(warmup, measured) {
            var hits = 0L
            for (i in 0 until CELLS_PER_FRAME) {
                val res = cache.getOrPut(codepoints[i], argbs[i], flags[i]) { sentinel }
                hits += res.hashCode().toLong()
            }
            sink = sink xor (hits or 1L)
        }

        val medianUs = percentile(samplesUs, 0.50)
        val p95Us = percentile(samplesUs, 0.95)
        val nsPerOp = (medianUs * 1000.0) / CELLS_PER_FRAME
        val summary = String.format(
            Locale.US,
            "%.1f ns/op, %.1f us/frame (p95=%.1f us)",
            nsPerOp,
            medianUs,
            p95Us,
        )
        return UiBenchResult("ui/glyph-cache-steady-48x160", medianUs, p95Us, summary, sink or 1L)
    }

    private fun benchGlyphCacheClusterStyle(quick: Boolean): UiBenchResult {
        val glyphCache = TerminalGlyphCache<Any>()
        val styleCache = TerminalStyleCache<Any>()
        val clusters = arrayOf(
            "e\u0301",
            "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67",
            "a\u0308",
            "\uD83D\uDC4D\uD83C\uDFFD",
        )
        val paletteArgbs = intArrayOf(
            0xFFE0E0E0.toInt(),
            0xFF81A1C1.toInt(),
            0xFFD08770.toInt(),
            0xFFA3BE8C.toInt(),
        )
        val flagVariants = intArrayOf(
            GlyphStyleFlags.encode(
                bold = false,
                italic = false,
                underlineSingleDefault = false,
                strikethrough = false,
            ),
            GlyphStyleFlags.encode(
                bold = true,
                italic = false,
                underlineSingleDefault = false,
                strikethrough = false,
            ),
            GlyphStyleFlags.encode(
                bold = false,
                italic = true,
                underlineSingleDefault = false,
                strikethrough = false,
            ),
            GlyphStyleFlags.encode(
                bold = true,
                italic = false,
                underlineSingleDefault = true,
                strikethrough = false,
            ),
        )

        val cellClusters = arrayOfNulls<String>(CELLS_PER_FRAME)
        val codepoints = IntArray(CELLS_PER_FRAME)
        val argbs = IntArray(CELLS_PER_FRAME)
        val flags = IntArray(CELLS_PER_FRAME)
        val glyphVal = Any()
        val styleVal = Any()

        for (i in 0 until CELLS_PER_FRAME) {
            val argb = paletteArgbs[(i / 16) % paletteArgbs.size]
            val fl = flagVariants[(i / 8) % flagVariants.size]
            argbs[i] = argb
            flags[i] = fl
            styleCache.getOrPut(argb, fl) { styleVal }
            if (i % 8 == 0) {
                val cl = clusters[(i / 8) % clusters.size]
                cellClusters[i] = cl
                glyphCache.getOrPutCluster(cl, argb, fl) { glyphVal }
            } else {
                val cp = 65 + (i % 26)
                codepoints[i] = cp
                glyphCache.getOrPut(cp, argb, fl) { glyphVal }
            }
        }

        val warmup = if (quick) 20 else 100
        val measured = if (quick) 60 else 400
        var sink = 0L

        val samplesUs = measureRunsUs(warmup, measured) {
            var ops = 0L
            for (i in 0 until CELLS_PER_FRAME) {
                val argb = argbs[i]
                val fl = flags[i]
                val style = styleCache.getOrPut(argb, fl) { styleVal }
                val cl = cellClusters[i]
                val glyph = if (cl != null) {
                    glyphCache.getOrPutCluster(cl, argb, fl) { glyphVal }
                } else {
                    glyphCache.getOrPut(codepoints[i], argb, fl) { glyphVal }
                }
                ops += style.hashCode().toLong() + glyph.hashCode().toLong()
            }
            sink = sink xor (ops or 1L)
        }

        val medianUs = percentile(samplesUs, 0.50)
        val p95Us = percentile(samplesUs, 0.95)
        val nsPerOp = (medianUs * 1000.0) / CELLS_PER_FRAME
        val summary = String.format(
            Locale.US,
            "%.1f ns/op, %.1f us/frame (p95=%.1f us)",
            nsPerOp,
            medianUs,
            p95Us,
        )
        return UiBenchResult("ui/glyph-cache-cluster-style-48x160", medianUs, p95Us, summary, sink or 1L)
    }

    private fun benchBatchingTruecolor(quick: Boolean): UiBenchResult {
        val scheme = TerminalColorScheme.DEFAULT
        val ansiColors = calculateAnsiColors(scheme, isDark = true)
        val baseStyle = TextStyle(color = scheme.foreground, fontSize = 14.sp)
        val bgColor = scheme.background
        val grid = buildTruecolorGrid()
        val sb = StringBuilder(COLS + 16)
        val batches = ArrayList<RenderBatch>(16)

        val warmup = if (quick) 20 else 100
        val measured = if (quick) 60 else 400
        var lastBatchCount = 0L
        var sink = 0L

        val samplesUs = measureRunsUs(warmup, measured) {
            var frameBatches = 0L
            var fgSum = 0L
            for (r in 0 until ROWS) {
                batches.clear()
                calculateBatches(grid[r], sb, batches)
                frameBatches += batches.size
                for (i in 0 until batches.size) {
                    val batch = batches[i]
                    resolveBatchColors(
                        batch = batch,
                        ansiColors = ansiColors,
                        baseTextStyle = baseStyle,
                        terminalBackgroundColor = bgColor,
                        colorScheme = scheme,
                        isDark = true,
                    )
                    fgSum += batch.resolvedFg.value.toLong()
                }
            }
            lastBatchCount = frameBatches
            sink = sink xor (fgSum + frameBatches + 1L)
        }

        val medianUs = percentile(samplesUs, 0.50)
        val p95Us = percentile(samplesUs, 0.95)
        val fps = 1_000_000.0 / medianUs.coerceAtLeast(1e-3)
        val summary = String.format(
            Locale.US,
            "%.1f us/frame (p95=%.1f us, %d batches, %.0f FPS)",
            medianUs,
            p95Us,
            lastBatchCount,
            fps,
        )
        return UiBenchResult("ui/batching-truecolor-48x160", medianUs, p95Us, summary, sink or 1L)
    }

    private fun buildTruecolorGrid(): Array<Array<TerminalCell>> {
        val emulator = TerminalEmulator(
            config = terminalConfig {
                initialRows = ROWS
                initialCols = COLS
                maxScrollback = 100
            },
        ).apply {
            headlessMode = true
        }
        val payload = StringBuilder(ROWS * 8 * 56)
        for (r in 0 until ROWS) {
            payload.append("\u001B[").append(r + 1).append(";1H")
            for (run in 0 until 8) {
                val fgR = (40 + run * 28 + r * 3) % 256
                val fgG = (220 - run * 22 + r * 5) % 256
                val fgB = (80 + run * 19 + r * 7) % 256
                val bgR = (10 + run * 11 + r * 2) % 64
                val bgG = (16 + run * 7 + r * 3) % 64
                val bgB = (24 + run * 13 + r) % 64
                payload.append("\u001B[38;2;")
                    .append(fgR).append(';').append(fgG).append(';').append(fgB)
                    .append(";48;2;")
                    .append(bgR).append(';').append(bgG).append(';').append(bgB)
                    .append('m')
                val baseCol = run * 20
                for (i in 0 until 20) {
                    payload.append(('a'.code + ((r + baseCol + i) % 26)).toChar())
                }
            }
        }
        emulator.processOutputSync(payload.toString())
        val screenBuffer = emulator.getScreenBuffer()
        return Array(ROWS) { r -> screenBuffer.getRow(r) }
    }

    private fun buildSyntaxGrid(): Array<Array<TerminalCell>> {
        val runColors = arrayOf(
            TerminalColor.Standard(4),
            TerminalColor.Standard(2),
            TerminalColor.Standard(6),
            TerminalColor.Default,
            TerminalColor.Rgb(235, 203, 139),
            TerminalColor.Palette256(173),
            TerminalColor.Standard(5),
            TerminalColor.Standard(7),
        )
        val runBg = arrayOf(
            TerminalColor.Default,
            TerminalColor.Default,
            TerminalColor.Standard(0),
            TerminalColor.Default,
            TerminalColor.Default,
            TerminalColor.Default,
            TerminalColor.Rgb(46, 52, 64),
            TerminalColor.Default,
        )
        return Array(ROWS) { r ->
            Array(COLS) { c ->
                val run = c / 20
                val ch = ('a'.code + ((r + c) % 26)).toChar()
                TerminalCell(
                    char = ch,
                    foregroundColor = runColors[run],
                    backgroundColor = runBg[run],
                    bold = run % 3 == 0,
                    italic = run % 4 == 1,
                    underline = run == 6,
                    underlineStyle = if (run == 6) UnderlineStyle.SINGLE else UnderlineStyle.NONE,
                )
            }
        }
    }

    private fun buildGraphemeGrid(): Array<Array<TerminalCell>> {
        val curlyColor = TerminalColor.Rgb(255, 80, 80)
        return Array(ROWS) { r ->
            val row = Array(COLS) { TerminalCell.EMPTY }
            var c = 0
            while (c < COLS) {
                when {
                    c + 1 < COLS && (c + r) % 10 == 0 -> {
                        row[c] = TerminalCell.createCodepoint(
                            codepoint = 0x6F22,
                            foregroundColor = TerminalColor.Standard(6),
                            width = 2,
                            isWideSpacer = false,
                        )
                        row[c + 1] = TerminalCell.createCodepoint(
                            codepoint = ' '.code,
                            foregroundColor = TerminalColor.Standard(6),
                            width = 0,
                            isWideSpacer = true,
                        )
                        c += 2
                    }
                    (c + r) % 7 == 0 -> {
                        row[c] = TerminalCell.createCodepoint(
                            codepoint = 'e'.code,
                            foregroundColor = TerminalColor.Standard(3),
                            underline = true,
                            underlineStyle = UnderlineStyle.CURLY,
                            underlineColor = curlyColor,
                            extraCluster = "\u0301",
                        )
                        c++
                    }
                    else -> {
                        val ch = ('A'.code + ((c + r) % 26)).toChar()
                        row[c] = TerminalCell.create(
                            char = ch,
                            foregroundColor = TerminalColor.Standard(7),
                        )
                        c++
                    }
                }
            }
            row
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
    val results = UiBenchmarks.runAll(quick = quick)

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

    println("terminal-ui microbenchmarks (${if (quick) "quick" else "standard"})")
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
