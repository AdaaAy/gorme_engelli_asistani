package com.gormeasistani.perception.pipeline

import com.gormeasistani.core.metrics.InMemoryLatencyRecorder
import com.gormeasistani.core.metrics.PipelineStage
import com.gormeasistani.core.safety.Guidance
import com.gormeasistani.core.safety.Guidance.StopAndScan.Reason
import com.gormeasistani.core.time.MonotonicClock
import com.gormeasistani.perception.FakeDepthProvider
import com.gormeasistani.perception.FakeDetector
import com.gormeasistani.perception.constantDepth
import com.gormeasistani.perception.depth.DepthMap
import com.gormeasistani.perception.detection.DetectionResult
import com.gormeasistani.perception.detectionResult
import com.gormeasistani.perception.frame.Frame
import com.gormeasistani.perception.frame.FrameSource
import com.gormeasistani.perception.frame.ReplayFrameSource
import com.gormeasistani.perception.risk.RiskAssessor
import com.gormeasistani.perception.testFrame
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PerceptionPipelineTest {

    private class FakeAssessor(
        private val result: (DetectionResult, DepthMap?) -> Guidance = { d, _ -> Guidance.Clear(d.frameTimestampNs) },
    ) : RiskAssessor {
        var resetCount = 0
        val receivedDepth = mutableListOf<DepthMap?>()
        override fun update(detections: DetectionResult, depth: DepthMap?): Guidance {
            receivedDepth += depth
            return result(detections, depth)
        }
        override fun reset() {
            resetCount++
        }
    }

    private var nowNs = 1_000L
    private val clock = MonotonicClock { nowNs }
    private val errors = mutableListOf<Throwable>()
    private val maxAge = 100.milliseconds

    private val emptyDetector = FakeDetector { detectionResult(it.timestampNs) }

    private fun pipeline(
        source: FrameSource = ReplayFrameSource(listOf(testFrame(1_000))),
        detector: FakeDetector = emptyDetector,
        depth: FakeDepthProvider? = null,
        assessor: RiskAssessor = FakeAssessor(),
        latency: InMemoryLatencyRecorder = InMemoryLatencyRecorder(),
    ) = PerceptionPipeline(source, detector, depth, assessor, clock, maxAge, latency, errors::add)

    @Test
    fun emitsAssessorGuidance_andResetsAssessorOnStart() = runTest {
        val assessor = FakeAssessor { d, _ -> Guidance.StopAndScan(d.frameTimestampNs, Reason.POOR_VISIBILITY) }

        val result = pipeline(assessor = assessor).guidance().toList()

        assertEquals(listOf<Guidance>(Guidance.StopAndScan(1_000, Reason.POOR_VISIBILITY)), result)
        assertEquals(1, assessor.resetCount)
    }

    @Test
    fun passesDepthMapToAssessor() = runTest {
        val depthMap = constantDepth(2.0)
        val assessor = FakeAssessor()

        pipeline(depth = FakeDepthProvider { depthMap }, assessor = assessor).guidance().toList()

        assertSame(depthMap, assessor.receivedDepth.single())
    }

    @Test
    fun recordsEveryStage_withFrameTimeAsCaptureTime() = runTest {
        val latency = InMemoryLatencyRecorder()
        val detector = FakeDetector {
            nowNs += 40_000_000 // 40 ms çıkarım
            detectionResult(it.timestampNs)
        }

        pipeline(detector = detector, latency = latency).guidance().toList()

        assertEquals(listOf(40.0), latency.durationsMs(PipelineStage.FRAME_CAPTURED, PipelineStage.INFERENCE_DONE))
        assertEquals(1, latency.durationsMs(PipelineStage.FRAME_CAPTURED, PipelineStage.GUIDANCE_EMITTED).size)
    }

    @Test
    fun staleFrame_isPipelineStalled_andSkipsInference() = runTest {
        var detectCalls = 0
        val detector = FakeDetector { detectCalls++; detectionResult(it.timestampNs) }
        nowNs = 1_000 + maxAge.inWholeNanoseconds + 1

        val result = pipeline(detector = detector).guidance().toList().single()

        assertEquals(Reason.PIPELINE_STALLED, (result as Guidance.StopAndScan).reason)
        assertEquals(0, detectCalls)
    }

    @Test
    fun frameBecomingStaleDuringInference_isPipelineStalled_notClear() = runTest {
        val slowDetector = FakeDetector {
            nowNs += maxAge.inWholeNanoseconds + 1
            detectionResult(it.timestampNs)
        }

        val result = pipeline(detector = slowDetector).guidance().toList().single()

        assertEquals(Reason.PIPELINE_STALLED, (result as Guidance.StopAndScan).reason)
    }

    @Test
    fun detectorFailure_isPipelineStalled_andReported() = runTest {
        val failure = IllegalStateException("model çöktü")
        val detector = FakeDetector { throw failure }

        val result = pipeline(detector = detector).guidance().toList().single()

        assertEquals(Reason.PIPELINE_STALLED, (result as Guidance.StopAndScan).reason)
        assertSame(failure, errors.single())
    }

    @Test
    fun depthFailure_continuesWithoutDepth_andIsReported() = runTest {
        val assessor = FakeAssessor()
        val depth = FakeDepthProvider { throw IllegalStateException("derinlik çöktü") }

        val result = pipeline(depth = depth, assessor = assessor).guidance().toList().single()

        assertTrue(result is Guidance.Clear)
        assertNull(assessor.receivedDepth.single())
        assertEquals(1, errors.size)
    }

    @Test
    fun sourceFailure_isCameraUnavailable() = runTest {
        val broken = object : FrameSource {
            override val frames: Flow<Frame> = flow { throw IllegalStateException("kamera yok") }
        }

        val result = pipeline(source = broken).guidance().toList().single()

        assertEquals(Reason.CAMERA_UNAVAILABLE, (result as Guidance.StopAndScan).reason)
        assertEquals(1, errors.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun maxFrameAge_mustBePositive() {
        PerceptionPipeline(
            ReplayFrameSource(emptyList()), emptyDetector, null, FakeAssessor(), clock, 0.milliseconds,
        )
    }
}
