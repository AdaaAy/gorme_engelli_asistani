package tr.cevre

import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalDate
import kotlin.math.ceil

class Settings : ViewModel() {
    var key = ""
    var model = Model.LITE
    var interval = 3000
    var limits = Limits()
    var quality = Quality()
    val levels = Model.entries.associateWith { it.level }.toMutableMap()
    var vibrate = true
    var debug = false
    var serial = 0
    val stats = Model.entries.associateWith { Metrics() }
}
class Metrics {
    var stale = 0
    var success = 0
    var failed = 0
    var canceled = 0
    var request = "Henüz istek yok"
    var speech = "—"
    var speechId = -1
    var interval = "—"
    val samples = ArrayDeque<Long>()
    fun record(ms: Long) {
        success++
        samples.add(ms)
        if (samples.size > 100) samples.removeFirst()
    }
    fun summary(): String {
        val sorted = samples.sorted()
        fun p(x: Double) = sorted[ceil(x * sorted.size).toInt()-1]
        val stats = if (sorted.isEmpty()) "Henüz ölçüm yok" else
            "Son ${samples.last()} ms · Ortalama ${sorted.average().toLong()} ms\n" +
            "P50 ${p(0.5)} ms · P95 ${p(0.95)} ms · n = ${sorted.size}"
        return "$request\nGeçerli JSON $success (geç $stale) · Hata $failed · İptal $canceled\nKameradan yanıta (karşılaştırma hariç)\n$stats\nSon iki otomatik istek arası $interval\nKareden ses başlangıcına $speech"
    }
}


val cadences = linkedMapOf(-1 to "Manuel",0 to "Yanıttan hemen sonra",500 to "0,5 sn",
    1000 to "1 sn",2000 to "2 sn",3000 to "3 sn",5000 to "5 sn",10000 to "10 sn",
    15000 to "15 sn",30000 to "30 sn")

data class Limits(val day:Int = 40,val session:Int = 12,val minutes:Int = 2,val rpm:Int = 5) {
    init { require(day in 1..1000 && session in 1..500 && minutes in 1..60 && rpm in 1..120) }
    fun delayMs(times:List<Long>,now:Long):Long =
        times.sortedDescending().getOrNull(rpm-1)?.let { (it+60_500-now).coerceAtLeast(0) } ?: 0
}

class Budget(private val prefs: SharedPreferences) {
    private fun used(day:String) = if (prefs.getString("day","") == day) prefs.getInt("used",0) else 0
    fun count() = used(LocalDate.now().toString())
    private fun recent(now:Long) = prefs.getString("minute","").orEmpty().split(',')
        .mapNotNull { it.toLongOrNull() }.filter { it+60_500 > now }
    fun waitMs(limits:Limits):Long {
        val now = System.currentTimeMillis()
        return limits.delayMs(recent(now),now)
    }
    // The Boolean result of synchronous commit is required before spending a request.
    @android.annotation.SuppressLint("UseKtx")
    fun reserve(limits:Limits) {
        val now = System.currentTimeMillis()
        val day = LocalDate.now().toString()
        val n = used(day)
        if (n >= limits.day || waitMs(limits) > 0) throw Issue("Cihazın istek sınırına ulaşıldı.")
        if (!prefs.edit().putString("day",day).putInt("used",n+1)
                .putString("minute",(recent(now)+now).joinToString(",")).commit())
            throw Issue("İstek sayacı kaydedilemedi.")
    }
}

data class ResultFrame(val id:Int,val frame:Frame,val model:Model,val reply:Reply,
    val mode:Mode,val level:String,val duration:Long,val setup:Long?,val comparison:Boolean)
data class Notice(val text:String,val at:Long,val id:Int,val ttl:Long) {
    fun expired(now:Long = clock()) = now-at >= ttl
}
data class Screen(
    val active:Boolean = false, val auto:Boolean = false,
    val status:String = "Hazır", val result:ResultFrame? = null,
    val notice:Notice? = null, val preview:Boolean = false,
    val comparisons:List<ResultFrame> = emptyList(), val cloud:Boolean = false
)

