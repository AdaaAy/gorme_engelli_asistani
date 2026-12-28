package dev.adim.lab

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.adim.core.Choice
import dev.adim.core.SoundProfile
import dev.adim.lab.feedback.loadProfile
import dev.adim.lab.feedback.storeProfile
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight.Companion.Bold
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.adim.core.Model
import dev.adim.core.NearState
import dev.adim.lab.data.*
import dev.adim.lab.model.hasObjectModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun QuickStart(lab:Lab, ui:Ui, live:StartLive,prefs:Preferences,save:(Preferences)->Unit,ar:ArStatus=rememberArStatus(),advanced:(Boolean)->Unit) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ask by rememberSaveable { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf(if(prefs.welcomed) Screen.HOME else Screen.WELCOME) }
    var journey by remember { mutableStateOf(dev.adim.lab.route.RideService.active) }
    var walked by remember { mutableStateOf<String?>(null) }
    var proposed by remember { mutableStateOf<SoundProfile?>(null) }
    // Whoever touches anything has found the way without the question.
    var asked by rememberSaveable { mutableStateOf(false) }
    fun go(target:Screen) {
        // Coming back to the home screen asks for the mode again, so no tap is needed.
        asked=target!=Screen.HOME
        lab.clearMessage()
        page=target
    }
    fun back() {
        if(page==Screen.AUDIO) proposed=null
        go(when(page) {
            Screen.TOOLS,Screen.WELCOME,Screen.VOICE -> Screen.SETTINGS
            Screen.AUDIO,Screen.STUDY,Screen.EXPERIMENT,Screen.WALK,Screen.PLAN,Screen.OBJECTS,Screen.HISTORY,Screen.RECEIPT -> Screen.TOOLS
            else -> Screen.HOME
        })
    }
    // The limits were accepted in the introduction, so one tap starts.
    var staged by rememberSaveable { mutableStateOf(false) }
    fun walk(stage:Boolean=staged) { asked=true; staged=stage; lab.clearMessage(); live(Model.LIVE,true,false,false,prefs.guidance(context).copy(previewAR=stage)) }
    fun camera()=live(Model.LIVE,false,false,false,FieldOptions())
    var exportId by rememberSaveable { mutableStateOf<String?>(null) }
    var exporting by remember { mutableStateOf(false) }
    val saveZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val id = exportId
        exportId = null
        if (uri!=null && id!=null) {
            exporting = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        checkNotNull(context.contentResolver.openOutputStream(uri,"wt")).use { writeReport(context,id,it) }
                    }
                    Toast.makeText(context,"ZIP kaydedildi",Toast.LENGTH_LONG).show()
                } catch (_:Exception) {
                    lab.message("ZIP yazılamadı. Test verileri telefonda duruyor. Başka bir klasör seçin.")
                } finally { exporting=false }
            }
        }
    }
    fun export(id:String) {
        exportId=id
        try { saveZip.launch("Adim-$id.zip") }
        catch (_:android.content.ActivityNotFoundException) {
            exportId=null
            lab.message("Dosya seçici açılamadı. Sonuçları USB ile alabilirsiniz.")
        }
    }
    val completed by completedRuns.collectAsState()
    val active=ui.running || ui.saving || exporting
    val objects=remember { context.hasObjectModel() }
    val plain=ui.guiding && !prefs.observer && ui.monoStatus==null
    val profile=remember(page,ui.running,ui.saving,completed) { loadProfile(context) }
    var last by remember { mutableStateOf(ui.written) }
    LaunchedEffect(ui.running,ui.written) {
        if(ui.running) {
            page=if(plain) Screen.END else Screen.TOOLS
            last=null
        } else if(!plain && ui.written!=null && ui.written!=last) {
            last=ui.written
            page=Screen.RECEIPT
        }
    }
    BackHandler(enabled=active || page!=Screen.HOME && (page!=Screen.WELCOME || prefs.welcomed)) {
        if(ui.running) lab.stop() else if(!active) back()
    }
    val homeName=stringResource(R.string.home)
    val aheadName=stringResource(R.string.voice_ahead)
    val leftName=stringResource(R.string.voice_left)
    if(prefs.speech) {
        var told by remember { mutableStateOf<String?>(null) }
        told?.let { text -> key(text,Commands.asked) { dev.adim.lab.route.Announce(text,prefs) } }
        val noRoute=stringResource(R.string.voice_no_route)
        val remaining=ui.route.remaining?.let { stringResource(R.string.route_left,it)+ui.route.turn?.let { t -> ". "+t.prompt }.orEmpty() }
        VoiceControl(prefs.rate) {
            if(ui.running) listOf(aheadName to lab::describe,leftName to { told=remaining ?: noRoute })
            else if(journey==null) listOf(homeName to { go(Screen.HOME) })
            else emptyList()
        }
    }
    if(ask) CaptureDialog(ar,{ask=false}) { depth ->
        ask=false
        live(null,depth,false,true,FieldOptions(quickCapture=true))
    }
    // These screens are for the person who walks. Nothing technical may appear on them.
    if(ui.running && plain) { Roomy { if(ui.stage) StageScreen(ui) { lab.stop() } else WalkScreen(ui,lab::describe) { lab.stop() } }; return }
    val currentTrip=journey
    if(currentTrip!=null && !active) {
        Roomy {
            val leg="${currentTrip.index}-${currentTrip.leg}"
            dev.adim.lab.route.JourneyScreen(currentTrip,prefs,ar,ui.error,
                change={ journey=it },finish={ journey=null; walked=null; go(Screen.HOME) },
                auto=walked!=leg,started={ walked=leg },
                launchWalk={ path -> live(Model.LIVE,true,false,false,prefs.guidance(context,path)) })
        }
        return
    }
    if(!ui.running && !exporting) when(page) {
        Screen.END -> { LaunchedEffect(Unit) { kotlinx.coroutines.delay(2500); Commands.ask(true) }; Roomy { EndScreen(ui,{ if(ui.routed) go(Screen.ROUTE) else walk() }) { go(Screen.HOME) } }; return }
        Screen.WELCOME -> { Roomy { Welcome(prefs.speech,prefs.rate,::back,if(prefs.welcomed) null else ({ save(prefs.copy(welcomed=true)); go(Screen.HOME); asked=false })) }; return }
        Screen.READ -> { Roomy { ReadPage(prefs.rate) { go(Screen.HOME) } }; return }
        Screen.HOME -> {
            // Once for each opening of the app. Without depth the walk and the route cannot be offered, so nothing is asked.
            if(prefs.ask && prefs.speech && !asked && ar==ArStatus.READY) AskMode(prefs.rate,{ asked=true }) { when(it) {
                Choice.WALK -> walk(false)
                Choice.ROUTE -> go(Screen.ROUTE)
                Choice.READ -> go(Screen.READ)
                Choice.NONE -> {}
            } }
            Roomy { Home(ar,ui.error,{walk(false)},{go(Screen.ROUTE)},{go(Screen.READ)}) { go(Screen.SETTINGS) } }; return
        }
        else -> Unit
    }
    val full=!active && page in listOf(Screen.SETTINGS,Screen.TOOLS,Screen.ROUTE,Screen.VOICE)
    val d=LocalDensity.current
    val large=full && LocalConfiguration.current.screenWidthDp>=600
    CompositionLocalProvider(LocalDensity provides if(large) Density(d.density*1.35f,d.fontScale) else d) { Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal=if(full) 12.dp else 18.dp,vertical=10.dp).heightIn(min=64.dp),
            verticalAlignment=Alignment.CenterVertically) {
            if(!active) IconButton(onClick=::back,modifier=Modifier.size(64.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack,"Geri",Modifier.size(36.dp),colors.primary) }
            Text(if(active) "Adım" else page.title,fontSize=32.sp,lineHeight=38.sp,
                fontWeight=Bold,modifier=Modifier.weight(1f).semantics { heading() })
            if(active) Text(when {
                exporting || ui.saving -> "Kaydediliyor"
                ui.benchmark -> "Hız testi"
                ui.nearTest && !ui.guiding -> if(ui.scanTest) "Rota ve tarama" else "Engel denemesi"
                ui.checkDepth -> "Derinlik"
                ui.replay -> "Karşılaştırma"
                ui.capture -> "Kayıt"
                ui.guiding -> if(ui.routed) "Hedefe git" else "Yürüyüş"
                ui.rgbOnly -> "Canlı kamera"
                else -> "Saha testi"
            },color=colors.primary,fontWeight=Bold,fontSize=18.sp)
        }
        Line()
        val body=Modifier.weight(1f).fillMaxWidth().padding(horizontal=if(full) 0.dp else 18.dp)
        if(!active && page==Screen.HISTORY) {
            val history by produceState<List<SavedRun>?>(null,completed) {
                value=withContext(Dispatchers.IO) { sessionHistory(context) }
            }
            LazyColumn(body,verticalArrangement=Arrangement.spacedBy(12.dp)) {
                item {
                    Text(when {
                        history==null -> "Kayıtlar yükleniyor…"
                        history.isNullOrEmpty() -> "Henüz sonuç yok. Bir testi bitirdiğinde kaydı burada bulabilirsin."
                        else -> "ZIP raporu yalnızca ölçümleri içerir. Fotoğraflar telefonda kalır."
                    },color=colors.onSurfaceVariant)
                }
                items(history.orEmpty(),key={it.id}) { run ->
                    HistoryRow(run,{ lab.start(null,false,false,false,run.clip) }) { export(run.id) }
                }
            }
        } else if(!active && page==Screen.AUDIO) {
            Box(body) {
                Calibration(proposed ?: profile) { storeProfile(context,it); back() }
            }
        } else if(!active && page==Screen.STUDY) {
            Box(body) {
                ListeningPanel(profile,{
                    proposed=it; page=Screen.AUDIO
                },{
                    storeProfile(context,profile.copy(calibrated=false)); back()
                })
            }
        } else key(page,ui.running,ui.replay) {
            Column(body.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(if(full) 0.dp else 13.dp)) {
                if(!full) Spacer(Modifier.height(1.dp))
                ui.error?.let { Text(it,color=colors.error,modifier=Modifier.padding(horizontal=if(full) 24.dp else 0.dp,vertical=if(full) 12.dp else 0.dp).semantics { liveRegion=LiveRegionMode.Polite }) }
                when {
                    ui.saving || exporting -> Block {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(if(exporting) "ZIP hazırlanıyor…" else "Kaydediliyor… Uygulamayı açık tut.")
                    }
                    ui.running && ui.guiding -> GuidancePanel(ui,lab::mark)
                    ui.running -> Running(ui,lab::mark)
                    page==Screen.RECEIPT -> {
                        ui.written?.let { id -> Receipt(ui) { export(id) } }
                        TextButton(onClick={go(Screen.HOME)},modifier=Modifier.fillMaxWidth()) { Text("Ana ekrana dön") }
                    }
                    page==Screen.SETTINGS -> SettingsPage(prefs,save,objects,if(ar==ArStatus.CAMERA) null else ({walk(true)}),::go)
                    page==Screen.VOICE -> VoicePage(prefs.rate)
                    page==Screen.TOOLS -> ToolsPage(prefs,{save(prefs.copy(observer=it))},::go,{ask=true},::camera,objects,profile.calibrated,{save(prefs.copy(model=it))},advanced,{go(Screen.EXPERIMENT)},
                        {lab.start(prefs.model,false,false,false,options=FieldOptions(speedTest=true))},
                        if(ar==ArStatus.CAMERA) null else ({live(null,true,false,false,FieldOptions(compareDepth=true,previewAR=true))}),
                        if(ar==ArStatus.CAMERA) null else ({live(null,true,false,false,FieldOptions(compareDepth=true,previewAR=true,nearTest=true))}),
                        if(ar==ArStatus.CAMERA) null else ({live(null,true,false,false,FieldOptions(compareDepth=true,previewAR=true,nearTest=true,pairDepth=true))}),
                        if(ar==ArStatus.CAMERA) null else ({go(Screen.WALK)})) {
                        live(Model.LIVE,true,false,false,FieldOptions(prefs.feedback,prefs.corridor,accessible=true))
                    }
                    page==Screen.OBJECTS -> ObjectsPage()
                    page==Screen.WALK -> WalkPage(prefs,live)
                    page==Screen.ROUTE -> { Spacer(Modifier.height(16.dp)); dev.adim.lab.route.RouteSteps({go(Screen.HOME)},prefs,ar,{ walked=null; journey=it }) { path,again ->
                        live(Model.LIVE,true,false,false,prefs.guidance(context,path,again))
                    } }
                    page==Screen.PLAN || page==Screen.EXPERIMENT -> RoutePage(prefs,page==Screen.EXPERIMENT,ar,live)
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        if (ui.running) Button(onClick={lab.stop()},modifier=Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=12.dp).heightIn(min=72.dp),
            shape=RoundedCornerShape(4.dp), colors=ButtonDefaults.buttonColors(containerColor=colors.error,contentColor=colors.background)) {
            Icon(Icons.Rounded.Stop,null)
            Text(if (ui.replay) "Karşılaştırmayı durdur" else "Durdur ve kaydet",fontSize=22.sp,fontWeight=Bold)
        }
    } }
}

