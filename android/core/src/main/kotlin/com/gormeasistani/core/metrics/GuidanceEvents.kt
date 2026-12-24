package com.gormeasistani.core.metrics

import com.gormeasistani.core.safety.Guidance
import com.gormeasistani.core.time.MonotonicClock
import java.util.concurrent.atomic.AtomicLong

/** Bir oturumun kare, derinlik, watchdog ve uygulama kararları aynı sayacı kullanır. */
class GuidanceEvents(private val latency: LatencyRecorder, private val clock: MonotonicClock) {
    private val sequence = AtomicLong()

    /** Akışa teslimden önce kaydeder. Kimlikli karar ses katmanında yeniden numaralanmaz. */
    fun emitted(guidance: Guidance): Guidance {
        if (guidance.decisionId != null) return guidance
        val id = sequence.incrementAndGet().toString()
        val identified = when (guidance) {
            is Guidance.Warn -> guidance.copy(decisionId = id)
            is Guidance.StopAndScan -> guidance.copy(decisionId = id)
            is Guidance.Clear -> guidance.copy(decisionId = id)
        }
        latency.recordEvent(identified.recordingFrame, PipelineStage.GUIDANCE_EMITTED,
            clock.nowNanos(), identified.recordingDetails())
        return identified
    }
}

val Guidance.recordingFrame: Long?
    get() = if (this is Guidance.StopAndScan && !frameBased) null else sourceFrameTimestampNs

fun Guidance.recordingDetails(): Map<String, String> = buildMap {
    decisionId?.let { put("decision_id", it) }
    put("event_source", if (recordingFrame == null) "NON_FRAME" else "FRAME")
    put("guidance", when (this@recordingDetails) {
        is Guidance.Clear -> "CLEAR"
        is Guidance.Warn -> "WARN"
        is Guidance.StopAndScan -> "STOP_AND_SCAN"
    })
    when (val guidance = this@recordingDetails) {
        is Guidance.StopAndScan -> put("stop_reason", guidance.reason.name)
        is Guidance.Warn -> {
            put("risk", guidance.level.name)
            put("direction", guidance.direction.name)
        }
        is Guidance.Clear -> Unit
    }
}
