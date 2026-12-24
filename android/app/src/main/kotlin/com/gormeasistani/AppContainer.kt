package com.gormeasistani

import android.content.Context
import android.util.Log
import com.gormeasistani.audio.AndroidTtsSpeaker
import com.gormeasistani.audio.SpeechOutput
import com.gormeasistani.audio.AlertCue
import com.gormeasistani.audio.SoundPoolCuePlayer
import com.gormeasistani.audio.guidance.AnnouncementGate
import com.gormeasistani.audio.guidance.GuidanceAnnouncer
import com.gormeasistani.audio.guidance.ResourceGuidanceMessages
import com.gormeasistani.core.metrics.GuidanceEvents
import com.gormeasistani.core.metrics.JsonlLatencyRecorder
import com.gormeasistani.core.metrics.PipelineStage
import com.gormeasistani.core.metrics.LatencyRecorder
import com.gormeasistani.core.metrics.NoOpLatencyRecorder
import com.gormeasistani.core.model.Meters
import com.gormeasistani.core.safety.Guidance
import com.gormeasistani.perception.frame.FrameSource
import com.gormeasistani.perception.camera.CameraSession
import com.gormeasistani.perception.detection.DetectionResult
import com.gormeasistani.perception.onnx.OnnxDetector
import com.gormeasistani.perception.onnx.OnnxMetricDepth
import com.gormeasistani.perception.onnx.OnnxSegmenter
import com.gormeasistani.perception.onnx.SemanticCandidate
import com.gormeasistani.perception.segmentation.Segmenter
import com.gormeasistani.perception.pipeline.PerceptionPipeline
import com.gormeasistani.perception.risk.RiskThresholds
import com.gormeasistani.perception.risk.TemporalRiskAssessor
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import com.gormeasistani.perception.arcore.ArCoreDepthProvider
import com.gormeasistani.perception.arcore.ArCoreFrameSource
import com.gormeasistani.perception.depth.Availability
import com.gormeasistani.core.time.MonotonicClock
import com.gormeasistani.core.time.SystemMonotonicClock
import com.gormeasistani.perception.depth.DepthProvider

