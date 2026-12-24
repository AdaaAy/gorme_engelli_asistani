package com.gormeasistani.perception.arcore

import android.content.Context
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.util.Log
import android.view.Surface
import com.google.ar.core.Config
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.Session
import com.google.ar.core.TrackingState
import com.gormeasistani.core.time.MonotonicClock
import com.gormeasistani.core.time.SystemMonotonicClock
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.google.ar.core.exceptions.NotYetAvailableException
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.channels.BufferOverflow

/**
 * ARCore derinlik testi: kamera görüntüsünü gösterir ve **görüntünün tam ortasındaki**
 * mesafeyi ölçer ([state]). ADR 0001'deki "kalibrasyon modu"nun ilk parçasıdır: ARCore'un
 * bu cihazda ne kadar doğru ölçtüğünü şerit metreyle kıyaslamak için.
 *
 * Kullanım: yaşam döngüsüne bağlayın (`onResume`/`onPause`), işi bitince [release] çağırın.
 * ARCore kamerayı kendisi açar; bu görünüm çalışırken CameraX aynı kamerayı kullanamaz.
 *
 * Threading: `Session.update()` GL thread'inde çalışır; oturumu başlatıp durdurma ana thread'de.
 */
class ArCoreDepthProbeView(
    context: Context,
    private val frameSource: ArCoreFrameSource? = null,
    private val clock: MonotonicClock = SystemMonotonicClock,
) : GLSurfaceView(context), GLSurfaceView.Renderer {

    private val _state = MutableStateFlow<DepthProbeState>(DepthProbeState.Starting)
    val state: StateFlow<DepthProbeState> = _state.asStateFlow()
    private val _objectFrames = MutableSharedFlow<ArCoreObjectFrame>(
        extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val objectFrames = _objectFrames.asSharedFlow()
    private var lastObjectFrame = 0L

    private val background = CameraBackgroundRenderer()
    private val sampler = DepthImageSampler(SAMPLE_RADIUS_PX, MIN_VALID_RATIO)

    @Volatile private var session: Session? = null

    /** GL thread'inin `update()` çağırıp çağırmayacağı. Oturum çalışmıyorsa false. */
    @Volatile private var updating = false

    @Volatile private var viewportChanged = false
    private var viewportWidth = 0
    private var viewportHeight = 0

    /** Yalnızca GL thread'i: doku adı hangi oturuma verildi. */
    private var textureBoundSession: Session? = null

    /** Yalnızca ana thread. */
    private var resumed = false
    private var sessionResumed = false

    init {
        setEGLContextClientVersion(GL_ES_VERSION)
        preserveEGLContextOnPause = true
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        setRenderer(this)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onResume() {
        resumed = true
        _state.value = DepthProbeState.Starting
        startSession(attempt = 0)
        super.onResume()
    }

    override fun onPause() {
        // Önce GL thread'i durur, sonra oturum durdurulur: update() ile pause() çakışmaz.
        super.onPause()
        resumed = false
        stopSession()
    }

    /** Oturumu kapatır (`close()` saniyeler sürebildiği için arka planda). Bir daha kullanılmaz. */
    fun release() {
        if (resumed) onPause()
        val closing = session ?: return
        session = null
        thread(name = "arcore-probe-close") { closing.close() }
    }

    // --- Oturum yönetimi (ana thread) ---

    private fun startSession(attempt: Int) {
        try {
            val current = session ?: createSession().also { session = it }
            current.resume()
            sessionResumed = true
            updating = true
        } catch (e: CameraNotAvailableException) {
            // Kamera CameraX'ten henüz serbest kalmamış olabilir: kısa bir süre sonra tekrar dene.
            if (attempt < MAX_START_RETRIES) {
                postDelayed({ if (resumed) startSession(attempt + 1) }, RETRY_DELAY_MS)
            } else {
                fail(DepthProbeState.Failed.Reason.CAMERA_UNAVAILABLE, e)
            }
        } catch (e: DepthNotSupportedException) {
            fail(DepthProbeState.Failed.Reason.DEPTH_NOT_SUPPORTED, e)
        } catch (e: Exception) {
            fail(DepthProbeState.Failed.Reason.SESSION_FAILED, e)
        }
    }

    private fun createSession(): Session {
        val created = Session(context)
        if (!created.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) {
            created.close()
            throw DepthNotSupportedException()
        }
        val config = created.config
        config.depthMode = Config.DepthMode.AUTOMATIC
        created.configure(config)
        return created
    }

    private fun stopSession() {
        updating = false
        if (sessionResumed) {
            session?.pause()
            sessionResumed = false
        }
    }

    private fun fail(reason: DepthProbeState.Failed.Reason, cause: Exception) {
        Log.e(TAG, "ARCore derinlik testi başlatılamadı: $reason", cause)
        updating = false
        _state.value = DepthProbeState.Failed(reason)
    }

    // --- GLSurfaceView.Renderer (GL thread) ---

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        background.createOnGlThread()
        // Doku yeniden yaratıldı: oturuma tekrar bildirilmeli.
        textureBoundSession = null
        viewportChanged = true
        lastObjectFrame = 0L
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        viewportWidth = width
        viewportHeight = height
        viewportChanged = true
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val current = session ?: return
        if (!updating) return

        if (textureBoundSession !== current) {
            current.setCameraTextureName(background.textureId)
            textureBoundSession = current
        }
        if (viewportChanged) {
            current.setDisplayGeometry(display?.rotation ?: Surface.ROTATION_0, viewportWidth, viewportHeight)
            viewportChanged = false
        }

        try {
            val frame = current.update()
            frameSource?.reportTracking(frame.camera.trackingState.name, frame.camera.trackingFailureReason.name)
            background.draw(frame)
            if (frameSource == null) publishCenterDepth(frame)
            val wantsFrames = _objectFrames.subscriptionCount.value > 0 || frameSource?.hasSubscribers == true
            if (wantsFrames && frame.camera.trackingState == TrackingState.TRACKING &&
                viewportWidth > 0 && viewportHeight > 0 &&
                frame.timestamp > lastObjectFrame
            ) {
                lastObjectFrame = frame.timestamp
                frame.copyObjectFrame(viewportWidth, viewportHeight, clock)?.let {
                    frameSource?.publish(it)
                    _objectFrames.tryEmit(it)
                }
            }
        } catch (e: CameraNotAvailableException) {
            fail(DepthProbeState.Failed.Reason.CAMERA_UNAVAILABLE, e)
        } catch (e: RuntimeException) {
            fail(DepthProbeState.Failed.Reason.SESSION_FAILED, e)
        }
    }

    private fun publishCenterDepth(frame: Frame) {
        val depthImage = try {
            frame.acquireDepthImage16Bits()
        } catch (e: NotYetAvailableException) {
            // Hareket yok ya da izlenen özellik noktası yok: derinlik henüz üretilemedi.
            _state.value = DepthProbeState.Running(distance = null, validRatio = 0f)
            return
        }
        depthImage.use { image ->
            // Görünümün merkezi → derinlik görüntüsü koordinatı.
            val center = FloatArray(2)
            frame.transformCoordinates2d(
                Coordinates2d.VIEW_NORMALIZED,
                floatArrayOf(CENTER, CENTER),
                Coordinates2d.TEXTURE_NORMALIZED,
                center,
            )
            val plane = image.planes[0]
            val sample = sampler.sample(
                depth = plane.buffer,
                width = image.width,
                height = image.height,
                rowStride = plane.rowStride,
                pixelStride = plane.pixelStride,
                u = center[0],
                v = center[1],
            )
            _state.value = DepthProbeState.Running(sample.distance, sample.validRatio)
        }
    }

    private class DepthNotSupportedException : Exception("ARCore Depth API bu cihazda desteklenmiyor")

    private companion object {
        const val TAG = "ArCoreDepthProbe"
        const val GL_ES_VERSION = 2
        const val CENTER = 0.5f

        // Ölçüm aracı ayarları (ürün eşiği değil): 5x5 piksellik pencerenin medyanı,
        // pencerenin en az yarısı geçerliyse güvenilir say.
        const val SAMPLE_RADIUS_PX = 2
        const val MIN_VALID_RATIO = 0.5f

        // CameraX kamerayı bırakırken ARCore açılırsa kısa süre meşgul olabilir.
        const val MAX_START_RETRIES = 5
        const val RETRY_DELAY_MS = 400L
    }
}
