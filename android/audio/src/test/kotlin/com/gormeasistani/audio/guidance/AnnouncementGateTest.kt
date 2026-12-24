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

    @Test
    fun liveCooldownSurvivesClearAndReasonFlapping() {
        val live = AnnouncementGate(MonotonicClock { nowNs }, 6.seconds, 4.seconds)
        val stop = Guidance.StopAndScan(0, Reason.LOW_CONFIDENCE)
        assertTrue(live.shouldAnnounce(stop))
        assertFalse(live.shouldAnnounce(Guidance.Clear(0)))
        advanceSeconds(1)
        assertFalse(live.shouldAnnounce(Guidance.StopAndScan(0, Reason.DEPTH_UNAVAILABLE)))
        advanceSeconds(4)
        assertFalse(live.shouldAnnounce(stop))
        advanceSeconds(1)
        assertTrue(live.shouldAnnounce(stop))
    }

    @Test
    fun interruptionBypassesCooldown_butRepeatedInterruptionIsSuppressed() {
        val live = AnnouncementGate(MonotonicClock { nowNs }, 6.seconds, 4.seconds)
        assertTrue(live.shouldAnnounce(Guidance.StopAndScan(0, Reason.LOW_CONFIDENCE)))
        val interruption = Guidance.StopAndScan(1, Reason.CAMERA_UNAVAILABLE)
        assertTrue(live.shouldAnnounce(interruption))
        assertFalse(live.shouldAnnounce(interruption))
    }

    @Test
    fun alternatingInterruptionReasons_waitForReminderInterval() {
        val live = AnnouncementGate(MonotonicClock { nowNs }, 6.seconds, 4.seconds)
        assertTrue(live.shouldAnnounce(Guidance.StopAndScan(0, Reason.PIPELINE_STALLED)))
        assertFalse(live.shouldAnnounce(Guidance.StopAndScan(1, Reason.CAMERA_UNAVAILABLE)))
        advanceSeconds(4)
        assertFalse(live.shouldAnnounce(Guidance.StopAndScan(2, Reason.LOW_CONFIDENCE)))
        assertFalse(live.shouldAnnounce(Guidance.StopAndScan(3, Reason.PIPELINE_STALLED)))
        advanceSeconds(6)
        assertTrue(live.shouldAnnounce(Guidance.StopAndScan(4, Reason.CAMERA_UNAVAILABLE)))
    }

    @Test
    fun confirmedRecovery_allowsANewInterruptionImmediately() {
        val live = AnnouncementGate(MonotonicClock { nowNs }, 6.seconds, 4.seconds)
        assertTrue(live.shouldAnnounce(Guidance.StopAndScan(0, Reason.PIPELINE_STALLED)))
        assertFalse(live.shouldAnnounce(Guidance.Clear(1)))
        assertTrue(live.shouldAnnounce(Guidance.StopAndScan(2, Reason.CAMERA_UNAVAILABLE)))
        assertTrue(live.shouldAnnounce(warn(Risk.CRITICAL)))
    }

    @Test
    fun persistentUncertainty_waits15SecondsDespiteReasonChanges() {
        val live = AnnouncementGate(MonotonicClock { nowNs }, 6.seconds, 4.seconds,
            stopRepeatInterval = 15.seconds)
        assertTrue(live.shouldAnnounce(Guidance.StopAndScan(0, Reason.LOW_CONFIDENCE)))
        advanceSeconds(6)
        assertFalse(live.shouldAnnounce(Guidance.StopAndScan(1, Reason.DEPTH_UNAVAILABLE)))
        advanceSeconds(8)
        assertFalse(live.shouldAnnounce(Guidance.StopAndScan(2, Reason.LOW_CONFIDENCE)))
        advanceSeconds(1)
        assertTrue(live.shouldAnnounce(Guidance.StopAndScan(3, Reason.DEPTH_UNAVAILABLE)))
    }

    @Test
    fun longStopReminder_preservesFirstInterruptionAndCriticalObstacle() {
        val live = AnnouncementGate(MonotonicClock { nowNs }, 6.seconds, 4.seconds,
            stopRepeatInterval = 15.seconds)
        assertTrue(live.shouldAnnounce(Guidance.StopAndScan(0, Reason.LOW_CONFIDENCE)))
        assertTrue(live.shouldAnnounce(Guidance.StopAndScan(1, Reason.PIPELINE_STALLED)))
        assertTrue(live.shouldAnnounce(warn(Risk.CRITICAL)))
    }

    @Test
    fun sameInterruptionAfterRecovery_bypassesLongReminderInterval() {
        val live = AnnouncementGate(MonotonicClock { nowNs }, 6.seconds, 4.seconds,
            stopRepeatInterval = 15.seconds)
        val interruption = Guidance.StopAndScan(0, Reason.PIPELINE_STALLED)
        assertTrue(live.shouldAnnounce(interruption))
        assertFalse(live.shouldAnnounce(Guidance.Clear(1)))
        assertTrue(live.shouldAnnounce(interruption))
    }
}
