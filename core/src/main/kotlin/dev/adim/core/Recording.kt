package dev.adim.core

import java.io.DataInputStream
import java.io.DataOutputStream
import kotlin.math.roundToInt

/** Private clip format. Anchor-local positions only. A different anchor starts a new session. */
object Recording {
    private const val MAGIC=0x41444932
    private fun writeView(s:DataOutputStream,view:View) {
        s.writeInt(MAGIC)
        s.writeInt(view.session)
        view.matrix().forEach(s::writeFloat)
    }
    private fun readView(s:DataInputStream):View {
        require(s.readInt()==MAGIC) { "Bilinmeyen kayıt biçimi" }
        val epoch=s.readInt()
        return View(FloatArray(16){s.readFloat()},epoch)
    }
    fun writeLens(s:DataOutputStream,l:Lens,stamp:Long) {
        writeView(s,l.view)
        s.writeLong(stamp)
        s.writeFloat(l.k.fx); s.writeFloat(l.k.fy); s.writeFloat(l.k.cx); s.writeFloat(l.k.cy)
        s.writeInt(l.width); s.writeInt(l.height); s.writeInt(l.rotation)
    }
    fun readLens(s:DataInputStream):Pair<Lens,Long> {
        val v=readView(s)
        val t=s.readLong()
        val k=Calibration(s.readFloat(),s.readFloat(),s.readFloat(),s.readFloat())
        return Lens(v,k,s.readInt(),s.readInt(),s.readInt()) to t
    }
    fun writeFrame(s:DataOutputStream,frame:Cloud) {
        writeView(s,frame.view)
        s.writeLong(frame.stamp)
        s.writeFloat(frame.coverage)
        s.writeInt(frame.points.size)
        val o=frame.view.origin
        for(p in frame.points) {
            s.writeShort(((p.x-o.x)*1000).roundToInt())
            s.writeShort(((p.y-o.y)*1000).roundToInt())
            s.writeShort(((p.z-o.z)*1000).roundToInt())
        }
    }
    fun readFrame(s:DataInputStream):Cloud {
        val v=readView(s)
        val t=s.readLong()
        val coverage=s.readFloat()
        val count=s.readInt()
        require(count in 0..40000 && coverage in 0f..1f)
        val o=v.origin
        val points=List(count) { Point(o.x+s.readShort()*.001f,o.y+s.readShort()*.001f,o.z+s.readShort()*.001f) }
        return Cloud(t,v,points,coverage)
    }
}

data class TimedMask(val s:Semantics,val ready:Long)

/** Replays measured inference time on the sensor timeline. Never consumes a future result. */
class Replay(val masks:List<TimedMask>, settings:Settings) {
    private val nav=Navigator(settings)
    private val queue=masks.sortedBy { it.ready }
    private var i=0
    private var current:Semantics?=null
    fun next(c:Cloud):Scene? {
        while (i<queue.size && queue[i].ready<=c.stamp) {
            val s=queue[i++].s
            if (s.captureNs>(current?.captureNs ?: 0L)) current=s
        }
        return nav.update(c,current,c.stamp)
    }
}
