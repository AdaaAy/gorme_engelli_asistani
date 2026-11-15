package com.gormeasistani.perception.pipeline

import com.gormeasistani.core.metrics.LatencyRecorder
import com.gormeasistani.core.metrics.NoOpLatencyRecorder
import com.gormeasistani.core.metrics.PipelineStage
import com.gormeasistani.core.safety.Guidance
import com.gormeasistani.core.time.MonotonicClock
import com.gormeasistani.perception.depth.DepthProvider
import com.gormeasistani.perception.detection.Detector
import com.gormeasistani.perception.frame.Frame
import com.gormeasistani.perception.frame.FrameSource
import com.gormeasistani.perception.risk.RiskAssessor
import kotlin.time.Duration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow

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
) {
    init {
        require(maxFrameAge.isPositive()) { "maxFrameAge pozitif olmalı: $maxFrameAge" }
    }

    fun guidance(): Flow<Guidance> = flow {
        assessor.reset()
        source.frames.conflate().collect { frame -> emit(process(frame)) }
    }.catch { cause ->
        onError(cause)
        emit(Guidance.StopAndScan(clock.nowNanos(), Guidance.StopAndScan.Reason.CAMERA_UNAVAILABLE))
    }

    private suspend fun process(frame: Frame): Guidance {
        latency.record(frame.timestampNs, PipelineStage.FRAME_CAPTURED, frame.timestampNs)
        if (isStale(frame)) return finish(frame, stalled(frame))

        val (detections, depthMap) = coroutineScope {
            val detection = async { guarded { detector.detect(frame) } }
            val depthEstimate = async { depth?.let { provider -> guarded { provider.estimate(frame) } } }
            detection.await() to depthEstimate.await()
        }
        latency.record(frame.timestampNs, PipelineStage.INFERENCE_DONE, clock.nowNanos())

        if (detections == null || isStale(frame)) return finish(frame, stalled(frame))
        return finish(frame, assessor.update(detections, depthMap))
    }

    private fun finish(frame: Frame, guidance: Guidance): Guidance {
        latency.record(frame.timestampNs, PipelineStage.GUIDANCE_EMITTED, clock.nowNanos())
        return guidance
    }

    private fun stalled(frame: Frame) =
        Guidance.StopAndScan(frame.timestampNs, Guidance.StopAndScan.Reason.PIPELINE_STALLED)

    private fun isStale(frame: Frame): Boolean =
        clock.nowNanos() - frame.timestampNs > maxFrameAge.inWholeNanoseconds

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
