package tr.cevre

import android.content.Context
import android.graphics.Bitmap
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.selects.select
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val WALK_MAX_AGE_MS = 7000L
internal const val WALK_SAMPLE_MS = 600L

// A 6 × 8 grid moves with every step. Compare both cell contrast and the coarser
// 3 × 4 layout, allowing a limited common exposure shift. Never infer depth here.
internal fun similarView(a: IntArray, b: IntArray): Boolean {
    if (a.size != 48 || b.size != 48) return false
    val delta = IntArray(48) { a[it] - b[it] }
    val mean = delta.sum() / 48
    if (abs(mean) > 34) return false
    val exposure = mean.coerceIn(-16, 16)
    var difference = 0
    var changed = 0
    val regions = IntArray(12)
    for (i in delta.indices) {
        val local = delta[i] - exposure
        difference += abs(local)
        if (abs(local) > 72) changed++
        regions[(i / 12) * 3 + (i % 6) / 2] += local
    }
    return changed <= 15 && difference <= 48 * 44 && regions.sumOf { abs(it) } <= 48 * 31
}

internal data class WalkStamp(
    val at: Long, val rotation: Int, val tones: IntArray, val axis: Float?,
    val continuousSince: Long = at, val lensDegrees: Double? = null, val sceneSince: Long = at
) {
    fun following(previous: WalkStamp?): WalkStamp {
        if (previous == null || rotation != previous.rotation || at - previous.at !in 1..MAX_WALK_FRAME_GAP_MS)
            return this
        // Remember a hard cut even when the lens returns to a similar view before the reply.
        val cut = turned(previous) || !similarView(tones, previous.tones)
        return copy(continuousSince = previous.continuousSince,
            sceneSince = if (cut) at else previous.sceneSince)
    }

    private fun turned(other: WalkStamp): Boolean {
        if (lensDegrees == null || other.lensDegrees == null) return false
        return abs((lensDegrees - other.lensDegrees + 540) % 360 - 180) > 26
    }

    fun matches(other: WalkStamp, now: Long, maxAge: Long = WALK_MAX_AGE_MS): Boolean =
        rejection(other, now, maxAge) == null

    fun rejection(other: WalkStamp?, now: Long, maxAge: Long = WALK_MAX_AGE_MS): String? {
        if (now - at !in 0..maxAge) return "EXPIRED"
        if (other == null || continuousSince != other.continuousSince || rotation != other.rotation)
            return "INTERRUPTED"
        if (other.at < at || now - other.at !in 0..1400) return "CAMERA_STALE"
        // A transient loss of GPS course is not a measured change of direction.
        if (turned(other)) return "LENS_CHANGED"
        if (axis != null && other.axis != null && abs(axis - other.axis) > .18f) return "AXIS_CHANGED"
        if (sceneSince != other.sceneSince || !similarView(tones, other.tones)) return "SCENE_CHANGED"
        return null
    }

    companion object {
        fun read(frame: WalkFrame, rotation: Int): WalkStamp {
            val image = frame.upright
            val tones = IntArray(48) { i ->
                var sum = 0
                for (dx in 0..3) for (dy in 0..3) {
                    val x = (8 * (i % 6) + 1 + 2 * dx) * image.width / 48
                    val y = (8 * (i / 6) + 1 + 2 * dy) * image.height / 64
                    val rgb = image.getPixel(x, y)
                    sum += ((rgb shr 16 and 255) * 77 + (rgb shr 8 and 255) * 150 + (rgb and 255) * 29) / 256
                }
                sum / 16
            }
            return WalkStamp(frame.at, rotation, tones, frame.axis)
        }
    }
}

internal suspend fun StateFlow<WalkStamp?>.nextFrameAfter(at: Long): WalkStamp =
    requireNotNull(first { it != null && it.at > at })

