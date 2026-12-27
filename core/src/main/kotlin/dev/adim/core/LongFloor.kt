package dev.adim.core

import kotlin.math.*

/**
 * A second way to know the floor while [FloorGuard] has none. At the start ARCore may measure everything about a third
 * too near. The floor is then closer than a hand-held tablet can be, looks like a table to [FloorGuard] and beeps.
 * Length tells them apart: a floor runs level through the walking lane for two metres and nothing lies below it.
 * It works on smoothed depth, so it only takes away what is flat. Whatever stands 15 cm above still warns.
 */
class LongFloor {
    private var last:Float?=null
    private var session=0
    private var seenAt=0L
    private var since=0L
    private var votes=0
    private var confirmedAt:Long?=null

    fun clear() { last=null; votes=0; confirmedAt=null }

    fun update(c:Cloud) {
        if(c.view.session!=session) { clear(); session=c.view.session }
        val y=level(c)
        // One look that shows something else ends it at once.
        if(y==null) { clear(); return }
        if(last.let { it==null || abs(it-y)>.08f } || c.stamp-seenAt>1_500_000_000L) { clear(); since=c.stamp }
        votes++; last=y; seenAt=c.stamp
        if(votes>=3 && c.stamp-since>=250_000_000L) confirmedAt=c.stamp
    }
    fun at(view:View,t:Long):Ground?=last?.takeIf { view.session==session && confirmedAt.let { a -> a!=null && t-a<=HOLD } }?.let { Ground(0f,0f,it,1f) }

    /** Height of a level surface long enough to be a floor, or null. */
    internal fun level(c:Cloud):Float? {
        val v=c.view; val o=v.origin
        if(v.horizon<.35f) return null
        val bins=IntArray(32)
        for(p in c.points) {
            val down=o.y-p.y
            if(down in LOWEST..<2.2f && v.ahead(p.x-o.x,p.z-o.z) in .3f..4.5f) bins[((down-LOWEST)/.05f).toInt().coerceIn(0,31)]++
        }
        val top=bins.indices.maxBy { bins[it]+bins.getOrElse(it+1) { 0 } }
        val about=o.y-LOWEST-(top+1)*.05f
        val flat=c.points.filter { abs(it.y-about)<=.08f && v.ahead(it.x-o.x,it.z-o.z)<=4.5f }
        if(flat.size<60) return null
        val y=flat.map { it.y }.sorted()[flat.size/2]
        if(c.points.count { it.y<y-FloorGuard.HEIGHT }>c.points.size*.02f) return null
        val on=IntArray(18); val all=IntArray(18)
        for(p in c.points) {
            val dx=p.x-o.x; val dz=p.z-o.z
            val i=floor(v.ahead(dx,dz)/STEP).toInt()
            if(i !in all.indices || abs(v.right(dx,dz))>.42f) continue
            all[i]++
            if(abs(p.y-y)<=.08f) on[i]++
        }
        var run=0; var best=0
        for(i in all.indices) { run=if(on[i]>=4 && on[i]*100>=all[i]*85) run+1 else 0; best=max(best,run) }
        return y.takeIf { best*STEP>=LENGTH }
    }
    companion object {
        /** Nearer to the camera than this it is a table, whatever its length. */
        const val LOWEST=.6f
        const val LENGTH=2f
        private const val STEP=.25f
        private const val HOLD=1_500_000_000L
    }
}
