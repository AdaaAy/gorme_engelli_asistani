package com.gormeasistani.perception.camera

import androidx.camera.core.ImageProxy
import com.gormeasistani.core.time.MonotonicClock
import com.gormeasistani.perception.frame.Frame
import com.gormeasistani.perception.frame.PixelFormat
import java.nio.ByteBuffer

/**
 * RGBA_8888 çıktılı bir `ImageProxy`'yi CameraX'ten bağımsız `Frame`'e çevirir.
 *
 * Piksel verisi satır dolgusu (rowStride) olmadan, sıkı paketli kopyalanır
 * (`width * height * 4` bayt). Böylece `Frame` tüketicisi stride bilmek zorunda kalmaz ve
 * `ImageProxy` hemen kapatılabilir.
 */
internal fun ImageProxy.toFrame(timestampNs: Long, clock: MonotonicClock): Frame {
    val plane = planes[0]
    val rowBytes = width * BYTES_PER_PIXEL
    val rowStride = plane.rowStride
    val source = plane.buffer.duplicate().apply { clear() }
    val pixels = ByteBuffer.allocateDirect(rowBytes * height)

    if (rowStride == rowBytes) {
        source.limit(rowBytes * height)
        pixels.put(source)
    } else {
        for (row in 0 until height) {
            val start = row * rowStride
            source.limit(start + rowBytes)
            source.position(start)
            pixels.put(source)
        }
    }
    pixels.flip()

    return Frame(
        timestampNs = timestampNs,
        width = width,
        height = height,
        rotationDegrees = imageInfo.rotationDegrees,
        format = PixelFormat.RGBA_8888,
        pixels = pixels,
        readyAtNs = clock.nowNanos(),
    )
}

private const val BYTES_PER_PIXEL = 4
