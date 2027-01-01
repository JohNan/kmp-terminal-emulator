package com.johnan.terminal.tui.bench

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TuiBenchmarkSmokeTest {
    @Test
    fun quickTuiBenchmarksCompleteWithValidMetrics() {
        val results = TuiBenchmarks.runAll(quick = true)
        assertEquals(3, results.size)
        for (result in results) {
            assertTrue(result.medianUs > 0.0, "${result.name}: medianUs must be > 0")
            assertTrue(result.p95Us >= result.medianUs, "${result.name}: p95Us must be >= medianUs")
            assertTrue(result.blackhole != 0L, "${result.name}: blackhole must be non-zero")
            assertTrue(result.summary.isNotBlank(), "${result.name}: summary must be non-blank")
        }
    }
}
