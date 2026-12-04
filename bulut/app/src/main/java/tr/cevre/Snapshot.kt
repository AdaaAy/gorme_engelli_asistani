package tr.cevre

import android.content.Context
import android.graphics.*
import android.view.View

class Snapshot(context: Context) : View(context) {
    var result: ResultFrame? = null
        set(value) { if (field !== value) { field = value; invalidate() } }
    private val rect = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    override fun onDraw(canvas: Canvas) {
        val r = result ?: return
        val bmp = r.frame.image
        val scale = minOf(width.toFloat()/bmp.width, height.toFloat()/bmp.height)
        val w = scale*bmp.width
        val h = scale*bmp.height
        val l = (width-w)/2
        val t = (height-h)/2
        paint.style = Paint.Style.FILL
        rect.set(l,t,l+w,t+h)
        canvas.drawBitmap(bmp,null,rect,paint)
        if (!r.reply.scene.clear) return
        val d = resources.displayMetrics.density
        r.reply.scene.items.forEachIndexed { index,item ->
            item.box?.let { b ->
                rect.set(l+w*b.left/1000,t+h*b.top/1000,l+w*b.right/1000,t+h*b.bottom/1000)
                paint.style = Paint.Style.STROKE
                paint.color = Color.BLACK
                paint.strokeWidth = 4*d
                canvas.drawRect(rect,paint)
                paint.color = if (item.relation == Relation.other) Color.WHITE else Color.YELLOW
                paint.strokeWidth = 2*d
                canvas.drawRect(rect,paint)
                paint.style = Paint.Style.FILL

                val x = minOf(rect.left,width-25*d)
                val y = minOf(rect.top,height-25*d)
                canvas.drawRect(x,y,x+25*d,y+25*d,paint)
                paint.color = Color.BLACK
                paint.textSize = 15*d
                paint.typeface = Typeface.DEFAULT_BOLD
                canvas.drawText((index+1).toString(),x+5*d,y+16*d,paint)
            }
            item.point?.let { p ->
                val x = l+w*p.x/1000
                val y = t+h*p.y/1000
                paint.style = Paint.Style.FILL
                paint.color = Color.BLACK
                canvas.drawCircle(x,y,6*d,paint)
                paint.color = Color.CYAN
                canvas.drawCircle(x,y,4*d,paint)
                if (item.box == null) {
                    val lx = (x+5*d).coerceAtMost(width-26*d)
                    val ly = y.coerceAtMost(height-22*d)
                    canvas.drawRect(lx,ly,lx+26*d,ly+21*d,paint)
                    paint.textSize = 15*d
                    paint.color = Color.BLACK
                    canvas.drawText((index+1).toString(),lx+3*d,ly+16*d,paint)
                }
            }
        }
    }
}
