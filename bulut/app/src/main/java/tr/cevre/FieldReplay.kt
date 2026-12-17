package tr.cevre

import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Replaces only the camera source. The walking prompt, expiry rules and TTS are shared. */
internal class FieldReplay(private val host: ComponentActivity) {
    private val stateKey = "fieldReplayPicker"
    private val restored = host.savedStateRegistry.consumeRestoredStateForKey(stateKey)
    private var pendingModel = Model.entries.firstOrNull { it.id == restored?.getString("model") }
    private var pendingInterval = restored?.getLong("interval") ?: 0L
    private val picker = host.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val model = pendingModel
        pendingModel = null
        if (uri != null && model != null && !host.isFinishing && !host.isDestroyed) {
            play(uri, model, pendingInterval, sample = false)
        }
    }

    init {
        host.savedStateRegistry.registerSavedStateProvider(stateKey) {
            Bundle().apply {
                putString("model", pendingModel?.id)
                putLong("interval", pendingInterval)
            }
        }
    }

    fun show(model: Model, intervalMs: Long) {
        val interval = host.modelRpm(model)?.takeIf { rpmGap(it) > intervalMs }?.let(::rpmText)
            ?: if (intervalMs == 0L) "En hızlı" else "${intervalMs / 1000} saniye"
        AlertDialog.Builder(host).setTitle("Videoyla yolculuk denemesi")
            .setMessage("${model.title} · $interval\n\nVideo kareleri Google’a gönderilir. " +
                "Video sessiz oynar. Son yanıt ekranda kalır, yeni ve önemli bulgular seslendirilir. " +
                "Geçici kota beklemesinde video duraklar ve otomatik devam eder.")
            .setPositiveButton("Örneği oynat") { _, _ ->
                val uri = Uri.parse("android.resource://${host.packageName}/${R.raw.oda_deneyi}")
                play(uri, model, intervalMs, sample = true)
            }
            .setNeutralButton("Video seç") { _, _ ->
                pendingModel = model
                pendingInterval = intervalMs
                try {
                    picker.launch(arrayOf("video/*"))
                } catch (_: ActivityNotFoundException) {
                    pendingModel = null
                    Toast.makeText(host, "Video seçici açılamadı.", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Vazgeç", null).show()
    }

    private fun play(uri: Uri, model: Model, interval: Long, sample: Boolean) {
        if (JourneyService.state.value.active) {
            Toast.makeText(host, "Önce açık yolculuğu bitirin.", Toast.LENGTH_LONG).show()
            return
        }
        Preview(host, uri, model, interval, sample).show()
    }
}

private class Preview(
    private val host: ComponentActivity,
    private val uri: Uri,
    private val model: Model,
    private val interval: Long,
    private val sample: Boolean
) : TextureView.SurfaceTextureListener, DefaultLifecycleObserver {
    private fun dp(value: Int) = (host.resources.displayMetrics.density * value).roundToInt()
    private val texture = TextureView(host).apply {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        surfaceTextureListener = this@Preview
    }
    private val viewport = FrameLayout(host).apply { addView(texture) }
    private val status = TextView(host).apply { textSize = 17f; text = "Video hazırlanıyor." }
    private val quotaPause = TextView(host).apply {
        textSize = 17f
        text = "Video duraklatıldı. Bekleme bitince devam edecek."
        visibility = View.GONE
    }
    private val lastResult = TextView(host).apply { textSize = 19f; visibility = View.GONE }
    private val spoken = TextView(host).apply { textSize = 17f; visibility = View.GONE }
    private val mark = Button(host).apply {
        text = "Bu anı işaretle"
        isAllCaps = false
        minHeight = dp(52)
        isEnabled = false
    }
    private val panel = LinearLayout(host).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(8), dp(16), dp(12))
        addView(viewport, LinearLayout.LayoutParams(-1, dp(200)))
        addView(status)
        addView(quotaPause)
        addView(lastResult)
        addView(spoken)
        addView(mark)
    }
    private val dialog = AlertDialog.Builder(host).setTitle(model.title)
        .setView(ScrollView(host).apply { addView(panel) })
        .setNegativeButton("Bitir", null).create()
    private val player = MediaPlayer()
    private var surface: Surface? = null
    private var prepare: Job? = null
    private var monitor: Job? = null
    private var terminalAudio: Job? = null
    private var field: FieldLog? = null
    private lateinit var audio: JourneyAudio
    private lateinit var cloud: JourneyCloud
    private var closed = false
    private var quotaWait = false
    private var lastSample = 0L
    private var lastPosition = -1
    private var sampleWidth = 0
    private var sampleHeight = 0
    private var frames = 0
    private val script = ArrayDeque(listOf(4000 to "minder", 11000 to "terlik"))

    fun show() {
        player.setOnPreparedListener {
            if (!closed) {
                try {
                    begin()
                } catch (_: RuntimeException) {
                    finish("START_ERROR", "Video denemesi başlatılamadı.")
                }
            }
        }
        player.setOnCompletionListener { finish("COMPLETED", "Video tamamlandı.") }
        player.setOnErrorListener { _, _, _ ->
            finish("VIDEO_ERROR", "Video oynatılamadı.")
            true
        }
        mark.setOnClickListener {
            val at = clock()
            val position = runCatching { player.currentPosition }.getOrDefault(lastPosition)
            field?.event("mark", null, at, "videoMs" to position)
            mark.text = "İşaretlendi · ${position / 1000} sn"
        }
        dialog.setOnDismissListener {
            finish("STOPPED")
            terminalAudio?.cancel()
            host.lifecycle.removeObserver(this)
        }
        host.lifecycle.addObserver(this)
        dialog.show()
        dialog.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onStop(owner: LifecycleOwner) {
        finish("BACKGROUND")
        terminalAudio?.cancel()
        dialog.dismiss()
    }

    override fun onSurfaceTextureAvailable(t: SurfaceTexture, width: Int, height: Int) {
        if (closed || surface != null) return
        surface = Surface(t)
        player.setSurface(surface)
        player.setVolume(0f, 0f)
        prepare = host.lifecycleScope.launch(Dispatchers.IO) {
            try {
                requireNotNull(host.contentResolver.openAssetFileDescriptor(uri, "r")).use { input ->
                    withContext(Dispatchers.Main) {
                        if (closed) return@withContext
                        if (input.declaredLength < 0) player.setDataSource(input.fileDescriptor)
                        else player.setDataSource(input.fileDescriptor, input.startOffset, input.declaredLength)
                        player.prepareAsync()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                withContext(Dispatchers.Main) { finish("OPEN_ERROR", "Video açılamadı.") }
            }
        }
    }

    private fun begin() {
        val width = player.videoWidth
        val height = player.videoHeight
        if (width <= 0 || height <= 0) {
            finish("NO_VIDEO", "Bu dosyada oynatılabilir görüntü yok.")
            return
        }
        val sampleScale = minOf(1f, 480f / maxOf(width, height))
        sampleWidth = (width * sampleScale).roundToInt().coerceAtLeast(1)
        sampleHeight = (height * sampleScale).roundToInt().coerceAtLeast(1)
        val scale = minOf(viewport.width.toFloat() / width, viewport.height.toFloat() / height)
        texture.layoutParams = FrameLayout.LayoutParams(
            (width * scale).roundToInt().coerceAtLeast(1),
            (height * scale).roundToInt().coerceAtLeast(1), Gravity.CENTER)
        val log = FieldLog(host, model.id, interval, transit = false, source = if (sample) "sample" else "video")
        field = log
        audio = JourneyAudio(host, log, { base, now, limit -> cloud.rejection(base, now, limit) }) {
            if (!closed) {
                spoken.text = "Son bildirim · $it"
                spoken.visibility = View.VISIBLE
            }
        }
        cloud = JourneyCloud(host, model, interval, log, { status.text = it }, audio::submit, { text, terminal ->
            if (terminal) finish("CLOUD_ERROR", text)
            else audio.system(text, important = text.contains("kota", ignoreCase = true))
        }, onResult = { text ->
            lastResult.text = text
            lastResult.visibility = View.VISIBLE
        }, onRetryWait = ::waitForQuota)
        log.event("video_start", null, clock(), "durationMs" to player.duration)
        status.text = "İlk iki kare bekleniyor."
        mark.isEnabled = true
        player.start()
        cloud.start()
        monitor = host.lifecycleScope.launch {
            while (!closed) {
                audio.check()
                if (!quotaWait) cloud.checkHealth(clock())
                delay(500)
            }
        }
    }

    private fun waitForQuota(waiting: Boolean) {
        if (closed || quotaWait == waiting) return
        try {
            if (waiting) player.pause() else player.start()
            quotaWait = waiting
            quotaPause.visibility = if (waiting) View.VISIBLE else View.GONE
            field?.event(if (waiting) "paused" else "resumed", null, clock(),
                "reason" to "QUOTA", "videoMs" to player.currentPosition)
        } catch (_: IllegalStateException) {
            finish("VIDEO_ERROR", "Video oynatılamadı.")
        }
    }

    override fun onSurfaceTextureUpdated(t: SurfaceTexture) {
        val log = field ?: return
        if (closed || quotaWait) return
        val now = clock()
        val needFrame = now - lastSample >= WALK_SAMPLE_MS
        if (!needFrame && (!sample || script.isEmpty())) return
        try {
            val position = player.currentPosition
            while (sample && script.isNotEmpty() && position >= script.first().first) {
                val (onset, name) = script.removeFirst()
                log.event("scripted", null, now, "videoMs" to onset, "text" to "Örnek olay · $name")
            }
            if (!needFrame || position <= lastPosition) return
            val bitmap = texture.getBitmap(sampleWidth, sampleHeight) ?: return
            lastSample = now
            lastPosition = position
            try {
                val dark = isDark(bitmap)
                frames++
                log.event("video_frame", null, now, "videoMs" to position, "frames" to frames,
                    "stage" to if (dark) "DARK" else "OK")
                cloud.offer(bitmap, 0, TravelView(), now, dark)
                audio.check()
            } finally {
                bitmap.recycle()
            }
        } catch (_: RuntimeException) {
            finish("FRAME_ERROR", "Video karesi işlenemedi.")
        }
    }

    private fun isDark(bitmap: Bitmap): Boolean {
        var sum = 0
        for (row in 1..6) for (column in 1..6) {
            val rgb = bitmap.getPixel(column * bitmap.width / 7, row * bitmap.height / 7)
            sum += ((rgb shr 16 and 255) * 77 + (rgb shr 8 and 255) * 150 + (rgb and 255) * 29) / 256
        }
        return sum / 36 < 20
    }

    override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean {
        finish("SURFACE_LOST")
        return true
    }

    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, width: Int, height: Int) = Unit

    private fun finish(reason: String, message: String? = null) {
        if (closed) return
        closed = true
        prepare?.cancel()
        monitor?.cancel()
        player.release()
        surface?.release()
        if (::cloud.isInitialized) cloud.close()
        // No more frames or requests. Finish a sentence already in progress, or report the error.
        if (::audio.isInitialized) {
            if (reason == "COMPLETED") audio.finishPlayback()
            if (reason == "CLOUD_ERROR" && message != null) {
                audio.clear("TERMINAL")
                audio.system(message, important = message.contains("kota", ignoreCase = true))
            }
        }
        if (::audio.isInitialized && !audio.idle && (reason == "COMPLETED" || reason == "CLOUD_ERROR")) {
            terminalAudio = host.lifecycleScope.launch {
                try {
                    audio.awaitIdle()
                } finally {
                    audio.close()
                    field?.finish(reason)
                }
            }
        } else {
            if (::audio.isInitialized) audio.close()
            field?.finish(reason)
        }
        mark.visibility = View.GONE
        quotaPause.visibility = View.GONE
        dialog.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (message != null) {
            if (terminalAudio == null || !audio.ready) status.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            status.text = when {
                field == null || !::cloud.isInitialized -> message
                field?.failed == true -> "$message Deneme kaydı yazılamadı."
                field?.truncated == true -> "$message Kayıt boyutu doldu. İlk bölüm Deneme kayıtları’nda."
                else -> "$message\n${cloud.summary}\nAyrıntılar için Deneme kayıtları’nı açın."
            }
            dialog.getButton(AlertDialog.BUTTON_NEGATIVE)?.text = "Kapat"
        }
    }
}
