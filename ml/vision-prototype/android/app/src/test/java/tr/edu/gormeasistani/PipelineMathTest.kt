package tr.edu.gormeasistani

import org.junit.Assert.*
import org.junit.Test

class PipelineMathTest {
    @Test fun portraitLetterboxMapsBack() {
        val g = Letterbox.fit(480, 640, 320)
        assertEquals(40, g.left)
        assertEquals(0, g.top)
        assertEquals(0f, g.x(40f), .001f)
        assertEquals(480f, g.x(280f), .001f)
        assertEquals(640f, g.y(320f), .001f)
    }
    @Test fun landscapeLetterboxMapsBack() {
        val g = Letterbox.fit(1280, 720, 320)
        assertEquals(70, g.top)
        assertEquals(720f, g.y(250f), .001f)
        assertEquals(0f, g.y(0f), .001f)
    }
    @Test fun expiredDataIsNotFresh() {
        assertTrue(Freshness.fresh(1000, 500, 750))
        assertFalse(Freshness.fresh(1400, 500, 750))
        assertFalse(Freshness.fresh(100, 500, 750))
        assertFalse(Freshness.fresh(100, 0, 750))
    }
    @Test fun slowDepthAndHeatReduceFrequency() {
        assertEquals(500L, Freshness.depthInterval(100.0, false))
        assertEquals(1400L, Freshness.depthInterval(1000.0, false))
        assertEquals(1800L, Freshness.depthInterval(100.0, true))
    }
    @Test fun rollingP95UsesOnlyRecentFiniteValues() {
        val stats = RollingStats(20)
        (1..100).forEach { stats.add(it.toDouble()) }
        stats.add(Double.NaN)
        assertEquals(20.0, stats.snapshot()["count"]!!, .0)
        assertEquals(99.0, stats.snapshot()["p95_ms"]!!, .0)
        stats.clear()
        assertTrue(stats.snapshot().isEmpty())
    }
}
