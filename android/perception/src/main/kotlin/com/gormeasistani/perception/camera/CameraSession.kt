package com.gormeasistani.perception.camera

import android.content.Context
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.lifecycle.LifecycleOwner
import com.gormeasistani.core.time.MonotonicClock
import com.gormeasistani.perception.frame.Frame
import com.gormeasistani.perception.frame.FrameSource
import java.util.concurrent.Executors
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Arka kamerayı bir yaşam döngüsüne bağlar: ekran için önizleme + algılama hattı için
 * [Frame] akışı ([FrameSource]).
 *
 * Neden sınıf: CameraX "use case" mantığıyla çalışır (Preview, ImageAnalysis...). Hepsini
 * aynı anda bağlamak gerekir; tek yerde toplamak kamera sahipliğini netleştirir.
 *
 * Kare zaman damgası, karenin analiz katmanına ulaştığı andır ([clock]). Sensörün kareyi
 * çektiği an değildir; sensör → analiz arası gecikme ölçülen süreye dahil OLMAZ, bu yüzden
 * ölçülen gecikme gerçek uçtan uca gecikmenin alt sınırıdır. Benchmark raporunda belirtilmeli.
 */
class CameraSession(private val clock: MonotonicClock) : FrameSource {
    private val _surfaceRequest = MutableStateFlow<SurfaceRequest?>(null)

    /** UI bu isteği `CameraXViewfinder`'a verir. Kamera bağlı değilken null. */
    val surfaceRequest: StateFlow<SurfaceRequest?> = _surfaceRequest.asStateFlow()

    // Yavaş tüketicide eski kare atılır: hat her zaman en yeni kareyi işlemeli.
    private val _frames = MutableSharedFlow<Frame>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    /** Sıcak akış: yalnızca toplayan (collect eden) biri varken kare üretilir. */
    override val frames: Flow<Frame> = _frames.asSharedFlow()

    private val preview = Preview.Builder().build().apply {
        setSurfaceProvider { request -> _surfaceRequest.value = request }
    }

    // Çözünürlük bilerek ayarlanmadı: model girdi boyutu henüz belli değil.
    private val analysis = ImageAnalysis.Builder()
        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
        .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
        .build()

    /**
     * Kamerayı bağlar ve coroutine iptal edilene kadar askıda kalır. Compose'da
     * `LaunchedEffect` içinde çağrılır; ekran kapanınca otomatik olarak kamera bırakılır.
     */
    suspend fun bind(context: Context, lifecycleOwner: LifecycleOwner) {
        val provider = ProcessCameraProvider.awaitInstance(context.applicationContext)
        val analysisExecutor = Executors.newSingleThreadExecutor()
        analysis.setAnalyzer(analysisExecutor) { image -> publish(image) }
        provider.unbindAll()
        provider.bindToLifecycle(
            lifecycleOwner,
            CameraSelector.DEFAULT_BACK_CAMERA,
            preview,
            analysis,
        )
        try {
            awaitCancellation()
        } finally {
            analysis.clearAnalyzer()
            provider.unbindAll()
            analysisExecutor.shutdown()
            _surfaceRequest.value = null
        }
    }

    private fun publish(image: ImageProxy) {
        // KEEP_ONLY_LATEST: kare kapatılmadan CameraX yenisini vermez; her yolda kapat.
        image.use {
            // Dinleyen yoksa dönüştürme maliyetini ödeme.
            if (_frames.subscriptionCount.value > 0) {
                _frames.tryEmit(it.toFrame(clock.nowNanos()))
            }
        }
    }
}
