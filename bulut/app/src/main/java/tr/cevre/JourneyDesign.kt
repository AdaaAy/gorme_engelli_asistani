package tr.cevre

import android.content.Context
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.View
import android.widget.TextView
import androidx.core.graphics.PathParser
import kotlin.random.Random

internal object Leaf {
    val ink = Color.rgb(8, 32, 0)
    val green = Color.rgb(64, 102, 46)
    val mint = Color.rgb(192, 239, 166)
    val soft = Color.rgb(241, 245, 238)
    val line = Color.rgb(108, 132, 96)
}

internal enum class Symbol(val data: String) {
    Warning("M12 3L22 21H2Z M12 9v5 M12 17v.2"),
    Octagon("M8 2h8l6 6v8l-6 6H8l-6-6V8z M12 7v6 M12 16v.2"),
    Voice("M9 6a3 3 0 0 1 6 0v6a3 3 0 0 1-6 0z M5 11v1a7 7 0 0 0 14 0v-1 M12 19v3"),
    Search("M17 10a7 7 0 1 1-14 0a7 7 0 1 1 14 0 M15 15l6 6"),
    Walk("M14 4a1.6 1.6 0 1 0 .01 0 M5 13l2-4 5-2 4 5 4 1 M12 7l-2 7 5 3 1 5 M10 14l-2 5-4 3"),
    Bus("M5 18V6Q5 3 9 3h6q4 0 4 3v12z M5 12h14 M5 6h14 M8 15h1 M15 15h1 M7 18v3 M17 18v3"),
    Settings("M10 2h4l.6 2.5 2 .9 2.3-1.2 2 3.5-2 1.7.1 2.6 2.3 1.5-1.6 3.8-2.6-.3-1.8 1.6-.3 3H9l-.5-2.8-2-1.4-2.6.4-1.6-3.9L4.5 12V9.5L3 7.7l2-3.5 2.4 1.2 2-.9z M15.5 12a3.5 3.5 0 1 1-7 0a3.5 3.5 0 1 1 7 0"),
    History("M3 5v5h5 M3 10a9 9 0 1 1 1 7 M12 7v5l4 2"),
    Map("M2 5l7-3 6 3 7-3v17l-7 3-6-3-7 3z M9 2v17 M15 5v17"),
    Pin("M12 22Q4 14 4 10a8 8 0 1 1 16 0q0 4-8 12z M15 10a3 3 0 1 1-6 0a3 3 0 1 1 6 0"),
    Locate("M20 12a8 8 0 1 1-16 0a8 8 0 1 1 16 0 M12 1v3 M12 20v3 M1 12h3 M20 12h3 M14 12a2 2 0 1 1-4 0a2 2 0 1 1 4 0"),
    Back("M21 12H3 M11 4l-8 8 8 8"), Next("M3 12h18 M13 4l8 8-8 8"),
    Pause("M8 5v14 M16 5v14"), Play("M6 4l13 8-13 8z"), Stop("M5 5h14v14H5z"),
    Wave("M3 10v4 M7 6v12 M12 2v20 M17 6v12 M21 10v4"),
    Logo("M1 12v3 M4 9v9 M20 9v9 M23 12v3 M12 19Q7 12 7 9a5 5 0 0 1 10 0q0 3-5 10 M13 9a1 1 0 1 1-2 0a1 1 0 1 1 2 0")
}

internal fun View.icon(symbol: Symbol, size: Int = 26, color: Int = Leaf.ink): Drawable {
    val path = PathParser.createPathFromPathData(symbol.data)
    val pixels = (size * resources.displayMetrics.density).toInt()
    val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = if (symbol == Symbol.Stop || symbol == Symbol.Play) Paint.Style.FILL else Paint.Style.STROKE
        strokeWidth = if (symbol == Symbol.Pause) 4f else 2f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    return object : Drawable() {
        override fun draw(canvas: Canvas) {
            canvas.save()
            canvas.translate(bounds.left.toFloat(), bounds.top.toFloat())
            canvas.scale(pixels / 24f, pixels / 24f)
            if (symbol == Symbol.Voice) {
                canvas.drawCircle(12f, 12f, 12f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = Leaf.mint })
                canvas.translate(4f, 4f)
                canvas.scale(2f / 3, 2f / 3)
            }
            canvas.drawPath(path, pen)
            canvas.restore()
        }
        override fun setAlpha(alpha: Int) { pen.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { pen.colorFilter = filter }
        @Deprecated("Drawable") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }.apply { setBounds(0, 0, pixels, pixels) }
}

