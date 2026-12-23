package com.gormeasistani.robotics

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.gormeasistani.BuildConfig
import com.gormeasistani.R
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/** Bağımsız debug ekranı; AppContainer veya Guidance akışına erişmez. */
class RoboticsLiveActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()
    private val cameraFrameAt = AtomicLong()
    private lateinit var live: RoboticsLiveClient
    private lateinit var preview: PreviewView
    private var camera: ProcessCameraProvider? = null
    private var generation = 0L
    private var apiKey by mutableStateOf("")
    private var consent by mutableStateOf(false)
    private var active by mutableStateOf(false)
    private var status by mutableStateOf("")
    private var answer by mutableStateOf("")
    private var metrics by mutableStateOf("")
    private var exportStatus by mutableStateOf("")
    private val samples = mutableListOf<LiveTurnGate.Timing>()
    private val diagnostics = mutableListOf<JSONObject>()
    private var completed = 0
    private var emptyAnswers = 0
    private var errors = 0
    private var lastErrorCode: Int? = null
    private var sessionStartedAt = 0L
    private var exportSnapshot = ""

    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) start() else status = getString(R.string.robotics_camera_permission)
    }
    private val export = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            exportStatus = try {
                check(exportSnapshot.isNotBlank())
                checkNotNull(contentResolver.openOutputStream(uri, "wt")).bufferedWriter().use { it.write(exportSnapshot) }
                getString(R.string.robotics_export_ok)
            } catch (_: Exception) { getString(R.string.robotics_export_failed) }
        }
        exportSnapshot = ""
    }
    private val cameraWatchdog = object : Runnable {
        override fun run() {
            if (!active) return
            if (SystemClock.elapsedRealtime() - cameraFrameAt.get() >= 5_000) {
                failure(R.string.robotics_camera_lost)
            } else handler.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        status = getString(R.string.robotics_idle)
        live = RoboticsLiveClient(
            getString(R.string.robotics_system_instruction), getString(R.string.robotics_frame_prompt),
            onStatus = { resource, code ->
                when (resource) {
                    R.string.robotics_connecting, R.string.robotics_ready, R.string.robotics_waiting -> {
                        status = getString(resource)
                    }
                    else -> failure(resource, code)
                }
            },
            onResult = { result, timing, diagnostic ->
                if (active) {
                    completed++
                    if (result.isBlank()) emptyAnswers++
                    samples.add(timing)
                    diagnostics.add(diagnostic)
                    if (samples.size > 200) { samples.removeAt(0); diagnostics.removeAt(0) }
                    answer = result.ifBlank { getString(R.string.robotics_empty) }
                    val sorted = samples.map { it.completeMs }.sorted()
                    val p95 = sorted[(kotlin.math.ceil(sorted.size * 0.95).toInt() - 1).coerceAtLeast(0)]
                    metrics = getString(R.string.robotics_metrics, completed,
                        timing.firstTextMs?.toString() ?: getString(R.string.robotics_unavailable), timing.completeMs, p95, samples.size)
                }
            },
        )
        preview = PreviewView(this).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE }
        setContent {
            MaterialTheme {
                Scaffold { padding ->
                    Column(
                        Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(stringResource(R.string.robotics_title), style = MaterialTheme.typography.headlineSmall)
                        Text(RoboticsLiveClient.MODEL)
                        Text(stringResource(R.string.robotics_explanation))
                        OutlinedTextField(
                            value = apiKey, onValueChange = { apiKey = it }, enabled = !active,
                            label = { Text(stringResource(R.string.robotics_api_key)) },
                            singleLine = true, visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
                            value = consent, enabled = !active, role = Role.Checkbox,
                            onValueChange = { consent = it },
                        )) {
                            Checkbox(checked = consent, onCheckedChange = null, enabled = !active)
                            Text(stringResource(R.string.robotics_consent))
                        }
                        Button(
                            onClick = {
                                if (active) {
                                    stop(); status = getString(R.string.robotics_stopped)
                                } else if (ContextCompat.checkSelfPermission(this@RoboticsLiveActivity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) start()
                                else permission.launch(Manifest.permission.CAMERA)
                            },
                            enabled = active || (consent && apiKey.isNotBlank()),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
                        ) { Text(stringResource(if (active) R.string.robotics_stop else R.string.robotics_start)) }
                        Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        AndroidView(factory = { preview }, modifier = Modifier.fillMaxWidth().height(220.dp))
                        Text(stringResource(R.string.robotics_result_label), style = MaterialTheme.typography.titleMedium)
                        Text(answer.ifBlank { stringResource(R.string.robotics_no_result) },
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                        if (metrics.isNotBlank()) Text(metrics)
                        Button(
                            enabled = !active && (completed > 0 || errors > 0),
                            onClick = {
                                exportSnapshot = report()
                                export.launch("robotics-live-${System.currentTimeMillis()}.json")
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) { Text(stringResource(R.string.robotics_export)) }
                        if (exportStatus.isNotBlank()) Text(exportStatus)
                    }
                }
            }
        }
    }

    private fun start() {
        if (active || !consent || apiKey.isBlank()) return
        val key = apiKey.trim()
        apiKey = ""
        active = true
        val current = ++generation
        answer = ""; metrics = ""; exportStatus = ""
        samples.clear(); diagnostics.clear(); completed = 0; emptyAnswers = 0; errors = 0; lastErrorCode = null
        sessionStartedAt = System.currentTimeMillis()
        cameraFrameAt.set(SystemClock.elapsedRealtime())
        handler.postDelayed(cameraWatchdog, 500)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        status = getString(R.string.robotics_camera_starting)
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (!active || generation != current) return@addListener
            try {
                camera = future.get()
                val cameraPreview = Preview.Builder().build().also { it.setSurfaceProvider(preview.surfaceProvider) }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888).build()
                var lastConvertedAt = 0L
                analysis.setAnalyzer(executor) { image ->
                    val arrivedAt = SystemClock.elapsedRealtime()
                    cameraFrameAt.set(arrivedAt)
                    try {
                        // Tek iş parçacığı; eski kareler biriktirilmez.
                        if (arrivedAt - lastConvertedAt >= 1_000) {
                            lastConvertedAt = arrivedAt
                            val jpeg = jpeg(image)
                            handler.post {
                                if (active && generation == current && live.canSend() &&
                                    SystemClock.elapsedRealtime() - arrivedAt < 1_500) live.sendFrame(jpeg, arrivedAt)
                            }
                        }
                    } catch (_: Exception) {
                        handler.post { if (active && generation == current) failure(R.string.robotics_camera_failed) }
                    } finally { image.close() }
                }
                camera?.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, cameraPreview, analysis)
                live.connect(key)
            } catch (_: Exception) { failure(R.string.robotics_camera_failed) }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun jpeg(image: ImageProxy): ByteArray {
        val bitmaps = mutableListOf<Bitmap>()
        try {
            val source = image.toBitmap().also { bitmaps.add(it) }
            val upright = Bitmap.createBitmap(source, 0, 0, source.width, source.height,
                Matrix().apply { postRotate(image.imageInfo.rotationDegrees.toFloat()) }, true).also { bitmaps.add(it) }
            val scale = minOf(1f, 640f / maxOf(upright.width, upright.height))
            val small = Bitmap.createScaledBitmap(upright, (upright.width * scale).toInt().coerceAtLeast(1),
                (upright.height * scale).toInt().coerceAtLeast(1), true).also { bitmaps.add(it) }
            return ByteArrayOutputStream().use { output ->
                check(small.compress(Bitmap.CompressFormat.JPEG, 75, output))
                output.toByteArray()
            }
        } finally { bitmaps.distinct().forEach { it.recycle() } }
    }

    private fun failure(resource: Int, code: Int? = null) {
        errors++
        lastErrorCode = code
        stop()
        status = getString(resource) + (code?.let { getString(R.string.robotics_error_code, it) } ?: "")
    }

    private fun stop() {
        active = false
        generation++
        handler.removeCallbacks(cameraWatchdog)
        live.disconnect()
        camera?.unbindAll()
        answer = ""
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun report(): String = JSONObject()
        .put("schemaVersion", 2).put("inputMode", "client_content_image_and_prompt")
        .put("model", RoboticsLiveClient.MODEL)
        .put("sourceCommit", BuildConfig.SOURCE_COMMIT).put("sourceDirty", BuildConfig.SOURCE_DIRTY)
        .put("device", "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
        .put("sessionStartedAtEpochMs", sessionStartedAt)
        .put("completedTurns", completed).put("emptyAnswers", emptyAnswers).put("errors", errors)
        .put("lastErrorCode", lastErrorCode ?: JSONObject.NULL)
        .put("measurement", "analysis_callback_to_first_text_and_turn_complete; no_audio_latency")
        .put("sampleWindow", 200).put("falseSafeRateMeasured", false)
        .put("samples", JSONArray().also { rows -> samples.forEachIndexed { index, timing -> rows.put(JSONObject()
            .put("firstTextMs", timing.firstTextMs ?: JSONObject.NULL).put("completeMs", timing.completeMs)
            .put("diagnostics", diagnostics[index])) } })
        .toString(2)

    override fun onStop() {
        if (active) { stop(); status = getString(R.string.robotics_stopped) }
        apiKey = ""
        super.onStop()
    }

    override fun onDestroy() {
        stop()
        live.destroy()
        executor.shutdown()
        super.onDestroy()
    }
}
