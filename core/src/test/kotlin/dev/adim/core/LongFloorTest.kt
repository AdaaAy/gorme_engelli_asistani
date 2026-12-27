package dev.adim.core

import kotlin.math.*
import kotlin.test.*

class LongFloorTest {
    private val s=1_000_000_000L
    private val w=80; private val h=107
    private val k=Calibration(75f,75f,40f,53f)
    private fun view(high:Float,deg:Double=20.0):View { val c=cos(Math.toRadians(deg)).toFloat(); val n=sin(Math.toRadians(deg)).toFloat()
        return View(floatArrayOf(1f,0f,0f,0f,0f,c,-n,0f,0f,n,c,0f,0f,high,0f,1f),1) }
    /** Box: left, right, near, far, top. Everything else is floor at height 0 or a wall at [wall] metres. */
    private fun scene(high:Float,wall:Float,vararg boxes:FloatArray):Cloud {
        val v=view(high); val o=v.origin
        val points=ArrayList<Point>()
        for(j in 0 until h) for(i in 0 until w) {
            val p=v.world((i-k.cx)/k.fx,(k.cy-j)/k.fy,1f)
            val dx=p.x-o.x; val dy=p.y-o.y; val dz=-(p.z-o.z)
            var t=wall/dz
            if(dy<0) t=min(t,-high/dy)
            for(b in boxes) {
                if(dy<0) { val q=(b[4]-high)/dy; if(q>0 && q*dx in b[0]..b[1] && q*dz in b[2]..b[3]) t=min(t,q) }
                val f=b[2]/dz; if(f*dx in b[0]..b[1] && high+f*dy in 0f..b[4]) t=min(t,f)
            }
            if(t in .2f..6f) points+=Point(t*dx,high+t*dy,-t*dz)
        }
        return Cloud(s,v,points,.9f)
    }
    private fun known(c:Cloud):Ground? { val f=LongFloor(); for(i in 0..3) f.update(c.copy(stamp=s+i*s/5)); return f.at(c.view,s+3*s/5) }

    @Test fun aFloorThatIsMeasuredTooNearIsStillAFloor() {
        for(high in listOf(.75f,.87f,1.3f)) assertEquals(0f,assertNotNull(known(scene(high,6f)),"$high").c,.05f)
    }
    @Test fun whatStandsOnItStillWarns() {
        val f=scene(.87f,6f,floatArrayOf(-.25f,.25f,2.9f,3.3f,.6f))
        val g=assertNotNull(known(f))
        assertTrue(f.points.any { g.height(it)>FloorGuard.HEIGHT })
    }
    @Test fun bedTableAndShortRoomAreNotTakenForAFloor() {
        // Bed of two metres right ahead, a long table, and a wall that leaves too little to be sure.
        assertNull(known(scene(1.3f,5f,floatArrayOf(-.8f,.8f,.3f,2.3f,.5f))))
        assertNull(known(scene(1.3f,5f,floatArrayOf(-3f,3f,.3f,4.5f,.75f))))
        assertNull(known(scene(.87f,1.5f)))
        // A narrow bed with the real floor beside it.
        assertNull(known(scene(1.3f,5f,floatArrayOf(-.45f,.45f,.3f,3.5f,.5f))))
    }
    @Test fun oneLookIsNotEnoughAndAContradictionEndsIt() {
        val c=scene(.87f,6f); val f=LongFloor()
        f.update(c); assertNull(f.at(c.view,s))
        for(i in 1..3) f.update(c.copy(stamp=s+i*s/5))
        assertNotNull(f.at(c.view,s+3*s/5)); assertNull(f.at(c.view,4*s))
        f.update(scene(.87f,1.2f).copy(stamp=s+4*s/5)); assertNull(f.at(c.view,s+4*s/5))
    }
}
