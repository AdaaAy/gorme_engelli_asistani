package dev.adim.core

import kotlin.test.*
import java.nio.ByteBuffer
import java.nio.ByteOrder

class PrototypeSafetyTest {
    @Test fun unvalidatedDepthCannotProduceDistanceOrAvoidanceEvenWithSidewalkAndGps() {
        val scene=Scene(1,Alert(Risk.URGENT,distance=.5f,ttc=.3f),.8f,100,
            fused=true,sidewalkShare=1f,passage=Passage(-24,.9f),guide=Guide(-24,null),
            route=RouteHint(RouteState.FOLLOW,aim=-24))
        val result=PrototypeSafety.apply(scene)
        assertEquals(Risk.URGENT,result.alert.risk)
        assertNull(result.alert.distance)
        assertNull(result.alert.ttc)
        assertNull(result.guide.angle)
        assertNull(result.passage)
        assertEquals(scene.route,result.route)
    }
    @Test fun routeCannotInterruptHazardOrBusySpeech() {
        val gate=RouteSpeechGate()
        assertTrue(gate.permits(1,Risk.OBSERVE,false))
        gate.hazardRequested(1_000_000_000)
        assertFalse(gate.permits(2_000_000_000,Risk.UNCERTAIN,false))
        assertFalse(gate.permits(5_000_000_000,Risk.URGENT,false))
        assertFalse(gate.permits(5_000_000_000,Risk.OBSERVE,true))
        assertTrue(gate.permits(5_000_000_000,Risk.OBSERVE,false))
    }
    @Test fun recoveredThenLostDataGetsANewWarningWithoutWaitingForOldReminder() {
        val gate=CuePolicy()
        assertFalse(gate.accept(Alert(Risk.UNCERTAIN),0))
        assertTrue(gate.accept(Alert(Risk.UNCERTAIN),1_000_000_000))
        assertFalse(gate.accept(Alert(Risk.OBSERVE),2_000_000_000))
        assertFalse(gate.accept(Alert(Risk.TRACKING),3_000_000_000))
        assertTrue(gate.accept(Alert(Risk.TRACKING),4_000_000_000))
    }
    @Test fun continuedDataLossDoesNotRepeatOnReasonChangesBeforeFifteenSeconds() {
        val gate=CuePolicy()
        gate.accept(Alert(Risk.UNCERTAIN),0)
        assertTrue(gate.accept(Alert(Risk.UNCERTAIN),1_000_000_000))
        assertFalse(gate.accept(Alert(Risk.STALE),2_000_000_000))
        assertFalse(gate.accept(Alert(Risk.STALE),3_000_000_000))
        assertFalse(gate.accept(Alert(Risk.STALE),15_000_000_000))
        assertTrue(gate.accept(Alert(Risk.STALE),16_000_000_000))
    }
    @Test fun diagnosticCountsDistinguishMissingRangeConfidenceAndNeighborRejection() {
        val v=View(floatArrayOf(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,0f,1.3f,0f,1f),1)
        fun inspect(values:List<Int>,confidence:Int):DepthProjection {
            val z=ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            values.forEachIndexed { i,n -> z.putShort(i*2,n.toShort()) }
            return DepthProjector.inspect(1,2,2,Plane(z,4,2),
                Plane(ByteBuffer.wrap(ByteArray(4){confidence.toByte()}),2,1),Calibration(1f,1f,1f,1f),v)
        }
        assertEquals("ZERO_DEPTH",inspect(List(4){0},255).counts.status)
        assertEquals("OUT_OF_RANGE",inspect(List(4){100},255).counts.status)
        assertEquals("LOW_CONFIDENCE",inspect(List(4){1000},127).counts.status)
        assertEquals("NEIGHBOR_FILTERED",inspect(listOf(1000,2000,3000,4000),255).counts.status)
        val valid=inspect(List(4){1000},255)
        assertEquals(DepthCounts(4,4,4,4,4),valid.counts)
        assertEquals("VALID_POINTS",valid.counts.status)
        assertEquals(4,valid.cloud.points.size)
    }
    @Test fun liveModelAndSchedulingAreExplicit() {
        assertEquals(Model.PPV,Model.INITIAL)
        assertEquals(80_000_000,intervalNs(0,70.0))
        assertTrue(intervalNs(3,70.0)>intervalNs(0,70.0))
    }
}
