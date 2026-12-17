package tr.cevre

import org.junit.Assert.*
import org.junit.Test

class JourneyRecoveryTest {
    private val stamp = WalkStamp(1000L, 90, IntArray(48) { 110 }, .5f, lensDegrees = 359.0)

    @Test fun noisyGpsAvailabilityAndNorthWrapAreNotTurns() {
        val lost = stamp.copy(at = 1600L, axis = null, lensDegrees = 2.0).following(stamp)
        val fixed = lost.copy(at = 2200L, axis = .52f, lensDegrees = 5.0).following(lost)
        assertNull(stamp.rejection(lost, 1650))
        assertNull(lost.rejection(fixed, 2300))
        assertNull(stamp.rejection(fixed, 2300))
        assertEquals("LENS_CHANGED", lost.rejection(fixed.copy(lensDegrees = 43.0), 2300))
        assertEquals("AXIS_CHANGED", stamp.rejection(fixed.copy(axis = .85f), 2300))
        assertEquals("EXPIRED", stamp.rejection(fixed, 8100))
    }

    @Test fun aCutOrTurnCannotBeUndoneByReturningToTheOriginalComposition() {
        for (middle in listOf(stamp.copy(tones = IntArray(48) { 220 }), stamp.copy(lensDegrees = 90.0))) {
            val away = middle.copy(at = 1600L, sceneSince = 1600L).following(stamp)
            val back = stamp.copy(at = 2200L, sceneSince = 2200L).following(away)
            assertEquals("SCENE_CHANGED", stamp.rejection(back, 2300))
        }
    }

    @Test fun localSwayAndExposureToleratedButLargeLayoutChangesRejected() {
        val a = IntArray(48) { if (it % 2 == 0) 95 else 130 }
        val b = IntArray(48) { if (it % 2 == 0) 145 else 110 }
        assertTrue(similarView(a, b))
        val top = IntArray(48) { if (it < 24) 60 else 160 }
        assertFalse(similarView(top, top.reversedArray()))
        assertFalse(similarView(IntArray(48), IntArray(48) { 95 }))
        assertFalse(similarView(a, IntArray(0)))
    }

    @Test fun responseIsLabeledEvenWhenSpeechIsSuppressed() {
        val scene = Scene(true, "İki koltuk arasında minder.", emptyList())
        for (decision in listOf("SCENE_CHANGED", "LENS_CHANGED", "AXIS_CHANGED", "REPEAT", "QUEUED", "CAMERA_STALE")) {
            val display = resultLabel(3, decision, scene)
            assertTrue(display.contains("#3"))
            assertTrue(display.contains(scene.text))
            if (decision.endsWith("CHANGED")) assertTrue(display.contains("seslendirilmedi"))
        }
        assertFalse(resultLabel(1, "POOR_VIEW", scene.copy(clear = false)).contains(scene.text))
    }

    @Test fun fiveRpmIsLearnedEvenWhenServerSuggestsZeroSeconds() {
        val pace = JourneyPacing()
        assertEquals(0L, pace.interval(0, 0))
        pace.sent(1000)
        val limit = QuotaInfo(QuotaKind.MINUTE, 0L, 5)
        assertEquals(11900L, pace.limited(limit, 1200L, 1, 4000))
        assertEquals(100L, pace.remaining(13000L))
        assertEquals(0L, pace.remaining(13100L))
        assertEquals(12100L, pace.interval(0, 13100L))
        assertEquals(30000L, pace.interval(30000, 13100L))
        pace.sent(13100L)
        // A new video in the same process still honors the previous request.
        assertEquals(11200L, pace.nextDelay(14000, null, 0))
        assertEquals(0L, pace.nextDelay(25200, null, 0))
        assertEquals(12100L, pace.interval(0, 700000))
        pace.configure(20)
        assertEquals(3100L, pace.interval(0, 700000))
        pace.configure(null)
        assertEquals(0L, pace.interval(0, 700000))
    }

    @Test fun actualRetryInfoBeatsLocalPacingAndDailyQuotaIsTerminal() {
        val pace = JourneyPacing()
        pace.sent(1000)
        val limit = QuotaInfo(QuotaKind.MINUTE, 47000L, 5)
        assertEquals(47500L, pace.limited(limit, 1200L, 1, 0))
        assertEquals(38700L, pace.nextDelay(10000L, 1000L, 0))
        for (kind in listOf(QuotaKind.ZERO, QuotaKind.DAILY)) {
            assertNull(pace.limited(QuotaInfo(kind, 500), 50000L, 2, 4000))
            assertTrue(quotaNotice(kind, true).contains("kota"))
        }
    }

    @Test fun unknownRateUsesTemporaryBackoffWithoutAssumingAnRpm() {
        val pace = JourneyPacing()
        pace.sent(1000L)
        assertEquals(60000L, pace.limited(QuotaInfo(), 1500L, 1, 4200))
        assertEquals(6300L, pace.interval(0, 61500L))
        assertEquals(0L, pace.interval(0, 700000L))
        assertNull(pace.limited(QuotaInfo(waitMs = Long.MAX_VALUE), 720000, 2, 0))
    }
}
