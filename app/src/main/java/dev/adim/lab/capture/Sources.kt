package dev.adim.lab.capture

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.Image
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.ar.core.Config
import com.google.ar.core.Anchor
import com.google.ar.core.Pose
import com.google.ar.core.Frame
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.NotYetAvailableException
import dev.adim.core.*
import dev.adim.lab.model.now
import java.io.Closeable
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

data class Sample(val rgb: Bitmap, val sensorTime: Long, val arrival: Long, val captured: Long?,
                  val lens: Lens?=null, val frameTime:Long=sensorTime,val features:List<Point> = emptyList(),
                  val raw:Cloud?=null,val ground:Ground?=null)

data class DepthDiagnostic(val time:Long,val frame:Long=0,val depth:Long?=null,
    val status:String,val tracking:String="",val rawSupported:Boolean?=null,
    val automaticSupported:Boolean?=null,val counts:DepthCounts?=null)

interface Sink {
    val meter:DepthMeter? get()=null
    val compareDepth:Boolean get()=false
    val depthTest:Boolean get()=false
    /** Measure single-camera depth next to ARCore. Never used by a warning. */
    val pairDepth:Boolean get()=false
    fun rejected(frame:RejectedDepth) {}
    fun centre(row:String) {}
    fun testCloud(data:Cloud) {}
    val nearTest:Boolean get()=false
    val nearRadius:Float get()=.42f
    fun near(processed:Boolean,frame:Long,stamp:Long,view:NearView) {}
    val scanTest:Boolean get()=false
    fun scan(cloud:Cloud,processed:Boolean) {}
    fun preview(stream:androidx.camera.core.Preview?) {}
    fun depthDiagnostic(value:DepthDiagnostic) {}
    val monocular:Boolean get()=false
    fun odometryLost() {}
    fun anchorChanged(session:Int) {}
    fun odometry(pose:Odom) {}
    fun frame(f: Sample)
    fun cloud(data:Cloud,arrival:Long,captured:Long?)
    fun tracking(ok:Boolean, reason:String)
    fun wantRgb(start:Long):Boolean
    fun status(text: String)
    fun fail(e: Throwable)
    fun cameraTick()
}

private fun Bitmap.oriented(degrees: Int): Bitmap {
    if (degrees == 0) return this
    return Bitmap.createBitmap(this, 0, 0, width, height, Matrix().apply {
        postRotate(degrees.toFloat())
    }, false)
}

/** Camera rotation that keeps the picture upright, from the angle of [android.view.OrientationEventListener]. Null while lying flat. */
internal fun uprightRotation(angle:Int)=when(angle) {
    in 45..134 -> android.view.Surface.ROTATION_270
    in 135..224 -> android.view.Surface.ROTATION_180
    in 225..314 -> android.view.Surface.ROTATION_90
    in 0..359 -> android.view.Surface.ROTATION_0
    else -> null
}

