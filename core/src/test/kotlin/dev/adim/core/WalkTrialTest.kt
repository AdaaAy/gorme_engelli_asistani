package dev.adim.core

import kotlin.math.*
import kotlin.test.*

class WalkTrialTest {
    private val s=1_000_000_000L
    private val ms=1_000_000L
    private fun follow(distance:Double,index:Int=1)=RouteHint(RouteState.FOLLOW,turn=Turn(index,-90,distance))
    private fun RouteVoice.speak(t:Long,h:RouteHint,near:NearState=NearState.WATCH)=next(t,h,near)?.also { started(); finished() }

    @Test fun turnsAreSpokenOncePerPhaseEvenWithoutDepth() {
        val v=RouteVoice()
        assertEquals("25 metre sonra sola dönüş",v.speak(s,follow(25.0),NearState.BLIND))
        assertNull(v.speak(s+250*ms,follow(24.0)))
        assertEquals("11 metre sonra sola dönüş",v.speak(2*s,follow(11.0)))
        assertEquals("Rota üzerinde sola dönüş noktası",v.speak(3*s,follow(3.0)))
        assertEquals("20 metre sonra sola dönüş",v.speak(4*s,follow(20.0,2)))
    }
    @Test fun theStartAndAFarTurnAreSpoken() {
        val v=RouteVoice()
        val far=RouteHint(RouteState.FOLLOW,remaining=300,turn=Turn(1,-90,120.0))
        assertEquals("Rota başladı. Yaklaşık 300 metre. 120 metre sonra sola dönüş.",v.speak(s,far))
        assertNull(v.speak(2*s,far))
        assertEquals("80 metre sonra sağa dönüş",v.speak(3*s,RouteHint(RouteState.FOLLOW,remaining=180,turn=Turn(2,90,80.0))))
        // Without a compass the route length is said, but no side.
        assertEquals("Rota başladı. Yaklaşık 300 metre.",RouteVoice().speak(s,far.copy(state=RouteState.COMPASS)))
        assertNull(RouteVoice().speak(s,far.copy(state=RouteState.OFF)))
    }
    @Test fun walkingGivesADirectionWhenTheCompassCannot() {
        assertEquals(Heading(90.0,3*s),courseHeading(90f,1.2f,10f,2*s,3*s))
        assertEquals(Heading(90.0,3*s),courseHeading(90f,1.2f,null,2*s,3*s))
        assertNull(courseHeading(90f,.3f,10f,2*s,3*s))
        assertNull(courseHeading(90f,1.2f,60f,2*s,3*s))
        assertNull(courseHeading(90f,1.2f,10f,s,5*s))
    }
    @Test fun warningSilencesRouteAndTheTurnComesBack() {
        val v=RouteVoice()
        assertNull(v.next(s,follow(11.0),NearState.NEAR))
        v.warned(s)
        assertNull(v.next(3*s,follow(10.0),NearState.WATCH))
        assertFalse(v.permits(3*s,NearState.WATCH))
        assertEquals("9 metre sonra sola dönüş",v.next(4*s,follow(9.0),NearState.WATCH))
        v.started()
        // The warning cuts the sentence before it finishes.
        v.warned(4*s+500*ms)
        v.finished()
        assertEquals("7 metre sonra sola dönüş",v.next(8*s,follow(7.0),NearState.WATCH))
    }
    @Test fun rejectedSpeechIsNotCountedAsTold() {
        val v=RouteVoice()
        assertNotNull(v.next(s,follow(11.0),NearState.WATCH))
        assertNotNull(v.next(s+250*ms,follow(11.0),NearState.WATCH))
    }
    @Test fun weakGpsNeverProducesATurnAndStatusDoesNotFlap() {
        val v=RouteVoice()
        val weak=RouteHint(RouteState.FIX)
        assertNull(v.speak(s,weak))
        assertEquals(RouteState.FIX.label,v.speak(3*s,weak))
        assertNull(v.speak(4*s,RouteHint(RouteState.FOLLOW)))
        assertNull(v.speak(5*s,weak))
        assertNull(v.speak(20*s,weak))
        for(state in listOf(RouteState.OFF,RouteState.LOST,RouteState.DENIED,RouteState.COMPASS,RouteState.ARRIVAL))
            assertNull(RouteVoice().next(s,RouteHint(state,turn=Turn(1,90,3.0)),NearState.WATCH))
    }

