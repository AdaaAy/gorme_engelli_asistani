package dev.adim.lab.data

import android.content.Context
import android.graphics.Bitmap
import android.os.BatteryManager
import android.os.Build
import android.os.Debug
import android.os.PowerManager
import dev.adim.core.Mask
import dev.adim.core.Model
import dev.adim.core.Cloud
import dev.adim.core.Recording
import dev.adim.lab.capture.Sample
import dev.adim.lab.model.now
import org.json.JSONObject
import java.io.File
import java.io.Closeable
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.io.DataOutputStream

fun root(ctx: Context) = File(ctx.filesDir,"runs")
internal val completedRuns=kotlinx.coroutines.flow.MutableStateFlow(0L)

data class Clip(val dir: File, val frames: List<File>, val rgbOnly:Boolean=false)

enum class Outcome(val hint:String?) {
    SAVED(null), INCOMPLETE("Yarım kaldı"), FAILED("Test hatası"), NO_DEPTH("Derinlik alınamadı"),
    NO_FRAMES("Kare alınamadı"), NO_MODEL("Model sonucu yok"), NO_MATCH("Derinlik eşleşmesi eksik")
}

fun erasePictures(ctx: Context, clip: Clip) {
    require(clip.dir.canonicalFile.parentFile == root(ctx).canonicalFile)
    val rgb = File(clip.dir,"rgb")
    require(rgb.canonicalFile.parentFile == clip.dir.canonicalFile)
    clip.frames.forEach {
        require(it.canonicalFile.parentFile == rgb.canonicalFile && it.name.matches(Regex("[0-9]{4}[.]jpg")))
        check(it.delete() || !it.exists())
    }
    val geometry=File(clip.dir,"geometry")
    require(geometry.canonicalFile.parentFile==clip.dir.canonicalFile)
    geometry.listFiles().orEmpty().forEach {
        require(it.canonicalFile.parentFile==geometry.canonicalFile && it.name.matches(Regex("[0-9]+[.](lens|cloud)")))
        check(it.delete() || !it.exists())
    }
}

fun clips(ctx: Context): List<Clip> = sessionHistory(ctx).mapNotNull { it.clip }

data class Health(val battery: Int, val thermal: Int, val pss: Int)

fun health(ctx: Context) = Health(
    ctx.getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY),
    if (Build.VERSION.SDK_INT >= 29) ctx.getSystemService(PowerManager::class.java).currentThermalStatus else -1,
    (Debug.getPss()/1024).toInt()
)

