package dev.adim.core

import kotlin.math.*

// Snap values within 1 µm of a bin edge before flooring, on both sides of the origin.
private fun bin(value:Float)=floor(value*10f+.00001f).toInt()

enum class Band(val title:String) {
    UNKNOWN("Ölçüm yok"), FLOOR("Zemin"), DROP("Seviye düşüşü"), LOW("Alçak engel"),
    BODY("Gövde hizası"), HEAD("Baş hizası"), UNRESOLVED("Yakın yüzey")
}

data class Cell(
    val x:Float, val z:Float, val band:Band, val height:Float,
    val surface:Int, val confirmed:Boolean, val fresh:Boolean
) {
    val solid get() = band!=Band.FLOOR && band!=Band.UNKNOWN
}
data class Blip(val side:Float,val forward:Float,val band:Band,val surface:Int,val fresh:Boolean)
private class Evidence {
    var last=0L
    var hits=0
    var value=0f
    var activated=false
    fun touch(t:Long,h:Float) {
        hits=if(t-last in 1..350_000_000L) min(4,hits+1) else 1
        last=t
        value=h
        activated=hits>=2
    }
}
private class Column(val x:Float,val z:Float) {
    val layers = Array(Band.entries.size) { Evidence() }
    val count = IntArray(layers.size)
    val heights = FloatArray(layers.size)
    var roads=0
    var walks=0
    private var special=0
    var semanticStamp=0L
    var surface=0
    var touched=0L
    fun add(t:Long,band:Band,h:Float,semantic:Int) {
        if (touched!=t) {
            count.fill(0); heights.fill(0f); roads=0; walks=0; special=0
            touched=t
        }
        count[band.ordinal]++
        heights[band.ordinal]+=h
        if (band==Band.FLOOR) {
            if (semantic==1) roads++
            if (semantic==2) walks++
            if (semantic in 3 until Surface.COUNT && special!=Surface.STAIRS) special=semantic
        }
    }
    fun integrate(t:Long,semanticTime:Long?) {
        for (i in count.indices) {
            if (count[i]>=2) layers[i].touch(t,heights[i]/count[i])
        }
        if (semanticTime!=null && count[Band.FLOOR.ordinal]>=2) {
            val total=count[Band.FLOOR.ordinal]
            surface=when {
                roads*3>=total -> 1
                special>0 -> special
                walks*4>=total*3 && roads==0 -> 2
                else -> 0
            }
            semanticStamp=semanticTime
        }
    }
}

/** 10 cm X/Z bins with independent vertical layers, in an AR anchor coordinate system. */
internal class LocalMap {
    private val bins = HashMap<Long,Column>()
    fun clear() = bins.clear()
    fun update(c: Cloud, floor: Ground?, semantic: Semantics?):List<Cell> {
        val o=c.view.origin
        val t=c.stamp
        val output=ArrayList<Cell>()
        for (p in c.points) {
            if (abs(p.x-o.x)>3.5f || abs(p.z-o.z)>5f) continue
            val h=floor?.height(p) ?: (p.y-o.y)
            val band=when {
                floor==null -> if(h in -.60f.. .70f) Band.UNRESOLVED else continue
                h in -1.2f..-.105f -> Band.DROP
                abs(h)<=.055f -> Band.FLOOR
                h in .085f..<.40f -> Band.LOW
                h in .40f..<1.48f -> Band.BODY
                h in 1.48f..2.18f -> Band.HEAD
                else -> continue
            }
            val ix=bin(p.x)
            val iz=bin(p.z)
            val key=(ix.toLong() shl 32) or (iz.toLong() and 0xffffffffL)
            val col=bins.getOrPut(key) { Column((ix+.5f)/10,(iz+.5f)/10) }
            val label=if (band==Band.FLOOR && semantic!=null) semantic.lens.label(p,semantic.mask) else 0
            col.add(t,band,h,label)
        }
        val iterator=bins.values.iterator()
        while (iterator.hasNext()) {
            val col=iterator.next()
            if (t-col.touched>900_000_000L) { iterator.remove(); continue }
            if (col.touched==t) col.integrate(t,semantic?.captureNs)
            for (band in Band.entries) {
                val e=col.layers[band.ordinal]
                val limit=if (band==Band.FLOOR) 500_000_000L else 350_000_000L
                if (e.last==0L || t-e.last>limit) continue
                val label=if (band==Band.FLOOR && semantic!=null &&
                    col.semanticStamp==semantic.captureNs && t-col.semanticStamp<=300_000_000L) col.surface else 0
                output.add(Cell(col.x,col.z,band,e.value,label,e.activated,e.last==t))
            }
        }
        return output
    }
}

