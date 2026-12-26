package dev.adim.core

import kotlin.test.*

class ObjectsTest {
    /** Portrait camera image, 240 x 320 inside the 320 square with 40 pixel borders. */
    private val fit=Fit(480,640,Objects.SIDE)
    private fun row(l:Float,t:Float,r:Float,b:Float,s:Float,c:Int)=floatArrayOf(l,t,r,b,s,c.toFloat())

    @Test fun boxesReturnToTheCameraImage() {
        val f=Objects.read(row(100f,80f,160f,240f,.9f,0),fit).single()
        assertEquals(Thing.PERSON,f.thing)
        assertEquals(.25f,f.left,.001f); assertEquals(.25f,f.top,.001f)
        assertEquals(.5f,f.right,.001f); assertEquals(.75f,f.bottom,.001f)
    }
    @Test fun weakOtherAndEmptyBoxesAreLeftOut() {
        val rows=row(100f,80f,160f,240f,.34f,0)+row(100f,80f,160f,240f,.9f,16)+row(0f,0f,30f,320f,.9f,2)+
            row(160f,80f,100f,240f,.9f,2)+row(100f,80f,160f,240f,Float.NaN,2)
        assertTrue(Objects.read(rows,fit).isEmpty())
    }
    @Test fun boxesAreCutAtTheImageEdgeAndSortedByScore() {
        val f=Objects.read(row(0f,-20f,100f,400f,.5f,2)+row(100f,80f,160f,240f,.8f,5),fit)
        assertEquals(listOf(Thing.BUS,Thing.CAR),f.map { it.thing })
        assertEquals(0f,f[1].left); assertEquals(0f,f[1].top); assertEquals(1f,f[1].bottom)
    }
    @Test fun theSummaryCountsAndNeverSaysClear() {
        val one=Found(Thing.PERSON,.9f,0f,0f,1f,1f)
        assertEquals("2 insan · 1 otomobil",Objects.summary(listOf(one,one.copy(thing=Thing.CAR),one)))
        val none=Objects.summary(emptyList())
        for(w in listOf("temiz","açık","güvenli","boş")) assertFalse(w in none)
    }
}
