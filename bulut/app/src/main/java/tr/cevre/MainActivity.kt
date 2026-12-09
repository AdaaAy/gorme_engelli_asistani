package tr.cevre

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings as SystemSettings
import android.text.InputFilter
import android.text.InputType
import android.view.*
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.camera.view.PreviewView
import androidx.core.view.*
import androidx.core.net.toUri
import androidx.lifecycle.*
import kotlinx.coroutines.*
import java.text.DateFormat
import java.util.Date

class MainActivity : ComponentActivity() {
    private val cloudKey by lazy { CloudKey(this) }
    private val settings: Settings by viewModels()
    private val journal by lazy { Journal(getSharedPreferences("diagnostics",MODE_PRIVATE)) }
    private lateinit var budget: Budget
    private lateinit var voice: Voice
    private lateinit var camera: CameraFrames
    private lateinit var session: Session
    private lateinit var live: PreviewView
    private lateinit var snapshot: Snapshot
    private lateinit var panel: LinearLayout
    private lateinit var status: TextView
    private lateinit var health: TextView
    private lateinit var notice: TextView
    private lateinit var details: TextView
    private lateinit var metrics: TextView
    private lateinit var primary: Button
    private lateinit var peek: Button
    private lateinit var debug: Button
    private val idleOnly = mutableListOf<Button>()
    private val ink = Color.rgb(11,21,35)
    private val tile = Color.rgb(35,56,79)
    private val mint = Color.rgb(126,242,208)
    private fun dp(n:Int) = (n*resources.displayMetrics.density+0.5f).toInt()
    private fun online(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java)
        return cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    }

    private var replayDialog:ReplayDialog?=null
    private val selectVideo=registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if(uri!=null && uri.scheme=="content") {
            replayDialog=ReplayDialog(this,uri,settings,budget,::online,voice).also { it.show() }
        }
    }
    private var compareIndex = 0
    private lateinit var compareView: LinearLayout
    private lateinit var rawButton: Button
    private var cards = emptyList<ResultFrame>()
    private var privateDialog: AlertDialog? = null
    private var importJob: Job? = null
    private val pick = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            importJob = lifecycleScope.launch {
                try {
                    lifecycle.withResumed { }
                    val quality = settings.quality
                    val frame = withContext(Dispatchers.IO) { galleryFrame(contentResolver,uri,quality) }
                    if (!session.state.value.active && settings.quality == quality) compare(frame)
                } catch (e:CancellationException) { throw e }
                catch (e:Exception) { toast("Görsel açılamadı. JPEG, PNG veya WebP seçin.") }
            }
        }
    }
    private fun toast(message:String) = Toast.makeText(this,message,Toast.LENGTH_LONG).show()
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) session.stop("Kamera izni verildi. İstediğiniz işlemi yeniden seçin.")
        else AlertDialog.Builder(this).setTitle("Kamera izni gerekli")
            .setMessage("Uygulama ayarlarında İzinler ve Kamera bölümlerini açın.")
            .setPositiveButton("Ayarları aç") { _,_ ->
                startActivity(Intent(SystemSettings.ACTION_APPLICATION_DETAILS_SETTINGS,"package:$packageName".toUri()))
            }.setNegativeButton("Kapat",null).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (settings.key.isEmpty()) {
            runCatching { cloudKey.read() }.onSuccess { settings.key = it }
                .onFailure { toast("Saklanan anahtar açılamadı. Bulut ayarlarından yenileyebilirsiniz.") }
        }
        if (android.os.Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        else window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        budget = Budget(getSharedPreferences("budget",MODE_PRIVATE))
        buildUi()
        camera = CameraFrames(this,live)
        voice = Voice(this,::audioFinished) { n,t ->
            if(replayDialog?.audio(n.id,AudioEnd.PLAYING,t)==true) return@Voice
            val stats = settings.stats.getValue(settings.model)
            if (!n.replay && n.id != stats.speechId) {
                settings.trials.items.find { it.id == n.id }?.apply { start = t-n.at; audio = AudioEnd.PLAYING }
                stats.speechId = n.id
                journal.add(settings.model,Stage.TTS_START,ms=t-n.at)
                stats.speech = "#${n.id} · ${t-n.at} ms"
            }
        }
        session = Session(lifecycleScope,camera,settings,budget,journal,::online,::speak,voice::stop)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { session.state.collect { render(it) } }
                while (isActive) {
                    session.checkConnection()
                    render(session.state.value)
                    delay(750)
                }
            }
        }
    }

    override fun onPause() {
        session.stop("Analiz kapalı. Devam etmek için yeniden başlatın.",false)
        settings.trials.items.forEach { it.phrase = null }
        replayDialog?.close()
        replayDialog=null
        importJob?.cancel()
        privateDialog?.dismiss()
        privateDialog = null
        render(session.state.value)
        super.onPause()
    }
    override fun onDestroy() {
        voice.close()
        camera.destroy()
        super.onDestroy()
    }
    private fun audioFinished(n:Notice,reason:AudioEnd,at:Long) {
        if (replayDialog?.audio(n.id,reason,at)==true || n.replay) return
        settings.trials.items.find { it.id == n.id }?.let {
            it.end = at-n.at
            it.audio = reason
            journal.add(it.model,if (reason == AudioEnd.DONE) Stage.TTS_DONE else Stage.TTS_CUT,ms=it.end)
        }
    }
    private fun speak(text: String, notice: Notice?) {
        voice.speak(text,notice)
        if (settings.vibrate) getSystemService(Vibrator::class.java)?.vibrate(
            VibrationEffect.createOneShot(if (notice == null) 60L else 130L,VibrationEffect.DEFAULT_AMPLITUDE))
    }
    private fun start(mode: Mode?, question: String = "",models:List<Model> = emptyList(), gallery:Frame? = null) {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return
        if (mode != null && settings.key.isEmpty()) { setup(); return }
        if (gallery == null && checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            permission.launch(Manifest.permission.CAMERA)
            return
        }
        live.isVisible = gallery == null
        session.start(mode,question,models,gallery)
    }
    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
    private fun LinearLayout.add(v:View,h:Int = -2) {
        addView(v,LinearLayout.LayoutParams(-1,h).apply { topMargin = dp(8) })
    }
    private fun LinearLayout.label(value:String,size:Int = 18,heading:Boolean = false) =
        TextView(this@MainActivity).also {
            it.text = value
            it.textSize = size.toFloat()
            it.setTextColor(if (heading) mint else Color.WHITE)
            if (heading) {
                it.typeface = Typeface.DEFAULT_BOLD
                ViewCompat.setAccessibilityHeading(it,true)
            }
            add(it)
        }
    private fun Button.tint(bg:Int,fg:Int) {
        setTextColor(fg)
        backgroundTintList = null
        background = RippleDrawable(ColorStateList.valueOf(0x44777777),GradientDrawable().apply {
            setColor(bg); cornerRadius = dp(14).toFloat()
        },null)
    }
    private fun LinearLayout.action(name:String, idle:Boolean = false, click:()->Unit) =
        Button(this@MainActivity).also {
            it.isAllCaps = false
            it.text = name
            it.textSize = 20f
            it.minHeight = dp(60)
            it.tint(tile,Color.WHITE)
            it.setPadding(dp(12),dp(10),dp(12),dp(10))
            it.setOnClickListener { click() }
            if (idle) idleOnly.add(it)
            add(it)
        }
    private fun buildUi() {
        val root = column()
        root.setBackgroundColor(ink)
        ViewCompat.setOnApplyWindowInsetsListener(root) { v,i ->
            val edges = i.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(edges.left+dp(16),edges.top,edges.right+dp(16),edges.bottom+dp(10))
            i
        }
        setContentView(root)
        primary = root.action("") {
            if (session.state.value.active) session.stop("Analiz durduruldu.")
            else start(if (settings.interval < 0) Mode.SINGLE else Mode.AUTO)
        }
        primary.minHeight = dp(72)
        primary.typeface = Typeface.DEFAULT_BOLD
        val scroll = ScrollView(this)
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        val c = column()
        scroll.addView(c)
        c.label("Çevre Asistanı",26,true)
        status = c.label("",20)
        notice = c.label("",22)
        health = c.label("",16)
        c.action("Denemeyi değerlendir",true) { review() }
        c.action("Bir kareyi analiz et",true) { start(Mode.SINGLE) }
        c.action("Çevreyi anlat",true) { start(Mode.DESCRIBE) }
        c.action("Nesneleri ve konumlarını incele",true) { start(Mode.SPATIAL) }
        c.action("Nesne ara",true) { ask(Mode.SEARCH) }
        c.action("Soru sor veya yazıyı oku",true) { ask(Mode.QUESTION) }
        c.action("Son bildirimi tekrar et") {
            val n = session.state.value.notice
            if (n == null || n.expired())
                voice.speak("Güncel bildirim yok. Yeni bir kare alın.")
            else voice.speak("Önceki kare. ${n.text}",n.copy(replay=true))
        }
        c.action("Durumu seslendir") { voice.speak("${status.text}. ${health.text}") }
        c.action("Ayarlar ve API anahtarı",true) { setup() }
        c.action("Yerel kadraj ölçümü · 30 saniye",true) {
            AlertDialog.Builder(this).setTitle("Bulut kapalı · 30 saniye")
                .setMessage("Önce sabit durarak telefonu yavaşça çevirin. Yalnız kadraj değişimi ölçülür. Engel uyarısı veya yönlendirme yapılmaz. Görüntüler gönderilmez ve dosyaya kaydedilmez.")
                .setNegativeButton("Vazgeç",null)
                .setPositiveButton("Ölç") { _,_ ->
                    if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
                        permission.launch(Manifest.permission.CAMERA)
                    else { live.isVisible = true; session.localTrial() }
                }.show()
        }
        c.action("Bağlantıyı örnek görselle dene",true) {
            if (settings.key.isBlank()) setup()
            else AlertDialog.Builder(this).setTitle(settings.model.title)
                .setMessage("Google’a yalnızca uygulamanın çizdiği mavi kare ve kırmızı daire gönderilir. Kamera açılmaz. Bir deneme sayılır. Sonuç geliştirici panelinde görünür. Live için yaklaşık 1 dakika uygulamayı açık tutun.")
                .setNegativeButton("Vazgeç",null)
                .setPositiveButton("Dene") { _,_ ->
                    settings.debug = true
                    compareIndex = 0
                    start(Mode.SINGLE,models=listOf(settings.model),gallery=diagnosticFrame())
                }.show()
        }
        c.action("Tanı kayıtları",true) {
            val history = column()
            history.label("En yeni olay üstte. Son 60 teknik olay telefonda tutulur. READY kurulum onayı, VALIDATED geçerli yanıt, STALE geç yanıt, ERROR hata anlamına gelir.")
            history.label(journal.entries().ifBlank { "Henüz kayıt yok." },16)
            AlertDialog.Builder(this).setTitle("Tanı kayıtları")
                .setView(ScrollView(this).apply { addView(history) })
                .setNeutralButton("Kayıtları sil") { _,_ -> journal.clear() }
                .setPositiveButton("Kapat",null).show()
        }
        c.label("Kamera ve ölçümler",21,true)
        peek = c.action("Kamera önizlemesini aç",true) {
            if (camera.active) session.stop("Önizleme kapatıldı.") else start(null)
        }
        live = PreviewView(this).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FIT_CENTER
            contentDescription = "Canlı arka kamera. Nesne işaretleri ayrı karede."
        }
        c.add(live,dp(250))
        debug = c.action("") { settings.debug = !settings.debug; render(session.state.value) }
        panel = column()
        c.add(panel)
        panel.action("Örnek video · Koltuk, minder ve terlik",true) {
            session.stop("Örnek video açılıyor",false)
            val uri="android.resource://$packageName/${R.raw.oda_deneyi}".toUri()
            replayDialog=ReplayDialog(this,uri,settings,budget,::online,voice).also { it.show() }
        }
        panel.action("Video Replay · Yerel veya bulut",true) {
            session.stop("Video seçiliyor",false)
            selectVideo.launch("video/*")
        }
        panel.action("Deney ayarları",true) { experiment() }
        panel.action("Kamera karesini karşılaştır",true) { compare(null) }
        panel.action("Galeriden karşılaştır",true) {
            if (settings.key.isEmpty()) setup() else pick.launch("image/*")
        }
        compareView = column()
        panel.add(compareView)
        metrics = panel.label("")
        panel.label("Son analiz edilen kare",20,true)
        snapshot = Snapshot(this)
        panel.add(snapshot,dp(320))
        details = panel.label("")
        rawButton = panel.action("Nihai JSON’u göster",true) {
            snapshot.result?.let { raw(it) }
        }
        c.label("Araştırma prototipi. Yalnız sabit konumda, kişisel veri içermeyen sahnelerle kullanın. Geçiş güvenliğini belirleyemez.",16)
    }
    private fun TextView.show(s:String) { if (text.toString() != s) text = s }
    private fun render(s:Screen) {
        val title = if (s.active) "Durdur" else if (settings.interval < 0) "Manuel kareyi analiz et" else "Otomatik analizi başlat"
        if (primary.text.toString() != title) {
            primary.text = title
            primary.tint(if (s.active) Color.rgb(255,187,135) else mint,ink)
        }
        idleOnly.forEach { it.isEnabled = !s.active; it.alpha = if (s.active) 0.55f else 1f }
        live.isVisible = s.preview
        if (s.active) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        peek.show(if (s.preview) "Kamera önizlemesini kapat" else "Kamera önizlemesini aç")
        status.show(session.liveStatus() ?: s.status)
        health.show((if (online()) "İnternet bağlı" else "İnternet yok") + " · ${voice.status}\n" +
            if (s.active && !s.cloud) "Yerel kamera · Gönderim yok" else if (settings.key.isEmpty()) "Bulut kapalı. Ayarlardan anahtar girin."
            else "${settings.model.title} · ${cadences[settings.interval]} · Bugün ${budget.count()} deney isteği" +
                if (settings.model.lab) "\nSabit sahne deneyi · Hareket kararlarında kullanmayın." else "")
        notice.isVisible = s.notice != null
        s.notice?.let {
            notice.show(if (!it.expired()) "Kare #${it.id} · ${it.text}"
                else "Son bildirimin süresi doldu.")
        }
        panel.isVisible = settings.debug
        debug.show(if (settings.debug) "Geliştirici panelini gizle" else "Geliştirici panelini aç")

        if (cards !== s.comparisons) {
            cards = s.comparisons
            if (cards.isEmpty()) compareIndex = 0
            compareView.removeAllViews()
            if (cards.isNotEmpty()) compareView.label("Aynı kare · Ayrıntı için model seçin",20,true)
            cards.forEachIndexed { i,card ->
                compareView.action("${card.model.title} · ${card.duration} ms · ${card.reply.scene.items.size} bulgu") {
                    compareIndex = i
                    render(session.state.value)
                }
            }
        }
        val r = cards.getOrNull(compareIndex) ?: s.result
        snapshot.result = if (settings.debug) r else null
        if (!settings.debug) { details.show(""); metrics.show(""); return }
        val model = r?.model ?: settings.model
        metrics.show("${model.id} · Düşünme ${settings.levels[model]}\nHedef ${cadences[settings.interval]}\n" +
            "Yöntem ${if(model==Model.LIVE) "Live" else if(settings.spatial.adaptive) "Adaptif REST" else "REST"} · Son bildirim yaşı ${s.notice?.let { "${(clock()-it.at)/1000} sn" } ?: "—"}\n" +
            s.changes.joinToString("\n") { "${it.kind} · ${it.f.spatial?.priority} · ${it.f.name}" } + "\n" +
            "Cihaz ${budget.count()} · ${settings.limits.rpm}/dk · Google kotası bilinmiyor\n" +
            settings.stats.getValue(model).summary() +
            "\nSon bildirim (geçmiş) · ${s.notice?.text ?: "—"}")
        rawButton.isVisible = r != null
        snapshot.isVisible = r != null
        if (r == null) { details.show("Kayıtlı kare yok"); return }
        details.show(buildString {
            val time = DateFormat.getTimeInstance().format(Date(r.frame.wall))
            appendLine("#${r.id} · $time · ${r.model.id}")

            appendLine(when {
                r.comparison -> "Karşılaştırma · Sabit test görseli"
                clock()-r.frame.time >= r.mode.ttl -> "Eski kare · Süresi doldu"
                else -> "Sabit kare · Canlı değil"
            })
            appendLine("Prompt v${Prompt.revision(r.mode)} · ${r.level} · İstek ${r.duration} ms")
            r.setup?.let { appendLine("Live kurulumu ayrıca $it ms") }
            if (r.comparison) appendLine("JPEG SHA-256 başlangıcı · ${r.frame.digest}")
            appendLine("API modelVersion · ${r.reply.returned ?: "bildirilmedi"}")
            val tokenTitle = if (r.model == Model.LIVE) "Live bildirilen toplam token" else "Token"
            appendLine("${r.frame.image.width} × ${r.frame.image.height} · JPEG ${r.frame.jpeg.size} bayt · $tokenTitle ${r.reply.tokens ?: "—"}")
            if (!r.reply.scene.clear) append("Görüntü yetersiz.")
            else {
                appendLine(r.reply.scene.text)
                r.reply.scene.items.forEachIndexed { i,f ->
                    appendLine("${i+1}. ${f.spatial?.let { "${it.priority} · ${it.zone} · ${it.detail}" } ?: f.message()}")
                    appendLine(f.box?.let { "[${it.top}, ${it.left}, ${it.bottom}, ${it.right}] · Merkez (${it.y}, ${it.x})" }
                        ?: "Geçerli kutu yok")
                    f.point?.let { appendLine("Model noktası [${it.y}, ${it.x}]") }
                    appendLine(when(f.placement) {
                        "surface" -> "Zemin üzerinde"
                        "above" -> "Yukarıda"
                        "region" -> "Çevresel bölge"
                        else -> "Yerleşim bilinmiyor"
                    })
                    if (f.uncertain) appendLine("Model belirsizlik bildirdi.")
                }
            }
        }.trim())
    }
    private fun ask(mode:Mode) {
        if (settings.key.isEmpty()) { setup(); return }
        val input = EditText(this).apply {
            hint = if (mode == Mode.SEARCH) "Örneğin, kapı" else "Örneğin, tabelada ne yazıyor?"
            filters = arrayOf(InputFilter.LengthFilter(200))
            isSaveEnabled = false
        }
        AlertDialog.Builder(this).setTitle(if (mode == Mode.SEARCH) "Aranacak nesne" else "Yeni kare hakkında soru")
            .setMessage("Soru da Google’a gönderilir. Kişisel bilgi yazmayın.")
            .setView(input).setNegativeButton("Vazgeç",null)
            .setPositiveButton("Sor") { _,_ ->
                val q = input.text.toString().trim()
                if (q.isNotEmpty()) start(mode,q)
            }.show()
    }

    private fun secure(dialog:AlertDialog) {
        dialog.create()
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        privateDialog = dialog
        dialog.setOnDismissListener { if (privateDialog === dialog) privateDialog = null }
        dialog.show()
    }

    private val saveTrial = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val data = settings.trials.export()
            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        requireNotNull(contentResolver.openOutputStream(uri,"wt")).use { it.write(data.toByteArray()) }
                    }
                    toast("Ölçümler kaydedildi.")
                } catch (e:CancellationException) { throw e }
                catch (e:Exception) { toast("Ölçümler kaydedilemedi.") }
            }
        }
    }
    private fun review() {
        val trials = settings.trials
        val c = column().apply { setPadding(dp(18),0,dp(18),dp(10)) }
        c.label(trials.summary())
        trials.runs.forEach { run ->
            c.action(run.summary()+"\nZaman çizelgesini incele") {
                privateDialog?.dismiss()
                reviewVideo(run)
            }
        }
        c.label("Son 60 kamera sonucu ve son yerel ölçüm bellekte tutulur. Bir kare seçip birden fazla görüş işaretleyebilirsiniz. Video raporunda anonim test sahnesinin bulguları ve elle girilen olay adları da bulunur.")
        val dialog = AlertDialog.Builder(this).setTitle("Deneme sonuçları")
            .setView(ScrollView(this).apply { addView(c) })
            .setPositiveButton("Kapat",null).create()
        if (trials.items.isNotEmpty() || trials.local.isNotEmpty() || trials.runs.isNotEmpty()) {
            c.action("Ölçümleri JSON olarak kaydet") {
                dialog.dismiss()
                saveTrial.launch("cevre-deneme.json")
            }
            c.action("Yeni deneme için sonuçları temizle") {
                AlertDialog.Builder(this).setMessage("Bellekteki değerlendirmeler ve yerel ölçüm silinsin mi?")
                    .setNegativeButton("Vazgeç",null).setPositiveButton("Sil") { _,_ ->
                        trials.runs.clear()
                        trials.items.clear()
                        trials.local = ""
                        dialog.dismiss()
                    }.show()
            }
        }
        trials.items.forEach { item ->
            c.action(item.label()) {
                dialog.dismiss()
                val choices = Rating.entries
                val checked = BooleanArray(choices.size) { choices[it] in item.ratings }
                val rate = AlertDialog.Builder(this).setTitle("Kare #${item.id}")
                    .setMultiChoiceItems(choices.map { it.label }.toTypedArray(),checked) { _,i,on -> checked[i] = on }
                    .setNegativeButton("Vazgeç") { _,_ -> review() }
                    .setPositiveButton("Kaydet") { _,_ ->
                        item.ratings = choices.filterIndexed { i,_-> checked[i] }.toSet()
                        review()
                    }.create()
                secure(rate)
            }
        }
        secure(dialog)
    }

    private fun reviewVideo(run:ReplayRun) {
        val c=column()
        c.label(run.summary())
        val dialog=AlertDialog.Builder(this).setTitle("Video zaman çizelgesi")
            .setView(ScrollView(this).apply {addView(c)}).setPositiveButton("Kapat",null).create()
        for(f in run.frames) {
            val detail=f.findings.joinToString(" · ") { "${it.spatial?.priority} ${it.name}" }
            c.action("${f.video} ms · ${f.status}\n$detail\n${f.text ?: "Sesli bildirim yok"} · ${f.audio.label}\n${f.judgement ?: "İncele"}") {
                val eligible=run.events.indices.filter { f.video in run.events[it].at until run.events[it].until && f.speech!=null }
                val options=eligible.map {run.events[it].label} + listOf("Yanlış bildirim","Gereksiz tekrar")
                val checked=BooleanArray(options.size) { index -> when(index) {
                    eligible.size -> f.judgement=="yanlış"
                    eligible.size+1 -> f.judgement=="gereksiz tekrar"
                    else -> eligible[index] in f.confirmed
                } }
                AlertDialog.Builder(this).setTitle("Duyulan bildirim hangi olayı karşıladı?")
                    .setMultiChoiceItems(options.toTypedArray(),checked){_,i,b->checked[i]=b}
                    .setPositiveButton("Kaydet"){_,_ ->
                        f.confirmed=eligible.filterIndexed {i,_->checked[i]}.toSet()
                        f.judgement=when {checked[eligible.size]->"yanlış";checked.last()->"gereksiz tekrar";else->"incelendi"}
                        run.reviewed=false
                        dialog.dismiss();reviewVideo(run)
                    }.setNegativeButton("Vazgeç",null).show()
            }
        }
        if(run.model!=null) c.action("İncelemeyi tamamla") {
            run.reviewed=true;dialog.dismiss();review()
        }
        secure(dialog)
    }
    private fun raw(result:ResultFrame) {
        val c = column()
        c.setPadding(dp(16),0,dp(16),dp(10))
        c.label("Doğrulanmış yanıtın ham metni. Geçersiz koordinatlar çizilmez.")
        c.label(result.reply.raw,16)
        secure(AlertDialog.Builder(this).setTitle(result.model.title)
            .setView(ScrollView(this).apply { addView(c) }).setPositiveButton("Kapat",null).create())
    }
    private fun compare(frame:Frame?) {
        if (settings.key.isEmpty()) { setup(); return }
        val c = column().apply { setPadding(dp(18),0,dp(18),dp(10)) }
        if (frame != null) c.add(ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            setImageBitmap(frame.image)
            contentDescription = "Seçilen test görseli"
        },dp(180))
        c.label("Tek JPEG ve aynı mekânsal görev. Her seçim Google’a bir ayrı gönderimdir. Sonuçlar sesli çevre bildirimi oluşturmaz.")
        fun check(name:String,selected:Boolean) = CheckBox(this).also {
            it.text = name; it.isChecked = selected; it.minHeight = dp(52); c.add(it)
        }
        val models = Model.entries.associateWith {
            check("${it.title} · ${settings.levels[it]}",it != Model.LIVE)
        }
        c.label("Model karşılaştırması sabit, kişisel veri içermeyen deney sahneleri içindir.")
        val dialog = AlertDialog.Builder(this).setTitle("Aynı kareyi karşılaştır")
            .setView(ScrollView(this).apply { addView(c) }).setNegativeButton("Vazgeç",null)
            .setPositiveButton("Analiz et",null).create()
        secure(dialog)
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val chosen = models.filterValues { it.isChecked }.keys.toList()
            if (chosen.isEmpty()) toast("Karşılaştırılacak modelleri seçin.")
            else {
                dialog.dismiss()
                compareIndex = 0
                start(Mode.SPATIAL,models=chosen,gallery=frame)
            }
        }
    }
    private fun experiment() {
        val c = column().apply { setPadding(dp(18),0,dp(18),dp(12)); isFocusableInTouchMode = true }
        fun spinner(label:String,choices:List<String>,current:String) = Spinner(this).also {
            c.label(label,18,true)
            it.adapter = ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,choices)
            it.setSelection(choices.indexOf(current))
            it.minimumHeight = dp(52)
            it.contentDescription = label
            c.add(it)
        }
        c.label("Aralık bir hedeftir. Yanıt ve dakika sınırı beklenir. Live üst sınırı 1 kare/sn. Uzun Live oturumlarında bağlam ve token kullanımı büyüyebilir.")
        val interval = spinner("Hedef aralık",cadences.values.toList(),cadences.getValue(settings.interval))
        val edge = spinner("En uzun kenar · piksel",listOf("768","1024","1280","1600","1920"),settings.quality.edge.toString())
        val jpeg = spinner("JPEG kalitesi",listOf("70","82","85","92","95"),settings.quality.jpeg.toString())
        fun toggle(title:String,value:Boolean)=CheckBox(this).also {
            it.text=title; it.isChecked=value; it.minHeight=dp(48); c.add(it)
        }
        val previous=toggle("REST · Önceki doğrulanmış gözlemi ipucu olarak gönder",settings.spatial.prior)
        val boxes=toggle("Sürekli analizde kutu koordinatları",settings.spatial.geometry)
        val adaptive=toggle("REST · Sabit görüntüde daha seyrek gönder",settings.spatial.adaptive)
        val cap=spinner("Sürekli REST çıktı token sınırı",listOf("1024","2048","4096","8192"),settings.spatial.output.toString())
        c.label("Düşünme düzeyleri",20,true)
        val levels = Model.entries.filter { it != Model.LIVE }.associateWith {
            spinner(it.title,it.levels,settings.levels.getValue(it))
        }
        c.label("Live sağlayıcı varsayılanını kullanır. Cihaz limitleri Google kotası değildir. AI Studio limitlerinizi aşmayacak değerler seçin.")
        fun number(name:String,value:Int,max:Int): EditText {
            c.label("$name · 1–$max",18,true)
            return EditText(this).also {
                it.inputType = InputType.TYPE_CLASS_NUMBER
                it.setText(String.format(java.util.Locale.ROOT,"%d",value))
                it.contentDescription = name
                it.minHeight = dp(52)
                c.add(it)
            }
        }
        val l = settings.limits
        val sessionSize = number("Oturum başına istek",l.session,500)
        val minutes = number("Oturum süresi · dakika",l.minutes,60)
        val rpm = number("Dakikada istek",l.rpm,120)
        val dialog = AlertDialog.Builder(this).setTitle("Deney ayarları")
            .setView(ScrollView(this).apply { addView(c) }).setNegativeButton("Vazgeç",null)
            .setPositiveButton("Uygula",null).show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            fun EditText.value() = text.toString().toInt()
            val limits = runCatching { Limits(sessionSize.value(),minutes.value(),rpm.value()) }.getOrNull()
            if (limits == null) toast("Sınırlar için belirtilen aralıkta tam sayı girin.")
            else {
                session.stop("Deney ayarları uygulandı.")
                settings.spatial=SpatialOptions(boxes.isChecked,previous.isChecked,adaptive.isChecked,cap.selectedItem.toString().toInt())
                settings.limits = limits
                settings.interval = cadences.keys.elementAt(interval.selectedItemPosition)
                settings.quality = Quality(edge.selectedItem.toString().toInt(),jpeg.selectedItem.toString().toInt())
                levels.forEach { (model,spinner) -> settings.levels[model] = spinner.selectedItem.toString() }
                dialog.dismiss()
                render(session.state.value)
            }
        }
    }
    private fun setup() {
        val c = column().apply { setPadding(dp(20),0,dp(20),dp(10)); isFocusableInTouchMode = true }
        val scroll = ScrollView(this).apply { addView(c) }
        c.label("Son 60 teknik olay telefonda tutulur. Tanı kayıtlarına içerik veya anahtar yazılmaz. Her analizde seçilen görüntü ve varsa soru Google’a gönderilir. Ücretsiz katmanda veriler ürün geliştirmede kullanılabilir ve insanlar tarafından incelenebilir. İnsan, plaka, özel belge veya kişisel bilgi içeren sahneleri göndermeyin.")
        c.label("Google AI Studio anahtarı",19,true)
        val input = EditText(this).apply {
            hint = if (settings.key.isBlank()) "Anahtarı yapıştır" else "Boş bırakırsanız mevcut anahtar korunur"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        c.add(input)
        fun spinner(title:String,values:List<String>,position:Int):Spinner {
            c.label(title,19,true)
            return Spinner(this).also {
                it.adapter = ArrayAdapter(this,android.R.layout.simple_spinner_dropdown_item,values)
                it.setSelection(position)
                it.minimumHeight = dp(52)
                it.contentDescription = title
                c.add(it)
            }
        }
        val models = spinner("Model",Model.entries.map { it.title },settings.model.ordinal)
        val times = cadences.keys.toList()
        val interval = spinner("Otomatik analiz aralığı",cadences.values.toList(),times.indexOf(settings.interval))
        c.label("Deney ayarlarından cihaz sınırlarını değiştirebilirsiniz. Live en fazla 1 kare/sn gönderir. Google kotası daha düşük olabilir. Uygulama faturalandırmayı doğrulayamaz.")
        fun check(label:String,checked:Boolean) = CheckBox(this).also {
            it.text = label; it.textSize = 18f; it.isChecked = checked; it.minHeight = dp(52); c.add(it)
        }
        val vibration = check("Titreşim",settings.vibrate)
        c.label("Anahtar bu telefonda şifreli saklanır. Yolculuk ve manuel betimleme aynı anahtarı kullanır.")
        c.action("Türkçe ses ayarlarını aç") {
            runCatching { startActivity(Intent("com.android.settings.TTS_SETTINGS")) }
                .onFailure { startActivity(Intent(SystemSettings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        val dialog = AlertDialog.Builder(this).setTitle("Bulut ve ses ayarları").setView(scroll)
            .setNegativeButton("Vazgeç",null).setPositiveButton("Uygula",null)
            .setNeutralButton("Anahtarı sil") { _,_ ->
                if (runCatching { cloudKey.save("") }.isFailure) {
                    toast("Saklanan anahtar silinemedi.")
                    return@setNeutralButton
                }
                settings.key = ""
                session.stop("Anahtar silindi. Bulut kapalı.")
            }.create()
        dialog.create()
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        dialog.setOnDismissListener { input.text.clear() }
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val key = input.text.toString().trim().ifEmpty { settings.key }
            val selected = Model.entries[models.selectedItemPosition]
            if (key.isNotEmpty() && (key.length !in 12..512 || key.any { it.code !in 33..126 })) {
                input.error = "Anahtarı kontrol edin"
                input.requestFocus()
            } else {
                if (key != settings.key && runCatching { cloudKey.save(key) }.isFailure) {
                    toast("Anahtar cihazda saklanamadı.")
                    return@setOnClickListener
                }
                settings.key = key
                settings.vibrate = vibration.isChecked
                settings.model = selected
                settings.interval = times[interval.selectedItemPosition]
                dialog.dismiss()
                session.stop(if (key.isEmpty()) "Bulut kapalı." else "${selected.title} seçildi. Bir analiz seçin.")
            }
        }
    }
}
