package dev.adim.core

import kotlin.test.*

class GuidanceTest {
    private fun at(east:Double=0.0,north:Double=0.0)=Geo(north/111195,east/111195)
    private val route=FootRoute(listOf(at(),at(north=60.0),at(30.0,60.0)))
    private val t=1_000_000_000L
    private fun track(r:RouteTracker,p:Geo,time:Long=t,deg:Double=0.0)=
        r.hint(time,Fix(p,3f,time),Heading(deg,time))

    @Test fun usesBearingRelativeToRearCamera() {
        val hint=track(RouteTracker(route),at(),t,350.0)
        assertEquals(10,hint.aim)
        assertEquals(90,hint.remaining)
        assertTrue(hint.canGuide)
        assertEquals(RouteState.ALIGN,track(RouteTracker(route),at(),t,100.0).state)
        assertEquals(-2.0,signedDegrees(1.0-3.0))
    }

    @Test fun progressTurnAndArrival() {
        val r=RouteTracker(route)
        for(j in 0..6) track(r,at(north=j*10.0),t*(j*5+1))
        val hint=track(r,at(north=60.0),t*32,90.0)
        assertEquals(0,hint.aim)
        assertEquals(30,hint.remaining)
        assertEquals(RouteState.ARRIVAL,track(r,at(27.0,60.0),t*48,90.0).state)
    }

    @Test fun unreliableMeasurementsSuppressHeading() {
        val r=RouteTracker(route)
        assertFalse(r.hint(t,null,null).canGuide)
        assertEquals(RouteState.FIX,r.hint(t,Fix(at(),50f,t),Heading(0.0,t)).state)
        assertFalse(r.hint(10*t,Fix(at(),3f,t),Heading(0.0,10*t)).canGuide)
        assertEquals(RouteState.COMPASS,r.hint(t,Fix(at(),3f,t),Heading(0.0,1L)).state)
        assertEquals(RouteState.LOST,track(r,at(north=50.0),t*2).state)
        assertFalse(RouteHint(RouteState.OFF,0).canGuide)
    }

    @Test fun detourPausesUntilCloseEnough() {
        val r=RouteTracker(route)
        track(r,at())
        assertEquals(RouteState.OFF,track(r,at(17.0),10*t).state)
        assertEquals(RouteState.OFF,track(r,at(9.5),16*t).state)
        assertTrue(track(r,at(4.0),19*t).canGuide)
    }

    @Test fun routeCannotSkipLoopsOrBridgeGaps() {
        assertFailsWith<IllegalArgumentException> { FootRoute(listOf(at(),at(1000.0))) }
        assertFailsWith<IllegalArgumentException> { Geo(200.0,0.0) }
        val loop=FootRoute(listOf(at(),at(0.0,100.0),at(100.0,100.0),at(1.0,0.0)))
        assertEquals(0.0,loop.closest(at(1.0),0.0).first,.05)
    }

    @Test fun sameMaskAndSideChangesCannotTriggerEarlyCues() {
        val s=Stability()
        for(i in 1L..5L) assertNull(s.next(12,i*t/10,1,null).angle)
        assertEquals(12,s.next(12,6*t/10,2,null).angle)
        assertNull(s.next(-12,7*t/10,3,null).angle)
        assertNull(s.next(-12,8*t/10,4,null).angle)
        assertEquals(-12,s.next(-12,9*t/10,5,null).angle)
        assertNull(s.next(-12,t,6,Hold.DANGER).angle)
        assertNull(s.next(-12,2*t,7,null).angle)
        assertNull(s.next(-12,3*t,8,null).angle)
    }

    @Test fun roadAndObstaclesOverrideGps() {
        val sidewalk=buildList {
            for(i in -26..26) for(j in 1..24) add(Blip(i*.1f,j*.1f,Band.FLOOR,2,true))
        }
        assertEquals(24,Paths.search(sidewalk,.42f,24)?.angle)
        assertEquals(-24,Paths.search(sidewalk,.42f,-24)?.angle)
        assertNull(Paths.search(sidewalk+Blip(0f,.3f,Band.FLOOR,1,true),.42f,24))
        assertNull(Paths.search(sidewalk.map { it.copy(surface=0) },.42f,24))
        assertNull(Paths.search(sidewalk+Blip(0f,.3f,Band.DROP,0,true),.42f))
        assertNull(Paths.search(sidewalk+Blip(0f,.3f,Band.BODY,0,true),.42f))
        assertNull(Paths.search(sidewalk+Blip(0f,.3f,Band.HEAD,0,true),.42f))
    }

    @Test fun tonePanPreservesCentreAndVolume() {
        val p=SoundProfile()
        assertEquals(p.volume to p.volume,p.gains(0))
        assertTrue(p.gains(-24).first>p.gains(-24).second)
        assertTrue(p.gains(24).second>p.gains(24).first)
        assertTrue(p.gains(48).first<p.gains(6).first)
        assertFailsWith<IllegalArgumentException> { p.copy(volume=2f) }
    }

    @Test fun farEdgeOfWarningCorridorCannotRecommendStraight() {
        val floor=buildList {
            for(i in -26..26) for(j in 1..26) add(Blip(i*.1f,j*.1f,Band.FLOOR,2,true))
        }
        assertEquals(0,Paths.search(floor,.42f)?.angle)
        for (f in listOf(2.35f,2.45f,2.5f)) {
            val path=Paths.search(floor+Blip(0f,f,Band.BODY,0,true),.42f)
            assertNotEquals(0,path?.angle)
        }
        assertNotEquals(0,Paths.search(floor,.42f,avoidForward=true)?.angle)
    }
}
