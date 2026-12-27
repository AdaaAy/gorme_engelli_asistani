package dev.adim.core

import java.nio.ByteOrder
import kotlin.math.*

/** Local gravity-aligned coordinates relative to the active AR anchor. Distances in metres. */
data class Point(val x: Float, val y: Float, val z: Float)
class View(matrix: FloatArray, val session: Int) {
    private val pose=matrix.copyOf()
    fun matrix()=pose.copyOf()
    internal operator fun get(index:Int)=pose[index]
    init { require(pose.size == 16 && pose.all { it.isFinite() }) }
    val origin = Point(pose[12],pose[13],pose[14])
    val horizon = hypot(pose[8],pose[10])
    /** Degrees the camera looks below the horizon. */
    val tilt get()=Math.toDegrees(atan2(pose[9],horizon).toDouble()).toFloat()
    val fx = -pose[8]/horizon.coerceAtLeast(.001f)
    val fz = -pose[10]/horizon.coerceAtLeast(.001f)
    fun ahead(dx: Float,dz: Float) = dx*fx + dz*fz
    fun right(dx: Float,dz: Float) = -dx*fz + dz*fx
    /** Inverse of [world]: camera axes with positive depth forward. */
    fun local(p:Point):Point {
        val dx=p.x-origin.x; val dy=p.y-origin.y; val dz=p.z-origin.z
        return Point(dx*pose[0]+dy*pose[1]+dz*pose[2],dx*pose[4]+dy*pose[5]+dz*pose[6],-(dx*pose[8]+dy*pose[9]+dz*pose[10]))
    }
    fun world(x: Float,y: Float,z: Float) = Point(
        origin.x + pose[0]*x + pose[4]*y - pose[8]*z,
        origin.y + pose[1]*x + pose[5]*y - pose[9]*z,
        origin.z + pose[2]*x + pose[6]*y - pose[10]*z)
}

/** Reproject a measured point into the CPU image that actually produced the mask. */
data class Lens(val view: View, val k: Calibration, val width: Int, val height: Int, val rotation: Int) {
    /** Where a measured point falls in the upright picture, as shares of its width and height. Null outside. */
    fun place(p: Point): Pair<Float,Float>? {
        val a = view
        val dx=p.x-a[12]
        val dy=p.y-a[13]
        val dz=p.z-a[14]
        val depth = -(dx*a[8]+dy*a[9]+dz*a[10])
        if (depth < .15f) return null
        val u = (k.cx + k.fx*(dx*a[0]+dy*a[1]+dz*a[2])/depth)/width
        val v = (k.cy - k.fy*(dx*a[4]+dy*a[5]+dz*a[6])/depth)/height
        if (u !in 0f..<1f || v !in 0f..<1f) return null
        return when(rotation) { 90 -> 1-v to u; 180 -> 1-u to 1-v; 270 -> v to 1-u; else -> u to v }
    }
    /** Inverse of [place]: the world point one metre along the camera axis. */
    fun world(x: Float, y: Float): Point {
        val (u,v) = when(rotation) { 90 -> y to 1-x; 180 -> 1-x to 1-y; 270 -> 1-y to x; else -> x to y }
        return view.world((u*width-k.cx)/k.fx,(k.cy-v*height)/k.fy,1f)
    }
    /** How far a thing at [x],[y], [depth] metres away, has moved in the picture of [now]. Null when it left or the session changed. */
    fun moved(x:Float,y:Float,depth:Float,now:Lens):Pair<Float,Float>? {
        if(now.view.session!=view.session) return null
        val p=world(x,y); val o=view.origin
        return now.place(Point(o.x+(p.x-o.x)*depth,o.y+(p.y-o.y)*depth,o.z+(p.z-o.z)*depth))?.let { it.first-x to it.second-y }
    }
    fun label(p: Point, mask: Mask): Int {
        val (x,y) = place(p) ?: return 0
        val i = (x*mask.width).toInt().coerceIn(0,mask.width-1)
        val j = (y*mask.height).toInt().coerceIn(0,mask.height-1)
        return mask.data[j*mask.width+i].toInt()
    }
}

data class Semantics(val lens: Lens, val mask: Mask, val captureNs: Long, val arrivalNs: Long) {
    fun aligned(view: View, stamp: Long, clock: Long): Boolean {
        val a = lens.view
        val delta = hypot(a.origin.x-view.origin.x,a.origin.z-view.origin.z)
        return a.session == view.session && stamp-captureNs in -25_000_000L..300_000_000L &&
            clock-arrivalNs in 0L..300_000_000L && delta<.45f && abs(a.origin.y-view.origin.y)<.25f &&
            a.fx*view.fx+a.fz*view.fz>.94f
    }
}