// CameraX allows a segmentation-only test even without Google Play Services for AR.
/** With [upright] the picture follows gravity instead of the screen, also when the device is turned while running. */
class RgbSource(ctx: Context, owner: LifecycleOwner, sink: Sink, upright:Boolean=false) : Closeable {
    private val worker = Executors.newSingleThreadExecutor()
    private val alive = AtomicBoolean(true)
    private var provider: ProcessCameraProvider? = null
    private val stream=androidx.camera.core.Preview.Builder().build()
    @Suppress("DEPRECATION")
    private val analysis = ImageAnalysis.Builder()
        .setTargetResolution(Size(640,480))
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .build()
    private val turn=if(!upright) null else object:android.view.OrientationEventListener(ctx) {
        override fun onOrientationChanged(angle:Int) {
            val r=uprightRotation(angle) ?: return
            if(alive.get() && analysis.targetRotation!=r) analysis.targetRotation=r
        }
    }
    init {
        turn?.enable()
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            if (!alive.get()) return@addListener
            try {
                val p = future.get()
                provider = p
                val camera = try {
                    p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, analysis,stream)
                        .also { sink.preview(stream) }
                } catch (_:IllegalArgumentException) {
                    p.unbind(stream,analysis)
                    p.bindToLifecycle(owner,CameraSelector.DEFAULT_BACK_CAMERA,analysis)
                }
                val realtime = isRealtime(camera.cameraInfo)
                var last = 0L
                analysis.setAnalyzer(worker) { image ->
                    try {
                        val start = now()
                        if (!alive.get()) return@setAnalyzer
                        sink.cameraTick()
                        if (start - last < 60_000_000 || !sink.wantRgb(start)) return@setAnalyzer
                        last = start
                        val stamp = image.imageInfo.timestamp
                        val bmp = image.toBitmap().oriented(image.imageInfo.rotationDegrees)
                        sink.frame(Sample(bmp, stamp, start, capture(stamp, start, realtime)))
                    } catch (e: Exception) {
                        if (alive.get()) sink.fail(e)
                    } finally { image.close() }
                }
                sink.status("RGB  •  Derinlik kapalı")
            } catch (e: Exception) { sink.fail(e) }
        }, ContextCompat.getMainExecutor(ctx))
    }
    @androidx.annotation.OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)
    private fun isRealtime(info: androidx.camera.core.CameraInfo) =
        androidx.camera.camera2.interop.Camera2CameraInfo.from(info)
            .getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE) ==
            CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME
    override fun close() {
        alive.set(false)
        turn?.disable()
        analysis.clearAnalyzer()
        stream.setSurfaceProvider(null)
        provider?.unbind(analysis,stream)
        worker.shutdown()
    }
}

private fun capture(stamp: Long, start: Long, realtime: Boolean) =
    stamp.takeIf { realtime && start-it in 0L..5_000_000_000L }

class DepthSource(private val ctx: Context, private val sink: Sink) : Closeable {
    private val alive = AtomicBoolean(true)
    private val converter = Executors.newSingleThreadExecutor()
    private val converting = AtomicBoolean()
    private var anchor:Anchor?=null
    private var epoch=0
    private var lastDepthStamp=0L
    private var lastFullStamp=0L
    private var lastScan=0L
    private val floor=FloorGuard()
    private val long=LongFloor()
    /** The floor that may be ignored: measured by raw depth, or else shown over a long stretch by smoothed depth. */
    private fun ground(view:View,t:Long)=floor.at(view,t) ?: long.at(view,t)
    private var lastRaw:Cloud?=null
    private val thread = Thread(::read, "adim-raw-depth").apply { start() }

