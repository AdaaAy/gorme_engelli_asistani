package dev.adim.core

import kotlin.math.*

/**
 * Surface warnings of the main guidance screen, from the same raw depth pairs as the beeps.
 * Recently measured floor is labelled through the pose of the camera image that produced the mask,
 * so a mask that took half a second still lands on the right place. The result can only add a
 * warning. No result says nothing about the path. Counts are those of [Navigator].
 * A road usually lies below the pavement, so for the road warning alone ground up to [LOW] lower and
 * [ROAD_REACH] ahead counts too. All other warnings keep the walking level and 2.9 m.
 */
class SurfaceWatch(private val radius:Float) {
    data class Look(val cells:Int,val roads:Int,val seen:Risk?,val risk:Risk?,val maskAgeMs:Long,
                    /** Measured ground below the walking level, and how much of it is road. */
                    val low:Int=0,val lowRoads:Int=0)
    private class Low(var t:Long,var sum:Float,var n:Int)
    /** A road beside the pavement must not reject the pavement. Tables and seats are higher than this. */
    private val floor=FloorGuard(LOW+.05f)
    private val spots=HashMap<Long,Long>()
    private val lower=HashMap<Long,Low>()
    private var session=0
    private var seen:Risk?=null
    private var seenMask=0L
    private var confirmed=false

    @Synchronized fun clear() { floor.clear(); spots.clear(); lower.clear(); forget() }
    private fun forget() { seen=null; seenMask=0L; confirmed=false }

    /** Raw measured depth only. Null when the floor or a recent mask is missing. */
    @Synchronized fun add(cloud:Cloud,mask:Semantics?,clock:Long):Look? {
        val v=cloud.view
        val o=v.origin
        val t=cloud.stamp
        if(v.session!=session) { clear(); session=v.session }
        if(v.horizon<.60f) { forget(); return null }
        floor.update(cloud)
        val g=floor.at(v,t)
        if(g==null) { spots.clear(); lower.clear(); forget(); return null }
        for(p in cloud.points) {
            val h=g.height(p)
            if(abs(h)<=.055f) spots[key(p.x,p.z)]=t
            else if(h<0f && h>=-LOW) lower.getOrPut(key(p.x,p.z)) { Low(t,0f,0) }.also {
                if(it.t!=t) { it.t=t; it.sum=0f; it.n=0 }
                it.sum+=h; it.n++ }
        }
        spots.values.removeAll { t-it>KEEP }
        lower.values.removeAll { t-it.t>KEEP }
        val sem=mask?.takeIf { val a=it.lens.view.origin
            it.lens.view.session==v.session && clock-it.arrivalNs in 0L..MASK_AGE && hypot(a.x-o.x,a.z-o.z)<1.5f }
        if(sem==null) { forget(); return null }
        var cells=0
        val count=IntArray(Surface.COUNT)
        var far=0
        var farRoads=0
        var low=0
        var lowRoads=0
        for(k in spots.keys) {
            val x=((k shr 32).toInt()+.5f)/10
            val z=(k.toInt()+.5f)/10
            val f=v.ahead(x-o.x,z-o.z)
            if(f !in .08f..ROAD_REACH || abs(v.right(x-o.x,z-o.z))>radius) continue
            val y=g.level(Point(x,o.y,z))
            val label=sem.lens.label(Point(x,y,z),sem.mask).coerceIn(0,Surface.COUNT-1)
            if(f<=2.9f) { cells++; count[label]++ } else { far++; if(label==1) farRoads++ }
        }
        for((k,l) in lower) {
            if(k in spots) continue
            val x=((k shr 32).toInt()+.5f)/10
            val z=(k.toInt()+.5f)/10
            if(v.ahead(x-o.x,z-o.z) !in .08f..ROAD_REACH || abs(v.right(x-o.x,z-o.z))>radius) continue
            low++
            if(sem.lens.label(Point(x,g.level(Point(x,o.y,z))+l.sum/l.n,z),sem.mask)==1) lowRoads++
        }
        fun road(roads:Int,all:Int)=all>=5 && roads>=4 && roads>=all*.35f
        // Lower ground is also judged alone. The pavement in front of the kerb would otherwise hide it.
        val road=road(count[1],cells) || road(count[1]+farRoads+lowRoads,cells+far+low) || road(lowRoads,low)
        val now=when {
            road -> Risk.ROAD
            cells<5 -> null
            count[Surface.STAIRS]>=3 -> Risk.STAIRS
            count[3]+count[4]+count[Surface.CROSSING]>=4 -> Risk.CROSSING
            count[5]>=3 -> Risk.CURB
            count[6]>=3 -> Risk.CURB_CUT
            else -> null
        }
        // One mask is never enough. The same mask may be used again for new depth, but counts once.
        if(now==null || now!=seen) confirmed=false
        else if(sem.captureNs!=seenMask) confirmed=sem.captureNs-seenMask in 1..GAP
        if(now!=seen || sem.captureNs!=seenMask) { seen=now; seenMask=sem.captureNs }
        return Look(cells,count[1],now,now.takeIf { confirmed },(clock-sem.arrivalNs)/1_000_000,low,lowRoads)
    }
    private fun key(x:Float,z:Float)=(floor(x*10).toLong() shl 32) or (floor(z*10).toLong() and 0xffffffffL)

    companion object {
        /** From the camera image to the use of its mask. */
        const val MASK_AGE=1_000_000_000L
        private const val GAP=1_000_000_000L
        private const val KEEP=1_000_000_000L
        /** Kerb height and a little more. Deeper than this is a drop, which the beeps handle. */
        const val LOW=.30f
        const val ROAD_REACH=4f
        const val HEADER="time_ns,depth_ns,cells,roads,seen,risk,mask_age_ms,low,low_roads"
    }
}
