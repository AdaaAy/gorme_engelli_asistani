package dev.adim.core

import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import kotlin.test.Test

/**
 * Runs the warning area on private scan recordings, "old" without [LongFloor] and "new" with it.
 * ADIM_SCAN=<.../scan folders separated by ;> [ADIM_FLOOR=1] ./gradlew :core:test --tests '*ScanReplayTest*'. Skipped without the variable.
 */
class ScanReplayTest {
    @Test fun replay() { for(name in (System.getenv("ADIM_SCAN") ?: return).split(';')) replay(File(name)) }
    private fun replay(dir:File) {
        val files=dir.listFiles()!!.filter { it.extension in listOf("raw","full") }.sortedBy { it.nameWithoutExtension.toLong() }
        val start=files.first().nameWithoutExtension.toLong()
        val clouds=files.map { it.extension to DataInputStream(it.inputStream().buffered()).use(Recording::readFrame) }
        // Clouds hold about 160x90 pixels. The field of view is taken from the widest full frame.
        var mx=0f; var my=0f
        fun camera(p:Point,v:View):Triple<Float,Float,Float> {
            val m=v.matrix(); val dx=p.x-m[12]; val dy=p.y-m[13]; val dz=p.z-m[14]
            val z=-(dx*m[8]+dy*m[9]+dz*m[10])
            return Triple((dx*m[0]+dy*m[1]+dz*m[2])/z,(dx*m[4]+dy*m[5]+dz*m[6])/z,z)
        }
        for((kind,c) in clouds) if(kind=="full") for(p in c.points) camera(p,c.view).let { mx=max(mx,abs(it.first)); my=max(my,abs(it.second)) }
        val w=80; val h=(w*my/mx).roundToInt()
        val k=Calibration(w/2/mx,w/2/mx,w/2f,h/2f)
        val out=StringBuilder("fov %.0f x %.0f, %dx%d\n".format(Math.toDegrees(2*atan(mx).toDouble()),Math.toDegrees(2*atan(my).toDouble()),w,h))
        val floor=FloorGuard(); val long=LongFloor()
        for((kind,c) in clouds) {
            if(kind=="raw") floor.update(c) else long.update(c)
            val b=ByteBuffer.allocate(w*h*2).order(ByteOrder.LITTLE_ENDIAN)
            for(p in c.points) { val (x,y,z)=camera(p,c.view)
                val u=(k.cx+x*k.fx).toInt().coerceIn(0,w-1); val v=(k.cy-y*k.fy).toInt().coerceIn(0,h-1)
                b.putShort((v*w+u)*2,(z*1000).toInt().toShort()) }
            val plane=Plane(b,w*2,2)
            val known=floor.at(c.view,c.stamp)
            val g=known ?: long.at(c.view,c.stamp)
            val conf=if(kind=="raw") Plane(ByteBuffer.wrap(ByteArray(w*h) { -1 }),w,1) else null
            val old=DepthProjector.near(w,h,plane,conf,k,c.view,known,solid=known?.let { f -> { p -> floor.solid(f,c.view.origin,p,c.stamp) } })
            val new=DepthProjector.near(w,h,plane,conf,k,c.view,g,solid=g?.let { f -> { p -> floor.solid(f,c.view.origin,p,c.stamp) } })
            val hit=new.near>=NearGuard.share(kind=="full",g!=null)
            val before=old.near>=NearGuard.share(kind=="full",known!=null)
            out.append("%6.2f %-4s %s tilt %2.0f valid %.2f old %.2f new %.2f close %.2f stop %.2f reach %.1f cell %d floor %s%s%s\n".format((c.stamp-start)/1e9,kind,if(hit) "NEAR" else "-   ",
                Math.toDegrees(acos(c.view.horizon.coerceAtMost(1f)).toDouble()),old.valid,old.near,new.near,new.close,new.stop,new.reach ?: 0f,new.cell,if(known!=null) "known" else if(g!=null) "LONG" else "none",if(before && !hit) " DROPPED" else "",if(before && old.stop>=NearGuard.share(kind=="full",known!=null) && !(hit && new.stop>=NearGuard.share(kind=="full",g!=null))) " STOP_LOST" else ""))
        }
        File(dir.parentFile,"replay.txt").writeText(out.toString())
    }

    /** ADIM_GROUND=<scan folders separated by ;>. How often recorded raw depth offers enough floor for a surface warning. */
    @Test fun surface() {
        for(name in (System.getenv("ADIM_GROUND") ?: return).split(';')) {
            val clouds=File(name).listFiles()!!.filter { it.extension=="raw" }.sortedBy { it.nameWithoutExtension.toLong() }
                .map { DataInputStream(it.inputStream().buffered()).use(Recording::readFrame) }
            val watch=SurfaceWatch(.42f)
            // The masks were not recorded, so every point is called road. Only the floor is tested.
            val looks=clouds.map { c -> watch.add(c,Semantics(Lens(c.view,Calibration(1f,1f,50f,50f),100,100,0),Mask(1,1,byteArrayOf(1)),c.stamp-1,c.stamp),c.stamp+1) }
            File(File(name).parentFile,"ground.txt").writeText("raw ${clouds.size}, floor ${looks.count { it!=null }}, enough ${looks.count { it!=null && it.cells>=5 }}, warned ${looks.count { it?.risk!=null }}, " +
                "lower ground ${looks.count { it!=null && it.low>=5 }}, most ${looks.maxOf { it?.low ?: 0 }}")
        }
    }

    /** ADIM_NEAR=<session folders separated by ;>. Runs recorded near.csv shares through the current guard. */
    @Test fun guard() {
        for(name in (System.getenv("ADIM_NEAR") ?: return).split(';')) {
            val dir=File(name)
            val inRange=File(dir,"distance.csv").readLines().drop(1).map { it.split(',') }.filter { it[1]=="FULL" }
                .associate { it[4] to (it[7].toInt()>=it[6].toInt()/2) }
            val rows=File(dir,"near.csv").readLines().drop(1).map { it.split(',') }
            val start=rows.first()[0].toLong()
            val guard=NearGuard(start).apply { tracking(true) }
            val was=HashMap<String,Long>(); val now=HashMap<String,Long>()
            val out=StringBuilder()
            var last=start; var before=NearState.BLIND
            for(r in rows) {
                val t=r[0].toLong(); val full=r[1]=="FULL"
                was.merge(r[8],t-last,Long::plus); now.merge(guard.state.name,t-last,Long::plus); last=t
                guard.sample(t,full,NearView(if(full && inRange[r[3]]!=true) 0f else r[4].toFloat(),r[5].toFloat(),r[6].toFloat(),r[7].toInt(),r.getOrNull(9)=="1"))
                if(guard.state!=before) { before=guard.state; out.append("%6.2f %s (kayit: %s)\n".format((t-start)/1e9,before,r[8])) }
            }
            File(dir,"guard.txt").writeText("eski %s\nyeni %s\n%s".format(was.mapValues { it.value/1_000_000_000 },now.mapValues { it.value/1_000_000_000 },out))
        }
    }
}
