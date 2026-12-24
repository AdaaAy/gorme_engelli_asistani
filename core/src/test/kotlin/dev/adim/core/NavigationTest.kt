package dev.adim.core

import kotlin.test.*
import kotlin.math.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.io.*

class NavigationTest {
    private fun view(z:Float=0f,epoch:Int=1) = View(floatArrayOf(
        1f,0f,0f,0f, 0f,1f,0f,0f, 0f,0f,1f,0f, 0f,1.32f,z,1f),epoch)

    private val base=2_000_000_000L
    private fun time(i:Int)=base+i*100_000_000L
    private fun floorPoints(slope:Float=0f)=buildList {
        for (i in -16..16) for (j in 5..38) {
            val x=i/10f+.02f
            val z= -j/10f-.02f
            add(Point(x,slope*z,z)); add(Point(x+.02f,slope*z+.004f,z-.01f))
        }
    }
    private val floor=floorPoints()
    private fun wall(d:Float,h:Float=1f,x:Float=.02f) = buildList {
        for (i in -1..1) for (j in 0..5) add(Point(x+.1f*i,h+.002f*j,-d-.03f))
    }
    private fun sample(i:Int,p:List<Point> = floor,v:View=view())= Cloud(time(i),v,p,.5f)
    private fun mask(i:Int,id:Int=2,v:View=view()) = Semantics(
        Lens(v,Calibration(12f,10f,50f,50f),100,100,90),Mask(32,32,ByteArray(1024){id.toByte()}),time(i),time(i))
    private fun scene(p:List<Point>,label:Int=2):Scene {
        val n=Navigator()
        n.update(sample(0,p),mask(0,label),time(0))
        return n.update(sample(1,p),mask(1,label),time(1))!!
    }