/** Redacted numeric telemetry by default. Photos only for an explicit clip. */
class SessionLog(ctx: Context, source: String, clip: Clip?, val save: Boolean, val error: (Exception)->Unit,
                 guiding:Boolean=false, depthCheck:Boolean=false,nearTest:Boolean=false,scanTest:Boolean=false,pairDepth:Boolean=false,liveModel:Model?=null) : Closeable {
    private val id = System.currentTimeMillis().toString()+"-"+UUID.randomUUID().toString().take(6)
    val dir = File(root(ctx),id).apply { check(mkdirs()) }
    private val worker = Executors.newSingleThreadExecutor()
    private val encoding = AtomicBoolean()
    private var closed = false
    private val failed = AtomicBoolean()
    private val table = mutableMapOf<String,java.io.BufferedWriter>()
    private var last = 0L
    @Volatile private var count = 0
    private var clouds=0
    private val pending=AtomicInteger()
    private val geometry=File(dir,"geometry")
    init {
        val meta = JSONObject().put("schema",6).put("id",id).put("device",Build.MODEL)
            .put("maker",Build.MANUFACTURER).put("api",Build.VERSION.SDK_INT)
            .put("source",source).put("clip",clip?.dir?.name).put("saveRgb",save)
            .put("startedNs",now()).put("app",dev.adim.lab.BuildConfig.VERSION_NAME).put("guiding",guiding).put("depthCheck",depthCheck).put("nearTest",nearTest).put("scanTest",scanTest).put("pairDepth",pairDepth)
            .put("perceptionPolicy","SEMANTIC_DEPTH_ONLY").put("liveModel",liveModel?.name ?: org.json.JSONObject.NULL)
            .put("depthValidated",dev.adim.core.PrototypeSafety.depthValidated)
            .put("avoidanceDirections",false)
        if (clip!=null) meta.put("rgbOnly",clip.rgbOnly)
            .put("comparisonModels",org.json.JSONArray(Model.entries.map { it.name }))
        File(dir,"meta.json").writeText(meta.toString(2))
        row("frames","model,backend,index,start_ns,sensor_ns,pre_ms,infer_ms,post_ms,total_ms,arrival_ms,age_ms,change,warmup")
        row("health","time_ns,camera_frames,delivered,dropped,depth_frames,battery_pct,thermal,pss_mib")
        row("depth","time_ns,sensor_ns,coverage,points,possible_m")
        row("depth_diagnostics","time_ns,frame_ns,depth_ns,status,tracking,raw_supported,automatic_supported,sampled,nonzero,in_range,confident,retained")
        row("clip","index,sensor_ns,arrival_ns")
        row("events","time_ns,event")
        row("scene","time_ns,sensor_ns,compute_ms,camera_ms,risk,band,side,distance_m,ttc_s,height_m,slope_deg,fit,speed_mps,clusters,moving,fused,road,sidewalk,candidate_deg,gap_m,stairs,conflict,held")
        row("signals","time_ns,event,decision_ns")
        if(guiding) row("guidance","time_ns,sensor_ns,risk,candidate_deg,guide_deg,hold,route,aim_deg,remaining_m,deviation_m,accuracy_m,anchor,local_yaw_deg,paired,alignment_rms_m,correction_m,turn_deg,turn_m,refresh,path_deg,path_m,branch_m,branch_deg,vio_advance_m")
        row("quality","time_ns,mean,contrast,detail,interval_ms")
        row("replayed","model,sensor_ns,risk,band,side,distance_m,ttc_s,fused,road,sidewalk,candidate_deg,conflict")
    }

    @Synchronized private fun enqueue(job: ()->Unit) {
        if (!closed && !failed.get()) worker.execute {
            try { job() } catch (e: Exception) {
                if (failed.compareAndSet(false,true)) error(e)
            }
        }
    }
    fun row(name: String, line: String) = enqueue {
        val writer = table.getOrPut(name) { File(dir,"$name.csv").bufferedWriter() }
        writer.appendLine(line)
        if (name == "health") table.values.forEach { it.flush() }
    }

    fun record(sample: Sample, onSaved: (Int)->Unit) {
        if (!save || count >= 90 || sample.arrival-last < 300_000_000L || !encoding.compareAndSet(false,true)) return
        last = sample.arrival
        val index = ++count
        enqueue {
            try {
                val rgb = File(dir,"rgb").apply { mkdirs() }
                File(rgb,index.toString().padStart(4,'0')+".jpg").outputStream().use {
                    check(sample.rgb.compress(Bitmap.CompressFormat.JPEG,94,it))
                }
                sample.lens?.let { lens ->
                    geometry.mkdirs()
                    DataOutputStream(File(geometry,index.toString().padStart(4,'0')+".lens").outputStream().buffered()).use {
                        Recording.writeLens(it,lens,sample.frameTime)
                    }
                }
                table.getValue("clip").appendLine("$index,${sample.sensorTime},${sample.arrival}")
                onSaved(index)
            } finally { encoding.set(false) }
        }
    }

    fun recordCloud(c:Cloud) {
        if (!save || count>=90 || clouds>=300) return
        if (pending.get()>=4) {
            row("events","${now()},geometry_busy")
            return
        }
        pending.incrementAndGet()
        clouds++
        enqueue {
            try {
                geometry.mkdirs()
                DataOutputStream(File(geometry,"${c.stamp}.cloud").outputStream().buffered()).use {
                    Recording.writeFrame(it,c)
                }
            } finally { pending.decrementAndGet() }
        }
    }

    private val scans=java.util.concurrent.ConcurrentHashMap<String,AtomicInteger>()
    private val scanLimit=if(nearTest) 1200 else 600
    /** Depth points of the scan trial for offline replay. No picture, and never part of the ZIP. */
    fun recordScan(c:Cloud,kind:String) {
        val n=scans.getOrPut(kind) { AtomicInteger() }.getAndIncrement()
        if(n>=scanLimit || kind=="full" && n%3!=0) return
        if(pending.get()>=4) return
        pending.incrementAndGet()
        enqueue {
            try {
                val folder=File(dir,"scan").apply { mkdirs() }
                DataOutputStream(File(folder,"${c.stamp}.$kind").outputStream().buffered()).use {
                    Recording.writeFrame(it,c)
                }
            } finally { pending.decrementAndGet() }
        }
    }

    fun mask(model: Model, frame: File, mask: Mask) = enqueue {
        val folder = File(dir,model.name).apply { mkdirs() }
        File(folder,frame.nameWithoutExtension+".pgm").outputStream().use {
            it.write("P5\n${mask.width} ${mask.height}\n255\n".toByteArray())
            it.write(mask.data)
        }
    }

    fun summary(text:String) = enqueue { File(dir,"summary.txt").writeText(text) }

    fun fingerprint(models: List<Model>, extras:Map<String,String> = emptyMap(), compact:Boolean=false, openModel:(String)->InputStream) = enqueue {
        val hashes = JSONObject()
        for ((name,file) in models.associate { it.name to if(compact && it==Model.SWIFT) dev.adim.lab.model.SMALL_SWIFT else it.asset } + extras) {
            val digest = MessageDigest.getInstance("SHA-256")
            openModel(file).use {
                val block = ByteArray(65536)
                while (true) {
                    val n = it.read(block)
                    if (n < 0) break
                    digest.update(block,0,n)
                }
            }
            hashes.put(name,digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) })
        }
        File(dir,"models.json").writeText(hashes.toString(2))
    }

    override fun close() = finish {}

    @Synchronized fun finish(outcome:Outcome=Outcome.SAVED,onWritten:(Boolean)->Unit) {
        if (closed) return
        closed=true
        worker.execute {
            try {
                for (writer in table.values) {
                    try { writer.close() } catch(e:Exception) {
                        if (failed.compareAndSet(false,true)) error(e)
                    }
                }
                if (!failed.get()) {
                    val tmp=File(dir,"pending")
                    tmp.writeText("${now()}\n${outcome.name}")
                    check(tmp.renameTo(File(dir,"done")))
                    completedRuns.value=now()
                }
            } catch(e:Exception) {
                failed.set(true)
                error(e)
            } finally { onWritten(!failed.get()) }
        }
        worker.shutdown()
    }
}
