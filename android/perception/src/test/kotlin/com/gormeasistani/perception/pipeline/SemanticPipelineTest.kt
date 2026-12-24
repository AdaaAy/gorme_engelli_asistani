package com.gormeasistani.perception.pipeline

import com.gormeasistani.core.metrics.InMemoryLatencyRecorder
import com.gormeasistani.core.metrics.PipelineStage
import com.gormeasistani.core.safety.Guidance
import com.gormeasistani.core.time.MonotonicClock
import com.gormeasistani.perception.FakeDetector
import com.gormeasistani.perception.depth.DepthMap
import com.gormeasistani.perception.detection.DetectionResult
import com.gormeasistani.perception.detectionResult
import com.gormeasistani.perception.frame.Frame
import com.gormeasistani.perception.frame.ReplayFrameSource
import com.gormeasistani.perception.risk.RiskAssessor
import com.gormeasistani.perception.segmentation.SegmentationResult
import com.gormeasistani.perception.segmentation.Segmenter
import com.gormeasistani.perception.segmentation.Surface
import com.gormeasistani.perception.testFrame
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

class SemanticPipelineTest {
    private var now = 1_000L
    private var assessments = 0
    private val assessor = object : RiskAssessor {
        override fun update(detections: DetectionResult, depth: DepthMap?): Guidance {
            assessments++
            return Guidance.StopAndScan(detections.frameTimestampNs, Guidance.StopAndScan.Reason.DEPTH_UNAVAILABLE)
        }
        override fun reset() = Unit
    }
    private fun segmenter(block: suspend (Frame) -> SegmentationResult) = object : Segmenter {
        override val id = "test"
        override suspend fun segment(frame: Frame) = block(frame)
        override fun close() = Unit
    }
    private fun mask(frame: Frame, label: Surface = Surface.SIDEWALK) =
        SegmentationResult(frame.timestampNs, frame.width, frame.height, 1, 1, listOf(label))

    private suspend fun runBoth(
        provider: Segmenter?, frames: List<Frame> = listOf(testFrame(1_000)),
        assertResult: (List<Guidance>) -> Unit,
    ) {
        for (live in listOf(false, true)) {
            assessments = 0
            val pipeline = PerceptionPipeline(ReplayFrameSource(frames), FakeDetector { detectionResult(it.timestampNs) },
                null, assessor, MonotonicClock { now }, 100.milliseconds,
                segmenter = provider, requireSegmentation = true)
            assertResult(if (live) pipeline.liveGuidance(100.milliseconds).toList() else pipeline.guidance().toList())
        }
    }

    @Test fun sameFrameIsDeliveredToBothModels() = runTest {
        val frame = testFrame(1_000)
        runBoth(segmenter { assertSame(frame, it); mask(it) }, listOf(frame)) {
            assertEquals(1, assessments)
            assertEquals(Guidance.StopAndScan.Reason.DEPTH_UNAVAILABLE, (it.single() as Guidance.StopAndScan).reason)
        }
    }

    @Test fun missingSemanticModelNeverReachesAssessor() = runTest {
        runBoth(null) { assertEquals(0, assessments); assertTrue(it.single() is Guidance.StopAndScan) }
    }

    @Test fun wrongTimestampOrDimensionsNeverReachAssessor() = runTest {
        for (wrong in listOf(mask(testFrame(999)), mask(testFrame(1_000)).copy(sourceWidth = 2))) {
            runBoth(segmenter { wrong }) { assertEquals(0, assessments); assertTrue(it.single() is Guidance.StopAndScan) }
        }
    }

    @Test fun roadUnknownCrossingCurbTerrainAndStairsVetoObservation() = runTest {
        for (label in Surface.entries.filter { it != Surface.SIDEWALK && it != Surface.PATH }) {
            runBoth(segmenter { mask(it, label) }) {
                assertEquals(0, assessments)
                assertTrue(it.single() is Guidance.StopAndScan)
            }
        }
    }