data class Cloud(val stamp: Long,val view: View,val points: List<Point>,val coverage: Float)
data class DepthCounts(val sampled:Int,val nonzero:Int,val inRange:Int,val confident:Int,val retained:Int) {
    val status get()=when {
        nonzero==0 -> "ZERO_DEPTH"
        inRange==0 -> "OUT_OF_RANGE"
        confident==0 -> "LOW_CONFIDENCE"
        retained==0 -> "NEIGHBOR_FILTERED"
        else -> "VALID_POINTS"
    }
}
data class DepthProjection(val cloud:Cloud,val counts:DepthCounts)
object DepthProjector {
    // Diagnostic only. Never turn interpolated pixels into independent obstacle evidence.
    fun fullCoverage(w:Int,h:Int,depth:Plane):Float {
        val data=depth.buf.order(ByteOrder.LITTLE_ENDIAN)
        val inc=ceil(sqrt((w*h)/22000.0)).toInt().coerceAtLeast(1)
        var n=0
        var valid=0
        for (v in 0 until h step inc) for (u in 0 until w step inc) {
            if(u !in w/4 until 3*w/4 || v !in h/4 until 3*h/4) continue
            n++
            val mm=data.getShort(depth.index(u,v)).toInt() and 65535
            if(mm in 200..6000) valid++
        }
        return valid.toFloat()/n.coerceAtLeast(1)
    }
    // Diagnostic only. The two images may differ in size, so confidence is read at the matching relative position.
    fun probe(w:Int,h:Int,depth:Plane,cw:Int=0,ch:Int=0,conf:Plane?=null):PixelProbe {
        val data=depth.buf.order(ByteOrder.LITTLE_ENDIAN)
        val inc=ceil(sqrt((w*h)/22000.0)).toInt().coerceAtLeast(1)
        var n=0
        var nonzero=0
        var inRange=0
        var trusted=0
        var sum=0L
        var sumNonzero=0L
        for (v in 0 until h step inc) for (u in 0 until w step inc) {
            n++
            val mm=data.getShort(depth.index(u,v)).toInt() and 65535
            if(mm!=0) nonzero++
            if(mm in 200..6000) inRange++
            if(conf==null) continue
            val c=conf.buf[conf.index(u*cw/w,v*ch/h)].toInt() and 255
            sum+=c
            if(mm!=0) { sumNonzero+=c; if(c>=128) trusted++ }
        }
        return PixelProbe(n,nonzero,inRange,if(conf==null) null else trusted,
            if(conf==null || n==0) null else sum.toDouble()/n,
            if(conf==null || nonzero==0) null else sumNonzero.toDouble()/nonzero)
    }
    /** Without confidence every pixel in range is used. Measurement only. */
    fun centre(w:Int,h:Int,depth:Plane,conf:Plane?=null):CentreDepth {
        val data=depth.buf.order(ByteOrder.LITTLE_ENDIAN)
        val values=ArrayList<Int>()
        var n=0
        for (v in 2*h/5 until 3*h/5) for (u in 2*w/5 until 3*w/5) {
            n++
            val mm=data.getShort(depth.index(u,v)).toInt() and 65535
            if(mm !in 200..6000) continue
            if(conf!=null && (conf.buf[conf.index(u,v)].toInt() and 255)<128) continue
            values.add(mm)
        }
        values.sort()
        fun at(p:Double)=if(values.isEmpty()) null else values[((values.size-1)*p).toInt()]
        return CentreDepth(n,values.size,at(.5),at(.1),at(.9))
    }
    /**
     * Without a confirmed floor: middle three fifths of the image, distance along the camera axis, floor included.
     * With it: the whole image, but only what stands in the body-width corridor, by horizontal distance.
     * A tilted camera would otherwise report an eye-level object at 1.5 / cos(tilt) metres.
     */
    fun near(w:Int,h:Int,depth:Plane,conf:Plane?=null,k:Calibration?=null,view:View?=null,ground:Ground?=null,
             radius:Float=.42f,solid:((Point)->Boolean)?=null):NearView {
        val data=depth.buf.order(ByteOrder.LITTLE_ENDIAN)
        val space=if(ground!=null && k!=null && view!=null && view.horizon>=.35f) Triple(ground,k,view) else null
        // Smoothed depth sinks below a shiny floor, so on its own it may only report a deep drop.
        val drop=if(conf==null) -FloorGuard.DROP else -FloorGuard.HEIGHT
        var valid=0
        var total=0
        var near=0f
        var close=0f
        var stop=0f
        var reach:Float?=null
        val limit=NearGuard.share(conf==null,space!=null)
        val bins=IntArray(NearGuard.CLOSE_MM/100)
        var cell=-1
        for(j in 0..4) for(i in 0..4) {
            val middle=j in 1..3 && i in 1..3
            if(!middle && space==null) continue
            var n=0
            var beside=0
            var a=0
            var b=0
            var c=0
            bins.fill(0)
            for (v in j*h/5 until (j+1)*h/5) for (u in i*w/5 until (i+1)*w/5) {
                n++
                val mm=data.getShort(depth.index(u,v)).toInt() and 65535
                if(mm==0 || conf!=null && (conf.buf[conf.index(u,v)].toInt() and 255)<128) continue
                if(middle && mm<=NearGuard.RANGE_MM) valid++
                var away=mm*.001f
                // A measured drop calls for a stop from 1.5 m. Smoothed depth alone often invents one, so it beeps
                // slowly and says stop at the usual distance. Without a known floor the stop comes a little earlier.
                var early=false
                var unsure=false
                if(space!=null) {
                    val (g,cal,pose)=space
                    if(away>4f) continue
                    val p=pose.world((u-cal.cx)*away/cal.fx,(cal.cy-v)*away/cal.fy,away)
                    val dx=p.x-pose.origin.x
                    val dz=p.z-pose.origin.z
                    away=pose.ahead(dx,dz)
                    val height=g.height(p)
                    if(abs(pose.right(dx,dz))>radius) { beside++; continue }
                    if(height>drop && height<FloorGuard.HEIGHT || height>2.2f) continue
                    if(height<=drop && conf==null && solid?.invoke(p)==true) continue
                    early=height<=drop && conf!=null
                    unsure=height<=drop && conf==null
                }
                if(away*1000<=NearGuard.LIMIT_MM) a++
                if(away*1000<=when { early -> NearGuard.LIMIT_MM; space==null -> NearGuard.UNSURE_STOP_MM; else -> NearGuard.STOP_MM }) c++
                if(away*1000<=NearGuard.CLOSE_MM) { b++; bins[(if(unsure && away*1000>NearGuard.STOP_MM) NearGuard.LIMIT_MM/100-1 else (away*10).toInt()).coerceIn(0,bins.size-1)]++ }
            }
            if(middle) total+=n
            // An object reaching into the corridor must not be diluted by the part of the cell beside it.
            val seen=max(n-beside,n/4).coerceAtLeast(1).toFloat()
            if(a/seen>near) { near=a/seen; cell=j*5+i }
            close=max(close,b/seen)
            stop=max(stop,c/seen)
            var sum=0
            val first=bins.indexOfFirst { sum+=it; sum>0 && sum/seen>=limit }
            if(first>=0) reach=min(reach ?: 9f,(first+1)*.1f)
        }
        return NearView(valid.toFloat()/total.coerceAtLeast(1),near,close,cell,space!=null,stop,reach,view?.tilt)
    }
    /** Pixels with confidence but no depth. A correctly matched pair should have almost none. */
    fun orphans(w:Int,h:Int,depth:Plane,conf:Plane):Int {
        val data=depth.buf.order(ByteOrder.LITTLE_ENDIAN)
        var n=0
        for (v in 0 until h) for (u in 0 until w)
            if(conf.buf[conf.index(u,v)].toInt()!=0 && data.getShort(depth.index(u,v)).toInt()==0) n++
        return n
    }
    fun decode(stamp: Long,w: Int,h: Int,depth: Plane,conf: Plane?,k: Calibration,view: View,
               metrics:((PixelStats,Float)->Unit)?=null): Cloud =
        inspect(stamp,w,h,depth,conf,k,view,metrics).cloud

