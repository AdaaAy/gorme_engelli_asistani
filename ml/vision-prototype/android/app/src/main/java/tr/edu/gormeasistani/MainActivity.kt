package tr.edu.gormeasistani

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.RectF
import android.os.Build
import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.camera.view.TransformExperimental
import androidx.camera.view.transform.CoordinateTransform
import androidx.camera.view.transform.ImageProxyTransformFactory
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

@androidx.annotation.OptIn(TransformExperimental::class)
class MainActivity : ComponentActivity() {
    private val yoloExecutor = Executors.newSingleThreadExecutor()
    private val depthExecutor = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private val generation = AtomicInteger()
    private val depthBusy = AtomicBoolean(false)
    private val distanceCache = ObjectDistanceCache()
    @Volatile private var ready = false
    @Volatile private var running = false
    @Volatile private var destroyed = false
    @Volatile private var depthEnabled = true
    @Volatile private var benchmarking = false
    @Volatile private var lastDepthMs = 500.0
    @Volatile private var lastDepthAt = 0L
    @Volatile private var nextDepthAt = 0L
    private var lastObjectDistances: List<ObjectDistance> = emptyList()
    private var lastObjectFrameAt = 0L
    private var latestTrackedObjects: List<TrackedObject> = emptyList()
    private var completedDepthFrames = 0L
    private var acceptedDistanceUpdates = 0L
    private var lastDepthBitmap: Bitmap? = null
    private var camera: ProcessCameraProvider? = null
    private var yolo: MobileModel? = null
    private var depth: MobileModel? = null
    private lateinit var preview: PreviewView
    private lateinit var overlay: OverlayView
    private lateinit var status: TextView
    private lateinit var metrics: TextView
    private lateinit var depthImage: ImageView
    private lateinit var startButton: Button
    private lateinit var benchmarkButton: Button
    private lateinit var depthSwitch: Switch
    private lateinit var reportButton: Button
    private lateinit var modelButton: Button
    private var detectorKind = "yoloe"
    private val yoloStats = RollingStats()
    private val depthStats = RollingStats()
    private val latencyStats = RollingStats()
    private val cameraConversion = RollingStats()
    private val depthLatencyStats = RollingStats()
    private var completed = 0L
    private var displayed = 0L
    private var cameraStartedAt = 0L
    private var cameraStoppedAt = 0L
    private var maximumThermalStatus = -1
    private var reportSelection = "none"
    private var benchReport: JSONObject? = null
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) startCamera() else status.text = "Kamera izni verilmedi. Tekrar denemek için Kamerayı aç'a bas."
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        detectorKind = intent.getStringExtra("detector_kind")?.takeIf { it in listOf("yolo", "yoloe") } ?: "yoloe"
        buildUi()
        status.text = "Modeller doğrulanıp açılıyor. İlk açılış biraz sürebilir…"
        yoloExecutor.execute {
            try {
                yolo = MobileModel(this, detectorKind, 2)
                depth = MobileModel(this, "depth", 2)
                ready = true
                runOnUiThread {
                    if (!destroyed) {
                        status.text = "Hazır · İnternetsiz · CPU (model başına 2 iş parçacığı)"
                        enableControls()
                    }
                }
            } catch (error: Exception) { showError("Model açılamadı", error) }
        }
        handler.post(ticker)
    }

    private fun text(value: String, size: Float = 15f) = TextView(this).apply {
        text = value; textSize = size; setTextColor(Color.rgb(24, 42, 61)); setPadding(12, 5, 12, 5)
    }
    private fun button(value: String, action: () -> Unit) = Button(this).apply { text = value; setOnClickListener { action() } }
    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(12, 24, 12, 12)
            setBackgroundColor(Color.rgb(239, 244, 249))
            fitsSystemWindows = true
        }
        root.addView(text(getString(R.string.experiment_title), 21f))
        status = text("Hazırlanıyor…", 13f)
        root.addView(status)
        modelButton = button(getString(if (detectorKind == "yoloe") R.string.model_yoloe else R.string.model_yolo)) {
            if (ready && !benchmarking) {
                stopCamera()
                ready = false
                enableControls()
                intent.putExtra("detector_kind", if (detectorKind == "yoloe") "yolo" else "yoloe")
                recreate()
            }
        }.apply { isEnabled = false; minHeight = dp(48) }
        root.addView(modelButton)
        val frame = FrameLayout(this)
        preview = PreviewView(this).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; scaleType = PreviewView.ScaleType.FIT_CENTER }
        overlay = OverlayView(this).apply { distanceProvider = distanceCache::readings }
        frame.addView(preview, FrameLayout.LayoutParams(-1, -1))
        frame.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        root.addView(frame, LinearLayout.LayoutParams(-1, 0, 1f))
        val depthRow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        depthImage = ImageView(this).apply { contentDescription = "Güncel tahmini derinlik haritası"; scaleType = ImageView.ScaleType.FIT_CENTER }
        depthRow.addView(depthImage, LinearLayout.LayoutParams(dp(84), dp(112)))
        metrics = text("Telefon performansı henüz ölçülmedi.", 13f)
        depthRow.addView(metrics, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(depthRow)
        depthSwitch = Switch(this).apply {
            text = "Nesne mesafeleri · arka planda güncellenir"; isChecked = true
            setOnCheckedChangeListener { _, checked ->
                val restart = running
                if (restart) stopCamera()
                depthEnabled = checked
                clearDepth()
                overlay.clear()
                if (restart) startCamera()
            }
        }
        root.addView(depthSwitch)
        val controls = LinearLayout(this)
        startButton = button("Kamerayı aç") {
            if (running) stopCamera() else if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
            else permission.launch(Manifest.permission.CAMERA)
        }.apply { isEnabled = false }
        benchmarkButton = button("Cihazı ölç") { benchmark() }.apply { isEnabled = false }
        controls.addView(startButton, LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(benchmarkButton, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(controls)
        reportButton = button("Ölçüm raporunu paylaş") { shareReport() }
        root.addView(reportButton)
        root.addView(text("≈ değerleri kutu içindeki bölgenin tahmini mesafesidir. Belirsiz sonuçlar sayı göstermez. Güvenli yön kararı verilmez.", 12f))
        setContentView(root)
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun enableControls() {
        startButton.isEnabled = ready && !benchmarking
        benchmarkButton.isEnabled = ready && !benchmarking
        depthSwitch.isEnabled = ready && !benchmarking
        modelButton.isEnabled = ready && !benchmarking
    }

    @Suppress("DEPRECATION")
    private fun startCamera() {
        if (!ready || running || benchmarking || destroyed) return
        val token = generation.incrementAndGet()
        running = true
        cameraStartedAt = SystemClock.elapsedRealtime()
        cameraStoppedAt = 0L
        completed = 0
        displayed = 0
        maximumThermalStatus = thermalStatus()
        reportSelection = "live"
        yoloStats.clear(); depthStats.clear(); latencyStats.clear(); cameraConversion.clear(); depthLatencyStats.clear()
        nextDepthAt = 0
        lastObjectDistances = emptyList()
        lastObjectFrameAt = 0
        latestTrackedObjects = emptyList()
        distanceCache.clear()
        completedDepthFrames = 0
        acceptedDistanceUpdates = 0
        startButton.text = "Kamerayı durdur"
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        status.text = "Kamera açılıyor…"
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (!running || token != generation.get() || destroyed) return@addListener
            try {
                camera = future.get()
                val rotation = preview.display.rotation
                val cameraPreview = Preview.Builder().setTargetAspectRatio(AspectRatio.RATIO_4_3).setTargetRotation(rotation).build()
                cameraPreview.setSurfaceProvider(preview.surfaceProvider)
                val analysis = ImageAnalysis.Builder().setTargetResolution(Size(640, 480)).setTargetRotation(rotation)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).build()
                analysis.setAnalyzer(yoloExecutor) { image -> analyze(image, token) }
                val group = UseCaseGroup.Builder().addUseCase(cameraPreview).addUseCase(analysis)
                preview.viewPort?.let { group.setViewPort(it) }
                camera?.unbindAll()
                camera?.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, group.build())
                status.text = if (depthEnabled) "Canlı · Hızlı kutular + arka planda mesafeler" else "Canlı · Hızlı nesne tespiti"
            } catch (error: Exception) { stopCamera(); showError("Kamera açılamadı", error) }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyze(image: ImageProxy, token: Int) {
        val arrival = SystemClock.elapsedRealtime()
        var upright: Bitmap? = null
        try {
            if (!running || token != generation.get()) return
            val distancesEnabled = depthEnabled
            val begin = SystemClock.elapsedRealtimeNanos()
            val sourceTransform = ImageProxyTransformFactory().apply {
                isUsingCropRect = true; isUsingRotationDegrees = true
            }.getOutputTransform(image)
            val full = image.toBitmap()
            val rect = image.cropRect
            val cropped = Bitmap.createBitmap(full, rect.left, rect.top, rect.width(), rect.height())
            upright = Bitmap.createBitmap(cropped, 0, 0, cropped.width, cropped.height,
                Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }, true)
            if (full !== cropped && full !== upright) full.recycle()
            if (cropped !== upright) cropped.recycle()
            cameraConversion.add((SystemClock.elapsedRealtimeNanos() - begin) / 1e6)
            val current = checkNotNull(upright)
            val result = yolo!!.run(current)
            if (!running || token != generation.get()) return
            val frame = DetectionFrame(arrival, current.width, current.height, result.boxes)
            val tracked = distanceCache.observe(frame)
            runOnUiThread {
                if (!running || token != generation.get() || destroyed) return@runOnUiThread
                latestTrackedObjects = tracked
                yoloStats.add(result.totalMs)
                completed++
                latencyStats.add((SystemClock.elapsedRealtime() - arrival).toDouble())
                val target = preview.outputTransform
                if (target != null && Freshness.fresh(SystemClock.elapsedRealtime(), arrival, Freshness.BOX_MAX_AGE_MS)) {
                    val mapping = CoordinateTransform(sourceTransform, target)
                    val boxes = result.boxes.mapIndexed { index, box ->
                        val mapped = RectF(box.left, box.top, box.right, box.bottom)
                        mapping.mapRect(mapped)
                        OverlayBox(mapped, box.label, box.score, tracked[index].id)
                    }
                    overlay.update(boxes, arrival, distancesEnabled)
                    displayed++
                } else overlay.clear()
            }
            // Schedule at most one depth job. The YOLO analyzer never waits for it.
            // Its boxes and depth use the exact same bitmap; only cautiously associated
            // tracks may later display this historical reading, with age and expiry.
            if (distancesEnabled && running && token == generation.get() && arrival >= nextDepthAt && depthBusy.compareAndSet(false, true)) {
                var copy: Bitmap? = null
                try {
                    val request = distanceCache.beginDepth(frame)
                    copy = current.copy(Bitmap.Config.ARGB_8888, false)
                    val depthInput = checkNotNull(copy)
                    nextDepthAt = arrival + Freshness.depthInterval(lastDepthMs, severeThermal())
                    depthExecutor.execute {
                        try {
                            if (running && token == generation.get() && depthEnabled) {
                                val depthResult = depth!!.run(depthInput)
                                if (running && token == generation.get() && depthEnabled) {
                                    lastDepthMs = depthResult.totalMs
                                    nextDepthAt = arrival + Freshness.depthInterval(lastDepthMs, severeThermal())
                                    val distances = ObjectDepth.fuse(frame,
                                        DepthFrame(frame.id, depth!!.width, depth!!.height, depthResult.depth!!))
                                    val visual = depthBitmap(depthResult.depth)
                                    runOnUiThread {
                                        if (running && token == generation.get() && !destroyed && depthEnabled) {
                                            val now = SystemClock.elapsedRealtime()
                                            depthStats.add(depthResult.totalMs)
                                            depthLatencyStats.add((now - arrival).toDouble())
                                            completedDepthFrames++
                                            acceptedDistanceUpdates += distanceCache.complete(request, distances, now)
                                            lastObjectDistances = distances
                                            lastObjectFrameAt = arrival
                                            if (Freshness.fresh(now, arrival, Freshness.DISTANCE_MAX_AGE_MS)) {
                                                clearDepth()
                                                lastDepthBitmap = visual
                                                lastDepthAt = arrival
                                                depthImage.setImageBitmap(visual)
                                            } else visual.recycle()
                                            overlay.invalidate()
                                        } else visual.recycle()
                                    }
                                }
                            }
                        } catch (error: Exception) { showError("Derinlik işlemi", error, token) }
                        finally { depthInput.recycle(); depthBusy.set(false) }
                    }
                } catch (error: Exception) {
                    copy?.recycle()
                    depthBusy.set(false)
                    throw error
                }
            }
        } catch (error: Exception) { showError("Görüntü işleme", error, token) }
        finally { upright?.recycle(); image.close() }
    }

    private fun depthBitmap(values: FloatArray): Bitmap {
        val pixels = IntArray(values.size)
        val hsv = floatArrayOf(0f, .9f, .95f)
        for (i in values.indices) {
            hsv[0] = 240 * (1 - (values[i] / 80).coerceIn(0f, 1f))
            pixels[i] = Color.HSVToColor(hsv)
        }
        return Bitmap.createBitmap(pixels, 252, 336, Bitmap.Config.ARGB_8888)
    }
    private fun clearDepth() {
        lastDepthAt = 0
        depthImage.setImageDrawable(null)
        lastDepthBitmap?.recycle()
        lastDepthBitmap = null
    }
    private fun thermalStatus(): Int = if (Build.VERSION.SDK_INT >= 29)
        (getSystemService(POWER_SERVICE) as PowerManager).currentThermalStatus else -1
    private fun severeThermal(): Boolean = Build.VERSION.SDK_INT >= 29 && thermalStatus() >= PowerManager.THERMAL_STATUS_SEVERE

    private val ticker = object : Runnable {
        override fun run() {
            if (destroyed) return
            if (running) {
                val now = SystemClock.elapsedRealtime()
                maximumThermalStatus = maxOf(maximumThermalStatus, thermalStatus())
                overlay.invalidate()
                if (!Freshness.fresh(now, lastDepthAt, Freshness.DISTANCE_MAX_AGE_MS)) clearDepth()
                val ys = yoloStats.snapshot()
                val ds = depthStats.snapshot()
                val ls = latencyStats.snapshot()
                val fps = completed * 1000.0 / (now - cameraStartedAt).coerceAtLeast(1)
                metrics.text = "${detectorKind.uppercase()}: ${format(ys["mean_ms"])} ms · ${"%.1f".format(fps)} analiz/sn\n" +
                    "Analiz → arayüz P95: ${format(ls["p95_ms"])} ms\n" +
                    "Derinlik: ${format(ds["mean_ms"])} ms\n" +
                    if (depthEnabled) {
                        val readings = distanceCache.readings(latestTrackedObjects.map { it.id }, now)
                        val estimated = readings.values.count { it.estimate.meters != null }
                        "$estimated / ${latestTrackedObjects.size} nesnede mesafe · ${"%.1f".format(completedDepthFrames * 1000.0 / (now - cameraStartedAt).coerceAtLeast(1))} mesafe karesi/sn"
                    } else "Mesafe kapalı · hızlı nesne tespiti"
                status.text = if (severeThermal()) "Telefon ısınıyor: derinlik daha seyrek çalışıyor." else
                    if (depthEnabled) "Canlı · Kutular hızlı, mesafeler gecikmeli güncellenir" else "Canlı · Hızlı nesne tespiti"
            }
            handler.postDelayed(this, 250)
        }
    }
    private fun format(value: Double?) = value?.let { "%.0f".format(it) } ?: "—"

    private fun stopCamera() {
        val wasRunning = running
        running = false
        if (wasRunning) cameraStoppedAt = SystemClock.elapsedRealtime()
        generation.incrementAndGet()
        camera?.unbindAll()
        distanceCache.clear()
        overlay.clear()
        clearDepth()
        startButton.text = "Kamerayı aç"
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (!benchmarking) status.text = "Kamera durduruldu."
        if (wasRunning && completed > 0) {
            try { saveReport(liveReport(), "live") }
            catch (error: Exception) { android.util.Log.e("GormeAsistani", "Rapor kaydedilemedi", error) }
        }
    }

    private fun benchmark() {
        if (!ready || benchmarking) return
        stopCamera()
        benchmarking = true
        enableControls()
        status.text = "Cihaz ölçülüyor; kamera kapalı. 3 ısınma + model başına 30 tekrar."
        yoloExecutor.execute {
            try {
                // Daha önce başlamış derinlik işi bitsin; ölçüm model işlemleriyle yarışmasın.
                depthExecutor.submit {}.get()
                val report = baseReport().put("benchmark_type", "isolated_inference_not_live_camera")
                val otherKind = if (detectorKind == "yoloe") "yolo" else "yoloe"
                MobileModel(this, otherKind, 2).use { other ->
                    report.put(otherKind, other.benchmark(30) { index ->
                        runOnUiThread { if (!destroyed) status.text = "$otherKind ölçülüyor · $index / 33" }
                    })
                }
                for ((name, model) in listOf(detectorKind to yolo!!, "depth" to depth!!)) {
                    if (destroyed) return@execute
                    report.put(name, model.benchmark(30) { index ->
                        runOnUiThread { if (!destroyed) status.text = "$name ölçülüyor · $index / 33" }
                    })
                }
                // Verify the actual Android bitmap preprocessing and same-frame object mapping.
                val sample = assets.open("sample.jpg").use { BitmapFactory.decodeStream(it) }
                try {
                    val detections = yolo!!.run(sample)
                    val depthOutput = depth!!.run(sample)
                    val objects = ObjectDepth.fuse(DetectionFrame(1, sample.width, sample.height, detections.boxes),
                        DepthFrame(1, depth!!.width, depth!!.height, depthOutput.depth!!))
                    check(detections.boxes.any { it.classId == 5 }) { "Örnek fotoğrafta otobüs bulunamadı" }
                    check(objects.any { it.estimate.meters != null }) { "Örnek nesnelere derinlik eşlenemedi" }
                    report.put("object_distance_smoke_test", JSONObject().put("passed", true)
                        .put("objects", distanceJson(objects)).put("ground_truth_accuracy_test", false))
                } finally { sample.recycle() }
                benchReport = report
                reportSelection = "benchmark"
                saveReport(report, "benchmark")
                runOnUiThread {
                    if (!destroyed) {
                        val ys = report.getJSONObject("yolo")
                        val es = report.getJSONObject("yoloe")
                        val ds = report.getJSONObject("depth")
                        metrics.text = "YOLO: ${format(ys.getDouble("mean_ms"))} ms · P95 ${format(ys.getDouble("p95_ms"))} ms\n" +
                            "YOLOE: ${format(es.getDouble("mean_ms"))} ms · P95 ${format(es.getDouble("p95_ms"))} ms\n" +
                            "Derinlik: ${format(ds.getDouble("mean_ms"))} ms · P95 ${format(ds.getDouble("p95_ms"))} ms\n" +
                            "Üç model ayrı ölçüldü. Kamera ve ön işleme dahil değil."
                        status.text = "Cihaz ölçümü ve sayısal model kontrolleri tamamlandı."
                    }
                }
            } catch (error: Exception) { showError("Cihaz ölçümü", error) }
            finally { benchmarking = false; runOnUiThread { if (!destroyed) enableControls() } }
        }
    }

    private fun baseReport() = JSONObject().put("manufacturer", Build.MANUFACTURER).put("model", Build.MODEL)
        .put("android_sdk", Build.VERSION.SDK_INT).put("app_version", "0.4.0").put("detector", detectorKind).put("detector_sha256", yolo?.manifest?.getJSONObject("models")?.getJSONObject(detectorKind)?.getString("sha256")).put("ort", "1.22.0")
        .put("provider", "CPUExecutionProvider").put("threads_per_model", 2).put("memory_pss_kb", Debug.getPss())
        .put("thermal_status", if (Build.VERSION.SDK_INT >= 29) (getSystemService(POWER_SERVICE) as PowerManager).currentThermalStatus else -1)

    private fun liveReport() = baseReport().put("benchmark_type", "live_camera_analysis")
        .put("yolo_processing", JSONObject(yoloStats.snapshot())).put("depth_processing", JSONObject(depthStats.snapshot()))
        .put("analyzer_arrival_to_ui", JSONObject(latencyStats.snapshot())).put("camera_bitmap_conversion", JSONObject(cameraConversion.snapshot()))
        .put("completed_frames", completed).put("displayed_fresh_results", displayed).put("depth_enabled", depthEnabled)
        .put("elapsed_ms", liveElapsedMs()).put("analyses_per_second", completed * 1000.0 / liveElapsedMs().coerceAtLeast(1))
        .put("maximum_thermal_status", maximumThermalStatus)
        .put("analysis_mode", if (depthEnabled) "async_depth_with_conservative_box_association" else "detector_only")
        .put("depth_arrival_to_ui", JSONObject(depthLatencyStats.snapshot()))
        .put("completed_depth_frames", completedDepthFrames).put("accepted_distance_updates", acceptedDistanceUpdates)
        .put("depth_updates_per_second", completedDepthFrames * 1000.0 / liveElapsedMs().coerceAtLeast(1))
        .put("distance_max_age_ms", Freshness.DISTANCE_MAX_AGE_MS)
        .put("association", "mutual_unique_class_iou_with_motion_rejection_not_visual_reidentification")
        .put("distance_method", "inner_40_percent_median_with_spread_rejection_not_segmentation")
        .put("last_object_frame_elapsed_realtime_ms", lastObjectFrameAt)
        .put("last_object_distances", distanceJson(lastObjectDistances))
        .put("note", "Ölçüm analiz callback girişinde başlar; sensör pozlama veya öncesindeki kamera gecikmesini içermez. Son 120 örnek; ilk çağrılar dahil.")

    private fun liveElapsedMs(): Long = if (cameraStartedAt == 0L) 0 else
        ((if (cameraStoppedAt > 0L) cameraStoppedAt else SystemClock.elapsedRealtime()) - cameraStartedAt).coerceAtLeast(0)

    private fun distanceJson(objects: List<ObjectDistance>) = org.json.JSONArray(objects.map { item ->
        JSONObject().put("label", item.box.label).put("class_id", item.box.classId)
            .put("box_xyxy", org.json.JSONArray(listOf(item.box.left, item.box.top, item.box.right, item.box.bottom)))
            .put("estimated_m", item.estimate.meters ?: JSONObject.NULL)
            .put("valid_samples", item.estimate.samples).put("iqr_m", item.estimate.iqr ?: JSONObject.NULL)
            .put("status", item.estimate.reason)
    })

    private fun saveReport(report: JSONObject, name: String): File {
        val folder = File(getExternalFilesDir(null), "reports").apply { mkdirs() }
        return File(folder, "$name-${System.currentTimeMillis()}.json").apply { writeText(report.toString(2)) }
    }
    private fun shareReport() {
        val report = if (reportSelection == "live" && completed > 0) liveReport() else
            benchReport ?: baseReport().put("status", "Henüz ölçüm yok")
        saveReport(report, "shared")
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, report.toString(2)) }, "Ölçüm raporunu paylaş"))
    }
    private fun showError(prefix: String, error: Exception, token: Int? = null) {
        android.util.Log.e("GormeAsistani", prefix, error)
        runOnUiThread {
            if (!destroyed && (token == null || token == generation.get())) {
                if (running) stopCamera()
                status.text = "$prefix: ${error.message}"
            }
        }
    }
    override fun onStop() {
        if (::startButton.isInitialized) stopCamera()
        super.onStop()
    }
    override fun onDestroy() {
        destroyed = true
        running = false
        generation.incrementAndGet()
        handler.removeCallbacksAndMessages(null)
        // Oturumlar kendi executor'larında, başlamış çıkarımların ardından kapanır.
        yoloExecutor.execute {
            depthExecutor.submit { depth?.close() }.get()
            yolo?.close()
            depthExecutor.shutdown()
        }
        yoloExecutor.shutdown()
        super.onDestroy()
    }
}
