package com.gormeasistani.perception.camera

import android.content.Context
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.lifecycle.LifecycleOwner
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Arka kamerayı bir yaşam döngüsüne bağlar. Şimdilik yalnızca önizleme; sonraki adımda
 * buraya `ImageAnalysis` eklenip kareler `Frame` akışı olarak algılama hattına verilecek.
 *
 * Neden sınıf: CameraX "use case" mantığıyla çalışır (Preview, ImageAnalysis...). Hepsini
 * aynı anda bağlamak gerekir; tek yerde toplamak kamera sahipliğini netleştirir.
 */
class CameraSession {
    private val _surfaceRequest = MutableStateFlow<SurfaceRequest?>(null)

    /** UI bu isteği `CameraXViewfinder`'a verir. Kamera bağlı değilken null. */
    val surfaceRequest: StateFlow<SurfaceRequest?> = _surfaceRequest.asStateFlow()

    private val preview = Preview.Builder().build().apply {
        setSurfaceProvider { request -> _surfaceRequest.value = request }
    }

    /**
     * Kamerayı bağlar ve coroutine iptal edilene kadar askıda kalır. Compose'da
     * `LaunchedEffect` içinde çağrılır; ekran kapanınca otomatik olarak kamera bırakılır.
     */
    suspend fun bind(context: Context, lifecycleOwner: LifecycleOwner) {
        val provider = ProcessCameraProvider.awaitInstance(context.applicationContext)
        provider.unbindAll()
        provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview)
        try {
            awaitCancellation()
        } finally {
            provider.unbindAll()
            _surfaceRequest.value = null
        }
    }
}