internal fun journeyTask(direction: Float?, gap: Long, route: String? = null): String {
    val axis = direction?.let { "Tahmini yürüyüş doğrultusu görüntü genişliğinin %${(it*100).roundToInt()} konumunda." }
        ?: "Yürüyüş doğrultusu belirsiz."
    val navigation = route?.let {
        "Haritalar'da olası adım $it. İlgili alanı da incele. Adımı tekrarlama, rota üzerinde olduğu sonucunu çıkarma. "
    }.orEmpty()
    return "Sol panel önce, sağ panel ${gap} ms sonra. Sağ panelde yeni beliren veya hâlâ görünen bulguları bildir. " +
        navigation +
        "$axis Kaldırımın iki sınırını, zemini ve sarkan nesneleri de incele. " +
        "Görseldeki ilişkiyi kısa Türkçe cümlelerle anlat. Hareket doğrultusunu kesin sayma. Yandaki ilgisiz araç, renk ve marka önemsiz. " +
        "Görünür geçiş alanını ve onu sınırlayan yapıları değerlendir. Doğrulanamayan tür veya ilişkiyi uydurma. " +
        "Önce P1. İki kısa P1/P2 bulgusunu hedefle. Değişme ihtimali belirginse bir P3 ekleyebilirsin. " +
        "Belirsizlik belirt. Saniye ve kare yaşını söyleme. Yön tarifi veya açık yol güvencesi verme."
}

internal data class WalkSpeech(
    val request: Int, val base: WalkStamp, val proposal: WalkProposal,
    val progress: (String) -> Unit = {}
)
internal data class SentImage(val request: Int, val at: Long, val bytes: ByteArray)

// Stop work as soon as a camera interruption makes this request unusable.
// A single change of luminance while walking is evaluated at reply time instead.
internal suspend fun awaitWalkReply(
    frames: StateFlow<WalkStamp?>, base: WalkStamp, remainingMs: Long, send: suspend () -> Reply
): Reply? = withTimeoutOrNull(remainingMs) {
    coroutineScope {
        val interrupted = async { frames.first { it?.continuousSince != base.continuousSince } }
        val result = async { send() }
        try {
            select {
                interrupted.onAwait { null }
                result.onAwait { it }
            }
        } finally {
            interrupted.cancel()
            result.cancel()
        }
    }
}