    private fun read() {
        var session: Session? = null
        var resumed = false
        try {
            val s = Session(ctx)
            session = s
            val rawSupported=s.isDepthModeSupported(Config.DepthMode.RAW_DEPTH_ONLY)
            val automaticSupported=s.isDepthModeSupported(Config.DepthMode.AUTOMATIC)
            sink.depthDiagnostic(DepthDiagnostic(now(),status="SUPPORT",rawSupported=rawSupported,
                automaticSupported=automaticSupported))
            check(sink.monocular || rawSupported) {
                "Bu telefon derinlik ölçemiyor. Modelleri karşılaştırırken derinlik kaydını kapat."
            }
            val props = ctx.getSystemService(CameraManager::class.java)
                .getCameraCharacteristics(s.cameraConfig.cameraId)
            val degrees = props[CameraCharacteristics.SENSOR_ORIENTATION] ?: 90
            val realtime = props[CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE] ==
                CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME
            val compare=sink.compareDepth && !sink.monocular
            check(!compare || s.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) {
                "İşlenmiş derinlik desteklenmiyor. Karşılaştırmayı kapatıp tekrar dene."
            }
            s.configure(Config(s).apply {
                depthMode = when {
                    sink.monocular -> Config.DepthMode.DISABLED
                    compare -> Config.DepthMode.AUTOMATIC
                    else -> Config.DepthMode.RAW_DEPTH_ONLY
                }
                textureUpdateMode = Config.TextureUpdateMode.EXPOSE_HARDWARE_BUFFER
                planeFindingMode = Config.PlaneFindingMode.DISABLED
                lightEstimationMode = Config.LightEstimationMode.DISABLED
                focusMode = Config.FocusMode.AUTO
                updateMode = Config.UpdateMode.BLOCKING
            })
            if (!alive.get()) return
            s.resume()
            resumed = true
            var lastRgb = 0L
            var lastStamp = 0L
            var tracking: Boolean? = null
            while (alive.get()) {
                val f = s.update()
                if (f.timestamp == 0L || lastStamp == f.timestamp) continue
                lastStamp = f.timestamp
                val start = now()
                sink.cameraTick()
                val cam=f.camera
                val cameraPose=cam.pose
                val trackingCamera = cam.trackingState == TrackingState.TRACKING
                if(!trackingCamera && tracking!=false) sink.odometryLost()
                if(trackingCamera) {
                    val back=cameraPose.zAxis
                    if(kotlin.math.hypot(back[0],back[2])>.60f)
                        sink.odometry(Odom(cameraPose.tx().toDouble(),-cameraPose.tz().toDouble(),
                            Math.toDegrees(kotlin.math.atan2(-back[0].toDouble(),back[2].toDouble())),
                            capture(f.androidCameraTimestamp,start,realtime) ?: start))
                }
                val relative = anchor?.pose?.inverse()?.compose(cameraPose)
                val replace = !trackingCamera || anchor?.trackingState!=TrackingState.TRACKING ||
                        (relative!=null && kotlin.math.hypot(relative.tx(),relative.tz())>6f)
                if (replace) {
                    if (anchor!=null) {
                        anchor?.detach()
                        anchor=null
                        tracking=null
                        sink.tracking(false,"Konum referansı yenileniyor")
                    }
                    if (trackingCamera) {
                        anchor=s.createAnchor(Pose.makeTranslation(cameraPose.tx(),cameraPose.ty(),cameraPose.tz()))
                        epoch++
                        sink.anchorChanged(epoch)
                    }
                }
                val ok=trackingCamera && anchor?.trackingState==TrackingState.TRACKING
                val state=when {
                    ok -> "TRACKING"
                    trackingCamera -> "ANCHOR"
                    else -> cam.trackingFailureReason.name
                }
                sink.meter?.track(state)
                if(!ok) sink.meter?.record(DepthEvent.NO_TRACK)
                if (tracking != ok) {
                    tracking = ok
                    sink.depthDiagnostic(DepthDiagnostic(start,f.timestamp,status="TRACKING",
                        tracking="${cam.trackingState}:${cam.trackingFailureReason}"))
                    sink.tracking(ok,if(ok) "VIO · Derinlik bekleniyor" else "Takip yok · ${cam.trackingFailureReason}")
                }
                val view = if (ok) {
                    val m=FloatArray(16)
                    anchor!!.pose.inverse().compose(cameraPose).toMatrix(m,0)
                    View(m,epoch)
                } else null
                if (!sink.monocular && view!=null) {
                    readDepth(f,view,start,capture(f.androidCameraTimestamp,start,realtime))
                    if(compare) measureFull(f,start,view)
                }
                if (start-lastRgb<80_000_000L || converting.get() || !sink.wantRgb(start)) continue
                try {
                    val intr=cam.imageIntrinsics
                    val center=intr.principalPoint
                    val focal=intr.focalLength
                    val dims=intr.imageDimensions
                    val lens=view?.let { Lens(it,Calibration(focal[0],focal[1],center[0],center[1]),dims[0],dims[1],degrees) }
                    val ts=f.timestamp
                    val samples=if((sink.monocular || sink.pairDepth) && view!=null) sparse(f,cameraPose.inverse()) else emptyList()
                    val measured=lastRaw.takeIf { sink.pairDepth }
                    val ground=if(sink.pairDepth && view!=null) floor.at(view,ts) else null
                    val img=f.acquireCameraImage()
                    lastRgb=start
                    converting.set(true)
                    converter.execute {
                        try {
                            img.use {
                                if (alive.get()) sink.frame(Sample(img.rgb().oriented(degrees),img.timestamp,
                                    start,capture(img.timestamp,start,realtime),lens,ts,samples,measured,ground))
                            }
                        } catch (e:Exception) {
                            if (alive.get()) sink.fail(e)
                        } finally { converting.set(false) }
                    }
                } catch (_: NotYetAvailableException) { /* no RGB, keep measuring depth */ }
            }
        } catch (e: Exception) {
            if (alive.get()) sink.fail(e)
        } catch (e: LinkageError) {
            if (alive.get()) sink.fail(e)
        } finally {
            converter.shutdown()
            converter.awaitTermination(1,java.util.concurrent.TimeUnit.SECONDS)
            anchor?.detach()
            if (resumed) runCatching { session?.pause() }
            session?.close()
        }
    }
    // ARCore features in the current optical frame. Positive depth means forward.
    private fun sparse(frame:Frame,inverse:Pose):List<Point> = frame.acquirePointCloud().use { pc ->
        if(frame.timestamp-pc.timestamp !in 0L..250_000_000L) return@use emptyList()
        val b=pc.points
        val xyz=FloatArray(3)
        val local=FloatArray(3)
        buildList {
            while(b.remaining()>=4 && size<1200) {
                b.get(xyz)
                if(b.get() !in .5f..1f) continue
                inverse.transformPoint(xyz,0,local,0)
                if(-local[2] in .25f..10f) add(Point(local[0],local[1],-local[2]))
            }
        }
    }
    private fun calibration(frame:Frame,z:Image):Calibration {
        // Depth is registered to texture coordinates, not the rotated preview.
        val intrinsics=frame.camera.textureIntrinsics
        val dims=intrinsics.imageDimensions
        val sx=z.width.toFloat()/dims[0]
        val sy=z.height.toFloat()/dims[1]
        val focal=intrinsics.focalLength
        val center=intrinsics.principalPoint
        return Calibration(focal[0]*sx,focal[1]*sy,center[0]*sx,center[1]*sy)
    }
    private fun measureFull(frame:Frame,start:Long,view:View) {
        try {
            frame.acquireDepthImage16Bits().use { z ->
                if(depthReject(frame.timestamp,z.timestamp,lastFullStamp)!=null) {
                    sink.meter?.record(DepthEvent.FULL_OLD)
                    return
                }
                lastFullStamp=z.timestamp
                sink.meter?.smooth(start,DepthProjector.fullCoverage(z.width,z.height,z.planes[0].plane()),z.timestamp)
                val scan=if(sink.nearTest && start-lastScan>=200_000_000L)
                    DepthProjector.decode(z.timestamp,z.width,z.height,z.planes[0].plane(),null,calibration(frame,z),view) else null
                scan?.let(long::update)
                val ground=ground(view,z.timestamp)
                if(sink.nearTest) sink.near(true,frame.timestamp,z.timestamp,
                    DepthProjector.near(z.width,z.height,z.planes[0].plane(),null,calibration(frame,z),view,
                        ground,sink.nearRadius,ground?.let { g -> { p -> floor.solid(g,view.origin,p,z.timestamp) } }))
                // Processed depth may only block a side, so five frames a second are enough.
                if(scan!=null) { lastScan=start; sink.scan(scan,true) }
                if(sink.depthTest) sink.centre(DepthProjector.centre(z.width,z.height,z.planes[0].plane())
                    .csv(start,"FULL",null,frame.timestamp,z.timestamp))
            }
        } catch (_:NotYetAvailableException) { sink.meter?.record(DepthEvent.FULL_WAITING) }
    }
    private fun readDepth(frame: Frame,view:View,start:Long,cameraTime:Long?) {
        try {
            frame.acquireRawDepthImage16Bits().use { z ->
                val offset=frame.timestamp-z.timestamp
                depthReject(frame.timestamp,z.timestamp,lastDepthStamp)?.let {
                    sink.meter?.record(it)
                    sink.depthDiagnostic(DepthDiagnostic(start,frame.timestamp,z.timestamp,
                        if(it==DepthEvent.DUPLICATE || it==DepthEvent.WAITING) "DUPLICATE_DEPTH" else "DEPTH_AGE_MISMATCH"))
                    if(it==DepthEvent.OLD && sink.depthTest) {
                        // Missing confidence must not turn an OLD frame into WAITING.
                        val conf=try { frame.acquireRawDepthConfidenceImage() } catch(_:NotYetAvailableException) { null }
                        if(conf==null) probe(it,frame,z,null) else conf.use { c -> probe(it,frame,z,c) }
                    }
                    return
                }
                frame.acquireRawDepthConfidenceImage().use { conf ->
                    val pairing=depthPairing(frame.timestamp,z.timestamp,conf.timestamp,
                        z.width==conf.width && z.height==conf.height,sink.depthTest)
                    if (pairing==null) {
                        sink.meter?.record(DepthEvent.PAIR)
                        sink.depthDiagnostic(DepthDiagnostic(start,frame.timestamp,z.timestamp,"CONFIDENCE_MISMATCH"))
                        if(sink.depthTest) probe(DepthEvent.PAIR,frame,z,conf)
                        return
                    }
                    val k = calibration(frame,z)
                    lastDepthStamp=z.timestamp
                    if(sink.compareDepth) sink.meter?.rangeSample(z.timestamp,
                        DepthProjector.fullCoverage(z.width,z.height,z.planes[0].plane()))
                    val result=DepthProjector.inspect(z.timestamp,z.width,z.height,z.planes[0].plane(),conf.planes[0].plane(),k,view) { p,coverage ->
                        sink.meter?.raw(start,p,coverage)
                    }
                    val data=result.cloud
                    sink.depthDiagnostic(DepthDiagnostic(start,frame.timestamp,z.timestamp,result.counts.status,counts=result.counts))
                    if(sink.nearTest) {
                        floor.update(data)
                        sink.near(false,frame.timestamp,z.timestamp,DepthProjector.near(z.width,z.height,z.planes[0].plane(),
                            conf.planes[0].plane(),k,view,ground(view,z.timestamp),sink.nearRadius))
                    }
                    if(sink.depthTest) {
                        val d=z.planes[0].plane()
                        val c=conf.planes[0].plane()
                        fun note(name:String,m:CentreDepth,orphans:Int?=null)=
                            sink.centre(m.csv(start,name,pairing,frame.timestamp,z.timestamp,orphans))
                        note("RAW",DepthProjector.centre(z.width,z.height,d,c),DepthProjector.orphans(z.width,z.height,d,c))
                        note("RAW_ANY",DepthProjector.centre(z.width,z.height,d))
                    }
                    if(sink.pairDepth) lastRaw=data
                    if(sink.nearTest) sink.scan(data,false)
                    // A frame-matched pair is measured but never enters the alert chain.
                    if(pairing==DepthPairing.EXACT) sink.cloud(data,start,cameraTime?.minus(offset))
                    else sink.testCloud(data)
                }
            }
        } catch (_: NotYetAvailableException) {
            sink.meter?.record(DepthEvent.WAITING)
            sink.depthDiagnostic(DepthDiagnostic(start,frame.timestamp,status="NOT_YET_AVAILABLE"))
        }
    }
    /** Depth test only. Reads a frame that was already rejected, without using it. */
    private fun probe(reason:DepthEvent,frame:Frame,z:Image,conf:Image?) {
        sink.rejected(RejectedDepth(reason,frame.timestamp,z.timestamp,conf?.timestamp,z.width,z.height,conf?.width,conf?.height,
            DepthProjector.probe(z.width,z.height,z.planes[0].plane(),conf?.width ?: 0,conf?.height ?: 0,conf?.planes?.get(0)?.plane())))
    }
    override fun close() { alive.set(false) }
}

private fun Image.Plane.bytes():Bytes {
    val source=buffer.duplicate()
    return Bytes(ByteArray(source.remaining()).also { source.get(it) },rowStride,pixelStride)
}
private fun Image.Plane.plane() = Plane(buffer,rowStride,pixelStride)

fun Bitmap.quality():Quality {
    var lo=255; var hi=0; var sum=0; var diff=0
    for (row in 0 until 12) {
        var before=0
        for (col in 0 until 16) {
            val rgb=getPixel((2*col+1)*width/32,(2*row+1)*height/24)
            val y=(77*(rgb ushr 16 and 255)+150*(rgb ushr 8 and 255)+29*(rgb and 255)) ushr 8
            lo=minOf(lo,y); hi=maxOf(hi,y)
            if (col>0) diff+=kotlin.math.abs(y-before)
            before=y; sum+=y
        }
    }
    return Quality(sum/192,hi-lo,diff/180)
}

private fun Image.rgb(): Bitmap {
    val pixels = IntArray(width*height)
    argb(width,height,planes[0].bytes(),planes[1].bytes(),planes[2].bytes(),pixels)
    return Bitmap.createBitmap(pixels,width,height,Bitmap.Config.ARGB_8888)
}
