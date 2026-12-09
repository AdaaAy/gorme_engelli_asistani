package tr.cevre

import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalDate
import kotlin.math.ceil

class Settings : ViewModel() {
    val trials = Trials()
    var spatial = SpatialOptions()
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

data class Limits(val session:Int = 12,val minutes:Int = 2,val rpm:Int = 5) {
    init { require(session in 1..500 && minutes in 1..60 && rpm in 1..120) }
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
        if (waitMs(limits) > 0) throw Issue("Cihazın istek sınırına ulaşıldı.",Fault.BUDGET)
        if (!prefs.edit().putString("day",day).putInt("used",n+1)
                .putString("minute",(recent(now)+now).joinToString(",")).commit())
            throw Issue("İstek sayacı kaydedilemedi.",Fault.BUDGET)
    }
}

data class ResultFrame(val id:Int,val frame:Frame,val model:Model,val reply:Reply,
    val mode:Mode,val level:String,val duration:Long,val setup:Long?,val comparison:Boolean)
data class Notice(val text:String,val at:Long,val id:Int,val ttl:Long,val replay:Boolean = false) {
    val speechBudget get() = if (ttl == Mode.AUTO.ttl) 14_000L else 55_000L
    fun expired(now:Long = clock()) = now-at >= ttl
}
data class Screen(
    val active:Boolean = false, val auto:Boolean = false,
    val status:String = "Hazır", val result:ResultFrame? = null,
    val notice:Notice? = null, val preview:Boolean = false,
    val changes:List<Change> = emptyList(), val comparisons:List<ResultFrame> = emptyList(), val cloud:Boolean = false
)

