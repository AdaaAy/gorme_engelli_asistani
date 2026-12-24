package com.gormeasistani.perception.segmentation

import com.gormeasistani.perception.frame.Frame

/** Tek kaynak kare; çıktı, döndürülmüş görüntünün tamamına normalize edilir. */
interface Segmenter : AutoCloseable {
    val id: String
    suspend fun segment(frame: Frame): SegmentationResult
}

enum class Surface { UNKNOWN, ROAD, SIDEWALK, CURB, CROSSING, PATH, TERRAIN, STAIRS }

data class SegmentationResult(
    val frameTimestampNs: Long,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val width: Int,
    val height: Int,
    val labels: List<Surface>,
) {
    init {
        require(sourceWidth > 0 && sourceHeight > 0 && width > 0 && height > 0)
        require(width.toLong() * height == labels.size.toLong())
    }

    fun matches(frame: Frame): Boolean {
        val rotated = frame.rotationDegrees == 90 || frame.rotationDegrees == 270
        return frameTimestampNs == frame.timestampNs &&
            sourceWidth == (if (rotated) frame.height else frame.width) &&
            sourceHeight == (if (rotated) frame.width else frame.height)
    }

    /** Yalnız ek bir veto: kaldırım maskesi hiçbir zaman yürüme izni üretmez. */
    fun hasPathCandidate(): Boolean {
        val xs = (width * .35).toInt()..(width * .65).toInt().coerceAtMost(width - 1)
        val ys = (height * .65).toInt() until height
        return ys.all { y -> xs.all { x ->
            val label = labels[y * width + x]
            label == Surface.SIDEWALK || label == Surface.PATH
        } }
    }
}
