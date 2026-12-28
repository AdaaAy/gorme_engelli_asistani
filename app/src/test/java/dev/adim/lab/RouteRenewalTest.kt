package dev.adim.lab

import android.Manifest
import android.content.Context
import android.location.Location
import android.location.LocationManager
import dev.adim.core.*
import dev.adim.lab.route.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class RouteRenewalTest {
    private val ctx get()=RuntimeEnvironment.getApplication()
    private val s=1_000_000_000L
    private val start=Geo(38.4,27.1)
    private val end=Geo(38.402,27.1)
    private val goal=Geo(38.40231,27.1)
    private val away=Geo(38.4,27.10022)
    private fun partial()=FootRoute(listOf(start,end),partial=true,google=true,refreshTarget=goal)

    @Test fun defaultsPreserveDepthAndOfflineOptOut() {
        val p=Preferences.load(ctx)
        val ar=p.guidance(ctx,partial())
        assertTrue(ar.reroute && ar.compareDepth && ar.nearTest && !ar.monocular)
        assertFalse(p.guidance(ctx,FootRoute(listOf(start,end))).reroute)
        assertFalse(p.guidance(ctx).reroute)
        p.copy(reroute=false).save(ctx)
        assertFalse(Preferences.load(ctx).guidance(ctx,partial()).reroute)
    }

    private fun Gps.fix(point:Geo,t:Long):RouteHint {
        onLocationChanged(Location(LocationManager.GPS_PROVIDER).apply {
            latitude=point.lat
            longitude=point.lon
            accuracy=2f
            elapsedRealtimeNanos=t
            bearing=0f
            speed=1.1f
        })
        return hint(t)
    }
    private fun Gps.enable() {
        shadowOf(ctx).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION)
        shadowOf(ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager)
            .setProviderEnabled(LocationManager.GPS_PROVIDER,true)
        assertTrue(start(ctx))
    }
    private fun Gps.awaitResult(t:Long):RouteHint {
        repeat(200) {
            val h=hint(t)
            if(h.refresh!=Refresh.REQUEST) return h
            Thread.sleep(5)
        }
        error("Yenileme tamamlanmadı")
    }

    @Test fun partialGoogleWalkUsesNewOriginOriginalDestinationAndNewCrossings() {
        val old=partial().apply { crossingsAt=listOf(18.0) }
        val next=FootRoute(listOf(away,goal),goal,google=true)
        var args:List<Any>?=null
        Gps(ctx,old,true,fetch={ from,to,google,allowGap ->
            args=listOf(from,to,google,allowGap)
            next
        },crossings={ if(it==next.line) listOf(5.0) else error("Yanlış çizgi") }).use { gps ->
            gps.enable()
            for(i in 1..4) assertEquals(Refresh.IDLE,gps.fix(away,i*s).refresh)
            assertEquals(Refresh.REQUEST,gps.fix(away,5*s).refresh)
            val h=gps.awaitResult(5*s)
            assertEquals(Refresh.UPDATED,h.refresh)
            assertEquals(RouteState.FOLLOW,h.state)
            assertEquals(listOf(away,goal,true,true),args)
            assertSame(next,gps.currentPath)
            repeat(200) { if(next.crossingsAt==null) Thread.sleep(5) }
            assertEquals(5,gps.hint(5*s).crossing)
            assertEquals(listOf(18.0),old.crossingsAt)
        }
    }

    @Test fun returningToThePathDiscardsLateResponse() {
        val old=FootRoute(listOf(start,end),end)
        val release=CountDownLatch(1)
        Gps(ctx,old,true,fetch={ from,to,_,_ ->
            check(release.await(3,TimeUnit.SECONDS))
            FootRoute(listOf(from,to),to)
        },crossings={ emptyList() }).use { gps ->
            gps.enable()
            for(i in 1..5) gps.fix(away,i*s)
            assertEquals(Refresh.REQUEST,gps.hint(5*s).refresh)
            assertEquals(RouteState.FOLLOW,gps.fix(start,10*s).state)
            release.countDown()
            assertEquals(Refresh.IDLE,gps.awaitResult(10*s).refresh)
            assertSame(old,gps.currentPath)
        }
    }

    @Test fun failedManualRequestKeepsLocalRouteAndNeverAutoRetriesWhenDisabled() {
        val old=FootRoute(listOf(start,end),end)
        var calls=0
        Gps(ctx,old,false,fetch={ _,_,google,gap ->
            if(!google && !gap) calls++
            error("Bağlantı kesildi")
        },crossings={ emptyList() }).use { gps ->
            gps.enable()
            for(i in 1..8) assertEquals(Refresh.IDLE,gps.fix(away,i*s).refresh)
            gps.refreshNow()
            assertEquals(Refresh.REQUEST,gps.hint(8*s).refresh)
            assertEquals(Refresh.FAILED,gps.awaitResult(8*s).refresh)
            for(i in 9..40) gps.fix(away,i*s)
            assertSame(old,gps.currentPath)
            assertEquals(1,calls)
        }
    }

    @Test fun chooseSimplerLocalWalkWithoutInventingShortcuts() {
        fun line(points:String)="""{"geometry":{"type":"LineString","coordinates":[[27.1,38.4],$points,[27.1,38.402]]}}"""
        val turns=line("[27.1,38.4003],[27.10008,38.4003],[27.10008,38.4017],[27.1,38.4017]")
        val simple=line("[27.1006,38.401]")
        val far=line("[27.101,38.401]")
        fun choose(other:String)=FootService.parse("""{"code":"Ok","routes":[$turns,$other]}""",start,end)
        assertEquals(3,choose(simple).line.size)
        assertEquals(6,choose(far).line.size)
    }
}
