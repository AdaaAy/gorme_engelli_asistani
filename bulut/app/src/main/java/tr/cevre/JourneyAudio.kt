package tr.cevre

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

internal const val WALK_PLAYBACK_MS = 14_000L

internal fun WalkSpeech.invalidAt(
    now: Long, playing: Boolean, rejection: (WalkStamp, Long, Long) -> String?
): String? {
    if (!proposal.current) return "SUPERSEDED"
    return rejection(base, now, if (playing) WALK_PLAYBACK_MS else WALK_MAX_AGE_MS)
}

internal fun shouldYieldToMedia(urgent: Boolean, waitedMs: Long) =
    waitedMs < if (urgent) 180L else 1200L

// A playing music track (or muted video) need not consume the remaining life of
// a report. Wait for navigation/calls, then let Android arbitrate ordinary media.
internal fun playbackWaitReason(usage: Int, content: Int, urgent: Boolean, waitedMs: Long): String? =
    when {
        usage == AudioAttributes.USAGE_VOICE_COMMUNICATION ||
            usage == AudioAttributes.USAGE_NOTIFICATION_RINGTONE -> "CALL_ACTIVE"
        usage == AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE -> "NAVIGATION_BUSY"
        (usage == AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY || content == AudioAttributes.CONTENT_TYPE_SPEECH) &&
            shouldYieldToMedia(urgent, waitedMs) -> "SPEECH_PLAYING"
        else -> null
    }

