package dev.adim.core

import kotlin.math.*
import kotlin.random.Random

data class DepthPair(val raw:Float,val metres:Float)
data class Scale(val a:Double,val b:Double,val count:Int,val near:Float,val far:Float,
                 val metric:Boolean=false,val fitError:Double=0.0) {
    fun z(raw:Float)=(if(metric) a*raw+b else 1.0/(a*raw+b)).toFloat()
}
data class Reconstruction(val matches:Int,val scale:Scale?,val cloud:Cloud?)

/** Fit in the network's native domain. The inlier error is always measured in camera Z. */
object Monocular {
    fun square(lens:Lens):Lens {
        val side=min(lens.width,lens.height)
        return lens.copy(width=side,height=side,k=lens.k.copy(
            cx=lens.k.cx-(lens.width-side)/2,cy=lens.k.cy-(lens.height-side)/2))
    }
    fun fit(data:List<DepthPair>,metric:Boolean=false):Scale? {
        val pairs=data.filter { it.raw.isFinite() && (!metric || it.raw>0) && it.metres in .25f..10f }
        if(pairs.size<40) return null
        fun target(p:DepthPair)=if(metric) p.metres.toDouble() else 1.0/p.metres
        fun estimate(a:Double,b:Double,raw:Float)=if(metric) a*raw+b else 1.0/(a*raw+b)
        fun agrees(p:DepthPair,a:Double,b:Double):Boolean {
            val z=estimate(a,b,p.raw)
            return abs(z-p.metres)<=.05*p.metres
        }
        val random=Random(631)
        var best=emptyList<DepthPair>()
        repeat(200) {
            val p=pairs.random(random)
            val q=pairs.random(random)
            if(abs(q.raw-p.raw)<1e-5f) return@repeat
            val a=(target(q)-target(p))/(q.raw-p.raw)
            if(a<=0 || !a.isFinite()) return@repeat
            val b=target(p)-a*p.raw
            if(pairs.count { agrees(it,a,b) }>best.size) best=pairs.filter { agrees(it,a,b) }
        }
        if(best.size<40 || 10*best.size<7*pairs.size) return null
        val x=best.map { it.raw.toDouble() }.average()
        val y=best.map(::target).average()
        val a=best.sumOf { (it.raw-x)*(target(it)-y) } / best.sumOf { (it.raw-x).pow(2) }
        val b=y-a*x
        if(!a.isFinite() || a<=0.0) return null
        val inliers=pairs.filter { agrees(it,a,b) }
        val support=inliers.map { it.metres }.sorted()
        val n=support.size
        if(n<40 || 10*n<7*pairs.size || support[n*9/10]-support[n/10]<.65f) return null
        val residual=inliers.sumOf { abs(estimate(a,b,it.raw)-it.metres)/it.metres }/n
        return Scale(a,b,n,support[n/20],support[n-1-n/20],metric,residual)
    }

    /** One pair for each output pixel that a measured point falls on. Points are in camera axes. */
    fun pairs(lens:Lens,features:List<Point>,raw:FloatArray,w:Int,h:Int):List<DepthPair> {
        val k=lens.k
        val pairs=mutableListOf<DepthPair>()
        val used=HashSet<Int>()
        for(p in features) {
            if(p.z !in .25f..10f) continue
            val u=(k.cx+k.fx*p.x/p.z)/lens.width
            val v=(k.cy-k.fy*p.y/p.z)/lens.height
            if(u !in 0f..<1f || v !in 0f..<1f) continue
            val x=when(lens.rotation) { 90->1-v; 180->1-u; 270->v; else->u }
            val y=when(lens.rotation) { 90->u; 180->1-v; 270->1-u; else->v }
            val id=(x*w).toInt().coerceAtMost(w-1)+w*(y*h).toInt().coerceAtMost(h-1)
            if(raw[id].isFinite() && used.add(id)) pairs+=DepthPair(raw[id],p.z)
        }
        return pairs
    }
    class Grid(val w:Int,val h:Int,val plane:Plane,val k:Calibration)
    /** The upright model output as a 16-bit depth image in sensor orientation. For measurement only: values beyond the fitted range stay in. */
    fun grid(raw:FloatArray,w:Int,h:Int,lens:Lens,scale:Scale):Grid {
        val side=lens.rotation==90 || lens.rotation==270
        val gw=if(side) h else w
        val gh=if(side) w else h
        val data=java.nio.ByteBuffer.allocate(gw*gh*2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for(b in 0 until gh) for(a in 0 until gw) {
            val (i,j)=when(lens.rotation) { 90->w-1-b to a; 180->w-1-a to h-1-b; 270->b to h-1-a; else->a to b }
            val z=scale.z(raw[j*w+i])
            data.putShort(2*(b*gw+a),(if(z.isFinite() && z in .1f..20f) (z*1000).toInt() else 0).toShort())
        }
        val sx=gw.toFloat()/lens.width
        val sy=gh.toFloat()/lens.height
        return Grid(gw,gh,Plane(data,gw*2,2),Calibration(lens.k.fx*sx,lens.k.fy*sy,lens.k.cx*sx,lens.k.cy*sy))
    }

    fun project(stamp:Long,lens:Lens,features:List<Point>,raw:FloatArray,w:Int,h:Int,metric:Boolean=false):Reconstruction {
        require(w>=3 && h>=3 && raw.size==w*h)
        val k=lens.k
        val pairs=pairs(lens,features,raw,w,h)
        val scale=fit(pairs,metric) ?: return Reconstruction(pairs.size,null,null)
        val points=ArrayList<Point>()
        val step=ceil(sqrt(w*h/18000.0)).toInt()
        var centre=0
        var accepted=0
        for(j in 1 until h-1 step step) for(i in 1 until w-1 step step) {
            val id=j*w+i
            val central=i in w/4 until 3*w/4 && j in h/4 until 3*h/4
            if(central) centre++
            val z=scale.z(raw[id])
            if(z !in scale.near..min(6f,scale.far)) continue
            if(abs(scale.z(raw[id-1])-z) !in 0f..z*.05f || abs(scale.z(raw[id-w])-z) !in 0f..z*.05f) continue
            if(central) accepted++
            val x=(i+.5f)/w
            val y=(j+.5f)/h
            val u=when(lens.rotation) { 90->y; 180->1-x; 270->1-y; else->x }
            val v=when(lens.rotation) { 90->1-x; 180->1-y; 270->x; else->y }
            points+=lens.view.world((u*lens.width-k.cx)*z/k.fx,(k.cy-v*lens.height)*z/k.fy,z)
        }
        return Reconstruction(pairs.size,scale,if(points.size<100) null else
            Cloud(stamp,lens.view,points,accepted.toFloat()/max(1,centre)))
    }
}
