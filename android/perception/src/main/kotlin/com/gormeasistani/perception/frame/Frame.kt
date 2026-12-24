package com.gormeasistani.perception.frame

import java.nio.ByteBuffer

enum class PixelFormat { RGBA_8888, YUV_420_888 }

/**
 * Algılama hattının girdisi. Bilerek CameraX'in `ImageProxy` tipine bağlı DEĞİL:
 * aynı hat kayıtlı video/görüntü dizisiyle (benchmark tekrar oynatma) de beslenebilsin.
 *
 * @param timestampNs Monoton başlangıç zamanı ve kare kimliği. CameraX analiz callback'i girişinde alınır.
 * @param readyAtNs Kamera piksel kopyası tamamlandığında alınan zaman.
 */
class Frame(
    val timestampNs: Long,
    val width: Int,
    val height: Int,
    val rotationDegrees: Int,
    val format: PixelFormat,
    val pixels: ByteBuffer,
    val readyAtNs: Long? = null,
)

/** Kare boyutuna göre normalize edilmiş dikdörtgen (0..1). Model girdi boyutundan bağımsız. */
data class NormRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val centerX: Float get() = (left + right) / 2f
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}
