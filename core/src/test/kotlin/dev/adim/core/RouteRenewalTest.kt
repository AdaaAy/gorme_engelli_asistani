package dev.adim.core

import kotlin.test.*

class RouteRenewalTest {
    private val s=1_000_000_000L
    private val start=Geo(38.4,27.1)
    private val goal=Geo(38.402,27.1)

    @Test fun distinctAccurateFixesAndBackoffLimitRequests() {
        val gate=RouteRenewal()
        fun off(i:Int,stamp:Int=i,error:Float=3f)=gate.due(RouteState.OFF,Fix(start,error,stamp*s),i*s)
        assertFalse(off(1))
        assertFalse(off(3,1))
        assertFalse(off(5,1))
        assertFalse(off(6,error=10f))
        assertFalse(off(7))
        assertFalse(off(9))
        assertTrue(off(11))
        var t=11
        for(delay in listOf(15,30,60,60)) {
            gate.complete(t*s,false)
            for(i in 1 until delay) assertFalse(off(t+i))
            t+=delay
            assertFalse(off(t))
            assertFalse(off(t+2))
            assertTrue(off(t+4))
            t+=4
        }
    }

    @Test fun replacementCannotChangeProviderDestinationOrIntroduceAGap() {
        val old=FootRoute(listOf(start,goal),goal,google=true)
        val short=FootRoute(listOf(start,Geo(38.4017,27.1)),partial=true,google=true,refreshTarget=goal)
        val shorter=FootRoute(listOf(start,Geo(38.4016,27.1)),partial=true,google=true,refreshTarget=goal)
        assertFalse(old.accepts(FootRoute(listOf(start,goal),goal),start))
        assertFalse(old.accepts(FootRoute(listOf(start,goal),start,google=true),start))
        assertFalse(old.accepts(short,start))
        assertFalse(short.accepts(shorter,start))
        assertFalse(old.accepts(old,Geo(38.4,27.1004)))
        assertTrue(short.accepts(old,start))
    }

    private fun RouteVoice.say(t:Long,h:RouteHint,near:NearState=NearState.WATCH)=
        next(t*s,h,near)?.also { started(); finished() }

    @Test fun crossingAndObstaclePrecedeNewTurnOnReusedIndex() {
        val voice=RouteVoice()
        val old=RouteHint(RouteState.FOLLOW,remaining=200,turn=Turn(1,-90,44.0))
        assertContains(voice.say(1,old)!!,"sola")
        assertContains(voice.say(2,old.copy(crossing=4))!!,"Dur")
        val next=old.copy(refresh=Refresh.UPDATED,turn=Turn(1,90,60.0),crossing=6)
        voice.warned(3*s)
        assertNull(voice.say(4,next))
        assertNull(voice.say(6,next,NearState.NEAR))
        assertContains(voice.say(7,next)!!,"Dur")
        val opening=voice.say(8,next)!!
        assertContains(opening,"Rota yenilendi")
        assertContains(opening,"sağa")
        assertNull(voice.say(9,next))
    }

    @Test fun intermittentFixDoesNotRepeatDeviationAndFailure() {
        val v=RouteVoice()
        val off=RouteHint(RouteState.OFF)
        assertNull(v.say(1,off))
        assertEquals(off.label,v.say(3,off))
        val failed=off.copy(refresh=Refresh.FAILED)
        assertContains(v.say(7,failed)!!,"alınamadı")
        v.say(8,RouteHint(RouteState.FIX))
        v.say(19,RouteHint(RouteState.FIX))
        assertNull(v.say(20,off))
        assertNull(v.say(40,failed))
        v.say(41,RouteHint(RouteState.FOLLOW))
        v.say(45,RouteHint(RouteState.FOLLOW))
        assertNull(v.say(50,off))
        assertEquals(off.label,v.say(54,off))
    }
}
