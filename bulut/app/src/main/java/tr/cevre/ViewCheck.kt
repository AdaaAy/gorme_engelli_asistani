package tr.cevre

import java.nio.ByteBuffer
import kotlin.math.abs

enum class Match { SIMILAR, CHANGED, UNKNOWN }
data class Sample(val at:Long, val rotation:Int, val light:IntArray)

// Sample Y only. No face, object, motion, or depth inference.
fun sampleY(at:Long,rotation:Int,pixels:ByteBuffer,width:Int,height:Int,row:Int,stride:Int):Sample {
    val grid = IntArray(32*24) { i ->
        val x = (2*(i%32)+1)*width/64
        val y = (2*(i/32)+1)*height/48
        pixels.get(y*row+x*stride).toInt() and 255
    }
    return Sample(at,rotation,grid)
}

internal fun different(a:Sample,b:Sample):Boolean {
    if (a.rotation != b.rotation) return true
    val tiles = IntArray(12)
    var total = 0
    for (i in a.light.indices) {
        if (abs(a.light[i]-b.light[i]) < 32) continue
        if (++total >= 116 || ++tiles[i/256*4 + i%32/8] >= 26) return true
    }
    return false
}

class ViewWindow {
    private val frames = ArrayDeque<Sample>()
    @Synchronized fun add(sample:Sample) {
        frames.add(sample)
        while (frames.size > 64 || frames.first().at < sample.at-9000) frames.removeFirst()
    }
    @Synchronized fun check(from:Long,now:Long,exact:Boolean = true):Match {
        val base = frames.lastOrNull { it.at <= from } ?: return Match.UNKNOWN
        if ((exact && base.at != from) || from-base.at > 500) return Match.UNKNOWN
        var previous = base.at
        var change = false
        for (f in frames) {
            if (f.at <= base.at || f.at > now) continue
            if (f.at-previous > 750) return Match.UNKNOWN
            previous = f.at
            if (different(base,f)) change = true
        }
        if (previous == base.at || now-previous > 750) return Match.UNKNOWN
        return if (change) Match.CHANGED else Match.SIMILAR
    }
}

class DelayStudy {
    private val windows = listOf(4,5,7).associateWith { IntArray(Match.entries.size) }
    fun observe(history:ViewWindow,now:Long) {
        windows.forEach { (s,n) -> n[history.check(now-s*1000,now,false).ordinal]++ }
    }
    fun summary() = windows.entries.joinToString("\n") { (s,n) ->
        val changed = n[Match.CHANGED.ordinal]
        "$s saniyede ${n[Match.SIMILAR.ordinal]+changed} ölçümden $changed tanesinde kadraj değişti. " +
            "${n[Match.UNKNOWN.ordinal]} ölçüm eksik."
    }
}
