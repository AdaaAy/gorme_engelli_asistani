package tr.cevre

import android.graphics.*
import java.io.ByteArrayOutputStream

internal const val MAX_WALK_FRAME_GAP_MS = 1400L

/** Only the two timestamped pictures used by the active request plus the current pair are retained. */
internal data class WalkFrame(val at: Long, val upright: Bitmap, val axis: Float?)
internal class WalkFrames {
    private var previous: WalkFrame? = null
    private var recent: WalkFrame? = null
    @Synchronized fun add(frame: WalkFrame) {
        previous = recent
        recent = frame
    }
    @Synchronized fun clear() { previous = null; recent = null }
    @Synchronized fun pair(now: Long): Pair<WalkFrame, WalkFrame>? {
        val a = previous ?: return null
        val b = recent ?: return null
        return if (b.at - a.at in 500..MAX_WALK_FRAME_GAP_MS && now - b.at in 0..1400 &&
            a.upright.width == b.upright.width && a.upright.height == b.upright.height) a to b else null
    }
}
internal fun walkImage(raw: Bitmap, rotation: Int): Bitmap {
    val scale = minOf(1f, 480f / maxOf(raw.width, raw.height))
    val matrix = Matrix().apply { postRotate(rotation.toFloat()); postScale(scale, scale) }
    val upright = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
    return if (upright === raw) raw.copy(Bitmap.Config.ARGB_8888, false) else upright
}

internal fun walkPacket(a: WalkFrame, b: WalkFrame): ByteArray {
    val width = b.upright.width
    val height = b.upright.height
    val pair = Bitmap.createBitmap(width * 2 + 4, height, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(pair)
        canvas.drawColor(Color.DKGRAY)
        for ((index, frame) in listOf(a, b).withIndex()) {
            val left = index * (width + 4)
            canvas.drawBitmap(frame.upright, null, Rect(left, 0, left + width, height), null)
        }
        return ByteArrayOutputStream().use { out ->
            check(pair.compress(Bitmap.CompressFormat.JPEG, 78, out))
            out.toByteArray()
        }
    } finally { pair.recycle() }
}
