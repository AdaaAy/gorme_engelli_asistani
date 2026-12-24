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

    fun clear() { last=null; votes=0; confirmed=null }
    /** Measured raw points only. */
    fun update(cloud:Cloud) {
        val t=cloud.stamp
        val o=cloud.view.origin
        if(cloud.view.session!=session) { clear(); session=cloud.view.session }
        val g=GroundFit.find(cloud,confirmed) ?: return
        // A table or seat can look like a floor, but then the real floor shows below it.
        if(g.height(o)<.9f || cloud.points.count { g.height(it)< -HEIGHT }>cloud.points.size*.08f) { clear(); return }
        val old=last
        if(old==null || t-seenAt>1_500_000_000L || kotlin.math.abs(old.level(o)-g.level(o))>.06f) { votes=0; since=t }
        votes++
        last=g
        seenAt=t
        if(votes>=3 && t-since>=250_000_000L) { confirmed=g; confirmedAt=t }
    }
    fun at(session:Int,t:Long):Ground? = confirmed?.takeIf { session==this.session && t-confirmedAt<=2_500_000_000L }

    companion object { const val HEIGHT=.15f }
}