class Session(
    private val scope: CoroutineScope, private val camera: CameraFrames,
    private val settings: Settings, private val budget: Budget, private val journal:Journal,
    private val online: () -> Boolean, private val say: (String, Notice?) -> Unit,
    private val silence: () -> Unit
) {
    val state = MutableStateFlow(Screen())
    private var task:Job? = null
    private var provider:VisionProvider? = null
    private var waiting:Int? = null
    private var sent = 0L
    private var viewReset=false
    private var recovering=false
    private var started = 0L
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
        if (ui.active) journal.add(model,Stage.STOP,if (!announce) Fault.PAUSE else null)
        task?.cancel()
        task = null
        recovering=false
        waiting?.let { stats.canceled++; stats.request = "#$it iptal edildi · ${clock()-sent} ms" }
        waiting = null
        release()
        silence()
        ui = Screen(status = reason,comparisons = if (retain) ui.comparisons else emptyList())
        if (announce) say(reason,null)
    }

    // Local-only experiment. No provider, JPEG, budget reservation or mobility cues.
    fun localTrial() {
        if (ui.active) return
        stop("Hazırlanıyor",false)
        ui = Screen(active=true,preview=true,status="Yerel kadraj ölçümü hazırlanıyor")
        task = scope.launch {
            try {
                camera.open(Quality(768))
                val study = DelayStudy()
                say("Yerel ölçüm başladı. Otuz saniye. Çevre bildirimi yapılmayacak.",null)
                val origin = clock()
                for (sec in 1..30) {
                    delay((origin+sec*1000-clock()).coerceAtLeast(0))
                    ui = ui.copy(status="Yerel ölçüm · $sec / 30 sn · Buluta gönderim yok")
                    if (sec >= 8) study.observe(camera.history,origin+sec*1000)
                }
                release()
                val result = study.summary()
                settings.trials.local = result
                ui = Screen(status="Yerel ölçüm bitti.\n$result")
                say("Yerel ölçüm bitti. $result",null)
            } catch(e:CancellationException) { throw e }
            catch(e:Exception) { ensureActive(); stop("Yerel kamera ölçümü yapılamadı.") }
        }
    }
    fun liveStatus():String? {
        val p = provider as? RoboticsLive ?: return null
        if (waiting == null) return null
        val message = when(p.progress) {
            Stage.WS_SENT -> "Google’dan ilk mesaj bekleniyor"
            Stage.WS_RECEIVED -> "Mesaj geldi, sonuç bekleniyor"
            Stage.WS_PARTS -> "Yanıt parçaları alınıyor"
            Stage.WS_CALL -> "Sahne raporu denetleniyor"
            Stage.WS_ACK -> "Rapor geldi, tur kapanışı bekleniyor"
            Stage.WS_COMPLETE -> "Tur kapandı"
            else -> "Kare hazırlanıyor"
        }
        return "Live · $message · ${(clock()-sent)/1000} sn"
    }
    fun checkConnection() {
        if (!ui.active || !ui.cloud) return
        ui.notice?.let { previous ->
            if(ui.auto && camera.history.check(previous.at,clock())==Match.CHANGED) {
                viewReset=true
                silence()
                ui=ui.copy(notice=null,status="Kadraj değişti. Sonraki gözlem bekleniyor.")
                journal.add(model,Stage.VIEW_CHANGED)
            }
        }
        if (!online()) failed(Issue(Fault.NETWORK))
        else if(!recovering && waiting!=null) (provider as? RoboticsLive)?.failure?.let { failed(it) }
    }
    private fun failed(e:Exception) {
        val issue = (e as? Issue) ?: Issue(Fault.PROTOCOL)
        val reason = issue.reason
        journal.add(model,Stage.ERROR,issue.fault,issue.code,clock()-started)
        waiting?.let { stats.failed++; stats.request = "#$it · ${clock()-sent} ms · $reason" }
        waiting = null
        val fallback = if(model==Model.LIVE && issue.fault in setOf(Fault.SERVER,Fault.MODEL)) " Ayarlardan standart ER 2 seçilebilir." else ""
        stop("${model.title} · $reason Analiz durdu.$fallback",retain=true)
    }

    fun start(mode:Mode?,question:String = "",compare:List<Model> = emptyList(),gallery:Frame? = null) {
        if (ui.active) return
        val comparing = compare.isNotEmpty()
        val automatic = mode == Mode.AUTO
        val limits = settings.limits
        val count = if (comparing) compare.size else if (automatic) limits.session else 1
        if (mode != null && (settings.key.isBlank() || (automatic && settings.interval < 0))) return
        if (comparing && count > limits.session) {
            stop("Karşılaştırma için cihazın oturum sınırı yetersiz.")
            return
        }
        model = compare.firstOrNull() ?: settings.model
        viewReset=false
        started = clock()
        journal.add(model,Stage.START)
        silence()
        ui = Screen(active=true,auto=automatic,preview=gallery == null,cloud=mode != null,status="Hazırlanıyor")
        task = scope.launch {
            try {
                if (gallery == null) {
                    try { camera.open(settings.quality) }
                    catch (e:CancellationException) { throw e }
                    catch (e:Exception) { throw Issue("Arka kamera açılamadı. İzni ve kamerayı kontrol edin.",Fault.CAMERA) }
                } else camera.close()
                if (mode == null) {
                    ui = ui.copy(active=false,status="Önizleme açık. Görüntü gönderilmiyor.")
                    return@launch
                }
                var memory=SceneMemory()
                var prevFrame:Long?=null
                var policy = NotificationPolicy()
                var fixed = gallery
                var previousSent:Long? = null
                var previousSkip:Outcome? = null
                if (!comparing) stats.interval = "—"
                if (automatic) say("Otomatik analiz başladı.",null)
                val completed = withTimeoutOrNull(limits.minutes*60_000L) {
                    repeat(count) { index ->
                        if (comparing) model = compare[index]
                        if (!online()) throw Issue(Fault.NETWORK)
                        // Wait before taking a fresh frame, never queue frames while throttled.
                        val wait = budget.waitMs(limits)
                        if (wait > 0) {
                            ui = ui.copy(status="Cihazın dakika sınırı · ${(wait+999)/1000} sn beklenecek")
                            journal.add(model,Stage.RATE_WAIT,ms=wait)
                            delay(wait)
                        }
                        val level = settings.levels.getValue(model)
                        var setup:Long? = null
                        if (provider == null) {
                            val p = if (model == Model.LIVE) RoboticsLive(settings.key) else Gemini(settings.key,model,level)
                            if (p is Gemini) p.options=settings.spatial
                            if (p is RoboticsLive && automatic) p.continuous=settings.spatial
                            provider = p
                            ui = ui.copy(status="${model.title} bağlantısı hazırlanıyor")
                            val t = clock()
                            if (model == Model.LIVE) journal.add(model,Stage.CONNECT)
                            try { p.open() } catch(e:Issue) {
                                if(p !is RoboticsLive || e.code!=503) throw e
                                journal.add(model,Stage.ERROR,Fault.SERVER,503,clock()-t)
                                recovering=true
                                p.close()
                                ui=ui.copy(status="Live kurulumunda 503. İki saniye sonra bir kez yeniden bağlanılıyor.")
                                delay(2000)
                                val retry=RoboticsLive(settings.key)
                                retry.continuous=p.continuous
                                provider=retry
                                try { retry.open() } finally { recovering=false }
                            }
                            if (model == Model.LIVE) journal.add(model,Stage.READY,ms=clock()-t)
                            if (model == Model.LIVE) setup = clock()-t
                        }
                        if (model == Model.LIVE) delay(RoboticsLive.cooldown())
                        if(automatic && settings.spatial.adaptive && model!=Model.LIVE) {
                            prevFrame?.let { old ->
                                val deadline=old+maxOf(8000,settings.interval).toLong()
                                while(clock()<deadline && camera.history.check(old,clock())==Match.SIMILAR)
                                    delay(250)
                            }
                        }
                        val frame = fixed ?: camera.next()
                        prevFrame=frame.time
                        if (comparing && fixed == null) {
                            fixed = frame
                            camera.close()
                            ui = ui.copy(preview=false)
                        }
                        budget.reserve(limits)
                        val id = ++settings.serial
                        waiting = id
                        sent = clock()
                        journal.add(model,Stage.REQUEST)
                        if (automatic) previousSent?.let {
                            val dt = sent-it
                            val rate = "%.2f".format(1000.0/dt.coerceAtLeast(1))
                            stats.interval = "$dt ms · $rate istek/sn"
                        }
                        previousSent = sent
                        stats.request = "#$id yanıt bekleniyor"
                        ui = ui.copy(status="${model.title} · #$id analiz ediliyor (${index+1}/$count)")
                        val p = checkNotNull(provider)
                        if (p is RoboticsLive) {
                            val start = sent
                            p.trace = { journal.add(Model.LIVE,it,ms=clock()-start) }
                        }
                        val hint=if(automatic && model!=Model.LIVE && settings.spatial.prior && ui.result?.let {frame.time-it.frame.time<25_000}==true) memory.context() else question
                        val sentTick=tick()
                        val reply = withContext(Dispatchers.IO) { p.analyze(frame.jpeg,mode,hint) }
                        ensureActive()
                        val elapsed = clock()-frame.time
                        val duration = clock()-sent
                        if (p is RoboticsLive)
                            journal.add(model,if (p.receivedReport) Stage.LIVE_REPORT else Stage.LIVE_TEXT)
                        journal.add(model,Stage.VALIDATED,ms=duration)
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
                        val timing=buildTimeline(frame,sent,sentTick,reply,setup)
                        stats.record(elapsed)
                        val done = index+1 == count
                        val status = when {
                            !automatic -> "Tek kare tamamlandı"
                            done -> "İstek sınırında analiz durdu."
                            else -> "Otomatik analiz açık · ${index+1}/$count"
                        }
                        val skip = when {
                            clock()-frame.time >= mode.ttl -> Outcome.LATE
                            !automatic -> null
                            else -> when(camera.history.check(frame.time,clock())) {
                                Match.CHANGED -> Outcome.CHANGED
                                Match.UNKNOWN -> Outcome.UNKNOWN
                                Match.SIMILAR -> null
                            }
                        }
                        if (skip != null) {
                            val stage = when(skip) {
                                Outcome.CHANGED -> Stage.VIEW_CHANGED
                                Outcome.UNKNOWN -> Stage.VIEW_UNKNOWN
                                else -> Stage.STALE
                            }
                            journal.add(model,stage,ms=elapsed)
                            if (skip == Outcome.LATE) stats.stale++
                            settings.trials.add(Trial(id,model,mode,elapsed,skip,timing=timing))
                            val warning = "${skip.label}. Bulgu okunmadı."
                            ui = ui.copy(result=result,notice=null,changes=emptyList(),status="$status $warning")
                            if (previousSkip != skip || done) say(if (done) "$warning $status" else warning,null)
                            policy = NotificationPolicy()
                            memory=SceneMemory()
                            previousSkip = skip
                        } else {
                            previousSkip = null
                            val scene = reply.scene
                            if(viewReset) {memory=SceneMemory();viewReset=false}
                            val update=if(automatic) memory.update(scene,frame.time) else null
                            val message=if(update!=null) update.message else policy.choose(scene,mode)
                            if(update!=null) ui=ui.copy(changes=update.changes)
                            settings.trials.add(Trial(id,model,mode,elapsed,
                                if (message == null) Outcome.REPEAT else Outcome.OFFERED,message,timing=timing))
                            val previous = ui.notice?.takeIf { old ->
                                (scene.items.any { it.brief() == old.text || it.message() == old.text || it.spatial?.detail?.let(old.text::contains)==true } ||
                                    ui.result?.reply?.scene == scene)
                            }
                            val notice = message?.let { Notice(it,frame.time,id,mode.ttl) } ?: previous
                            if (notice == null) silence()
                            ui = ui.copy(result=result,notice=notice,status=status)
                            if (message != null) say(if (automatic && done) "$message Bitti." else message,notice)
                            else if (done) say(status,null)
                        }
                        if (done) return@withTimeoutOrNull true
                        delay((settings.interval-(clock()-sent)).coerceAtLeast(0L))
                    }
                    true
                }
                if (completed == null) failed(Issue("Oturum süresi doldu.",Fault.BUDGET))
                else {
                    journal.add(model,Stage.END)
                    release()
                    val done = if (comparing && count == 1) "${model.title} · Sabit görsel yanıtı doğrulandı."
                        else if (comparing) "$count model aynı sabit kareyi analiz etti." else ui.status
                    ui = ui.copy(active=false,auto=false,preview=false,status=done)
                    if (comparing) say(done,null)
                }
            } catch (e:CancellationException) { throw e }
            catch (e:Exception) { ensureActive(); failed(e) }
        }
    }
}
