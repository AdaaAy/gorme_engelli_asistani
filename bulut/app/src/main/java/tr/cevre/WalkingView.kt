package tr.cevre

import android.content.Context
import android.graphics.*
import android.view.View

internal enum class WalkTone(val fill: Int, val ink: Int, val icon: Symbol) {
    ACTIVE(Leaf.mint, Leaf.ink, Symbol.Wave),
    WARNING(0xffffe9b0.toInt(), Leaf.ink, Symbol.Warning),
    CRITICAL(0xffbe1024.toInt(), Color.WHITE, Symbol.Octagon),
    PAUSED(0xffdce5d7.toInt(), Leaf.ink, Symbol.Pause),
    WAITING(Leaf.soft, Leaf.ink, Symbol.Wave)
}

internal data class WalkCard(val tone: WalkTone, val text: String, val finding: Finding? = null)

internal fun JourneyState.card(context: Context, now: Long): WalkCard {
    fun waiting(text: String) = WalkCard(WalkTone.WAITING, text)
    if (paused && ready) return WalkCard(WalkTone.PAUSED, context.getString(R.string.walk_paused))
    if (cameraLost) return WalkCard(WalkTone.CRITICAL,
        context.getString(if (ready) R.string.walk_interrupted else R.string.camera_initial_wait))
    if (!ready) return waiting(message.ifBlank { context.getString(R.string.preparing) })
    if (cameraWarning.isNotBlank()) return waiting(cameraWarning)
    if (delayNotice.isNotBlank()) return waiting(delayNotice)
    if (frame == null || now - frame.at !in 0..1400) return waiting(context.getString(R.string.walk_wait))
    val scene = visual?.takeIf {
        it.base.at == it.frame.at && now - it.base.at in 0..WALK_MAX_AGE_MS
    }?.scene ?: return waiting(context.getString(R.string.analysis_pending))
    if (!scene.clear) return waiting(context.getString(R.string.walk_poor))
    val obstacle = scene.items.filter { it.spatial?.priority == Priority.P1 }
        .maxByOrNull { if (it.uncertain) 0 else if (it.spatial?.impact == "full") 2 else 1 }
    if (obstacle != null) {
        val role = requireNotNull(obstacle.spatial)
        if (!obstacle.uncertain && role.impact == "full") {
            return WalkCard(WalkTone.CRITICAL, context.getString(R.string.walk_blocked, obstacle.name), obstacle)
        }
        return WalkCard(WalkTone.WARNING, if (obstacle.uncertain)
            context.getString(R.string.walk_possible, obstacle.name) else role.detail, obstacle)
    }
    return WalkCard(WalkTone.ACTIVE, context.getString(R.string.walk_active))
}

internal class WalkingView(context: Context) : View(context) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val destination = RectF()
    private var image: Bitmap? = null
    private var card: WalkCard? = null
    private val density = resources.displayMetrics.density
    private val pauseIcon = icon(Symbol.Pause, 44, Color.WHITE)

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun show(state: JourneyState, value: WalkCard) {
        // Kutu yalnızca modelin değerlendirdiği sağ panelin üstüne çizilir.
        val source = if (value.finding?.box != null) state.visual?.frame else
            state.frame?.takeIf { clock() - it.at in 0..1400 }
        val next = when {
            value.tone == WalkTone.PAUSED && card?.tone == WalkTone.PAUSED -> image
            value.tone == WalkTone.PAUSED -> image?.let { Bitmap.createScaledBitmap(it, 16, 16, true) }
            else -> source?.upright
        }
        if (next === image && card == value) return
        image = next
        card = value
        invalidate()
    }

    fun clear() {
        image = null
        card = null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Leaf.ink)
        val value = card ?: return
        val bitmap = image
        if (bitmap != null) {
            val box = value.finding?.box
            val sx = width.toFloat() / bitmap.width
            val sy = height.toFloat() / bitmap.height
            val scale = if (box == null) maxOf(sx, sy) else minOf(sx, sy)
            val w = scale * bitmap.width
            val h = scale * bitmap.height
            val left = (width - w) / 2
            val top = (height - h) / 2
            destination.set(left, top, left + w, top + h)
            brush.style = Paint.Style.FILL
            brush.color = Color.WHITE
            canvas.drawBitmap(bitmap, null, destination, brush)
            if (box != null) {
                destination.set(left + w * box.left / 1000, top + h * box.top / 1000,
                    left + w * box.right / 1000, top + h * box.bottom / 1000)
                val red = value.tone == WalkTone.CRITICAL
                val color = if (red) value.tone.fill else 0xffffc52c.toInt()
                brush.style = Paint.Style.STROKE
                brush.strokeWidth = 6 * density
                brush.color = if (red) Color.WHITE else Leaf.ink
                canvas.drawRoundRect(destination, 8*density, 8*density, brush)
                brush.strokeWidth = 4 * density
                brush.color = color
                canvas.drawRoundRect(destination, 8*density, 8*density, brush)
                val name = value.finding.name
                brush.style = Paint.Style.FILL
                brush.textSize = android.util.TypedValue.applyDimension(
                    android.util.TypedValue.COMPLEX_UNIT_SP, 16f, resources.displayMetrics)
                brush.typeface = Typeface.DEFAULT_BOLD
                val tw = brush.measureText(name) + 16*density
                val th = brush.descent() - brush.ascent() + 8*density
                if (tw <= width && destination.top >= th) {
                    val x = destination.left.coerceIn(0f, width - tw)
                    val y = destination.top - th
                    canvas.drawRoundRect(x, y, x + tw, y + th, 5*density, 5*density, brush)
                    brush.color = if (red) Color.WHITE else Leaf.ink
                    canvas.drawText(name, x + 8*density, y + 4*density - brush.ascent(), brush)
                }
            }
        }
        if (value.tone == WalkTone.PAUSED) {
            canvas.drawColor(0x66000000)
            brush.style = Paint.Style.FILL
            brush.color = 0xaa000000.toInt()
            canvas.drawCircle(width/2f, height/2f, 40*density, brush)
            canvas.save()
            canvas.translate((width - pauseIcon.bounds.width()) / 2f, (height - pauseIcon.bounds.height()) / 2f)
            pauseIcon.draw(canvas)
            canvas.restore()
        }
    }
}
