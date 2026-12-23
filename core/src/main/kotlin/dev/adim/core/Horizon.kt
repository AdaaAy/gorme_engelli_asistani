package dev.adim.core

import kotlin.math.*

data class Branch(val distance:Double,val delta:Int,val mask:Long)
data class Outlook(val angle:Int,val extent:Double,val stamp:Long,val branch:Branch?=null)

/** 20 cm tangent-plane projection. Long range estimates are preferences only, never free space. */
internal class Horizon {
    private val keys=LongArray(256*256)
    private val stamp=LongArray(keys.size)
    private val labels=ByteArray(keys.size)
    private var latest=0L
    private var result:Outlook?=null
    private var reference:View?=null
    fun clear() { stamp.fill(0); latest=0L; result=null; reference=null }

    private fun index(x:Int,z:Int)=((x and 255) shl 8) or (z and 255)
    private fun key(x:Int,z:Int)=(x.toLong() shl 32) or (z.toLong() and 0xffffffffL)
    fun update(v:View,g:Ground,sem:Semantics,route:RouteHint):Outlook? {
        if(sem.captureNs<=latest) return result?.takeIf { reference?.let { a -> a.fx*v.fx+a.fz*v.fz>.997f }==true }
        latest=sem.captureNs
        reference=v
        val origin=v.origin
        val cx=floor(origin.x*5).toInt()
        val cz=floor(origin.z*5).toInt()
        for(i in -75..75) for(j in -75..75) {
            if(i*i+j*j>75*75) continue
            val ix=cx+i; val iz=cz+j
            val x=(ix+.5f)*.2f; val z=(iz+.5f)*.2f
            if(v.ahead(x-origin.x,z-origin.z)<.35f) continue
            val p=Point(x,g.a*x+g.b*z+g.c,z)
            val id=sem.lens.label(p,sem.mask)
            val k=index(ix,iz)
            stamp[k]=latest
            keys[k]=key(ix,iz)
            labels[k]=id.toByte()
        }
        fun walk(side:Double,fwd:Double):Boolean {
            val x=floor(5*(origin.x+v.fx*fwd-v.fz*side)).toInt()
            val z=floor(5*(origin.z+v.fz*fwd+v.fx*side)).toInt()
            val k=index(x,z)
            return stamp[k]!=0L && latest-stamp[k] in 0..900_000_000L &&
                keys[k]==key(x,z) && labels[k].toInt()==2
        }
        result=trace(route.aim ?: 0,route.turn?.delta,latest,::walk)
        return result
    }
    companion object {
        /** Search adjacent valid headings and inspect the side branches of the selected path. */
        fun trace(target:Int,turn:Int?,ts:Long,walk:(Double,Double)->Boolean):Outlook? {
            var best:Outlook?=null
            var bestCost=Double.MAX_VALUE
            var count=0
            var run:Outlook?=null
            var cost=Double.MAX_VALUE
            fun finish() {
                if(count>=3 && cost<bestCost) { bestCost=cost; best=run }
                count=0; cost=Double.MAX_VALUE; run=null
            }
            for(a in -90..90) {
                val rad=Math.toRadians(a.toDouble())
                val dx=sin(rad); val dz=cos(rad)
                var ticks=0
                for(i in 6..75) {
                    val d=i*.2
                    if(!walk(dx*d,dz*d)) break
                    ticks=i
                }
                if(ticks<25 || abs(target-a)>30) { finish(); continue }
                count++
                val score=abs(a-target)*.085-ticks*.20
                if(score<cost) { cost=score; run=Outlook(a,ticks*.20,ts) }
            }
            finish()
            val path=best ?: return null
            val r=Math.toRadians(path.angle.toDouble())
            val x=sin(r); val z=cos(r)
            val dirs=if(turn!=null && abs(turn) in 45..130) listOf(turn) else listOf(-90,90)
            var branch:Branch?=null
            for(delta in dirs) {
                val q=r+Math.toRadians(delta.toDouble())
                val u=sin(q); val w=cos(q)
                val n=(min(13.0,path.extent)*5).roundToInt()-9
                val lengths=IntArray(n)
                val widths=IntArray(n)
                for(i in 0 until n) {
                    val d=2.0+i*.2
                    for(sign in listOf(-1,1)) {
                        var j=0
                        while(j<36 && walk(d*x+sign*(j+1)*u*.2,d*z+sign*(j+1)*w*.2)) j++
                        if(sign==1) lengths[i]=j
                        widths[i]+=j
                    }
                }
                val sideMin=lengths.sorted()[n/2]+18
                val fullMin=widths.sorted()[n/2]+18
                var first=-1
                for(i in 0..n) {
                    if(i<n && lengths[i]>=sideMin && widths[i]>=fullMin) {
                        if(first<0) first=i
                    } else if(first>=0) {
                        val distance=2.0+(i-1+first)*.1
                        if(i-first>=3 && (branch==null || distance<branch.distance)) branch=Branch(distance,delta,ts)
                        first=-1
                    }
                }
            }
            return path.copy(branch=branch)
        }
    }
}
