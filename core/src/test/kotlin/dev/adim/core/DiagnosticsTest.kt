package dev.adim.core

import kotlin.test.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

class DiagnosticsTest {
    @Test fun rawFiltersAreAccountedAndFullDepthIsIsolated() {
        val raw=ByteBuffer.allocate(128).order(ByteOrder.LITTLE_ENDIAN)
        val confidence=ByteBuffer.allocate(64)
        for(i in 0..63) {
            raw.putShort(i*2,when(i) { 0->0; 1->6500; 2->3000; else->1500 }.toShort())
            confidence.put(i,if(i==3) 127 else 200.toByte())
        }
        val view=View(FloatArray(16) { if(it%5==0) 1f else 0f },1)
        val meter=DepthMeter(true)
        meter.track("TRACKING")
        val z=Plane(raw,16,2)
        val c=DepthProjector.decode(1,8,8,z,Plane(confidence,8,1),Calibration(4f,4f,4f,4f),view) { p,r ->
            meter.raw(1,p,r)
        }
        assertEquals(60,c.points.size)
        assertEquals(PixelStats(64,1,1,1,1,60),meter.snapshot(1).pixels)
        meter.smooth(2,DepthProjector.fullCoverage(8,8,z))
        val d=meter.snapshot(2)
        assertEquals(1f,d.fullCenter)
        assertEquals(1,d.count(DepthEvent.RAW))
        assertEquals(1,d.count(DepthEvent.FULL))
        assertEquals(DepthMeter.header.split(',').size,d.csv(2).split(',').size)
    }
    @Test fun rejectedFramesAreMeasuredWithoutBecomingEvidence() {
        val raw=ByteBuffer.allocate(32).order(ByteOrder.LITTLE_ENDIAN)
        for(i in 0..15) raw.putShort(i*2,when(i) { 0->1500; 1->6500; 2->1000; else->0 }.toShort())
        val z=Plane(raw,8,2)
        // Half-size confidence: columns 0-1 read the first value, 2-3 the second.
        val conf=ByteBuffer.wrap(byteArrayOf(200.toByte(),100,0,0))
        val p=DepthProjector.probe(4,4,z,2,2,Plane(conf,2,1))
        assertEquals(PixelProbe(16,3,2,2,75.0,500.0/3),p)
        assertEquals(PixelProbe(16,3,2,null,null,null),DepthProjector.probe(4,4,z))
        val r=RejectedDepth(DepthEvent.PAIR,300_000_000,100_000_000,133_000_000,4,4,2,2,p)
        assertEquals(200.0,r.delayMs)
        assertEquals(33.0,r.confidenceOffsetMs)
        val size=RejectedDepth.HEADER.split(',').size
        assertEquals(size,r.csv(1).split(',').size)
        val missing=r.copy(reason=DepthEvent.OLD,confidenceNs=null,confidenceWidth=null,confidenceHeight=null,
            pixels=DepthProjector.probe(4,4,z))
        assertEquals(size,missing.csv(1).split(',').size)
        assertTrue(missing.csv(1).endsWith(",,,"))
    }
    @Test fun framePairingIsLimitedToTheDepthTest() {
        val f=1_000_000_000L
        val old=f-100_000_000
        assertEquals(DepthPairing.EXACT,depthPairing(f,old,old,true,false))
        assertNull(depthPairing(f,old,f,true,false))
        assertEquals(DepthPairing.FRAME,depthPairing(f,old,f-1_700_000,true,true))
        assertNull(depthPairing(f,old,f-33_000_000,true,true))
        assertNull(depthPairing(f,old,f,false,true))
        assertNull(depthPairing(f,old,old,false,true))
    }
    @Test fun centreDistanceKeepsTheConfidenceLimit() {
        val raw=ByteBuffer.allocate(200).order(ByteOrder.LITTLE_ENDIAN)
        val conf=ByteBuffer.allocate(100)
        // Central fifth is x,y in 4..5.
        fun put(x:Int,y:Int,mm:Int,c:Int) { raw.putShort((y*10+x)*2,mm.toShort()); conf.put(y*10+x,c.toByte()) }
        put(4,4,1000,128); put(5,4,2000,127); put(4,5,3000,255); put(5,5,0,9); put(0,0,500,255)
        val z=Plane(raw,20,2)
        val c=Plane(conf,10,1)
        assertEquals(CentreDepth(4,2,1000,1000,1000),DepthProjector.centre(10,10,z,c))
        assertEquals(CentreDepth(4,3,2000,1000,2000),DepthProjector.centre(10,10,z))
        assertEquals(1,DepthProjector.orphans(10,10,z,c))
        val empty=CentreDepth(4,0,null,null,null)
        assertEquals(CentreDepth.HEADER.split(',').size,empty.csv(1,"FULL",null,3,2).split(',').size)
    }
    @Test fun verySparseReportsNeverRoundToZero() {
        assertEquals("%0",coverageText(0f))
        assertEquals("<%0,1",coverageText(.00001f))
        assertEquals("%0,4",coverageText(.00391f))
    }
    @Test fun staleAndLostFramesCannotBecomeCurrent() {
        val meter=DepthMeter(true)
        meter.track("TRACKING")
        meter.smooth(3,1f)
        assertFalse(meter.snapshot(4).recent)
        meter.raw(5,PixelStats(1,0,0,0,0,1),1f)
        assertTrue(meter.snapshot(6).recent)
        assertFalse(meter.snapshot(500_000_006).recent)
        meter.track("INSUFFICIENT_LIGHT")
        assertTrue(meter.snapshot(7).message.contains("Işık"))
        meter.track("TRACKING")
        assertNull(meter.snapshot(8).center)
        assertEquals(1,meter.snapshot(8).usableFrames)
    }
    @Test fun compareOnlySameStampAndAcquisitionWithSameRangeRule() {
        val meter=DepthMeter(true)
        meter.track("TRACKING")
        meter.raw(1,PixelStats(1,1,0,0,0,0),0f)
        meter.rangeSample(77,.5f)
        meter.smooth(1,.7f,78)
        meter.smooth(2,.9f,77)
        assertEquals(0,meter.snapshot(2).pairs)
        meter.raw(3,PixelStats(1,0,1,0,0,0),0f)
        meter.rangeSample(79,.5f)
        meter.smooth(3,.75f,79)
        val d=meter.snapshot(4)
        assertEquals(.5,d.pairedRaw)
        assertEquals(.75,d.pairedFull)
        assertEquals(0,d.usableFrames)
        assertEquals(1,d.pairs)
    }
    @Test fun timestampsAreMonotonicAndBounded() {
        val f=1_000_000_000L
        assertNull(depthReject(f,f,0))
        assertEquals(DepthEvent.WAITING,depthReject(f,0,0))
        assertEquals(DepthEvent.DUPLICATE,depthReject(f,f,f))
        assertEquals(DepthEvent.OLD,depthReject(f,f-250_000_001,0))
        assertEquals(DepthEvent.FUTURE,depthReject(f,f+25_000_001,0))
    }
    @Test fun timingUsesRatesAndTailLatencySeparately() {
        val m=SessionMeter()
        repeat(61) { m.add(it*100_000_000L,if(it<56) 100.0 else 300.1) }
        val score=m.score()
        assertEquals(10.0,score.hz)
        assertEquals(301,score.p95)
        assertEquals(5,score.late)
        assertTrue(score.summary.contains("gecikiyor"))
        val unknown=SessionMeter()
        repeat(61) { unknown.add(it*100_000_000L,null) }
        assertNull(unknown.score().p95)
        assertTrue(unknown.score().summary.contains("belirsiz"))
    }
    @Test fun thermalBackoffPreservesFastLane() {
        assertTrue(intervalNs(0,40.0)<100_000_000)
        assertTrue(intervalNs(0,440.0)>=440_000_000)
        assertTrue(intervalNs(2,30.0)>intervalNs(1,30.0))
    }
}
