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
        assertFalse(g.tick(4100*ms))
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
        // Once is enough: from here on the beeps carry the warning.
        g.feed(1500,9510,near)
        assertFalse(g.tick(9510*ms))
        assertTrue(g.stop && g.pulse(9510*ms))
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

    @Test fun ticksComeFirstAndStopOnlyWhenClose() {
        val g=watching()
        g.tick(1200*ms)
        val ahead=NearView(1f,.5f,.6f,4,true,stop=0f,reach=1.4f)
        g.feed(1200,1700,ahead)
        assertEquals(NearState.NEAR,g.state)
        assertFalse(g.stop)
        assertFalse(g.tick(1700*ms))
        assertTrue(g.pulse(1700*ms))
        assertFalse(g.pulse(1900*ms))
        assertTrue(listOf(1.8f,1.5f,1.2f,.9f,.6f,.2f).map(NearGuard::pace).zipWithNext().all { (a,b) -> b<=a })
        assertEquals(listOf(500L,120L),listOf(1.5f,.6f).map(NearGuard::pace))
        g.feed(1700,2600,ahead)
        assertTrue(g.pulse(2600*ms))
        // Closer means faster.
        g.feed(2600,3200,ahead.copy(reach=1.1f))
        assertTrue(g.pulse(3200*ms))
        g.feed(3200,3700,ahead.copy(reach=1.1f))
        assertTrue(g.pulse(3700*ms))
        // Two close frames are not enough, consistent ones are, and the sentence comes at once.
        g.feed(3700,4100,ahead.copy(stop=.5f,reach=.9f))
        assertTrue(g.stop)
        assertTrue(g.tick(4100*ms))
        // The beeps go on and get faster, the word is said once.
        assertTrue(g.pulse(4110*ms))
        assertFalse(g.pulse(4200*ms))
        // Stepping back needs a full second before the ticks return.
        g.feed(4100,4900,ahead)
        assertFalse(g.tick(4900*ms))
        assertTrue(g.stop)
        g.feed(4900,5300,ahead)
        assertFalse(g.stop)
        assertEquals(NearState.NEAR,g.state)
    }
    @Test fun lostDepthWhileTickingIsSpokenAsBlind() {
        val g=watching()
        g.feed(1200,1700,NearView(1f,.5f,.6f,4,true,stop=0f,reach=1.4f))
        g.tick(2400*ms)
        assertEquals(NearState.BLIND,g.state)
        assertFalse(g.pulse(2400*ms))
        assertFalse(g.stop)
    }
    @Test fun unknownFloorStopsALittleEarlierAndOnlyAMeasuredDropStopsAtOnce() {
        val w=50; val h=50
        fun image(mm:Int)=Plane(ByteBuffer.allocate(w*h*2).order(ByteOrder.LITTLE_ENDIAN).apply { repeat(w*h) { putShort(mm.toShort()) }; rewind() },w*2,2)
        val blind=DepthProjector.near(w,h,image(1400))
        assertEquals(1f,blind.near)
        assertEquals(0f,blind.stop)
        assertEquals(1f,DepthProjector.near(w,h,image(1150)).stop)
        val view=View(floatArrayOf(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,0f,1.3f,0f,1f),1)
        val k=Calibration(50f,50f,25f,25f)
        val floor=Ground(0f,0f,0f,1f)
        val far=DepthProjector.near(w,h,image(1400),null,k,view,floor)
        assertTrue(far.near>.9f)
        assertEquals(0f,far.stop)
        assertEquals(1.4f,far.reach!!,.11f)
        val close=DepthProjector.near(w,h,image(900),null,k,view,floor)
        assertTrue(close.stop>.9f)
        // A drop that raw depth measured calls for a stop from 1.5 m.
        val low=Ground(0f,0f,1.9f,1f)
        val sure=Plane(ByteBuffer.wrap(ByteArray(w*h) { -1 }),w,1)
        assertTrue(DepthProjector.near(w,h,image(1400),sure,k,view,low).stop>.9f)
        // Smoothed depth alone beeps slowly first, and still says stop at one metre.
        val step=DepthProjector.near(w,h,image(1200),null,k,view,low)
        assertTrue(step.near>.9f)
        assertEquals(0f,step.stop)
        assertEquals(1.5f,step.reach!!,.01f)
        assertTrue(DepthProjector.near(w,h,image(900),null,k,view,low).stop>.9f)
    }
    @Test fun singleCameraDepthReturnsToTheSensorGrid() {
        for(rotation in listOf(0,90,180,270)) {
            val view=View(floatArrayOf(1f,0f,0f,0f,0f,.8f,.6f,0f,0f,-.6f,.8f,0f,.3f,1.3f,.2f,1f),1)
            val lens=Lens(view,Calibration(500f,500f,320f,240f),640,480,rotation)
            val side=rotation==90 || rotation==270
            val w=if(side) 48 else 64; val h=if(side) 64 else 48
            // A marked point must come back at the same place and depth.
            val p=Point(.3f,.2f,1.6f)
            val again=view.local(view.world(p.x,p.y,p.z))
            assertEquals(p.x,again.x,.001f); assertEquals(p.y,again.y,.001f); assertEquals(p.z,again.z,.001f)
            val ids=FloatArray(w*h) { it+1f }
            val id=Monocular.pairs(lens,listOf(p),ids,w,h).single().raw.toInt()-1
            val raw=FloatArray(w*h) { 3f }.apply { this[id]=1.6f }
            val g=Monocular.grid(raw,w,h,lens,Scale(1.0,0.0,0,0f,9f,true))
            assertEquals(64 to 48,g.w to g.h)
            val u=(g.k.cx+g.k.fx*p.x/p.z).toInt(); val v=(g.k.cy-g.k.fy*p.y/p.z).toInt()
            assertEquals(1600,g.plane.buf.getShort(g.plane.index(u,v)).toInt())
        }
    }

    @Test fun tiltHintWaitsStaysQuietNearObstaclesAndRepeatsSlowly() {
        val g=TiltGuide()
        fun hold(from:Int,to:Int,deg:Float) { for(t in from until to step 100) g.sample(t*ms,deg) }
        hold(0,900,60f)
        assertFalse(g.due(900*ms,NearState.WATCH))
        hold(900,1200,60f)
        assertTrue(g.due(1200*ms,NearState.WATCH) && g.due(1200*ms,NearState.BLIND))
        assertFalse(g.due(1200*ms,NearState.NEAR))
        // Not started yet, so it is offered again. After that it rests.
        assertTrue(g.due(1250*ms,NearState.WATCH))
        g.spoken(1250*ms)
        hold(1300,9200,60f)
        assertFalse(g.due(9200*ms,NearState.WATCH))
        hold(9200,9400,47f)
        assertTrue(g.low && g.due(9400*ms,NearState.WATCH))
        // An old angle is no reason to speak.
        assertFalse(g.due(10200*ms,NearState.WATCH))
        hold(10200,10400,40f)
        assertFalse(g.low)
        hold(10400,20000,-60f)
        assertFalse(g.low)
    }
    @Test fun tiltIsMeasuredDownwards() {
        fun view(deg:Double):View { val c=kotlin.math.cos(Math.toRadians(deg)).toFloat(); val s=kotlin.math.sin(Math.toRadians(deg)).toFloat()
            return View(floatArrayOf(1f,0f,0f,0f,0f,c,-s,0f,0f,s,c,0f,0f,1.3f,0f,1f),1) }
        assertEquals(50f,view(50.0).tilt,.1f)
        assertEquals(-20f,view(-20.0).tilt,.1f)
        // Looking down means that the axis reaches lower points.
        assertTrue(view(50.0).world(0f,0f,1f).y<1.3f)
    }

    @Test fun preparingEndsWithTheFirstMeasurementAndNeverReturns() {
        val g=NearGuard(0)
        assertTrue(g.tick(0))
        assertFalse(g.started)
        assertFalse(g.tick(5900*ms))
        assertTrue(g.tick(6000*ms))
        g.tracking(true)
        g.feed(6000,7300,far)
        assertEquals(NearState.WATCH,g.state)
        assertTrue(g.started)
        // Lost depth after that is the real warning again.
        assertTrue(g.tick(12000*ms))
        assertEquals(NearState.BLIND,g.state)
        assertTrue(g.started)
    }

    @Test fun aWalkingPersonIsWarnedAboutAlthoughDepthLooksThrough() {
        // Sizes of a tablet record in which depth read four metres until the end (27 December, 394f2d).
        val looks=listOf(4.05f,3.42f,2.71f,1.89f,1.34f,1.10f,.80f,.61f)
        val g=NearGuard(0)
        g.tracking(true)
        g.feed(0,1500,far)
        assertEquals(NearState.WATCH,g.state)
        val states=looks.mapIndexed { i,m -> val t=1500+i*500; g.person(t*ms,m); g.feed(t,t+500,far); g.state to g.stop }
        assertEquals(NearState.WATCH,states[3].first)
        assertEquals(NearState.NEAR to false,states[4])
        assertTrue(states.drop(5).all { it==NearState.NEAR to true })
        // Gone: the warning ends only after a while, with depth in order.
        g.person(5500*ms,null)
        g.feed(5500,6100,far); assertEquals(NearState.NEAR,g.state)
        g.feed(6100,8000,far); assertEquals(NearState.WATCH,g.state)
    }
    @Test fun onePictureOfAPersonWarnsOfNothingAndNobodyEndsNoWarning() {
        val g=NearGuard(0)
        g.tracking(true)
        g.feed(0,1500,far)
        g.person(1500*ms,1f); g.person(2000*ms,null); g.person(2500*ms,1f)
        assertEquals(NearState.WATCH,g.state)
        g.feed(2500,3500,near); assertEquals(NearState.NEAR,g.state)
        g.person(3500*ms,null); g.person(3600*ms,null)
        assertEquals(NearState.NEAR,g.state)
    }

    @Test fun movingAwayMakesTheBeepsSlowerAndQuieterButNotSilent() {
        fun at(m:Float)=NearView(1f,if(m<=1.5f) .5f else 0f,if(m<=1.8f) .6f else 0f,4,true,if(m<=1f) .5f else 0f,m)
        fun run(way:(Int)->Float):List<Triple<Long,Boolean,Float>> {
            val g=NearGuard(0); g.tracking(true)
            val out=ArrayList<Triple<Long,Boolean,Float>>()
            for(t in 0..8000 step 40) { g.sample(t*ms,false,measured); g.sample(t*ms,true,at(way(t))); g.tick(t*ms); if(g.pulse(t*ms)) out+=Triple(g.gap,g.leaving,g.level) }
            return out
        }
        // Two seconds close, then back at 0.4 m/s to 1.7 m.
        val back=run { t -> if(t<2000) .7f else minOf(1.7f,.7f+(t-2000)*.0004f) }
        assertEquals(NearGuard.pace(.7f),back[5].first); assertEquals(1f,back[5].third)
        val leaving=back.filter { it.second }
        assertTrue(leaving.isNotEmpty() && leaving.last().first>=700,back.toString())
        assertTrue(back.all { it.third>=.4f && it.first<=NearGuard.SLOWEST })
        // Standing still there: no longer leaving, still beeping.
        assertFalse(back.last().second)
        // Coming closer or standing with noise is never "leaving".
        assertTrue(run { t -> maxOf(.6f,1.5f-t*.0003f) }.none { it.second })
        assertTrue(run { t -> 1.2f+if(t/200%2==0) .06f else -.06f }.none { it.second })
    }
}
