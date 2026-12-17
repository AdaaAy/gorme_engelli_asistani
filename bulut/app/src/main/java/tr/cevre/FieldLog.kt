package tr.cevre

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.serialization.json.*
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.UUID
import java.util.concurrent.Executors

// A single writer also orders history reads after the last events of a stopped trip.
internal val fieldIo = Executors.newSingleThreadExecutor { task -> Thread(task, "Field history") }
    .asCoroutineDispatcher()
private val writer = CoroutineScope(SupervisorJob() + fieldIo)
internal const val MARK_PICTURES = "saveMarkedPictures"
private const val MAX_PICTURE_MARKS = 12
private const val STUDIO_PROVIDER = "AI_STUDIO"

// Before provider selection, every journey used AI Studio.
internal val JsonObject.fieldProvider get() = str("provider").ifBlank { STUDIO_PROVIDER }

internal class FieldLog(
    context: Context, model: String, intervalMs: Long, transit: Boolean, source: String = "walk"
) {
    private val app = context.applicationContext
    private val started = clock()
    private val startedUtc = System.currentTimeMillis()
    private val id = "${startedUtc}_${UUID.randomUUID()}"
    private var closed = false
    private var sequence = 0
    val walking = source == "walk"
    val pictures = walking && app.getSharedPreferences("journey", Context.MODE_PRIVATE)
        .getBoolean(MARK_PICTURES, false)
    private var pictureCount = 0
    @Volatile var failed = false
        private set
    @Volatile var truncated = false
        private set

    init {
        enqueue {
            val header = buildJsonObject {
                put("id", id)
                put("startedEpochMs", startedUtc)
                put("appVersion", app.packageManager.getPackageInfo(app.packageName, 0).versionName)
                put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
                put("androidApi", Build.VERSION.SDK_INT)
                put("model", model)
                put("provider", STUDIO_PROVIDER)
                put("source", source)
                put("intervalMs", intervalMs)
                put("mode", if (transit) "transit" else "walking")
                put("markedPictures", pictures)
            }
            start(header)
        }
    }

    @Synchronized
    fun mark(at: Long, pair: Pair<WalkFrame, WalkFrame>?, lastInput: SentImage?): String {
        if (closed || failed || truncated) return "Kayıt kullanılamıyor."
        if (!pictures || pair == null || pictureCount >= MAX_PICTURE_MARKS) {
            val message = when {
                !pictures -> "Bu an işaretlendi."
                pair == null -> "İşaretlendi. Güncel görüntü yok."
                else -> "İşaretlendi. Görüntü sınırına ulaşıldı."
            }
            event("mark", null, at, "text" to message)
            return message
        }
        pictureCount++
        val seq = ++sequence
        enqueue {
            if (truncated) return@enqueue
            val saved = runCatching {
                val image = walkPacket(pair.first, pair.second)
                savePicture(id, seq, image, lastInput?.bytes)
            }.isSuccess
            val mark = fieldEvent(seq, "mark", lastInput?.request, at - started, arrayOf(
                "picture" to saved, "frameAgeMs" to (at - pair.second.at),
                "pairMs" to (pair.second.at - pair.first.at), "inputAgeMs" to lastInput?.let { at - it.at },
                "text" to if (saved) "Görüntülü işaret" else "İşaret kaydedildi, görüntü yazılamadı."
            ))
            if (!append(id, mark)) truncated = true
        }
        return "Bu an işaretlendi."
    }

    @Synchronized
    fun event(kind: String, request: Int? = null, at: Long = clock(), vararg fields: Pair<String, Any?>) {
        if (closed || failed || truncated) return
        val seq = ++sequence
        enqueue {
            if (!truncated) {
                val entry = fieldEvent(seq, kind, request, at - started, fields)
                if (!append(id, entry)) truncated = true
            }
        }
    }

    @Synchronized
    fun finish(reason: String) {
        if (closed) return
        closed = true
        val elapsed = clock() - started
        val seq = ++sequence
        enqueue {
            append(id, fieldEvent(seq, "finish", null, elapsed, arrayOf("reason" to reason)))
        }
    }

    private fun enqueue(write: FieldArchive.() -> Unit) {
        writer.launch {
            if (failed) return@launch
            try {
                FieldArchive(app.filesDir).write()
            } catch (_: Exception) {
                failed = true
            }
        }
    }
}

