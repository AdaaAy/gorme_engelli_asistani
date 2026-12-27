package dev.adim.lab

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import dev.adim.core.*
import dev.adim.lab.capture.*
import dev.adim.lab.data.*
import dev.adim.lab.model.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.Closeable
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class Result(val model: Model, val p50: Double, val p95: Double, val frames: Int, val backend: String,
                  val matched:Int=0,val geometry:Int=0)
data class Ui(
    val running: Boolean = false, val replay: Boolean = false, val title: String = "Oturum hazır",
    val status: String = "Telefonu dik tutun", val error: String? = null,
    val image: Bitmap? = null, val overlay: Bitmap? = null,
    val engine: String = "", val frames: Int = 0, val saved: Int = 0,
    val step: Int = 0, val steps: Int = 0, val infer: Double? = null, val total: Double? = null,
    val age: Double? = null, val p95: Double? = null, val fps: Double? = null,
    val preview:androidx.camera.core.Preview?=null,val liveFrame:Bitmap?=null,
    val diagnostics:DepthSnapshot?=null,val review:String?=null,
    val cameraHz: Double? = null, val depthHz: Double? = null, val dropped: Int = 0,
    val health: Health? = null, val depth: DepthEvidence? = null, val depthAt: Long = 0,
    val measuredAt: Long = 0, val results: List<Result> = emptyList(),
    val scene:Scene?=null,val feedback:String?=null,val quality:Quality?=null,
    val accessible:Boolean=false,val interval:Long=80,val width:Float=.84f,
    val marker:String?=null,val saving:Boolean=false,val written:String?=null,
    val incidents:List<String> = emptyList(),
    val benchmark:Boolean=false,val checkDepth:Boolean=false,val capture:Boolean=false,val rgbOnly:Boolean=false,val elapsed:Int=0,val hasDepth:Boolean=false,
    val guiding:Boolean=false,val routed:Boolean=false,val calibrated:Boolean=false,val monoStatus:String?=null,
    val nearTest:Boolean=false,val near:NearState?=null,val nearStop:Boolean=false,val tooLow:Boolean=false,val quiet:Boolean=false,val nearPace:Long?=null,val loss:Loss?=null,val cut:Boolean=false,val nearReady:Boolean=false,val ground:Risk?=null,val pairDepth:Boolean=false,val pairStatus:String?=null,
    val scanTest:Boolean=false,val scan:ScanResult?=null,val route:RouteHint=RouteHint(),
    /** Objects are named in this session, and the sentence said last. */
    val names:Boolean=false,val named:String?=null,
    /** The camera view of the walk, with the objects that are also named. */
    val stage:Boolean=false,val spots:List<Spot> = emptyList(),
    /** Where the camera was for the boxes and for the picture shown now. */
    val spotsLens:Lens?=null,val liveLens:Lens?=null
)

private fun Mask.overlay(): Bitmap {
    val colors = intArrayOf(0,0x9fff635d.toInt(),0x950ce1af.toInt(),0xa0ffb445.toInt(),0xa0ffcc77.toInt(),
        0xa0ec5df2.toInt(),0xa06176f7.toInt(),0x909cb44c.toInt(),0x90b7b7bc.toInt(),
        0xb0f2462d.toInt(),0x9041a0ff.toInt(),0xa0ffb445.toInt())
    return Bitmap.createBitmap(IntArray(data.size) { colors[data[it].toInt()] },width,height,Bitmap.Config.ARGB_8888)
}

internal val measurePlaces=listOf("TABLE","WALL").flatMap { o -> listOf(200,150,100).map { "${o}_$it" } }
private val openSides=listOf("NONE","LEFT","CENTRE","RIGHT","LEFT+CENTRE","LEFT+RIGHT","CENTRE+RIGHT","LEFT+CENTRE+RIGHT")

