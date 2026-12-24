package dev.adim.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

data class Plane(val buf: ByteBuffer, val row: Int, val pixel: Int) {
    private val start = buf.position()
    fun index(x: Int, y: Int) = start + row * y + pixel * x
}

data class Calibration(val fx: Float, val fy: Float, val cx: Float, val cy: Float)

data class DepthEvidence(
    val stamp: Long,
    val coverage: Double,
    val distanceM: Float?,
    val points: Int,
    val status: String
)

/**
 * Coarse evidence of upright obstacles in a chest camera's forward corridor.
 * Assumes 1.35 m camera height, level ground. No path clearance or drop-off inference.
 */
class Corridor {
    private var lastDepth = 0L
    private var lastCandidate: Float? = null
    private val bins = IntArray(25)

    fun reset() {
        lastDepth = 0
        lastCandidate = null
    }

    fun update(
        stamp: Long, w: Int, h: Int, depth: Plane, confidence: Plane, k: Calibration,
        pose: FloatArray
    ): DepthEvidence? {
        if (stamp <= lastDepth) return null
        if (stamp - lastDepth > 350_000_000L) lastCandidate = null
        lastDepth = stamp
        val norm = sqrt(pose[8]*pose[8] + pose[10]*pose[10])
        if (norm < .65f || k.fx <= 0 || k.fy <= 0) {
            lastCandidate = null
            return DepthEvidence(stamp, 0.0, null, 0, "Kamera eğimi uygun değil")
        }
        val fx = -pose[8]/norm
        val fz = -pose[10]/norm
        val d = depth.buf.order(ByteOrder.LITTLE_ENDIAN)
        bins.fill(0)
        var inside = 0
        var valid = 0
        var points = 0
        for (v in 0 until h) for (u in 0 until w) {
            val central = u in w/4 until 3*w/4 && v in h/4 until 3*h/4
            if (central) inside++
            val millimeters = d.getShort(depth.index(u,v)).toInt() and 65535
            if (millimeters !in 200..8000 ||
                (confidence.buf.get(confidence.index(u,v)).toInt() and 255) < 128) continue
            if (central) valid++
            // ARCore gives optical Z, not the Euclidean range. Rotate relative to gravity.
            val z = millimeters * .001f
            val x = (u - k.cx) * z / k.fx
            val y = (k.cy - v) * z / k.fy
            val up = pose[1]*x + pose[5]*y - pose[9]*z
            if (up !in -1.02f..0.75f) continue
            val wx = pose[0]*x + pose[4]*y - pose[8]*z
            val wz = pose[2]*x + pose[6]*y - pose[10]*z
            val forward = wx*fx + wz*fz
            if (forward !in .25f..<2.5f || abs(-wx*fz + wz*fx) > .40f) continue
            bins[(forward*10).toInt()]++
            points++
        }
        val coverage = valid.toDouble()/inside.coerceAtLeast(1)
        val index = bins.indexOfFirst { it >= 6 }
        val candidate = if (index < 0) null else (index + .5f) / 10
        val prior = lastCandidate
        lastCandidate = candidate
        val confirmed = candidate?.takeIf { prior != null && abs(it-prior) <= .35f }
        val status = when {
            confirmed != null -> "Önde olası engel"
            coverage < .08 -> "Seyrek derinlik"
            candidate != null -> "Tek ölçüm"
            else -> "Geçiş doğrulanmadı"
        }
        return DepthEvidence(stamp, coverage, confirmed, points, status)
    }
}
