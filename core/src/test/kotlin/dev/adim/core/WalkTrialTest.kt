package dev.adim.core

import kotlin.math.*
import kotlin.test.*

class WalkTrialTest {
    private val s=1_000_000_000L
    private val ms=1_000_000L
    private fun follow(distance:Double,index:Int=1)=RouteHint(RouteState.FOLLOW,turn=Turn(index,-90,distance))
    private fun RouteVoice.speak(t:Long,h:RouteHint,near:NearState=NearState.WATCH)=next(t,h,near)?.also { started(); finished() }

    @Test fun turnsAreSpokenOncePerPhaseEvenWithoutDepth() {
        val v=RouteVoice()
        assertEquals("25 metre sonra sola dönüş",v.speak(s,follow(25.0),NearState.BLIND))
        assertNull(v.speak(s+250*ms,follow(24.0)))
        assertEquals("11 metre sonra sola dönüş",v.speak(2*s,follow(11.0)))
        assertEquals("Rota üzerinde sola dönüş noktası",v.speak(3*s,follow(3.0)))
        assertEquals("20 metre sonra sola dönüş",v.speak(4*s,follow(20.0,2)))
    }
    @Test fun warningSilencesRouteAndTheTurnComesBack() {
        val v=RouteVoice()
        assertNull(v.next(s,follow(11.0),NearState.NEAR))
        v.warned(s)
        assertNull(v.next(3*s,follow(10.0),NearState.WATCH))
        assertFalse(v.permits(3*s,NearState.WATCH))
        assertEquals("9 metre sonra sola dönüş",v.next(4*s,follow(9.0),NearState.WATCH))
        v.started()
        // The warning cuts the sentence before it finishes.
        v.warned(4*s+500*ms)
        v.finished()
        assertEquals("7 metre sonra sola dönüş",v.next(8*s,follow(7.0),NearState.WATCH))
    }
    @Test fun rejectedSpeechIsNotCountedAsTold() {
        val v=RouteVoice()
        assertNotNull(v.next(s,follow(11.0),NearState.WATCH))
        assertNotNull(v.next(s+250*ms,follow(11.0),NearState.WATCH))
    }
    @Test fun weakGpsNeverProducesATurnAndStatusDoesNotFlap() {
        val v=RouteVoice()
        val weak=RouteHint(RouteState.FIX)
        assertNull(v.speak(s,weak))
        assertEquals(RouteState.FIX.label,v.speak(3*s,weak))
        assertNull(v.speak(4*s,RouteHint(RouteState.FOLLOW)))
        assertNull(v.speak(5*s,weak))
        assertNull(v.speak(20*s,weak))
        for(state in listOf(RouteState.OFF,RouteState.LOST,RouteState.DENIED,RouteState.COMPASS,RouteState.ARRIVAL))
            assertNull(RouteVoice().next(s,RouteHint(state,turn=Turn(1,90,3.0)),NearState.WATCH))
    }

    private fun view(yaw:Double=0.0,x:Float=0f,session:Int=1):View {
        val r=Math.toRadians(yaw)
        val c=cos(r).toFloat()
        val n=sin(r).toFloat()
        return View(floatArrayOf(c,0f,n,0f, 0f,1f,0f,0f, -n,0f,c,0f, x,1.3f,0f,1f),session)
    }
    private val floor=buildList { for(i in -46..46) for(j in 4..52) add(Point(i*.05f+.01f,0f,-j*.05f-.01f)) }
    private fun box(x:Float,d:Float,half:Float=.2f)=buildList {
        for(i in -8..8) for(h in 1..12) add(Point(x+half*i/8,h*.1f,-d))
    }
    private fun wall(from:Float,to:Float,d:Float=1.2f)=buildList {
        var x=from
        while(x<=to) { for(h in 1..12) add(Point(x,h*.1f,-d)); x+=.05f }
    }
    // Floor behind an obstacle is not visible, so remove it.
    private fun scene(vararg obstacles:List<Point>):List<Point> {
        val solid=obstacles.toList().flatten()
        return floor.filter { p -> solid.none { o -> val k=p.z/o.z; k>=1f && abs(p.x-o.x*k)<.06f } }+solid
    }
    private fun run(p:List<Point>,full:List<Point> = emptyList(),mask:((Int)->Semantics)?=null,frames:Int=12):ScanResult {
        val scan=SideScan(.42f)
        scan.begin(view())
        var last:ScanResult?=null
        for(i in 1..frames) {
            val t=10*s+i*100*ms
            if(full.isNotEmpty()) scan.add(Cloud(t-1,view(),full,1f),true,null,t)
            last=scan.add(Cloud(t,view(),p,.5f),false,mask?.invoke(i),t)
        }
        return last!!
    }
    private fun surface(i:Int,id:Int)=Semantics(Lens(view(),Calibration(12f,10f,50f,50f),100,100,90),
        Mask(32,32,ByteArray(1024) { id.toByte() }),10*s+i*100*ms,10*s+i*100*ms)

