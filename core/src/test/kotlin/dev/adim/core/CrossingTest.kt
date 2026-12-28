package dev.adim.core

import kotlin.test.*

class CrossingTest {
    private val m=1.0/111195
    private fun p(east:Double,north:Double)=Geo(north*m,east*m)
    private val route=listOf(p(0.0,0.0),p(0.0,100.0))
    @Test fun aRoadThatCutsTheRouteIsOneCrossing() {
        val two=listOf(listOf(p(-20.0,40.0),p(20.0,40.0)),listOf(p(-20.0,48.0),p(20.0,48.0)))
        val found=crossings(route,two,listOf(p(2.0,41.0)))
        assertEquals(1,found.size)
        assertEquals(40.0,found[0],.5)
    }
    @Test fun aRoadAlongOrEndingAtTheRouteIsNot() {
        val along=listOf(p(1.0,0.0),p(-1.0,100.0))
        val ending=listOf(p(0.0,60.0),p(30.0,60.0))
        assertTrue(crossings(route,listOf(along,ending),listOf(p(20.0,10.0))).isEmpty())
    }
    @Test fun theVoiceNamesItTwiceAndNeverCallsItSafe() {
        val v=RouteVoice()
        fun say(t:Long,d:Int)=v.next(t*1_000_000_000L,RouteHint(RouteState.FOLLOW,crossing=d),NearState.WATCH)?.also { v.started(); v.finished() }
        assertNull(say(1,60))
        assertEquals("18 metre sonra karşıdan karşıya geçiş olabilir. Yaklaşınca dur.",say(2,18))
        assertEquals(RouteState.FOLLOW.label,say(3,15))  // only the usual status, the crossing is not repeated
        assertEquals("Yol geçişi olabilir. Dur, dinle ve kontrol et.",say(4,5))
        assertNull(say(5,3))
        assertNull(say(6,80))
        assertNotNull(say(7,18))
    }
}
