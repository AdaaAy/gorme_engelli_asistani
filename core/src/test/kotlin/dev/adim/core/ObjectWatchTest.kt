package dev.adim.core

import kotlin.math.*
import kotlin.test.*

class ObjectWatchTest {
    private val s=1_000_000_000L
    /** Upright 480 x 640 picture from a sensor that is mounted sideways, like the tablet's. */
    private fun lens(x:Float=0f,z:Float=0f,session:Int=1)=Lens(View(floatArrayOf(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,x,1.3f,z,1f),session),
        Calibration(500f,500f,320f,240f),640,480,0).let { it.copy(width=480,height=640,k=Calibration(500f,500f,240f,320f)) }
    /** Box of an object of its usual size, [ahead] metres away and [side] metres to the right. */
    private fun box(thing:Thing,ahead:Float,side:Float=0f,score:Float=.8f):Found {
        val w=(thing.broad ?: thing.tall)*500/ahead/480; val h=thing.tall*500/ahead/640; val c=.5f+side*500/ahead/480
        return Found(thing,score,(c-w/2).coerceIn(0f,1f),(.5f-h/2).coerceIn(0f,1f),(c+w/2).coerceIn(0f,1f),(.5f+h/2).coerceIn(0f,1f))
    }
    private fun wall(l:Lens,t:Long,away:Float,from:Float=-1.5f,to:Float=1.5f)=Cloud(t,l.view,buildList {
        for(i in 0..40) for(j in 0..40) add(Point(l.view.origin.x+from+(to-from)*i/40,.3f+2f*j/40,l.view.origin.z-away)) },.9f)
    private fun walk(w:ObjectWatch,n:Int,start:Long=s,step:Long=s/4,near:NearState=NearState.WATCH,look:(Int)->Pair<List<Found>,Lens>):List<Pair<Long,String>> {
        val said=ArrayList<Pair<Long,String>>()
        for(i in 0 until n) {
            val t=start+i*step
            val (found,l)=look(i)
            w.look(found,l,t,t)
            w.next(t,near)?.let { w.spoken(t,it); said+=t to it.text }
        }
        return said
    }

