package tr.cevre

import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class ViewCheckTest {
    private fun sample(at:Long,level:Int=100) = Sample(at,0,IntArray(768){level})

    @Test fun paddedRowsAndRotation() {
        val buffer = ByteBuffer.wrap(ByteArray(24*48) { if (it%48 < 32) 100 else 10 })
        val s = sampleY(0,0,buffer,32,24,48,1)
        assertArrayEquals(sample(0).light,s.light)
        assertTrue(different(s,s.copy(rotation=90)))
    }
    @Test fun changesIncludingTransientOnes() {
        val w = ViewWindow()
        w.add(sample(0))
        w.add(sample(250,104))
        assertEquals(Match.SIMILAR,w.check(0,260))
        w.add(sample(500,200))
        w.add(sample(750))
        assertEquals(Match.CHANGED,w.check(0,800))
        assertEquals(Match.UNKNOWN,w.check(0,1650))
        assertEquals(Match.UNKNOWN,w.check(2,800))
    }
    @Test fun missingFramesAreNotGoodMatches() {
        val w = ViewWindow()
        w.add(sample(0))
        w.add(sample(1000))
        assertEquals(Match.UNKNOWN,w.check(0,1000))
    }
    @Test fun localStudy() {
        val w = ViewWindow()
        val study = DelayStudy()
        for (t in 0L..30000L step 250L) {
            w.add(sample(t))
            if (t>=8000 && t%1000==0L) study.observe(w,t)
        }
        assertEquals(3,study.summary().lines().count { it.contains("23 ölçümden 0") })
    }
    @Test fun lateStartVsSpeechBudget() {
        val n = Notice("Karede kutu.",0,1,Mode.AUTO.ttl)
        assertFalse(n.expired(6994))
        assertTrue(n.expired(8000))
        assertTrue(n.speechBudget > 8000-6994)
    }
    @Test fun boundedReportExcludesContent() {
        val t = Trials()
        repeat(63) { t.add(Trial(it,Model.LIVE,Mode.AUTO,800,Outcome.OFFERED,"private")) }
        val last = t.items.first()
        last.ratings = setOf(Rating.CUT,Rating.USEFUL)
        last.audio = AudioEnd.REPLACED
        val data = t.export()
        assertEquals(60,t.items.size)
        assertFalse("private" in data)
        assertTrue("CUT" in data && "REPLACED" in data)
    }
}