internal data class Cluster(val parts:List<Cell>,val x:Float,val z:Float,val band:Band)
internal data class Track(val cluster:Cluster,val vx:Float,val vz:Float,val hits:Int) {
    val moving get() = hits>=3 && hypot(vx,vz)>.28f
}

/** Short-lived position association. Does not assign object identity or category. */
internal class Motion {
    private var last=emptyList<Track>()
    private var lastTime=0L
    private var origin:Point?=null
    var vx=0f; private set
    var vz=0f; private set
    var samples=0; private set

    fun reset() {
        origin=null; lastTime=0; last=emptyList()
        vx=0f; vz=0f; samples=0
    }

    fun update(t:Long,o:Point,cells:List<Cell>):List<Track> {
        val dt=(t-lastTime)/1e9f
        val previous=origin
        if (previous!=null && dt in .025f.. .36f) {
            vx=.65f*vx+.35f*(o.x-previous.x)/dt
            vz=.65f*vz+.35f*(o.z-previous.z)/dt
            samples++
        } else reset()
        origin=o; lastTime=t
        val available=last.toMutableList()
        val tracks=clusters(cells).sortedBy { hypot(it.x-o.x,it.z-o.z) }.mapIndexed { index,cluster ->
            if(index>=128) return@mapIndexed Track(cluster,0f,0f,1)
            val prior=available.filter { it.cluster.band==cluster.band }.minByOrNull {
                hypot(it.cluster.x+it.vx*dt-cluster.x,it.cluster.z+it.vz*dt-cluster.z)
            }
            if (prior!=null && hypot(cluster.x-prior.cluster.x,cluster.z-prior.cluster.z)<min(.55f,.09f+dt*3f)) {
                available.remove(prior)
                val dx=(cluster.x-prior.cluster.x)/dt
                val dz=(cluster.z-prior.cluster.z)/dt
                Track(cluster,.45f*prior.vx+.55f*dx,.45f*prior.vz+.55f*dz,prior.hits+1)
            } else Track(cluster,0f,0f,1)
        }
        last=tracks.take(128)
        return tracks
    }

    private fun clusters(cells: List<Cell>):List<Cluster> {
        val groups=ArrayList<Cluster>()
        fun key(x:Int,z:Int)= (x.toLong() shl 32) xor (z.toLong() and 0xffffffffL)
        for ((band,points) in cells.filter { it.solid && it.fresh }.groupBy { it.band }) {
            val index=points.associateBy { key(bin(it.x),bin(it.z)) }.toMutableMap()
            for (p in points) {
                if (index.remove(key(bin(p.x),bin(p.z)))==null) continue
                val parts=arrayListOf(p)
                var i=0
                while (i<parts.size) {
                    val q=parts[i++]
                    val x=bin(q.x)
                    val z=bin(q.z)
                    for (a in -1..1) for (b in -1..1) index.remove(key(x+a,z+b))?.let(parts::add)
                }
                groups.add(Cluster(parts,parts.sumOf { it.x.toDouble() }.toFloat()/parts.size,
                    parts.sumOf { it.z.toDouble() }.toFloat()/parts.size,band))
            }
        }
        return groups
    }
}
