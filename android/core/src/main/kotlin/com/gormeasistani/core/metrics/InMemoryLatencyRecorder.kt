package com.gormeasistani.core.metrics

import java.util.EnumMap

/**
 * Son [capacity] karenin aşama zamanlarını bellekte tutar ve süre/yüzdelik hesaplar.
 * Bellek sınırlıdır: kapasite dolunca en eski kare atılır.
 *
 * Thread-safe: kare hattı ve ses katmanı farklı thread'lerden yazar.
 */
class InMemoryLatencyRecorder(private val capacity: Int = DEFAULT_CAPACITY) : LatencyRecorder {

    init {
        require(capacity > 0) { "capacity > 0 olmalı: $capacity" }
    }

    private val frames = object : LinkedHashMap<Long, MutableMap<PipelineStage, Long>>() {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<Long, MutableMap<PipelineStage, Long>>,
        ): Boolean = size > capacity
    }

    /** Aynı aşama iki kez yazılırsa ilk (en erken) değer korunur. */
    override fun record(frameTimestampNs: Long, stage: PipelineStage, timeNs: Long) {
        synchronized(frames) {
            frames
                .getOrPut(frameTimestampNs) { EnumMap(PipelineStage::class.java) }
                .putIfAbsent(stage, timeNs)
        }
    }

    /** Her iki aşaması da kaydedilmiş karelerin `from` → `to` süreleri (ms). */
    fun durationsMs(from: PipelineStage, to: PipelineStage): List<Double> =
        synchronized(frames) {
            frames.values.mapNotNull { stages ->
                val start = stages[from]
                val end = stages[to]
                if (start != null && end != null) (end - start) / NANOS_PER_MILLI else null
            }
        }

    /** Örnek yoksa null. */
    fun stats(from: PipelineStage, to: PipelineStage): LatencyStats? =
        durationsMs(from, to).takeIf { it.isNotEmpty() }?.let(::LatencyStats)

    /** Hedef metrik: `FRAME_ANALYSIS_STARTED` → `AUDIO_REQUESTED`. */
    fun analysisToAudioRequestStats(): LatencyStats? = stats(PipelineStage.FRAME_ANALYSIS_STARTED, PipelineStage.AUDIO_REQUESTED)

    private companion object {
        const val DEFAULT_CAPACITY = 10_000
        const val NANOS_PER_MILLI = 1_000_000.0
    }
}