internal class JourneyCloud(
    private val context: Context, val model: Model,
    private val intervalMs: Long,
    private val field: FieldLog,
    private val changed: (String) -> Unit,
    private val speak: (WalkSpeech) -> Unit,
    private val outage: (String, Boolean) -> Unit,
    private val onResult: (String) -> Unit = {},
    private val onRetryWait: (Boolean) -> Unit = {},
    private val route: () -> String? = { null }
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val enabled = MutableStateFlow(true)
    private val frames = WalkFrames()
    @Volatile private var available = true
    private val stamp = MutableStateFlow<WalkStamp?>(null)
    private var sent = 0
    private var received = 0
    private var stale = 0
    private var lastSend: Long? = null
    private var sendGap = 0L
    private var lastMs = 0L
    private val notes = ArrayDeque<String>()
    private var status = "Hazırlanıyor"
    private val pacing = modelPacing.getValue(model).apply { configure(context.modelRpm(model)) }
    private var videoInput = model == Model.LIVE
    private var lastCue: String? = null
    private var lastHealthNotice: Long? = null
    private var delayWasAnnounced = false
    private var lastInput: SentImage? = null
    private var delayed = false
    private var lastFresh: Long? = null
    private var waitingSince: Long? = null
    @Volatile private var activeRequest: Int? = null
    val summary get() = "${model.title} · $sent istek · $received yanıt · $stale elendi" +
        (if (sendGap > 0) " · son iki istek arası $sendGap ms" else "") +
        (if (received > 0) " · son yanıt $lastMs ms" else "") +
        (if (available) " · $status" else "")
    val report get() = notes.joinToString("\n")
    val lastResult get() = notes.lastOrNull().orEmpty()

    fun start() {
        scope.launch { enabled.collectLatest { on -> if (on && available) runCloud() } }
    }

    @Synchronized fun toggle(on: Boolean) {
        if (enabled.value == on) return
        resetInput()
        enabled.value = on
        lastFresh = null
        delayed = false
        delayWasAnnounced = false
        lastHealthNotice = null
        lastSend = null
        lastCue = null
        if (available) update(if (on) "Yeni görüntü bekleniyor" else "Duraklatıldı")
    }

    @Synchronized fun close() {
        available = false
        activeRequest?.let { field.event("dropped", it, clock(), "reason" to "CANCELLED") }
        activeRequest = null
        scope.cancel()
        resetInput()
    }

    private fun resetInput() {
        frames.clear()
        stamp.value = null
        waitingSince = null
        lastInput = null
    }

    @Synchronized fun offer(raw: Bitmap, angle: Int, view: TravelView, at: Long, dark: Boolean) {
        if (!available || !enabled.value) return
        if (dark || view.riding || view.axis == null) {
            resetInput()
            return
        }
        val frame = WalkFrame(at, walkImage(raw, angle), view.axis.takeIf { view.courseKnown })
        val previous = stamp.value
        val currentStamp = WalkStamp.read(frame, angle).copy(lensDegrees = view.lensDegrees).following(previous)
        if (currentStamp.continuousSince != previous?.continuousSince) waitingSince = at
        // Never put panels from opposite sides of a cut into the same request.
        if (currentStamp.sceneSince != previous?.sceneSince) {
            frames.clear()
            lastInput = null
        }
        frames.add(frame)
        stamp.value = currentStamp
    }

    fun rejection(base: WalkStamp, now: Long, maxAge: Long = WALK_MAX_AGE_MS) =
        base.rejection(stamp.value, now, maxAge)

    @Synchronized fun mark(): String {
        val now = clock()
        val pair = if (field.pictures) frames.pair(now) else null
        val submitted = lastInput?.takeIf { now - it.at in 0..WALK_MAX_AGE_MS }
        return field.mark(now, pair, submitted)
    }

    private fun update(value: String) {
        status = value
        changed("${model.title} · $received yanıt · $value")
    }

    // A healthy but unchanged scene is intentionally quiet. Only missing fresh results count.
    @Synchronized fun checkHealth(now: Long) {
        if (!available || !enabled.value || delayed || pacing.remaining(now) > 0) return
        val started = waitingSince ?: return
        val since = maxOf(started, lastFresh ?: started)
        val deliberateWait = pacing.interval(if (lastSend != null) intervalMs else 0, now)
        if (now - since < deliberateWait + WALK_MAX_AGE_MS) return
        signalDelay("Güncel çevre yorumu gecikiyor.")
    }

    private fun signalDelay(text: String) {
        if (delayed) return
        delayed = true
        field.event("cloud_delayed", activeRequest, clock(), "reason" to text)
        val now = clock()
        if (lastHealthNotice?.let { now - it < 30_000 } != true) {
            lastHealthNotice = now
            delayWasAnnounced = true
            outage(text, false)
        }
    }

    private suspend fun awaitQuota() {
        if (pacing.remaining(clock()) == 0L) return
        delayed = true
        delayWasAnnounced = true
        // An earlier "analysis delayed" notice must not swallow a later quota explanation.
        val rpm = context.modelRpm(model)
        outage(if (rpm == null) quotaNotice(QuotaKind.UNKNOWN, false)
            else "Google kotası dakikada $rpm istek. Bekleme bitince devam edilecek.", false)
        onRetryWait(true)
        try {
            while (true) {
                val left = pacing.remaining(clock())
                if (left == 0L) break
                update("${pacing.explanation} · ${(left + 999) / 1000} sn sonra tekrar denenecek")
                // A TalkBack live region should not read a countdown every second during a trip.
                delay(if (field.walking) left else minOf(left, 1000L))
            }
        } finally {
            if (available) onRetryWait(false)
        }
        update("Kota beklemesi bitti · yeni görüntü bekleniyor")
    }

    private fun createProvider(key: String): VisionProvider {
        val settings = SpatialOptions(output = 1536, journey = true)
        return if (model == Model.LIVE) RoboticsLive(key).also {
            it.continuous = settings
            it.videoInput = videoInput
            it.trace = { stage -> field.event("live", activeRequest, clock(), "stage" to stage.name) }
        } else Gemini(key, model, model.level).apply { options = settings }
    }

    private fun useCompatibleInput(reason: String) {
        videoInput = false
        field.event("live_fallback", activeRequest, clock(), "reason" to reason)
        update("Live bağlantısı uyumlu görüntü aktarımıyla yenileniyor")
    }

    private suspend fun runCloud() {
        var client: VisionProvider? = null
        var failures = 0
        var lastConsidered = Long.MIN_VALUE
        var memory = SceneMemory()
        var rememberedScene: Long? = null
        try {
            val key = withContext(Dispatchers.IO) { CloudKey(context).read() }
            if (key.isBlank()) throw Issue(Fault.KEY)
            while (currentCoroutineContext().isActive) {
                try {
                    awaitQuota()
                    if (client == null) {
                        client = createProvider(key)
                        client.open()
                        field.event("connected", null, clock(), "stage" to transport())
                    }
                    val provider = client
                    if (provider is RoboticsLive) provider.awaitNextTurn()
                    val preference = if (model == Model.LIVE) maxOf(1000L, intervalMs) else intervalMs
                    val minGap = pacing.interval(preference, clock())
                    val wait = pacing.nextDelay(clock(), lastSend, preference)
                    if (wait > 500 && minGap > preference)
                        update("Google kotasına göre gönderim aralığı en az ${intervalText(minGap)}")
                    delay(wait)
                    val base = stamp.nextFrameAfter(lastConsidered)
                    lastConsidered = base.at
                    val pair = frames.pair(clock()) ?: continue
                    if (pair.second.at != base.at) continue
                    val jpeg = withContext(Dispatchers.Default) { walkPacket(pair.first, pair.second) }
                    if (rejection(base, clock()) != null) continue
                    val cue = route()
                    if (cue != lastCue) {
                        field.event("route", null, clock(), "context" to (cue ?: "belirsiz"))
                        lastCue = cue
                    }
                    val gap = base.at - pair.first.at
                    val task = journeyTask(base.axis, gap, cue)
                    val sendingAt = clock()
                    val request = ++sent
                    activeRequest = request
                    if (field.pictures) synchronized(this) { lastInput = SentImage(request, base.at, jpeg) }
                    sendGap = lastSend?.let { sendingAt - it } ?: 0
                    lastSend = sendingAt
                    pacing.sent(sendingAt)
                    field.event("request", request, sendingAt, "gapMs" to sendGap,
                        "intervalMs" to minGap,
                        "frameAgeMs" to (sendingAt - base.at), "bytes" to jpeg.size,
                        "pairMs" to gap, "headingKnown" to (base.axis != null), "context" to cue,
                        "stage" to transport())
                    update("Yorum bekleniyor")
                    val reply = awaitWalkReply(stamp, base, WALK_MAX_AGE_MS - (sendingAt - base.at)) {
                        withContext(Dispatchers.IO) { provider.analyze(jpeg, Mode.AUTO, task) }
                    }
                    val now = clock()
                    val age = now - base.at
                    if (reply == null) {
                        val reason = if (stamp.value?.continuousSince != base.continuousSince) "INTERRUPTED" else "EXPIRED"
                        stale++
                        field.event("dropped", request, now, "reason" to reason, "ageMs" to age)
                        if (provider is RoboticsLive) {
                            if (videoInput && reason == "EXPIRED" && received == 0) useCompatibleInput(reason)
                            provider.close()
                            client = null
                        }
                        activeRequest = null
                        if (reason == "EXPIRED") signalDelay("Güncel çevre yorumu gecikiyor.")
                        update(if (reason == "EXPIRED") "Süre doldu, güncel kare bekleniyor" else "Yeni kadraj bekleniyor")
                        continue
                    }
                    failures = 0
                    received++
                    lastMs = age
                    val reason = rejection(base, now)
                    if (reason == null && rememberedScene != base.sceneSince) {
                        memory = SceneMemory()
                        rememberedScene = base.sceneSince
                    }
                    val proposal = if (reason == null) memory.propose(reply.scene, base.at) else null
                    val decision = when {
                        reason != null -> reason
                        !reply.scene.clear -> "POOR_VIEW"
                        proposal != null -> "QUEUED"
                        reply.scene.items.none { it.spatial?.priority in setOf(Priority.P1, Priority.P2) } -> "NO_PRIORITY"
                        else -> "REPEAT"
                    }
                    val findings = reply.scene.items.joinToString("\n") { item ->
                        val role = requireNotNull(item.spatial)
                        "${role.priority} | ${item.name} | ${role.zone} | ${role.link} | ${role.impact} | ${role.count} | ${item.uncertain} | ${role.detail}"
                    }
                    field.event("reply", request, now, "ageMs" to age, "networkMs" to (now - sendingAt),
                        "fresh" to (reason == null), "decision" to decision, "tokens" to reply.tokens,
                        "text" to reply.scene.text, "findings" to findings)
                    activeRequest = null
                    val result = resultLabel(request, decision, reply.scene)
                    onResult(result)
                    notes.addLast(result)
                    while (notes.size > 8) notes.removeFirst()
                    if (reason != null) {
                        stale++
                        update("Kadraj değişti veya yanıt gecikti · $stale elendi")
                        continue
                    }
                    val firstFresh = lastFresh == null
                    lastFresh = now
                    if (delayed) {
                        delayed = false
                        field.event("cloud_recovered", request, now)
                        if (proposal == null && delayWasAnnounced)
                            outage("Çevre yorumları yeniden aktif.", false)
                        delayWasAnnounced = false
                    } else if (firstFresh && proposal == null && reply.scene.clear) {
                        outage("Çevre analizi aktif.", false)
                    }
                    if (proposal == null) {
                        update(if (reply.scene.clear) "Yeni öncelikli bulgu yok" else "Görüntü net değil")
                    } else {
                        val number = received
                        val scene = reply.scene
                        speak(WalkSpeech(request, base, proposal) { progress ->
                            // A previous utterance may finish after a newer model reply is on screen.
                            if (received == number) {
                                val revised = resultLabel(request, decision, scene, progress)
                                notes.removeLast()
                                notes.addLast(revised)
                                onResult(revised)
                            }
                        })
                        update("Çevre yorumu alındı")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val issue = e as? Issue
                    val fault = issue?.fault ?: Fault.NETWORK
                    client?.close()
                    client = null
                    val quota = issue?.quota
                    field.event("error", activeRequest, clock(), "reason" to fault.name,
                        "code" to issue?.code, "quotaKind" to quota?.kind?.name,
                        "text" to quota?.kind?.label, "limitPerMinute" to quota?.limitPerMinute,
                        "retryAfterMs" to quota?.waitMs)
                    val fallback = videoInput && activeRequest != null && fault in setOf(
                        Fault.INPUT, Fault.PROTOCOL, Fault.UNKNOWN, Fault.EMPTY, Fault.TURN, Fault.PARTIAL,
                        Fault.THOUGHT_ONLY, Fault.JSON, Fault.SCENE)
                    if (fallback) useCompatibleInput(fault.name)
                    activeRequest = null
                    if (fallback || fault == Fault.ACK_TIMEOUT) continue
                    if (fault in setOf(Fault.KEY, Fault.INPUT, Fault.ACCESS, Fault.MODEL, Fault.BILLING)) throw Issue(fault)
                    failures++
                    if (quota != null) {
                        val now = clock()
                        quota.limitPerMinute?.let { context.saveModelRpm(model, it) }
                        val wait = pacing.limited(quota, now, failures, sendGap)
                        if (wait == null) throw issue
                        field.event("retry", null, now, "reason" to fault.name, "attempt" to failures,
                            "waitMs" to wait, "intervalMs" to pacing.interval(intervalMs, now))
                        continue
                    }
                    signalDelay("Çevre yorumu kesildi. Yeniden deneniyor.")
                    val wait = 1000L shl (failures - 1).coerceAtMost(5)
                    field.event("retry", null, clock(), "reason" to fault.name, "attempt" to failures, "waitMs" to wait)
                    update("${fault.label}. ${wait / 1000} sn sonra yeniden denenecek")
                    delay(wait)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            available = false
            val issue = e as? Issue
            val reason = issue?.quota?.let { quotaNotice(it.kind, true) } ?: issue?.fault?.label ?: "Bulut hazırlığı başarısız"
            update(reason)
            outage("Çevre yorumu durdu. ${reason.trimEnd('.')}.", true)
        } finally {
            activeRequest?.let { field.event("dropped", it, clock(), "reason" to "CANCELLED") }
            activeRequest = null
            client?.close()
        }
    }

    private fun transport() = when {
        videoInput -> "LIVE_VIDEO"
        model == Model.LIVE -> "LIVE_TURN"
        else -> "REST"
    }
}
