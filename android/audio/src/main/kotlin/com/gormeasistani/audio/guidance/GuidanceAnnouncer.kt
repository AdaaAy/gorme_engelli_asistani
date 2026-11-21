package com.gormeasistani.audio.guidance

import com.gormeasistani.audio.AlertCue
import com.gormeasistani.audio.AlertCuePlayer
import com.gormeasistani.audio.SpeechOutput
import com.gormeasistani.audio.SpeechPriority
import com.gormeasistani.core.metrics.LatencyRecorder
import com.gormeasistani.core.metrics.NoOpLatencyRecorder
import com.gormeasistani.core.metrics.PipelineStage
import com.gormeasistani.core.model.Direction
import com.gormeasistani.core.safety.Guidance
import com.gormeasistani.core.safety.Risk
import com.gormeasistani.core.time.MonotonicClock

/**
 * `Guidance`'ı sese çevirir. Sıra (güvenlik ilkesi 4): önce önceden kayıtlı kısa ses
 * (düşük gecikme), ardından ayrıntıyı TTS söyler. Ses yüklü değilse TTS tek başına söyler.
 *
 * `AUDIO_REQUESTED`, motorun kabul ettiği ilk isteğin çağrı anını ölçer.
 *
 * Tek thread'den çağrılmalıdır.
 */
class GuidanceAnnouncer(
    private val cues: AlertCuePlayer,
    private val speech: SpeechOutput,
    private val messages: GuidanceMessages,
    private val gate: AnnouncementGate,
    private val clock: MonotonicClock,
    private val latency: LatencyRecorder = NoOpLatencyRecorder,
) {
    private var decisionSequence = 0L
    private var details: Map<String, String> = emptyMap()

    fun announce(guidance: Guidance) {
        details = buildMap {
            put("decision_id", (++decisionSequence).toString())
            put("event_source", if (guidance is Guidance.StopAndScan && !guidance.frameBased) "NON_FRAME" else "FRAME")
            put("guidance", when (guidance) {
                is Guidance.Clear -> "CLEAR"
                is Guidance.Warn -> "WARN"
                is Guidance.StopAndScan -> "STOP_AND_SCAN"
            })
            if (guidance is Guidance.StopAndScan) put("stop_reason", guidance.reason.name)
            if (guidance is Guidance.Warn) {
                put("risk", guidance.level.name)
                put("direction", guidance.direction.name)
            }
        }
        record(guidance, PipelineStage.DECISION_EVALUATED, clock.nowNanos())
        if (guidance is Guidance.Clear) {
            gate.shouldAnnounce(guidance)
            return
        }
        val criticalObstacle = guidance is Guidance.Warn && guidance.level == Risk.CRITICAL
        val speechBusy = speech.isSpeaking && !criticalObstacle && !guidance.isPerceptionInterrupted()
        val suppression = if (speechBusy) "SPEECH_BUSY" else gate.suppressionReason(guidance)
        if (suppression != null) {
            record(guidance, PipelineStage.AUDIO_SUPPRESSED, clock.nowNanos(), "filter_reason" to suppression)
            return
        }

        val cue = cueFor(guidance)
        val cueRequestAt = clock.nowNanos()
        val cueAccepted = cue != null && cues.play(cue)
        if (cueAccepted) record(guidance, PipelineStage.AUDIO_REQUESTED, cueRequestAt, "audio_channel" to "CUE")

        val text = messages.describe(guidance)
        val speechRequestAt = clock.nowNanos()
        val speechAccepted = text != null && speech.speak(text, priorityFor(guidance))
        if (!cueAccepted) {
            if (speechAccepted) {
                record(guidance, PipelineStage.AUDIO_REQUESTED, speechRequestAt, "audio_channel" to "TTS")
            } else {
                record(guidance, PipelineStage.AUDIO_UNAVAILABLE, clock.nowNanos(), "failure_reason" to "NO_AUDIO_ACCEPTED")
            }
        }
    }

    private fun record(guidance: Guidance, stage: PipelineStage, timeNs: Long,
                       vararg extra: Pair<String, String>) {
        val frame = if (guidance is Guidance.StopAndScan && !guidance.frameBased) null
                    else guidance.sourceFrameTimestampNs
        latency.recordEvent(frame, stage, timeNs, details + extra)
    }

    private fun cueFor(guidance: Guidance): AlertCue? = when (guidance) {
        is Guidance.Warn -> when {
            guidance.level == Risk.CRITICAL -> AlertCue.STOP
            else -> directionCue(guidance.direction)
        }
        is Guidance.StopAndScan -> AlertCue.STOP_AND_SCAN
        is Guidance.Clear -> null
    }

    private fun directionCue(direction: Direction): AlertCue = when (direction) {
        Direction.LEFT, Direction.SLIGHT_LEFT -> AlertCue.OBSTACLE_LEFT
        Direction.AHEAD -> AlertCue.OBSTACLE_AHEAD
        Direction.SLIGHT_RIGHT, Direction.RIGHT -> AlertCue.OBSTACLE_RIGHT
    }

    /** Yüksek riskli uyarı ve StopAndScan konuşmayı keser; düşük riskli uyarı sıraya girer. */
    private fun priorityFor(guidance: Guidance): SpeechPriority = when (guidance) {
        is Guidance.Warn ->
            if (guidance.level >= Risk.HIGH) SpeechPriority.CRITICAL else SpeechPriority.NORMAL
        is Guidance.StopAndScan -> SpeechPriority.CRITICAL
        is Guidance.Clear -> SpeechPriority.NORMAL
    }
}