    @Test fun surfaceWarningsRequireTwoMasksAndNeverApproveCrossings() {
        for(id in 3 until Surface.COUNT) {
            val n=Navigator()
            n.update(sample(0),mask(0,id),time(0))
            val once=n.update(sample(1),mask(1,id),time(1))!!
            val reused=n.update(sample(2),mask(1,id),time(2))!!
            val twice=n.update(sample(3),mask(3,id),time(3))!!
            assertEquals(Risk.OBSERVE,once.alert.risk)
            assertEquals(Risk.OBSERVE,reused.alert.risk)
            val risk=when(id) {
                3,4,Surface.CROSSING->Risk.CROSSING
                5->Risk.CURB
                6->Risk.CURB_CUT
                Surface.STAIRS->Risk.STAIRS
                else->Risk.OBSERVE }
            assertEquals(risk,twice.alert.risk)
            assertNull(twice.guide.angle)
            assertNull(twice.passage)
        }
    }
    @Test fun slopeAndHeightTolerance() {
        val f=GroundFit.find(sample(0,floorPoints(.12f)+wall(1f)),null)!!
        assertEquals(1.32f,f.height(view().origin),.04f)
        assertEquals(6.84f,f.slopeDegrees,.5f)
    }
    @Test fun wallCannotBecomeGround() {
        assertNull(GroundFit.find(sample(0,wall(1f)),null))
        val g=scene(wall(1f))
        assertNull(g.cameraHeight)
        assertEquals(Band.UNRESOLVED,g.alert.band)
        assertNull(g.passage)
    }
    @Test fun sparsePixelsDoNotCreateDropsOrPaths() {
        val g=scene(emptyList())
        assertEquals(Risk.UNCERTAIN,g.alert.risk)
        assertNull(g.passage)
    }
    @Test fun groundWithoutSemanticEvidenceRemainsUncertain() {
        val nav=Navigator()
        for(i in 0..3) {
            val result=nav.update(sample(i),null,time(i))!!
            assertEquals(Risk.UNCERTAIN,result.alert.risk)
            assertNull(result.guide.angle)
            assertNull(result.passage)
        }
    }
    @Test fun nearDenseObjectBypassesConfirmation() {
        val g=Navigator().update(sample(0,floor+wall(.6f)),null,time(0))!!
        assertEquals(Risk.URGENT,g.alert.risk)
    }
    @Test fun allVerticalLayers() {
        for ((height,band) in listOf(.17f to Band.LOW, .97f to Band.BODY,1.7f to Band.HEAD,-.2f to Band.DROP)) {
            val g=scene(floor+wall(1.2f,height))
            assertEquals(band,g.alert.band)
            assertTrue(g.alert.risk.priority>=3)
            assertNull(g.passage)
            assertTrue(g.conflict)
        }
    }
    @Test fun multipleRisersRemainAnHypothesis() {
        val g=scene(floor+wall(1.3f,.13f)+wall(1.7f,.28f))
        assertTrue(g.stepPattern)
    }
    @Test fun roadNeedsDistinctMasks() {
        val nav=Navigator()
        for(i in 0..2) {
            val g=nav.update(sample(i),mask(0,1),time(i))!!
            assertNotEquals(Risk.ROAD,g.alert.risk)
            assertNull(g.passage)
        }
        assertEquals(Risk.ROAD,nav.update(sample(3),mask(3,1),time(3))!!.alert.risk)
    }
    @Test fun projectionRotatesAndRejectsBehindCamera() {
        val k=Lens(view(),Calibration(50f,50f,50f,50f),100,100,90)
        val m=Mask(2,2,byteArrayOf(1,2,3,4))
        assertEquals(2,k.label(Point(-.4f,1.7f,-1f),m))
        assertEquals(0,k.label(Point(0f,1.32f,1f),m))
    }
    @Test fun ageEpochAndTranslationBlockFusion() {
        assertFalse(mask(0).aligned(view(),time(4),time(4)))
        assertFalse(mask(0).aligned(view(epoch=2),time(0),time(0)))
        assertFalse(mask(0).aligned(view(.7f),time(0),time(0)))
        assertFalse(mask(0).aligned(view(),time(1),time(5)))
        assertTrue(mask(0).aligned(view(.1f),time(1),time(1)))
    }
    @Test fun noReuseAfterGapOrTrackingLoss() {
        val n=Navigator()
        val obs=floor+wall(1.4f)
        n.update(sample(0,obs),null,time(0))
        assertNull(n.update(sample(0,obs),null,time(0)))
        assertNull(n.update(sample(1,obs,view(epoch=2)),null,time(1))!!.alert.distance)
        assertNull(n.update(sample(8,obs,view(epoch=2)),null,time(8))!!.alert.distance)
        n.reset()
        assertNull(n.update(sample(9,obs),null,time(9))!!.alert.distance)
    }
    @Test fun staticWorldEgoMotionAndTtc() {
        val n=Navigator()
        val states=(0..6).map {
            n.update(sample(it,floor+wall(2.2f),view(-it*.14f)),null,time(it))!!
        }
        val final=states.last()
        assertTrue(final.speed!!>1f)
        assertEquals(0,final.moving)
        assertTrue(final.alert.ttc!! in .4f..1.4f)
        assertEquals(Risk.URGENT,final.alert.risk)
    }
    @Test fun approachingAndReceding() {
        for (sign in listOf(-1,1)) {
            val n=Navigator()
            val g=(0..5).map {
                n.update(sample(it,floor+wall(1.7f+sign*it*.1f)),null,time(it))!!
            }.last()
            assertTrue(g.moving>=1)
            if(sign==-1) assertNotNull(g.alert.ttc) else assertNull(g.alert.ttc)
        }
    }
    @Test fun unobservedIsNotFree() {
        val s=scene(floor)
        assertEquals(0,s.passage?.angle)
        assertNull(scene(floor,0).passage)
        val gaps=scene(floor+wall(1.4f,x=-.4f)+wall(1.4f,x=.4f))
        assertTrue(gaps.gap!!<.84f)
        assertNull(gaps.passage)
    }
    @Test fun guidanceNeedsIndependentEvidenceAndStopsOnHazardAndRouteLoss() {
        val n=Navigator()
        for(i in 0..4) {
            val scene=n.update(sample(i),mask(i),time(i))!!
            if(i<=2) assertNull(scene.guide.angle)
            if(i==4) assertEquals(0,scene.guide.angle)
        }
        val off=n.update(sample(5),mask(5),time(5),RouteHint(RouteState.OFF))!!
        assertNull(off.guide.angle)
        assertEquals(Hold.ROUTE,off.guide.reason)
        assertNull(n.update(sample(6),mask(6),time(6))!!.guide.angle)
        val urgent=n.update(sample(7,floor+wall(.55f)),mask(7),time(7))!!
        assertEquals(Risk.URGENT,urgent.alert.risk)
        assertEquals(Hold.DANGER,urgent.guide.reason)
        assertNull(urgent.guide.angle)
    }

