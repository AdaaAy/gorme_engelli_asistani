package com.gormeasistani.audio.guidance

import com.gormeasistani.audio.AlertCue
import com.gormeasistani.audio.SpeechPriority
import com.gormeasistani.core.metrics.InMemoryLatencyRecorder
import com.gormeasistani.core.metrics.PipelineStage
import com.gormeasistani.core.model.Direction
import com.gormeasistani.core.model.Meters
import com.gormeasistani.core.safety.Guidance
import com.gormeasistani.core.safety.Guidance.StopAndScan.Reason
import com.gormeasistani.core.safety.Risk
import com.gormeasistani.core.time.MonotonicClock
import kotlin.time.Duration.Companion.seconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidanceAnnouncerTest {
    private var nowNs = 0L
    private val clock = MonotonicClock { nowNs }
    private val log = EventLog()
    private val cues = FakeCuePlayer(log)
    private val speech = FakeSpeech(log)
    private val latency = InMemoryLatencyRecorder()

    private val announcer = GuidanceAnnouncer(
        cues = cues,
        speech = speech,
        messages = { guidance -> if (guidance is Guidance.Clear) null else "mesaj" },
        gate = AnnouncementGate(clock, repeatInterval = 3.seconds),
        clock = clock,
        latency = latency,
    )

    private fun warn(level: Risk, direction: Direction = Direction.AHEAD, frameTs: Long = 0) =
        Guidance.Warn(frameTs, level, direction, Meters(1.0))

    @Test
    fun recordsSeparateDecisionsAndExplicitNonFrameInterruption() {
        data class Recorded(val frame: Long?, val stage: PipelineStage, val details: Map<String, String>)
        val events = mutableListOf<Recorded>()
        val recorder = object : com.gormeasistani.core.metrics.LatencyRecorder {
            override fun record(frameTimestampNs: Long, stage: PipelineStage, timeNs: Long) = Unit
            override fun recordEvent(frameTimestampNs: Long?, stage: PipelineStage, timeNs: Long,
                                     details: Map<String, String>) {
                events += Recorded(frameTimestampNs, stage, details)
            }
        }
        val subject = GuidanceAnnouncer(cues, speech, { "mesaj" },
            AnnouncementGate(clock, 3.seconds), clock, recorder)
        subject.announce(Guidance.StopAndScan(1, Reason.LOW_CONFIDENCE))
        subject.announce(Guidance.StopAndScan(1, Reason.DEPTH_UNAVAILABLE))
        subject.announce(Guidance.StopAndScan(99, Reason.CAMERA_UNAVAILABLE, frameBased = false))
        val decisions = events.filter { it.stage == PipelineStage.DECISION_EVALUATED }
        assertEquals(listOf("1", "2", "3"), decisions.map { it.details["decision_id"] })
        assertEquals(listOf(1L, 1L, null), decisions.map { it.frame })
        assertEquals("NON_FRAME", decisions.last().details["event_source"])
        assertEquals("CAMERA_UNAVAILABLE", decisions.last().details["stop_reason"])
        val suppressed = events.single { it.stage == PipelineStage.AUDIO_SUPPRESSED }
        assertEquals("2", suppressed.details["decision_id"])
        assertEquals("STOP_REPEAT_INTERVAL", suppressed.details["filter_reason"])
    }

    @Test
    fun preservesProducerDecisionIdThroughAudioOutcome() {
        val lines = mutableListOf<String>()
        val recorder = com.gormeasistani.core.metrics.JsonlLatencyRecorder("shared", lines::add)
        val decisions = com.gormeasistani.core.metrics.GuidanceEvents(recorder, clock)
        decisions.emitted(Guidance.Clear(0)) // Ses katmanına teslim edilmeyen önceki karar.
        val produced = decisions.emitted(warn(Risk.CRITICAL, frameTs = 7))
        val subject = GuidanceAnnouncer(cues, speech, { "mesaj" },
            AnnouncementGate(clock, 3.seconds), clock, recorder, decisions)
        subject.announce(produced)
        assertEquals("2", produced.decisionId)
        assertEquals(2, lines.count { it.contains("GUIDANCE_EMITTED") })
        for (stage in listOf("DECISION_EVALUATED", "AUDIO_REQUESTED")) {
            assertTrue(lines.single { it.contains(stage) }.contains("\"decision_id\":\"2\""))
        }
    }

    @Test
    fun cueIsPlayedBeforeSpeech() {
        announcer.announce(warn(Risk.MEDIUM))

        assertEquals(listOf("cue:OBSTACLE_AHEAD", "speak:NORMAL"), log.events)
    }

    @Test
    fun criticalWarn_playsStopCue_andFlushesSpeech() {
        announcer.announce(warn(Risk.CRITICAL))

        assertEquals(listOf(AlertCue.STOP), cues.played)
        assertEquals(SpeechPriority.CRITICAL, speech.spoken.single().second)
    }

    @Test
    fun highWarn_flushesSpeech_butUsesDirectionCue() {
        announcer.announce(warn(Risk.HIGH, Direction.SLIGHT_LEFT))

        assertEquals(listOf(AlertCue.OBSTACLE_LEFT), cues.played)
        assertEquals(SpeechPriority.CRITICAL, speech.spoken.single().second)
    }

    @Test
    fun lowRiskWarn_queuesSpeechWithoutInterrupting() {
        announcer.announce(warn(Risk.LOW, Direction.RIGHT))

        assertEquals(listOf(AlertCue.OBSTACLE_RIGHT), cues.played)
        assertEquals(SpeechPriority.NORMAL, speech.spoken.single().second)
    }

    @Test
    fun stopAndScan_playsCue_andFlushesSpeech() {
        announcer.announce(Guidance.StopAndScan(0, Reason.LOW_CONFIDENCE))

        assertEquals(listOf(AlertCue.STOP_AND_SCAN), cues.played)
        assertEquals(SpeechPriority.CRITICAL, speech.spoken.single().second)
    }

    @Test
    fun pipelineStall_interruptsOngoingSpeech() {
        speech.isSpeaking = true

        announcer.announce(Guidance.StopAndScan(0, Reason.PIPELINE_STALLED))

        assertEquals(listOf("cue:STOP_AND_SCAN", "speak:CRITICAL"), log.events)
    }

    @Test
    fun cueUnavailable_fallsBackToSpeechOnly() {
        cues.canPlay = false

        announcer.announce(warn(Risk.CRITICAL))

        assertTrue(cues.played.isEmpty())
        assertEquals(1, speech.spoken.size)
    }

    @Test
    fun clear_saysNothing() {
        announcer.announce(Guidance.Clear(0))

        assertTrue(log.events.isEmpty())
    }

    @Test
    fun repeatedIdenticalGuidance_isAnnouncedOnce() {
        repeat(10) { announcer.announce(warn(Risk.MEDIUM)) }

        assertEquals(1, speech.spoken.size)
        assertEquals(1, cues.played.size)
    }

    @Test
    fun audioRequested_isRecordedOnce_againstSourceFrame() {
        latency.record(frameTimestampNs = 7, stage = PipelineStage.FRAME_ANALYSIS_STARTED, timeNs = 0)
        nowNs = 30_000_000

        announcer.announce(warn(Risk.MEDIUM, frameTs = 7))

        // Hem ses sinyali hem TTS çağrıldı ama süre ilk sesten (30 ms) ölçülür.
        assertEquals(
            listOf(30.0),
            latency.durationsMs(PipelineStage.FRAME_ANALYSIS_STARTED, PipelineStage.AUDIO_REQUESTED),
        )
    }

    @Test
    fun audioRequested_isRecordedOnSpeechFallbackToo() {
        cues.canPlay = false
        latency.record(frameTimestampNs = 7, stage = PipelineStage.FRAME_ANALYSIS_STARTED, timeNs = 0)
        nowNs = 80_000_000

        announcer.announce(warn(Risk.MEDIUM, frameTs = 7))

        assertEquals(
            listOf(80.0),
            latency.durationsMs(PipelineStage.FRAME_ANALYSIS_STARTED, PipelineStage.AUDIO_REQUESTED),
        )
    }

    @Test
    fun repeatedWarning_isCountedAsSuppressed() {
        announcer.announce(warn(Risk.MEDIUM, frameTs = 7))
        latency.record(8, PipelineStage.FRAME_ANALYSIS_STARTED, 0)
        nowNs = 30_000_000

        announcer.announce(warn(Risk.MEDIUM, frameTs = 8))

        assertEquals(listOf(30.0), latency.durationsMs(
            PipelineStage.FRAME_ANALYSIS_STARTED, PipelineStage.AUDIO_SUPPRESSED,
        ))
        assertTrue(latency.durationsMs(
            PipelineStage.FRAME_ANALYSIS_STARTED, PipelineStage.AUDIO_REQUESTED,
        ).isEmpty())
    }

    @Test
    fun rejectedCueAndSpeech_areCountedAsUnavailable() {
        cues.canPlay = false
        speech.acceptsSpeech = false
        latency.record(7, PipelineStage.FRAME_ANALYSIS_STARTED, 0)
        nowNs = 30_000_000

        announcer.announce(warn(Risk.MEDIUM, frameTs = 7))

        assertEquals(listOf(30.0), latency.durationsMs(
            PipelineStage.FRAME_ANALYSIS_STARTED, PipelineStage.AUDIO_UNAVAILABLE,
        ))
        assertTrue(latency.durationsMs(
            PipelineStage.FRAME_ANALYSIS_STARTED, PipelineStage.AUDIO_REQUESTED,
        ).isEmpty())
    }

    @Test
    fun newCriticalObstacle_interruptsSpeechDuringLiveCooldown() {
        val subject = GuidanceAnnouncer(cues, speech, { "mesaj" },
            AnnouncementGate(clock, 6.seconds, 4.seconds, 15.seconds), clock, latency)
        subject.announce(warn(Risk.MEDIUM))
        speech.isSpeaking = true
        nowNs = 1.seconds.inWholeNanoseconds

        subject.announce(warn(Risk.CRITICAL, frameTs = 1))

        assertEquals(listOf("cue:OBSTACLE_AHEAD", "speak:NORMAL",
            "cue:STOP", "speak:CRITICAL"), log.events)
    }

    @Test
    fun liveStopReminder_survivesReasonChangesAndSpeech() {
        val subject = GuidanceAnnouncer(cues, speech, { "mesaj" },
            AnnouncementGate(clock, 6.seconds, 4.seconds, 15.seconds), clock, latency)
        subject.announce(Guidance.StopAndScan(0, Reason.PIPELINE_STALLED))
        speech.isSpeaking = true
        nowNs = 1.seconds.inWholeNanoseconds
        subject.announce(Guidance.StopAndScan(1, Reason.CAMERA_UNAVAILABLE))
        speech.isSpeaking = false
        nowNs = 14.seconds.inWholeNanoseconds
        subject.announce(Guidance.StopAndScan(2, Reason.DEPTH_UNAVAILABLE))
        assertEquals(listOf("cue:STOP_AND_SCAN", "speak:CRITICAL"), log.events)

        nowNs = 15.seconds.inWholeNanoseconds
        subject.announce(Guidance.StopAndScan(3, Reason.DEPTH_UNAVAILABLE))

        assertEquals(listOf("cue:STOP_AND_SCAN", "speak:CRITICAL",
            "cue:STOP_AND_SCAN", "speak:CRITICAL"), log.events)
    }

    @Test
    fun recoveryDuringSpeech_allowsTheNextInterruption() {
        announcer.announce(Guidance.StopAndScan(0, Reason.PIPELINE_STALLED))
        speech.isSpeaking = true
        announcer.announce(Guidance.Clear(1))
        announcer.announce(Guidance.StopAndScan(2, Reason.PIPELINE_STALLED))
        assertEquals(2, cues.played.size)
    }
}
