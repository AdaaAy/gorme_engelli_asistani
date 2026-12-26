package dev.adim.core

import kotlin.math.*
import kotlin.test.*

class SurfaceWatchTest {
    private val base=2_000_000_000L
    private fun ms(i:Int)=base+i*1_000_000L
    /** Upright portrait camera 1.32 m above the floor, tilted 25 degrees down. */
    private fun view(z:Float=0f,session:Int=1):View {
        val a=Math.toRadians(25.0); val c=cos(a).toFloat(); val s=sin(a).toFloat()
        return View(floatArrayOf(1f,0f,0f,0f, 0f,c,-s,0f, 0f,s,c,0f, 0f,1.32f,z,1f),session)
    }
    private val floor=buildList { for(i in -16..16) for(j in 5..38) add(Point(i/10f+.02f,0f,-j/10f-.02f)) }
    private fun cloud(t:Int,z:Float=0f,p:List<Point> =floor,session:Int=1)=Cloud(ms(t),view(z,session),p,.06f)
    private fun mask(t:Int,id:Int,z:Float=0f,session:Int=1)=Semantics(Lens(view(z,session),Calibration(50f,50f,50f,50f),100,100,0),
        Mask(32,32,ByteArray(1024) { id.toByte() }),ms(t),ms(t))
    /** Floor is known after 300 ms. */
    private fun ready()=SurfaceWatch(.42f).also { w -> for(i in 0..3) w.add(cloud(i*100),null,ms(i*100+150)) }

    @Test fun aRoadIsWarnedAfterTwoLateMasks() {
        val w=ready()
        // The masks are 600 ms old, as measured on the tablet.
        assertNull(w.add(cloud(900),mask(400,1),ms(1000))!!.risk)
        assertNull(w.add(cloud(1000),mask(400,1),ms(1100))!!.risk)
        val look=w.add(cloud(1250),mask(750,1),ms(1350))!!
        assertEquals(Risk.ROAD,look.risk)
        assertTrue(look.cells>=5 && look.roads==look.cells)
        assertEquals(600,look.maskAgeMs)
    }
    @Test fun pavementOrUnknownSurfaceIsNeverCalledClear() {
        for(id in listOf(0,2,7,Surface.PAVED_PATH)) {
            val w=ready()
            w.add(cloud(900),mask(400,id),ms(1000))
            val look=w.add(cloud(1250),mask(750,id),ms(1350))!!
            assertNull(look.risk); assertNull(look.seen)
        }
    }
    @Test fun eachWarningClassKeepsItsSentence() {
        for((id,risk) in listOf(3 to Risk.CROSSING,4 to Risk.CROSSING,Surface.CROSSING to Risk.CROSSING,5 to Risk.CURB,6 to Risk.CURB_CUT,Surface.STAIRS to Risk.STAIRS)) {
            val w=ready()
            w.add(cloud(900),mask(400,id),ms(1000))
            assertEquals(risk,w.add(cloud(1250),mask(750,id),ms(1350))!!.risk)
        }
    }
    @Test fun oldMaskOtherSessionOrMissingFloorGivesNothing() {
        assertNull(ready().add(cloud(1500),mask(400,1),ms(1500)))
        assertNull(ready().add(cloud(900),mask(400,1,session=2),ms(1000)))
        assertNull(SurfaceWatch(.42f).add(cloud(900),mask(400,1),ms(1000)))
        val w=ready()
        w.add(cloud(900),mask(400,1),ms(1000))
        assertNull(w.add(cloud(1250,session=2),mask(750,1,session=2),ms(1350)))
    }
    @Test fun masksFromDifferentSurfacesDoNotConfirmEachOther() {
        val w=ready()
        w.add(cloud(900),mask(400,1),ms(1000))
        assertNull(w.add(cloud(1250),mask(750,2),ms(1350))!!.risk)
        assertNull(w.add(cloud(1600),mask(1100,1),ms(1700))!!.risk)
        assertEquals(Risk.ROAD,w.add(cloud(1950),mask(1450,1),ms(2050))!!.risk)
    }
    /** The mask was made half a metre earlier. Only the far half is road, so walking must not shift it. */
    @Test fun aLateMaskKeepsItsPlaceWhileWalking() {
        val from=view(0f)
        val lens=Lens(from,Calibration(50f,50f,50f,50f),100,100,0)
        // Image row where the floor is 1.8 m ahead.
        val p=from.local(Point(0f,0f,-1.8f))
        val row=((50f-50f*p.y/p.z)/100*32).toInt()
        fun half(t:Int)=Semantics(lens,Mask(32,32,ByteArray(1024) { i -> (if(i/32<row) 1 else 2).toByte() }),ms(t),ms(t))
        fun share(z:Float):Float { val w=ready(); val l=w.add(cloud(900,z),half(400),ms(1000))!!; return l.roads.toFloat()/l.cells }
        // From 0.5 m further, the road starts at 1.3 m, so more of the corridor is road.
        assertTrue(share(-.5f)>share(0f)+.1f)
    }
}
