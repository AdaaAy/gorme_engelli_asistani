package com.gormeasistani.perception.arcore

import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.exceptions.NotYetAvailableException
import com.gormeasistani.perception.frame.NormRect
import com.gormeasistani.core.time.MonotonicClock
import com.gormeasistani.core.time.SystemMonotonicClock
import java.nio.ByteOrder

class ArCoreObjectFrame internal constructor(
    val capturedAtNs: Long,
    val width: Int,
    val height: Int,
    val colors: IntArray,
    private val depthMm: IntArray?,
    val depthStatus: String = if (depthMm == null) "UNAVAILABLE" else "MATCHED",
) {
    val validDepthSamples: Int get() = depthMm?.count { it > 0 } ?: 0
    fun distanceMeters(box: NormRect): Double? {
        val samples = depthMm ?: return null
        val valid = mutableListOf<Int>()
        var total = 0
        for (y in 0 until GRID) for (x in 0 until GRID) {
            val u = (x + .5f) / GRID
            val v = (y + .5f) / GRID
            if (u in (box.left + box.width * .25f)..(box.right - box.width * .25f) &&
                v in (box.top + box.height * .25f)..(box.bottom - box.height * .25f)
            ) {
                total++
                if (samples[y * GRID + x] > 0) valid.add(samples[y * GRID + x])
            }
        }
        if (valid.size < 3 || valid.size * 2 < total) return null
        valid.sort()
        if (valid[valid.size * 3 / 4] - valid[valid.size / 4] > 300) return null
        return valid[valid.size / 2] / 1000.0
    }
}

private const val GRID = 32

internal fun Frame.copyObjectFrame(
    viewWidth: Int,
    viewHeight: Int,
    clock: MonotonicClock = SystemMonotonicClock,
): ArCoreObjectFrame? {
    val acquiredAt = clock.nowNanos()
    val image = try { acquireCameraImage() } catch (_: NotYetAvailableException) { return null }
    val cameraTimestamp = image.timestamp
    val longest = maxOf(viewWidth, viewHeight)
    val width = (320L * viewWidth / longest).toInt().coerceAtLeast(1)
    val height = (320L * viewHeight / longest).toInt().coerceAtLeast(1)
    val colors = image.use { camera ->
        val mapping = viewTransform(Coordinates2d.IMAGE_PIXELS)
        val planes = camera.planes
        // Doğrudan kamera tamponuna her piksel için yeniden erişmek pahalıdır.
        val samples = planes.map { plane ->
            val buffer = plane.buffer.duplicate()
            ByteArray(buffer.remaining()).also { buffer.get(it) }
        }
        fun sample(index: Int, x: Int, y: Int): Int {
            val plane = planes[index]
            return samples[index][y * plane.rowStride + x * plane.pixelStride].toInt() and 255
        }
        IntArray(width * height) { index ->
            val u = (index % width + .5f) / width
            val v = (index / width + .5f) / height
            val x = mapping.coordinate(0, u, v).toInt().coerceIn(0, camera.width - 1)
            val y = mapping.coordinate(1, u, v).toInt().coerceIn(0, camera.height - 1)
            val luma = (sample(0, x, y) - 16).coerceAtLeast(0)
            val cb = sample(1, x / 2, y / 2) - 128
            val cr = sample(2, x / 2, y / 2) - 128
            val r = ((298 * luma + 409 * cr + 128) shr 8).coerceIn(0, 255)
            val g = ((298 * luma - 100 * cb - 208 * cr + 128) shr 8).coerceIn(0, 255)
            val b = ((298 * luma + 516 * cb + 128) shr 8).coerceIn(0, 255)
            return@IntArray (255 shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
    val depth = try { acquireDepthImage16Bits() } catch (_: NotYetAvailableException) { null }
    var depthStatus = if (depth == null) "NOT_YET_AVAILABLE" else "MATCHED"
    val grid = depth?.use { map ->
        if (map.timestamp != cameraTimestamp) {
            depthStatus = "TIMESTAMP_MISMATCH"
            return@use null
        }
        val mapping = viewTransform(Coordinates2d.TEXTURE_NORMALIZED)
        val plane = map.planes[0]
        val buffer = plane.buffer.order(ByteOrder.LITTLE_ENDIAN)
        IntArray(GRID * GRID) { index ->
            val u = (index % GRID + .5f) / GRID
            val v = (index / GRID + .5f) / GRID
            val x = mapping.coordinate(0, u, v)
            val y = mapping.coordinate(1, u, v)
            if (x !in 0f..<1f || y !in 0f..<1f) 0 else {
                val offset = buffer.position() + (y * map.height).toInt() * plane.rowStride +
                    (x * map.width).toInt() * plane.pixelStride
                buffer.getShort(offset).toInt() and 65535
            }
        }
    }
    if (grid != null && grid.none { it > 0 }) depthStatus = "NO_VALID_SAMPLES"
    return ArCoreObjectFrame(acquiredAt, width, height, colors, grid, depthStatus)
}

private fun Frame.viewTransform(output: Coordinates2d) = FloatArray(6).also {
    transformCoordinates2d(Coordinates2d.VIEW_NORMALIZED, floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f), output, it)
}

private fun FloatArray.coordinate(axis: Int, u: Float, v: Float): Float =
    this[axis] + u * (this[axis + 2] - this[axis]) + v * (this[axis + 4] - this[axis])
