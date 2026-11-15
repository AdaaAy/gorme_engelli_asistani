package com.gormeasistani.audio.guidance

import com.gormeasistani.core.model.Direction
import com.gormeasistani.core.model.Meters
import com.gormeasistani.core.safety.Guidance
import com.gormeasistani.core.safety.Guidance.StopAndScan.Reason
import com.gormeasistani.core.safety.Risk
import com.gormeasistani.core.time.MonotonicClock
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnnouncementGateTest {
    private var nowNs = 0L
    private val gate = AnnouncementGate(MonotonicClock { nowNs }, repeatInterval = 3.seconds)

    private fun warn(level: Risk = Risk.MEDIUM, direction: Direction = Direction.AHEAD) =
        Guidance.Warn(0, level, direction, Meters(2.0))

    private fun advanceSeconds(seconds: Long) {
        nowNs += seconds * 1_000_000_000
    }

    @Test
    fun firstWarn_isAnnounced() {
        assertTrue(gate.shouldAnnounce(warn()))
    }

    @Test
    fun sameWarnEveryFrame_isSuppressed() {
        assertTrue(gate.shouldAnnounce(warn()))
        repeat(30) {
            advanceSeconds(0)
            assertFalse(gate.shouldAnnounce(warn()))
        }
    }

    @Test
    fun sameWarn_isRepeatedAfterInterval() {
        assertTrue(gate.shouldAnnounce(warn()))
        advanceSeconds(2)
        assertFalse(gate.shouldAnnounce(warn()))
        advanceSeconds(1)
        assertTrue(gate.shouldAnnounce(warn()))
    }

    @Test
    fun escalation_isAnnouncedImmediately() {
        assertTrue(gate.shouldAnnounce(warn(Risk.MEDIUM)))
        assertTrue(gate.shouldAnnounce(warn(Risk.CRITICAL)))
    }

    @Test
    fun directionChange_isAnnouncedImmediately() {
        assertTrue(gate.shouldAnnounce(warn(direction = Direction.LEFT)))
        assertTrue(gate.shouldAnnounce(warn(direction = Direction.RIGHT)))
    }

    @Test
    fun distanceChangeWithinSameLevel_isNotAnnouncedAgain() {
        assertTrue(gate.shouldAnnounce(warn()))
        assertFalse(gate.shouldAnnounce(Guidance.Warn(1, Risk.MEDIUM, Direction.AHEAD, Meters(1.8))))
    }

    @Test
    fun clear_isNeverAnnounced_andResetsState() {
        assertTrue(gate.shouldAnnounce(warn()))
        assertFalse(gate.shouldAnnounce(Guidance.Clear(0)))
        // Clear'dan sonra aynı uyarı yeni bir engel sayılır: hemen söylenir.
        assertTrue(gate.shouldAnnounce(warn()))
    }

    @Test
    fun stopAndScan_reasonChange_isAnnounced() {
        assertTrue(gate.shouldAnnounce(Guidance.StopAndScan(0, Reason.LOW_CONFIDENCE)))
        assertFalse(gate.shouldAnnounce(Guidance.StopAndScan(1, Reason.LOW_CONFIDENCE)))
        assertTrue(gate.shouldAnnounce(Guidance.StopAndScan(2, Reason.CAMERA_UNAVAILABLE)))
    }

    @Test(expected = IllegalArgumentException::class)
    fun repeatInterval_mustBePositive() {
        AnnouncementGate(MonotonicClock { 0 }, repeatInterval = 0.seconds)
    }
}