    fun inspect(stamp: Long,w: Int,h: Int,depth: Plane,conf: Plane?,k: Calibration,view: View,
                metrics:((PixelStats,Float)->Unit)?=null): DepthProjection {
        require(k.fx>0 && k.fy>0 && w>0 && h>0)
        val data = depth.buf.order(ByteOrder.LITTLE_ENDIAN)
        val inc = ceil(sqrt((w*h)/22000.0)).toInt().coerceAtLeast(1)
        val points = ArrayList<Point>(min(w*h,22000))
        var missing=0
        var confidence=0
        var range=0
        var isolated=0
        var centre = 0
        var observed = 0
        var sampled=0
        var nonzero=0
        var inRange=0
        var confident=0
        fun distance(x:Int,y:Int):Int {
            if (conf!=null && (conf.buf[conf.index(x,y)].toInt() and 255) < 128) return 0
            return data.getShort(depth.index(x,y)).toInt() and 65535
        }
        for (v in 0 until h step inc) for (u in 0 until w step inc) {
            val middle=u in w/4 until 3*w/4 && v in h/4 until 3*h/4
            if (middle) centre++
            sampled++
            val mm=data.getShort(depth.index(u,v)).toInt() and 65535
            val ranged=mm in 200..6000
            if(mm>0) nonzero++
            if(ranged) inRange++
            if(mm==0) { missing++; continue }
            if(conf!=null && (conf.buf[conf.index(u,v)].toInt() and 255)<128) { confidence++; continue }
            if(!ranged) { range++; continue }
            confident++
            val tolerance = max(65,mm/20)
            if (!(u>0 && abs(distance(u-1,v)-mm)<tolerance ||
                    u+1<w && abs(distance(u+1,v)-mm)<tolerance ||
                    v>0 && abs(distance(u,v-1)-mm)<tolerance ||
                    v+1<h && abs(distance(u,v+1)-mm)<tolerance)) { isolated++; continue }
            if (middle) observed++
            val z = mm*.001f
            points.add(view.world((u-k.cx)*z/k.fx,(k.cy-v)*z/k.fy,z))
        }
        val coverage=observed.toFloat()/centre.coerceAtLeast(1)
        metrics?.invoke(PixelStats(sampled,missing,confidence,range,isolated,points.size),coverage)
        return DepthProjection(Cloud(stamp,view,points,coverage),
            DepthCounts(sampled,nonzero,inRange,confident,points.size))
    }
}