@Composable private fun Running(ui:Ui,mark:(String)->Unit) {
    val colors=MaterialTheme.colorScheme
    when {
        ui.benchmark -> {
            Text(ui.title,fontSize=22.sp,fontWeight=Bold)
            Text(ui.status)
            LinearProgressIndicator(modifier=Modifier.fillMaxWidth())
            Text("Kamera kapalı. Aynı iki yapay görüntü farklı motorlarda işleniyor. Test otomatik biter. Lütfen uygulamayı açık tut.")
        }
        ui.nearTest -> {
            Text("${if(ui.scanTest) "Rota ve tarama" else "Engel uyarısı"} denemesi · ${ui.elapsed} sn",fontSize=21.sp,fontWeight=Bold)
            NearHeadline(ui)
            ui.route.takeIf { it.state!=dev.adim.core.RouteState.LOCAL }?.let { r -> Block {
                Text(r.turn?.takeIf { r.state==dev.adim.core.RouteState.FOLLOW }?.prompt ?: r.label,fontWeight=Bold,fontSize=18.sp)
                Text(listOfNotNull(r.remaining?.let { "Kalan $it m" },r.accuracy?.let { "GPS ±$it m" }).joinToString(" · "),color=colors.onSurfaceVariant)
            } }
            if(ui.scanTest) ScanPanel(ui.scan,mark)
            if(ui.pairDepth) PlacePanel(ui.pairStatus,mark)
            if(ui.tooLow) Text(dev.adim.core.TiltGuide.MESSAGE,fontWeight=Bold,fontSize=20.sp,color=colors.tertiary)
            Text("Telefonu göğüs hizasında tut. Başlangıçta 20–30 cm yana kaydır, yalnız döndürme.")
            ui.feedback?.let { Text(it,color=colors.onSurfaceVariant) }
            Preview(ui,false) {}
            DiagnosticsPanel(ui)
        }
        ui.checkDepth -> {
            Text("AR derinlik testi · ${ui.elapsed} sn",fontSize=21.sp,fontWeight=Bold)
            Text("Sabit bir yerde dur. Desenli zemini görecek şekilde telefonu yavaşça yana taşı. 30 saniye sonra durdur. Uyarı ve yönlendirme kapalı.")
            DiagnosticsPanel(ui)
            Preview(ui,false) {}
        }
        ui.capture -> {
            Text(if(ui.image==null) "Kamera bekleniyor…" else "Kalan süre · ${(30-ui.elapsed).coerceAtLeast(0)} sn",
                fontSize=24.sp,fontWeight=Bold)
            LinearProgressIndicator(progress={ (ui.elapsed/30f).coerceIn(0f,1f) },modifier=Modifier.fillMaxWidth())
            Text(if (ui.rgbOnly) "Yalnız kamera · Engel uyarısı kapalı" else "Kamera ve derinlik · Engel uyarısı kapalı")
            Preview(ui,false) {}
            DiagnosticsPanel(ui)
            Text("Kayıt bitince karşılaştırma kendiliğinden başlar. Erken durdurursanız kaydı geçmişten seçebilirsiniz.")
        }
        ui.replay -> {
            Text(ui.title,fontSize=24.sp,fontWeight=Bold)
            LinearProgressIndicator(progress={ ui.step.toFloat()/ui.steps.coerceAtLeast(1) },modifier=Modifier.fillMaxWidth())
            Text("${ui.step} / ${ui.steps} kare · ${ui.results.size} / ${Model.entries.size} model tamamlandı")
            Text(ui.status,color=colors.primary)
            Text("Kamera kapalı. Sonuçlar kaydedilene kadar uygulamayı açık tutun.")
            Times(ui)
        }
        ui.rgbOnly -> {
            var overlay by remember { mutableStateOf(true) }
            Text(ui.title,fontSize=20.sp,fontWeight=Bold)
            Preview(ui,overlay) { overlay=!overlay }
            LiveMetrics(ui)
            if(overlay && ui.preview!=null && ui.overlay!=null) Text("Tahmini büyütmek veya küçültmek için küçük görüntüye dokun.",fontSize=14.sp)
            Text("Yalnızca yüzey tahmini. Mesafe ölçümü ve engel uyarısı yok.",color=colors.tertiary)
            Text("${ui.frames} kare işlendi · ${ui.elapsed} sn")
        }
        else -> {
            FieldPanel(ui)
            Text("${ui.elapsed} sn · ${ui.frames} kare işlendi. Bitirmek için aşağıdaki düğmeye dokunun.")
            ui.feedback?.let { Text(it,color=colors.onSurfaceVariant) }
        }
    }
    if (!ui.benchmark && !ui.replay && !ui.rgbOnly && !ui.hasDepth) Text("Derinlik bekleniyor. Telefonu yavaşça yana hareket ettirin.",color=colors.tertiary)
    ui.quality?.issue?.let { Text(it,color=colors.tertiary) }
}

