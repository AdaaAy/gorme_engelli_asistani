package com.gormeasistani.perception.risk

import com.gormeasistani.core.model.Direction
import com.gormeasistani.core.model.Meters
import com.gormeasistani.core.safety.Guidance
import com.gormeasistani.core.safety.Guidance.StopAndScan.Reason
import com.gormeasistani.core.safety.Risk
import com.gormeasistani.perception.FakeDepthMap
import com.gormeasistani.perception.constantDepth
import com.gormeasistani.perception.detection.ObstacleClass
import com.gormeasistani.perception.detectionResult
import com.gormeasistani.perception.obstacle
import com.gormeasistani.perception.detection.Detection
import com.gormeasistani.perception.frame.NormRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Eşikler yalnızca test içindir; ürün değerleri ölçümle belirlenecek. */
class TemporalRiskAssessorTest {

    private val thresholds = RiskThresholds(
        confirmedConfidence = 0.5f,
        uncertainConfidence = 0.3f,
        windowFrames = 3,
        requiredHits = 2,
        criticalWithin = Meters(1.0),
        highWithin = Meters(2.0),
        mediumWithin = Meters(4.0),
        aheadHalfWidth = 0.15f,
        slightHalfWidth = 0.3f,
    )

    private val assessor = TemporalRiskAssessor(thresholds)
    private var ts = 0L

    private fun step(vararg detections: Detection, depth: FakeDepthMap? = null) =
        assessor.update(detectionResult(++ts, *detections), depth)

    private fun warmUp() = repeat(thresholds.windowFrames) { step() }

    private val person = obstacle(ObstacleClass.PERSON, 0.9f)

    @Test
    fun emptyDetections_neverApproveWalking() {
        repeat(thresholds.windowFrames - 1) {
            assertEquals(Reason.LOW_CONFIDENCE, (step() as Guidance.StopAndScan).reason)
        }
        assertTrue(step() is Guidance.StopAndScan)
    }

    @Test
    fun singleFrameDetection_neverBecomesWarn() {
        warmUp()
        val results = listOf(step(person, depth = constantDepth(0.5)), step(), step(), step())

        assertTrue(results.none { it is Guidance.Warn })
        assertTrue(results.first() is Guidance.StopAndScan)
    }

    @Test
    fun consistentObstacle_warnsWithLevelDirectionAndDistance() {
        warmUp()
        step(person, depth = constantDepth(1.5))
        val result = step(person, depth = constantDepth(1.5))

        assertEquals(
            Guidance.Warn(ts, Risk.HIGH, Direction.AHEAD, Meters(1.5)),
            result,
        )
    }

    @Test
    fun consistentObstacle_withoutDistance_isDepthUnavailable_notInventedDistance() {
        warmUp()
        step(person, depth = constantDepth(null))
        val result = step(person, depth = constantDepth(null))

        assertEquals(Reason.DEPTH_UNAVAILABLE, (result as Guidance.StopAndScan).reason)
    }

    @Test
    fun noDepthMapAtAll_isDepthUnavailable() {
        warmUp()
        step(person)
        val result = step(person)

        assertEquals(Reason.DEPTH_UNAVAILABLE, (result as Guidance.StopAndScan).reason)
    }

    @Test
    fun lowConfidenceDetection_isStopAndScan_neverClear() {
        warmUp()
        val result = step(obstacle(ObstacleClass.PERSON, 0.4f))

        assertEquals(Reason.LOW_CONFIDENCE, (result as Guidance.StopAndScan).reason)
    }

    @Test
    fun veryLowConfidence_isIgnored() {
        warmUp()
        assertTrue(step(obstacle(ObstacleClass.PERSON, 0.1f)) is Guidance.StopAndScan)
    }

    @Test
    fun obstacleDisappearingForOneFrame_isNotClear() {
        warmUp()
        step(person, depth = constantDepth(1.5))
        assertTrue(step(person, depth = constantDepth(1.5)) is Guidance.Warn)

        // Titreme: tutarlı engel bir karede kayboldu → emin değiliz, "temiz" deme.
        assertEquals(Reason.LOW_CONFIDENCE, (step() as Guidance.StopAndScan).reason)
        // Pencere boşalsa bile geçiş izni yok.
        assertTrue(step() is Guidance.StopAndScan)
    }

    @Test
    fun mostDangerousObstacleWins() {
        warmUp()
        val far = obstacle(ObstacleClass.PERSON, 0.9f, centerX = 0.2f)
        val near = obstacle(ObstacleClass.CAR, 0.9f, centerX = 0.9f)
        val depth = FakeDepthMap { box -> if (box.centerX > 0.5f) Meters(0.8) else Meters(3.0) }

        step(far, near, depth = depth)
        val result = step(far, near, depth = depth)

        assertEquals(Guidance.Warn(ts, Risk.CRITICAL, Direction.RIGHT, Meters(0.8)), result)
    }

    @Test
    fun missingDepthForOneOfTwoObstacles_staysStopAndScan() {
        val near = obstacle(ObstacleClass.PERSON, 0.9f, centerX = 0.5f)
        val far = obstacle(ObstacleClass.CAR, 0.9f, centerX = 0.9f)
        val depth = FakeDepthMap { box -> if (box.centerX > 0.8f) Meters(3.0) else null }
        step(near, far, depth = depth)
        assertEquals(Reason.DEPTH_UNAVAILABLE, (step(near, far, depth = depth) as Guidance.StopAndScan).reason)
    }

    @Test
    fun obstacleBeyondMediumRange_isLowRisk() {
        warmUp()
        step(person, depth = constantDepth(10.0))
        val result = step(person, depth = constantDepth(10.0)) as Guidance.Warn

        assertEquals(Risk.LOW, result.level)
    }

    @Test
    fun reset_forgetsHistory() {
        warmUp()
        step(person, depth = constantDepth(1.5))
        assessor.reset()

        // Geçmiş silindi: tek karelik görüntü tutarlı sayılmaz, pencere de yeniden ısınmalı.
        val result = step(person, depth = constantDepth(1.5))
        assertTrue(result is Guidance.StopAndScan)
    }

    @Test
    fun guidance_carriesSourceFrameTimestamp() {
        warmUp()
        val guidance = step()
        assertEquals(ts, guidance.sourceFrameTimestampNs)
    }

    @Test
    fun directionOf_mapsHorizontalPosition() {
        fun at(x: Float) = thresholds.directionOf(NormRect(x, 0f, x, 1f))

        assertEquals(Direction.AHEAD, at(0.5f))
        assertEquals(Direction.SLIGHT_LEFT, at(0.3f))
        assertEquals(Direction.LEFT, at(0.1f))
        assertEquals(Direction.SLIGHT_RIGHT, at(0.7f))
        assertEquals(Direction.RIGHT, at(0.95f))
    }

    @Test(expected = IllegalArgumentException::class)
    fun thresholds_rejectUnorderedDistances() {
        thresholds.copy(criticalWithin = Meters(5.0))
    }

    @Test(expected = IllegalArgumentException::class)
    fun thresholds_rejectRequiredHitsAboveWindow() {
        thresholds.copy(requiredHits = 4)
    }
}
