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
    val cameraHz: Double? = null, val depthHz: Double? = null, val dropped: Int = 0,
    val health: Health? = null, val depth: DepthEvidence? = null, val depthAt: Long = 0,
    val measuredAt: Long = 0, val results: List<Result> = emptyList(),
    val scene:Scene?=null,val feedback:String?=null,val quality:Quality?=null,
    val accessible:Boolean=false,val interval:Long=80,val width:Float=.84f,
    val marker:String?=null,val saving:Boolean=false,val written:String?=null,
    val incidents:List<String> = emptyList(),
    val capture:Boolean=false,val rgbOnly:Boolean=false,val elapsed:Int=0,val hasDepth:Boolean=false,
    val guiding:Boolean=false,val routed:Boolean=false,val calibrated:Boolean=false,val monoStatus:String?=null,
    val route:RouteHint=RouteHint()
)

private fun Mask.overlay(): Bitmap {
    val colors = intArrayOf(0,0x9fff635d.toInt(),0x950ce1af.toInt(),0xa0ffb445.toInt(),0xa0ffcc77.toInt(),
        0xa0ec5df2.toInt(),0xa06176f7.toInt(),0x909cb44c.toInt(),0x90b7b7bc.toInt(),
        0xb0f2462d.toInt(),0x9041a0ff.toInt(),0xa0ffb445.toInt())
    return Bitmap.createBitmap(IntArray(data.size) { colors[data[it].toInt()] },width,height,Bitmap.Config.ARGB_8888)
}

