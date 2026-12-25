package dev.adim.core

/**
 * Floor that may be ignored by the near warning. Looking down brings the floor itself under 1.5 m.
 * Anything uncertain returns null, and then the floor keeps counting as an obstacle.
 */
class FloorGuard {
    private var last:Ground?=null
    private var session=0
    private var seenAt=0L
    private var since=0L
    private var votes=0
    private var confirmed:Ground?=null
    private var confirmedAt=0L
    private var confirmedFrom:Point?=null

    fun clear() { last=null; votes=0; confirmed=null }
    /** Measured raw points only. */
    fun update(cloud:Cloud) {
        val t=cloud.stamp
        val o=cloud.view.origin
        if(cloud.view.session!=session) { clear(); session=cloud.view.session }
        val g=GroundFit.find(cloud,confirmed) ?: return
        // A table or seat can look like a floor, but then the real floor shows below it.
        if(g.height(o)<.9f || cloud.points.count { g.height(it)< -HEIGHT }>cloud.points.size*.08f) { clear(); return }
        // A held floor that new measurements contradict is dropped at once.
        if(confirmed?.let { kotlin.math.abs(it.level(o)-g.level(o))>.12f }==true) confirmed=null
        val old=last
        if(old==null || t-seenAt>1_500_000_000L || kotlin.math.abs(old.level(o)-g.level(o))>.06f) { votes=0; since=t }
        votes++
        last=g
        seenAt=t
        if(votes>=3 && t-since>=250_000_000L) { confirmed=g; confirmedAt=t; confirmedFrom=o }
    }
    /**
     * Raw depth is too sparse for a new fit when the tablet is held still. The anchor-relative floor
     * does not move, so it is kept near the place where it was measured. Holes and steps still count.
     */
    fun at(view:View,t:Long):Ground? = confirmed?.takeIf {
        val from=confirmedFrom
        view.session==session && t-confirmedAt<=HOLD && from!=null &&
            kotlin.math.hypot(view.origin.x-from.x,view.origin.z-from.z)<=REACH }

    companion object {
        const val HEIGHT=.15f
        const val DROP=.30f
        private const val HOLD=10_000_000_000L
        private const val REACH=1.5f
    }
}
