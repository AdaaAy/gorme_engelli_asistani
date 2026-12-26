package dev.adim.core

import kotlin.test.*

class GroundVoiceTest {
    private val s=1_000_000_000L
    @Test fun onlySurfaceSentencesAndNeverDuringBeeps() {
        val v=GroundVoice()
        assertEquals(Risk.ROAD.text,v.next(s,Risk.ROAD,NearState.WATCH))
        assertNull(v.next(s,Risk.ROAD,NearState.NEAR))
        for(r in Risk.entries.filter { it.priority!=2 }) assertNull(v.next(s,r,NearState.WATCH),r.name)
        for(r in Risk.entries) v.next(s,r,NearState.WATCH)?.let { text ->
            assertTrue(Side.entries.none { it.nameTr in text })
        }
    }
    @Test fun repeatsOnlyAfterAPauseAndOffersAnUnspokenSentenceAgain() {
        val v=GroundVoice()
        assertNotNull(v.next(s,Risk.STAIRS,NearState.WATCH))
        assertNotNull(v.next(s+1,Risk.STAIRS,NearState.WATCH))
        v.spoken(s,Risk.STAIRS)
        assertNull(v.next(2*s,Risk.STAIRS,NearState.WATCH))
        assertNotNull(v.next(2*s,Risk.ROAD,NearState.WATCH))
        assertNotNull(v.next(s+GroundVoice.REPEAT,Risk.STAIRS,NearState.WATCH))
    }
}