class Lab(private val activity: ComponentActivity,
          private val rgbSource:(Sink)->Closeable={ RgbSource(activity,activity,it) },
          private val depthSource:(Sink)->Closeable={ DepthSource(activity,it) },
          private val predictor:(Model,Boolean)->Predictor={ model,gpu -> Engine(activity,model,gpu) },
          private val modelAsset:(String)->InputStream={ activity.assets.open("models/$it") }) {
    private val main = Handler(Looper.getMainLooper())
    val ui = MutableStateFlow(Ui())
    private var active: Run? = null
    private var foreground=true
    fun resume() { foreground=true }
    private val inference = Executors.newSingleThreadExecutor()
    fun message(text: String) { ui.update { it.copy(error=text) } }
    fun mark(value:String?) {
        val run=active ?: return
        if(run.options.guiding && value!=null && value in incidentLabels.keys+"undo") {
            val stack=ui.value.incidents
            if(value=="undo" && stack.isEmpty()) return
            run.log.row("events","${now()},observer_$value")
            ui.update { it.copy(incidents=if(value=="undo") stack.dropLast(1) else stack+value) }
            return
        }
        if (!run.ar || run.options.accessible || value !in listOf(null,"target","control","left","right","centre","blocked")) return
        run.log.row("events","${now()},mark_${value ?: "end"}")
        ui.update { it.copy(marker=value) }
    }

    fun start(model: Model?, ar: Boolean, gpu: Boolean, save: Boolean, clip: Clip? = null, options:FieldOptions=FieldOptions()) {
        if (active != null || ui.value.saving || !foreground) return
        val title = if (clip != null) "Karşılaştırma" else model?.title ?: "Yalnız sensör"
        ui.value = Ui(true,clip!=null,title,"Hazırlanıyor…", steps = (clip?.frames?.size ?: 0)*Model.entries.size,
            accessible=options.accessible,width=options.settings.radius*2,capture=options.quickCapture,rgbOnly=clip?.rgbOnly ?: !ar,
            guiding=options.guiding,routed=options.route!=null,calibrated=options.profile.calibrated && !options.monocular,
            monoStatus=if(options.monocular) "AR noktaları bekleniyor" else null)
        try {
            val run = Run(model,ar,gpu,save,clip,options)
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
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ui.update { it.copy(running=false,saving=run!=null,title=label, status="Görüntü donduruldu", error=error ?: it.error,
            depth=null,scene=null,feedback=null,quality=null) }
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
            run?.model!=null && snapshot.frames==0 -> Outcome.NO_MODEL
            else -> Outcome.SAVED
        }
        run?.shutdown(outcome) { ok ->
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
        @Volatile var firstFrame=0L
        @Volatile var disabled=false
        override val monocular=options.monocular
        val log = SessionLog(activity, when { clip!=null -> "REPLAY"; monocular -> "AR_DAV2"; ar -> "ARCORE"; else -> "RGB" },clip,save,::fail,options.guiding)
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
        @Volatile var period=80_000_000L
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
        override fun odometry(pose:Odom) { observer?.odometry(pose) }
        override fun odometryLost() { observer?.odometryLost() }
        override fun anchorChanged(session:Int) { epoch=session }
        override fun tracking(ok:Boolean, reason:String) {
            if(!ok) epoch=0
            status(reason)
            observer?.tracking(ok)
        }
        override fun wantRgb(start:Long):Boolean {
            if (!alive.get()) return false
            if(monocular && !monoBusy.get() && start-monoLast>=250_000_000L) return true
            if (save || model==null || disabled) return true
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
            Log.e("AdimLab","Model disabled",e)
            log.row("events","${now()},error_semantic_${e.javaClass.simpleName}")
            show { it.copy(engine="Yalnız derinlik",overlay=null,
                error="Yüzey modeli durdu · ${e.javaClass.simpleName}. Derinlik analizi sürüyor.") }
        }

        fun begin() {
            val models = if (clip == null) listOfNotNull(model) else Model.entries.toList()
            val extras=buildMap {
                if(monocular) put("DAV2",if(options.outdoor) "outdoor-238.onnx" else "dav2-q8.onnx")
                if(gpu && model?.split==true) for(i in 1..2)
                    put("${model.name}-$i","${model.name}-$i.onnx")
            }
            log.fingerprint(models,extras,modelAsset)
            log.row("events","${now()},models_"+models.joinToString("_") { it.name })
            if(monocular) log.row("mono","time_ns,features,matches,inliers,compute_ms,age_ms,state,model,fit_residual,near_m,far_m")
            if(models.isNotEmpty())
                log.row("surfaces","time_ns,index,other,road,sidewalk,plain,striped,curb,cut,terrain,cover,stairs,paved_path,crossing,model")
            if (ar) {
                observer=Observation(activity,options,log,{ scene,t ->
                    val a=scene.alert
                    val d=DepthEvidence(scene.stamp,scene.coverage.toDouble(),a.distance,scene.points,a.message)
                    show { it.copy(depth=d,depthAt=t,scene=scene,hasDepth=it.hasDepth || scene.points>0) }
                },{ text -> show { it.copy(feedback=text) } },{ show { it.copy(calibrated=false) } },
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
                    engine = model?.let { predictor(it,gpu) }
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
                if(q.issue!=null) observer?.semantic=null
            }
            log.record(f) { value -> show { it.copy(saved=value) } }
            if(monocular) reconstruct(f)
            if (model == null || disabled) {
                show { it.copy(image=f.rgb, measuredAt=f.captured ?: f.arrival) }
                return
            }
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
                        val delivery = ms(done-f.arrival)
                        val age = f.captured?.let { ms(done-it) }
                        average=if (average==0.0) p.total else average*.8+p.total*.2
                        period=intervalNs(thermal,average)
                        if(f.lens!=null && ui.value.quality?.issue==null && (age ?: delivery) in 0.0..300.0) {
                            observer?.semantic=Semantics(f.lens,p.mask,f.frameTime,f.captured ?: f.arrival)
                        } else observer?.semantic=null
                        val i = delivered.incrementAndGet()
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
                    predictor(m,false).use { r ->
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
                fps=(count-lastCount)/delta, cameraHz=(cam-lastCam)/delta,
                dropped=dropped.get(),depthHz=if (ar) (d-lastDepth)/delta else null) }
            lastCount=count
            lastCam=cam
            lastDepth=d
            lastTime=t
        }

        fun shutdown(outcome:Outcome,finished:(Boolean)->Unit) {
            alive.set(false)
            source?.close()
            sampler.shutdown()
            observer?.close()
            val closing=depthWorker?.submit { depthEngine?.close() }
            depthWorker?.shutdown()
            inference.execute { try { engine?.close(); closing?.get() } finally { log.finish(outcome,finished) } }
        }
    }
}
