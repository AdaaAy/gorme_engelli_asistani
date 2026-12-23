package com.gormeasistani.transit

import com.gormeasistani.core.model.GeoPoint
import org.junit.Assert.*
import org.junit.Test

class StopTrackerTest {
    private val stops = List(4) { i -> Stop(StopId("$i"), "Durak $i", GeoPoint(38.0 + i * 0.003, 27.0)) }
    private val route = TransitRoute(LineId("619"), LineDirection.OUTBOUND, stops,
        stops.map { it.location }, "test", "2026-11-28")
    private val tracker = StopTracker(route, 0, 3)
    private fun fix(index: Int, seconds: Long, accuracy: Double = 5.0) =
        TransitFix(stops[index].location, accuracy, seconds * 1_000_000_000)
    private fun update(index: Int, seconds: Long, accuracy: Double = 5.0) =
        tracker.update(fix(index, seconds, accuracy), seconds * 1_000_000_000)
    private fun confirm(index: Int, seconds: Long): StopTrackingState {
        update(index, seconds)
        return update(index, seconds + 2)
    }

    @Test fun singleFixCannotConfirmBoarding() {
        assertEquals(TrackingPhase.WAITING_FOR_BOARDING, update(0, 1).phase)
        assertNull(tracker.state(1_000_000_000).lastConfirmedIndex)
    }

    @Test fun sequencePreparesOneStopBeforeTargetThenConfirmsTarget() {
        assertEquals(3, confirm(0, 1).remainingStops)
        assertEquals(2, confirm(1, 13).remainingStops)
        assertEquals(TrackingPhase.PREPARE_TO_ALIGHT, confirm(2, 25).phase)
        assertEquals(TrackingPhase.AT_TARGET, confirm(3, 37).phase)
        assertEquals(0, tracker.state(39_000_000_000).remainingStops)
    }

    @Test fun skippedStopNeverBecomesAnAlightInstruction() {
        confirm(0, 1)
        val state = update(2, 25)
        assertEquals(TrackingPhase.PAUSED, state.phase)
        assertEquals(TrackingProblem.MISSED_STOP, state.problem)
        assertNull(state.remainingStops)
        assertEquals(TrackingPhase.PAUSED, confirm(3, 37).phase)
    }

    @Test fun poorAccuracyDoesNotAdvanceAndRecoveryNeedsNewConfirmation() {
        update(0, 1)
        assertEquals(TrackingProblem.LOW_ACCURACY, update(0, 3, 60.0).problem)
        assertNull(update(0, 4).lastConfirmedIndex)
        assertEquals(0, update(0, 6).lastConfirmedIndex)
    }

    @Test fun noNewFixSuspendsTracking() {
        confirm(0, 1)
        val state = tracker.state(14_000_000_000)
        assertEquals(TrackingProblem.STALE_LOCATION, state.problem)
        assertNull(state.remainingStops)
    }

    @Test fun oldAndFutureFixesAreNotTrusted() {
        assertEquals(TrackingProblem.STALE_LOCATION, tracker.update(fix(0, 1), 20_000_000_000).problem)
        assertEquals(TrackingProblem.INVALID_LOCATION, tracker.update(fix(0, 30), 20_000_000_000).problem)
    }

    @Test fun repeatedFixCannotCountAsTwoSamples() {
        update(0, 1)
        assertEquals(TrackingProblem.OUT_OF_ORDER, update(0, 1).problem)
        assertNull(update(0, 2).lastConfirmedIndex)
        assertEquals(0, update(0, 4).lastConfirmedIndex)
    }

    @Test fun longGapCannotCompleteOldCandidate() {
        update(0, 1)
        assertNull(update(0, 30).lastConfirmedIndex)
        assertEquals(0, update(0, 32).lastConfirmedIndex)
    }

    @Test fun implausibleJumpRequiresRestart() {
        confirm(0, 1)
        assertEquals(TrackingProblem.IMPLAUSIBLE_JUMP, update(1, 4).problem)
        assertEquals(TrackingPhase.PAUSED, confirm(1, 30).phase)
    }

    @Test fun outsideRouteCannotConfirmStop() {
        val value = TransitFix(GeoPoint(38.0, 27.01), 5.0, 1_000_000_000)
        assertEquals(TrackingProblem.OFF_ROUTE, tracker.update(value, value.elapsedNanos).problem)
    }

    @Test fun uncertaintyCircleMustFitInsideStopRadius() {
        val value = TransitFix(GeoPoint(38.00036, 27.0), 20.0, 1_000_000_000)
        tracker.update(value, value.elapsedNanos)
        assertNull(tracker.update(value.copy(elapsedNanos = 3_000_000_000), 3_000_000_000).lastConfirmedIndex)
    }

    @Test fun colocatedStopsAreAmbiguous() {
        val overlapping = route.copy(stops = stops.mapIndexed { i, s -> if (i == 1) s.copy(location = stops[0].location) else s })
        val subject = StopTracker(overlapping, 0, 3)
        assertEquals(TrackingProblem.AMBIGUOUS_STOP, subject.update(fix(0, 1), 1_000_000_000).problem)
    }

    @Test fun providerLossClearsUnconfirmedEvidence() {
        update(0, 1)
        assertEquals(TrackingProblem.NO_LOCATION, tracker.unavailable().problem)
        assertNull(update(0, 3).lastConfirmedIndex)
        assertEquals(0, update(0, 5).lastConfirmedIndex)
    }

    @Test fun invalidCoordinatesAndAccuracyCannotAdvance() {
        val invalid = fix(0, 1).copy(point = GeoPoint(Double.NaN, 27.0))
        assertEquals(TrackingProblem.INVALID_LOCATION, tracker.update(invalid, 1_000_000_000).problem)
        assertEquals(TrackingProblem.INVALID_LOCATION, tracker.update(fix(0, 2, -1.0), 2_000_000_000).problem)
    }

    @Test(expected = IllegalArgumentException::class) fun reversedJourneyIsRejected() { StopTracker(route, 3, 0) }

    @Test fun adjacentTargetPreparesAfterBoardingConfirmation() {
        val subject = StopTracker(route, 1, 2)
        subject.update(fix(1, 1), 1_000_000_000)
        assertEquals(TrackingPhase.PREPARE_TO_ALIGHT, subject.update(fix(1, 3), 3_000_000_000).phase)
    }
}
