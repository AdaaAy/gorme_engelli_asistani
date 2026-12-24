package com.gormeasistani.core.metrics

import kotlin.math.ceil

/** Algılama hattının aşamaları. Benchmark JSONL şemasındaki `stage` alanıyla aynı adlar. */
enum class PipelineStage {
    SESSION_STARTED,
    SESSION_ENDED,
    ANALYSIS_FAILED,
    CAMERA_FRAME_AVAILABLE,
    FRAME_ANALYSIS_STARTED,
    FRAME_READY,
    DETECTION_STARTED,
    MODEL_INFERENCE_STARTED,
    MODEL_INFERENCE_FINISHED,
    SEGMENTATION_STARTED,
    SEGMENTATION_FINISHED,
    SENSOR_STATUS,
    INFERENCE_DONE,
    GUIDANCE_EMITTED,
    DECISION_EVALUATED,
    AUDIO_REQUESTED,
    AUDIO_SUPPRESSED,
    AUDIO_UNAVAILABLE,
}

/**
 * Gecikme örneklerinden yüzdelik hesaplar. Hedefimiz ortalama değil kötü durum (P95 < 250 ms),
 * bu yüzden ortalama bilerek sunulmuyor.
 */
class LatencyStats(samplesMs: Collection<Double>) {
    private val sorted = samplesMs.sorted()

    val count: Int get() = sorted.size

    /** Nearest-rank yöntemi: Python tarafındaki `numpy.percentile(..., method="inverted_cdf")` ile aynı. */
    fun percentile(p: Double): Double {
        require(p in 0.0..100.0) { "p 0..100 aralığında olmalı: $p" }
        check(sorted.isNotEmpty()) { "Örnek yok" }
        val rank = ceil(p / 100.0 * sorted.size).toInt().coerceIn(1, sorted.size)
        return sorted[rank - 1]
    }

    val p50: Double get() = percentile(50.0)
    val p95: Double get() = percentile(95.0)
    val max: Double get() = sorted.last()
}
