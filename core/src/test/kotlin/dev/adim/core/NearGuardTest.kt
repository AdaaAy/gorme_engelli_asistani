package dev.adim.core

import kotlin.test.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

class NearGuardTest {
    private val ms=1_000_000L
    private val far=NearView(1f,0f,0f,-1)
    private val near=NearView(1f,.5f,.6f,4)
    private val between=NearView(1f,0f,.6f,-1)
    private val measured=NearView(.1f,0f,0f,-1)
    private val empty=NearView(0f,0f,0f,-1)
    private fun NearGuard.feed(from:Int,to:Int,v:NearView,processed:Boolean=true,step:Int=33):Int {
        for(t in from until to step step) {
            if(processed && v.valid>0) sample(t*ms,false,measured)
            sample(t*ms,processed,v)
        }
        return to
    }
    private fun watching():NearGuard=NearGuard(0).apply {
        tracking(true)
        feed(0,1200,far)
        assertEquals(NearState.WATCH,state)
    }

    @Test fun startsBlindAndSaysSoUntilDepthArrives() {
        val g=NearGuard(0)
        assertTrue(g.tick(0))
        assertFalse(g.tick(100*ms))
        assertTrue(g.tick(4100*ms))
        g.tracking(true)
        g.feed(4200,6000,empty)
        assertEquals(NearState.BLIND,g.state)
        g.feed(6000,6900,far)
        assertEquals(NearState.BLIND,g.state)
        g.feed(6900,7200,far)
        assertEquals(NearState.WATCH,g.state)
        assertTrue(g.tick(7200*ms))
    }
    @Test fun oneOrTwoFramesDoNotWarnButConsistentDepthDoes() {
        val g=watching()
        g.sample(1200*ms,true,near)
        g.sample(1233*ms,true,near)
        g.feed(1266,1500,far)
        assertEquals(NearState.WATCH,g.state)
        g.feed(2000,2500,near)
        assertEquals(NearState.NEAR,g.state)
    }
    @Test fun rawAloneCanWarn() {
        val g=watching()
        for(t in 1200..1700 step 33) g.sample(t*ms,true,far)
        g.feed(1700,2150,NearView(.15f,.12f,.12f,4),processed=false,step=140)
        assertEquals(NearState.NEAR,g.state)
    }
    @Test fun lostDepthNeverClearsAnObstacle() {
        val g=watching()
        g.feed(1200,1700,near)
        assertEquals(NearState.NEAR,g.state)
        g.tracking(false)
        g.tick(1800*ms)
        assertEquals(NearState.NEAR,g.state)
        assertTrue(g.tick(2400*ms))
        assertEquals(NearState.BLIND,g.state)
        // Short recovery is not enough.
        g.tracking(true)
        g.feed(2500,3300,far)
        assertEquals(NearState.BLIND,g.state)
        g.feed(3300,3700,far)
        assertEquals(NearState.WATCH,g.state)
    }
    @Test fun warningHoldsBetweenTheTwoLimitsAndNeedsASecondToEnd() {
        val g=watching()
        g.feed(1200,1700,near)
        g.feed(1700,4000,between)
        assertEquals(NearState.NEAR,g.state)
        g.feed(4000,4900,far)
        assertEquals(NearState.NEAR,g.state)
        g.feed(4900,5200,far)
        assertEquals(NearState.WATCH,g.state)
    }
    @Test fun frozenCameraBecomesBlindWithoutNewSamples() {
        val g=watching()
        g.tick(1300*ms)
        g.tick(1900*ms)
        assertEquals(NearState.BLIND,g.state)
    }
    @Test fun inventedDepthWithoutMeasurementsIsBlind() {
        val g=NearGuard(0)
        g.tracking(true)
        for(t in 0..5000 step 33) { g.sample(t*ms,true,far); g.sample(t*ms,false,NearView(.005f,0f,0f,-1)) }
        assertEquals(NearState.BLIND,g.state)
        val w=watching()
        for(t in 1200..4000 step 33) w.sample(t*ms,true,far)
        assertEquals(NearState.WATCH,w.state)
        for(t in 4000..4400 step 33) w.sample(t*ms,true,far)
        assertEquals(NearState.BLIND,w.state)
        // An obstacle still warns, and unsupported far depth cannot end the warning.
        for(t in 4400..4900 step 33) w.sample(t*ms,true,near)
        assertEquals(NearState.NEAR,w.state)
        for(t in 4900..9000 step 33) w.sample(t*ms,true,far)
        assertEquals(NearState.BLIND,w.state)
    }
    @Test fun depthBeyondRangeIsNotSeeing() {
        val raw=ByteBuffer.allocate(160*90*2).order(ByteOrder.LITTLE_ENDIAN)
        for(i in 0 until 160*90) raw.putShort(i*2,(if(i%4==0) 3000 else 7500).toShort())
        assertEquals(.25f,DepthProjector.near(160,90,Plane(raw,320,2)).valid,.02f)
    }
    @Test fun samplesWithoutTrackingAreIgnored() {
        val g=NearGuard(0)
        g.feed(0,3000,near)
        assertEquals(NearState.BLIND,g.state)
    }
    @Test fun cadenceAnnouncesChangesAtOnce() {
        val g=watching()
        assertTrue(g.tick(1200*ms))
        assertFalse(g.tick(1210*ms))
        g.feed(1220,1500,near)
        assertTrue(g.tick(1500*ms))
        assertFalse(g.tick(1600*ms))
        g.feed(1500,3010,near)
        assertTrue(g.tick(3010*ms))
    }
    @Test fun noMessageClaimsAClearPath() {
        for(s in NearState.entries) for(word in listOf("temiz","boş","güvenli","geç"))
            assertFalse(s.message.lowercase().contains(word),s.message)
    }
    @Test fun narrowOffCentreObstacleFillsItsOwnCell() {
        val raw=ByteBuffer.allocate(160*90*2).order(ByteOrder.LITTLE_ENDIAN)
        val conf=ByteBuffer.allocate(160*90)
        for(v in 0 until 90) for(u in 0 until 160) {
            raw.putShort((v*160+u)*2,(if(u in 40..48) 1200 else if(u<32) 500 else 4000).toShort())
            conf.put(v*160+u,if(v<45) 200.toByte() else 100)
        }
        val z=Plane(raw,320,2)
        val full=DepthProjector.near(160,90,z)
        assertEquals(1f,full.valid)
        assertEquals(9f/32,full.near,.001f)
        assertEquals(6,full.cell)
        val trusted=DepthProjector.near(160,90,z,Plane(conf,160,1))
        assertEquals(.5f,trusted.valid,.001f)
        assertEquals(NearView(0f,0f,0f,-1),DepthProjector.near(160,90,Plane(ByteBuffer.allocate(160*90*2),320,2)))
    }
}
