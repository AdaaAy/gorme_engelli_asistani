package tr.cevre

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class CloudFieldHistoryTest {
    @get:Rule val folder = TemporaryFolder()

    private fun header(provider: String?) = buildJsonObject {
        put("model", "gemini-robotics-er-2-preview")
        put("source", "video")
        if (provider != null) put("provider", provider)
    }

    @Test fun legacyReportsGroupWithStudioAndExportAnExplicitProvider() {
        val legacy = header(null)
        val cloud = header("GOOGLE_CLOUD")
        assertEquals(historyModelLabel(header("AI_STUDIO")), historyModelLabel(legacy))
        assertNotEquals(historyModelLabel(legacy), historyModelLabel(cloud))
        assertEquals("GOOGLE_CLOUD", FieldReport(cloud, FieldMetrics()).export()
            .getValue("session").jsonObject.str("provider"))
        val report = FieldReport(legacy, FieldMetrics()).export()
        assertEquals("AI_STUDIO", report.getValue("session").jsonObject.str("provider"))
        assertFalse(report.getValue("summary").jsonObject.containsKey("estimatedMicros"))
    }

    @Test fun aMalformedEventDoesNotHideTheRestOfTheRecording() {
        val id = "1000_abc"
        val archive = FieldArchive(folder.root)
        val session = JsonObject(header(null) + ("id" to JsonPrimitive(id)))
        archive.start(session)
        File(folder.root, "journey-reports/$id.jsonl").appendText("""{"kind":{}}""" + "\n")
        archive.append(id, fieldEvent(2, "reply", 1, 1200, arrayOf("fresh" to true)))
        archive.append(id, fieldEvent(3, "finish", null, 1400, emptyArray()))
        val report = archive.read(session)
        assertTrue(report.incomplete)
        assertTrue(report.ended)
        assertEquals(1, report.metrics.fresh)
    }

    @Test fun quotaDiagnosticsRemainButCredentialsAndCostFieldsAreNotRecorded() {
        val token = "ya29." + "q".repeat(45)
        val key = "AQ." + "x".repeat(45)
        val reply = fieldEvent(1, "error", 1, 1000, arrayOf(
            "quotaKind" to "MINUTE", "code" to 429, "limitPerMinute" to 5, "retryAfterMs" to 47000L,
            "estimatedMicros" to 137L, "requestLimit" to 5,
            "credential" to token, "text" to "Deneme $key $token Bearer session_secret"
        ))
        assertEquals("MINUTE", reply.str("quotaKind"))
        assertEquals(429L, reply.number("code"))
        assertEquals(5L, reply.number("limitPerMinute"))
        assertEquals(47000L, reply.number("retryAfterMs"))
        assertFalse(reply.containsKey("requestLimit"))
        assertFalse(reply.containsKey("estimatedMicros"))
        assertFalse(reply.toString().contains(key))
        assertFalse(reply.toString().contains(token))
        assertFalse(reply.toString().contains("session_secret"))
    }

    @Test fun quotaPausesExtendTheVisibleWindowWithoutHidingTheActualDelay() {
        val session = JsonObject(header(null) + ("source" to JsonPrimitive("sample")))
        val report = FieldReport(session, FieldMetrics())
        fun event(kind: String, request: Int?, at: Long, vararg fields: Pair<String, Any?>) {
            val entry = fieldEvent(report.events.size + 1, kind, request, at, fields)
            report.events.add(entry)
            report.metrics.add(entry)
        }
        event("scripted", null, 4000, "videoMs" to 4000)
        event("paused", null, 5000, "videoMs" to 5000)
        event("resumed", null, 52000, "videoMs" to 5000)
        event("request", 1, 53000)
        event("speech_queued", 1, 54900, "text" to "Minder.")
        event("speech_started", 1, 55000)
        event("speech_finished", 1, 55700, "reason" to "DONE")
        event("scripted", null, 58000, "videoMs" to 11000)
        event("speech_queued", 2, 70900, "text" to "Terlik.")
        event("speech_started", 2, 71000)
        val matches = requireNotNull(report.sampleSummary)
        assertEquals(51000L, matches[0].jsonObject.number("referenceToSpeechStartMs"))
        assertEquals(47000L, matches[0].jsonObject.number("pausedBeforeSpeechMs"))
        assertEquals("true", matches[0].jsonObject.str("utteranceCompleted"))
        assertEquals("false", matches[1].jsonObject.str("utteranceStarted"))
    }
}