class Lab(private val activity: ComponentActivity,
          private val rgbSource:(Sink)->Closeable={ RgbSource(activity,activity,it) },
          private val depthSource:(Sink)->Closeable={ DepthSource(activity,it) },
          private val predictor:(Model,RuntimeMode)->Predictor={ model,mode -> Engine(activity,model,false,mode) },
          private val modelAsset:(String)->InputStream={ activity.assets.open("models/$it") },
          private val finder:(()->Finder)?=if(activity.hasObjectModel()) ({ ObjectFinder(activity,2) }) else null) {
    private val main = Handler(Looper.getMainLooper())
    val ui = MutableStateFlow(Ui())
    private var active: Run? = null
    private var foreground=true
    fun resume() { foreground=true }
    private val inference = Executors.newSingleThreadExecutor()
    fun clearMessage() { ui.update { it.copy(error=null) } }
    fun message(text: String) { ui.update { it.copy(error=text) } }
    /** "Çevremi anlat". */
    fun describe() { active?.describe() }
    fun mark(value:String?) {
        val run=active ?: return
        if(value!=null && value.startsWith("truth:")) {
            val open=value.removePrefix("truth:")
            if(run.options.scanTest && open in openSides) run.truth(open)
            return
        }
        if(run.options.guiding && value!=null && value in incidentLabels.keys+"undo") {
            val stack=ui.value.incidents
            if(value=="undo" && stack.isEmpty()) return
            run.log.row("events","${now()},observer_$value")
            ui.update { it.copy(incidents=if(value=="undo") stack.dropLast(1) else stack+value) }
            return
        }
        if(value!=null && value.startsWith("at:")) {
            val place=value.removePrefix("at:")
            if(run.options.pairDepth && place in measurePlaces) {
                run.log.row("events","${now()},at_$place")
                ui.update { it.copy(marker=null,feedback="İşaretlendi. 5 saniye bekle.") }
            }
            return
        }
        if (!run.ar || run.options.accessible || value !in listOf(null,"target","control","left","right","centre","blocked")) return
        run.log.row("events","${now()},mark_${value ?: "end"}")
        ui.update { it.copy(marker=value) }
    }

    fun start(model: Model?, ar: Boolean, gpu: Boolean, save: Boolean, clip: Clip? = null, options:FieldOptions=FieldOptions()) {
        if (active != null || ui.value.saving || !foreground) return
        require(!options.compact || (model==Model.SWIFT && clip==null))
        require(!options.compareDepth || (ar && !options.monocular && (!options.guiding || options.nearTest) && !options.accessible))
        require(!options.nearTest || (ar && options.compareDepth && clip==null && !save && (model==null || (options.scanTest || options.guiding) && model==Model.LIVE)))
        require(!options.scanTest || options.nearTest && !options.guiding)
        require(!options.pairDepth || options.nearTest && !options.scanTest && model==null)
        require(!options.speedTest || (model!=null && !ar && !save && clip==null && !options.guiding))
        val objects=options.guiding && options.nearTest && finder!=null
        val naming=options.names && objects
        val title = if (options.compact) "SwiftNet-R18 · 256" else if (clip != null) "Karşılaştırma" else model?.title ?: "Yalnız sensör"
        ui.value = Ui(true,clip!=null,title,"Hazırlanıyor…", steps = (clip?.frames?.size ?: 0)*Model.entries.size,
            accessible=options.accessible,width=options.settings.radius*2,capture=options.quickCapture,benchmark=options.speedTest,checkDepth=model==null && options.compareDepth,stage=options.guiding && options.previewAR,nearTest=options.nearTest,names=naming,scanTest=options.scanTest,pairDepth=options.pairDepth,rgbOnly=clip?.rgbOnly ?: !ar,
            guiding=options.guiding,routed=options.route!=null,calibrated=options.profile.calibrated && !options.monocular,
            monoStatus=if(options.monocular) "AR noktaları bekleniyor" else null)
        try {
            val run = Run(model,ar,gpu,save,clip,options.copy(names=naming,objects=objects))
            active = run
            activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            run.begin()
        } catch (e: Exception) { stop("Başlatılamadı",e.message ?: "Oturum hatası") }
    }

    fun stop(label: String = "Oturum bitti", error: String? = null, autoReplay:Boolean=false, interrupted:Boolean=false) {
        val run = active
        if(run==null && ui.value.saving) return
        if (ui.value.marker!=null) mark(null)
        active = null
        val summary=run?.review()
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ui.update { it.copy(running=false,cut=error!=null || interrupted,saving=run!=null,title=label, status="Görüntü donduruldu", error=error ?: it.error,
            depth=null,scene=null,feedback=null,quality=null,preview=null,liveFrame=null,spots=emptyList(),review=summary) }
        val snapshot=ui.value
        val outcome=when {
            error!=null || snapshot.error!=null -> Outcome.FAILED
            interrupted || snapshot.capture && !autoReplay -> Outcome.INCOMPLETE
            snapshot.replay && snapshot.results.size<Model.entries.size -> Outcome.INCOMPLETE
            snapshot.replay && snapshot.rgbOnly -> Outcome.SAVED
            snapshot.replay && snapshot.results.all { it.geometry==0 } -> Outcome.NO_DEPTH
            snapshot.replay && snapshot.results.any { it.matched==0 } -> Outcome.NO_MATCH
            run?.save==true && snapshot.image==null -> Outcome.NO_FRAMES
            run?.ar==true && !snapshot.hasDepth -> Outcome.NO_DEPTH
            snapshot.benchmark -> if(summary==null) Outcome.INCOMPLETE else Outcome.SAVED
            run?.model!=null && snapshot.frames==0 -> Outcome.NO_MODEL
            else -> Outcome.SAVED
        }
        if(summary!=null) run.log.summary(summary)
        // Only the stop button ends a session on purpose. Anything else must be heard.
        run?.shutdown(outcome,error!=null || interrupted) { ok ->
            val dir=run.log.dir
            val files=if(ok && autoReplay) File(dir,"rgb").listFiles()?.filter { it.extension=="jpg" }?.sortedBy { it.name } else null
            main.post {
                ui.update { it.copy(saving=false,written=if(ok) dir.name else null,
                    error=if (ok) it.error else "Oturum kaydedilemedi. Telefonda boş alanı kontrol edin.") }
                if (ok && autoReplay && foreground && activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                    if (!files.isNullOrEmpty()) start(null,false,false,false,Clip(dir,files,rgbOnly=!run.ar))
                    else message("Kamera görüntüsü alınamadı. Testi yeniden başlatın.")
                }
            }
        }
    }

    fun pause() {
        foreground=false
        if (active != null) stop("Oturum durduruldu",interrupted=true)
        ui.update { it.copy(image=null,overlay=null) }
    }
    fun destroy() { pause(); inference.shutdown() }

    private inner class Run(
        val model: Model?, val ar: Boolean, val gpu: Boolean, val save: Boolean, val clip: Clip?, val options:FieldOptions
    ) : Sink {
        val alive = AtomicBoolean(true)
        val camera = AtomicInteger()
        val delivered = AtomicInteger()
        val dropped = AtomicInteger()
        val raw = AtomicInteger()
        val busy = AtomicBoolean(true)
        val startedAt=now()
        val speed=SessionMeter()
        @Volatile var benchResult:String?=null
        val fused=AtomicInteger()
        val measured=AtomicInteger()
        override val compareDepth=options.compareDepth
        override val depthTest=ar && options.compareDepth && (model==null || options.nearTest) && !options.monocular
        override fun rejected(frame:RejectedDepth) { log.row("rejected",frame.csv(now())) }
        override fun centre(row:String) { log.row("distance",row) }
        override fun testCloud(data:Cloud) {
            raw.incrementAndGet()
            if(data.points.isNotEmpty() && !ui.value.hasDepth) show { it.copy(hasDepth=true) }
        }
        override val meter=if(ar && !options.monocular) DepthMeter(compareDepth) else null
        private val mode=if(gpu) RuntimeMode.NN else options.runtime
        override fun preview(stream:androidx.camera.core.Preview?)=show { it.copy(preview=stream) }

        fun review():String? {
            if(options.speedTest) return benchResult
            if(clip!=null) return null
            val messages=mutableListOf<String>()
            val score=speed.score()
            if(model!=null) {
                messages+=ui.value.title+" · "+ui.value.engine
                messages+=listOfNotNull(score.hz?.let { "%.1f tahmin/sn".format(it) },
                    score.p95?.let { "P95 $it ms" }, "Isınma sonrası ${score.samples} kare").joinToString(" · ")
                messages+=score.summary
            }
            monitor?.let { messages+="Engel ${it.warnings} kez görüldü, ${it.stops} kez \"Dur\" dendi. Kaçırılan engel sayılmadı." }
            meter?.snapshot(now())?.let { d ->
                val total=d.count(DepthEvent.RAW)
                messages+="Ham derinlik $total kare · Nokta içeren ${d.usableFrames} kare"
                if(d.compared) messages+="İşlenmiş derinlik ${d.count(DepthEvent.FULL)} kare · Yalnız ölçüm"
                if(d.compared) messages+=if(d.pairs>0)
                    "Aynı anda ${d.pairs} çift · Ham ${coverageText(d.pairedRaw!!.toFloat())} · İşlenmiş ${coverageText(d.pairedFull!!.toFloat())} kapsama"
                    else "Eşzamanlı derinlik çifti alınamadı."
                messages+=when {
                    total==0 -> d.message
                    d.usableFrames==0 -> "Hiçbir nokta filtrelerden geçmedi."
                    depthTest -> "Derinlik ölçüldü. Mesafe doğruluğu henüz denetlenmedi."
                    measured.get()==0 -> "Güncel derinlik kararı üretilemedi."
                    model==null -> "Sensör kaydı. Model eşleşmesi aranmadı."
                    fused.get()==0 -> "Yüzey ve derinlik eşleşmedi. Gecikme ve takibi kontrol et."
                    else -> "3B eşleşme ${fused.get()}/${measured.get()} · Engel doğruluğu ölçülmedi."
                }
            }
            return messages.joinToString("\n").takeIf { it.isNotEmpty() }
        }
        @Volatile var firstFrame=0L
        @Volatile var disabled=false
        override val monocular=options.monocular
        val log = SessionLog(activity, when { options.speedTest -> "BENCH"; clip!=null -> "REPLAY"; monocular -> "AR_DAV2"; ar -> "ARCORE"; else -> "RGB" },clip,save,::fail,options.guiding,depthTest,options.nearTest,options.scanTest,options.pairDepth)
        override val pairDepth=options.pairDepth
        private val trial=if(options.pairDepth) DepthTrial(activity,{ log.row("pair",it) },{ log.row("events","${now()},$it") },
            log::recordScan) { text -> show { it.copy(pairStatus=text) } } else null
        override val nearTest=options.nearTest
        override val nearRadius=options.settings.radius
        override val scanTest=options.scanTest
        @Volatile private var monitor:NearMonitor?=null
        fun truth(open:String) { monitor?.truth(open) }
        fun describe() { monitor?.describe() }
        private val namer=if(options.objects) Namer(requireNotNull(finder),{ found,lens,frame,took -> monitor?.objects(found,lens,frame,took) ?: false }) { e ->
            Log.e("AdimLab","Objects disabled",e)
            log.row("events","${now()},error_objects_${e.javaClass.simpleName}")
            monitor?.namesFailed=true
            show { it.copy(spots=emptyList()) }
        } else null
        override fun scan(cloud:Cloud,processed:Boolean) { monitor?.scan(cloud,processed) }
        override fun near(processed:Boolean,frame:Long,stamp:Long,view:NearView) { monitor?.sample(processed,frame,stamp,view) }
        private val depthWorker=if(monocular) Executors.newSingleThreadExecutor() else null
        private val monoBusy=AtomicBoolean()
        @Volatile private var monoLast=0L
        @Volatile private var epoch=0
        private var depthEngine:MonoDepth?=null
        val sampler = Executors.newSingleThreadScheduledExecutor()
        var source: Closeable? = null
        var engine: Predictor? = null
        var previous: Mask? = null
        val ages = ArrayDeque<Double>()
        var lastTime = now()
        var lastCam = 0
        var lastDepth = 0
        var lastCount = 0
        @Volatile var lastSubmitted=0L
        @Volatile var period=intervalNs(0,0.0)
        @Volatile var thermal=0
        @Volatile var average=0.0
        var lastQuality=0L
        var observer:Observation?=null

        inline fun show(transform: (Ui)->Ui) = ui.update { if (alive.get()) transform(it) else it }
        override fun depthDiagnostic(value:DepthDiagnostic) {
            val c=value.counts
            log.row("depth_diagnostics",listOf(value.time,value.frame,value.depth,value.status,value.tracking,
                value.rawSupported,value.automaticSupported,c?.sampled,c?.nonzero,c?.inRange,c?.confident,c?.retained)
                .joinToString(","){it?.toString() ?: ""})
        }
        override fun status(text: String) {
            log.row("events","${now()},$text")
            show { it.copy(status=text, depth=null) }
        }
        override fun cameraTick() { camera.incrementAndGet() }
        override fun odometry(pose:Odom) { observer?.odometry(pose); monitor?.pose(pose) }
        override fun odometryLost() { observer?.odometryLost(); monitor?.poseLost() }
        override fun anchorChanged(session:Int) { epoch=session }
        override fun tracking(ok:Boolean, reason:String) {
            if(!ok) epoch=0
            status(reason)
            observer?.tracking(ok)
            monitor?.tracking(ok)
        }
        override fun wantRgb(start:Long):Boolean {
            if (!alive.get()) return false
            if(monocular && !monoBusy.get() && start-monoLast>=250_000_000L) return true
            if (save || model==null || disabled || options.previewAR) return true
            if (start-lastSubmitted<period) return false
            if (!busy.get()) return true
            dropped.incrementAndGet()
            return false
        }

        override fun cloud(data: Cloud,arrival:Long,captured:Long?) {
            raw.incrementAndGet()
            observer?.evaluate(data,arrival,captured)
            if (!options.quickCapture || firstFrame!=0L) log.recordCloud(data)
        }

        override fun fail(e: Throwable) {
            if (!alive.get()) return
            Log.e("AdimLab","Session",e)
            log.row("events","${now()},error_${e.javaClass.simpleName}")
            main.post {
                if (active === this) stop("Test kesildi",
                    e.javaClass.simpleName+" · "+(e.message?.take(190) ?: "RGB ve CPU ile tekrar deneyin."))
            }
        }

        private fun inferenceError(e:Throwable) {
            if (!ar || clip!=null) { fail(e); return }
            disabled=true
            observer?.semantic=null
            monitor?.run { semantic=null; modelFailed=true }
            Log.e("AdimLab","Model disabled",e)
            log.row("events","${now()},error_semantic_${e.javaClass.simpleName}")
            show { it.copy(engine="Yalnız derinlik",overlay=null,
                error="Yüzey modeli durdu · ${e.javaClass.simpleName}. Derinlik analizi sürüyor.") }
        }

        fun begin() {
            val models = if (clip == null) listOfNotNull(model) else Model.entries.toList()
            if(options.speedTest) {
                val tested=requireNotNull(model)
                val extras=buildMap {
                    if(tested.split) for(i in 1..2) put("${tested.name}-$i","${tested.name}-$i.onnx")
                    if(tested==Model.SWIFT) put("SWIFT256",SMALL_SWIFT)
                }
                log.fingerprint(models,extras,openModel=modelAsset)
                log.row("bench","model,width,requested,engine,n,p50_ms,p95_ms,agreement,thermal,state")
                inference.execute {
                    try {
                        benchResult=Benchmark.run(activity,tested,{alive.get()},
                            { text -> show { it.copy(status=text) } },{ log.row("bench",it) })
                        main.post { if(active===this) stop("Hız testi bitti") }
                    } catch(e:Exception) { fail(e) }
                    catch(e:LinkageError) { fail(e) }
                }
                return
            }
            val extras=buildMap {
                if(monocular) put("DAV2",if(options.outdoor) "outdoor-238.onnx" else "dav2-q8.onnx")
                if(options.pairDepth) { put("RELATIVE","dav2-q8.onnx"); put("OUTDOOR","outdoor-238.onnx") }
                if(options.objects && activity.hasObjectModel()) put("OBJECTS",OBJECT_MODEL)
                if(mode.nn && model?.split==true) for(i in 1..2)
                    put("${model.name}-$i","${model.name}-$i.onnx")
            }
            log.fingerprint(models,extras,options.compact,modelAsset)
            if(meter!=null) log.row("diagnostics",DepthMeter.header)
            if(depthTest) {
                log.row("rejected",RejectedDepth.HEADER)
                log.row("distance",CentreDepth.HEADER)
            }
            if(nearTest) {
                log.row("near",NearGuard.HEADER)
                if(pairDepth) log.row("pair",DepthTrial.HEADER)
                val m=NearMonitor(activity,log,options,{ text -> show { it.copy(feedback=text) } },
                    { hint -> show { it.copy(route=hint ?: RouteHint()) } },{ r -> show { it.copy(scan=r) } },
                    { show { it.copy(nearReady=true) } },{ low -> show { it.copy(tooLow=low) } },{ risk -> show { it.copy(ground=risk) } },
                    { q -> show { it.copy(quiet=q) } },{ pace -> show { it.copy(nearPace=pace) } },{ loss -> show { it.copy(loss=loss) } },{ text -> show { it.copy(named=text) } },{ s,l -> show { it.copy(spots=s,spotsLens=l) } }) { state,stop -> show { it.copy(near=state,nearStop=stop) } }
                monitor=m
                // A silent warning loop would look like a clear path, so any error ends the test visibly.
                sampler.scheduleWithFixedDelay({
                    try { if(alive.get()) m.tick() } catch(e:Exception) { fail(e) }
                },0,50,TimeUnit.MILLISECONDS)
                if(options.route!=null) sampler.scheduleWithFixedDelay({ if(alive.get()) m.route() },500,250,TimeUnit.MILLISECONDS)
            }
            log.row("events","${now()},runtime_${mode.name}_swift256_${options.compact}_compare_${options.compareDepth}")
            if(options.guiding) log.row("events","${now()},stage_${options.previewAR}")
            log.row("events","${now()},models_"+models.joinToString("_") { it.name })
            if(monocular) log.row("mono","time_ns,features,matches,inliers,compute_ms,age_ms,state,model,fit_residual,near_m,far_m")
            if(models.isNotEmpty())
                log.row("surfaces","time_ns,index,other,road,sidewalk,plain,striped,curb,cut,terrain,cover,stairs,paved_path,crossing,model")
            if (ar) {
                observer=Observation(activity,if(nearTest) options.copy(route=null,feedback=dev.adim.lab.feedback.Feedback()) else options,log,{ scene,t ->
                    val a=scene.alert
                    if(scene.stamp>0 && scene.alert.risk!=Risk.STALE) {
                        measured.incrementAndGet()
                        if(scene.fused) fused.incrementAndGet()
                    }
                    val d=DepthEvidence(scene.stamp,scene.coverage.toDouble(),a.distance,scene.points,a.message)
                    show { it.copy(depth=d,depthAt=t,scene=scene,hasDepth=it.hasDepth || (scene.points>0 && scene.alert.risk!=Risk.STALE)) }
                },{ text -> show { it.copy(feedback=text) } },meter,{ show { it.copy(calibrated=false) } },
                    routeRender={ route -> show { it.copy(route=route) } })
            }
            sampler.scheduleWithFixedDelay({ if (alive.get()) sampleHealth() },1,1,TimeUnit.SECONDS)
            if (options.quickCapture) {
                sampler.scheduleWithFixedDelay({
                    val first=firstFrame
                    if (first!=0L && now()-first>=30_000_000_000L) {
                        main.post { if(active===this) stop("Kayıt bitti",autoReplay=true) }
                    } else if(first==0L && now()-startedAt>20_000_000_000L) {
                        main.post { if(active===this) stop("Kayıt yok","Kamera görüntüsü alınamadı.") }
                    }
                },200,200,TimeUnit.MILLISECONDS)
            }
            if (ar) {
                source=depthSource(this)
                sampler.scheduleWithFixedDelay({ observer?.watchdog() },500,125,TimeUnit.MILLISECONDS)
            }
            if(options.route!=null) sampler.scheduleWithFixedDelay({ observer?.routeTick() },500,500,TimeUnit.MILLISECONDS)
            inference.execute {
                try {
                    if (!alive.get()) return@execute
                    if (clip != null) { replay(clip); return@execute }
                    engine = model?.let {
                        if(options.compact) Engine(activity,it,false,mode,true)
                        else predictor(it,mode)
                    }
                    show { it.copy(engine=engine?.backend ?: "Referans") }
                    busy.set(false)
                    if (!ar) main.post {
                        if (active === this) try {
                            source = rgbSource(this)
                        } catch (e: Exception) { fail(e) }
                    }
                } catch (e: Exception) { inferenceError(e) }
                catch (e: LinkageError) { inferenceError(e) }
            }
        }

        private fun reconstruct(f:Sample) {
            val worker=depthWorker ?: return
            val lens=f.lens ?: return
            if(f.arrival-monoLast<250_000_000L || !monoBusy.compareAndSet(false,true)) return
            monoLast=f.arrival
            try {
                worker.execute {
                    try {
                        if(!alive.get()) return@execute
                        val start=now()
                        var reason=when {
                            thermal>=3 -> "THERMAL"
                            ui.value.quality?.issue!=null -> "IMAGE"
                            f.features.size<40 -> "SPARSE"
                            else -> "OK"
                        }
                        val result=if(reason=="OK") {
                            val runtime=depthEngine ?: MonoDepth(activity,options.outdoor).also { depthEngine=it }
                            runtime.run(f)
                        } else null
                        if(!alive.get()) return@execute
                        val t=now()
                        val age=ms(t-(f.captured ?: f.arrival))
                        val data=result?.cloud
                        if(reason=="OK") reason=when {
                            epoch!=lens.view.session -> "TRACKING"
                            age !in 0.0..350.0 -> "STALE"
                            data==null -> "FIT"
                            else -> "OK"
                        }
                        val n=result?.scale?.count ?: 0
                        val pairs=result?.matches ?: 0
                        val mode=if(options.outdoor) "OUTDOOR" else "RELATIVE"
                        val scale=result?.scale
                        log.row("mono",listOf(t,f.features.size,pairs,n,ms(t-start),age,reason,mode,
                            scale?.fitError,scale?.near,scale?.far).joinToString(","){ it?.toString() ?: "" })
                        val detail=when(reason) {
                            "OK" -> "Ölçek uyumu $n/$pairs · ${age.toInt()} ms"
                            "STALE" -> "Geç sonuç · ${age.toInt()} ms"
                            "THERMAL" -> "Sıcaklık yüksek · Duraklatıldı"
                            "IMAGE" -> "Görüntü yetersiz"
                            "TRACKING" -> "Takip yenilendi"
                            "SPARSE" -> "AR noktası ${f.features.size} / 40"
                            else -> "Ölçek doğrulanamadı · $pairs eşleşme"
                        }
                        show { it.copy(monoStatus=detail) }
                        if(reason=="OK" && data!=null) cloud(data,f.arrival,f.captured)
                    } catch(e:Exception) { fail(e) }
                    catch(e:LinkageError) { fail(e) }
                    finally { monoBusy.set(false) }
                }
            } catch(_:java.util.concurrent.RejectedExecutionException) { monoBusy.set(false) }
        }

        override fun frame(f: Sample) {
            if (!alive.get()) return
            if (firstFrame==0L) firstFrame=now()
            if (f.arrival-lastQuality>350_000_000L) {
                val q=f.rgb.quality()
                lastQuality=f.arrival
                show { it.copy(quality=q,interval=period/1_000_000) }
                log.row("quality","${f.arrival},${q.mean},${q.contrast},${q.detail},${period/1_000_000}")
                monitor?.dark=q.dark
                if(q.issue!=null) { observer?.semantic=null; monitor?.semantic=null }
            }
            log.record(f) { value -> show { it.copy(saved=value) } }
            if(monocular) reconstruct(f)
            trial?.offer(f,thermal)
            if(ui.value.quality?.issue==null) namer?.offer(f,thermal)
            if (model == null || disabled) {
                show { it.copy(image=f.rgb, liveFrame=null, measuredAt=f.captured ?: f.arrival) }
                return
            }
            if(options.previewAR) show { it.copy(liveFrame=f.rgb,liveLens=f.lens) }
            if (f.arrival-lastSubmitted<period) return
            if (!busy.compareAndSet(false,true)) { dropped.incrementAndGet(); return }
            lastSubmitted=f.arrival
            try {
                inference.execute {
                    try {
                        if (!alive.get()) return@execute
                        val runner = checkNotNull(engine)
                        val start = now()
                        val p = runner.run(f.rgb)
                        val done = now()
                        monitor?.modelAt=done
                        val delivery = ms(done-f.arrival)
                        val age = f.captured?.let { ms(done-it) }
                        average=if (average==0.0) p.total else average*.8+p.total*.2
                        period=intervalNs(thermal,average)
                        if(f.lens!=null && ui.value.quality?.issue==null && (age ?: delivery) in 0.0..300.0) {
                            observer?.semantic=Semantics(f.lens,p.mask,f.frameTime,f.captured ?: f.arrival)
                        } else observer?.semantic=null
                        if(f.lens!=null && ui.value.quality?.issue==null)
                            monitor?.semantic=Semantics(f.lens,p.mask,f.frameTime,f.captured ?: f.arrival)
                        val i = delivered.incrementAndGet()
                        if(i>3) speed.add(done,age)
                        logFrame(runner,p,i,start,f.sensorTime,delivery,age,i<=3)
                        if (i>3 && age!=null) {
                            ages.addLast(age)
                            if (ages.size>120) ages.removeFirst()
                        }
                        val overlay = p.mask.overlay()
                        val p95 = percentile(ages,.95)
                        show { it.copy(image=f.rgb,overlay=overlay,frames=i,infer=p.infer,total=p.total,engine=runner.backend,
                            age=age,p95=p95,measuredAt=f.captured ?: f.arrival) }
                    } catch (e: Exception) { inferenceError(e) }
                    catch (e: LinkageError) { inferenceError(e) }
                    finally { busy.set(false) }
                }
            } catch (_: java.util.concurrent.RejectedExecutionException) { busy.set(false) }
        }

        private fun logFrame(r: Predictor,p: Prediction,i: Int,time: Long,sensor: Long?,
                             delivery: Double?,age: Double?,warmup: Boolean) {
            val change = p.mask.change(previous)
            if(!warmup) {
                val counts=IntArray(Surface.COUNT)
                for(id in p.mask.data) counts[id.toInt()]++
                val source=r.model.name
                log.row("surfaces","$time,$i,"+counts.joinToString(",")+",$source")
            }
            previous = p.mask
            log.row("frames",listOf(r.model.name,r.backend,i,time,sensor,p.pre,p.infer,p.post,p.total,
                delivery,age,change,if(warmup) 1 else 0).joinToString(",") { it?.toString() ?: "" })
        }

        private fun replay(c: Clip) {
            val frames = c.frames
            val folder=File(c.dir,"geometry")
            val spatial=folder.listFiles().orEmpty().filter { it.extension=="cloud" }.sortedBy { it.nameWithoutExtension.toLong() }
            val width=File(c.dir,"events.csv").takeIf { it.exists() }?.readLines()
                ?.firstOrNull { it.contains(",width_") }?.substringAfter(",width_")?.substringBefore("_margin_")?.toFloatOrNull()
            val replaySettings=Settings(bodyWidth=width ?: .56f)
            var step = 0
            val order = Model.entries.toMutableList()
            java.util.Collections.rotate(order, (System.currentTimeMillis()%order.size).toInt())
            log.row("events","${now()},order_"+order.joinToString("_"))
            val failures = mutableListOf<String>()
            for (m in order) {
                if (!alive.get()) return
                previous = null
                show { it.copy(title=m.title,status="Model ısınıyor…",engine="") }
                try {
                    predictor(m,RuntimeMode.CPU).use { r ->
                        val first = requireNotNull(BitmapFactory.decodeFile(frames.first().path))
                        repeat(3) {
                            if (!alive.get()) return
                            val start = now()
                            logFrame(r,r.run(first),-it,start,null,null,null,true)
                        }
                        previous = null
                        val times = mutableListOf<Double>()
                        val timeline = mutableListOf<TimedMask>()
                        var freeAt=0L
                        for ((i,file) in frames.withIndex()) {
                            if (!alive.get()) return
                            val bmp = requireNotNull(BitmapFactory.decodeFile(file.path))
                            val start = now()
                            val p = r.run(bmp)
                            logFrame(r,p,i+1,start,null,null,null,false)
                            log.mask(m,file,p.mask)
                            val lensFile=File(folder,file.nameWithoutExtension+".lens")
                            if (lensFile.isFile && bmp.quality().issue==null) {
                                val (lens,t)=DataInputStream(lensFile.inputStream().buffered()).use(Recording::readLens)
                                if (t>=freeAt) {
                                    freeAt=t+(p.total*1e6).toLong()
                                    timeline.add(TimedMask(Semantics(lens,p.mask,t,t),freeAt))
                                }
                            }
                            times += p.total
                            val mask = p.mask.overlay()
                            step++
                            val n = delivered.incrementAndGet()
                            show { it.copy(engine=r.backend,status="Aynı kayıt  •  ${i+1} / ${frames.size}",
                                image=bmp,overlay=mask,frames=n,infer=p.infer,total=p.total,step=step) }
                        }
                        var matched=0
                        val sim=Replay(timeline,replaySettings)
                        if (spatial.isNotEmpty()) show { it.copy(status="3B kayıt işleniyor") }
                        for (file in spatial) {
                            if(!alive.get()) return
                            val cloud=DataInputStream(file.inputStream().buffered()).use(Recording::readFrame)
                            val s=sim.next(cloud) ?: continue
                            if(s.fused) matched++
                            val a=s.alert
                            log.row("replayed",listOf(m.name,s.stamp,a.risk,a.band,a.side,a.distance,a.ttc,s.fused,
                                s.roadShare,s.sidewalkShare,s.passage?.angle,s.conflict).joinToString(",") { it?.toString() ?: "" })
                        }
                        val row = Result(m,percentile(times,.5)!!,percentile(times,.95)!!,times.size,r.backend,matched,spatial.size)
                        show { it.copy(results=it.results+row) }
                    }
                } catch (e: Exception) {
                    failures += m.title + " · " + (e.message?.take(100) ?: e.javaClass.simpleName)
                    log.row("events","${now()},error_${m.name}_${e.javaClass.simpleName}")
                }
            }
            main.post {
                if (active === this) stop(if (failures.isEmpty()) "Karşılaştırma bitti" else "Eksik karşılaştırma",
                    failures.takeIf { it.isNotEmpty() }?.joinToString("\n"))
            }
        }

        private fun sampleHealth() {
            val h = health(activity)
            thermal=h.thermal
            period=intervalNs(thermal,average)
            val t = now()
            val diag=meter?.snapshot(t)
            if(diag!=null) log.row("diagnostics",diag.csv(t))
            val count = delivered.get()
            val cam = camera.get()
            val d = raw.get()
            val delta = (t-lastTime)/1e9
            log.row("health","$t,$cam,$count,${dropped.get()},$d,${h.battery},${h.thermal},${h.pss}")
            val snap=ui.value
            Log.i("AdimLive",listOf("id="+log.dir.name,"model="+(model?.name ?: if(clip==null) "SENSOR" else "REPLAY"),
                "camHz="+((cam-lastCam)/delta).toInt(),"maskHz="+((count-lastCount)/delta).toInt(),
                "rawHz="+((d-lastDepth)/delta).toInt(),"ageP95="+snap.p95?.toInt(),
                "risk="+snap.scene?.alert?.risk,"rangeCm="+snap.scene?.alert?.distance?.times(100)?.toInt(),
                "fused="+snap.scene?.fused,"thermal="+h.thermal,"pssMiB="+h.pss).joinToString(" "))
            val from=if(options.quickCapture) firstFrame else startedAt
            show { it.copy(health=h, elapsed=if(from==0L) 0 else ((t-from)/1_000_000_000L).toInt(),
                diagnostics=diag,fps=(count-lastCount)/delta, cameraHz=(cam-lastCam)/delta,
                dropped=dropped.get(),depthHz=if (ar) (d-lastDepth)/delta else null) }
            lastCount=count
            lastCam=cam
            lastDepth=d
            lastTime=t
        }

        fun shutdown(outcome:Outcome,unexpected:Boolean,finished:(Boolean)->Unit) {
            alive.set(false)
            source?.close()
            sampler.shutdown()
            meter?.let { val t=now(); log.row("diagnostics",it.snapshot(t).csv(t)) }
            observer?.close(unexpected)
            monitor?.close(unexpected)
            trial?.close()
            namer?.close()
            val closing=depthWorker?.submit { depthEngine?.close() }
            depthWorker?.shutdown()
            inference.execute { try { engine?.close(); closing?.get() } finally { log.finish(outcome,finished) } }
        }
    }
}