private val recordedFields = setOf(
    "reason", "decision", "text", "priority", "findings", "networkMs", "ageMs", "frameAgeMs",
    "gapMs", "fresh", "bytes", "pairMs", "tokens", "intervalMs", "headingKnown", "context",
    "attempt", "waitMs", "stage", "cpuMs", "frames", "batteryPct", "signal", "count",
    "videoMs", "durationMs", "picture", "inputAgeMs", "quotaKind", "limitPerMinute",
    "retryAfterMs", "code"
)
private val keyPattern = Regex("""AIza[A-Za-z0-9_-]{30,}|(?:ya29\.|AQ\.|(?i:Bearer)\s+)[A-Za-z0-9._+/=-]+""")
internal fun reviewText(value: String) = keyPattern.replace(value, "[anahtar]").take(1600)

internal fun fieldEvent(
    seq: Int, kind: String, request: Int?, elapsed: Long, fields: Array<out Pair<String, Any?>>
) = buildJsonObject {
    put("seq", seq)
    put("kind", kind)
    put("elapsedMs", elapsed.coerceAtLeast(0))
    if (request != null) put("request", request)
    for ((key, value) in fields) {
        if (key !in recordedFields) continue
        when (value) {
            is String -> put(key, reviewText(value))
            is Number -> if (value.toDouble().isFinite()) put(key, value)
            is Boolean -> put(key, value)
        }
    }
}

internal fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
internal fun JsonObject.number(key: String) = (this[key] as? JsonPrimitive)?.longOrNull

internal class FieldArchive(filesDir: File) {
    private val directory = File(filesDir, "journey-reports")
    private fun file(id: String): File {
        require(id.matches(validId))
        return File(directory, "$id.jsonl")
    }

    private companion object {
        val validId = Regex("[0-9]+_[a-fA-F0-9-]+")
    }

    private fun files() = directory.listFiles().orEmpty().filter { it.extension == "jsonl" }
        .sortedByDescending { it.name }

    fun start(header: JsonObject) {
        check(directory.isDirectory || directory.mkdirs())
        val target = file(header.str("id"))
        check(target.createNewFile())
        target.writeText("$header\n")
        files().filter { it != target }.drop(19).forEach { delete(it.nameWithoutExtension) }
    }

    fun sessions() = files().mapNotNull { f ->
        val header = f.bufferedReader().use { it.readLine() } ?: return@mapNotNull null
        parsed(header)?.takeIf { it.str("id") == f.nameWithoutExtension && validId.matches(it.str("id")) }
    }

    fun append(id: String, entry: JsonObject): Boolean {
        val target = file(id)
        check(target.isFile)
        if (target.length() >= 2L * 1024 * 1024 && entry.str("kind") != "finish") {
            val limit = buildJsonObject {
                put("kind", "limit")
                put("elapsedMs", entry.number("elapsedMs"))
            }
            target.appendText("$limit\n")
            return false
        }
        target.appendText("$entry\n")
        return true
    }

    fun review(id: String, event: JsonObject?, tag: String, note: String) {
        val target = file(id)
        check(target.isFile && target.length() < 3L * 1024 * 1024)
        val review = buildJsonObject {
            put("kind", "review")
            put("reviewedEpochMs", System.currentTimeMillis())
            put("tag", tag)
            put("note", reviewText(note))
            if (event != null) {
                for (key in listOf("seq", "elapsedMs", "request", "videoMs")) event[key]?.let { put(key, it) }
            }
        }
        // A process death may have left an incomplete line. Never join a note onto it.
        RandomAccessFile(target, "rw").use { out ->
            if (out.length() > 0) {
                out.seek(out.length() - 1)
                if (out.read() != 10) out.write(10)
            }
            out.write("$review\n".toByteArray())
        }
    }

    private fun pictureDir(id: String) = File(directory, file(id).nameWithoutExtension)

    fun savePicture(id: String, seq: Int, pair: ByteArray, input: ByteArray?) {
        check(file(id).isFile)
        val dir = pictureDir(id)
        check(dir.isDirectory || dir.mkdirs())
        val current = File(dir, "mark-$seq.jpg")
        val sent = File(dir, "input-$seq.jpg")
        try {
            current.writeBytes(pair)
            if (input != null) sent.writeBytes(input)
        } catch (error: Exception) {
            current.delete()
            sent.delete()
            throw error
        }
    }

    fun picture(id: String, seq: Long): File = File(pictureDir(id), "mark-$seq.jpg")