    @Test fun placeAndWorldAgreeForEveryMounting() {
        for(r in listOf(0,90,180,270)) {
            val l=lens().copy(rotation=r)
            val p=l.world(.3f,.7f)
            val at=assertNotNull(l.place(p))
            assertEquals(.3f,at.first,.001f); assertEquals(.7f,at.second,.001f)
        }
    }
    @Test fun aBoxFollowsTheCamera() {
        val l=lens()
        val still=assertNotNull(l.moved(.5f,.5f,2f,l)); assertEquals(0f,still.first,.001f); assertEquals(0f,still.second,.001f)
        // A step to the right moves the thing to the left, a near one more.
        val near=assertNotNull(l.moved(.5f,.5f,2f,lens(x=.2f))); assertEquals(-.2f*500/2/480,near.first,.001f)
        assertNull(l.moved(.5f,.5f,2f,lens(session=2)))
    }
    @Test fun oneOrTwoPicturesNameNothing() {
        val w=ObjectWatch()
        assertTrue(walk(w,8) { i -> (if(i<2) listOf(box(Thing.PERSON,3f)) else emptyList()) to lens() }.isEmpty())
    }
    @Test fun nearIsOnlySaidWhenDepthMeasuredIt() {
        val chair=listOf(box(Thing.CHAIR,2f))
        // The size alone suggests two metres, so the name is worth saying, but nothing is said about nearness.
        assertEquals("Önünde sandalye var",walk(ObjectWatch(),4) { chair to lens() }.single().second)
        val w=ObjectWatch()
        w.depth(wall(lens(),s,2f)); w.depth(wall(lens(),2*s,2f))
        assertEquals("Hemen önünde sandalye var",walk(w,4) { chair to lens() }.single().second)
    }
    @Test fun depthOutsideTheBoxOrBehindItIsNotTheObject() {
        val l=lens()
        val w=ObjectWatch()
        // A wall one metre away that ends left of the person.
        w.depth(wall(l,s,1f,-1.5f,-.4f))
        val spots=(0..2).map { w.look(listOf(box(Thing.PERSON,3f)),l,s+it*s/10,s+it*s/10) }.last()
        assertNull(spots.single().measured)
        // Person at two metres in front of a wall at five: the person is measured.
        val v=ObjectWatch()
        v.depth(Cloud(s,l.view,wall(l,s,2f,-.2f,.2f).points+wall(l,s,5f).points,.9f))
        assertEquals(2f,(0..2).map { v.look(listOf(box(Thing.PERSON,2f)),l,s+it*s/10,s+it*s/10) }.last().single().measured!!,.1f)
    }
    @Test fun oldDepthIsNotUsed() {
        val w=ObjectWatch()
        w.depth(wall(lens(),s,2f))
        val spots=(0..2).map { w.look(listOf(box(Thing.PERSON,2f)),lens(),3*s+it*s/10,3*s+it*s/10) }.last()
        assertNull(spots.single().measured)
    }
    @Test fun theSideIsRightAndFarThingsBesideAreLeftOut() {
        assertEquals("Solunda insan var",walk(ObjectWatch(),4) { listOf(box(Thing.PERSON,1.6f,-.9f)) to lens() }.single().second)
        assertEquals("Sağında insan var",walk(ObjectWatch(),4) { listOf(box(Thing.PERSON,1.6f,.9f)) to lens() }.single().second)
        assertTrue(walk(ObjectWatch(),8) { listOf(box(Thing.PERSON,4f,1.5f)) to lens() }.isEmpty())
        assertTrue(walk(ObjectWatch(),8) { listOf(box(Thing.PERSON,9f)) to lens() }.isEmpty())
    }
    @Test fun theSameThingIsNotRepeatedForTenSeconds() {
        val said=walk(ObjectWatch(),60) { listOf(box(Thing.PERSON,4f)) to lens() }
        assertEquals(2,said.size)
        assertTrue(said[1].first-said[0].first>=ObjectWatch.AGAIN)
    }
    @Test fun countsAndSeveralKindsSoundNatural() {
        val two=listOf(box(Thing.PERSON,3f,-.15f),box(Thing.PERSON,3f,.15f))
        assertEquals("Önünde iki insan var",walk(ObjectWatch(),4) { two to lens() }.single().second)
        assertEquals("Önünde bir insan ve bir sandalye var",walk(ObjectWatch(),4) { listOf(box(Thing.PERSON,3f),box(Thing.CHAIR,4f,.2f)) to lens() }.single().second)
    }
    @Test fun aComingCarIsNamedAndAParkedOneIsNot() {
        val coming=walk(ObjectWatch(),10) { i -> listOf(box(Thing.CAR,14f-i*1f,2.5f)) to lens() }
        assertEquals("Dikkat, sağdan araba yaklaşıyor",coming.first().second)
        // The user walks towards a parked car at 1.6 m/s.
        val parked=walk(ObjectWatch(),20) { i -> listOf(box(Thing.CAR,14f-i*.4f,2.5f)) to lens(z=-i*.4f) }
        assertTrue(parked.none { "yaklaşıyor" in it.second },parked.toString())
    }
    @Test fun carAndTruckMixUpsStayOneVehicle() {
        val w=ObjectWatch()
        val spots=(0..4).map { i -> w.look(listOf(box(Thing.CAR,5f).copy(thing=if(i==2) Thing.TRUCK else Thing.CAR)),lens(),s+i*s/4,s+i*s/4) }.last()
        assertEquals(Thing.CAR,spots.single().thing); assertEquals(1,spots.single().id)
    }
    @Test fun warningsAndMissingDepthSilenceTheNames() {
        assertTrue(walk(ObjectWatch(),8,near=NearState.BLIND) { listOf(box(Thing.CHAIR,2f)) to lens() }.isEmpty())
        // Beside the beeps only what is near, once.
        assertEquals("Sol önünde sandalye",walk(ObjectWatch(),8,near=NearState.NEAR) { listOf(box(Thing.CHAIR,1.5f,-.4f),box(Thing.CAR,4.5f)) to lens() }.single().second)
        assertTrue(walk(ObjectWatch(),8,near=NearState.NEAR) { listOf(box(Thing.CHAIR,3f)) to lens() }.isEmpty())
    }
    @Test fun theSideWithinTheLaneIsSaid() {
        fun said(side:Float)=walk(ObjectWatch(),4) { listOf(box(Thing.CHAIR,2f,side)) to lens() }.single().second
        assertEquals("Sol önünde sandalye var",said(-.4f))
        assertEquals("Önünde sandalye var",said(.1f))
        assertEquals("Sağ önünde sandalye var",said(.4f))
        assertEquals("Sağında sandalye var",walk(ObjectWatch(),4) { listOf(box(Thing.CHAIR,1.6f,.9f)) to lens() }.single().second)
        val both=listOf(box(Thing.CHAIR,2f,-.4f),box(Thing.PLANT,3f,.4f))
        assertEquals("Sol önünde sandalye, sağ önünde saksı var",walk(ObjectWatch(),4) { both to lens() }.single().second)
        // Swinging over the middle is not news.
        assertEquals(1,walk(ObjectWatch(),30) { i -> listOf(box(Thing.CHAIR,2f,if(i/4%2==0) .15f else .3f)) to lens() }.size)
    }
    @Test fun aPersonWhoWalksUpIsSaidEvenWithoutDepth() {
        for(n in listOf(NearState.WATCH,NearState.BLIND)) {
            val said=walk(ObjectWatch(),14,near=n) { i -> listOf(box(Thing.PERSON,5f-i*.3f)) to lens() }
            assertTrue(said.any { it.second=="Dikkat, karşıdan insan yaklaşıyor" },"$n $said")
        }
        // The user walks towards somebody who stands.
        val stands=walk(ObjectWatch(),12) { i -> listOf(box(Thing.PERSON,5.5f-i*.3f)) to lens(z=-i*.3f) }
        assertTrue(stands.none { "yaklaşıyor" in it.second },stands.toString())
        // Depth reads the wall behind somebody who walks. That number is dropped.
        val seen=ObjectWatch(); seen.depth(wall(lens(),s,4.5f))
        val spot=(0..2).map { seen.look(listOf(box(Thing.PERSON,1.5f)),lens(),s+it*s/10,s+it*s/10) }.last().single()
        assertNull(spot.measured); assertEquals(1.5f,spot.inTheWay!!,.1f)
        // Two pictures are enough close by, one never is.
        val close=listOf(box(Thing.PERSON,1.8f))
        val w=ObjectWatch()
        w.look(close,lens(),s,s); assertNull(w.next(s,NearState.BLIND))
        w.look(close,lens(),s+s/4,s+s/4)
        val n=assertNotNull(w.next(s+s/4,NearState.BLIND))
        assertEquals("Dikkat, önünde insan var",n.text); assertTrue(n.urgent)
        w.spoken(s+s/4,n); assertNull(w.next(2*s,NearState.BLIND))
    }
    @Test fun anUnheardSentenceIsOfferedAgain() {
        val w=ObjectWatch()
        for(i in 0..3) w.look(listOf(box(Thing.PERSON,3f)),lens(),s+i*s/4,s+i*s/4)
        val a=w.next(2*s,NearState.WATCH); assertNotNull(a)
        assertEquals(a,w.next(2*s,NearState.WATCH))
        w.spoken(2*s,a); assertNull(w.next(2*s,NearState.WATCH))
    }
    @Test fun aNewSessionForgetsPlacesOfTheOldOne() {
        val w=ObjectWatch()
        for(i in 0..3) w.look(listOf(box(Thing.PERSON,3f)),lens(),s+i*s/4,s+i*s/4)
        assertTrue(w.look(listOf(box(Thing.PERSON,3f)),lens(session=2),2*s,2*s).isEmpty())
    }
    @Test fun theAnswerNamesEverySideAndNeverSaysClear() {
        val w=ObjectWatch()
        assertEquals(ObjectWatch.NO_PICTURE,w.describe(s).text)
        w.look(emptyList(),lens(),s,s)
        assertEquals(ObjectWatch.NOTHING,w.describe(s).text)
        val all=listOf(box(Thing.PERSON,4f),box(Thing.CAR,9f,-3f),box(Thing.LIGHT,8f,2.5f))
        for(i in 0..3) w.look(all,lens(),2*s+i*s/4,2*s+i*s/4)
        assertEquals("Önünde insan var. Solunda araba var. Sağında trafik ışığı var.",w.describe(3*s).text)
        assertEquals(ObjectWatch.NO_PICTURE,w.describe(6*s).text)
        for(p in listOf(ObjectWatch.NOTHING,ObjectWatch.NO_PICTURE)) for(x in listOf("temiz","açık","güvenli")) assertFalse(x in p)
    }
    @Test fun theNameIsNotRepeatedOnTheWayBackOrAfterTheAnswer() {
        val w=ObjectWatch()
        for(i in 0..3) w.look(listOf(box(Thing.CHAIR,1.5f)),lens(),s+i*s/4,s+i*s/4)
        assertNotNull(w.next(2*s,NearState.NEAR))
        assertNull(w.next(2*s,NearState.NEAR,leaving=true))
        w.spoken(2*s,w.describe(2*s))
        assertNull(w.next(2*s,NearState.NEAR))
    }
    @Test fun trafficLightsAreOnlyNamedOnRequest() {
        assertTrue(walk(ObjectWatch(),8) { listOf(box(Thing.LIGHT,3f)) to lens() }.isEmpty())
    }
    @Test fun noNameContainsTheStopCommand() { for(t in Thing.entries) assertFalse("dur" in t.title) }
}
