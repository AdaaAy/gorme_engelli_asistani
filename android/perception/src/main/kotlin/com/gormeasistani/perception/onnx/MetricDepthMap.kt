package com.gormeasistani.perception.onnx

import com.gormeasistani.core.model.Meters
import com.gormeasistani.perception.depth.DepthMap
import com.gormeasistani.perception.frame.NormRect
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** Normalize kutunun iç bölgesinden mesafe seçer. Modelin metrik doğrulaması ayrıca gerekir. */
internal class MetricDepthMap(
    override val frameTimestampNs: Long,
    private val width: Int,
    private val height: Int,
    private val values: FloatArray,
) : DepthMap {
    init {
        require(width > 0 && height > 0 && values.size == width * height)
    }

    override fun distanceIn(box: NormRect): Meters? {
        if (!listOf(box.left, box.top, box.right, box.bottom).all { it.isFinite() }) return null
        val left = box.left.coerceIn(0f, 1f)
        val right = box.right.coerceIn(0f, 1f)
        val top = box.top.coerceIn(0f, 1f)
        val bottom = box.bottom.coerceIn(0f, 1f)
        if (right <= left || bottom <= top) return null
        val horizontalInset = (right - left) * .3f
        val verticalInset = (bottom - top) * .3f
        val columns = floor((left + horizontalInset) * width).toInt() until
            ceil((right - horizontalInset) * width).toInt()
        val rows = floor((top + verticalInset) * height).toInt() until
            ceil((bottom - verticalInset) * height).toInt()
        val area = columns.count() * rows.count()
        if (area < 9) return null
        val samples = rows.flatMap { y -> columns.map { x -> values[y * width + x] } }
            .filter { it.isFinite() && it > 0f && it < 79.5f }
            .sorted()
        if (samples.size < 9 || samples.size < area * .8f) return null
        val middle = samples.size / 2
        val median = if (samples.size % 2 == 0) (samples[middle - 1] + samples[middle]) / 2 else samples[middle]
        val spread = samples[(samples.size - 1) * 3 / 4] - samples[(samples.size - 1) / 4]
        return if (spread <= max(.5f, median * .35f)) Meters(median.toDouble()) else null
    }
}
