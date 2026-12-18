package tr.cevre

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper

internal fun WalkSpeech.invalidAt(
    now: Long, rejection: (WalkStamp, Long, Long) -> String?
): String? {
    if (!proposal.current) return "SUPERSEDED"
    return rejection(base, now, WALK_MAX_AGE_MS)
}

internal fun shouldYieldToMedia(urgent: Boolean, waitedMs: Long) =
    waitedMs < if (urgent) 900L else 2200L

/** Keep the request during transient loss so another prompt cannot reclaim focus mid-instruction. */
internal class JourneyFocus(
    private val manager: AudioManager,
    private val interrupted: () -> Unit,
    private val returned: () -> Unit
) {
    private var request: AudioFocusRequest? = null
    var waiting = false
        private set

    fun acquire(): Boolean {
        if (request != null) return !waiting
        lateinit var next: AudioFocusRequest
        next = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener({ change ->
                if (request === next) when (change) {
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                        waiting = true
                        interrupted()
                    }
                    AudioManager.AUDIOFOCUS_LOSS -> {
                        release()
                        interrupted()
                    }
                    AudioManager.AUDIOFOCUS_GAIN -> {
                        waiting = false
                        returned()
                    }
                }
            }, Handler(Looper.getMainLooper())).build()
        if (manager.requestAudioFocus(next) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return false
        request = next
        return true
    }

    fun release() {
        val old = request ?: return
        request = null
        waiting = false
        manager.abandonAudioFocusRequest(old)
    }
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
    private val focus = JourneyFocus(manager, ::interruptSpeech, ::resumeQueue)
    private val voice = Voice(context, ::finished, ::started).apply { navigationAudio = true }
    private data class Utterance(
        val id: Int, val text: String, val enqueued: Long, val walk: WalkSpeech? = null,
        var started: Boolean = false, var waitReason: String? = null, val valid: (() -> Boolean)? = null, val delivered: (() -> Unit)? = null
    )
    private var nextId = 0
    private var queued: Utterance? = null
    private var running: Utterance? = null
    private var stopReason: String? = null
    private var closed = false
    private var lastStatus = ""
    private val retry = Runnable { check() }
    private val expireSpeech = Runnable { check() }
    val status get() = voice.status
    val ready get() = voice.ready
    var startedCount = 0
        private set
    var completedCount = 0
        private set

    private fun interruptSpeech() {
        if (running != null) stopRunning("AUDIO_FOCUS_LOST")
    }

    private fun resumeQueue() {
        check()
        if (running == null) focus.release()
    }

    fun submit(item: WalkSpeech) {
        val now = clock()
        val entry = Utterance(++nextId, item.proposal.text, now, item)
        field.event("speech_queued", item.request, now, "text" to entry.text,
            "priority" to if (item.proposal.urgent) "P1" else "CONTEXT")
        if (closed) return drop(entry, "STOPPED")
        val pending = queued
        if (pending?.walk?.proposal?.urgent == true && !item.proposal.urgent &&
            pending.walk.invalidAt(now, rejection) == null) {
            drop(entry, "PRIORITY")
            return
        }
        pending?.let { drop(it, "REPLACED") }
        queued = entry
        if (item.proposal.urgent && running != null && running?.walk?.proposal?.urgent != true)
            stopRunning("PRIORITY")
        check()
    }

    fun system(text: String) {
        if (closed) return
        display(text)
        field.event("system_notice", null, clock(), "text" to text)
        if (queued?.walk != null || running?.walk?.proposal?.urgent == true) return
        queued = Utterance(++nextId, text, clock())
        check()
    }

    // Route prompts share the same voice and yield to camera warnings.
    fun navigation(text: String, valid: () -> Boolean, delivered: (() -> Unit)? = null): Boolean {
        if (closed || !ready || running != null || queued != null || !valid()) return false
        queued = Utterance(++nextId, text, clock(), valid = valid, delivered = delivered)
        check()
        return true
    }

    fun check() {
        if (closed) return
        val now = clock()
        if (lastStatus != status) {
            lastStatus = status
            field.event("audio_status", null, now, "text" to status)
            if (!ready && !status.contains("hazırlanıyor")) display(status)
        }
        val active = running
        active?.walk?.invalidAt(now, rejection)?.let { stopRunning(it) }
        if (active?.valid?.invoke() == false) stopRunning("ROUTE_CHANGED")
        val entry = queued ?: return
        main.removeCallbacks(retry)
        val waited = now - entry.enqueued
        val invalid = entry.walk?.invalidAt(now, rejection)
        if (invalid != null || entry.valid?.invoke() == false || (entry.walk == null && waited > 4000)) {
            queued = null
            drop(entry, invalid ?: "EXPIRED")
            return
        }
        val reason = when {
            running != null -> "SPEECH_BUSY"
            !ready -> "TTS_NOT_READY"
            focus.waiting -> "FOCUS_TRANSIENT_LOSS"
            field.walking && manager.isMusicActive && shouldYieldToMedia(entry.walk?.proposal?.urgent == true, waited) -> "MEDIA_BUSY"
            !focus.acquire() -> "FOCUS_DENIED"
            else -> null
        }
        if (reason != null) {
            if (entry.waitReason != reason && entry.walk != null)
                field.event("speech_wait", entry.walk.request, now, "reason" to reason)
            entry.waitReason = reason
            main.postDelayed(retry, 180)
            return
        }
        queued = null
        running = entry
        entry.walk?.let {
            main.postDelayed(expireSpeech, (it.base.at + WALK_MAX_AGE_MS + 1 - now).coerceAtLeast(0))
        }
        val startWindow = entry.walk?.let { (WALK_MAX_AGE_MS - (now - it.base.at)).coerceIn(1, 1800) } ?: 1800L
        voice.speak(entry.text, Notice(entry.text, now, entry.id, startWindow))
    }

    private fun started(notice: Notice, at: Long) {
        val entry = running?.takeIf { it.id == notice.id } ?: return
        val item = entry.walk
        if (item == null) {
            if (entry.valid?.invoke() == false) {
                stopRunning("ROUTE_CHANGED")
                return
            }
            if (entry.valid == null) field.event("system_started", null, at, "text" to entry.text)
        } else {
            val invalid = item.invalidAt(at, rejection)
            if (invalid != null) {
                stopRunning(invalid)
                return
            }
            startedCount++
            field.event("speech_started", item.request, at, "ageMs" to (at - item.base.at),
                "waitMs" to (at - entry.enqueued))
            display(entry.text)
        }
        entry.started = true
    }

    private fun finished(notice: Notice, end: AudioEnd, at: Long) {
        val entry = running?.takeIf { it.id == notice.id } ?: return
        running = null
        main.removeCallbacks(expireSpeech)
        if (!focus.waiting) focus.release()
        val item = entry.walk
        val result = stopReason ?: if (!entry.started && end == AudioEnd.DONE) "NO_START" else end.name
        if (item == null) {
            if (entry.valid == null) field.event("system_finished", null, at, "reason" to result)
            if (result == AudioEnd.DONE.name && entry.started) entry.delivered?.invoke()
        } else {
            val done = result == AudioEnd.DONE.name && item.proposal.current
            if (done) completedCount++
            item.proposal.finish(done)
            field.event("speech_finished", item.request, at,
                "reason" to if (!done && result == "DONE") "SUPERSEDED" else result,
                "ageMs" to (at - item.base.at))
        }
        if (queued != null && !closed) main.post(retry)
    }

    private fun drop(entry: Utterance, reason: String) {
        val item = entry.walk ?: return
        item.proposal.finish(false)
        field.event("dropped", item.request, clock(), "reason" to reason,
            "stage" to (entry.waitReason ?: "SPEECH_QUEUE"), "ageMs" to (clock() - item.base.at))
    }

    private fun stopRunning(reason: String) {
        stopReason = reason
        voice.stop()
        stopReason = null
    }

    fun discard(reason: String) {
        main.removeCallbacks(retry)
        queued?.let { drop(it, reason) }
        queued = null
        stopRunning(reason)
    }

    fun clear(reason: String) {
        discard(reason)
        focus.release()
    }

    fun close() {
        if (closed) return
        closed = true
        clear("STOPPED")
        voice.close()
        main.removeCallbacksAndMessages(null)
    }
}