data class Ground(val a: Float,val b: Float,val c: Float,val support: Float) {
    fun level(p: Point) = a*p.x + b*p.z + c
    fun height(p: Point) = p.y-level(p)
    val slopeDegrees get() = Math.toDegrees(atan(hypot(a,b)).toDouble()).toFloat()
}

/** Deterministic, slope-constrained RANSAC. A single row of points cannot establish a plane. */
object GroundFit {
    fun find(cloud: Cloud, prior: Ground?): Ground? {
        val o=cloud.view.origin
        val samples=ArrayList<Point>()
        val stride=max(1,cloud.points.size/1300)
        for (i in cloud.points.indices step stride) {
            val p=cloud.points[i]
            if (o.y-p.y in .58f..2.3f && hypot(p.x-o.x,p.z-o.z) in .4f..4.5f) samples.add(p)
        }
        if (samples.size<24) return null
        var best: Ground? = null
        var bestScore=0f
        fun consider(g: Ground) {
            if (hypot(g.a,g.b)>.28f || g.height(o) !in .8f..1.85f) return
            if (prior!=null && abs(g.level(o)-prior.level(o))>.25f) return
            var count=0
            var score=0f
            var near=10f
            var far=0f
            var left=10f
            var right=-10f
            for (p in samples) {
                val residual=abs(g.height(p))
                if (residual>.055f) continue
                val d=cloud.view.ahead(p.x-o.x,p.z-o.z)
                val x=cloud.view.right(p.x-o.x,p.z-o.z)
                near=min(near,d); far=max(far,d); left=min(left,x); right=max(right,x)
                count++
                score+=(1f-residual*7f) / max(1f,d)
            }
            val support=count.toFloat()/samples.size
            if (count<20 || support<.28f || far-near<.65f || right-left<.45f) return
            if (prior!=null) score*=1f-abs(prior.level(o)-g.level(o))*1.8f
            if (score>bestScore) { bestScore=score; best=g.copy(support=support) }
        }
        val random=kotlin.random.Random(724)
        repeat(72) {
            val p=samples.random(random)
            val q=samples.random(random)
            val r=samples.random(random)
            val ux=q.x-p.x; val uz=q.z-p.z; val uy=q.y-p.y
            val vx=r.x-p.x; val vz=r.z-p.z; val vy=r.y-p.y
            val det=ux*vz-vx*uz
            if(abs(det)<.08f) return@repeat
            val a=(uy*vz-vy*uz)/det
            val b=(vy*ux-uy*vx)/det
            consider(Ground(a,b,p.y-a*p.x-b*p.z,0f))
        }
        return best
    }
}
