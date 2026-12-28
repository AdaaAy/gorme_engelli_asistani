package dev.adim.lab

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import dev.adim.core.*
import dev.adim.lab.route.*
import java.io.File
import java.time.Instant
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BusJourneyTest {
    @get:Rule val ui=createAndroidComposeRule<MainActivity>()
    private val prefs=Preferences(welcomed=true,speech=false,ask=false,routing=Routing.LOCAL)
    private fun snap(name:String) {
        val file=File("build/reports/bus-$name.png")
        file.parentFile?.mkdirs()
        val bmp=ui.runOnIdle {
            val view=ui.activity.window.decorView
            Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888).apply { view.draw(Canvas(this)) }
        }
        file.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG,100,it) }
    }
    private fun click(label:String) { ui.onNodeWithText(label).performScrollTo().performClick() }
    private fun yes() { ui.onNodeWithText("Evet, onaylıyorum").performClick() }
    @Test fun fullOfflineDemoWithoutCameraOrGps() {
        org.junit.Assume.assumeTrue(BusData.available(ui.activity))
        ui.runOnIdle {
            val lab=Lab(ui.activity)
            ui.activity.setContent {
                AdimTheme { QuickStart(lab,Ui(),{ _,_,_,_,_ -> error("No camera in demo") },prefs,{},ArStatus.CAMERA) {} }
            }
        }
        snap("home")
        click("GPS ve otobüs")
        click("Örnek yolculuk • Buca Heykel → Konak")
        ui.waitUntil(15000) { ui.onAllNodesWithText("104").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("104").performClick()
        ui.onNodeWithText("40022",substring=true).assertExists()
        snap("board")
        click("Duraktayım")
        click("Otobüse bindim")
        yes()
        ui.onNodeWithText("İniş • Konak").assertExists()
        repeat(3) { click("Sonraki örnek durak") }
        ui.onNodeWithText("İnişe hazırlan.",substring=true).assertExists()
        snap("prepare")
        click("Sonraki örnek durak")
        ui.onNodeWithText("durağına yakınsın",substring=true).assertExists()
        click("Otobüsten indim")
        yes()
        ui.onNodeWithText("Hedefe yürü",substring=true).assertExists()
        click("Yolculuğu tamamla")
        ui.onNodeWithText("GPS ve otobüs").assertExists()
        assertNull(RideService.active)
    }
    @Test fun declinePreservesWalking() {
        val a=Geo(38.388201,27.1727)
        val b=Geo(38.394,27.1727)
        var declined=false
        val path=FootRoute(listOf(a,Geo(38.391,27.1727),b))
        ui.runOnIdle {
            ui.activity.setContent { AdimTheme {
                BusOffer(a,Destination(b,"Deneme"),path,prefs,{declined=true},{error("Unexpected change")})
            } }
        }
        ui.onNodeWithText("Otobüsle gitmek ister misin?",substring=true).assertExists()
        ui.onNodeWithText("Hayır, yürü").performClick()
        assertTrue(declined)
    }
    @Test fun filterWrongStopDirectionAndStaleVehicles() {
        val a=BusStop(40025,Geo(38.3882,27.1727),"Buca")
        val b=BusStop(1,Geo(38.4,27.2),"Son")
        val ride=Ride(BusPattern("515",1,0,0,0,listOf(a,b),emptyList()),0,1,0,1)
        val t=Instant.parse("2026-12-27T21:39:50Z")
        val reply="""{"Kod":0,"Data":{"data":[{"lineCode":"515","targetStationId":40025,"direction":1,"gpsTime":"2026-12-28T00:39:42+03:00","distanceToTarget":2474}]}}"""
        assertEquals(2474,BusData.parse(reply,ride,t))
        assertNull(BusData.parse(reply.replace("515","15"),ride,t))
        assertNull(BusData.parse(reply.replace("40025","40026"),ride,t))
        assertNull(BusData.parse(reply.replace("direction\":1","direction\":0"),ride,t))
        assertNull(BusData.parse(reply,ride,t.plusSeconds(95)))
        assertTrue(runCatching { BusData.parse("{}",ride,t) }.isFailure)
        assertEquals("104",lineCandidate("104 KONAK"))
        assertNull(lineCandidate("1104"))
        assertNull(lineCandidate("104 304"))
    }
    @Test fun transfersNeedAlightConfirmation() {
        org.junit.Assume.assumeTrue(File("src/main/assets/eshot.gtfs").exists())
        val feed=BusData.load(ui.activity)
        assertEquals(feed.stops.getValue(40025).point,BusData.places(ui.activity,"40025",null).first().point)
        assertTrue(BusData.places(ui.activity,"buca heykel",null).isNotEmpty())
        val target=Destination(Geo(38.4189,27.1287),"Konak")
        val journey=feed.plans(feed.stops.getValue(40025).point,target.point,Instant.parse("2026-12-28T05:00:00Z").epochSecond)
            .first { it.rides.size==2 }
        val t=Trip(target,journey,Leg.RIDE)
        val transfer=t.alighted()
        assertEquals(Leg.WAIT,transfer.leg)
        assertEquals(t.ride!!.end,transfer.ride!!.start)
        assertTrue(runCatching { transfer.alighted() }.isFailure)
        assertEquals(Leg.LAST_WALK,transfer.copy(leg=Leg.RIDE).alighted().leg)
    }
}
