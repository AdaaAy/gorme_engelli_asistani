package com.gormeasistani.perception.onnx

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

internal data class DetectionFrame(val id: Long, val width: Int, val height: Int, val boxes: List<Box>)
internal data class DepthFrame(val id: Long, val width: Int, val height: Int, val values: FloatArray)
internal data class DepthEstimate(val meters: Float?, val samples: Int, val iqr: Float?, val reason: String)
internal data class ObjectDistance(val box: Box, val estimate: DepthEstimate)

/** A box-interior depth heuristic, not an object mask or a calibrated range sensor. */
internal object ObjectDepth {
    fun fuse(detections: DetectionFrame, depth: DepthFrame): List<ObjectDistance> {
        require(detections.id == depth.id) { "Farklı kamera kareleri eşleştirilemez" }
        require(detections.width > 0 && detections.height > 0 && depth.width > 0 && depth.height > 0)
        require(depth.values.size == depth.width * depth.height)
        return detections.boxes.map { ObjectDistance(it, estimate(it, detections.width, detections.height, depth)) }
    }

    fun estimate(box: Box, imageWidth: Int, imageHeight: Int, depth: DepthFrame): DepthEstimate {
        if (!listOf(box.left, box.top, box.right, box.bottom).all { it.isFinite() })
            return DepthEstimate(null, 0, null, "invalid_box")
        val left = box.left.coerceIn(0f, imageWidth.toFloat())
        val right = box.right.coerceIn(0f, imageWidth.toFloat())
        val top = box.top.coerceIn(0f, imageHeight.toFloat())
        val bottom = box.bottom.coerceIn(0f, imageHeight.toFloat())
        if (right <= left || bottom <= top) return DepthEstimate(null, 0, null, "empty_box")
        // Ignore the outer 30% on each side. This reduces boundary/background influence,
        // but holes, overlaps and a wrong metric model can still produce a wrong estimate.
        val x0 = floor((left + (right - left) * .3f) * depth.width / imageWidth).toInt().coerceIn(0, depth.width)
        val x1 = ceil((right - (right - left) * .3f) * depth.width / imageWidth).toInt().coerceIn(0, depth.width)
        val y0 = floor((top + (bottom - top) * .3f) * depth.height / imageHeight).toInt().coerceIn(0, depth.height)
        val y1 = ceil((bottom - (bottom - top) * .3f) * depth.height / imageHeight).toInt().coerceIn(0, depth.height)
        val area = (x1 - x0) * (y1 - y0)
        if (area < 9) return DepthEstimate(null, 0, null, "too_small")
        val values = ArrayList<Float>(area)
        for (y in y0 until y1) for (x in x0 until x1) {
            val value = depth.values[y * depth.width + x]
            if (value.isFinite() && value > 0f && value < 79.5f) values.add(value)
        }
        if (values.size < 9 || values.size < area * .8f)
            return DepthEstimate(null, values.size, null, "insufficient_valid_depth")
        values.sort()
        val middle = values.size / 2
        val median = if (values.size % 2 == 0) (values[middle - 1] + values[middle]) / 2 else values[middle]
        val iqr = values[(values.size - 1) * 3 / 4] - values[(values.size - 1) / 4]
        // A spread check only rejects mixed regions; it is not a model-confidence score.
        if (iqr > max(.5f, median * .35f)) return DepthEstimate(null, values.size, iqr, "mixed_depth")
        return DepthEstimate(median, values.size, iqr, "estimated_box_interior")
    }
}
