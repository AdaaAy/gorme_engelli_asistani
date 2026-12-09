package tr.cevre

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class WalkStamp(
    val at: Long, val rotation: Int, val tones: IntArray, val axis: Float?,
    val continuousSince: Long = at
) {
    fun following(previous: WalkStamp?): WalkStamp =
        if (previous != null && rotation == previous.rotation && at - previous.at in 1..MAX_WALK_FRAME_GAP_MS)
            copy(continuousSince = previous.continuousSince)
        else this

    fun matches(other: WalkStamp, now: Long, maxAge: Long = 7000): Boolean {
        if (continuousSince != other.continuousSince) return false
        if (now - at !in 0..maxAge || now - other.at !in 0..1400 || rotation != other.rotation) return false
        if ((axis == null) != (other.axis == null) || abs((axis ?: .5f) - (other.axis ?: .5f)) > .18f) return false
        val difference = tones.indices.sumOf { abs(tones[it] - other.tones[it]) }
        val changed = tones.indices.count { abs(tones[it] - other.tones[it]) > 55 }
        return difference <= tones.size * 29 && changed <= tones.size / 5
    }

    companion object {
        fun read(frame: WalkFrame, rotation: Int): WalkStamp {
            val image = frame.upright
            val tones = IntArray(48) { i ->
                var sum = 0
                for (dx in 0..1) for (dy in 0..1) {
                    val x = (4 * (i % 6) + 1 + 2 * dx) * image.width / 24
                    val y = (4 * (i / 6) + 1 + 2 * dy) * image.height / 32
                    val rgb = image.getPixel(x, y)
                    sum += ((rgb shr 16 and 255) * 77 + (rgb shr 8 and 255) * 150 + (rgb and 255) * 29) / 256
                }
                sum / 4
            }
            return WalkStamp(frame.at, rotation, tones, frame.axis)
        }
    }
}

internal suspend fun StateFlow<WalkStamp?>.nextFrameAfter(at: Long): WalkStamp =
    requireNotNull(first { it != null && it.at > at })

internal fun journeyTask(direction: Float?, gap: Long): String {
    val axis = direction?.let { "Tahmini yürüyüş doğrultusu görüntü genişliğinin %${(it*100).roundToInt()} konumunda." }
        ?: "Yürüyüş doğrultusu belirsiz."
    return "Sol panel önce, sağ panel ${gap} ms sonra. Sağ panelde yeni beliren veya hâlâ görünen bulguları bildir. " +
        "$axis Kaldırımın iki sınırını, zemini ve sarkan nesneleri de incele. " +
        "Geçişi etkileyen ilişkiyi Türkçe bir kısa cümlede anlat. Yandaki ilgisiz araç, renk ve marka önemsiz. " +
        "Görünür geçiş alanını ve onu sınırlayan yapıları değerlendir. Doğrulanamayan tür veya ilişkiyi uydurma. " +
        "En çok iki P1/P2 bulgusu. Belirsizlik belirt. Saniye ve kare yaşını söyleme. Yön tarifi veya açık yol güvencesi verme."
}