    @Test fun trackerKeepsDistantMovingObjectOutsideTheLocalCorridor() {
        val n=Navigator()
        val final=(0..5).map {
            n.update(sample(it,floor+wall(1.5f,x=1.2f+it*.09f)),mask(it),time(it))!!
        }.last()
        assertTrue(final.moving>0)
        assertEquals(0,final.guide.angle)
    }
    @Test fun alternateRequiresGroundAndBodyClearance() {
        val data=buildList {
            for(i in -22..22) for(j in 4..25) add(Blip(i*.1f,j*.1f,Band.FLOOR,2,true))
            add(Blip(0f,1.8f,Band.BODY,0,true))
        }
        val result=Paths.search(data,.42f)
        assertNotNull(result)
        assertNotEquals(0,result.angle)
        assertNull(Paths.search(data.map { it.copy(fresh=false) },.42f))
    }
    @Test fun memoryExpiresWithoutBeingResubmittedAsFresh() {
        val n=Navigator()
        n.update(sample(0,floor+wall(1.3f)),null,time(0))
        val a=n.update(sample(1),null,time(1))!!
        assertTrue(a.radar.any { !it.fresh && it.band==Band.BODY })
        assertNull(a.alert.distance)
        for(i in 2..5) n.update(sample(i),null,time(i))
        assertFalse(n.update(sample(6),null,time(6))!!.radar.any{it.band==Band.BODY})
    }
    @Test fun projectorRespectsStrideConfidenceAndOutliers() {
        val z=ByteBuffer.allocate(120).order(ByteOrder.LITTLE_ENDIAN)
        val q=ByteBuffer.allocate(100)
        for(i in 0..3) for(j in 0..3) {
            z.putShort(j*24+i*4,if (i==0 && j==0) 5000 else 1000)
            q.put(j*20+i*2,if(j==3) 127 else (-1).toByte())
        }
        val c=DepthProjector.decode(1,4,4,Plane(z,24,4),Plane(q,20,2),Calibration(5f,5f,2f,2f),view())
        assertEquals(11,c.points.size)
        assertTrue(c.points.all { it.z== -1f })
    }
    @Test fun preemptionAndRefractoryPeriod() {
        val gate=CuePolicy()
        assertFalse(gate.accept(Alert(Risk.OBSERVE),time(0)))
        assertFalse(gate.accept(Alert(Risk.UNCERTAIN),time(1)))
        assertTrue(gate.accept(Alert(Risk.UNCERTAIN),time(10)))
        assertTrue(gate.accept(Alert(Risk.OBSTACLE),time(11)))
        assertFalse(gate.accept(Alert(Risk.OBSTACLE),time(12)))
        assertTrue(gate.accept(Alert(Risk.URGENT),time(13)))
        assertFalse(gate.accept(Alert(Risk.URGENT),time(14)))
    }
    @Test fun thermalAndQuality() {
        assertTrue(intervalNs(3,20.0)>intervalNs(0,20.0))
        assertTrue(intervalNs(0,800.0)>intervalNs(0,20.0))
        assertNotNull(Quality(1,5,2).issue)
        assertNull(Quality(110,100,35).issue)
    }

    @Test fun geometryAndLensRoundTrip() {
        val c=sample(2,floor+wall(1.4f),view(-.22f))
        val out=ByteArrayOutputStream()
        val lens=mask(2).lens
        DataOutputStream(out).use {
            Recording.writeFrame(it,c)
            Recording.writeLens(it,lens,c.stamp)
        }
        val input=DataInputStream(ByteArrayInputStream(out.toByteArray()))
        val copy=Recording.readFrame(input)
        assertEquals(c.stamp,copy.stamp)
        assertEquals(c.points.size,copy.points.size)
        assertEquals(c.points.last().z,copy.points.last().z,.001f)
        val (cam,t)=Recording.readLens(input)
        assertEquals(c.stamp,t)
        assertEquals(lens.rotation,cam.rotation)
        assertEquals(lens.k,cam.k)
        assertTrue(lens.view.matrix().contentEquals(cam.view.matrix()))
        assertEquals(0,input.available())
    }

    @Test fun replayRejectsFutureAndExpiredInference() {
        val r=Replay(listOf(TimedMask(mask(0),time(2))),Settings())
        assertFalse(r.next(sample(1))!!.fused)
        assertTrue(r.next(sample(2))!!.fused)
        assertFalse(r.next(sample(4))!!.fused)
    }

    @Test fun trackingAcrossUserRotation() {
        val n=Navigator()
        n.update(sample(0,floor+wall(1.3f)),null,time(0))
        val turn=View(view().matrix().apply { this[8]=1f; this[10]=0f; this[0]=0f; this[2]=-1f },1)
        val scene=n.update(sample(1,emptyList(),turn),null,time(1))!!
        assertTrue(scene.radar.isEmpty())
        assertNull(scene.alert.ttc)
    }

    @Test fun passingObjectsOutsideCorridor() {
        val g=scene(floor+wall(1.5f,x=1f))
        assertEquals(Risk.OBSERVE,g.alert.risk)
        assertNull(g.alert.distance)
    }

    @Test fun crossingMotionPredictsOnlyIncomingRisk() {
        val n=Navigator()
        val all=(0..4).map {
            n.update(sample(it,floor+wall(.4f,x=1.35f-it*.15f)),null,time(it))!!
        }
        val g=all.last()
        assertTrue(g.alert.risk.priority>=4, all.map { it.alert to it.moving }.toString())
        assertEquals(Side.RIGHT,g.alert.side)
        assertTrue(g.alert.ttc!!<1f)
    }
    @Test fun tiltHardReset() {
        val tilted=View(view().matrix().apply { this[10]=0f; this[9]=1f; this[5]=0f; this[6]=-1f },1)
        val g=Navigator().update(sample(1,floor,tilted),mask(1),time(1))!!
        assertEquals(Risk.TILT,g.alert.risk)
        assertNull(g.passage)
    }
}
