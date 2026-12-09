package tr.cevre

import android.Manifest
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraCharacteristics
import android.media.*
import android.os.*
import android.util.Log
import android.util.Size
import android.view.OrientationEventListener
import android.view.Surface
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.Executors
import kotlin.math.atan

internal data class JourneyState(val active: Boolean = false, val ready: Boolean = false,
    val paused: Boolean = false, val message: String = "", val audio: String = "",
    val cloud: String = "", val review: String = "")

class JourneyService : Service(), LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry
    override fun onBind(intent: Intent?): IBinder? = null
    companion object {
        internal val state = MutableStateFlow(JourneyState())
        const val START = "tr.cevre.journey.START"
        const val STOP = "tr.cevre.journey.STOP"
        const val TOGGLE = "tr.cevre.journey.TOGGLE"
        private const val CHANNEL = "journey-camera"
        private const val ID = 260
    }

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private lateinit var heading: JourneyHeading
    private lateinit var voice: Voice
    private lateinit var focus: AudioFocusRequest
    private var provider: ProcessCameraProvider? = null
    private var stream: ImageAnalysis? = null
    private var orientation: OrientationEventListener? = null
    @Volatile private var ending = false
    @Volatile private var paused = false
    @Volatile private var pauseVersion = 0
    @Volatile private var portraitFov = 48.0
    @Volatile private var landscapeFov = 64.0
    private var lastSample = -1000L
    private var frames = 0
    private var notices = 0
    private var spoken = 0
    private var totalMs = 0L
    private var lastGood = 0L
    private var lastLog = 0L
    private var warningSince = 0L
    private var pendingWarning = ""
    private var arrivedAtFrame = false
    private var seq = 0
    private var isStarted = false
    private var speakingId = 0
    private var noticeVersion = 0
    @Volatile private var cloud: JourneyCloud? = null
    private var cloudStatus = ""
    private var activeSpeech = false
    private var cloudSpeech: WalkStamp? = null
    private var nextComment = 0

    override fun onCreate() {
        super.onCreate()
        registry.currentState = Lifecycle.State.CREATED
        heading = JourneyHeading(this)
        val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attributes).setOnAudioFocusChangeListener { change ->
                if (change < 0) voice.stop()
            }.build()
        voice = Voice(this, { n, _, _ ->
            if (n.id == speakingId) {
                activeSpeech = false
                cloudSpeech = null
                audio.abandonAudioFocusRequest(focus)
            }
        }, { _, _ -> spoken++ })
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Yolculuk kamerası", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            START -> if (!isStarted && !ending) begin(intent)
            TOGGLE -> if (isStarted && !ending && state.value.ready) {
                paused = !paused
                pauseVersion++
                nextComment++
                cloud?.toggle(!paused)
                voice.stop()
                val message = if (paused) "Çevre uyarıları duraklatıldı." else "Çevre uyarıları açık."
                update(message)
                announce(message, clock())
            } else if (!isStarted) stopSelf()
            else -> finishJourney("Yolculuk sona erdi.")
        }
        return START_NOT_STICKY
    }

    private fun command(action: String, id: Int) = PendingIntent.getService(this, id,
        Intent(this, JourneyService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, JourneyActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL).setContentTitle("Çevre Asistanı · Yolculuk")
            .setContentText(text).setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentIntent(open).setOnlyAlertOnce(true).setOngoing(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(Notification.Action.Builder(null, if (paused) "Uyarıları sürdür" else "Uyarıları duraklat", command(TOGGLE, 1)).build())
            .addAction(Notification.Action.Builder(null, "Bitir", command(STOP, 2)).build()).build()
    }
    private fun begin(intent: Intent) {
        val fine = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        try {
            val cameraType = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0
            val locationType = if (fine && Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
            val type = cameraType or locationType
            ServiceCompat.startForeground(this, ID, notification("Kamera hazırlanıyor"), type)
            isStarted = true
            registry.currentState = Lifecycle.State.STARTED
            state.value = JourneyState(active = true, message = "Kamera hazırlanıyor.")
            val model = Model.entries.first { it.id == intent.getStringExtra("model") }
            val intervalMs = intent.getIntExtra("intervalSeconds", 0).coerceIn(0, 30) * 1000L
            cloud = JourneyCloud(this, model, intervalMs, { text ->
                if (!ending) {
                    cloudStatus = text
                    state.value = state.value.copy(cloud = text)
                }
            }, ::comment, ::outage)
            cloud?.start()
            heading.start(fine)
            lastGood = clock()
            main.postDelayed(watchdog, 1500)
            attachCamera()
        } catch (e: Exception) { fail("Kamera hizmeti başlatılamadı. Kamera iznini kontrol edin.", e) }
    }

    @androidx.annotation.OptIn(ExperimentalCamera2Interop::class)
    private fun attachCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            if (ending) return@addListener
            try {
                val p = future.get()
                provider = p
                val analysis = ImageAnalysis.Builder().setTargetRotation(Surface.ROTATION_0)
                    .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(
                        Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build())
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                stream = analysis
                val camera = p.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, analysis)
                val info = Camera2CameraInfo.from(camera.cameraInfo)
                val sensor = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
                val lens = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull()
                if (sensor != null && lens != null && lens > 0) {
                    portraitFov = Math.toDegrees(2 * atan(sensor.height / (2.0 * lens)))
                    landscapeFov = Math.toDegrees(2 * atan(sensor.width / (2.0 * lens)))
                }
                orientation = object : OrientationEventListener(this) {
                    override fun onOrientationChanged(degrees: Int) {
                        if (degrees == ORIENTATION_UNKNOWN) return
                        val rotation = when (degrees) {
                            in 45..134 -> Surface.ROTATION_270
                            in 135..224 -> Surface.ROTATION_180
                            in 225..314 -> Surface.ROTATION_90
                            else -> Surface.ROTATION_0
                        }
                        if (analysis.targetRotation != rotation) analysis.targetRotation = rotation
                    }
                }.also { it.enable() }
                analysis.setAnalyzer(worker, ::process)
            } catch (e: Exception) { fail("Arka kamera açılamadı.", e) }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun process(image: ImageProxy) {
        try {
            val at = clock()
            if (ending || at - lastSample < 800) return
            lastSample = at
            val version = pauseVersion
            if (paused) {
                main.post { lastGood = at }
                return
            }
            val angle = image.imageInfo.rotationDegrees
            val portrait = if (angle % 180 == 0) image.height > image.width else image.width > image.height
            val view = heading.view(at, if (portrait) portraitFov else landscapeFov)
            val y = image.planes.first()
            val buffer = y.buffer
            var sum = 0
            for (row in 1..6) for (col in 1..6) {
                val index = (row * image.height / 7) * y.rowStride + (col * image.width / 7) * y.pixelStride
                sum += buffer.get(index).toInt() and 255
            }
            val dark = sum / 36 < 20
            val raw = image.toBitmap()
            try {
                if (version == pauseVersion && !ending) cloud?.offer(raw, angle, view, at, dark)
            } finally { raw.recycle() }
            val ms = clock() - at
            val warning = when {
                dark -> "Kamera görüntüsü çok karanlık."
                view.riding -> "Araç hızında hareket algılandı. Çevre uyarıları beklemede."
                view.axis == null -> "Kamera yürüyüş yönüne bakmıyor."
                else -> ""
            }
            main.post {
                if (ending || version != pauseVersion) return@post
                lastGood = at
                frames++
                totalMs += ms
                cloudSpeech?.let { if (cloud?.current(it, clock(), 14_000) != true) voice.stop() }
                if (!arrivedAtFrame) {
                    arrivedAtFrame = true
                    update("Kamera açık.")
                }
                if (pendingWarning != warning) { pendingWarning = warning; warningSince = at }
                if (warning.isNotEmpty() && at - warningSince >= 2200 && state.value.message != warning) {
                    update(warning)
                    announce(warning, at)
                } else if (warning.isEmpty() && state.value.message != "Kamera açık.") {
                    update("Kamera açık.")
                }
                if (at - lastLog >= 5000) {
                    lastLog = at
                    Log.i("CevreYol", "frames=$frames meanMs=${totalMs / frames} alerts=$notices spoken=$spoken")
                    persistSummary()
                }
            }
        } catch (e: Exception) { fail("Kamera görüntüsü işlenemedi.", e) }
        finally { image.close() }
    }

    private fun update(message: String) {
        state.value = JourneyState(true, arrivedAtFrame, paused, message, voice.status, cloudStatus)
        notifications.notify(ID, notification(message))
    }
    private fun outage(message: String, terminal: Boolean) {
        if (ending) return
        if (!terminal) {
            announce(message, clock())
            return
        }
        nextComment++
        paused = true
        pauseVersion++
        state.value = state.value.copy(ready = false, message = message)
        announce(message, clock())
        main.postDelayed({ if (!ending) finishJourney(message) }, 5000)
    }
    private fun comment(text: String, base: WalkStamp) {
        val number = ++nextComment
        fun deliver() {
            val age = clock() - base.at
            if (number != nextComment || ending || paused || age > 10_000) return
            if (cloud?.current(base, clock()) != true) return
            if (activeSpeech || audio.isMusicActive) {
                main.postDelayed(::deliver, 300)
                return
            }
            notices++
            announce(text, clock(), base)
        }
        deliver()
    }
    private fun announce(text: String, time: Long, base: WalkStamp? = null) {
        val version = ++noticeVersion
        notifications.notify(ID, notification(text))
        main.postDelayed({
            if (!ending && version == noticeVersion) notifications.notify(ID, notification(state.value.message))
        }, 3500)
        getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(160, VibrationEffect.DEFAULT_AMPLITUDE))
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        speakingId = ++seq
        activeSpeech = true
        cloudSpeech = base
        voice.speak(text, Notice(text, time, speakingId, 1800))
    }
    private val watchdog = object : Runnable {
        override fun run() {
            if (ending) return
            val age = clock() - lastGood
            if (age > 20000) { finishJourney("Kameradan görüntü gelmiyor. Çevre algılama durdu."); return }
            if (age > 3500 && arrivedAtFrame && state.value.message != "Kamera görüntüsü kesildi.") {
                update("Kamera görüntüsü kesildi.")
                announce("Kamera görüntüsü kesildi.", clock())
            }
            if (state.value.audio != voice.status) state.value = state.value.copy(audio = voice.status)
            main.postDelayed(this, 1200)
        }
    }
    private fun fail(message: String, cause: Throwable) {
        Log.w("CevreYol", "$message ${cause.javaClass.simpleName}")
        main.post { if (!ending) finishJourney(message) }
    }
    private fun persistSummary() {
        val summary = "$frames kare işlendi · $notices uyarı · $spoken ses başlangıcı" +
            (if (frames > 0) " · ortalama ${totalMs / frames} ms/kare" else "") +
            (cloud?.let { "\n${it.summary}" } ?: "")
        getSharedPreferences("journey", MODE_PRIVATE).edit().putString("summary", summary).apply()
    }
    private fun finishJourney(message: String) {
        if (ending) return
        ending = true
        cloud?.close()
        persistSummary()
        state.value = JourneyState(message = message, review = cloud?.report.orEmpty())
        if (isStarted && message != "Yolculuk sona erdi.") {
            getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 200, 150, 400), -1))
            val n = notification(message)
            val ended = Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_dialog_alert)
                .setContentTitle("Çevre algılama durdu").setContentText(message).setContentIntent(n.contentIntent)
                .setAutoCancel(true).build()
            notifications.notify(ID + 1, ended)
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }
    override fun onDestroy() {
        ending = true
        cloud?.close()
        main.removeCallbacksAndMessages(null)
        orientation?.disable()
        heading.close()
        stream?.clearAnalyzer()
        stream?.let { provider?.unbind(it) }
        registry.currentState = Lifecycle.State.DESTROYED
        worker.shutdown()
        voice.close()
        audio.abandonAudioFocusRequest(focus)
        if (isStarted) persistSummary()
        if (state.value.active) state.value = JourneyState(message = "Çevre algılama durdu.", review = cloud?.report.orEmpty())
        super.onDestroy()
    }
}
