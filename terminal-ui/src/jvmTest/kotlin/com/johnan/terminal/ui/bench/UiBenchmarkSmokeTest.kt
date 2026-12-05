package com.johnan.terminal.ui.bench

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UiBenchmarkSmokeTest {
    @Test
    fun quickUiBenchmarksCompleteWithValidMetrics() {
        val results = UiBenchmarks.runAll(quick = true)
        assertEquals(4, results.size)
        for (result in results) {
            assertTrue("${result.name}: medianUs must be > 0", result.medianUs > 0.0)
            assertTrue("${result.name}: p95Us must be >= medianUs", result.p95Us >= result.medianUs)
            assertTrue("${result.name}: blackhole must be non-zero", result.blackhole != 0L)
            assertTrue("${result.name}: summary must be non-blank", result.summary.isNotBlank())
        }
    }
}