    fun exportWithPictures(report: FieldReport, stream: OutputStream) {
        val dir = pictureDir(report.header.str("id"))
        ZipOutputStream(stream.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry("report.json"))
            zip.write(report.export().toString().toByteArray())
            zip.closeEntry()
            for (mark in report.events.filter { it.str("kind") == "mark" && it.str("picture") == "true" }) {
                val seq = requireNotNull(mark.number("seq"))
                val names = mutableListOf("mark-$seq.jpg")
                if (mark.number("inputAgeMs") != null) names.add("input-$seq.jpg")
                for (name in names) {
                    zip.putNextEntry(ZipEntry(name))
                    File(dir, name).inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
        }
    }

    fun delete(id: String) {
        val dir = pictureDir(id)
        if (dir.isDirectory) {
            dir.listFiles().orEmpty().forEach { check(it.delete()) }
            check(dir.delete())
        }
        check(file(id).delete())
    }

    private fun parsed(line: String): JsonObject? = try {
        Json.parseToJsonElement(line) as? JsonObject
    } catch (_: IllegalArgumentException) {
        null
    }

    fun read(header: JsonObject, details: Boolean = true): FieldReport {
        val report = FieldReport(header, FieldMetrics())
        file(header.str("id")).useLines { lines ->
            for (line in lines.drop(1)) {
                val entry = parsed(line)
                when (entry?.str("kind")) {
                    null, "", "limit" -> report.incomplete = true
                    "review" -> if (details) report.reviews.add(entry)
                    else -> {
                        report.durationMs = maxOf(report.durationMs, entry.number("elapsedMs") ?: 0)
                        if (entry.str("kind") == "finish") report.ended = true
                        if (details) report.events.add(entry)
                        report.metrics.add(entry)
                    }
                }
            }
        }
        return report
    }
}

internal class FieldReport(val header: JsonObject, val metrics: FieldMetrics) {
    val events = mutableListOf<JsonObject>()
    val reviews = mutableListOf<JsonObject>()
    var ended = false
    var incomplete = false
    var durationMs = 0L
    val sampleSummary by lazy {
        if (header.str("source") == "sample" && metrics.requests > 0)
            scriptedSummary(events)
        else null
    }

    fun export() = buildJsonObject {
        put("schema", "cevre-field-1")
        put("session", JsonObject(header + ("provider" to JsonPrimitive(header.fieldProvider))))
        put("durationMs", durationMs)
        put("ended", ended)
        if (ended) put("finishedEpochMs", header.number("startedEpochMs")?.plus(durationMs))
        put("partial", incomplete || !ended)
        putJsonObject("summary") {
            metrics.json().forEach { (key, value) -> put(key, value) }
            sampleSummary?.let { put("scriptedKeywordProxy", it) }
        }
        put("events", JsonArray(events))
        put("reviews", JsonArray(reviews))
    }
}

// The callback marks the start of the whole utterance, not the instant a word was heard.
// A script match is only a proxy. It does not establish that the scene was described correctly.
private fun scriptedSummary(events: List<JsonObject>): JsonArray {
    val references = listOf(Triple("minder", 4000L, 21000L), Triple("terlik", 11000L, 24000L))
    return buildJsonArray {
        for ((word, begin, end) in references) {
            val onset = events.firstOrNull { it.str("kind") == "scripted" && it.number("videoMs") == begin }
                ?.number("elapsedMs") ?: continue
            val keyword = if (word == "minder") Regex("""(?iu)\bminder\p{L}*\b""")
                else Regex("""(?iu)\bterli[kğ]\p{L}*\b""")
            val pending = mutableMapOf<Long, Long>()
            var request: Long? = null
            var start: Long? = null
            var completed = false
            var pausedAt: Long? = null
            var pausedMs = 0L
            var pausedBeforeSpeech = 0L
            for (event in events) {
                val at = event.number("elapsedMs") ?: continue
                if (at < onset) continue
                // Quota pauses stop the clip, but wall time still matters for the user.
                val kind = event.str("kind")
                when (kind) {
                    "paused" -> if (pausedAt == null) pausedAt = at
                    "resumed" -> {
                        pausedAt?.let { pausedMs += (at - it).coerceAtLeast(0) }
                        pausedAt = null
                    }
                }
                val id = event.number("request") ?: continue
                when (kind) {
                    "speech_queued" -> if (keyword.containsMatchIn(event.str("text"))) {
                        pending[id] = at
                    } else pending.remove(id)
                    "speech_started" -> {
                        val queued = pending.remove(id) ?: continue
                        val paused = pausedMs + (pausedAt?.let { at - it } ?: 0L)
                        if (at < queued || at - onset - paused >= end - begin || start != null) continue
                        request = id
                        start = at
                        pausedBeforeSpeech = paused
                    }
                    "dropped" -> pending.remove(id)
                    "speech_finished" -> {
                        pending.remove(id)
                        if (id == request && at >= requireNotNull(start)) {
                            completed = event.str("reason") == "DONE"
                            break
                        }
                    }
                }
            }
            addJsonObject {
                put("keyword", word)
                put("referenceVideoMs", begin)
                put("endExclusiveVideoMs", end)
                put("referenceElapsedMs", onset)
                put("utteranceStarted", start != null)
                put("utteranceCompleted", completed)
                if (start != null) {
                    put("request", request)
                    put("referenceToSpeechStartMs", start - onset)
                    if (pausedBeforeSpeech > 0) put("pausedBeforeSpeechMs", pausedBeforeSpeech)
                }
            }
        }
    }
}

internal class FieldMetrics {
    var requests = 0
    var replies = 0
    var fresh = 0
    var starts = 0
    var completed = 0
    var marks = 0
    var dropped = 0
    var errors = 0
    var jpegBytes = 0L
    val reasons = sortedMapOf<String, Int>()
    val decisions = sortedMapOf<String, Int>()
    val transports = sortedMapOf<String, Int>()
    val requestGaps = mutableListOf<Long>()
    var knownHeadings = 0
        private set
    var sampledHeadings = 0
        private set
    val replyTimes = mutableListOf<Long>()
    val speechTimes = mutableListOf<Long>()

