package tr.edu.gormeasistani

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import java.util.Locale

data class OverlayBox(val rect: RectF, val label: String, val score: Float, val trackId: Long)

class OverlayView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var boxes: List<OverlayBox> = emptyList()
    private var captured = 0L
    private var withDistances = false
    var distanceProvider: ((List<Long>, Long) -> Map<Long, DistanceReading>)? = null
    fun update(value: List<OverlayBox>, timestamp: Long, showDistances: Boolean = false) {
        boxes = value
        captured = timestamp
        withDistances = showDistances
        invalidate()
    }
    fun clear() { boxes = emptyList(); captured = 0; invalidate() }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val now = SystemClock.elapsedRealtime()
        if (!Freshness.fresh(now, captured, Freshness.BOX_MAX_AGE_MS)) return
        val distances = if (withDistances) distanceProvider?.invoke(boxes.map { it.trackId }, now).orEmpty() else emptyMap()
        for (box in boxes) {
            val rect = box.rect
            val reading = distances[box.trackId]
            val label = box.label + if (!withDistances) " · %${(box.score * 100).toInt()}" else
                if (reading == null) " · mesafe bekleniyor" else reading.estimate.meters?.let {
                    " · ≈ ${String.format(Locale.forLanguageTag("tr-TR"), "%.1f", it)} m"
                } ?: " · mesafe belirsiz"
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2 * resources.displayMetrics.density
            paint.color = Color.rgb(55, 240, 180)
            canvas.drawRect(rect, paint)
            paint.style = Paint.Style.FILL
            paint.textSize = 15 * resources.displayMetrics.scaledDensity
            val x = rect.left.coerceIn(0f, (width - paint.measureText(label) - 12).coerceAtLeast(0f))
            val y = (rect.top - 8).coerceAtLeast(paint.textSize + 5)
            paint.color = Color.argb(210, 0, 25, 35)
            canvas.drawRect(x, y - paint.textSize, x + paint.measureText(label) + 10, y + 5, paint)
            paint.color = Color.WHITE
            canvas.drawText(label, x + 5, y, paint)
        }
        if (withDistances) {
            paint.style = Paint.Style.FILL
            paint.textSize = 13 * resources.displayMetrics.scaledDensity
            val oldest = distances.values.minOfOrNull { it.capturedAt }
            val label = oldest?.let { "Mesafeler gecikmeli · en eski ${now - it} ms" } ?: "Mesafeler arka planda hesaplanıyor"
            paint.color = Color.argb(210, 0, 25, 35)
            canvas.drawRect(0f, height - paint.textSize - 18, paint.measureText(label) + 20, height.toFloat(), paint)
            paint.color = Color.WHITE
            canvas.drawText(label, 10f, height - 9f, paint)
        }
    }
}
