package dev.adim.core

import kotlin.math.*

/**
 * Surface warnings of the main guidance screen, from the same raw depth pairs as the beeps.
 * Recently measured floor is labelled through the pose of the camera image that produced the mask,
 * so a mask that took half a second still lands on the right place. The result can only add a
 * warning. No result says nothing about the path. Counts are those of [Navigator].
 */
class SurfaceWatch(private val radius:Float) {
    data class Look(val cells:Int,val roads:Int,val seen:Risk?,val risk:Risk?,val maskAgeMs:Long)
    private val floor=FloorGuard()
    private val spots=HashMap<Long,Long>()
    private var session=0
    private var seen:Risk?=null
    private var seenMask=0L
    private var confirmed=false

    @Synchronized fun clear() { floor.clear(); spots.clear(); forget() }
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
        if(g==null) { spots.clear(); forget(); return null }
        for(p in cloud.points) if(abs(g.height(p))<=.055f) spots[key(p.x,p.z)]=t
        spots.values.removeAll { t-it>KEEP }
        val sem=mask?.takeIf { val a=it.lens.view.origin
            it.lens.view.session==v.session && clock-it.arrivalNs in 0L..MASK_AGE && hypot(a.x-o.x,a.z-o.z)<1.5f }
        if(sem==null) { forget(); return null }
        var cells=0
        val count=IntArray(Surface.COUNT)
        for(k in spots.keys) {
            val x=((k shr 32).toInt()+.5f)/10
            val z=(k.toInt()+.5f)/10
            val f=v.ahead(x-o.x,z-o.z)
            if(f !in .08f..2.9f || abs(v.right(x-o.x,z-o.z))>radius) continue
            cells++
            val y=g.level(Point(x,o.y,z))
            count[sem.lens.label(Point(x,y,z),sem.mask).coerceIn(0,Surface.COUNT-1)]++
        }
        val now=when {
            cells<5 -> null
            count[1]>=4 && count[1]>=cells*.35f -> Risk.ROAD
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
        return Look(cells,count[1],now,now.takeIf { confirmed },(clock-sem.arrivalNs)/1_000_000)
    }
    private fun key(x:Float,z:Float)=(floor(x*10).toLong() shl 32) or (floor(z*10).toLong() and 0xffffffffL)

    companion object {
        /** From the camera image to the use of its mask. */
        const val MASK_AGE=1_000_000_000L
        private const val GAP=1_000_000_000L
        private const val KEEP=1_000_000_000L
        const val HEADER="time_ns,depth_ns,cells,roads,seen,risk,mask_age_ms"
    }
}
