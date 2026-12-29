package dev.adim.core

import kotlin.math.*

data class Odom(val east:Double,val north:Double,val yaw:Double,val time:Long)
data class Alignment(val angle:Double,val rms:Double,val count:Int)
data class Travel(val east:Double,val north:Double)

/** Proper 2-D orthogonal Procrustes. atan2(cross,dot) is the closed form of the
 * reflection-corrected SVD rotation. The fit never changes the metric scale. */
class HeadingFusion {
    private data class Pairing(val pose:Odom,val fix:Fix)
    private val poses=ArrayDeque<Odom>()
    private val pairs=ArrayDeque<Pairing>()
    private var used=0L
    var alignment:Alignment?=null
        private set
    val count get()=pairs.size
    fun clear() { poses.clear(); pairs.clear(); alignment=null; used=0L }
    fun pose(p:Odom) {
        if(!p.yaw.isFinite() || !p.east.isFinite() || !p.north.isFinite()) { clear(); return }
        val old=poses.lastOrNull()
        if(old!=null) {
            if(p.time<=old.time) return
            val dt=(p.time-old.time)/1e9
            if(dt>1.5 || hypot(p.east-old.east,p.north-old.north)>.55+4*dt) clear()
        }
        poses.addLast(p)
        while(poses.size>100 || p.time-poses.first().time>2_500_000_000L) poses.removeFirst()
    }
    fun match(fix:Fix) {
        if(fix.time<=used || fix.accuracy !in .1f..8f) return
        val near=poses.minByOrNull { abs(it.time-fix.time) } ?: return
        if(abs(near.time-fix.time)>350_000_000L) return
        used=fix.time
        val old=pairs.lastOrNull()?.pose
        if(old!=null && hypot(near.east-old.east,near.north-old.north)<.30) return
        pairs.addLast(Pairing(near,fix))
        while(pairs.size>36 || fix.time-pairs.first().fix.time>65_000_000_000L) pairs.removeFirst()
        alignment=fit()
    }
    private fun fit():Alignment? {
        if(pairs.size<20) return null
        val origin=pairs.first().fix.point
        val a=pairs.map { doubleArrayOf(it.pose.east,it.pose.north,origin.east(it.fix.point),
            origin.north(it.fix.point),1.0/max(1.0,it.fix.accuracy.toDouble()).pow(2)) }
        val total=a.sumOf { it[4] }
        val center=DoubleArray(4) { k->a.sumOf { it[k]*it[4] }/total }
        var dot=0.0; var cross=0.0; var scale=0.0; var geo=0.0
        for(v in a) {
            for(i in 0..3) v[i]-=center[i]
            dot+=(v[0]*v[2]+v[1]*v[3])*v[4]
            cross+=(v[1]*v[2]-v[0]*v[3])*v[4]
            scale+=(v[0]*v[0]+v[1]*v[1])*v[4]
            geo+=(v[2]*v[2]+v[3]*v[3])*v[4]
        }
        if(scale/total<12 || geo/scale !in .55..1.75 || hypot(dot,cross)/sqrt(scale*geo)<.94) return null
        val rms=sqrt(max(0.0,(scale+geo-2*hypot(dot,cross))/total))
        if(rms>2.8) return null
        return Alignment(Math.toDegrees(atan2(cross,dot)),rms,pairs.size)
    }
    fun heading(now:Long):Heading? {
        val last=poses.lastOrNull() ?: return null
        val fit=alignment ?: return null
        if(now-last.time !in 0L..350_000_000L || now-pairs.last().fix.time !in 0L..12_000_000_000L) return null
        return Heading(signedDegrees(last.yaw+fit.angle),last.time)
    }
    /** Only bridge the short time since a fresh GPS fix. Never fabricate a new GPS sample. */
    fun travel(now:Long,fix:Fix?):Travel? {
        if(fix==null || now-fix.time !in 0..1_500_000_000L || fix.accuracy !in .1f..8f || heading(now)==null) return null
        val old=poses.minByOrNull { abs(it.time-fix.time) } ?: return null
        if(abs(old.time-fix.time)>200_000_000L) return null
        val last=poses.last()
        val x=last.east-old.east
        val y=last.north-old.north
        if(hypot(x,y)>3.0) return null
        val a=Math.toRadians(alignment!!.angle)
        return Travel(x*cos(a)+y*sin(a),y*cos(a)-x*sin(a))
    }
}

/** A persistent deviation requires independent GPS updates. No retry storm on failure. */
class DetourGate(private val cooldown:Long=45_000_000_000L) {
    private var lastFix=0L
    private var start=0L
    private var count=0
    private var nextAttempt=0L
    fun shouldRefresh(state:RouteState,fix:Fix?,now:Long):Boolean {
        if(state!=RouteState.OFF || fix==null || !fix.usable(now) || fix.accuracy>9f) {
            count=0
            return false
        }
        if(fix.time<=lastFix) return false
        lastFix=fix.time
        if(count++==0) start=now
        if(count<3 || now-start<4_000_000_000L || now<nextAttempt) return false
        nextAttempt=now+cooldown
        count=0
        return true
    }
}