    @Test fun obstacleAheadLeavesBothSidesOpen() {
        val r=run(scene(box(0f,1.3f,.15f)))
        assertEquals(Sector.BLOCKED,r.centre)
        assertEquals(listOf(Side.LEFT,Side.RIGHT),r.open)
    }
    @Test fun closedSideIsNeverShownOpen() {
        val r=run(scene(wall(-2.2f,.2f)))
        assertEquals(Sector.BLOCKED,r.left)
        assertEquals(listOf(Side.RIGHT),r.open)
        val l=run(scene(wall(-.2f,2.2f)))
        assertEquals(Sector.BLOCKED,l.right)
        assertEquals(listOf(Side.LEFT),l.open)
        assertEquals("Sol taraf açık görünüyor",l.message)
    }
    @Test fun closedEverywhereSaysNoOpenSide() {
        val r=run(scene(wall(-2.2f,2.2f)))
        assertTrue(r.open.isEmpty())
        assertEquals("Açık taraf bulamadım",r.message)
    }
    @Test fun missingFloorIsUnknownNotOpen() {
        val r=run(floor.filter { it.x<.1f })
        assertNotEquals(Sector.OPEN,r.right)
        assertFalse(Side.RIGHT in r.open)
        assertTrue(run(emptyList()).open.isEmpty())
        assertFalse(run(emptyList()).ground)
    }
    @Test fun processedDepthCanBlockButNeverOpens() {
        val r=run(scene(box(0f,1.3f,.15f)),full=wall(.25f,2.2f))
        assertEquals(listOf(Side.LEFT),r.open)
        val scan=SideScan(.42f)
        scan.begin(view())
        var last:ScanResult?=null
        for(i in 1..12) last=scan.add(Cloud(10*s+i*100*ms,view(),floor,1f),true,null,10*s)
        assertTrue(last!!.open.isEmpty())
    }
    @Test fun dropBlocks() {
        val hole=floor.map { if(it.x>.2f && it.z< -1f) Point(it.x,-.4f,it.z) else it }
        assertFalse(Side.RIGHT in run(hole).open)
    }
    @Test fun surfaceModelOnlyCancels() {
        val road=run(scene(box(0f,1.3f,.15f)),mask={ surface(it,1) })
        assertFalse(Side.LEFT in road.open && Side.RIGHT in road.open)
        assertTrue(Sector.VETO in listOf(road.left,road.right))
        val walk=run(scene(wall(-2.2f,2.2f)),mask={ surface(it,2) })
        assertTrue(walk.open.isEmpty())
    }
    @Test fun oneFrameIsNotEnough() { assertTrue(run(scene(box(0f,1.3f,.15f)),frames=3).open.isEmpty()) }
    @Test fun walkingAwayOrANewAnchorEndsTheScan() {
        val scan=SideScan(.42f)
        scan.begin(view())
        assertNotNull(scan.add(Cloud(10*s,view(x=.3f),floor,.5f),false,null,10*s))
        assertNull(scan.add(Cloud(11*s,view(x=.7f),floor,.5f),false,null,11*s))
        assertFalse(scan.active)
        scan.begin(view())
        assertNull(scan.add(Cloud(12*s,view(session=2),floor,.5f),false,null,12*s))
    }
    @Test fun sidesStayFixedWhileTheTabletTurns() {
        val scan=SideScan(.42f)
        scan.begin(view())
        val p=scene(wall(-2.2f,.2f))
        var last:ScanResult?=null
        for(i in 1..16) {
            val t=10*s+i*100*ms
            last=scan.add(Cloud(t,view(yaw=if(i<8) -35.0 else 35.0),p,.5f),false,null,t)
        }
        assertEquals(listOf(Side.RIGHT),last!!.open)
    }
    @Test fun routeModeRepeatsBlindMoreSlowly() {
        val g=NearGuard(0,8*s)
        assertTrue(g.tick(0))
        assertFalse(g.tick(5*s))
        assertTrue(g.tick(8*s))
    }
}
