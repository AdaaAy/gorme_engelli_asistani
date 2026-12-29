package dev.adim.lab

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.adim.core.*
import dev.adim.lab.route.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CancellationException

// Synthetic coordinates. Never use a personal location or store Google responses in fixtures.
private val a=Geo(38.40,27.10)
private val b=Geo(38.41,27.10)
private fun foot(from:Double,to:Double,x:Double=27.1,y:Double=27.1,turn:String="DEPART")=
    """{"travelMode":"WALK","navigationInstruction":{"maneuver":"$turn"},
    "polyline":{"geoJsonLinestring":{"type":"LineString","coordinates":[[$x,$from],[$y,$to]]}}}"""
private fun station(id:String,lat:Double)=
    """{"name":"$id","location":{"latLng":{"latitude":$lat,"longitude":27.10}}}"""
private fun vehicle(line:String,start:Double,end:Double,minute:Int,kind:String)=
    """{"travelMode":"TRANSIT","transitDetails":{"headsign":"Son","stopCount":5,
    "transitLine":{"nameShort":"$line","vehicle":{"name":{"text":"$kind"}},"agencies":[{"name":"Deneme"}]},
    "stopDetails":{"departureStop":${station("Biniş $line",start)},"arrivalStop":${station("İniş $line",end)},
    "departureTime":"2026-12-28T05:${minute}:00Z","arrivalTime":"2026-12-28T05:${minute+5}:00Z"}}}"""
