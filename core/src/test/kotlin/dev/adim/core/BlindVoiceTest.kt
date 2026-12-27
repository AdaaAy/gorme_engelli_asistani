package dev.adim.core

import kotlin.test.*

class BlindVoiceTest {
    private val s=1_000_000_000L
    @Test fun theSentenceComesOnceAndTonesFollow() {
        val v=BlindVoice()
        assertEquals(BlindCue.SENTENCE,v.next(0,"a"))
        val cues=(1..7).map { v.next(it*4*s,"a") }
        assertTrue(cues.all { it==BlindCue.TONE },cues.toString())
        assertEquals(BlindCue.SENTENCE,v.next(32*s,"a"))
    }
    @Test fun flickeringDepthDoesNotRepeatTheSentence() {
        val v=BlindVoice()
        v.next(0,"a")
        assertEquals(BlindCue.NONE,v.next(1*s,"a"))
        assertEquals(BlindCue.TONE,v.next(3*s,"a"))
        assertEquals(BlindCue.NONE,v.next(4*s,"a"))
        assertEquals(BlindCue.TONE,v.next(6*s,"a"))
    }
    @Test fun aNewReasonIsSaidAtOnce() {
        val v=BlindVoice()
        v.next(0,"a")
        assertEquals(BlindCue.SENTENCE,v.next(1*s,"b"))
    }
}