class Session(
    private val scope: CoroutineScope, private val camera: CameraFrames,
    private val settings: Settings, private val budget: Budget,
    private val online: () -> Boolean, private val say: (String, Notice?) -> Unit,
    private val silence: () -> Unit
) {
    val state = MutableStateFlow(Screen())
    private var task:Job? = null
    private var provider:VisionProvider? = null
    private var waiting:Int? = null
    private var sent = 0L
    private var model = Model.LITE
    private val stats get() = settings.stats.getValue(model)
    private var ui:Screen
        get() = state.value
        set(value) { state.value = value }

    private fun release() {
        provider?.close()
        provider = null
        camera.close()
    }
    fun stop(reason:String,announce:Boolean = true,retain:Boolean = false) {
        task?.cancel()
        task = null
        waiting?.let { stats.canceled++; stats.request = "#$it iptal edildi · ${clock()-sent} ms" }
        waiting = null
        release()
        silence()
        ui = Screen(status = reason,comparisons = if (retain) ui.comparisons else emptyList())
        if (announce) say(reason,null)
    }
    fun checkConnection() {
        if (!ui.active || !ui.cloud) return
        if (!online()) stop("İnternet kesildi. Analiz durdu.",retain=true)
        else (provider as? RoboticsLive)?.failure?.let { failed(it) }
    }
    private fun failed(e:Exception) {
        val reason = (e as? Issue)?.reason ?: "Yanıt veya görüntü doğrulanamadı."
        waiting?.let { stats.failed++; stats.request = "#$it · ${clock()-sent} ms · $reason" }
        waiting = null
        stop("${model.title} · $reason Analiz durdu.",retain=true)
    }

    fun start(mode:Mode?,question:String = "",compare:List<Model> = emptyList(),gallery:Frame? = null) {
        if (ui.active) return
        val comparing = compare.isNotEmpty()
        val automatic = mode == Mode.AUTO
        val limits = settings.limits
        val count = if (comparing) compare.size else if (automatic) limits.session else 1
        if (mode != null && (settings.key.isBlank() || (automatic && settings.interval < 0))) return
        if (comparing && (count > limits.session || count+budget.count() > limits.day)) {
            stop("Karşılaştırma için cihazın günlük veya oturum sınırı yetersiz.")
            return
        }
        model = compare.firstOrNull() ?: settings.model
        silence()
        ui = Screen(active=true,auto=automatic,preview=gallery == null,cloud=mode != null,status="Hazırlanıyor")
        task = scope.launch {
            try {
                if (gallery == null) {
                    try { camera.open(settings.quality) }
                    catch (e:CancellationException) { throw e }
                    catch (e:Exception) { throw Issue("Arka kamera açılamadı. İzni ve kamerayı kontrol edin.") }
                } else camera.close()
                if (mode == null) {
                    ui = ui.copy(active=false,status="Önizleme açık. Görüntü gönderilmiyor.")
                    return@launch
                }
                var policy = NotificationPolicy()
                var fixed = gallery
                var previousSent:Long? = null
                var late = false
                if (!comparing) stats.interval = "—"
                if (automatic) say("Otomatik analiz başladı.",null)
                val completed = withTimeoutOrNull(limits.minutes*60_000L) {
                    repeat(count) { index ->
                        if (comparing) model = compare[index]
                        if (!online()) throw Issue("İnternet bağlantısı yok.")
                        if (budget.count() >= limits.day) throw Issue("Günlük cihaz sınırına ulaşıldı.")
                        // Wait before taking a fresh frame, never queue frames while throttled.
                        val wait = budget.waitMs(limits)
                        if (wait > 0) {
                            ui = ui.copy(status="Cihazın dakika sınırı · ${(wait+999)/1000} sn beklenecek")
                            delay(wait)
                        }
                        val level = settings.levels.getValue(model)
                        var setup:Long? = null
                        if (provider == null) {
                            val p = if (model == Model.LIVE) RoboticsLive(settings.key) else Gemini(settings.key,model,level)
                            provider = p
                            ui = ui.copy(status="${model.title} bağlantısı hazırlanıyor")
                            val t = clock()
                            p.open()
                            if (model == Model.LIVE) setup = clock()-t
                        }
                        if (model == Model.LIVE) delay(RoboticsLive.cooldown())
                        val frame = fixed ?: camera.next()
                        if (comparing && fixed == null) {
                            fixed = frame
                            camera.close()
                            ui = ui.copy(preview=false)
                        }
                        budget.reserve(limits)
                        val id = ++settings.serial
                        waiting = id
                        sent = clock()
                        if (automatic) previousSent?.let {
                            val dt = sent-it
                            val rate = "%.2f".format(1000.0/dt.coerceAtLeast(1))
                            stats.interval = "$dt ms · $rate istek/sn"
                        }
                        previousSent = sent
                        stats.request = "#$id yanıt bekleniyor"
                        ui = ui.copy(status="${model.title} · #$id analiz ediliyor (${index+1}/$count)")
                        val p = checkNotNull(provider)
                        val reply = withContext(Dispatchers.IO) { p.analyze(frame.jpeg,mode,question) }
                        ensureActive()
                        val elapsed = clock()-frame.time
                        val duration = clock()-sent
                        stats.request = "#$id tamamlandı · İstek $duration ms"
                        waiting = null
                        val result = ResultFrame(id,frame,model,reply,mode,level,duration,setup,comparing)
                        if (comparing) {
                            stats.success++
                            ui = ui.copy(comparisons=ui.comparisons+result)
                            p.close()
                            provider = null
                            return@repeat
                        }
                        stats.record(elapsed)
                        val done = index+1 == count || budget.count() >= limits.day
                        val status = when {
                            !automatic -> "Tek kare tamamlandı"
                            done -> "İstek sınırında analiz durdu."
                            else -> "Otomatik analiz açık · ${index+1}/$count"
                        }
                        if (elapsed >= mode.ttl) {
                            stats.stale++
                            val warning = "Gecikmiş kare ($elapsed ms). Bulgu seslendirilmedi."
                            ui = ui.copy(result=result,notice=null,status="$status $warning")
                            if (!late || done) say("$status $warning",null)
                            policy = NotificationPolicy()
                            late = true
                        } else {
                            late = false
                            val scene = reply.scene
                            val message = policy.choose(scene,mode)
                            val previous = ui.notice?.takeIf { old ->
                                !old.expired() && (scene.items.any { it.message() == old.text } ||
                                    ui.result?.reply?.scene == scene)
                            }
                            val notice = message?.let { Notice(it,frame.time,id,mode.ttl) } ?: previous
                            if (notice == null) silence()
                            ui = ui.copy(result=result,notice=notice,status=status)
                            if (message != null) say(if (automatic && done) "$message $status" else message,notice)
                            else if (done) say(status,null)
                        }
                        if (done) return@withTimeoutOrNull true
                        delay((settings.interval-(clock()-sent)).coerceAtLeast(0L))
                    }
                    true
                }
                if (completed == null) stop("Oturum süresi doldu. Analiz durdu.",retain=true)
                else {
                    release()
                    val done = if (comparing) "$count model aynı sabit kareyi analiz etti." else ui.status
                    ui = ui.copy(active=false,auto=false,preview=false,status=done)
                    if (comparing) say(done,null)
                }
            } catch (e:CancellationException) { throw e }
            catch (e:Exception) { ensureActive(); failed(e) }
        }
    }
}