    @Test fun routeOutOfViewIsNamedWithItsSide() {
        fun away(aim:Int?)=RouteHint(RouteState.ALIGN,aim=aim)
        assertEquals("Rota solunda",away(-90).label)
        assertEquals("Rota sağında",away(60).label)
        assertEquals("Rota arkanda",away(-150).label)
        assertEquals("Rota arkanda",away(180).label)
        assertEquals(RouteState.ALIGN.label,away(null).label)
        assertEquals(RouteState.OFF.label,RouteHint(RouteState.OFF,aim=90).label)
        val v=RouteVoice()
        assertNull(v.speak(s,away(-90)))
        assertNull(v.speak(2*s,away(-90),NearState.NEAR))
        assertEquals("Rota solunda",v.speak(3*s,away(-90)))
        assertNull(v.speak(6*s,away(-80)))
        // The user turned too far. The new side is spoken once it is stable and not right after the last sentence.
        assertNull(v.speak(7*s,away(80)))
        assertNull(v.speak(10*s,away(80)))
        assertEquals("Rota sağında",v.speak(11*s,away(80)))
    }

    private fun view(yaw:Double=0.0,x:Float=0f,session:Int=1):View {
        val r=Math.toRadians(yaw)
        val c=cos(r).toFloat()
        val n=sin(r).toFloat()
        return View(floatArrayOf(c,0f,n,0f, 0f,1f,0f,0f, -n,0f,c,0f, x,1.3f,0f,1f),session)
    }
    private val floor=buildList { for(i in -46..46) for(j in 4..52) add(Point(i*.05f+.01f,0f,-j*.05f-.01f)) }
    private fun box(x:Float,d:Float,half:Float=.2f)=buildList {
        for(i in -8..8) for(h in 1..12) add(Point(x+half*i/8,h*.1f,-d))
    }
    private fun wall(from:Float,to:Float,d:Float=1.2f)=buildList {
        var x=from
        while(x<=to) { for(h in 1..12) add(Point(x,h*.1f,-d)); x+=.05f }
    }
    // A wall beside the user, from just behind to the front wall. Without it a side is open along the front wall.
    private fun beside(x:Float,d:Float=1.2f)=buildList { for(i in -12..(d/.05f).toInt()) for(h in 1..12) add(Point(x,h*.1f,-i*.05f)) }
    private val left=wall(-2.2f,.2f)+beside(-.9f)
    private val closed=wall(-2.2f,2.2f)+beside(-.9f)+beside(.9f)
    // Floor behind an obstacle is not visible, so remove it.
    private fun scene(vararg obstacles:List<Point>):List<Point> {
        val solid=obstacles.toList().flatten()
        return floor.filter { p -> solid.none { o -> val k=p.z/o.z; k>=1f && abs(p.x-o.x*k)<.06f } }+solid
    }
    private fun run(p:List<Point>,full:List<Point> = emptyList(),mask:((Int)->Semantics)?=null,frames:Int=12):ScanResult {
        val scan=SideScan(.42f)
        scan.begin(view())
        var last:ScanResult?=null
        for(i in 1..frames) {
            val t=10*s+i*100*ms
            if(full.isNotEmpty()) scan.add(Cloud(t-1,view(),full,1f),true,null,t)
            last=scan.add(Cloud(t,view(),p,.5f),false,mask?.invoke(i),t)
        }
        return last!!
    }
    private fun surface(i:Int,id:Int)=Semantics(Lens(view(),Calibration(12f,10f,50f,50f),100,100,90),
        Mask(32,32,ByteArray(1024) { id.toByte() }),10*s+i*100*ms,10*s+i*100*ms)