private fun route(vararg steps:String)="""{"legs":[{"steps":[${steps.joinToString()}]}]}"""
private fun response(vararg routes:String)=JSONObject("""{"routes":[${routes.joinToString()}]}""")
private val bus=vehicle("104",38.401,38.404,10,"Otobüs")
private val metro=vehicle("M1",38.405,38.409,25,"Metro")
private val first=foot(38.40,38.401)
private val last=foot(38.409,38.41)
private val good=route(first,bus,foot(38.404,38.405),metro,last)
private fun example()=RoutesParser.transit(response(good),a,b).single()

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class RoutesTest {
    @Test fun transferAfterConfirmedAlighting() {
        val plan=example()
        val start=Trip.start(Destination(b,"Son"),plan)
        assertEquals(2,plan.vehicles.size)
        assertEquals("104",start.vehicle!!.line)
        assertEquals(111.2,start.path!!.length,.5)
        assertEquals("Deneme",start.vehicle!!.agencies.single())
        assertTrue(runCatching { start.alighted() }.isFailure)
        val transfer=start.copy(leg=Leg.RIDE).alighted()
        assertEquals(Leg.TO_STOP,transfer.leg)
        assertEquals("M1",transfer.vehicle!!.line)
        assertEquals("Metro",transfer.vehicle!!.vehicle)
        assertEquals(Geo(38.404,27.1),transfer.path!!.line.first())
        assertEquals(Geo(38.405,27.1),transfer.destination)
        assertNull(transfer.ride)
        val end=transfer.copy(leg=Leg.RIDE).alighted()
        assertEquals(Leg.LAST_WALK,end.leg)
        assertEquals(b,end.path!!.line.last())
        assertEquals(Geo(38.409,27.1),end.path!!.line.first())
    }
    @Test fun boardingRequiresFreshProximityOrExplicitConfirmation() {
        val trip=Trip.start(Destination(b,"Son"),example()).atStop()
        val watch=BoardingWatch(trip)
        val s=1_000_000_000L
        watch.reset(s)
        assertFalse(watch.enabled)
        repeat(10) { i ->
            val t=(i+2)*s
            watch.update(Fix(trip.vehicle!!.board.point,3f,t),t)
            assertTrue(watch.verify(t))
        }
        assertFalse(watch.verify(16*s))
        watch.confirmStation()
        assertTrue(watch.verify(16*s))
        watch.update(Fix(b,3f,17*s),17*s)
        assertFalse(watch.verify(17*s))
        assertEquals(Leg.WAIT,trip.leg)
    }
    @Test fun sameStationStillRequiresUser() {
        val r=route(first,bus,vehicle("M1",38.404,38.409,25,"Metro"),last)
        val t=Trip.start(Destination(b,"Son"),RoutesParser.transit(response(r),a,b).single())
        val transfer=t.copy(leg=Leg.RIDE).alighted()
        assertNull(transfer.path)
        assertEquals(Leg.TO_STOP,transfer.leg)
    }
    @Test fun neverJoinDisconnectedLegsOrDropModes() {
        for(bad in listOf(route(first,bus,metro,last),good.replace("TRANSIT","DRIVE"),
            good.replace("05:25:00","05:11:00"),good.replace("departureStop","unknown"),
            route(first,bus,foot(38.404,38.405),metro),route(first,foot(38.401,38.41)))) {
            assertTrue(RoutesParser.transit(response(bad),a,b).isEmpty())
            assertEquals(1,RoutesParser.transit(response(bad,good),a,b).size)
        }
        assertTrue(RoutesParser.transit(JSONObject(),a,b).isEmpty())
    }
    @Test fun multipleChangesWithoutVehicleToWalkingLeak() {
        val r=route(first,bus,foot(38.404,38.405),vehicle("M1",38.405,38.407,25,"Metro"),
            foot(38.407,38.408),vehicle("T1",38.408,38.409,40,"Tramvay"),last)
        val t=Trip.start(Destination(b,"Son"),RoutesParser.transit(response(r),a,b).single())
        val next=t.copy(leg=Leg.RIDE).alighted().copy(leg=Leg.RIDE).alighted()
        assertEquals(2,next.index)
        assertEquals(Geo(38.407,27.1),next.path!!.line.first())
        assertEquals("T1",next.vehicle!!.line)
        assertNotNull(next.copy(leg=Leg.RIDE).alighted().path)
    }
    @Test fun walkFeedsExistingGpsAndTurnVoice() {
        val r=route(first,foot(38.401,38.401,27.10,27.101,"TURN_RIGHT"))
        val end=Geo(38.401,27.101)
        val p=RoutesParser.walking(response(r),a,end)
        assertEquals(end,p.onlineTarget)
        assertTrue(p.google)
        assertEquals(3,p.line.size)
        assertEquals(90,p.nextTurn(0.0)!!.delta)
        val tracker=RouteTracker(p)
        val voice=RouteVoice()
        var hint=RouteHint()
        for(i in 0..9) {
            val now=i*9_000_000_000L
            hint=tracker.hint(now,Fix(p.at(i*10.0),2f,now),Heading(0.0,now))
        }
        assertNull(voice.next(81_000_000_000L,hint,NearState.NEAR))
        assertTrue(voice.next(81_000_000_000L,hint,NearState.WATCH)!!.contains("sağa"))
        assertTrue(runCatching { RoutesParser.walking(response(good),a,b) }.isFailure)
        assertTrue(runCatching { RoutesParser.walking(response(route(first)),a,b) }.isFailure)
    }
    @Test fun shortFinalGapLeavesPathEndInsteadOfArrival() {
        val finish=Geo(38.40128,27.1) // About 31 m beyond the pedestrian network.
        val reply=response(route(first))
        val walk=RoutesParser.walking(reply,a,finish)
        assertTrue(walk.partial)
        assertNull(walk.onlineTarget)
        assertEquals(finish,walk.refreshTarget)
        assertEquals(Geo(38.401,27.1),walk.line.last())
        val tracker=RouteTracker(walk)
        for(i in 0..11) {
            val now=i*6_000_000_000L
            val state=tracker.hint(now,Fix(walk.at(i*10.0),2f,now),Heading(0.0,now)).state
            if(i==11) assertEquals(RouteState.PATH_END,state)
        }
        assertTrue(runCatching { RoutesParser.walking(reply,a,finish,finalWalk=false) }.isFailure)
        assertTrue(runCatching { RoutesParser.walking(reply,a,Geo(38.4016,27.1)) }.isFailure)
        assertTrue(runCatching { RoutesParser.walking(reply,Geo(38.39972,27.1),finish) }.isFailure)
    }
    @Test fun partialTransfersDoNotRelaxInitialBoardingOrJoinDisconnectedSteps() {
        val trip=RoutesParser.transit(response(good),a,Geo(38.41028,27.10)).single()
        assertTrue(trip.lastWalk!!.partial)
        val partial=route(first,bus,foot(38.404,38.40472),metro,last)
        val walk=RoutesParser.transit(response(partial),a,b).single().vehicles[1].approach!!
        assertTrue(walk.partial)
        assertNull(walk.onlineTarget)
        assertNull(walk.refreshTarget)
        assertEquals(Geo(38.40472,27.1),walk.line.last())
        val broken=route(first,bus,foot(38.404,38.4043),foot(38.4045,38.405),metro,last)
        assertTrue(RoutesParser.transit(response(broken),a,b).isEmpty())
        val noBoard=route(foot(38.4,38.40072),bus,foot(38.404,38.405),metro,last)
        assertTrue(RoutesParser.transit(response(noBoard),a,b).isEmpty())
    }
    @Test fun trainTransferKeepsGoogleGeometryAndSeparatesStationFromBoarding() {
        val end=Geo(38.415,27.1)
        val r=route(first,bus,foot(38.404,38.40542),vehicle("M1",38.40687,38.409,25,"Tren"),
            foot(38.40934,38.4104),vehicle("812",38.4104,38.414,40,"Otobüs"),foot(38.414,38.415))
        val trip=Trip.start(Destination(end,"Son"),RoutesParser.transit(response(r),a,end).single())
        val transfer=trip.copy(leg=Leg.RIDE).alighted()
        val path=transfer.path!!
        assertEquals(158.0,path.length,1.0)
        assertEquals(161.0,path.line.last().distance(transfer.destination),1.0)
        assertTrue(transfer.checkBoard)
        assertFalse(transfer.checkExit)
        assertNull(path.onlineTarget)
        assertFalse(transfer.nearTransfer(path.line.first()))
        assertTrue(transfer.nearTransfer(path.line.last()))
        assertThrows(IllegalStateException::class.java) { transfer.atStop() }
        val waiting=transfer.atStop(confirmed=true)
        assertEquals(Leg.WAIT,waiting.leg)
        assertTrue(waiting.canConfirmBoard(path.line.last(),false))
        assertTrue(waiting.canConfirmBoard(null,false))
        assertFalse(waiting.canConfirmBoard(a,true))
        val next=waiting.copy(leg=Leg.RIDE).alighted()
        assertTrue(next.checkExit)
        assertFalse(next.checkBoard)
        assertFalse(next.stationConfirmed)
        assertEquals(Geo(38.40934,27.1),next.path!!.line.first())
        assertEquals("812",next.vehicle!!.line)
        assertFalse(next.atStop().canConfirmBoard(null,false))
        assertEquals(Routing.GOOGLE,next.replanWith(Routing.AUTO))
        assertThrows(RouteProblem::class.java) {
            plan<String>(next.replanWith(Routing.AUTO),{throw RouteProblem(R.string.g_quota)},{error("cross-provider")})
        }
    }
    @Test fun supportedRequests() {
        val w=RouteAccess.request(a,b,false,false)
        assertEquals("WALK",w.getString("travelMode"))
        assertFalse(w.has("transitPreferences"))
        val t=RouteAccess.request(a,b,true,false)
        assertEquals("TRANSIT",t.getString("travelMode"))
        assertEquals("GEO_JSON_LINESTRING",t.getString("polylineEncoding"))
        assertEquals("FEWER_TRANSFERS",t.getJSONObject("transitPreferences").getString("routingPreference"))
        assertTrue(t.getBoolean("computeAlternativeRoutes"))
        val proxy=RouteAccess.request(a,b,true,true)
        assertEquals(3,proxy.length())
        assertEquals(a.lat,proxy.getJSONObject("from").getDouble("latitude"),.000001)
    }
    @Test fun autoRecoversAndForcedModesStayIsolated() {
        for(reason in listOf(R.string.g_missing,R.string.g_quota,R.string.g_no_transit,R.string.g_denied)) {
            val result=plan(Routing.AUTO,{throw RouteProblem(reason)},{"local"})
            assertEquals(Planned("local",reason),result)
            assertThrows(RouteProblem::class.java) {
                plan<String>(Routing.GOOGLE,{throw RouteProblem(reason)},{error("cross-provider")})
            }
        }
        assertEquals("ok",plan(Routing.AUTO,{"ok"},{error("unused")}).result)
        assertEquals("local",plan(Routing.LOCAL,{error("unused")},{"local"}).result)
        assertEquals("local",plan(Routing.WALK_ONLY,{error("unused")},{"local"}).result)
        assertFalse(Routing.WALK_ONLY.transit)
        assertEquals(R.string.g_unreachable,plan(Routing.AUTO,{throw java.io.IOException()},{true}).fallback)
        assertThrows(CancellationException::class.java) { plan(Routing.AUTO,{throw CancellationException()},{true}) }
    }
    @Test fun noCredentialNoRequests() {
        org.junit.Assume.assumeFalse(RouteAccess.embedded)
        RouteAccess.configure("")
        val result=plan(Routing.AUTO,{RouteAccess.walk(a,b)},{null})
        assertEquals(R.string.g_missing,result.fallback)
        assertNull(result.result)
    }
    @Test fun gpsProximityNeedsTwoIndependentReadings() {
        val tracker=ExitWatch(a)
        val first=Fix(a,4f,0)
        assertEquals(RideStatus.WAITING,tracker.update(first,0).status)
        assertEquals(RideStatus.WAITING,tracker.update(first,3_000_000_000).status)
        assertEquals(RideStatus.NEAR_TARGET,tracker.update(first.copy(time=3_000_000_000),3_000_000_000).status)
        assertEquals(RideStatus.UNCERTAIN,tracker.update(null,4_000_000_000).status)
        assertEquals(RideStatus.UNCERTAIN,tracker.update(first,12_000_000_000).status)
        assertEquals(RideStatus.UNCERTAIN,tracker.update(Fix(a,70f,15_000_000_000),15_000_000_000).status)
    }
    @Test fun changeOfProviderNeverChangesAnAcceptedRoute() {
        val accepted=Trip.start(Destination(b,"Son"),example())
        val retry=plan(Routing.AUTO,{throw RouteProblem(R.string.g_quota)},{emptyList<TransitRoute>()})
        assertTrue(retry.result.isEmpty())
        assertEquals("104",accepted.vehicle!!.line)
        assertEquals(Leg.TO_STOP,accepted.leg)
        assertEquals(Geo(38.401,27.1),accepted.path!!.line.last())
    }
    @Test fun routeWithMissingVehicleAndNoStatusIsNotPresented() {
        val broken=good.replace("arrivalTime","other")
        assertTrue(RoutesParser.transit(response(broken),a,b).isEmpty())
        val changed=good.replace("headsign","other").replace("stopCount","other")
        val ride=RoutesParser.transit(response(changed),a,b).single().vehicles.first()
        assertNull(ride.count)
        assertEquals("",ride.direction)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class OnlineJourneyTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private val prefs=Preferences(welcomed=true,speech=false,ask=false,routing=Routing.GOOGLE)
    private fun click(label:String) { ui.onNodeWithText(label).performScrollTo().performClick() }
    @Test fun stationVerificationCanBeCancelledAndNeedsExplicitConfirmation() {
        var confirmed=false
        ui.runOnIdle {
            ui.activity.setContent { AdimTheme { Column(Modifier.verticalScroll(rememberScrollState())) {
                TransferCheck("Deneme",prefs,true) { confirmed=true }
            } } }
        }
        click("Biniş noktasını doğrula")
        ui.onNodeWithText("Geri dön").performClick()
        assertFalse(confirmed)
        click("Biniş noktasını doğrula")
        assertFalse(confirmed)
        ui.onNodeWithText("Evet, onaylıyorum").performClick()
        assertTrue(confirmed)
    }
    @Test fun confirmRouteBeforeUsingLocation() {
        var trip:Trip?=null
        ui.runOnIdle {
            ui.activity.setContent { AdimTheme { Column(Modifier.verticalScroll(rememberScrollState())) {
                BusOffer(a,Destination(b,"Son"),null,prefs,{}, {trip=it},remote={_,_->listOf(example(),example())})
            } } }
        }
        click("Evet, toplu taşıma ara")
        ui.waitUntil(6000) { ui.onAllNodesWithText("Otobüs 104 → Metro M1").fetchSemanticsNodes().isNotEmpty() }
        click("Otobüs 104 → Metro M1")
        assertNull(trip)
        ui.onNodeWithText("Evet, onaylıyorum").performClick()
        assertEquals(Leg.TO_STOP,trip!!.leg)
        assertEquals(2,trip!!.network!!.vehicles.size)
    }
    @Test fun withoutTheTimetableNothingAboutEshotIsOffered() {
        org.junit.Assume.assumeFalse(BusData.available(ui.activity))
        Preferences(routing=Routing.LOCAL).save(ui.activity)
        assertEquals(startRouting,Preferences.load(ui.activity).routing)
        ui.runOnIdle {
            ui.activity.setContent { AdimTheme { Column(Modifier.verticalScroll(rememberScrollState())) {
                BusOffer(a,Destination(b,"Son"),null,prefs.copy(routing=Routing.AUTO),{}, {error("not chosen")},
                    remote={_,_->throw RouteProblem(R.string.g_quota)})
            } } }
        }
        click("Evet, toplu taşıma ara")
        ui.waitUntil(6000) { ui.onAllNodesWithText("Google sorgu sınırına ulaşıldı.").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("ESHOT",substring=true).assertDoesNotExist()
    }
    @Test fun providerPersistsButSecretDoesNot() {
        org.junit.Assume.assumeFalse(RouteAccess.embedded)
        ui.runOnIdle {
            ui.activity.setContent { AdimTheme {
                var p by remember { mutableStateOf(prefs.copy(routing=Routing.LOCAL)) }
                RouteSettingsForTest(p) { p=it; it.save(ui.activity) }
            } }
        }
        click("Rota sağlayıcısı")
        click("Otomatik")
        assertEquals(Routing.AUTO,Preferences.load(ui.activity).routing)
        val sample="1234567890"
        ui.onNode(hasSetTextAction()).performTextInput(sample)
        click("Bu oturumda kullan")
        assertTrue(RouteAccess.connected)
        assertFalse(ui.activity.getSharedPreferences("navigation",0).all.containsValue(sample))
        click("Bağlantı bilgisini sil")
        assertFalse(RouteAccess.connected)
        click("Toplu taşıma kapalı")
        assertEquals(Routing.WALK_ONLY,Preferences.load(ui.activity).routing)
        click("Ayarları kapat")
    }
    @Test fun forcedGoogleReportsQuotaAndCanDecline() {
        var back=false
        ui.runOnIdle {
            ui.activity.setContent { AdimTheme { Column(Modifier.verticalScroll(rememberScrollState())) {
                BusOffer(a,Destination(b,"Son"),null,prefs,{back=true}, {error("not chosen")},
                    remote={_,_->throw RouteProblem(R.string.g_quota)})
            } } }
        }
        click("Evet, toplu taşıma ara")
        ui.waitUntil(6000) { ui.onAllNodesWithText("Google sorgu sınırına ulaşıldı.").fetchSemanticsNodes().isNotEmpty() }
        click("Geri dön")
        assertTrue(back)
    }
    @Composable private fun RouteSettingsForTest(p:Preferences,save:(Preferences)->Unit) {
        Column(Modifier.verticalScroll(rememberScrollState())) { RouteSettings(p,save) }
    }
}
