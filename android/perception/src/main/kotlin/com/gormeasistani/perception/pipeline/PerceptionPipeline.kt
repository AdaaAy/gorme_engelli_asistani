package com.gormeasistani.perception.pipeline

import com.gormeasistani.core.metrics.GuidanceEvents
import com.gormeasistani.core.metrics.LatencyRecorder
import com.gormeasistani.core.metrics.NoOpLatencyRecorder
import com.gormeasistani.core.metrics.PipelineStage
import com.gormeasistani.core.safety.Guidance
import com.gormeasistani.core.time.MonotonicClock
import com.gormeasistani.perception.depth.DepthProvider
import com.gormeasistani.perception.detection.Detector
import com.gormeasistani.perception.detection.DetectionResult
import com.gormeasistani.perception.frame.Frame
import com.gormeasistani.perception.frame.FrameSource
import com.gormeasistani.perception.risk.RiskAssessor
import com.gormeasistani.perception.segmentation.Segmenter
import kotlin.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Kare → tespit (+ derinlik) → risk → `Guidance` hattı. Yalnızca arayüzleri bilir; hangi
 * model/kaynak kullanıldığına `AppContainer` karar verir.
 *
 * Güvenli varsayılanlar (hepsi `StopAndScan`, asla sessizce `Clear` değil):
 *  - Kare [maxFrameAge]'den eskiyse (hat geride) → `PIPELINE_STALLED`.
 *  - Tespit başarısız olursa → `PIPELINE_STALLED`.
 *  - Derinlik başarısız olursa derinlik yok sayılır; engel varsa değerlendirici
 *    `DEPTH_UNAVAILABLE` üretir.
 *  - Kare kaynağı hata verirse → `CAMERA_UNAVAILABLE`.
 *
 * Yavaş çıkarımda ara kareler atılır (`conflate`): hat her zaman en yeni kareyi işler.
 * Çıkarım ağır olabilir; çağıran tarafta `flowOn(Dispatchers.Default)` ile arka plana alın.
 * Tespit ve derinlik paralel çalışır.
 *
 * @param depth Derinlik kaynağı yoksa null.
 * @param onError Yutulan hatalar buraya bildirilir (loglama çağırana ait).
 */