/** The same state that beeps and speaks, so the screen cannot disagree with the sound. */
@Composable internal fun NearHeadline(ui:Ui) {
    val colors=MaterialTheme.colorScheme
    Text(when(ui.near) {
        NearState.NEAR -> if(ui.nearStop) "Dur. Önünde engel var" else "Yaklaşık 1,5 metre içinde bir şey var"
        NearState.WATCH -> "Ölçüm sürüyor. Bu, yolun boş olduğunu göstermez."
        else -> when {
            // The main screen says the hint once, then names the missing data after six seconds.
            !ui.nearReady && !(ui.guiding && ui.elapsed>=6) -> dev.adim.core.NearGuard.PREPARING
            ui.guiding -> stringResource(R.string.prototype_stop_scan)
            else -> "Dur. Önümü göremiyorum"
        }
    },fontSize=26.sp,lineHeight=32.sp,fontWeight=Bold,
        color=when(ui.near) { NearState.NEAR -> colors.error; NearState.WATCH -> colors.onSurface; else -> colors.tertiary })
}

@Composable private fun Receipt(ui:Ui,export:()->Unit) {
    val colors=MaterialTheme.colorScheme
    Block {
        Text("Sonuçlar kaydedildi",color=colors.primary,fontWeight=Bold,fontSize=20.sp,
            modifier=Modifier.semantics { liveRegion=LiveRegionMode.Polite })
        Text("${ui.title} · ${ui.written?.takeLast(6)}",color=colors.onSurfaceVariant)
        when {
            ui.replay && ui.results.size<Model.entries.size -> Text("Karşılaştırma eksik. Kaydı geçmişten tekrar çalıştırın.",color=colors.tertiary)
            ui.replay && ui.rgbOnly -> Text(stringResource(R.string.compare_rgb_done))
            ui.replay && ui.results.all { it.geometry==0 } -> Text("Derinlik kaydı yok. Yalnızca görüntü işlendi.",color=colors.tertiary)
            ui.replay && ui.results.any { it.matched==0 } -> Text("En az bir model derinlikle eşleşmedi.",color=colors.tertiary)
            ui.benchmark -> if(ui.review==null) Text("Hız testi tamamlanmadı.") else Unit
            ui.rgbOnly && !ui.capture && !ui.replay -> Text("Kamera testi · ${ui.frames} kare işlendi. Derinlik ölçülmedi.")
            ui.capture -> Text("Otomatik karşılaştırma başlamadı. Kayıt varsa geçmişten seçin.")
            (ui.accessible || ui.guiding) && !ui.hasDepth -> Text("Derinlik alınamadı. Engel testi doğrulanamadı.",color=colors.tertiary)
            ui.monoStatus!=null -> Text("${ui.elapsed} sn · Tek kamera ölçümü kaydedildi. Yön önerisi kapalıydı.")
            ui.guiding && ui.frames==0 -> Text("Yüzey modeli sonuç üretmedi. Yön başarımı değerlendirilemez.",color=colors.tertiary)
            ui.guiding && ui.nearTest -> Text("${ui.elapsed} sn · ${ui.frames} kare işlendi. Bip ve \"Dur\" uyarıları rapora eklendi.")
            ui.guiding -> Text("${ui.elapsed} sn · ${ui.frames} kare işlendi. Yön kararları ve duraklamalar rapora eklendi.")
            ui.accessible && ui.frames==0 -> Text("Model sonucu yok. Testi tekrarlayın.",color=colors.tertiary)
            ui.accessible -> Text("${ui.elapsed} sn · ${ui.frames} kare işlendi.")
        }
        ui.review?.let { Text(it) }
        Times(ui)
        Text("Ölçümler telefonda. ZIP raporunda görüntü bulunmaz.",
            fontSize=14.sp,lineHeight=20.sp,color=colors.onSurfaceVariant)
        OutlinedButton(onClick=export,modifier=Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Download,null,Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Son raporu ZIP olarak kaydet")
        }
    }
}

