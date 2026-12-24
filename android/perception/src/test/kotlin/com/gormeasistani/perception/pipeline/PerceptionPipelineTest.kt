package com.gormeasistani.perception.pipeline

import com.gormeasistani.core.metrics.InMemoryLatencyRecorder
import com.gormeasistani.core.metrics.PipelineStage
import com.gormeasistani.core.safety.Guidance
import com.gormeasistani.core.safety.Guidance.StopAndScan.Reason
import com.gormeasistani.core.time.MonotonicClock
import com.gormeasistani.core.model.Direction
import com.gormeasistani.core.model.Meters
import com.gormeasistani.core.safety.Risk
import com.gormeasistani.perception.FakeDepthProvider
import com.gormeasistani.perception.FakeDetector
import com.gormeasistani.perception.constantDepth
import com.gormeasistani.perception.depth.DepthMap
import com.gormeasistani.perception.detection.DetectionResult
import com.gormeasistani.perception.detection.ObstacleClass
import com.gormeasistani.perception.obstacle
import com.gormeasistani.perception.detectionResult
import com.gormeasistani.perception.frame.Frame
import com.gormeasistani.perception.frame.FrameSource
import com.gormeasistani.perception.frame.ReplayFrameSource
import com.gormeasistani.perception.risk.RiskAssessor
import com.gormeasistani.perception.testFrame
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.launch
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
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
        latency: com.gormeasistani.core.metrics.LatencyRecorder = InMemoryLatencyRecorder(),
    ) = PerceptionPipeline(source, detector, depth, assessor, clock, maxAge, latency, errors::add)

    @Test
    fun emitsAssessorGuidance_andResetsAssessorOnStart() = runTest {
        val assessor = FakeAssessor { d, _ -> Guidance.StopAndScan(d.frameTimestampNs, Reason.POOR_VISIBILITY) }

        val result = pipeline(assessor = assessor).guidance().toList()

        assertEquals(listOf<Guidance>(Guidance.StopAndScan(1_000, Reason.POOR_VISIBILITY, decisionId = "1")), result)
        assertEquals(1, assessor.resetCount)
    }

    @Test
    fun passesDepthMapToAssessor() = runTest {
        val depthMap = constantDepth(2.0, frameTs = 1_000)
        val assessor = FakeAssessor()

        pipeline(depth = FakeDepthProvider { depthMap }, assessor = assessor).guidance().toList()

        assertSame(depthMap, assessor.receivedDepth.single())
    }

    @Test
    fun recordsFrameCopyAndWaitSeparatelyFromDetection() = runTest {
        val latency = InMemoryLatencyRecorder()
        val frame = testFrame(timestampNs = 1_000, readyAtNs = 2_001_000)
        val source = ReplayFrameSource(listOf(frame))
        nowNs = 7_001_000
        val detector = FakeDetector {
            nowNs += 40_000_000 // 40 ms çıkarım
            detectionResult(it.timestampNs)
        }

        pipeline(source = source, detector = detector, latency = latency).liveGuidance(100.milliseconds).toList()

        assertEquals(listOf(2.0), latency.durationsMs(PipelineStage.FRAME_ANALYSIS_STARTED, PipelineStage.FRAME_READY))
        assertEquals(listOf(5.0), latency.durationsMs(PipelineStage.FRAME_READY, PipelineStage.DETECTION_STARTED))
        assertEquals(listOf(40.0), latency.durationsMs(PipelineStage.DETECTION_STARTED, PipelineStage.INFERENCE_DONE))
        assertEquals(1, latency.durationsMs(PipelineStage.FRAME_ANALYSIS_STARTED, PipelineStage.GUIDANCE_EMITTED).size)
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

    @Test
    fun silentLiveCamera_triggersWatchdogWithoutAnotherFrame() = runTest {
        val silent = object : FrameSource {
            override val frames: Flow<Frame> = flow { awaitCancellation() }
        }
        val live = PerceptionPipeline(silent, emptyDetector, null, FakeAssessor(),
            MonotonicClock { testScheduler.currentTime * 1_000_000 }, maxAge)
        val guidance = live.liveGuidance(700.milliseconds).first() as Guidance.StopAndScan
        assertEquals(Reason.CAMERA_UNAVAILABLE, guidance.reason)
    }

    @Test
    fun liveDecision_doesNotWaitForDepth() = runTest {
        val assessor = FakeAssessor()
        val source = object : FrameSource {
            override val frames: Flow<Frame> = flow {
                emit(testFrame(1_000))
                awaitCancellation()
            }
        }
        val obstacleDetector = FakeDetector {
            detectionResult(it.timestampNs, obstacle(ObstacleClass.PERSON, .9f))
        }
        val result = pipeline(source = source, detector = obstacleDetector, assessor = assessor,
            depth = FakeDepthProvider { delay(10_000); constantDepth(2.0) })
            .liveGuidance(700.milliseconds).first()
        assertTrue(result is Guidance.Clear)
        assertEquals(listOf(null), assessor.receivedDepth)
        assertEquals(0L, testScheduler.currentTime)
    }

    @Test
    fun attachedDepth_isUsedInTheFirstLiveDecision() = runTest {
        val map = constantDepth(1.0, frameTs = 1_000)
        val assessor = FakeAssessor { result, depth ->
            if (depth == null) Guidance.StopAndScan(result.frameTimestampNs, Reason.DEPTH_UNAVAILABLE)
            else Guidance.Warn(result.frameTimestampNs, Risk.HIGH, Direction.AHEAD, Meters(1.0))
        }
        val result = pipeline(assessor = assessor, depth = FakeDepthProvider { map })
            .liveGuidance(700.milliseconds, depthWithFrame = true).toList().single()
        assertTrue(result is Guidance.Warn)
        assertSame(map, assessor.receivedDepth.single())
    }

    @Test
    fun attachedDepthFromAnotherFrame_isDiscarded() = runTest {
        val assessor = FakeAssessor()
        pipeline(assessor = assessor, depth = FakeDepthProvider { constantDepth(1.0, frameTs = 2_000) })
            .liveGuidance(700.milliseconds, depthWithFrame = true).toList()
        assertNull(assessor.receivedDepth.single())
    }

    @Test
    fun attachedDepthDoesNotBypassFrameAgeLimit() = runTest {
        val assessor = FakeAssessor()
        val slow = FakeDepthProvider {
            nowNs += maxAge.inWholeNanoseconds + 1
            constantDepth(1.0, frameTs = 1_000)
        }
        val result = pipeline(assessor = assessor, depth = slow)
            .liveGuidance(700.milliseconds, depthWithFrame = true).toList().single()
        assertEquals(Reason.PIPELINE_STALLED, (result as Guidance.StopAndScan).reason)
        assertTrue(assessor.receivedDepth.isEmpty())
    }

    @Test
    fun replayRejectsDetectionFromAnotherFrame() = runTest {
        val assessor = FakeAssessor()
        val result = pipeline(assessor = assessor,
            detector = FakeDetector { detectionResult(2_000) })
            .guidance().toList().single()
        assertEquals(Reason.PIPELINE_STALLED, (result as Guidance.StopAndScan).reason)
        assertTrue(assessor.receivedDepth.isEmpty())
    }

    @Test
    fun replayDiscardsDepthFromAnotherFrame() = runTest {
        val assessor = FakeAssessor()
        pipeline(assessor = assessor, depth = FakeDepthProvider { constantDepth(1.0, frameTs = 2_000) })
            .guidance().toList()
        assertNull(assessor.receivedDepth.single())
    }

    @Test
    fun bufferedDecisionsRemainRecordedWhenConsumerIsCancelled() = runTest {
        val lines = mutableListOf<String>()
        val recorder = com.gormeasistani.core.metrics.JsonlLatencyRecorder("cancelled", lines::add)
        val source = ReplayFrameSource(listOf(testFrame(1_000), testFrame(2_000)))
        val job = launch {
            pipeline(source = source, latency = recorder).guidance()
                .buffer(kotlinx.coroutines.channels.Channel.UNLIMITED)
                .collect { awaitCancellation() }
        }
        testScheduler.runCurrent()
        job.cancelAndJoin()
        val produced = lines.filter { it.contains("\"stage\":\"GUIDANCE_EMITTED\"") }
        assertEquals(2, produced.size)
        assertTrue(produced[0].contains("\"decision_id\":\"1\""))
        assertTrue(produced[1].contains("\"decision_id\":\"2\""))
        assertTrue(lines.none { it.contains("DECISION_EVALUATED") })
    }

    @Test
    fun replayAndAttachedDepthExceptionsAreRecordedAgainstTheirFrame() = runTest {
        for (attached in listOf(false, true)) {
            val lines = mutableListOf<String>()
            val recorder = com.gormeasistani.core.metrics.JsonlLatencyRecorder("depth", lines::add)
            val subject = pipeline(latency = recorder,
                depth = FakeDepthProvider { throw IllegalStateException("depth failed") })
            if (attached) subject.liveGuidance(700.milliseconds, depthWithFrame = true).toList()
            else subject.guidance().toList()
            val failure = lines.single { it.contains("ANALYSIS_FAILED") }
            assertTrue(failure.contains("\"frame_ts_ns\":1000"))
            assertTrue(failure.contains("DEPTH_ESTIMATION_EXCEPTION"))
            assertTrue(failure.contains("fake-depth"))
        }
    }

    @Test
    fun backgroundDepthExceptionIsRecorded() = kotlinx.coroutines.runBlocking {
        val lines = java.util.concurrent.CopyOnWriteArrayList<String>()
        val recorder = com.gormeasistani.core.metrics.JsonlLatencyRecorder("background", lines::add)
        val failed = kotlinx.coroutines.CompletableDeferred<Unit>()
        val source = object : FrameSource {
            override val frames = flow {
                while (true) {
                    emit(testFrame(1_000))
                    delay(10)
                }
            }
        }
        val detector = FakeDetector {
            detectionResult(it.timestampNs, obstacle(ObstacleClass.PERSON, .9f))
        }
        val subject = pipeline(source = source, detector = detector, latency = recorder,
            depth = FakeDepthProvider { throw IllegalStateException("depth failed") })
        val job = launch {
            subject.liveGuidance(1.milliseconds, onDepth = {
                if (it == PerceptionPipeline.DepthStatus.FAILED) failed.complete(Unit)
            }).collect { }
        }
        try {
            kotlinx.coroutines.withTimeout(5_000) { failed.await() }
        } finally {
            job.cancelAndJoin()
        }
        assertTrue(lines.any { it.contains("ANALYSIS_FAILED") &&
            it.contains("DEPTH_ESTIMATION_EXCEPTION") && it.contains("\"frame_ts_ns\":1000") })
    }

    @Test
    fun nullDepthIsRecordedAndCancellationIsNotReportedAsFailure() = runTest {
        val lines = mutableListOf<String>()
        val recorder = com.gormeasistani.core.metrics.JsonlLatencyRecorder("depth", lines::add)
        pipeline(depth = FakeDepthProvider { null }, latency = recorder).guidance().toList()
        assertTrue(lines.single { it.contains("ANALYSIS_FAILED") }.contains("DEPTH_ESTIMATE_UNAVAILABLE"))
        lines.clear()
        val entered = kotlinx.coroutines.CompletableDeferred<Unit>()
        val job = launch {
            pipeline(depth = FakeDepthProvider { entered.complete(Unit); awaitCancellation() },
                latency = recorder).guidance().collect { }
        }
        entered.await()
        job.cancelAndJoin()
        assertTrue(lines.none { it.contains("ANALYSIS_FAILED") })
        assertTrue(errors.isEmpty())
    }

    @Test(expected = IllegalArgumentException::class)
    fun maxFrameAge_mustBePositive() {
        PerceptionPipeline(
            ReplayFrameSource(emptyList()), emptyDetector, null, FakeAssessor(), clock, 0.milliseconds,
        )
    }
}
