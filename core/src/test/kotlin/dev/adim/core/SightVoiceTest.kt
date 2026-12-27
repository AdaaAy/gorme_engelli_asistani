package dev.adim.core

import kotlin.test.*

class SightVoiceTest {
    private val s=1_000_000_000L
    @Test fun darknessMustLastAndIsRepeatedRarely() {
        val v=SightVoice(0)
        v.update(20*s,true,false,20*s); assertNull(v.loss)
        v.update(21*s,false,false,21*s); v.update(22*s,true,false,22*s); assertNull(v.loss)
        v.update(24*s,true,false,24*s)
        assertEquals(Loss.DARK,v.next(24*s,NearState.WATCH))
        assertEquals(Loss.DARK,v.next(24*s,NearState.WATCH),"unspoken sentence is offered again")
        v.spoken(24*s,Loss.DARK)
        // One bright frame does not start it over.
        v.update(25*s,false,false,25*s); assertEquals(Loss.DARK,v.loss)
        assertNull(v.next(25*s,NearState.WATCH))
        v.update(26*s,true,false,54*s)
        assertEquals(Loss.DARK,v.next(24*s+SightVoice.REPEAT,NearState.WATCH))
        v.update(55*s,false,false,55*s); v.update(57*s,false,false,57*s); assertNull(v.loss)
    }
    @Test fun aFailedOrSilentModelIsNamedEvenBeforeItsFirstResult() {
        val v=SightVoice(0)
        v.update(14*s,false,false,0); assertNull(v.loss)
        v.update(15*s,false,false,0); assertEquals(Loss.STOPPED,v.loss)
        v.update(16*s,false,false,16*s); assertNull(v.loss)
        v.update(21*s,false,false,16*s); assertEquals(Loss.STOPPED,v.loss)
        val w=SightVoice(0); w.update(s,true,true,s); assertEquals(Loss.STOPPED,w.next(s,NearState.WATCH))
    }
    @Test fun obstaclesAndMissingDepthComeFirst() {
        val v=SightVoice(0); v.update(s,false,true,0)
        assertNull(v.next(s,NearState.NEAR)); assertNull(v.next(s,NearState.BLIND)); assertNotNull(v.next(s,NearState.WATCH))
    }
}