@Composable private fun Times(ui:Ui) {
    if (ui.results.isEmpty()) return
    Text("Kare başına işlem süresi",fontWeight=Bold)
    for (row in ui.results) Text("${row.model.title} · ${row.model.trained} · ${row.frames} kare\nOrtanca %.1f ms   ·   P95 %.1f ms".format(row.p50,row.p95))
    Text("Süreler modelin doğruluğunu göstermez.",fontSize=14.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable private fun HistoryRow(run:SavedRun,replay:()->Unit,export:()->Unit) {
    val date=remember(run.id) {
        SimpleDateFormat("dd MMM HH:mm:ss",Locale.forLanguageTag("tr")).format(Date(run.id.substringBefore('-').toLong()))
    }
    Block {
        Text(run.title,fontWeight=Bold)
        run.summary?.let { summary ->
            var expanded by remember(run.id) { mutableStateOf(false) }
            Text(if(expanded) summary else summary.lineSequence().take(2).joinToString("\n"),fontSize=14.sp)
            if(summary.lines().size>2) TextButton(onClick={expanded=!expanded}) {
                Text(if(expanded) "Özeti daralt" else "Analizi göster")
            }
        }
        run.outcome?.hint?.let { Text(it,color=MaterialTheme.colorScheme.tertiary) }
        Text("$date · ${run.id.takeLast(6)}",color=MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment=Alignment.CenterVertically) {
            TextButton(onClick=export) {
                Icon(Icons.Rounded.Download,null,Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("ZIP kaydet")
            }
            run.clip?.let { TextButton(onClick=replay) { Text("Karşılaştır (${it.frames.size} kare)") } }
        }
    }
}