class PerceptionPipeline(
    private val source: FrameSource,
    private val detector: Detector,
    private val depth: DepthProvider?,
    private val assessor: RiskAssessor,
    private val clock: MonotonicClock,
    private val maxFrameAge: Duration,
    private val latency: LatencyRecorder = NoOpLatencyRecorder,
    private val onError: (Throwable) -> Unit = {},
    private val decisions: GuidanceEvents = GuidanceEvents(latency, clock),
    private val segmenter: Segmenter? = null,
    private val requireSegmentation: Boolean = false,
) {
    init {
        require(maxFrameAge.isPositive()) { "maxFrameAge pozitif olmalı: $maxFrameAge" }
    }

    fun guidance(): Flow<Guidance> = flow {
        assessor.reset()
        var newestTimestamp = Long.MIN_VALUE
        source.frames.conflate().collect { frame ->
            if (frame.timestampNs <= newestTimestamp) {
                assessor.reset()
                recordNonMonotonicFrame(frame)
                emit(finish(stalled(frame)))
            } else {
                newestTimestamp = frame.timestampNs
                emit(process(frame))
            }
        }
    }.catch { cause ->
        onError(cause)
        emit(decisions.emitted(Guidance.StopAndScan(clock.nowNanos(), Guidance.StopAndScan.Reason.CAMERA_UNAVAILABLE, frameBased = false)))
    }

    /**
     * Canlı kamerada tespit, arka plan derinlik çıkarımını beklemez.
     * [depthWithFrame] yalnızca kaynağın kareyle birlikte kopyaladığı derinlik içindir.
     */
    fun liveGuidance(
        depthInterval: Duration,
        onDetection: (DetectionResult) -> Unit = {},
        onDepth: (DepthStatus) -> Unit = {},
        useDepthForGuidance: Boolean = true,
        depthWithFrame: Boolean = false,
    ): Flow<Guidance> = channelFlow {
        require(depthInterval.isPositive())
        assessor.reset()
        val state = Mutex()
        val depthFrames = Channel<Frame>(Channel.RENDEZVOUS)
        var latest: DetectionResult? = null
        var lastFrameAt = clock.nowNanos()
        var lastDecisionAt = lastFrameAt
        var stalled = false
        var nextDepthAt = Long.MIN_VALUE
        var newestTimestamp = Long.MIN_VALUE

        val watchdog = launch {
            while (true) {
                delay((maxFrameAge.inWholeMilliseconds / 2).coerceAtLeast(1))
                state.withLock {
                    val now = clock.nowNanos()
                    if (!stalled && now - lastDecisionAt > maxFrameAge.inWholeNanoseconds) {
                        stalled = true
                        latest = null
                        assessor.reset()
                        val reason = if (now - lastFrameAt > maxFrameAge.inWholeNanoseconds) {
                            Guidance.StopAndScan.Reason.CAMERA_UNAVAILABLE
                        } else {
                            Guidance.StopAndScan.Reason.PIPELINE_STALLED
                        }
                        send(decisions.emitted(Guidance.StopAndScan(now, reason, frameBased = false)))
                    }
                }
            }
        }
        val depthWorker = depth?.takeUnless { depthWithFrame }?.let { provider ->
            launch(Dispatchers.Default) {
                for (frame in depthFrames) {
                    val estimate = estimateDepth(frame, provider)
                    state.withLock {
                        val result = latest
                        val status = when {
                            estimate == null -> DepthStatus.FAILED
                            isStale(frame) -> DepthStatus.STALE
                            result == null || estimate.frameTimestampNs != frame.timestampNs ||
                                result.frameTimestampNs != frame.timestampNs -> DepthStatus.FRAME_CHANGED
                            !useDepthForGuidance -> DepthStatus.NO_RELIABLE_DISTANCE
                            else -> {
                                val refined = assessor.refine(result, estimate)
                                if (refined is Guidance.Warn) {
                                    send(finish(refined))
                                    DepthStatus.ACCEPTED
                                } else {
                                    DepthStatus.NO_RELIABLE_DISTANCE
                                }
                            }
                        }
                        onDepth(status)
                    }
                }
            }
        }
        try {
            source.frames.onEach {
                state.withLock {
                    lastFrameAt = clock.nowNanos()
                }
            }.conflate().collect { frame ->
                state.withLock { latest = null }
                recordFrameStart(frame)
                val ordered = frame.timestampNs > newestTimestamp
                if (!ordered) recordNonMonotonicFrame(frame)
                else newestTimestamp = frame.timestampNs
                val result = if (!ordered || isStale(frame)) null else guarded { detect(frame) }
                if (result?.frameTimestampNs == frame.timestampNs) {
                    latency.record(frame.timestampNs, PipelineStage.INFERENCE_DONE, clock.nowNanos())
                    onDetection(result)
                }
                val semanticValid = result != null && validateSemantics(frame)
                // Kaynağın aynı kareyle kopyaladığı derinlik ek çıkarım beklemez.
                val frameDepth = if (semanticValid && depthWithFrame && useDepthForGuidance) {
                    depth?.let { estimateDepth(frame, it) }
                } else null
                state.withLock {
                    lastDecisionAt = clock.nowNanos()
                    val guidance = if (result == null || result.frameTimestampNs != frame.timestampNs || isStale(frame)) {
                        recordInvalidFrame(frame, result)
                        assessor.reset()
                        stalled(frame)
                    } else if (!semanticValid) {
                        assessor.reset()
                        Guidance.StopAndScan(frame.timestampNs, Guidance.StopAndScan.Reason.LOW_CONFIDENCE)
                    } else {
                        latest = result
                        stalled = false
                        val matchedDepth = frameDepth?.takeIf { it.frameTimestampNs == frame.timestampNs }
                        assessor.update(result, matchedDepth)
                    }
                    if (depthWithFrame) {
                        onDepth(when {
                            isStale(frame) -> DepthStatus.STALE
                            frameDepth == null -> DepthStatus.FAILED
                            frameDepth.frameTimestampNs != frame.timestampNs -> DepthStatus.FRAME_CHANGED
                            guidance is Guidance.Warn -> DepthStatus.ACCEPTED
                            else -> DepthStatus.NO_RELIABLE_DISTANCE
                        })
                    }
                    send(finish(guidance))
                    if (depthWorker != null && latest?.detections?.isNotEmpty() == true &&
                        frame.timestampNs >= nextDepthAt && depthFrames.trySend(frame).isSuccess
                    ) {
                        nextDepthAt = frame.timestampNs + depthInterval.inWholeNanoseconds
                    }
                }
            }
        } finally {
            depthFrames.close()
            depthWorker?.cancel()
            watchdog.cancel()
        }
    }.catch { cause ->
        onError(cause)
        emit(decisions.emitted(Guidance.StopAndScan(clock.nowNanos(), Guidance.StopAndScan.Reason.CAMERA_UNAVAILABLE, frameBased = false)))
    }

    enum class DepthStatus { FAILED, STALE, FRAME_CHANGED, NO_RELIABLE_DISTANCE, ACCEPTED }

    private suspend fun process(frame: Frame): Guidance {
        recordFrameStart(frame)
        if (isStale(frame)) {
            recordInvalidFrame(frame, null)
            return finish(stalled(frame))
        }

        val (detections, depthMap) = coroutineScope {
            val detection = async { guarded { detect(frame) } }
            val depthEstimate = async { depth?.let { provider -> estimateDepth(frame, provider) } }
            detection.await() to depthEstimate.await()
        }
        latency.record(frame.timestampNs, PipelineStage.INFERENCE_DONE, clock.nowNanos())

        if (detections == null || detections.frameTimestampNs != frame.timestampNs || isStale(frame)) {
            recordInvalidFrame(frame, detections)
            assessor.reset()
            return finish(stalled(frame))
        }
        val semanticValid = validateSemantics(frame)
        if (isStale(frame) || !semanticValid) {
            assessor.reset()
            return finish(if (isStale(frame)) stalled(frame) else
                Guidance.StopAndScan(frame.timestampNs, Guidance.StopAndScan.Reason.LOW_CONFIDENCE))
        }
        val matchedDepth = depthMap?.takeIf { it.frameTimestampNs == frame.timestampNs }
        return finish(assessor.update(detections, matchedDepth))
    }

    private fun recordInvalidFrame(frame: Frame, result: DetectionResult?) {
        val reason = when {
            isStale(frame) -> "STALE_FRAME"
            result != null && result.frameTimestampNs != frame.timestampNs -> "DETECTION_FRAME_MISMATCH"
            else -> return // Tespit istisnası detect içinde zaten yazıldı.
        }
        latency.recordEvent(frame.timestampNs, PipelineStage.ANALYSIS_FAILED, clock.nowNanos(),
            mapOf("failure_reason" to reason))
    }

    private fun recordFrameStart(frame: Frame) {
        latency.record(frame.timestampNs, PipelineStage.FRAME_ANALYSIS_STARTED, frame.timestampNs)
        frame.readyAtNs?.let { latency.record(frame.timestampNs, PipelineStage.FRAME_READY, it) }
    }

    private suspend fun detect(frame: Frame): DetectionResult {
        latency.record(frame.timestampNs, PipelineStage.DETECTION_STARTED, clock.nowNanos())
        return try {
            detector.detect(frame)
        } catch (error: Exception) {
            if (error !is CancellationException) {
                latency.recordEvent(frame.timestampNs, PipelineStage.ANALYSIS_FAILED, clock.nowNanos(),
                    mapOf("failure_reason" to "DETECTION_EXCEPTION"))
            }
            throw error
        }
    }

    private fun finish(guidance: Guidance): Guidance = decisions.emitted(guidance)

    private fun recordNonMonotonicFrame(frame: Frame) {
        latency.recordEvent(frame.timestampNs, PipelineStage.ANALYSIS_FAILED, clock.nowNanos(),
            mapOf("failure_reason" to "NON_MONOTONIC_FRAME"))
    }

    private suspend fun validateSemantics(frame: Frame): Boolean {
        if (segmenter == null && !requireSegmentation) return true
        val valid = guarded {
            segmenter?.let { provider ->
                latency.recordEvent(frame.timestampNs, PipelineStage.SEGMENTATION_STARTED, clock.nowNanos(),
                    mapOf("semantic_model" to provider.id))
                val result = provider.segment(frame)
                latency.recordEvent(frame.timestampNs, PipelineStage.SEGMENTATION_FINISHED, clock.nowNanos(),
                    mapOf("semantic_model" to provider.id))
                result.matches(frame) && result.hasPathCandidate()
            }
        } == true
        if (!valid) latency.recordEvent(frame.timestampNs, PipelineStage.ANALYSIS_FAILED, clock.nowNanos(),
            mapOf("failure_reason" to "SEMANTIC_EVIDENCE_UNAVAILABLE_OR_VETO"))
        return valid
    }

    private suspend fun estimateDepth(frame: Frame, provider: DepthProvider) = guarded {
        try {
            provider.estimate(frame).also { estimate ->
                if (estimate == null) {
                    latency.recordEvent(frame.timestampNs, PipelineStage.ANALYSIS_FAILED, clock.nowNanos(),
                        mapOf("failure_reason" to "DEPTH_ESTIMATE_UNAVAILABLE", "depth_provider" to provider.id))
                }
            }
        } catch (error: Exception) {
            if (error !is CancellationException) {
                latency.recordEvent(frame.timestampNs, PipelineStage.ANALYSIS_FAILED, clock.nowNanos(),
                    mapOf("failure_reason" to "DEPTH_ESTIMATION_EXCEPTION", "depth_provider" to provider.id))
            }
            throw error
        }
    }

    private fun stalled(frame: Frame) =
        Guidance.StopAndScan(frame.timestampNs, Guidance.StopAndScan.Reason.PIPELINE_STALLED)

    private fun isStale(frame: Frame): Boolean {
        val age = clock.nowNanos() - frame.timestampNs
        return age < 0 || age > maxFrameAge.inWholeNanoseconds
    }

    /** İptal dışındaki hataları bildirip null döner; hat tek bir hatayla çökmez. */
    private suspend fun <T> guarded(block: suspend () -> T?): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onError(e)
            null
        }
}