    @Test fun semanticFailureStopsInsteadOfUsingObjectOnlyResult() = runTest {
        runBoth(segmenter { error("model failure") }) {
            assertEquals(0, assessments); assertTrue(it.single() is Guidance.StopAndScan)
        }
    }

    @Test fun semanticInferenceCannotBypassAgeLimit() = runTest {
        for (live in listOf(false, true)) {
            now = 1_000L
            assessments = 0
            val latency = InMemoryLatencyRecorder()
            val pipeline = PerceptionPipeline(ReplayFrameSource(listOf(testFrame(1_000))),
                FakeDetector { detectionResult(it.timestampNs) }, null, assessor,
                MonotonicClock { now }, 100.milliseconds, latency = latency,
                segmenter = segmenter { now += 101_000_000; mask(it) }, requireSegmentation = true)
            val output = if (live) pipeline.liveGuidance(100.milliseconds).toList() else pipeline.guidance().toList()
            assertEquals(Guidance.StopAndScan.Reason.PIPELINE_STALLED, (output.single() as Guidance.StopAndScan).reason)
            assertEquals(0, assessments)
            assertEquals(listOf(101.0), latency.durationsMs(PipelineStage.SEGMENTATION_STARTED, PipelineStage.SEGMENTATION_FINISHED))
        }
    }

    @Test fun repeatedOrReorderedFrameCannotAccumulateTemporalEvidence() = runTest {
        runBoth(segmenter { mask(it) }, listOf(testFrame(1_000), testFrame(1_000), testFrame(999))) {
            assertEquals(1, assessments)
            assertTrue(it.all { guidance -> guidance is Guidance.StopAndScan })
        }
    }

    @Test fun futureFrameIsRejectedBeforeEitherInference() = runTest {
        runBoth(segmenter { fail("future frame inferred"); mask(it) }, listOf(testFrame(2_000))) {
            assertEquals(0, assessments); assertTrue(it.single() is Guidance.StopAndScan)
        }
    }

    @Test fun rotatedCoordinatesMustMatchUprightImage() {
        val frame = Frame(1, 640, 480, 90, com.gormeasistani.perception.frame.PixelFormat.RGBA_8888,
            java.nio.ByteBuffer.allocate(0))
        assertTrue(SegmentationResult(1, 480, 640, 1, 1, listOf(Surface.SIDEWALK)).matches(frame))
        assertFalse(SegmentationResult(1, 640, 480, 1, 1, listOf(Surface.SIDEWALK)).matches(frame))
    }

    @Test fun busyWorkerKeepsOnlyNewestCameraFrameForBothModels() = runTest {
        for (live in listOf(false, true)) {
            val entered = kotlinx.coroutines.CompletableDeferred<Unit>()
            val release = kotlinx.coroutines.CompletableDeferred<Unit>()
            val detected = mutableListOf<Long>()
            val segmented = mutableListOf<Long>()
            val source = object : com.gormeasistani.perception.frame.FrameSource {
                override val frames = kotlinx.coroutines.flow.flow {
                    emit(testFrame(1))
                    entered.await()
                    for (ts in 2L..10L) emit(testFrame(ts))
                    release.complete(Unit)
                }
            }
            val detector = FakeDetector {
                detected += it.timestampNs
                if (it.timestampNs == 1L) { entered.complete(Unit); release.await() }
                detectionResult(it.timestampNs)
            }
            val pipeline = PerceptionPipeline(source, detector, null, assessor, MonotonicClock { 10_000 },
                100.milliseconds, segmenter = segmenter { segmented += it.timestampNs; mask(it) },
                requireSegmentation = true)
            if (live) pipeline.liveGuidance(100.milliseconds).toList() else pipeline.guidance().toList()
            assertEquals(listOf(1L, 10L), detected)
            assertEquals(detected, segmented)
        }
    }
}