    @Test fun obstacleAheadLeavesBothSidesOpen() {
        val r=run(scene(box(0f,1.3f,.15f)))
        assertEquals(Sector.BLOCKED,r.centre)
        assertEquals(listOf(Side.LEFT,Side.RIGHT),r.open)
    }
    @Test fun closedSideIsNeverShownOpen() {
        val r=run(scene(left))
        assertEquals(Sector.BLOCKED,r.left)
        assertEquals(listOf(Side.RIGHT),r.open)
        val l=run(scene(wall(-.2f,2.2f)+beside(.9f)))
        assertEquals(Sector.BLOCKED,l.right)
        assertEquals(listOf(Side.LEFT),l.open)
        assertEquals("Sol taraf açık görünüyor",l.message)
    }
    @Test fun closedEverywhereSaysNoOpenSide() {
        val r=run(scene(closed))
        assertTrue(r.open.isEmpty())
        assertEquals("Açık taraf bulamadım",r.message)
    }
    @Test fun missingFloorIsUnknownNotOpen() {
        val r=run(floor.filter { it.x<.1f })
        assertNotEquals(Sector.OPEN,r.right)
        assertFalse(Side.RIGHT in r.open)
        assertTrue(run(emptyList()).open.isEmpty())
        assertFalse(run(emptyList()).ground)
    }
    @Test fun processedDepthCanBlockButNeverOpens() {
        val r=run(scene(box(0f,1.3f,.15f)),full=wall(.25f,2.2f)+beside(.9f))
        assertEquals(listOf(Side.LEFT),r.open)
        val scan=SideScan(.42f)
        scan.begin(view())
        var last:ScanResult?=null
        for(i in 1..12) last=scan.add(Cloud(10*s+i*100*ms,view(),floor,1f),true,null,10*s)
        assertTrue(last!!.open.isEmpty())
    }
    @Test fun dropBlocks() {
        val hole=floor.map { if(it.x>.2f && it.z< -1f) Point(it.x,-.4f,it.z) else it }
        assertFalse(Side.RIGHT in run(hole).open)
    }
    @Test fun surfaceModelOnlyCancels() {
        val road=run(scene(box(0f,1.3f,.15f)),mask={ surface(it,1) })
        assertFalse(Side.LEFT in road.open && Side.RIGHT in road.open)
        assertTrue(Sector.VETO in listOf(road.left,road.right))
        val walk=run(scene(closed),mask={ surface(it,2) })
        assertTrue(walk.open.isEmpty())
    }
    @Test fun aCloseObstacleOnlyLeavesRoomWellToTheSideAndTheObserverIsToldToTurn() {
        // One step away even a chair fills every body-width lane up to 50 degrees.
        val around=buildList { for(i in -46..46) for(j in -12..52) add(Point(i*.05f+.01f,0f,-j*.05f-.01f)) }
        val chair=box(0f,.85f,.3f)
        fun turn(p:List<Point>,yaws:List<Double>):ScanResult {
            val scan=SideScan(.42f)
            scan.begin(view())
            var last:ScanResult?=null
            yaws.forEachIndexed { i,a -> for(n in 1..10) { val t=10*s+(i*10+n)*100*ms
                val v=view(a)
                // Only what the camera faces is measured.
                last=scan.add(Cloud(t,v,p.filter { q -> v.ahead(q.x-v.origin.x,q.z-v.origin.z).let { f -> f>.3f && abs(v.right(q.x-v.origin.x,q.z-v.origin.z))<f*.6f } },.5f),false,null,t) } }
            return last!!
        }
        val ahead=turn(around+chair,listOf(0.0))
        assertTrue(ahead.open.isEmpty())
        assertEquals(Side.LEFT,ahead.more)
        val one=turn(around+chair,listOf(0.0,-40.0,-80.0))
        assertEquals(listOf(Side.LEFT),one.open)
        assertTrue(one.leftAngle!! < -50)
        assertEquals(Side.RIGHT,one.more)
        val both=turn(around+chair,listOf(0.0,-40.0,-80.0,-40.0,0.0,40.0,80.0))
        assertEquals(listOf(Side.LEFT,Side.RIGHT),both.open)
        // The same turn next to a wall must not open that side.
        val walled=turn(around.filter { it.x> -.9f }+chair+beside(-.9f,2.4f),listOf(0.0,-40.0,-80.0,-40.0,0.0,40.0,80.0))
        assertEquals(listOf(Side.RIGHT),walled.open)
        assertEquals(Sector.BLOCKED,walled.left)
    }
    @Test fun strayPointsDoNotCloseASideButAThinPoleDoes() {
        val scan=SideScan(.42f)
        scan.begin(view())
        var last:ScanResult?=null
        val p=scene(box(0f,1.3f,.15f))
        for(i in 1..30) {
            val t=10*s+i*100*ms
            // Noise above the floor in 3 of 30 frames.
            last=scan.add(Cloud(t,view(),if(i%10==0) p+Point(-.8f,.25f,-1.2f) else p,.5f),false,null,t)
        }
        assertEquals(listOf(Side.LEFT,Side.RIGHT),last!!.open)
        val r=run(scene(box(0f,1.3f,.15f),buildList { for(x in listOf(-.5f,-.75f,-1f,-1.25f)) for(h in 1..12) add(Point(x,h*.1f,-1.1f)) }+buildList { for(h in 1..12) add(Point(-1f,h*.1f,-.3f)) }))
        assertFalse(Side.LEFT in r.open)
    }

