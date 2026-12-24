package com.gormeasistani.ui

import com.gormeasistani.perception.detection.Detection
import com.gormeasistani.perception.detection.DetectionResult
import com.gormeasistani.perception.frame.NormRect
import kotlin.math.roundToInt

internal data class DetectionRow(val id: Long, val label: String, val confidence: Int)

/** Yalnızca ekran listesinin kareler arasında titremesini azaltır. */
internal class DetectionListTracker {
    private data class Track(
        val id: Long,
        var detection: Detection,
        var lastSeen: Long,
        var hits: Int = 1,
    )

    private val tracks = mutableListOf<Track>()
    private var id = 0L
    private var lastPublished: Long? = null

    fun update(result: DetectionResult): List<DetectionRow>? {
        val now = result.frameTimestampNs
        tracks.removeAll { now - it.lastSeen > 450_000_000L }
        val unmatched = tracks.toMutableList()
        for (detection in result.detections.sortedByDescending { it.confidence }) {
            val match = unmatched.filter { it.detection.modelLabel == detection.modelLabel }
                .maxByOrNull { overlap(it.detection.box, detection.box) }
            if (match == null || overlap(match.detection.box, detection.box) < .30f) {
                tracks += Track(++id, detection, now)
            } else {
                unmatched.remove(match)
                match.detection = detection
                match.lastSeen = now
                match.hits = (match.hits + 1).coerceAtMost(2)
            }
        }
        if (lastPublished?.let { now - it < 300_000_000L } == true) return null
        lastPublished = now
        return tracks.filter { it.hits >= 2 }.map {
            DetectionRow(it.id, it.detection.modelLabel, (it.detection.confidence * 20).roundToInt() * 5)
        }
    }

    private fun overlap(a: NormRect, b: NormRect): Float {
        val width = (minOf(a.right, b.right) - maxOf(a.left, b.left)).coerceAtLeast(0f)
        val height = (minOf(a.bottom, b.bottom) - maxOf(a.top, b.top)).coerceAtLeast(0f)
        val intersection = width * height
        val union = a.width * a.height + b.width * b.height - intersection
        return if (union > 0f) intersection / union else 0f
    }
}
