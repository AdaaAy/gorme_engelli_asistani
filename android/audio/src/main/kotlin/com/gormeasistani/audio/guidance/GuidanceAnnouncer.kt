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
 * `AUDIO_STARTED` zamanı, ses çalma / TTS isteği verildiği andır; TTS motorunun gerçekten
 * konuşmaya başladığı an değildir (TTS yolunda gerçek gecikme biraz daha yüksek olabilir).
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
    fun announce(guidance: Guidance) {
        if (!gate.shouldAnnounce(guidance)) return

        val cuePlayed = cueFor(guidance)?.let(cues::play) == true
        if (cuePlayed) markAudioStarted(guidance)

        messages.describe(guidance)?.let { text ->
            speech.speak(text, priorityFor(guidance))
            if (!cuePlayed) markAudioStarted(guidance)
        }
    }

    private fun markAudioStarted(guidance: Guidance) {
        latency.record(guidance.sourceFrameTimestampNs, PipelineStage.AUDIO_STARTED, clock.nowNanos())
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
