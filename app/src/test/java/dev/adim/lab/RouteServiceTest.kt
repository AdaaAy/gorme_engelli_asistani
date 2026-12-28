package dev.adim.lab

import dev.adim.core.Geo
import dev.adim.core.SoundProfile
import dev.adim.lab.feedback.*
import dev.adim.lab.route.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class RouteServiceTest {
    @Test fun stepCanIdentifyGentleTurnAndOnlineTarget() {
        val body="""{"code":"Ok","routes":[{"geometry":{"type":"LineString","coordinates":[[0,0],[0,0.0002],[0.0001,0.0003732]]},
            "legs":[{"steps":[{"maneuver":{"type":"depart"}},{"maneuver":{"type":"turn","location":[0,0.0002]}},{"maneuver":{"type":"arrive"}}]}]}]}"""
        val end=Geo(.0003732,.0001)
        val route=FootService.parse(body,Geo(.0,.0),end)
        assertEquals(end,route.onlineTarget)
        assertEquals(30,route.nextTurn(.0)?.delta)
        assertNull(dev.adim.core.FootRoute(route.line).nextTurn(.0))
    }
    @Test fun pitchRangePersistsWithPassedCalibration() {
        val profile=SoundProfile(700,.65f,340,.2f,true,.59f)
        storeProfile(ctx,profile)
        assertEquals(profile,loadProfile(ctx))
    }
    private val ctx get()=RuntimeEnvironment.getApplication()
    private val fixture="""{"code":"Ok","routes":[{"geometry":{"type":"LineString","coordinates":[[27.0,38.0],[27.0,38.001]]}}]}"""
    @Test fun longitudeOrderAndSnapChecks() {
        val a=Geo(38.0,27.0)
        val b=Geo(38.001,27.0)
        assertEquals(111.195,FootService.parse(fixture,a,b).length,.01)
        assertTrue(runCatching { FootService.parse(fixture,a,Geo(38.01,27.0)) }.isFailure)
        assertTrue(runCatching { FootService.parse(fixture.replace("Ok","NoRoute"),a,b) }.isFailure)
        assertEquals(a,destinations(ctx,"38.0, 27.0").single().point)
    }
    @Test fun transitLastWalkMayOfferAnExplicitNearbyPointOnly() {
        val start=Geo(38.0,27.0)
        val end=Geo(38.00133,27.0)
        assertTrue(runCatching { FootService.parse(fixture,start,end) }.isFailure)
        val partial=FootService.parse(fixture,start,end,true)
        assertNull(partial.onlineTarget)
        assertTrue(partial.partial)
        assertTrue(partial.line.last().distance(end) in 35.0..38.0)
        assertTrue(runCatching { FootService.parse(fixture,start,Geo(38.002,27.0),true) }.isFailure)
    }
    @Test fun gpxAcceptsSingleConnectedTrack() {
        val segment="""<trkseg><trkpt lat="38" lon="27"/><trkpt lat="38.001" lon="27"/></trkseg>"""
        val xml="<gpx><trk>$segment</trk></gpx>"
        val route=readGpx(xml.byteInputStream())
        assertEquals(111.195,route.length,.01)
        assertTrue(runCatching { readGpx(xml.replace(segment,segment+segment).byteInputStream()) }.isFailure)
        assertTrue(runCatching { readGpx(("<!DOCTYPE gpx>"+xml).byteInputStream()) }.isFailure)
        assertTrue(runCatching { readGpx("<gpx/>".byteInputStream()) }.isFailure)
    }
    @Test fun localProfileIsOptInAndPersists() {
        assertFalse(loadProfile(ctx).calibrated)
        val settings=SoundProfile(800,.6f,950,.35f,true)
        storeProfile(ctx,settings)
        assertEquals(settings,loadProfile(ctx))
    }
}