/** All speech state and proposal ownership changes run on the main thread. */
internal class JourneyAudio(
    context: Context,
    private val field: FieldLog,
    private val rejection: (WalkStamp, Long, Long) -> String?,
    private val display: (String) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private val manager = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val voice = Voice(context, ::finished, ::started).apply { navigationAudio = true }
    private data class Utterance(
        val id: Int, val text: String, val enqueued: Long, val walk: WalkSpeech? = null,
        val important: Boolean = false, var started: Boolean = false, var waitReason: String? = null,
        var focus: AudioFocusRequest? = null
    )
    private var nextId = 0
    private var queued: Utterance? = null
    private var announcement: Utterance? = null
    private var running: Utterance? = null
    private var stopReason: String? = null
    private var closed = false
    private var lastStatus = ""
    private var nextVolumeCheck = 0L
    private var mediaMuted = false
    private val retry = Runnable { check() }
    val status get() = if (ready && mediaMuted) "Medya sesi kapalı. Ses düzeyini kontrol edin." else voice.status
    val ready get() = voice.ready
    val idle get() = queued == null && announcement == null && running == null
    var startedCount = 0
        private set
    var completedCount = 0
        private set

    suspend fun awaitIdle() {
        withTimeoutOrNull(12_000L) {
            while (!idle) delay(150)
        }
    }

    fun submit(item: WalkSpeech) {
        val now = clock()
        val entry = Utterance(++nextId, item.proposal.text, now, item)
        field.event("speech_queued", item.request, now, "text" to entry.text,
            "priority" to if (item.proposal.urgent) "P1" else "CONTEXT")
        if (closed) return drop(entry, "STOPPED")
        val pending = queued
        if (pending?.walk?.proposal?.urgent == true && !item.proposal.urgent &&
            pending.walk.invalidAt(now, false, rejection) == null) {
            drop(entry, "PRIORITY")
            return
        }
        pending?.let { drop(it, "REPLACED") }
        queued = entry
        if (announcement?.important != true) announcement = null
        if (item.proposal.urgent && running != null && running?.walk?.proposal?.urgent != true)
            stopRunning("PRIORITY")
        check()
    }

    fun system(text: String, important: Boolean = false) {
        if (closed) return
        display(text)
        field.event("system_notice", null, clock(), "text" to text)
        if (!important && (queued != null || running?.walk?.proposal?.urgent == true || announcement?.important == true))
            return
        announcement = Utterance(++nextId, text, clock(), important = important)
        check()
    }

    private fun playbackBlock(entry: Utterance, waited: Long): String? {
        if (manager.mode != AudioManager.MODE_NORMAL) return "CALL_ACTIVE"
        // Playback details may be hidden by the device. The focus request below
        // is still required and a denial never authorizes speech.
        val players = try {
            manager.activePlaybackConfigurations
        } catch (_: SecurityException) {
            return null
        }
        return players.firstNotNullOfOrNull {
            val attrs = it.audioAttributes
            playbackWaitReason(attrs.usage, attrs.contentType, entry.walk?.proposal?.urgent == true, waited)
        }
    }

    private fun requestFocus(entry: Utterance): Boolean {
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener({ change ->
                // Late callbacks for a previous focus request must not cut off its successor.
                if (change < 0 && running === entry) stopRunning("AUDIO_FOCUS_LOST")
            }, main).build()
        if (manager.requestAudioFocus(request) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        entry.focus = request
        return true
    }

    fun check() {
        if (closed) return
        val now = clock()
        if (now >= nextVolumeCheck) {
            nextVolumeCheck = now + 1000
            // TTS may report success even at zero volume. Warn, but never change
            // the user's volume or block playback on a separately routed device.
            mediaMuted = manager.getStreamVolume(AudioManager.STREAM_MUSIC) == 0
        }
        if (lastStatus != status) {
            lastStatus = status
            field.event("audio_status", null, now, "text" to status)
            if ((ready && mediaMuted) || (!ready && !status.contains("hazırlanıyor"))) display(status)
        }
        val active = running
        if (active != null && manager.mode != AudioManager.MODE_NORMAL) stopRunning("CALL_ACTIVE")
        else active?.walk?.invalidAt(now, active.started, rejection)?.let { stopRunning(it) }
        val entry = queued ?: announcement ?: return
        main.removeCallbacks(retry)
        val waited = now - entry.enqueued
        val invalid = entry.walk?.invalidAt(now, false, rejection)
        val noticeLifetime = if (entry.important) 12_000L else 4000L
        if (invalid != null || (entry.walk == null && waited > noticeLifetime)) {
            if (entry === queued) queued = null else announcement = null
            drop(entry, invalid ?: "EXPIRED")
            if (announcement != null) main.post(retry)
            return
        }
        val reason = when {
            running != null -> "SPEECH_BUSY"
            !ready -> "TTS_NOT_READY"
            else -> playbackBlock(entry, waited) ?: if (requestFocus(entry)) null else "FOCUS_DENIED"
        }
        if (reason != null) {
            if (entry.waitReason != reason && entry.walk != null) {
                field.event("speech_wait", entry.walk.request, now, "reason" to reason)
                entry.walk.progress("Ses bekliyor · ${description(reason)}")
            }
            entry.waitReason = reason
            main.postDelayed(retry, 180)
            return
        }
        if (entry === queued) queued = null else announcement = null
        running = entry
        val startWindow = entry.walk?.let { (WALK_MAX_AGE_MS - (now - it.base.at)).coerceIn(1, 1800) } ?: 1800L
        voice.speak(entry.text, Notice(entry.text, now, entry.id, startWindow))
    }

    private fun started(notice: Notice, at: Long) {
        val entry = running?.takeIf { it.id == notice.id } ?: return
        val item = entry.walk
        if (item == null) {
            field.event("system_started", null, at, "text" to entry.text)
        } else {
            val invalid = item.invalidAt(at, false, rejection)
            if (invalid != null) {
                stopRunning(invalid)
                return
            }
            startedCount++
            item.progress(if (mediaMuted) "Medya sesi kapalı" else "Ses başladı")
            field.event("speech_started", item.request, at, "ageMs" to (at - item.base.at),
                "waitMs" to (at - entry.enqueued))
            display(entry.text)
        }
        entry.started = true
    }

    private fun finished(notice: Notice, end: AudioEnd, at: Long) {
        val entry = running?.takeIf { it.id == notice.id } ?: return
        running = null
        entry.focus?.let { manager.abandonAudioFocusRequest(it) }
        val item = entry.walk
        val result = stopReason ?: if (!entry.started && end == AudioEnd.DONE) "NO_START" else end.name
        if (item == null) {
            field.event("system_finished", null, at, "reason" to result)
        } else {
            val done = result == AudioEnd.DONE.name && item.proposal.current
            if (done) completedCount++
            item.proposal.finish(done)
            val reason = if (!done && result == "DONE") "SUPERSEDED" else result
            item.progress(when {
                done && mediaMuted -> "Medya sesi kapalı"
                done -> "Seslendirme tamamlandı"
                entry.started -> "Ses kesildi · ${description(reason)}"
                else -> "Ses başlamadı · ${description(reason)}"
            })
            field.event("speech_finished", item.request, at, "reason" to reason,
                "ageMs" to (at - item.base.at))
        }
        if (!idle && !closed) main.post(retry)
    }

    private fun drop(entry: Utterance, reason: String) {
        val item = entry.walk
        if (item == null) {
            field.event("system_dropped", null, clock(), "reason" to reason, "stage" to entry.waitReason)
            return
        }
        item.proposal.finish(false)
        item.progress("Ses başlamadı · ${description(reason)}")
        field.event("dropped", item.request, clock(), "reason" to reason,
            "stage" to (entry.waitReason ?: "SPEECH_QUEUE"), "ageMs" to (clock() - item.base.at))
    }

    private fun stopRunning(reason: String) {
        stopReason = reason
        voice.stop()
        stopReason = null
    }

    private fun clearPending(reason: String) {
        main.removeCallbacks(retry)
        queued?.let { drop(it, reason) }
        queued = null
        announcement?.let { drop(it, reason) }
        announcement = null
    }

    fun finishPlayback() {
        clearPending("VIDEO_ENDED")
        if (running?.started == false) stopRunning("VIDEO_ENDED")
    }

    fun clear(reason: String) {
        clearPending(reason)
        stopRunning(reason)
    }

    fun close() {
        if (closed) return
        closed = true
        clear("STOPPED")
        voice.close()
        main.removeCallbacksAndMessages(null)
    }
}