/**
 * Elle bağımlılık enjeksiyonu (DI). Hangi arayüze hangi uygulamanın verileceğine
 * yalnızca burada karar verilir; örneğin benchmark sonrası `Detector` için YOLO yerine
 * MobileNet seçilirse değişen tek satır burasıdır.
 *
 * Neden Hilt değil: başlangıçta annotation processing ve kod üretimi karmaşıklığı
 * eklemeden aynı faydayı sağlıyor. Proje büyürse Hilt'e geçilebilir.
 */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    /**
     * Toplu taşıma (ESHOT) modu bu sürümde açık mı? Flavor ile belirlenir (`bitirme` kapalı,
     * `tubitak` açık). Kapalıyken transit nesneleri hiç oluşturulmamalı ve UI girişi
     * gösterilmemeli. Engel uyarısı yolu bu bayraktan etkilenmez.
     */
    val transitEnabled: Boolean = BuildConfig.TRANSIT_ENABLED

    // Android Location.elapsedRealtimeNanos ile aynı saat tabanı kullanılmalıdır.
    val transitClock = MonotonicClock { android.os.SystemClock.elapsedRealtimeNanos() }
    val transitRoute by lazy {
        check(transitEnabled)
        com.gormeasistani.transit.Bundled619Route(appContext).load()
    }
    val transitLocation by lazy {
        check(transitEnabled)
        com.gormeasistani.transit.PhoneTransitLocation(appContext)
    }

    /** Gecikme ölçümü ve kare zaman damgaları için tek ortak saat. */
    val clock: MonotonicClock = SystemMonotonicClock

    val speech: SpeechOutput by lazy { AndroidTtsSpeaker(appContext) }
    val photoTextReader by lazy { com.gormeasistani.perception.ocr.PhotoTextReader(appContext) }

    /** Yalnızca destekleyen cihazda kullanılır; önce `availability()` sorulmalı. */
    val arCoreDepth: DepthProvider by lazy { ArCoreDepthProvider(appContext) }

    // Fiziksel mesafe ve false-safe doğrulaması yapılana kadar ARCore da anons yetkisi almaz.
    private val depthValidatedForGuidance = false

    private fun createSegmenter(latency: LatencyRecorder): Segmenter? = try {
        if (BuildConfig.SEMANTIC_CANDIDATE == "none") null
        else OnnxSegmenter(appContext, SemanticCandidate.valueOf(BuildConfig.SEMANTIC_CANDIDATE))
    } catch (error: Exception) {
        logPerceptionError(error)
        latency.recordEvent(null, PipelineStage.ANALYSIS_FAILED, clock.nowNanos(),
            mapOf("failure_reason" to "SEGMENTATION_INITIALIZATION_FAILED",
                "semantic_candidate" to BuildConfig.SEMANTIC_CANDIDATE))
        null
    }

    fun createDetector(extended: Boolean, latency: LatencyRecorder = NoOpLatencyRecorder) =
        OnnxDetector(appContext, if (extended) "yoloe" else "yolo", clock, latency)

    fun createFrameSource(availability: Availability?, depthEnabled: Boolean): FrameSource =
        if (depthEnabled && availability == Availability.Supported) ArCoreFrameSource(clock)
        else CameraSession(clock)

    suspend fun runPerception(
        source: FrameSource,
        extendedDetector: Boolean,
        depthComputationEnabled: Boolean = true,
        onDetection: (DetectionResult) -> Unit,
        onDepth: (PerceptionPipeline.DepthStatus) -> Unit,
        onGuidance: (Guidance) -> Unit,
    ) {
        // Her debug algılama çalıştırması ayrı bir benchmark oturumudur.
        val latency = if (BuildConfig.DEBUG) {
            val depthMode = when {
                source is ArCoreFrameSource -> "arcore"
                depthComputationEnabled -> "on"
                else -> "off"
            }
            JsonlLatencyRecorder("${UUID.randomUUID()}-depth-$depthMode") { Log.i("PerceptionLatency", it) }.also {
                it.recordEvent(null, PipelineStage.SESSION_STARTED, clock.nowNanos(),
                    benchmarkSession(appContext, source, extendedDetector, depthComputationEnabled))
            }
        } else {
            NoOpLatencyRecorder
        }
        val decisions = GuidanceEvents(latency, clock)
        val camera = source as? CameraSession
        val arCore = source as? ArCoreFrameSource
        val cues = SoundPoolCuePlayer(appContext, mapOf(
            AlertCue.STOP to R.raw.perception_stop,
            AlertCue.STOP_AND_SCAN to R.raw.perception_stop,
        ))
        val announcer = GuidanceAnnouncer(
            cues, speech, ResourceGuidanceMessages(appContext),
            AnnouncementGate(clock, repeatInterval = 6.seconds, minimumGap = 4.seconds,
                stopRepeatInterval = 15.seconds), clock, latency, decisions,
        )
        try {
            camera?.startLatencyRecording(latency)
            arCore?.startLatencyRecording(latency)
            flow {
                createDetector(extendedDetector, latency).use { detector ->
                    createSegmenter(latency).use { segmenter ->
                        val depth = arCore ?: if (!depthComputationEnabled || !BuildConfig.DEBUG) null else try {
                            OnnxMetricDepth(appContext)
                        } catch (error: Exception) {
                            logPerceptionError(error)
                            latency.recordEvent(null, PipelineStage.ANALYSIS_FAILED, clock.nowNanos(),
                                mapOf("failure_reason" to "DEPTH_INITIALIZATION_FAILED"))
                            null
                        }
                        depth.use {
                            val thresholds = RiskThresholds(
                                confirmedConfidence = .5f, uncertainConfidence = .15f,
                                windowFrames = 3, requiredHits = 2,
                                criticalWithin = Meters(1.0), highWithin = Meters(2.0),
                                mediumWithin = Meters(4.0), aheadHalfWidth = .15f, slightHalfWidth = .30f,
                            )
                            emitAll(PerceptionPipeline(
                                source, detector, depth, TemporalRiskAssessor(thresholds),
                                clock, 250.milliseconds, latency = latency, onError = ::logPerceptionError,
                                decisions = decisions,
                                segmenter = segmenter, requireSegmentation = true,
                            ).liveGuidance(
                                700.milliseconds, onDetection, onDepth,
                                // ONNX metre tahminlerinin doğrulaması bekliyor.
                                useDepthForGuidance = arCore != null && depthValidatedForGuidance,
                                depthWithFrame = arCore != null,
                            ))
                        }
                    }
                }
            }.catch { error ->
                logPerceptionError(error)
                latency.recordEvent(null, PipelineStage.ANALYSIS_FAILED, clock.nowNanos(),
                    mapOf("failure_reason" to "PIPELINE_EXCEPTION"))
                emit(decisions.emitted(Guidance.StopAndScan(clock.nowNanos(), Guidance.StopAndScan.Reason.PIPELINE_STALLED, frameBased = false)))
            }.flowOn(Dispatchers.Default).collect {
                onGuidance(it)
                announcer.announce(it)
            }
            awaitCancellation()
        } finally {
            latency.recordEvent(null, PipelineStage.SESSION_ENDED, clock.nowNanos())
            camera?.stopLatencyRecording(latency)
            arCore?.stopLatencyRecording(latency)
            speech.stop()
            cues.release()
        }
    }

    private fun logPerceptionError(error: Throwable) {
        android.util.Log.e("GormeAsistani", "Algılama hatası", error)
    }
}