internal fun TextView.leading(symbol: Symbol, size: Int = 26, color: Int = Leaf.ink) {
    compoundDrawablePadding = (10 * resources.displayMetrics.density).toInt()
    setCompoundDrawablesRelative(icon(symbol, size, color), null, null, null)
}

// Dekoratif şehir çizimi. GPS, rota ve canlı konum verisi içermez.
internal class CityIllustration(context: Context, private val preview: Boolean) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val street = PathParser.createPathFromPathData("M-10 290L85 224L156 213L181 126L275 120L310 51L415 37 M76 -15L128 94L181 126L250 228L246 330 M-10 110L128 94L201 -10 M415 245L326 234L275 120L263 -15")
    private val park = PathParser.createPathFromPathData("M-15 127L122 109L165 134L142 201L77 212L-15 273Z M298 117L323 63L420 53L420 199L340 218Z")
    private val pin = PathParser.createPathFromPathData("M0 0Q-16 -18 -16 -27A16 16 0 1 1 16 -27Q16 -18 0 0")
    private val blocks = Path()
    private val trees = Path()
    private val sample = PathParser.createPathFromPathData("M85 224L156 213L181 126L275 120L310 51")
    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        val random = Random(37)
        repeat(50) {
            trees.addCircle(random.nextInt(0, 400).toFloat(), random.nextInt(0, 300).toFloat(),
                random.nextInt(3, 10).toFloat(), Path.Direction.CW)
        }
        for (x in -6..12) for (y in -5..14) {
            val left = x * 46f
            val top = y * 31f
            blocks.addRoundRect(left, top, left + random.nextInt(29, 44), top + 26, 3f, 3f, Path.Direction.CW)
        }
    }
    override fun onDraw(c: Canvas) {
        c.drawColor(0xffdae7cd.toInt())
        c.save()
        c.scale(width / 400f, height / 300f)
        c.save()
        c.rotate(-27f, 200f, 150f)
        paint.style = Paint.Style.FILL
        paint.color = 0xffc9dcbf.toInt()
        c.drawPath(blocks, paint)
        paint.color = 0xfff7faf3.toInt()
        paint.strokeWidth = 4f
        for (x in -5..12) c.drawLine(x*46f-2, -150f, x*46f-2, 480f, paint)
        for (y in -4..14) c.drawLine(-180f, y*31f-2, 600f, y*31f-2, paint)
        c.restore()
        paint.color = 0xffb6d99c.toInt()
        c.drawPath(park, paint)
        c.save()
        c.clipPath(park)
        paint.color = 0xff9ac781.toInt()
        c.drawPath(trees, paint)
        paint.color = 0xffdfedcf.toInt()
        paint.strokeWidth = 4f
        c.drawLine(0f, 205f, 130f, 108f, paint)
        c.drawLine(350f, 60f, 345f, 225f, paint)
        c.restore()
        paint.style = Paint.Style.STROKE
        paint.strokeJoin = Paint.Join.ROUND
        paint.strokeWidth = 13f
        paint.color = Color.WHITE
        c.drawPath(street, paint)
        paint.strokeWidth = 2f
        paint.color = 0xffe5ecdf.toInt()
        c.drawPath(street, paint)
        if (preview) {
            paint.color = Leaf.green
            paint.strokeWidth = 7f
            c.drawPath(sample, paint)
            paint.style = Paint.Style.FILL
            paint.color = 0x553d8a17
            c.drawCircle(85f, 224f, 23f, paint)
            paint.color = Color.WHITE
            c.drawCircle(85f, 224f, 14f, paint)
            paint.color = Leaf.green
            c.drawCircle(85f, 224f, 9f, paint)
        }
        c.restore()
        c.save()
        c.translate(width * (if (preview) .775f else .52f), height * (if (preview) .17f else .53f))
        val scale = resources.displayMetrics.density * .9f
        c.scale(scale, scale)
        paint.style = Paint.Style.FILL
        paint.color = Leaf.ink
        c.drawPath(pin, paint)
        paint.color = Color.WHITE
        c.drawCircle(0f, -27f, 6f, paint)
        c.restore()
    }
}
