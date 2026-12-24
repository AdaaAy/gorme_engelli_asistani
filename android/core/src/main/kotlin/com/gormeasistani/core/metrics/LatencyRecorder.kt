package com.gormeasistani.core.metrics

/**
 * Hattın aşamalarından geçen karelerin zaman damgalarını toplar. Zamanı çağıran verir
 * (kayıtçı saat bilmez), böylece `FRAME_ANALYSIS_STARTED` gibi geçmiş bir an da doğru yazılır
 * ve testlerde sahte saat gerekmez.
 */
interface LatencyRecorder {
    /**
     * @param frameTimestampNs Karenin kimliği (`Frame.timestampNs`).
     * @param timeNs Aşamanın gerçekleştiği monoton zaman.
     */
    fun record(frameTimestampNs: Long, stage: PipelineStage, timeNs: Long)

    /** Ek bağlamı desteklemeyen canlı istatistik kayıtçıları aşamayı toplamaya devam eder. */
    fun recordEvent(frameTimestampNs: Long?, stage: PipelineStage, timeNs: Long,
                    details: Map<String, String> = emptyMap()) {
        frameTimestampNs?.let { record(it, stage, timeNs) }
    }
}

/** Ölçüm istenmediğinde kullanılır; hiçbir şey yapmaz. */
object NoOpLatencyRecorder : LatencyRecorder {
    override fun record(frameTimestampNs: Long, stage: PipelineStage, timeNs: Long) = Unit
}

/** Birden fazla kayıtçıya aynı olayı iletir (örn. canlı istatistik + JSONL dosyası). */
class CompositeLatencyRecorder(private val recorders: List<LatencyRecorder>) : LatencyRecorder {
    override fun record(frameTimestampNs: Long, stage: PipelineStage, timeNs: Long) {
        recorders.forEach { it.record(frameTimestampNs, stage, timeNs) }
    }

    override fun recordEvent(frameTimestampNs: Long?, stage: PipelineStage, timeNs: Long,
                             details: Map<String, String>) {
        recorders.forEach { it.recordEvent(frameTimestampNs, stage, timeNs, details) }
    }
}
