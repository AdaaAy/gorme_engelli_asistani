package com.gormeasistani.core.metrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LatencyRecorderTest {

    private fun InMemoryLatencyRecorder.recordPath(frameTs: Long, captured: Long, audio: Long) {
        record(frameTs, PipelineStage.FRAME_ANALYSIS_STARTED, captured)
        record(frameTs, PipelineStage.AUDIO_REQUESTED, audio)
    }

    @Test
    fun endToEnd_isMeasuredPerFrame_inMilliseconds() {
        val recorder = InMemoryLatencyRecorder()
        recorder.recordPath(frameTs = 1, captured = 1_000_000, audio = 51_000_000)
        recorder.recordPath(frameTs = 2, captured = 2_000_000, audio = 262_000_000)

        assertEquals(listOf(50.0, 260.0), recorder.durationsMs(PipelineStage.FRAME_ANALYSIS_STARTED, PipelineStage.AUDIO_REQUESTED))
        assertEquals(260.0, recorder.analysisToAudioRequestStats()!!.p95, 0.0)
    }

    @Test
    fun framesWithoutBothStages_areExcluded() {
        val recorder = InMemoryLatencyRecorder()
        recorder.record(1, PipelineStage.FRAME_ANALYSIS_STARTED, 1_000_000) // ses hiç çalmadı (örn. Clear)

        assertTrue(recorder.durationsMs(PipelineStage.FRAME_ANALYSIS_STARTED, PipelineStage.AUDIO_REQUESTED).isEmpty())
        assertNull(recorder.analysisToAudioRequestStats())
    }

    @Test
    fun duplicateStage_keepsEarliestValue() {
        val recorder = InMemoryLatencyRecorder()
        recorder.record(1, PipelineStage.FRAME_ANALYSIS_STARTED, 0)
        recorder.record(1, PipelineStage.AUDIO_REQUESTED, 10_000_000) // ses sinyali
        recorder.record(1, PipelineStage.AUDIO_REQUESTED, 90_000_000) // sonradan TTS

        assertEquals(listOf(10.0), recorder.durationsMs(PipelineStage.FRAME_ANALYSIS_STARTED, PipelineStage.AUDIO_REQUESTED))
    }

    @Test
    fun capacity_evictsOldestFrame() {
        val recorder = InMemoryLatencyRecorder(capacity = 2)
        recorder.recordPath(frameTs = 1, captured = 0, audio = 1_000_000)
        recorder.recordPath(frameTs = 2, captured = 0, audio = 2_000_000)
        recorder.recordPath(frameTs = 3, captured = 0, audio = 3_000_000)

        assertEquals(listOf(2.0, 3.0), recorder.durationsMs(PipelineStage.FRAME_ANALYSIS_STARTED, PipelineStage.AUDIO_REQUESTED))
    }

    @Test(expected = IllegalArgumentException::class)
    fun capacity_mustBePositive() {
        InMemoryLatencyRecorder(capacity = 0)
    }

    @Test
    fun jsonl_matchesBenchmarkSchemaRequiredFields() {
        val lines = mutableListOf<String>()
        JsonlLatencyRecorder("run-1", lines::add).record(123, PipelineStage.INFERENCE_DONE, 456)

        assertEquals(
            """{"run_id":"run-1","frame_ts_ns":123,"stage":"INFERENCE_DONE","t_ns":456}""",
            lines.single(),
        )
    }

    @Test
    fun jsonl_escapesRunId() {
        val lines = mutableListOf<String>()
        JsonlLatencyRecorder("a\"b\\c", lines::add).record(1, PipelineStage.FRAME_ANALYSIS_STARTED, 2)

        assertTrue(lines.single().startsWith("""{"run_id":"a\"b\\c","""))
    }

    @Test
    fun jsonl_preservesDecisionContextAndNullFrame() {
        val lines = mutableListOf<String>()
        JsonlLatencyRecorder("run", lines::add).recordEvent(null, PipelineStage.AUDIO_SUPPRESSED, 10,
            mapOf("decision_id" to "2", "filter_reason" to "SPEECH_BUSY", "note" to "\u0001"))
        assertTrue(lines.single().contains("\"frame_ts_ns\":null"))
        assertTrue(lines.single().contains("\"decision_id\":\"2\""))
        assertTrue(lines.single().contains("\"filter_reason\":\"SPEECH_BUSY\""))
        assertTrue(lines.single().contains("\\u0001"))
    }

    @Test
    fun guidanceIdsAreSharedByFrameAndNonFrameProducersAndPreservedOnDelivery() {
        val lines = mutableListOf<String>()
        val recorder = JsonlLatencyRecorder("run", lines::add)
        val events = GuidanceEvents(recorder, com.gormeasistani.core.time.MonotonicClock { 10 })
        val clear = events.emitted(com.gormeasistani.core.safety.Guidance.Clear(1))
        val stop = events.emitted(com.gormeasistani.core.safety.Guidance.StopAndScan(10,
            com.gormeasistani.core.safety.Guidance.StopAndScan.Reason.CAMERA_UNAVAILABLE, frameBased = false))
        assertEquals("1", clear.decisionId)
        assertEquals("2", stop.decisionId)
        assertEquals(stop, events.emitted(stop))
        assertEquals(2, lines.size)
        assertTrue(lines.last().contains("\"frame_ts_ns\":null"))
        assertTrue(lines.last().contains("\"stop_reason\":\"CAMERA_UNAVAILABLE\""))
    }

    @Test
    fun composite_forwardsToAll() {
        val first = InMemoryLatencyRecorder()
        val second = InMemoryLatencyRecorder()
        val composite = CompositeLatencyRecorder(listOf(first, second))
        composite.record(1, PipelineStage.FRAME_ANALYSIS_STARTED, 0)
        composite.record(1, PipelineStage.AUDIO_REQUESTED, 5_000_000)

        assertEquals(5.0, first.analysisToAudioRequestStats()!!.p95, 0.0)
        assertEquals(5.0, second.analysisToAudioRequestStats()!!.p95, 0.0)
    }
}
