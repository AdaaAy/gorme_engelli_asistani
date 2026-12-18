package tr.cevre

import android.Manifest
import android.app.*
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraCharacteristics
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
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
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.Executors
import kotlin.math.atan

internal data class WalkVisual(val base: WalkStamp, val frame: WalkFrame, val scene: Scene)

internal data class JourneyState(val active: Boolean = false, val ready: Boolean = false,
    val paused: Boolean = false, val message: String = "", val audio: String = "",
    val cloud: String = "", val review: String = "", val audioReady: Boolean = false,
    val frame: WalkFrame? = null, val visual: WalkVisual? = null,
    val cameraLost: Boolean = false, val cameraWarning: String = "", val delayNotice: String = "",
    val freeWalk: Boolean = false)

internal fun JourneyState.changeAnalysis(action: String): JourneyState {
    if (!active || !ready) return this
    val pause = when (action) {
        JourneyService.PAUSE -> true
        JourneyService.RESUME -> false
        else -> return this
    }
    if (paused == pause) return this
    return copy(paused = pause, frame = null, visual = null, cameraLost = false,
        cameraWarning = "", delayNotice = "")
}

class JourneyService : Service(), LifecycleOwner {
    private val registry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = registry
    override fun onBind(intent: Intent?): IBinder? = null
    companion object {
        internal val state = MutableStateFlow(JourneyState())
        internal val routeState = MutableStateFlow(RouteView())
        const val ROUTE_RETRY = "tr.cevre.journey.ROUTE_RETRY"
        const val FREE_WALK = "freeWalk"
        const val START = "tr.cevre.journey.START"
        const val STOP = "tr.cevre.journey.STOP"
        const val PAUSE = "tr.cevre.journey.PAUSE"
        const val RESUME = "tr.cevre.journey.RESUME"
        const val MARK = "tr.cevre.journey.MARK"
        private const val CHANNEL = "journey-camera"
        private const val ID = 260
    }

    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }
    private lateinit var heading: JourneyHeading
    private var narration: JourneyAudio? = null
    private var field: FieldLog? = null
    private var lastCameraState = ""
    private var terminal = false
    private var logWarning = false
    private var sensorTime = false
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
    private var totalMs = 0L
    private var lastGood = 0L
    private var lastLog = 0L
    private var warningSince = 0L
    private var pendingWarning = ""
    private var arrivedAtFrame = false
    private var isStarted = false
    private var noticeVersion = 0
    @Volatile private var cloud: JourneyCloud? = null
    private var cloudStatus = ""
    private val routeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var routeJob: Job? = null
    private var routeProgress: RouteProgress? = null
    private var routeDestination = ""
    private var routeOrigin = ""
    private var routeTransit = false
    private var routeFailed = false
    private var lastRouteSpeech = ""
    private var routeMessage = ""
    private var routeConfirmed = false

    override fun onCreate() {
        super.onCreate()
        registry.currentState = Lifecycle.State.CREATED
        heading = JourneyHeading(this)
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Yolculuk kamerası", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (val action = intent?.action) {
            START -> if (!isStarted && !ending) begin(intent)
            MARK -> if (isStarted && !ending && !terminal && !paused && arrivedAtFrame) {
                display(cloud?.mark() ?: "Kayıt kullanılamıyor.")
            } else if (!isStarted) stopSelf()
            PAUSE, RESUME -> if (isStarted && !ending && !terminal) {
                val current = state.value
                val next = current.changeAnalysis(action)
                if (next === current) return START_NOT_STICKY
                paused = next.paused
                pauseVersion++
                main.removeCallbacks(expireFrame)
                main.removeCallbacks(expireVisual)
                state.value = next
                field?.event(if (paused) "paused" else "resumed")
                lastCameraState = ""
                pendingWarning = ""
                lastGood = clock()
                narration?.clear(if (paused) "PAUSED" else "RESUMED")
                cloud?.toggle(!paused)
                val message = getString(if (paused) R.string.walk_paused else R.string.analysis_resumed)
                update(message)
                narration?.system(message)
            } else if (!isStarted) stopSelf()
            ROUTE_RETRY -> if (isStarted && !ending && !state.value.freeWalk) {
                routeJob?.cancel()
                routeJob = null
                routeProgress = null
                routeFailed = false
                routeConfirmed = false
                routeOrigin = ""
                routeMessage = ""
                lastRouteSpeech = ""
                routeState.value = RouteView()
            } else if (!isStarted) stopSelf()
            STOP -> if (isStarted) finishJourney(getString(R.string.trip_finished)) else stopSelf()
            else -> if (!isStarted) stopSelf()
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
            .apply {
                if (arrivedAtFrame && !terminal) {
                    if (!paused) addAction(Notification.Action.Builder(null, getString(R.string.mark), command(MARK, 3)).build())
                    val label = if (paused) R.string.resume_description else R.string.pause_description
                    addAction(Notification.Action.Builder(null, getString(label),
                        command(if (paused) RESUME else PAUSE, 1)).build())
                }
            }
            .addAction(Notification.Action.Builder(null, getString(R.string.walk_finish), command(STOP, 2)).build()).build()
    }
    private fun begin(intent: Intent) {
        val free = intent.getBooleanExtra(FREE_WALK, false)
        val fine = !free && checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        try {
            val cameraType = if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0
            val locationType = if (fine && Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
            val type = cameraType or locationType
            ServiceCompat.startForeground(this, ID, notification("Kamera hazırlanıyor"), type)
            isStarted = true
            registry.currentState = Lifecycle.State.STARTED
            state.value = JourneyState(active = true, freeWalk = free, message = "Kamera hazırlanıyor.")
            val model = Model.entries.first { it.id == intent.getStringExtra("model") }
            val intervalMs = intent.getIntExtra("intervalSeconds", 0).coerceIn(0, 30) * 1000L
            routeState.value = RouteView()
            routeDestination = intent.getStringExtra("destination").orEmpty()
            routeOrigin = intent.getStringExtra("origin").orEmpty()
            routeTransit = intent.getBooleanExtra("transit", false)
            val log = FieldLog(this, model.id, intervalMs, intent.getBooleanExtra("transit", false))
            field = log
            log.event("route", null, clock(), "context" to if (free) "free_walk" else "in_app")
            val speaker = JourneyAudio(this, log, { base, now, age ->
                val session = cloud
                if (session == null) "STOPPED" else session.rejection(base, now, age)
            }, ::display)
            narration = speaker
            cloud = JourneyCloud(this, model, intervalMs, log, { text ->
                if (!ending) {
                    cloudStatus = text
                    state.value = state.value.copy(cloud = text)
                }
            }, speaker::submit, ::outage, visual = { result ->
                if (!ending && !paused && !terminal) {
                    val fresh = result?.takeIf { cloud?.rejection(it.base, clock()) == null }
                    if (fresh != null && (state.value.delayNotice.isNotEmpty() || !fresh.scene.clear)) {
                        speaker.discard(if (fresh.scene.clear) "RECOVERED" else "POOR_VIEW")
                    }
                    main.removeCallbacks(expireVisual)
                    if (fresh != null) main.postDelayed(expireVisual,
                        (fresh.base.at + WALK_MAX_AGE_MS + 1 - clock()).coerceAtLeast(0L))
                    state.value = state.value.copy(visual = fresh,
                        delayNotice = if (fresh != null) "" else state.value.delayNotice)
                }
            }, onDelay = { text ->
                if (!ending && !paused && !terminal) {
                    if (!state.value.cameraLost && state.value.cameraWarning.isBlank()) speaker.discard("CLOUD_DELAY")
                    state.value = state.value.copy(visual = null, delayNotice = text)
                }
            }) { null }
            cloud?.start()
            heading.start(fine)
            lastGood = clock()
            main.postDelayed(watchdog, 1500)
            attachCamera()
        } catch (e: Exception) { fail(getString(R.string.camera_start_error), e) }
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
                sensorTime = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE) ==
                    CameraCharacteristics.SENSOR_INFO_TIMESTAMP_SOURCE_REALTIME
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
            } catch (e: Exception) { fail(getString(R.string.camera_open_error), e) }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun process(image: ImageProxy) {
        try {
            val now = clock()
            val sensorAt = image.imageInfo.timestamp / 1_000_000
            val at = if (sensorTime && sensorAt > 0 && sensorAt <= now) sensorAt else now
            if (ending || at - lastSample < WALK_SAMPLE_MS) return
            lastSample = at
            val version = pauseVersion
            if (paused) return
            val angle = image.imageInfo.rotationDegrees
            val portrait = if (angle % 180 == 0) image.height > image.width else image.width > image.height
            val view = heading.view(now, if (portrait) portraitFov else landscapeFov)
            val y = image.planes.first()
            val buffer = y.buffer
            var sum = 0
            for (row in 1..6) for (col in 1..6) {
                val index = (row * image.height / 7) * y.rowStride + (col * image.width / 7) * y.pixelStride
                sum += buffer.get(index).toInt() and 255
            }
            val dark = sum / 36 < 20
            val raw = image.toBitmap()
            val frame = try {
                if (version != pauseVersion || ending) return
                cloud?.offer(raw, angle, view, at, dark)
            } finally { raw.recycle() }
            val ms = clock() - now
            val warning = when {
                dark -> getString(R.string.camera_dark)
                view.riding -> getString(R.string.camera_riding)
                view.axis == null -> getString(R.string.camera_angle)
                else -> ""
            }
            main.post {
                if (ending || terminal || version != pauseVersion) return@post
                if (state.value.cameraLost || state.value.cameraWarning != warning) {
                    narration?.discard("CAMERA_CHANGED")
                }
                val visual = state.value.visual?.takeIf { frame != null && cloud?.rejection(it.base, clock()) == null }
                state.value = state.value.copy(frame = frame, visual = visual,
                    cameraWarning = warning, cameraLost = false)
                main.removeCallbacks(expireFrame)
                main.postDelayed(expireFrame, (at + 1401 - clock()).coerceAtLeast(0L))
                lastGood = at
                frames++
                totalMs += ms
                narration?.check()
                val cameraState = warning.ifEmpty { if (view.courseKnown) "HEADING_KNOWN" else "HEADING_UNKNOWN" }
                if (lastCameraState != cameraState) {
                    lastCameraState = cameraState
                    field?.event("camera", null, at, "reason" to cameraState, "headingKnown" to view.courseKnown,
                        "frameAgeMs" to (now - at))
                }
                if (!arrivedAtFrame) {
                    arrivedAtFrame = true
                    update("Kamera açık.")
                }
                if (pendingWarning != warning) { pendingWarning = warning; warningSince = at }
                if (warning.isNotEmpty() && at - warningSince >= 2200 && state.value.message != warning) {
                    update(warning)
                    narration?.system(warning)
                } else if (warning.isEmpty() && state.value.message != "Kamera açık.") {
                    update("Kamera açık.")
                }
                if (at - lastLog >= 15_000 || lastLog == 0L) {
                    lastLog = at
                    sampleHealth()
                    persistSummary()
                }
            }
        } catch (e: Exception) { fail(getString(R.string.camera_process_error), e) }
        finally { image.close() }
    }

    private val expireVisual = Runnable { state.value = state.value.copy(visual = null) }
    private val expireFrame = Runnable {
        state.value = state.value.copy(frame = null, visual = null)
        narration?.check()
    }

    private fun update(message: String) {
        state.value = state.value.copy(active = true, ready = arrivedAtFrame && !terminal, paused = paused,
            message = message, audio = narration?.status.orEmpty(), cloud = cloudStatus, audioReady = narration?.ready == true)
        notifications.notify(ID, notification(statusNotice()))
    }

    private fun statusNotice(): String {
        val current = state.value
        if (current.cameraLost || current.paused) return current.message
        return current.cameraWarning.ifBlank { current.delayNotice.ifBlank { current.message } }
    }

    private fun sampleHealth() {
        val signal = runCatching {
            val cm = getSystemService(ConnectivityManager::class.java)
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            when {
                caps == null -> "OFFLINE"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "CELLULAR"
                else -> "OTHER"
            }
        }.getOrDefault("UNKNOWN")
        val battery = getSystemService(BatteryManager::class.java).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        field?.event("health", null, clock(), "frames" to frames, "signal" to signal,
            "batteryPct" to battery.takeIf { it in 0..100 }, "cpuMs" to (totalMs / frames.coerceAtLeast(1)))
    }

    private fun outage(message: String, fatal: Boolean) {
        if (ending || terminal) return
        if (!fatal && (paused || state.value.cameraLost || state.value.cameraWarning.isNotBlank())) return
        if (fatal) {
            state.value = state.value.copy(frame = null, visual = null, cameraLost = false,
                cameraWarning = "", delayNotice = "")
            terminal = true
            paused = true
            pauseVersion++
            narration?.clear("TERMINAL")
            update(message)
            main.postDelayed({ if (!ending) finishJourney(message) }, 5000)
        }
        narration?.system(message)
    }

    private fun display(text: String) {
        if (ending) return
        val version = ++noticeVersion
        notifications.notify(ID, notification(text))
        main.postDelayed({
            if (!ending && version == noticeVersion) notifications.notify(ID, notification(statusNotice()))
        }, 3500)
        getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(140, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private val watchdog = object : Runnable {
        override fun run() {
            if (ending || terminal) return
            val now = clock()
            val age = now - lastGood
            if (!paused) {
                if (age > 20_000) {
                    finishJourney(getString(R.string.camera_timeout))
                    return
                }
                if (age > 3500 && !state.value.cameraLost) {
                    field?.event("camera", null, now, "reason" to "NO_FRAME", "ageMs" to age)
                    narration?.discard("CAMERA_LOST")
                    state.value = state.value.copy(cameraLost = true, frame = null, visual = null)
                    val warning = getString(if (arrivedAtFrame) R.string.walk_interrupted else R.string.camera_initial_wait)
                    update(warning)
                    narration?.system(warning)
                } else if (age <= 3500) cloud?.checkHealth(now)
            }
            updateRoute(now)
            narration?.check()
            val audio = narration?.status.orEmpty()
            if (state.value.audio != audio) state.value = state.value.copy(audio = audio, audioReady = narration?.ready == true)
            if (!logWarning && (field?.failed == true || field?.truncated == true)) {
                logWarning = true
                narration?.system("Deneme kaydı durdu. Çevre analizi sürüyor.")
            }
            main.postDelayed(this, 1000)
        }
    }

    private fun updateRoute(now: Long) {
        val journey = state.value
        if (!journey.active || journey.freeWalk || ending || terminal) return
        val position = heading.currentLocation()
        val point = position?.routePosition(now)
        val progress = routeProgress
        if (progress == null) {
            if (routeFailed || routeJob?.isActive == true) return
            if (!BuildConfig.MAPS_AVAILABLE || BuildConfig.ROUTES_API_KEY.isBlank()) {
                routeFailed = true
                routeState.value = RouteView(status = R.string.route_keys_missing)
                return
            }
            if (point == null && routeOrigin.isBlank()) {
                routeState.value = RouteView(status = R.string.route_waiting)
                return
            }
            routeState.value = RouteView(status = R.string.route_loading)
            routeJob = routeScope.launch {
                try {
                    val route = RoutesClient(this@JourneyService).compute(routeOrigin, point, routeDestination, routeTransit)
                    routeProgress = RouteProgress(route)
                    routeState.value = RouteView(route, point)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    routeFailed = true
                    routeState.value = RouteView(status = R.string.route_error)
                }
            }
            return
        }
        val previous = routeState.value
        val result = if (point == null) {
            progress.invalidate()
            previous.copy(position = null, instruction = "", status = R.string.route_waiting, finished = false)
        } else progress.update(point, requireNotNull(position).elapsedRealtimeNanos)
        routeState.value = result
        if (result.stepIndex != previous.stepIndex) lastRouteSpeech = ""
        routeConfirmed = result.status == R.string.route_active && journey.ready &&
            (!journey.cameraLost && journey.cameraWarning.isBlank() && journey.delayNotice.isBlank() ||
                result.route?.steps?.getOrNull(result.stepIndex)?.transit == true &&
                journey.cameraWarning == getString(R.string.camera_riding))
        routeMessage = if (result.finished) getString(R.string.route_arrived) else result.instruction
        if (result.status != previous.status && result.status in listOf(R.string.route_off_route, R.string.route_waiting)) {
            narration?.navigation(getString(result.status), { routeState.value.status == result.status })
            lastRouteSpeech = ""
        }
        if (routeMessage.isNotBlank() && routeMessage != lastRouteSpeech &&
            (routeConfirmed || result.finished)) {
            val text = routeMessage
            narration?.navigation(text, { routeMessage == text && (routeConfirmed || routeState.value.finished) }) {
                if (routeMessage == text) lastRouteSpeech = text
            }
        }
    }

    private fun fail(message: String, cause: Throwable) {
        Log.w("CevreYol", "$message ${cause.javaClass.simpleName}")
        main.post { if (!ending) finishJourney(message) }
    }

    private fun persistSummary() {
        val summary = "$frames kare · ${narration?.startedCount ?: 0} çevre sesi başladı · " +
            "${narration?.completedCount ?: 0} tamamlandı" + (cloud?.let { "\n${it.summary}" } ?: "")
        getSharedPreferences("journey", MODE_PRIVATE).edit().putString("summary", summary).apply()
    }

    private fun endSession(message: String) {
        ending = true
        main.removeCallbacks(expireFrame)
        main.removeCallbacks(expireVisual)
        routeScope.cancel()
        routeState.value = RouteView()
        cloud?.close()
        narration?.close()
        if (isStarted) {
            sampleHealth()
            persistSummary()
            field?.finish(message)
        }
        state.value = JourneyState(message = message, review = cloud?.report.orEmpty())
    }

    private fun finishJourney(message: String) {
        if (ending) return
        endSession(message)
        if (isStarted && message != getString(R.string.trip_finished)) {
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
        if (isStarted && !ending) endSession("Çevre algılama durdu.")
        main.removeCallbacksAndMessages(null)
        orientation?.disable()
        heading.close()
        stream?.clearAnalyzer()
        stream?.let { provider?.unbind(it) }
        registry.currentState = Lifecycle.State.DESTROYED
        worker.shutdown()
        super.onDestroy()
    }
}
