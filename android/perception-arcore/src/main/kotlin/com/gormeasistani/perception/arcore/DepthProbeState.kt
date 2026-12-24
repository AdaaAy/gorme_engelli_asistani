package com.gormeasistani.perception.arcore

import com.gormeasistani.core.model.Meters

/** Derinlik testi görünümünün durumu. Metinler `:app`'te (strings.xml) bu duruma göre seçilir. */
sealed interface DepthProbeState {
    data object Starting : DepthProbeState

    /**
     * @param distance Görüntü merkezindeki medyan mesafe; ölçülemiyorsa null.
     * @param validRatio Örnek penceresindeki geçerli piksel oranı (0..1).
     */
    data class Running(val distance: Meters?, val validRatio: Float) : DepthProbeState

    data class Failed(val reason: Reason) : DepthProbeState {
        enum class Reason {
            /** Kamera başka bir bileşende (örn. CameraX) açık. */
            CAMERA_UNAVAILABLE,
            DEPTH_NOT_SUPPORTED,
            SESSION_FAILED,
        }
    }
}
