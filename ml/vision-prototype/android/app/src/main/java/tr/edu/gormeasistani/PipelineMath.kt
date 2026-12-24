package tr.edu.gormeasistani

import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float,
               val score: Float, val classId: Int, val label: String)

data class Letterbox(val width: Int, val height: Int, val left: Int, val top: Int,
                     val originalWidth: Int, val originalHeight: Int) {
    fun x(value: Float) = ((value - left) * originalWidth / width).coerceIn(0f, originalWidth.toFloat())
    fun y(value: Float) = ((value - top) * originalHeight / height).coerceIn(0f, originalHeight.toFloat())

    companion object {
        fun fit(width: Int, height: Int, size: Int): Letterbox {
            require(width > 0 && height > 0 && size > 0)
            val scale = min(size.toDouble() / width, size.toDouble() / height)
            val w = (width * scale).roundToInt().coerceAtLeast(1)
            val h = (height * scale).roundToInt().coerceAtLeast(1)
            return Letterbox(w, h, (size - w) / 2, (size - h) / 2, width, height)
        }
    }
}

class RollingStats(private val capacity: Int = 120) {
    private val values = ArrayDeque<Double>()
    @Synchronized fun add(value: Double) {
        if (!value.isFinite() || value < 0) return
        values.addLast(value)
        while (values.size > capacity) values.removeFirst()
    }
    @Synchronized fun clear() = values.clear()
    @Synchronized fun snapshot(): Map<String, Double> {
        if (values.isEmpty()) return emptyMap()
        val sorted = values.sorted()
        return mapOf("count" to sorted.size.toDouble(), "mean_ms" to sorted.average(),
            "p50_ms" to sorted[(ceil(sorted.size * .5).toInt() - 1).coerceAtLeast(0)],
            "p95_ms" to sorted[(ceil(sorted.size * .95).toInt() - 1).coerceAtLeast(0)])
    }
}

object Freshness {
    const val BOX_MAX_AGE_MS = 750L
    const val DEPTH_MAX_AGE_MS = 1800L
    const val FUSED_MAX_AGE_MS = 1500L
    const val DISTANCE_MAX_AGE_MS = 1500L
    fun fresh(now: Long, captured: Long, maxAge: Long): Boolean = captured > 0 && now >= captured && now - captured <= maxAge
    fun depthInterval(lastInferenceMs: Double, thermalSevere: Boolean): Long =
        maxOf(if (thermalSevere) 1800L else 500L, (lastInferenceMs * 1.4).toLong())
}
