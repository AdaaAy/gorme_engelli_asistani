package tr.cevre

import android.graphics.*
import android.os.SystemClock
import android.util.Size
import androidx.activity.ComponentActivity
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

fun clock() = SystemClock.elapsedRealtime()
data class Frame(val image: Bitmap, val jpeg: ByteArray, val time: Long, val wall: Long, val digest:String,val sensorNs:Long?=null,val sensorClock:Boolean=false)

class CameraFrames(private val owner: ComponentActivity, private val view: PreviewView) {
    private val worker = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var preview: Preview? = null
    private var pending = AtomicReference<CompletableDeferred<Frame>?>()
    var history = ViewWindow()
        private set
    @Volatile private var realtime=false
    val active get() = analysis != null

    @androidx.annotation.OptIn(androidx.camera.camera2.interop.ExperimentalCamera2Interop::class)
    suspend fun open(options: Quality) {
        if (active) return
        val future = ProcessCameraProvider.getInstance(owner)
        val ready = CompletableDeferred<ProcessCameraProvider>()
        future.addListener({
            runCatching { future.get() }.onSuccess { ready.complete(it) }
                .onFailure { ready.completeExceptionally(it) }
        }, ContextCompat.getMainExecutor(owner))
        val p = withTimeoutOrNull(6000) { ready.await() } ?: throw Issue("Kamera başlatılamadı.",Fault.CAMERA)
        val live = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }
        val stream = ImageAnalysis.Builder().setResolutionSelector(ResolutionSelector.Builder()
            .setResolutionStrategy(ResolutionStrategy(Size(options.edge,options.edge*3/4),
                ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)).build())
            .setTargetRotation(view.display.rotation)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
        val requests = AtomicReference<CompletableDeferred<Frame>?>()
        pending = requests
        val samples = ViewWindow()
        history = samples
        var last = -1000L
        stream.setAnalyzer(worker) { image ->
            try {
                val request = requests.getAndSet(null)
                val delivered = clock()
                val hardware = image.imageInfo.timestamp / 1_000_000
                val at = if(realtime && hardware in 1..delivered) hardware else delivered
                if (request != null || at-last >= 230) {
                    last = at
                    try {
                        val y = image.planes[0]
                        samples.add(sampleY(at,image.imageInfo.rotationDegrees,y.buffer,
                            image.width,image.height,y.rowStride,y.pixelStride))
                    } catch (_:Exception) { /* Missing samples produce UNKNOWN. */ }
                }
                request?.let { ticket ->
                    try { ticket.complete(convert(image,options,at)) }
                    catch (e: Exception) { ticket.completeExceptionally(Issue("Kamera karesi işlenemedi.",Fault.CAMERA)) }
                }
            } finally { image.close() }
        }
        provider = p
        preview = live
        analysis = stream
        val bound = p.bindToLifecycle(owner,CameraSelector.DEFAULT_BACK_CAMERA,live,stream)
        realtime = androidx.camera.camera2.interop.Camera2CameraInfo.from(bound.cameraInfo)
            .getCameraCharacteristic(android.hardware.camera2.CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE) == android.hardware.camera2.CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME
    }

    suspend fun next(): Frame {
        analysis!!.targetRotation = view.display.rotation
        val ticket = CompletableDeferred<Frame>()
        pending.set(ticket)
        return withTimeoutOrNull(5000) { ticket.await() } ?: throw Issue("Kameradan kare alınamadı.",Fault.CAMERA)
    }

    private fun convert(image: ImageProxy, options: Quality,time:Long): Frame {
        val wall = System.currentTimeMillis()
        return encodeFrame(image.toBitmap(),image.imageInfo.rotationDegrees,false,options,time,wall).copy(sensorNs=image.imageInfo.timestamp,sensorClock=realtime && time==image.imageInfo.timestamp/1_000_000)
    }

    fun close() {
        history = ViewWindow()
        pending.getAndSet(null)?.cancel()
        analysis?.clearAnalyzer()
        analysis?.let { provider?.unbind(it) }
        preview?.let { provider?.unbind(it) }
        preview = null
        analysis = null
    }
    fun destroy() { close(); worker.shutdown() }
}

data class Quality(val edge:Int = 1280,val jpeg:Int = 85)

internal fun encodeFrame(raw:Bitmap,rotation:Int,flip:Boolean,options:Quality,time:Long,wall:Long):Frame {
    val scale = (options.edge.toFloat() / maxOf(raw.width,raw.height)).coerceAtMost(1f)
    val matrix = Matrix().apply {
        if (flip) setScale(-1f,1f)
        postRotate(rotation.toFloat())
        postScale(scale,scale)
    }
    val upright = Bitmap.createBitmap(raw,0,0,raw.width,raw.height,matrix,true)
    val out = ByteArrayOutputStream()
    check(upright.compress(Bitmap.CompressFormat.JPEG,options.jpeg,out))
    val bytes = out.toByteArray()
    val digest = java.security.MessageDigest.getInstance("SHA-256").digest(bytes).take(8)
        .joinToString("") { "%02x".format(it) }
    return Frame(BitmapFactory.decodeByteArray(bytes,0,bytes.size),bytes,time,wall,digest)
}

// Use bounds before decoding. Re-encode only pixels; do not upload original EXIF/GPS.
fun galleryFrame(resolver:android.content.ContentResolver,uri:android.net.Uri,options:Quality):Frame {
    require(uri.scheme == "content")
    fun source() = requireNotNull(resolver.openInputStream(uri))
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    source().use { BitmapFactory.decodeStream(it,null,opts) }
    require(opts.outMimeType in listOf("image/jpeg","image/png","image/webp"))
    require(opts.outWidth in 1..20000 && opts.outHeight in 1..20000)
    val exif = source().use { androidx.exifinterface.media.ExifInterface(it) }
    opts.inSampleSize = 1
    while (maxOf(opts.outWidth,opts.outHeight)/opts.inSampleSize >= options.edge*2 ||
        opts.outWidth.toLong()*opts.outHeight/opts.inSampleSize/opts.inSampleSize > 8_000_000)
        opts.inSampleSize *= 2
    opts.inJustDecodeBounds = false
    val bitmap = source().use { requireNotNull(BitmapFactory.decodeStream(it,null,opts)) }
    return encodeFrame(bitmap,exif.rotationDegrees,exif.isFlipped,options,clock(),System.currentTimeMillis())
}
fun diagnosticFrame():Frame {
    val bitmap = Bitmap.createBitmap(480,320,Bitmap.Config.ARGB_8888)
    Canvas(bitmap).apply {
        drawColor(Color.WHITE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.BLUE
        drawRect(45f,90f,185f,230f,paint)
        paint.color = Color.RED
        drawCircle(350f,160f,70f,paint)
    }
    return encodeFrame(bitmap,0,false,Quality(),clock(),System.currentTimeMillis())
}
