package com.gormeasistani.core.metrics

import org.junit.Assert.assertEquals
import org.junit.Test

class LatencyStatsTest {

    @Test
    fun p95_isNearestRank() {
        val stats = LatencyStats((1..100).map { it.toDouble() })
        assertEquals(95.0, stats.p95, 0.0)
        assertEquals(50.0, stats.p50, 0.0)
        assertEquals(100.0, stats.max, 0.0)
    }

    @Test
    fun p95_reflectsTail_notAverage() {
        // 19 hızlı + 1 çok yavaş örnek: ortalama iyi görünür ama P95 yavaş örneği yakalamalı.
        val samples = List(19) { 50.0 } + 900.0
        assertEquals(900.0, LatencyStats(samples).percentile(100.0), 0.0)
        assertEquals(50.0, LatencyStats(samples).p95, 0.0)

        val worse = List(18) { 50.0 } + listOf(900.0, 900.0)
        assertEquals(900.0, LatencyStats(worse).p95, 0.0)
    }

    @Test
    fun singleSample() {
        assertEquals(42.0, LatencyStats(listOf(42.0)).p95, 0.0)
    }
}
