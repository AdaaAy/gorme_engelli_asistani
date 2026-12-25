package dev.adim.core

import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import kotlin.test.Test

/**
 * Compares the current warning area with the 0.9.5 one on private scan recordings.
 * ADIM_SCAN=<.../scan> [ADIM_FLOOR=1] ./gradlew :core:test --tests '*ScanReplayTest*'. Skipped without the variable.
 */
class ScanReplayTest {
    @Test fun replay() {
        val dir=File(System.getenv("ADIM_SCAN") ?: return)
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
        val floor=FloorGuard()
        for((kind,c) in clouds) {
            if(kind=="raw") floor.update(c)
            val b=ByteBuffer.allocate(w*h*2).order(ByteOrder.LITTLE_ENDIAN)
            for(p in c.points) { val (x,y,z)=camera(p,c.view)
                val u=(k.cx+x*k.fx).toInt().coerceIn(0,w-1); val v=(k.cy-y*k.fy).toInt().coerceIn(0,h-1)
                b.putShort((v*w+u)*2,(z*1000).toInt().toShort()) }
            val plane=Plane(b,w*2,2)
            val g=floor.at(c.view,c.stamp)
            val conf=if(kind=="raw") Plane(ByteBuffer.wrap(ByteArray(w*h) { -1 }),w,1) else null
            val old=DepthProjector.near(w,h,plane,conf)
            val new=DepthProjector.near(w,h,plane,conf,k,c.view,g)
            val hit=new.near>=NearGuard.share(kind=="full",g!=null)
            out.append("%6.2f %-4s %s tilt %2.0f valid %.2f old %.2f new %.2f close %.2f cell %d floor %s\n".format((c.stamp-start)/1e9,kind,if(hit) "NEAR" else "-   ",
                Math.toDegrees(acos(c.view.horizon.coerceAtMost(1f)).toDouble()),old.valid,old.near,new.near,new.close,new.cell,g!=null))
        }
        File(dir.parentFile,"replay.txt").writeText(out.toString())
    }
}
