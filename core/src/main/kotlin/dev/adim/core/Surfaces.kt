package dev.adim.core

import kotlin.math.roundToInt

/** Common labels deliberately exclude a "safe" class. */
enum class Model(val title: String, val asset: String, val input: Int, val road: Int, val sidewalk: Int) {
    PID("PIDNet-S", "pidnet_s.tflite", 1024, 0, 1),
    YOLO("YOLO26n-sem", "yolo26n-sem.onnx", 1024, 0, 1),
    PP("PP-MobileSeg", "pp-tiny.onnx", 512, 6, 11);

    fun surface(id: Int): Byte = when (id) {
        road -> 1
        sidewalk -> 2
        else -> 0
    }
}

/** Coordinates for aspect-preserving, symmetric RGB padding and its nearest-label inverse. */
class Fit(val w: Int, val h: Int, val side: Int) {
    init { require(w > 0 && h > 0 && side > 0) }
    private val scale = side.toDouble() / maxOf(w,h)
    val width = (w * scale).roundToInt().coerceAtLeast(1)
    val height = (h * scale).roundToInt().coerceAtLeast(1)
    val left = (side - width) / 2
    val top = (side - height) / 2

    fun unpack(labels: ByteArray, grid: Int): Mask {
        require(labels.size == grid * grid)
        val mw = (256.0 * w / maxOf(w,h)).roundToInt().coerceAtLeast(1)
        val mh = (256.0 * h / maxOf(w,h)).roundToInt().coerceAtLeast(1)
        val xs = IntArray(mw) { ((left + (it + .5) * width / mw) * grid / side).toInt() }
        val out = ByteArray(mw * mh)
        for (y in 0 until mh) {
            val row = ((top + (y + .5) * height / mh) * grid / side).toInt() * grid
            for (x in 0 until mw) out[y * mw + x] = labels[row + xs[x]]
        }
        return Mask(mw, mh, out)
    }
}

data class Mask(val width: Int, val height: Int, val data: ByteArray) {
    init { require(data.size == width * height && width > 0 && height > 0) }
    fun change(previous: Mask?): Double? {
        if (previous == null || width != previous.width || height != previous.height) return null
        return data.indices.count { data[it] != previous.data[it] }.toDouble() / data.size
    }
}

fun percentile(values: List<Double>, fraction: Double): Double? {
    require(fraction in 0.0..1.0)
    if (values.isEmpty()) return null
    val i = kotlin.math.ceil(fraction * values.size).toInt().coerceAtLeast(1) - 1
    return values.sorted()[i]
}
