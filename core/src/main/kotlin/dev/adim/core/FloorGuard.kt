package dev.adim.core

/**
 * Floor that may be ignored by the near warning. Looking down brings the floor itself under 1.5 m.
 * Anything uncertain returns null, and then the floor keeps counting as an obstacle.
 * [below] is how far under a candidate the real floor must show to reject it. The beeps use the default.
 */
class FloorGuard(private val below:Float=HEIGHT) {
    private var last:Ground?=null
    private var session=0
    private var seenAt=0L
    private var since=0L
    private var votes=0
    private var confirmed:Ground?=null
    private var confirmedAt=0L
    private var confirmedFrom:Point?=null
    /** Where raw depth really measured the floor, in 10 cm squares: time of the last two measurements. */
    private val spots=HashMap<Long,LongArray>()

    fun clear() { last=null; votes=0; confirmed=null; spots.clear() }
    /** Measured raw points only. */
    fun update(cloud:Cloud) {
        val t=cloud.stamp
        val o=cloud.view.origin
        if(cloud.view.session!=session) { clear(); session=cloud.view.session }
        val g=GroundFit.find(cloud,confirmed)
        (g ?: confirmed)?.let { note(cloud,it) }
        if(g==null) return
        // A table or seat can look like a floor, but then the real floor shows below it.
        if(g.height(o)<.9f || cloud.points.count { g.height(it)< -below }>cloud.points.size*.08f) { clear(); return }
        // A held floor that new measurements contradict is dropped at once.
        if(confirmed?.let { kotlin.math.abs(it.level(o)-g.level(o))>.12f }==true) { confirmed=null; spots.clear() }
        val old=last
        if(old==null || t-seenAt>1_500_000_000L || kotlin.math.abs(old.level(o)-g.level(o))>.06f) { votes=0; since=t }
        votes++
        last=g
        seenAt=t
        if(votes>=3 && t-since>=250_000_000L) { confirmed=g; confirmedAt=t; confirmedFrom=o }
    }
    private fun note(cloud:Cloud,g:Ground) {
        for(p in cloud.points) if(kotlin.math.abs(g.height(p))<HEIGHT/2) {
            val s=spots.getOrPut(key(square(p.x),square(p.z))) { LongArray(2) }
            if(s[1]!=cloud.stamp) { s[0]=s[1]; s[1]=cloud.stamp }
        }
        if(spots.size>4000) spots.values.removeAll { cloud.stamp-it[1]>SPOT }
    }
    /**
     * Smoothed depth sinks below a shiny floor. The line of sight to such a point would have to pass
     * through the floor. Where raw depth has measured the floor at that spot, the hole is not real.
     * Where nothing was measured the answer is no, so an unconfirmed hole still warns.
     */
    fun solid(g:Ground,from:Point,p:Point,t:Long):Boolean {
        val top=g.height(from)
        val low=g.height(p)
        if(top<=0f || low>=0f) return false
        val f=top/(top-low)
        val x=square(from.x+(p.x-from.x)*f)
        val z=square(from.z+(p.z-from.z)*f)
        for(i in -1..1) for(j in -1..1) if(spots[key(x+i,z+j)]?.let { t-it[0]<=SPOT }==true) return true
        return false
    }
    private fun square(v:Float)=kotlin.math.floor(v*10).toInt()
    private fun key(x:Int,z:Int)=(x.toLong() shl 32) or (z.toLong() and 0xffffffffL)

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
        private const val SPOT=5_000_000_000L
    }
}
