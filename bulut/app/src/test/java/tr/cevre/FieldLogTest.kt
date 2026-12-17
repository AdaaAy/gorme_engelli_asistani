package tr.cevre

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FieldLogTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun requestCadenceAndHeadingCoverOnlyRecordedSamples() {
        val first = FieldMetrics()
        first.add(fieldEvent(1, "request", 1, 800, arrayOf("gapMs" to 0, "headingKnown" to false)))
        first.add(fieldEvent(2, "request", 2, 12910, arrayOf("gapMs" to 12110, "headingKnown" to true)))
        val next = FieldMetrics()
        next.add(fieldEvent(1, "request", 1, 600, emptyArray()))
        next.add(fieldEvent(2, "request", 2, 12720, arrayOf("gapMs" to 12120, "headingKnown" to false)))
        first.merge(next)
        val data = first.json()
        val gaps = data.getValue("requestGapMs").jsonObject
        assertEquals(2L, gaps.number("samples"))
        assertEquals(12120L, gaps.number("p95"))
        assertEquals(1L, data.number("requestsWithHeading"))
        assertEquals(3L, data.number("requestsWithHeadingStatus"))
    }

    @Test fun comparisonsKeepVersionsAndIntervalsSeparate() {
        fun run(version: String, ms: Long) = comparisonLabel(buildJsonObject {
            put("model", "same")
            put("appVersion", version)
            put("intervalMs", ms)
        })
        assertNotEquals(run("a", 0), run("b", 0))
        assertNotEquals(run("a", 0), run("a", 5000))
    }

    @Test fun explicitImageExportOnlyIncludesPicturesOfTheSelectedTripAndPurgesThem() {
        val archive = FieldArchive(folder.root)
        val id = header().str("id")
        archive.start(header())
        archive.start(header(2))
        archive.savePicture(id, 4, "marked-pair".toByteArray(), "model-input".toByteArray())
        archive.savePicture(header(2).str("id"), 4, "different-session".toByteArray(), null)
        archive.append(id, fieldEvent(4, "mark", 2, 1200, arrayOf("picture" to true, "inputAgeMs" to 500)))
        val report = archive.read(header())
        assertFalse(report.export().toString().contains("marked-pair"))
        val bytes = java.io.ByteArrayOutputStream()
        archive.exportWithPictures(report, bytes)
        val files = mutableMapOf<String, String>()
        java.util.zip.ZipInputStream(bytes.toByteArray().inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                files[entry.name] = zip.readBytes().decodeToString()
            }
        }
        assertEquals(setOf("report.json", "mark-4.jpg", "input-4.jpg"), files.keys)
        assertEquals("marked-pair", files["mark-4.jpg"])
        assertEquals("model-input", files["input-4.jpg"])
        archive.delete(id)
        assertFalse(archive.picture(id, 4).exists())
        assertTrue(archive.picture(header(2).str("id"), 4).isFile)
    }

    private fun header(index: Int = 1) = buildJsonObject {
        put("id", "${1000 + index}_abc")
        put("startedEpochMs", 1000L + index)
        put("source", "sample")
        put("model", "fixture")
    }

    @Test fun aMarkAndItsReviewSurviveRestartAndExportWithoutOriginalImagesOrKeys() {
        val archive = FieldArchive(folder.root)
        val id = header().str("id")
        val key = "AI" + "za" + "x".repeat(35)
        archive.start(header())
        val mark = fieldEvent(1, "mark", 7, 1234, arrayOf(
            "apiKey" to key, "text" to "örnek $key", "raw" to "kişisel veri",
            "jpeg" to byteArrayOf(1), "longitude" to 123.45, "bytes" to 800
        ))
        archive.append(id, mark)
        archive.append(id, fieldEvent(2, "finish", null, 1400, emptyArray()))
        archive.review(id, mark, "Kaçırdı", "Bisiklet $key")
        val report = FieldArchive(folder.root).read(header()).export()
        assertFalse(report.toString().contains(key))
        assertFalse(report.toString().contains("kişisel veri"))
        assertFalse(mark.containsKey("longitude"))
        assertFalse(mark.containsKey("jpeg"))
        assertEquals(800L, mark.number("bytes"))
        assertEquals("false", report.str("partial"))
        assertEquals(2401L, report.number("finishedEpochMs"))
        val review = report.getValue("reviews").jsonArray.single().jsonObject
        assertEquals(1L, review.number("seq"))
        assertEquals(7L, review.number("request"))
        assertEquals(1234L, review.number("elapsedMs"))
        assertEquals("Kaçırdı", review.str("tag"))
    }

    @Test fun incompleteLastLineCannotEraseEarlierEventsOrNextReview() {
        val archive = FieldArchive(folder.root)
        val id = header().str("id")
        archive.start(header())
        val mark = fieldEvent(1, "mark", null, 900, emptyArray())
        archive.append(id, mark)
        File(folder.root, "journey-reports/$id.jsonl").appendText("{\"kind\":\"reply\"")
        archive.review(id, null, "Diğer", "Uygulama kapandı.")
        val report = archive.read(header())
        assertFalse(report.ended)
        assertTrue(report.incomplete)
        assertEquals("true", report.export().str("partial"))
        assertEquals(1, report.metrics.marks)
        assertEquals(mark, report.events.single())
        assertEquals("Uygulama kapandı.", report.reviews.single().str("note"))
    }

    @Test fun sampleCountsAndNearestRanksDistinguishReplySpeechAndSystemMessages() {
        val metrics = FieldMetrics()
        for (index in 20 downTo 1) {
            metrics.add(fieldEvent(index, "reply", index, 0, arrayOf("ageMs" to index * 100, "fresh" to (index <= 10))))
        }
        metrics.add(fieldEvent(21, "system_speech_started", null, 0, arrayOf("ageMs" to 50)))
        metrics.add(fieldEvent(22, "speech_started", 1, 0, arrayOf("ageMs" to 1200)))
        metrics.add(fieldEvent(23, "speech_finished", 1, 0, arrayOf("reason" to "STOP")))
        metrics.add(fieldEvent(24, "speech_started", 2, 0, arrayOf("ageMs" to 1600)))
        metrics.add(fieldEvent(25, "speech_finished", 2, 0, arrayOf("reason" to "DONE")))
        val summary = metrics.json()
        val replies = summary.getValue("frameToReplyMs").jsonObject
        assertEquals(20L, replies.number("samples"))
        assertEquals(1000L, replies.number("p50"))
        assertEquals(1900L, replies.number("p95"))
        assertEquals(10, metrics.fresh)
        assertEquals(2, metrics.starts)
        assertEquals(1, metrics.completed)
        assertEquals(1, metrics.reasons["speech_finished/STOP"])
        assertEquals(1600L, summary.getValue("frameToSpeechStartMs").jsonObject.number("p95"))
        assertNull(FieldMetrics().json().getValue("frameToSpeechStartMs").jsonObject.number("p50"))
    }

    @Test fun keepsTwentyRunsAndDeletionAlsoRemovesReviews() {
        val archive = FieldArchive(folder.root)
        for (i in 1..21) archive.start(header(i))
        assertEquals((21 downTo 2).map(::header), archive.sessions())
        val id = header(21).str("id")
        archive.review(id, null, "Doğru", "Kaldırım")
        archive.delete(id)
        assertEquals(19, archive.sessions().size)
        assertFalse(File(folder.root, "journey-reports/$id.jsonl").exists())
        assertTrue(runCatching { archive.delete("../outside") }.isFailure)
    }

    @Test fun sampleMatchesUseTheCorrectRequestAndSeparateStartsFromCompletions() {
        val report = FieldReport(header(), FieldMetrics())
        fun event(kind: String, request: Int?, at: Long, vararg fields: Pair<String, Any?>) {
            val event = fieldEvent(report.events.size + 1, kind, request, at, fields)
            report.events.add(event)
            report.metrics.add(event)
        }
        event("request", 1, 700)
        event("video_start", null, 90, "durationMs" to 24000)
        event("scripted", null, 4100, "videoMs" to 4000)
        event("speech_queued", 1, 4410, "text" to "Minder var.")
        event("speech_started", 99, 4500)
        event("speech_started", 1, 4680)
        event("speech_finished", 1, 5600, "reason" to "DONE")
        event("scripted", null, 11100, "videoMs" to 11000)
        event("speech_queued", 2, 11200, "text" to "İki terlik var.")
        event("dropped", 2, 11300, "reason" to "EXPIRED")
        event("speech_started", 2, 11350)
        event("speech_queued", 3, 11500, "text" to "İki terlik var.")
        event("speech_started", 3, 11800)
        event("speech_finished", 3, 12100, "reason" to "STOP")
        val matches = report.export().getValue("summary").jsonObject.getValue("scriptedKeywordProxy").jsonArray
        assertEquals(24000L, report.events[1].number("durationMs"))
        assertEquals(580L, matches[0].jsonObject.number("referenceToSpeechStartMs"))
        assertEquals("true", matches[0].jsonObject.str("utteranceCompleted"))
        assertEquals(700L, matches[1].jsonObject.number("referenceToSpeechStartMs"))
        assertEquals("true", matches[1].jsonObject.str("utteranceStarted"))
        assertEquals("false", matches[1].jsonObject.str("utteranceCompleted"))
    }

    @Test fun scriptedProxyIgnoresOtherSourcesAndStartsOutsideTheVisibleWindow() {
        val report = FieldReport(header(), FieldMetrics())
        report.metrics.add(fieldEvent(1, "request", 1, 800, emptyArray()))
        report.events.add(fieldEvent(2, "scripted", null, 4010, arrayOf("videoMs" to 4000)))
        report.events.add(fieldEvent(3, "speech_queued", 1, 20990, arrayOf("text" to "Minder.")))
        report.events.add(fieldEvent(4, "speech_started", 1, 21010, emptyArray()))
        val match = requireNotNull(report.sampleSummary).single().jsonObject
        assertEquals("false", match.str("utteranceStarted"))
        assertNull(match.number("referenceToSpeechStartMs"))
        val otherHeader = JsonObject(header() + ("source" to JsonPrimitive("video")))
        val other = FieldReport(otherHeader, report.metrics)
        other.events.addAll(report.events)
        assertNull(other.sampleSummary)
        assertNull(FieldReport(header(), FieldMetrics()).sampleSummary)
    }
}
