package com.gormeasistani.perception.risk

import com.gormeasistani.core.model.Direction
import com.gormeasistani.core.model.Meters
import com.gormeasistani.core.safety.Guidance
import com.gormeasistani.core.safety.Risk
import com.gormeasistani.perception.depth.DepthMap
import com.gormeasistani.perception.detection.Detection
import com.gormeasistani.perception.detection.DetectionResult
import com.gormeasistani.perception.detection.ObstacleClass

/**
 * Model bağımsız risk değerlendirici ([RiskAssessor] kurallarının uygulaması).
 *
 * Karar sırası (güvenli varsayılan: emin değilsek `Clear` demeyiz):
 *  1. Penceredeki en az `requiredHits` karede aynı (sınıf, yön) engeli görüyorsak ve mesafesi
 *     biliniyorsa → `Warn` (birden çoksa en tehlikelisi: önce seviye, sonra yakınlık).
 *     Tutarlı engellerden birinin mesafesi yoksa → `StopAndScan(DEPTH_UNAVAILABLE)`.
 *  2. Henüz tutarlı olmayan aday, az önce tutarlıyken kaybolan engel (titreme) veya düşük
 *     güvenli tespit varsa → `StopAndScan(LOW_CONFIDENCE)`.
 *  3. Pencere henüz dolmadıysa (açılış) → `StopAndScan(LOW_CONFIDENCE)`.
 *  4. Aksi halde `Clear`.
 *
 * Durumludur; tek thread'den, kare sırasıyla çağrılmalıdır.
 */
class TemporalRiskAssessor(private val thresholds: RiskThresholds) : RiskAssessor {

    private data class ObstacleKey(val label: ObstacleClass, val direction: Direction)

    private data class Candidate(val level: Risk, val direction: Direction, val distance: Meters)

    private val window = ArrayDeque<Set<ObstacleKey>>()

    override fun update(detections: DetectionResult, depth: DepthMap?): Guidance {
        val timestampNs = detections.frameTimestampNs
        val confirmed = detections.detections.filter { it.confidence >= thresholds.confirmedConfidence }
        val hasUncertain = detections.detections.any {
            it.confidence >= thresholds.uncertainConfidence && it.confidence < thresholds.confirmedConfidence
        }

        val currentKeys = confirmed.mapTo(mutableSetOf()) { keyOf(it) }
        remember(currentKeys)

        val consistent = confirmed.filter { hitsOf(keyOf(it)) >= thresholds.requiredHits }
        if (consistent.isNotEmpty()) {
            return warnOrStop(timestampNs, consistent, depth)
        }

        val unsettled = confirmed.isNotEmpty() || hasUncertain || lostConsistentObstacle(currentKeys)
        return if (unsettled || window.size < thresholds.windowFrames) {
            Guidance.StopAndScan(timestampNs, Guidance.StopAndScan.Reason.LOW_CONFIDENCE)
        } else {
            Guidance.Clear(timestampNs)
        }
    }

    override fun reset() {
        window.clear()
    }

    override fun refine(detections: DetectionResult, depth: DepthMap): Guidance? {
        val consistent = detections.detections.filter {
            it.confidence >= thresholds.confirmedConfidence && hitsOf(keyOf(it)) >= thresholds.requiredHits
        }
        return if (consistent.isEmpty()) null else warnOrStop(detections.frameTimestampNs, consistent, depth)
    }

    private fun warnOrStop(timestampNs: Long, consistent: List<Detection>, depth: DepthMap?): Guidance {
        val candidates = consistent.map { detection ->
            val distance = depth?.distanceIn(detection.box)
                ?: return Guidance.StopAndScan(timestampNs, Guidance.StopAndScan.Reason.DEPTH_UNAVAILABLE)
            Candidate(thresholds.levelFor(distance), thresholds.directionOf(detection.box), distance)
        }
        val worst = candidates.maxWithOrNull(compareBy<Candidate>({ it.level.ordinal }, { -it.distance.value }))
            ?: return Guidance.StopAndScan(timestampNs, Guidance.StopAndScan.Reason.DEPTH_UNAVAILABLE)
        return Guidance.Warn(timestampNs, worst.level, worst.direction, worst.distance)
    }

    private fun keyOf(detection: Detection) =
        ObstacleKey(detection.label, thresholds.directionOf(detection.box))

    private fun remember(keys: Set<ObstacleKey>) {
        window.addLast(keys)
        if (window.size > thresholds.windowFrames) window.removeFirst()
    }

    private fun hitsOf(key: ObstacleKey): Int = window.count { key in it }

    /** Pencerede tutarlı sayılan ama bu karede görünmeyen engel var mı? (tek kare kaçırma = emin değiliz) */
    private fun lostConsistentObstacle(currentKeys: Set<ObstacleKey>): Boolean =
        window.flatten().toSet().any { it !in currentKeys && hitsOf(it) >= thresholds.requiredHits }
}