    // Tablet tilted down, floor 1.3 m below, seen through a pinhole camera.
    private fun tilted(deg:Double):View {
        val r=Math.toRadians(deg)
        val c=cos(r).toFloat()
        val n=sin(r).toFloat()
        return View(floatArrayOf(1f,0f,0f,0f, 0f,c,-n,0f, 0f,n,c,0f, 0f,1.3f,0f,1f),1)
    }
    private val k=Calibration(70f,70f,45f,80f)
    private fun depth(v:View,box:Float?=null):Plane {
        val b=java.nio.ByteBuffer.allocate(90*160*2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for(y in 0 until 160) for(x in 0 until 90) {
            val one=v.world((x-k.cx)/k.fx,(k.cy-y)/k.fy,1f)
            val dy=one.y-1.3f
            var z=if(dy< -.01f) -1.3f/dy else 6f
            if(box!=null && one.z<0) {
                val at=-box/one.z
                val px=one.x*at
                val py=1.3f+dy*at
                if(at<z && abs(px)<.25f && py in 0f..1f) z=at
            }
            b.putShort((z*1000).toInt().coerceIn(0,8000).toShort())
        }
        b.rewind()
        return Plane(b,180,2)
    }
    private val sure=Plane(java.nio.ByteBuffer.wrap(ByteArray(90*160) { -1 }),90,1)
    private fun floorFor(v:View,box:Float?=null)=FloorGuard().also { g ->
        for(i in 1..5) g.update(DepthProjector.decode(i*150*ms,90,160,depth(v,box),sure,k,v))
    }.at(v,900*ms)

    @Test fun floorAloneIsNotAnObstacleWhenTheTabletLooksDown() {
        val v=tilted(40.0)
        val blind=DepthProjector.near(90,160,depth(v))
        assertTrue(blind.near>=NearGuard.FULL_SHARE,"floor should reach the limit: $blind")
        val ground=assertNotNull(floorFor(v))
        val r=DepthProjector.near(90,160,depth(v),null,k,v,ground)
        assertEquals(0f,r.close)
        assertTrue(r.floor)
    }
    @Test fun measuredFloorDisprovesASunkenSurfaceButNotAnUnseenHole() {
        val v=tilted(40.0)
        val floor=FloorGuard()
        for(i in 1..5) floor.update(DepthProjector.decode(i*150*ms,90,160,depth(v),sure,k,v))
        val g=assertNotNull(floor.at(v,900*ms))
        // The line to a point half a metre too low crosses the measured floor one metre ahead.
        val sunk=v.origin.let { o -> Point(0f,-.5f,o.z-1.8f/1.3f) }
        assertTrue(g.height(sunk)< -.4f)
        assertTrue(floor.solid(g,v.origin,sunk,900*ms))
        // Never measured there, too old, or not below the floor at all.
        assertFalse(floor.solid(g,v.origin,Point(sunk.x+3f,sunk.y,sunk.z),900*ms))
        assertFalse(floor.solid(g,v.origin,sunk,900*ms+6*s))
        assertFalse(floor.solid(g,v.origin,Point(0f,.4f,-1.2f),900*ms))
        val scene=Plane(depth(v).buf.let { b -> java.nio.ByteBuffer.allocate(90*160*2).order(java.nio.ByteOrder.LITTLE_ENDIAN).apply {
            for(i in 0 until 90*160) putShort(i*2,(b.getShort(i*2)*1.4f).toInt().coerceAtMost(8000).toShort()) } },180,2)
        val old=DepthProjector.near(90,160,scene,null,k,v,g)
        val new=DepthProjector.near(90,160,scene,null,k,v,g,solid={ floor.solid(g,v.origin,it,900*ms) })
        assertTrue(old.near>=NearGuard.CORRIDOR_SHARE,"$old")
        assertTrue(new.near<NearGuard.CORRIDOR_SHARE,"$new")
        // An obstacle on the same floor is untouched.
        val box=depth(v,1.2f)
        assertEquals(DepthProjector.near(90,160,box,null,k,v,g),DepthProjector.near(90,160,box,null,k,v,g,solid={ floor.solid(g,v.origin,it,900*ms) }))
    }
    @Test fun obstacleOnTheFloorStillWarnsWhenTheTabletLooksDown() {
        for(deg in listOf(0.0,20.0,40.0)) {
            val v=tilted(deg)
            val ground=floorFor(v,1.2f) ?: continue
            assertTrue(DepthProjector.near(90,160,depth(v,1.2f),null,k,v,ground).near>=NearGuard.FULL_SHARE,"$deg")
        }
        val v=tilted(30.0)
        assertTrue(DepthProjector.near(90,160,depth(v,1.2f),null,k,v,floorFor(v)).near>=NearGuard.FULL_SHARE)
    }
    @Test fun tableIsNotTakenAsFloorAndOldFloorExpires() {
        val g=FloorGuard()
        val table=buildList { for(i in -12..12) for(j in 4..20) add(Point(i*.05f,.35f,-j*.05f)) }
        val below=buildList { for(i in -12..12) for(j in 22..30) add(Point(i*.05f,0f,-j*.05f)) }
        for(i in 1..6) g.update(Cloud(i*150*ms,view(),table+below,.5f))
        assertNull(g.at(view(),900*ms)?.takeIf { it.level(Point(0f,0f,0f))>.1f })
        val f=FloorGuard()
        for(i in 1..6) f.update(Cloud(i*150*ms,view(),floor,.5f))
        assertNotNull(f.at(view(),s))
        assertNull(f.at(view(session=2),s))
        assertNotNull(f.at(view(),8*s))
        assertNull(f.at(view(x=1.7f),s))
        assertNull(f.at(view(),12*s))
        val one=FloorGuard()
        one.update(Cloud(150*ms,view(),floor,.5f))
        assertNull(one.at(view(),200*ms))
    }
    @Test fun contradictedFloorIsDropped() {
        val f=FloorGuard()
        for(i in 1..6) f.update(Cloud(i*150*ms,view(),floor,.5f))
        f.update(Cloud(s,view(),floor.map { Point(it.x,it.y+.18f,it.z) },.5f))
        assertNull(f.at(view(),s+ms))
    }
    /** Upright boxes on the floor: centre x, front distance, half width, bottom, top. */
    private fun room(v:View,vararg boxes:FloatArray):Plane {
        val b=java.nio.ByteBuffer.allocate(90*160*2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for(y in 0 until 160) for(x in 0 until 90) {
            val one=v.world((x-k.cx)/k.fx,(k.cy-y)/k.fy,1f)
            val dy=one.y-1.3f
            var z=if(dy< -.01f) -1.3f/dy else 6f
            for(q in boxes) if(one.z<0) {
                val at=-q[1]/one.z
                if(at<z && abs(one.x*at-q[0])<q[2] && 1.3f+dy*at in q[3]..q[4]) z=at
            }
            b.putShort((z*1000).toInt().coerceIn(0,8000).toShort())
        }
        b.rewind()
        return Plane(b,180,2)
    }
    private fun seen(v:View,vararg boxes:FloatArray)=DepthProjector.near(90,160,room(v,*boxes),null,k,v,assertNotNull(floorFor(v)))
    @Test fun wideGapBetweenChairsDoesNotWarnButNarrowGapDoes() {
        for(deg in listOf(20.0,35.0,50.0)) {
            val v=tilted(deg)
            fun gap(half:Float)=arrayOf(floatArrayOf(-half-.25f,1.2f,.25f,0f,.9f),floatArrayOf(half+.25f,1.2f,.25f,0f,.9f))
            assertTrue(seen(v,*gap(.5f)).close<NearGuard.RAW_SHARE,"$deg wide")
            assertTrue(seen(v,*gap(.3f)).near>=NearGuard.CORRIDOR_SHARE,"$deg narrow ${seen(v,*gap(.3f))}")
        }
    }
    @Test fun distanceIsHorizontalWhenTheTabletLooksDown() {
        val v=tilted(45.0)
        val tall=floatArrayOf(0f,2f,.4f,0f,1.8f)
        // Old rule: camera-axis depth of the upper part is under 1.5 m although the object is 2 m away.
        assertTrue(DepthProjector.near(90,160,room(v,tall)).near>=NearGuard.FULL_SHARE)
        assertEquals(0f,seen(v,tall).close)
        assertTrue(seen(v,floatArrayOf(0f,1.4f,.4f,0f,1.8f)).near>=NearGuard.CORRIDOR_SHARE)
    }
    @Test fun commonObstaclesInTheCorridorStillWarn() {
        for(deg in listOf(20.0,35.0,50.0)) for((name,q) in mapOf(
            "low" to floatArrayOf(0f,1.1f,.25f,0f,.35f),
            "pole" to floatArrayOf(0f,1.1f,.06f,0f,1.9f),
            "left" to floatArrayOf(-.35f,1.1f,.12f,0f,.9f),
            "wall" to floatArrayOf(0f,1.4f,2f,0f,2.4f))) {
            val v=tilted(deg)
            assertTrue(seen(v,q).near>=NearGuard.CORRIDOR_SHARE,"$name $deg ${seen(v,q)} old ${DepthProjector.near(90,160,room(v,q))}")
        }
    }
    @Test fun deepDropWarnsAndSmoothedDipDoesNot() {
        val v=tilted(45.0)
        val g=assertNotNull(floorFor(v))
        fun sunk(by:Float)=g.copy(c=g.c+by)
        val z=depth(v)
        assertEquals(0f,DepthProjector.near(90,160,z,null,k,v,sunk(.22f)).near)
        assertTrue(DepthProjector.near(90,160,z,sure,k,v,sunk(.22f)).near>=NearGuard.RAW_SHARE)
        assertTrue(DepthProjector.near(90,160,z,null,k,v,sunk(.35f)).near>=NearGuard.CORRIDOR_SHARE)
    }
    @Test fun oneFrameIsNotEnough() { assertTrue(run(scene(box(0f,1.3f,.15f)),frames=3).open.isEmpty()) }
    @Test fun walkingAwayOrANewAnchorEndsTheScan() {
        val scan=SideScan(.42f)
        scan.begin(view())
        assertNotNull(scan.add(Cloud(10*s,view(x=.3f),floor,.5f),false,null,10*s))
        assertNull(scan.add(Cloud(11*s,view(x=.7f),floor,.5f),false,null,11*s))
        assertFalse(scan.active)
        scan.begin(view())
        assertNull(scan.add(Cloud(12*s,view(session=2),floor,.5f),false,null,12*s))
    }
    @Test fun sidesStayFixedWhileTheTabletTurns() {
        val scan=SideScan(.42f)
        scan.begin(view())
        val p=scene(left)
        var last:ScanResult?=null
        for(i in 1..16) {
            val t=10*s+i*100*ms
            last=scan.add(Cloud(t,view(yaw=if(i<8) -35.0 else 35.0),p,.5f),false,null,t)
        }
        assertEquals(listOf(Side.RIGHT),last!!.open)
    }
    @Test fun routeModeRepeatsBlindMoreSlowly() {
        val g=NearGuard(0,8*s)
        assertTrue(g.tick(0))
        assertFalse(g.tick(5*s))
        assertTrue(g.tick(8*s))
    }
}