internal class JourneyCloud(
    private val context: Context, val model: Model,
    private val intervalMs: Long,
    private val changed: (String) -> Unit, private val speak: (String, WalkStamp) -> Unit,
    private val outage: (String, Boolean) -> Unit
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val enabled = MutableStateFlow(true)
    private val frames = WalkFrames()
    @Volatile private var available = true
    private val stamp = MutableStateFlow<WalkStamp?>(null)
    private var sent = 0
    private var received = 0
    private var stale = 0
    private var sendGap = 0L
    private var lastMs = 0L
    private val notes = ArrayDeque<String>()
    private var status = "Hazırlanıyor"
    val summary get() = "${model.title} · $sent istek · $received yanıt · $stale eski" +
        (if (sendGap > 0) " · son iki istek arası $sendGap ms" else "") +
        (if (received > 0) " · son yanıt $lastMs ms" else "") + " · $status"
    val report get() = notes.joinToString("\n")

    fun start() {
        scope.launch { enabled.collectLatest { on -> if (on && available) runCloud() } }
    }
    fun toggle(on: Boolean) {
        enabled.value = on
        synchronized(this) { frames.clear(); stamp.value = null }
        if (available) update(if (on) "Yeni görüntü bekleniyor" else "Duraklatıldı")
    }
    fun close() {
        available = false
        scope.cancel()
        synchronized(this) { frames.clear(); stamp.value = null }
    }
    @Synchronized fun offer(raw: Bitmap, angle: Int, view: TravelView, at: Long, dark: Boolean) {
        if (!available || !enabled.value) return
        if (dark || view.riding || view.axis == null) {
            stamp.value = null; frames.clear(); return
        }
        val frame = WalkFrame(at, walkImage(raw, angle), view.axis.takeIf { view.courseKnown })
        val previous = stamp.value
        val currentStamp = WalkStamp.read(frame, angle).following(previous)
        if (currentStamp.continuousSince != previous?.continuousSince) frames.clear()
        frames.add(frame)
        stamp.value = currentStamp
    }
    fun current(base: WalkStamp, now: Long, maxAge: Long = 7000) =
        stamp.value?.let { base.matches(it, now, maxAge) } == true

    private fun update(value: String) {
        status = value
        changed("${model.title} · $received yanıt · $value")
    }
    private suspend fun runCloud() {
        var client: VisionProvider? = null
        var consecutiveFailures = 0
        var connected = false
        var nextSend = 0L
        var lastConsidered = Long.MIN_VALUE
        val memory = SceneMemory()
        try {
            val key = withContext(Dispatchers.IO) { CloudKey(context).read() }
            if (key.isBlank()) throw Issue(Fault.KEY)
            while (currentCoroutineContext().isActive) {
                if (client == null) {
                    val options = SpatialOptions(output = 1536, journey = true)
                    client = if (model == Model.LIVE) RoboticsLive(key).apply { continuous = options }
                        else Gemini(key, model, model.level).apply { this.options = options }
                }
                try {
                    if (!connected) {
                        client.open()
                        connected = true
                    }
                    val wait = nextSend - clock()
                    if (wait > 0) { delay(wait); continue }
                    val base = stamp.nextFrameAfter(lastConsidered)
                    lastConsidered = base.at
                    val pair = frames.pair(clock()) ?: continue
                    if (pair.second.at != base.at) continue
                    val jpeg = withContext(Dispatchers.Default) { walkPacket(pair.first, pair.second) }
                    if (!current(base, clock())) continue
                    sent++
                    val sendingAt = clock()
                    if (nextSend != 0L) sendGap = sendingAt - (nextSend - intervalMs)
                    nextSend = sendingAt + intervalMs
                    Log.i("CevreYol", "model=${model.id} request=$sent gapMs=$sendGap")
                    update("Yorum bekleniyor")
                    val task = journeyTask(base.axis, pair.second.at-pair.first.at) +
                        if (model.lab) " Araştırma gözlemi. Zaman bilgisi ekleme. Yalnızca görüntüdeki mekânsal ilişkileri betimle." else ""
                    val reply = withTimeoutOrNull(18_000) {
                        requireNotNull(client).analyze(jpeg, Mode.AUTO, task)
                    } ?: throw Issue(Fault.TIMEOUT)
                    if (consecutiveFailures > 0) outage("Bulut bağlantısı yeniden kuruldu.", false)
                    received++
                    consecutiveFailures = 0
                    lastMs = clock() - base.at
                    val fresh = current(base, clock())
                    if (!fresh) stale++
                    Log.i("CevreYol", "reply=$received ageMs=$lastMs fresh=$fresh")
                    val message = if (fresh) memory.update(reply.scene, base.at).message
                        else SceneMemory().update(reply.scene, base.at).message
                    if (message != null) {
                        val short = if (message.length <= 240) message else message.take(237).substringBeforeLast(' ') + "…"
                        notes.addLast("${received}. $short" + if (!fresh) " (gecikmiş)" else "")
                        while (notes.size > 8) notes.removeFirst()
                        if (fresh) speak(short, base)
                    }
                    update(when {
                        !fresh -> "Sahne değişti veya yanıt gecikti · $stale eski"
                        message == null -> "Yeni öncelikli bulgu yok"
                        else -> "Çevre yorumu alındı"
                    })
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    val issue = (e as? Issue) ?: Issue(Fault.NETWORK)
                    client?.close(); client = null; connected = false
                    if (issue.fault in setOf(Fault.KEY, Fault.INPUT, Fault.ACCESS, Fault.MODEL)) throw issue
                    val quota = issue.fault == Fault.QUOTA
                    if (++consecutiveFailures == 1) outage(
                        if (quota) "Google istek sınırına ulaşıldı. Çevre yorumu beklemede."
                        else "Çevre yorumu kesildi. Yeniden deneniyor.", false)
                    val waitSeconds = if (quota) 60 * consecutiveFailures.coerceAtMost(5)
                        else 4 * consecutiveFailures.coerceAtMost(11)
                    update("${issue.fault.label}. $waitSeconds sn sonra yeni kareyle denenecek")
                    delay(waitSeconds * 1000L)
                }
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            available = false
            val reason = (e as? Issue)?.fault?.label ?: "Bulut hazırlığı başarısız"
            update(reason)
            outage("Çevre yorumu durdu. $reason.", true)
            Log.w("CevreYol", "cloud stopped: ${(e as? Issue)?.fault ?: e.javaClass.simpleName}")
        } finally {
            client?.close()
        }
    }
}
