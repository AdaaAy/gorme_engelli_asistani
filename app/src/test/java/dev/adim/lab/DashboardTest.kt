package dev.adim.lab

import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import dev.adim.core.*
import dev.adim.lab.model.now
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import android.graphics.Canvas
import dev.adim.lab.data.Outcome
import dev.adim.lab.data.SessionLog
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35], qualifiers="w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DashboardTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun capture(name:String) {
        val out=File("build/reports/$name.png")
        out.parentFile?.mkdirs()
        val shot=ui.runOnIdle {
            val view=ui.activity.window.decorView
            Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888).apply { view.draw(Canvas(this)) }
        }
        out.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG,100,it) }
    }

    private fun tools() {
        ui.onNodeWithText("Ayarlar").performClick()
        ui.onNodeWithText("Geliştirici araçları").performScrollTo().performClick()
    }

    private fun simulated(ar:ArStatus,live:StartLive={_,_,_,_,_->}) {
        ui.runOnIdle {
            val lab=Lab(ui.activity)
            ui.activity.setContent {
                MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xff57e4bd),onPrimary=Color(0xff09161d),
                    background=Color(0xff09161d),surface=Color(0xff11262e),onSurface=Color(0xfff0f7f9),
                    onSurfaceVariant=Color(0xffadc3cb),tertiary=Color(0xffffc476))) {
                    Surface(color=MaterialTheme.colorScheme.background,contentColor=MaterialTheme.colorScheme.onSurface) {
                        val p=androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(Preferences()) }
                        QuickStart(lab,Ui(),live,p.value,{p.value=it},ar) {}
                    }
                }
            }
        }
        ui.waitForIdle()
    }

    @Test fun optionalResearchModesStartDisabledAndTuningRequiresCalibration() {
        dev.adim.lab.feedback.storeProfile(ui.activity,SoundProfile())
        ui.onNodeWithText("Ayarlar").performClick()
        ui.onNodeWithText("Kişisel ses deneyi").assertDoesNotExist()
        capture("settings")
        ui.onNodeWithText("Geliştirici araçları").performScrollTo().performClick()
        ui.onNodeWithText("İşlem deneyleri").performScrollTo().performClick()
        ui.onNodeWithText("Canlı model: PP Vistas · SANPO 9 + dikey 10").assertExists()
        ui.onNodeWithText("Tek kameradan derinlik").performScrollTo().assertIsOff().performClick()
        if(ui.activity.assets.list("models")?.contains("outdoor-238.onnx")==true)
            ui.onNodeWithText("Dış mekân · 238 × 238").performScrollTo().assertExists()
        ui.onNodeWithText("CPU · 4 iş parçacığı").assertExists()
        capture("experiments")
        ui.onNodeWithContentDescription("Geri").performClick()
        dev.adim.lab.feedback.storeProfile(ui.activity,SoundProfile(calibrated=true))
        ui.onNodeWithContentDescription("Geri").performClick()
        ui.onNodeWithText("Kişisel ses deneyi").performScrollTo().performClick()
        ui.onNodeWithText("Telefon ortada · Başla").performScrollTo().assertExists()
        capture("personal")
        ui.onNodeWithContentDescription("Geri").performClick()
    }

    @Test fun depthPanelShowsProcessedCoverageWithoutClaimingRawEvidence() {
        val m=DepthMeter(true)
        m.track("TRACKING")
        m.raw(5,PixelStats(50,30,12,3,5,0),0f)
        m.rangeSample(8,.36f)
        m.smooth(5,.78f,8)
        val state=Ui(diagnostics=m.snapshot(6),depthHz=5.0)
        ui.runOnIdle {
            ui.activity.setContent {
                MaterialTheme(colorScheme=darkColorScheme()) {
                    Surface { Column { DiagnosticsPanel(state) } }
                }
            }
        }
        ui.onNodeWithText("Kare geldi.",substring=true).assertExists()
        ui.onNodeWithText("Ölçüm ayrıntıları").performClick()
        ui.onNodeWithText("Düşük güven 12",substring=true).assertExists()
        ui.onNodeWithText("Eşzamanlı 1 çift",substring=true).assertExists()
    }

    @Test fun objectDemoShowsBoxesWithoutDistanceOrClearClaim() {
        val image=Bitmap.createBitmap(480,640,Bitmap.Config.ARGB_8888).apply { eraseColor(0xff556677.toInt()) }
        val found=listOf(Found(Thing.PERSON,.8f,.1f,.2f,.35f,.9f),Found(Thing.CAR,.6f,.5f,.4f,.98f,.7f))
        val state=androidx.compose.runtime.mutableStateOf(Look(image,found,9f))
        ui.runOnIdle { ui.activity.setContent { MaterialTheme(colorScheme=darkColorScheme()) { Surface { Column { ObjectsView(state.value,null) } } } } }
        ui.onNodeWithText("1 insan · 1 otomobil").assertIsDisplayed()
        ui.onNodeWithText("Uyarı vermez ve mesafe ölçmez",substring=true).assertIsDisplayed()
        capture("objects")
        ui.runOnIdle { state.value=Look(image,emptyList(),9f) }
        ui.onNodeWithText("Şu an tanınan insan veya araç yok").assertIsDisplayed()
    }
    @Test fun objectDemoKeepsThePictureUpright() {
        val r=listOf(0,30,60,90,180,270,330,359).map { dev.adim.lab.capture.uprightRotation(it) }
        check(r==listOf(0,0,3,3,2,1,0,0))
        check(dev.adim.lab.capture.uprightRotation(android.view.OrientationEventListener.ORIENTATION_UNKNOWN)==null)
    }
    /** The demo gets frames, reports boxes, saves nothing and frees its model. */
    @Test fun objectDemoRunsOutsideASession() {
        val runs=dev.adim.lab.data.root(ui.activity).listFiles()?.size ?: 0
        var sink:dev.adim.lab.capture.Sink?=null
        val shown=mutableListOf<Look>(); val freed=CountDownLatch(1); var errors=0
        val demo=ObjectDemo(ui.activity,ui.activity,{ shown+=it },{ errors++ },
            { object:dev.adim.lab.model.Finder { override fun find(source:Bitmap)=listOf(Found(Thing.BUS,.7f,0f,0f,1f,1f)); override fun close() { freed.countDown() } } },
            { sink=it; java.io.Closeable {} })
        val image=Bitmap.createBitmap(48,64,Bitmap.Config.ARGB_8888)
        sink!!.frame(dev.adim.lab.capture.Sample(image,1,1,1))
        check(shown.single().found.single().thing==Thing.BUS)
        demo.close()
        check(freed.await(5,TimeUnit.SECONDS))
        sink!!.frame(dev.adim.lab.capture.Sample(image,2,2,2)); sink!!.fail(IllegalStateException())
        check(shown.size==1 && errors==0)
        check((dev.adim.lab.data.root(ui.activity).listFiles()?.size ?: 0)==runs)
    }

    @Test fun diagnosticStartsWithoutModelRecordingOrGuidance() {
        var checked=false
        simulated(ArStatus.READY) { m,ar,fast,save,o ->
            check(m==null && ar && !fast && !save && !o.guiding && o.compareDepth && !o.monocular)
            checked=true
        }
        tools()
        capture("tools")
        ui.onNodeWithText("AR derinlik testi").performScrollTo().performClick()
        ui.runOnIdle { check(checked) }
    }
    @Test fun obstacleTrialNeedsConsentAndStaysOutOfTheDepthTest() {
        val started=mutableListOf<FieldOptions>()
        simulated(ArStatus.READY) { m,ar,_,save,o ->
            check(m==null && ar && !save && !o.guiding && o.compareDepth)
            started.add(o)
        }
        tools()
        ui.onNodeWithText("AR derinlik testi").performScrollTo().performClick()
        ui.onNodeWithText("Engel uyarısı denemesi").performScrollTo().performClick()
        ui.runOnIdle { check(started.map { it.nearTest }==listOf(false)) }
        ui.onNodeWithText("Uyarı gelmemesi yolun boş olduğunu göstermez",substring=true).assertExists()
        ui.onNodeWithText("Gözlemciyle başlat").performClick()
        ui.runOnIdle { check(started.map { it.nearTest }==listOf(false,true)) }
    }
    @Test fun depthComparisonNeedsConsentAndMarksTheMeasuredPlace() {
        val started=mutableListOf<FieldOptions>()
        simulated(ArStatus.READY) { m,ar,_,save,o -> check(m==null && ar && !save && !o.guiding); started.add(o) }
        tools()
        ui.onNodeWithText("Derinlik karşılaştırması").performScrollTo().performClick()
        ui.runOnIdle { check(started.isEmpty()) }
        ui.onNodeWithText("Ölçümü başlat").performClick()
        ui.runOnIdle { check(started.single().run { pairDepth && nearTest && compareDepth && !scanTest && !monocular }) }
        val marks=mutableListOf<String>()
        ui.runOnIdle { ui.activity.setContent { MaterialTheme { Surface { Column { PlacePanel(null) { marks.add(it) } } } } } }
        ui.onNodeWithContentDescription("Masa 1,5 m").performClick()
        ui.onNodeWithContentDescription("Duvar 1 m").performClick()
        ui.runOnIdle { check(marks==listOf("at:TABLE_150","at:WALL_100") && marks.all { it.removePrefix("at:") in measurePlaces }) }
    }
    @Test fun walkTrialNeedsConsentAndUsesTheSingleSurfaceModel() {
        val started=mutableListOf<Pair<Model?,FieldOptions>>()
        simulated(ArStatus.READY) { m,ar,_,save,o -> check(ar && !save && !o.guiding); started.add(m to o) }
        tools()
        ui.onNodeWithText("Rota ve tarama denemesi").performScrollTo().performClick()
        ui.onNodeWithText("Rotayı başlat").performScrollTo().assertIsNotEnabled()
        ui.onNodeWithText("GPS rotası").performScrollTo().performClick()
        ui.onNodeWithText("Taramayı başlat").performScrollTo().performClick()
        ui.runOnIdle { check(started.isEmpty()) }
        ui.onNodeWithText("Gözlemciyle başlat").performClick()
        ui.runOnIdle {
            val (m,o)=started.single()
            check(m==Model.PPV && o.nearTest && o.scanTest && o.compareDepth && o.route==null && !o.feedback.enabled)
        }
    }
    @Test fun scanResultIsHiddenFromTalkBackAndTruthIsReported() {
        val marks=mutableListOf<String>()
        ui.runOnIdle { ui.activity.setContent { MaterialTheme(colorScheme=darkColorScheme()) { Surface { Column {
            ScanPanel(ScanResult(Sector.BLOCKED,Sector.BLOCKED,Sector.OPEN,true,90,listOf(Side.RIGHT))) { marks.add(it) }
        } } } } }
        ui.onNodeWithText("açık görünüyor",substring=true).assertDoesNotExist()
        ui.onNodeWithContentDescription("Tarama sonucu sesli bildirilmez").assertExists()
        ui.onNodeWithText("Sağ").performClick()
        ui.onNodeWithText("Sol").performClick()
        ui.onNodeWithText("Kaydet ve yeniden tara").performClick()
        ui.onNodeWithText("Hepsi kapalı · Kaydet ve yeniden tara").performClick()
        ui.runOnIdle { check(marks==listOf("truth:LEFT+RIGHT","truth:NONE")) }
    }
    @Test fun researchModelNeverReachesLiveScreens() {
        val starts=mutableListOf<Pair<Model?,FieldOptions>>()
        simulated(ArStatus.READY) { m,_,_,_,o -> starts.add(m to o) }
        tools()
        ui.onNodeWithText("PP · Vistas").performClick()
        ui.onNodeWithText("SwiftNet-R18").performClick()
        ui.onNodeWithText("SwiftNet · 256 × 256").performScrollTo().assertIsOff().performClick()
        ui.onNodeWithText("Saha testini başlat").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Geri").performClick()
        ui.onNodeWithText("Ana sayfa").performClick()
        ui.onNodeWithText("Canlı model: PP Vistas · SANPO 9 + dikey 10").assertExists()
        ui.onNodeWithText("Yönlendirmeyi başlat").performClick()
        ui.onNodeWithText("Gözlemciyle başlat").performClick()
        ui.runOnIdle { check(starts.map { it.first }==listOf(Model.LIVE,Model.LIVE) && starts.none { it.second.compact }) }
    }
    @Test fun navigationRequiresConsentAndGpsIsOptional() {
        var start:FieldOptions?=null
        var selected:Model?=null
        simulated(ArStatus.READY) { m,ar,_,record,o -> check(ar && !record); start=o; selected=m }
        ui.onNodeWithText("Yönlendirmeyi başlat").performClick()
        ui.onNodeWithText("Gözlemciyle başlat").assertExists()
        check(start==null)
        ui.onNodeWithText("Gözlemciyle başlat").performClick()
        ui.runOnIdle { check(start?.guiding==true && start?.route==null && selected==Model.LIVE)
            check(start!!.run { nearTest && compareDepth && !scanTest && !monocular && runtime==dev.adim.lab.model.RuntimeMode.XNN && feedback.speech && feedback.tones }) }
        ui.onNodeWithText("Hedefe git").performClick()
        ui.onNodeWithText("Rotayı başlat").assertIsNotEnabled()
        ui.onNodeWithText("Konuma izin ver").performScrollTo().assertExists()
        capture("guidance")
        ui.onNodeWithContentDescription("Geri").performClick()
        ui.onNodeWithText("Yön sesini ayarla").performScrollTo().performClick()
        ui.onNodeWithText("İnce ayarlar").assertIsOff()
        ui.onNodeWithText("6 sesle yön testi").performScrollTo().performClick()
        ui.onNodeWithText("Sesi dinle").assertIsEnabled()
        ui.onNodeWithText("Sol").assertIsNotEnabled()
        ui.onNodeWithContentDescription("Geri").performClick()
        ui.onNodeWithText("Yönlendirmeyi başlat").assertExists()
    }

    @Test fun sharedModelWidthAndFeedbackReachFieldAndPersist() {
        ui.onNodeWithText("Ayarlar").performClick()
        ui.onNodeWithText("Türkçe konuşma").performScrollTo().performClick()
        ui.onNodeWithText("Omuz genişliği · 56 cm").performScrollTo().performClick()
        ui.onNodeWithText("Omuz genişliği · 66 cm").performClick()
        ui.onNodeWithText("Hesaplanan genişlik 94 cm").assertExists()
        ui.onNodeWithText("Geliştirici araçları").performScrollTo().performClick()
        ui.onNodeWithText("Saha ayarları").performScrollTo().performClick()
        ui.onNodeWithText("PP · Vistas · SANPO · 9. tur + dikey 10 · 512 × 288").assertExists()
        ui.onNodeWithText("Geçiş genişliği · 94 cm").performScrollTo().assertExists()
        ui.onNodeWithText("Türkçe ses").performScrollTo().assertIsOff()
        check(Preferences.load(ui.activity)==Preferences(Model.PPV,66,speech=false))
    }

    @Test fun singleCameraExperimentKeepsWarningsOff() {
        val o=Preferences().guidance(ui.activity,mono=true)
        check(o.guiding && o.monocular && !o.nearTest && !o.compareDepth)
    }

    @Test fun guidanceScreenShowsTheSameStateAsTheBeeps() {
        val data=androidx.compose.runtime.mutableStateOf(Ui(guiding=true,nearTest=true,depthAt=now(),
            scene=Scene(now(),Alert(Risk.STALE),0f,0)))
        ui.runOnIdle { ui.activity.setContent { MaterialTheme { Surface { Column { GuidancePanel(data.value) {} } } } } }
        ui.onNodeWithText(dev.adim.core.NearGuard.PREPARING).assertExists()
        ui.onNodeWithText("Yön yok").assertDoesNotExist()
        ui.runOnIdle { data.value=data.value.copy(elapsed=6) }
        ui.onNodeWithText("Veri güvenilir değil. Durun ve çevreyi tarayın.").assertExists()
        ui.runOnIdle { data.value=data.value.copy(nearReady=true,near=dev.adim.core.NearState.BLIND) }
        ui.onNodeWithText("Veri güvenilir değil. Durun ve çevreyi tarayın.").assertExists()
        ui.runOnIdle { data.value=data.value.copy(near=dev.adim.core.NearState.NEAR,nearStop=true) }
        ui.onNodeWithText("Dur. Önünde engel var").assertExists()
        ui.onNodeWithText(Risk.STALE.text).assertDoesNotExist()
        ui.runOnIdle { data.value=data.value.copy(near=dev.adim.core.NearState.WATCH,ground=Risk.ROAD) }
        ui.onNodeWithText(Risk.ROAD.text).assertExists()
        ui.runOnIdle { data.value=data.value.copy(near=dev.adim.core.NearState.BLIND) }
        ui.onNodeWithText(Risk.ROAD.text).assertDoesNotExist()
    }

    @Test fun observerCanMarkAReferenceAndDirectionIsRemovedWhenStale() {
        val time=now()
        val scene=Scene(time,Alert(Risk.OBSERVE),.5f,100,guide=Guide(-24,null))
        var event:String?=null
        val data=androidx.compose.runtime.mutableStateOf(Ui(guiding=true,depthAt=time,calibrated=true,scene=scene))
        ui.runOnIdle {
            ui.activity.setContent {
                MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xff57e4bd),background=Color(0xff09161d),
                    surface=Color(0xff11262e),tertiary=Color(0xffffc476))) {
                    Surface { Column { GuidancePanel(data.value) { event=it } } }
                }
            }
        }
        ui.onNodeWithText("Sol · 24°").assertExists()
        ui.onNodeWithText("Geçiş yok").performClick()
        ui.runOnIdle {
            check(event=="blocked")
            data.value=data.value.copy(depthAt=now()-500_000_000L)
        }
        ui.onNodeWithText("Yön yok").assertExists()
        ui.onNodeWithText("Sol · 24°").assertDoesNotExist()
    }

    @Test fun cameraOnlyUsesLiveModelAndCanRecordWithoutAR() {
        val starts=mutableListOf<Pair<Model?,Boolean>>()
        simulated(ArStatus.CAMERA) { m,ar,_,record,o ->
            check(!ar && record==o.quickCapture)
            starts.add(m to record)
        }
        capture("camera")
        ui.onNodeWithText("Canlı kamerayı aç").performClick()
        ui.onNodeWithText("Modelleri karşılaştır").performClick()
        ui.onNodeWithText("Derinliği de kaydet").assertDoesNotExist()
        ui.onNodeWithText("Kaydı başlat").performClick()
        ui.runOnIdle { check(starts==listOf(Model.LIVE to false,null to true)) }
    }

    @Test fun simpleStartShowsBothPathsAndRequiresConsent() {
        var launched=false
        simulated(ArStatus.READY) { _,_,_,_,_-> launched=true }
        ui.onNodeWithText("Yönlendirmeyi başlat").assertIsDisplayed()
        ui.onNodeWithText("Modelleri karşılaştır").assertIsDisplayed()
        ui.onNodeWithText("Tek kameradan derinlik").assertDoesNotExist()
        capture("quick")
        ui.onNodeWithText("Modelleri karşılaştır").performClick()
        ui.onNodeWithText("Derinliği de kaydet").assertIsOn().performClick().assertIsOff()
        ui.onNodeWithText("Vazgeç").performClick()
        ui.onNodeWithText("Kaydı başlat").assertDoesNotExist()
        check(!launched)
    }

    @Test fun historyShowsInterruptedSessionsAndOffersNumericZip() {
        val log=SessionLog(ui.activity,"ARCORE",null,false,{throw it})
        val done=CountDownLatch(1)
        log.finish(Outcome.INCOMPLETE) { if (it) done.countDown() }
        check(done.await(3,TimeUnit.SECONDS))
        ui.onNodeWithText("Sonuçlar").performClick()
        ui.waitUntil(timeoutMillis=3000) { ui.onAllNodesWithText("Yarım kaldı").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Yarım kaldı").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("ZIP kaydet").performScrollTo().assertIsEnabled()
    }

    @Test fun fieldIsAccessibleAndRecordingIsHidden() {
        tools()
        ui.onNodeWithText("Saha ayarları").performScrollTo().performClick()
        ui.onNodeWithText("Engel gözlemi").assertIsDisplayed()
        ui.onNodeWithText("Saha deneyini başlat").assertIsEnabled()
        ui.onNodeWithText("Karşılaştırma kaydı").assertDoesNotExist()
        val out=File("build/reports/field.png")
        out.parentFile?.mkdirs()
        val shot=ui.runOnIdle {
            val view=ui.activity.window.decorView
            Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888).apply { view.draw(Canvas(this)) }
        }
        out.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG,100,it) }
        ui.onNodeWithText("Titreşim").performScrollTo().assertIsOn().performClick().assertIsOff()
        ui.onNodeWithText("Test ekranı").performClick()
        ui.onNodeWithText("Canlı test").assertExists()
    }

    @Test fun startAndSelectModelsWithoutCamera() {
        tools()
        ui.onNodeWithText("Canlı test ve kayıtlar").performScrollTo().performClick()
        ui.onNodeWithText("Testi başlat").assertIsEnabled()
        val out = File("build/reports/preview.png")
        out.parentFile?.mkdirs()
        val shot = ui.runOnIdle {
            val view = ui.activity.window.decorView
            Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888).apply {
                view.draw(Canvas(this))
            }
        }
        out.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG,100,it) }
        ui.onNodeWithText("PP · Vistas").assertExists().performClick()
        ui.onNodeWithText("PP-MobileSeg-Tiny").performClick()
        ui.onNodeWithText("PP-MobileSeg-Tiny").assertExists().performClick()
        ui.onNodeWithText("SwiftNet-R18").performClick()
        ui.onNodeWithText("SANPO · 10. tur · 512 × 288").assertExists()
        ui.onNodeWithText("Karşılaştır").performClick()
        ui.onNodeWithText("Beş modeli karşılaştır").assertIsNotEnabled()
    }
}
