package dev.adim.core

import kotlin.math.*
import kotlin.test.*

class Integration05Test {
    @Test fun outdoorUsesCameraZAndCroppedPrincipalPoint() {
        val lens=Lens(View(FloatArray(16) { if(it%5==0) 1f else 0f },5),
            Calibration(500f,500f,322f,239f),640,480,90)
        val cropped=Monocular.square(lens)
        assertEquals(242f,cropped.k.cx)
        assertEquals(239f,cropped.k.cy)
        assertEquals(480,cropped.width)
        val data=List(60) { i->DepthPair(i*.15f+1f,i*.075f+.7f) }
        val scale=assertNotNull(Monocular.fit(data,true))
        assertEquals(2.2f,scale.z(4f),.001f)
        assertTrue(scale.fitError<1e-5)
        assertNull(Monocular.fit(data,false))
    }
    private val sec=1_000_000_000L
    private fun at(x:Double,y:Double)=Geo(y/111195,x/111195)
    @Test fun headingFromDisplacementsAndExpiry() {
        val f=HeadingFusion()
        for(i in 1..20) {
            val t=i*sec
            f.pose(Odom(0.0,i.toDouble(),0.0,t))
            f.match(Fix(at(i.toDouble(),0.0),2f,t))
            if(i<20) assertNull(f.heading(t))
        }
        assertEquals(90.0,f.heading(20*sec)!!.degrees,.001)
        assertNull(f.heading(21*sec))
        f.pose(Odom(100.0,0.0,0.0,21*sec))
        assertEquals(0,f.count)
        assertNull(f.alignment)
    }
    @Test fun shortTravelIsRotatedAndCannotMaskGpsLoss() {
        val f=HeadingFusion()
        for(i in 1..20) {
            f.pose(Odom(0.0,i.toDouble(),0.0,i*sec))
            f.match(Fix(at(i.toDouble(),0.0),2f,i*sec))
        }
        val t=20*sec+700_000_000L
        val fix=Fix(at(20.0,0.0),2f,20*sec)
        f.pose(Odom(0.0,21.2,.0,t))
        val movement=assertNotNull(f.travel(t,fix))
        assertEquals(1.2,movement.east,.001)
        assertEquals(.0,movement.north,.001)
        val r=RouteTracker(FootRoute(listOf(at(.0,.0),at(50.0,.0))))
        assertEquals(29,r.hint(t,fix,f.heading(t),movement).remaining)
        assertEquals(30,r.hint(t,fix,f.heading(t),Travel(.0,2.1)).remaining)
        assertNull(f.travel(t+2*sec,fix))
        assertEquals(RouteState.FIX,r.hint(t+5*sec,fix,f.heading(t),movement).state)
    }
    @Test fun inconsistentAndStaleMatchesDoNotLock() {
        val f=HeadingFusion()
        for(i in 1..26) {
            val t=i*sec
            f.pose(Odom(0.0,i.toDouble(),0.0,t))
            f.match(Fix(at(0.0,i*3.0),2f,t))
            f.match(Fix(at(0.0,i.toDouble()),2f,t+450_000_000))
        }
        assertEquals(26,f.count)
        assertNull(f.heading(26*sec))
        f.clear()
        assertNull(f.heading(26*sec))
    }
    @Test fun detourRequiresDistinctFixesAndCooldown() {
        val gate=DetourGate()
        fun call(t:Int,s:Int=t,acc:Float=2f)=gate.shouldRefresh(RouteState.OFF,Fix(at(.0,.0),acc,s*sec),t*sec)
        assertFalse(call(1))
        assertFalse(call(2,1))
        assertFalse(call(4))
        assertTrue(call(6))
        assertFalse(call(7))
        assertFalse(call(11))
        assertFalse(call(14))
        assertFalse(call(57,57,10f))
        assertFalse(call(58))
        assertFalse(call(60))
        assertTrue(call(63))
    }
    @Test fun pathBranchNeedsShapeAndContinuity() {
        fun trace(wide:Boolean,turn:Int?=null)=Horizon.trace(0,turn,1L) { x,z ->
            z>0 && (wide || abs(x)<.9 || (x>0 && z in 6.0..8.0))
        }
        assertNull(Horizon.trace(0,null,1L) { _,d-> d<4 })
        assertNull(trace(true)?.branch)
        assertNull(trace(false,-90)?.branch)
        val right=assertNotNull(trace(false))
        assertEquals(0,right.angle)
        assertEquals(90,right.branch!!.delta)
        assertEquals(7.0,right.branch!!.distance,.15)
    }
    @Test fun turnDoesNotCutCornerAndRequiresRepeatedVision() {
        val map=FootRoute(listOf(at(.0,.0),at(.0,20.0),at(20.0,20.0)))
        val route=RouteTracker(map)
        fun hint(t:Long)=route.hint(t,Fix(at(.0,10.0),2f,t),Heading(.0,t))
        val base=hint(sec)
        assertEquals(0,base.aim)
        assertEquals(90,base.turn!!.delta)
        assertEquals(2,base.turn!!.phase)
        route.observe(Branch(6.0,-90,sec),sec)
        route.observe(Branch(6.0,90,sec+1),sec+1)
        route.observe(Branch(6.0,90,sec+1),sec+2)
        assertEquals(0.0,hint(sec+2).correction)
        route.observe(Branch(6.1,90,sec+100_000_000),sec+100_000_000)
        assertEquals(1.95,hint(2*sec).correction,.01)
        assertEquals(0.0,hint(5*sec).correction)
    }
    @Test fun robustMetricFitRejectsOutliersAndDegenerateDepth() {
        val pairs=List(70) { i->
            val z=1f+.05f*i
            DepthPair(4f/z-1f,z)
        }
        assertNull(Monocular.fit(pairs.take(39)))
        assertNull(Monocular.fit(pairs.map { it.copy(metres=1f) }))
        val good=assertNotNull(Monocular.fit(pairs+List(20) { DepthPair(1f,8f) }))
        assertEquals(70,good.count)
        assertEquals(2f,good.z(1f),.001f)
        assertNull(Monocular.fit(pairs+List(31) { DepthPair(1f,8f) }))
        assertNull(Monocular.fit(pairs.map { it.copy(raw= -it.raw) }))
    }
    @Test fun projectionInvertsClockwiseImageRotationAndDeduplicates() {
        val view=View(FloatArray(16) { if(it%5==0) 1f else 0f },3)
        for(rotation in listOf(0,90,180,270)) {
            val lens=Lens(view,Calibration(100f,100f,50f,50f),100,100,rotation)
            val raw=FloatArray(10000) { 4f/(1f+it%100*.03f) }
            val features=List(90) { i->
                val x=i+5.5f
                val y=(i%5)*10f+30.5f
                val u=when(rotation) { 90->y;180->100-x;270->100-y;else->x }
                val v=when(rotation) { 90->100-x;180->100-y;270->x;else->y }
                val z=1f+(i+5)*.03f
                Point((u-50)*z/100,(50-v)*z/100,z)
            }
            val result=Monocular.project(1,lens,features+features,raw,100,100)
            assertEquals(90,result.matches)
            val cloud=assertNotNull(result.cloud)
            assertTrue(cloud.coverage>.9)
            val mask=Mask(100,100,ByteArray(10000) { if(it%100<50) 1 else 2 })
            assertTrue(cloud.points.all { lens.label(it,mask)==if(-it.z<2.5f-.01f) 1 else 2 })
        }
    }
    @Test fun optimizerReducesSyntheticErrorAcrossGenerations() {
        val opt=AudioOptimizer(SoundProfile(),97)
        fun loss(p:SoundProfile)=(p.spread-.52).pow(2)+(p.pitchRange-.21).pow(2)+((p.intervalMs-425)/800.0).pow(2)
        val initial=loss(opt.recommendation)
        repeat(28) {
            val candidates=opt.candidates()
            assertEquals(7,candidates.size)
            opt.advance(candidates.map(::loss))
        }
        assertTrue(loss(opt.recommendation)<.03*initial)
        assertFalse(opt.recommendation.calibrated)
    }
    @Test fun pairedValidationMustBeatCurrentProfile() {
        for(wins in listOf(true,false)) {
            val study=AudioStudy(SoundProfile(calibrated=true),123)
            repeat(7) { study.finish(.2+it*.01) }
            assertTrue(study.canCheck)
            study.validate(false)
            repeat(4) {
                val a=study.next()
                study.finish(if((a.stage=="BASE")==wins) .6 else .3)
                val b=study.next()
                assertEquals(a.target,b.target)
                assertNotEquals(a.stage,b.stage)
                study.finish(if((b.stage=="BASE")==wins) .6 else .3)
            }
            assertTrue(study.done)
            assertEquals(wins,study.recommendation!=null)
        }
    }
    @Test fun trialWrapsAnglesRejectsSensorGapsAndHasTimeWeighting() {
        val t=TurnTrial(150.0,90,0)
        assertEquals(.0,t.error(-120.0))
        for(i in 1..49) assertNull(t.sample(150.0+1.8*i,i*100_000_000L))
        assertEquals(.5,t.sample(-120.0,5*sec)!!,.0001)
        assertFailsWith<IllegalArgumentException> { TurnTrial(0.0,60,0).sample(.0,sec) }
        val p=SoundProfile()
        assertEquals(p.pitch(p.bucket(-30)),p.pitch(p.bucket(30)))
        assertTrue(p.pitch(0)>p.pitch(p.bucket(30)))
    }
}