    fun merge(other: FieldMetrics) {
        requests += other.requests
        replies += other.replies
        fresh += other.fresh
        starts += other.starts
        completed += other.completed
        marks += other.marks
        dropped += other.dropped
        errors += other.errors
        jpegBytes += other.jpegBytes
        requestGaps += other.requestGaps
        knownHeadings += other.knownHeadings
        sampledHeadings += other.sampledHeadings
        replyTimes += other.replyTimes
        speechTimes += other.speechTimes
        for ((key, count) in other.transports) transports[key] = (transports[key] ?: 0) + count
        for ((key, count) in other.reasons) reasons[key] = (reasons[key] ?: 0) + count
        for ((key, count) in other.decisions) decisions[key] = (decisions[key] ?: 0) + count
    }

    fun add(entry: JsonObject) {
        val kind = entry.str("kind")
        when (kind) {
            "request" -> {
                requests++
                jpegBytes += entry.number("bytes") ?: 0
                // gapMs = 0 denotes the first request after starting or resuming.
                entry.number("gapMs")?.takeIf { it > 0 }?.let(requestGaps::add)
                when (entry.str("headingKnown")) {
                    "true" -> { knownHeadings++; sampledHeadings++ }
                    "false" -> sampledHeadings++
                }
                val stage = entry.str("stage")
                if (stage.isNotEmpty()) transports[stage] = (transports[stage] ?: 0) + 1
            }
            "reply" -> {
                replies++
                val decision = entry.str("decision")
                if (decision.isNotEmpty()) decisions[decision] = (decisions[decision] ?: 0) + 1
                if (entry.str("fresh") == "true") fresh++ else if (decision.isNotEmpty()) {
                    val key = "reply/$decision"
                    reasons[key] = (reasons[key] ?: 0) + 1
                }
                entry.number("ageMs")?.let(replyTimes::add)
            }
            "mark" -> marks++
            "speech_started" -> {
                starts++
                entry.number("ageMs")?.let(speechTimes::add)
            }
            "speech_finished" -> if (entry.str("reason") == "DONE") completed++ else reason(entry)
            "dropped", "error" -> {
                if (kind == "dropped") dropped++ else errors++
                reason(entry)
            }
        }
    }

    private fun reason(entry: JsonObject) {
        val key = "${entry.str("kind")}/${entry.str("reason")}"
        reasons[key] = (reasons[key] ?: 0) + 1
    }

    fun json() = buildJsonObject {
        put("requests", requests)
        put("jpegBytes", jpegBytes)
        put("replies", replies)
        put("freshReplies", fresh)
        put("droppedEvents", dropped)
        put("errors", errors)
        put("speechStarts", starts)
        put("speechCompleted", completed)
        put("requestGapMs", latency(requestGaps))
        put("requestsWithHeading", knownHeadings)
        put("requestsWithHeadingStatus", sampledHeadings)
        put("marks", marks)
        putJsonObject("reasons") { reasons.forEach { (key, value) -> put(key, value) } }
        putJsonObject("decisions") { decisions.forEach { (key, value) -> put(key, value) } }
        putJsonObject("transports") { transports.forEach { (key, value) -> put(key, value) } }
        put("frameToReplyMs", latency(replyTimes))
        put("frameToSpeechStartMs", latency(speechTimes))
    }

    private fun latency(values: List<Long>) = buildJsonObject {
        val sorted = values.sorted()
        put("samples", sorted.size)
        if (sorted.isNotEmpty()) {
            // Nearest-rank percentiles. Every sample is weighted once, including in model comparisons.
            put("p50", sorted[(sorted.size * 50 - 1) / 100])
            put("p95", sorted[(sorted.size * 95 - 1) / 100])
        }
    }
}
