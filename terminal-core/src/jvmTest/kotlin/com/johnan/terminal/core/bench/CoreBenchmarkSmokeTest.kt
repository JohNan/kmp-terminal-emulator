package com.johnan.terminal.core.bench

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreBenchmarkSmokeTest {
    @Test
    fun quickCoreBenchmarksCompleteWithValidMetrics() {
        val results = CoreBenchmarks.runAll(quick = true)
        assertEquals(10, results.size)
        for (result in results) {
            assertTrue("${result.name}: medianMs must be > 0", result.medianMs > 0.0)
            assertTrue("${result.name}: p95Ms must be >= medianMs", result.p95Ms >= result.medianMs)
            assertTrue("${result.name}: blackhole must be non-zero", result.blackhole != 0L)
            assertTrue("${result.name}: summary must be non-blank", result.summary.isNotBlank())
        }
    }
}
