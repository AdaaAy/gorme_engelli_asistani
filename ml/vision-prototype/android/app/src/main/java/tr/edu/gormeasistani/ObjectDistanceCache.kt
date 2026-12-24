package tr.edu.gormeasistani

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class TrackedObject(val id: Long, val box: Box)
data class TrackTicket(val id: Long, val revision: Long)
data class DepthRequest(val frame: DetectionFrame, val tickets: List<TrackTicket>)
data class DistanceReading(val estimate: DepthEstimate, val capturedAt: Long)

/** Conservative box association, not visual re-identification. Missing or ambiguous tracks
 * lose their readings immediately. A reading is computed only on its original camera frame. */
class ObjectDistanceCache {
    private data class Track(
        var objectBox: TrackedObject,
        var revision: Long = 0,
        var pendingAt: Long = 0,
        var pendingAnchor: Box? = null,
        var reading: DistanceReading? = null,
        var readingAnchor: Box? = null
    )
    private var tracks = emptyList<Track>()
    private var nextId = 1L
    private var lastFrameAt = 0L
    private var width = 0
    private var height = 0

    @Synchronized fun clear() {
        tracks = emptyList()
        lastFrameAt = 0
        width = 0
        height = 0
        // IDs never repeat, including after camera stop/restart.
    }

    @Synchronized fun observe(frame: DetectionFrame): List<TrackedObject> {
        require(frame.id > 0 && frame.width > 0 && frame.height > 0)
        require(lastFrameAt == 0L || frame.id > lastFrameAt)
        if (frame.width != width || frame.height != height ||
            (lastFrameAt > 0 && frame.id - lastFrameAt > Freshness.BOX_MAX_AGE_MS)) tracks = emptyList()
        val previous = tracks
        val scores = frame.boxes.map { box -> previous.map { overlap(box, it.objectBox.box) } }
        val newToOld = scores.map(::unambiguousBest)
        val oldToNew = previous.indices.map { old -> unambiguousBest(scores.map { it[old] }) }
        tracks = frame.boxes.mapIndexed { index, box ->
            val match = newToOld[index]
            val track = if (match >= 0 && oldToNew[match] == index) previous[match]
                else Track(TrackedObject(nextId++, box))
            track.pendingAnchor?.let { anchor ->
                if (!stableGeometry(anchor, box)) {
                    track.pendingAnchor = null
                    track.revision++ // Even if the box later returns, the in-flight value is invalid.
                }
            }
            track.readingAnchor?.let { anchor ->
                if (!stableGeometry(anchor, box)) {
                    track.reading = null
                    track.readingAnchor = null
                }
            }
            track.objectBox = TrackedObject(track.objectBox.id, box)
            track
        }
        lastFrameAt = frame.id
        width = frame.width
        height = frame.height
        return tracks.map { it.objectBox }
    }

    @Synchronized fun beginDepth(frame: DetectionFrame): DepthRequest {
        require(frame.id == lastFrameAt && frame.width == width && frame.height == height)
        require(frame.boxes == tracks.map { it.objectBox.box })
        val tickets = tracks.map {
            it.revision++
            it.pendingAt = frame.id
            it.pendingAnchor = it.objectBox.box
            TrackTicket(it.objectBox.id, it.revision)
        }
        return DepthRequest(frame.copy(boxes = frame.boxes.toList()), tickets)
    }

    @Synchronized fun complete(request: DepthRequest, results: List<ObjectDistance>, now: Long): Int {
        require(results.map { it.box } == request.frame.boxes && results.size == request.tickets.size)
        var accepted = 0
        for ((index, ticket) in request.tickets.withIndex()) {
            val track = tracks.find { it.objectBox.id == ticket.id } ?: continue
            if (track.revision != ticket.revision || track.pendingAt != request.frame.id || track.pendingAnchor == null) continue
            track.pendingAnchor = null
            if (!Freshness.fresh(now, request.frame.id, Freshness.DISTANCE_MAX_AGE_MS) ||
                !stableGeometry(request.frame.boxes[index], track.objectBox.box)) continue
            track.reading = DistanceReading(results[index].estimate, request.frame.id)
            track.readingAnchor = request.frame.boxes[index]
            accepted++
        }
        return accepted
    }

    @Synchronized fun readings(ids: List<Long>, now: Long): Map<Long, DistanceReading> {
        val result = HashMap<Long, DistanceReading>()
        for (track in tracks) {
            val reading = track.reading ?: continue
            if (!Freshness.fresh(now, reading.capturedAt, Freshness.DISTANCE_MAX_AGE_MS)) {
                track.reading = null
                track.readingAnchor = null
            } else if (track.objectBox.id in ids) result[track.objectBox.id] = reading
        }
        return result
    }

    private fun unambiguousBest(values: List<Float>): Int {
        if (values.isEmpty()) return -1
        val ranked = values.indices.sortedByDescending { values[it] }
        val first = ranked[0]
        val second = if (ranked.size > 1) values[ranked[1]] else 0f
        return if (values[first] >= .5f && values[first] - second >= .15f) first else -1
    }

    private fun overlap(a: Box, b: Box): Float {
        if (a.classId != b.classId) return 0f
        val intersection = max(0f, min(a.right, b.right) - max(a.left, b.left)) *
            max(0f, min(a.bottom, b.bottom) - max(a.top, b.top))
        val union = (a.right - a.left) * (a.bottom - a.top) + (b.right - b.left) * (b.bottom - b.top) - intersection
        return if (union > 0) intersection / union else 0f
    }

    private fun stableGeometry(a: Box, b: Box): Boolean {
        val aw = a.right - a.left
        val ah = a.bottom - a.top
        if (aw <= 0 || ah <= 0 || overlap(a, b) < .65f) return false
        val scaleX = (b.right - b.left) / aw
        val scaleY = (b.bottom - b.top) / ah
        return scaleX in .8f..1.25f && scaleY in .8f..1.25f &&
            abs((a.left + a.right - b.left - b.right) / 2) <= aw * .15f &&
            abs((a.top + a.bottom - b.top - b.bottom) / 2) <= ah * .15f
    }
}
