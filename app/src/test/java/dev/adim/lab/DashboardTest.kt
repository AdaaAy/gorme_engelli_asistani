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
    /** Most tests start after the introduction was accepted. */
    @get:Rule(order=0) val accepted=object:org.junit.rules.ExternalResource() {
        override fun before()=Preferences(welcomed=true).save(androidx.test.core.app.ApplicationProvider.getApplicationContext())
    }
    @get:Rule(order=1) val ui = createAndroidComposeRule<MainActivity>()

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

    private fun simulated(ar:ArStatus,prefs:Preferences=Preferences(welcomed=true),state:Ui=Ui(),saved:(Preferences)->Unit={},live:StartLive={_,_,_,_,_->}) {
        ui.runOnIdle {
            val lab=Lab(ui.activity)
            ui.activity.setContent {
                AdimTheme {
                    val p=androidx.compose.runtime.remember(prefs) { androidx.compose.runtime.mutableStateOf(prefs) }
                    QuickStart(lab,state,live,p.value,{p.value=it; saved(it)},ar) {}
                }
            }
        }
        ui.waitForIdle()
    }

    @Test fun optionalResearchModesStartDisabledAndTuningRequiresCalibration() {
        dev.adim.lab.feedback.storeProfile(ui.activity,SoundProfile())
        tools()
        ui.onNodeWithText("Kişisel ses deneyi").assertDoesNotExist()
        ui.onNodeWithText("İşlem deneyleri").performScrollTo().performClick()
        ui.onNodeWithText("Zemin: PP Vistas · Nesne: YOLO26n").assertExists()
        ui.onNodeWithText("Tek kameradan derinlik").performScrollTo().assertIsOff().performClick()
        if(ui.activity.assets.list("models")?.contains("outdoor-238.onnx")==true)
            ui.onNodeWithText("Dış mekân · 238 × 238").performScrollTo().assertExists()
        ui.onNodeWithText("CPU · 4 iş parçacığı").assertExists()
        capture("experiments")
        ui.onNodeWithContentDescription("Geri").performClick()
        dev.adim.lab.feedback.storeProfile(ui.activity,SoundProfile(calibrated=true))
        ui.onNodeWithContentDescription("Geri").performClick()
        ui.onNodeWithText("Geliştirici araçları").performScrollTo().performClick()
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
        ui.onNodeWithText("1 insan · 1 araba").assertIsDisplayed()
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
    @Test fun retiredModelsFallBackToLiveWithoutResettingOtherPreferences() {
        val settings=ui.activity.getSharedPreferences("navigation",0)
        for (id in listOf("PP","SWIFT")) {
            settings.edit().putString("model",id).putBoolean("smallSwift",true).putBoolean("speech",false).commit()
            val prefs=Preferences.load(ui.activity)
            check(prefs.model==Model.PPV && !prefs.speech)
            prefs.save(ui.activity)
            check(!settings.contains("smallSwift"))
        }
    }
    @Test fun researchModelNeverReachesLiveScreens() {
        val starts=mutableListOf<Pair<Model?,FieldOptions>>()
        simulated(ArStatus.READY) { m,_,_,_,o -> starts.add(m to o) }
        tools()
        ui.onNodeWithText("PP · Vistas").performScrollTo().performClick()
        ui.onNodeWithText("PIDNet-S · Vistas 57").performClick()
        ui.onNodeWithText("Saha testini başlat").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Geri").performClick()
        ui.onNodeWithContentDescription("Geri").performClick()
        ui.onNodeWithText("Yürü").performClick()
        ui.runOnIdle { check(starts.map { it.first }==listOf(Model.LIVE,Model.LIVE)) }
    }
    /** Nothing can start before the limits were accepted. Later one tap is enough. */
    @Test fun firstLaunchAsksOnceAndThenOneTapStarts() {
        var start:FieldOptions?=null; var selected:Model?=null; var stored:Preferences?=null
        simulated(ArStatus.READY,Preferences(),saved={ stored=it }) { m,ar,_,record,o -> check(ar && !record); start=o; selected=m }
        ui.onNodeWithText("Yürü").assertDoesNotExist()
        for((i,title) in listOf("Telefonu göğsünde tut","İki sesi tanı","Sessizlik güven değildir").withIndex()) {
            ui.onNodeWithText(title).assertExists()
            capture("welcome$i")
            ui.onNodeWithText("Devam").performClick()
        }
        ui.onNodeWithText("gören biri yanındayken",substring=true).assertExists()
        ui.onNodeWithText("Kaldırım maskesi geçiş izni değildir",substring=true).assertExists()
        capture("welcome3")
        check(stored==null)
        ui.onNodeWithText("Anladım, kabul ediyorum").performClick()
        ui.runOnIdle { check(stored?.welcomed==true && start==null) }
        ui.onNodeWithText("Sessizlik, yolun boş olduğunu göstermez",substring=true).assertExists()
        capture("home")
        ui.onNodeWithText("Yürü").performClick()
        ui.runOnIdle { check(start?.guiding==true && start?.route==null && selected==Model.LIVE)
            check(start!!.run { nearTest && compareDepth && !scanTest && !monocular && runtime==dev.adim.lab.model.RuntimeMode.XNN && feedback.speech && feedback.tones }) }
        ui.onNodeWithText("Hedefe git").performClick()
        ui.onNodeWithText("Konuma izin ver").assertExists()
        ui.onNodeWithText("GPX",substring=true).assertDoesNotExist()
        capture("route")
        ui.onNodeWithContentDescription("Geri").performClick()
        ui.onNodeWithText("Ayarlar").performClick()
        capture("settings")
        ui.onNodeWithText("Sesler ve tutuş").performScrollTo().performClick()
        repeat(3) { ui.onNodeWithText("Devam").performClick() }
        ui.onNodeWithText("Kapat").performClick()
        ui.onNodeWithText("Omuz genişliği").assertExists()
    }
    @Test fun soundTestStaysReachable() {
        tools()
        ui.onNodeWithText("Yön sesini ayarla").performScrollTo().performClick()
        ui.onNodeWithText("İnce ayarlar").assertIsOff()
        ui.onNodeWithText("6 sesle yön testi").performScrollTo().performClick()
        ui.onNodeWithText("Sesi dinle").assertIsEnabled()
        ui.onNodeWithText("Sol").assertIsNotEnabled()
    }
    @Test fun theScreenShowsTheStateOfTheSound() {
        fun at(near:NearState?,change:Ui.()->Ui={this})=Ui(guiding=true,nearTest=true,nearReady=true,near=near).change()
        check(face(at(null) { copy(nearReady=false) })==Face.PREPARING)
        check(face(at(null) { copy(nearReady=false,elapsed=6) })==Face.BLIND)
        check(face(at(NearState.BLIND))==Face.BLIND && face(at(NearState.WATCH))==Face.MEASURING)
        check(face(at(NearState.NEAR))==Face.NEAR && face(at(NearState.NEAR) { copy(nearStop=true) })==Face.STOP)
        // A lost picture must never look like an ordinary walk, and a warning hides every other sentence.
        check(note(at(NearState.BLIND) { copy(ground=Risk.ROAD,loss=Loss.DARK) })==Note(R.string.dark_blind))
        check(note(at(NearState.NEAR) { copy(ground=Risk.ROAD) })==Note(R.string.note_near))
        check(note(at(NearState.WATCH) { copy(ground=Risk.ROAD,quiet=true,loss=Loss.DARK) })==Note(text=Risk.ROAD.text))
        check(note(at(NearState.WATCH) { copy(loss=Loss.STOPPED,quiet=true) })==Note(R.string.surface_stopped))
        check(note(at(NearState.WATCH) { copy(quiet=true) })==Note(R.string.low_volume_note))
        check(note(at(NearState.WATCH))==null)
        check(closeness(null)==0f && closeness(NearGuard.pace(1.5f))==0f && closeness(NearGuard.pace(.6f))==1f && closeness(NearGuard.pace(1f)) in .4f.. .7f)
        // Every state differs by word, and calm and alarm also by shape.
        check(Face.entries.map { ui.activity.getString(it.word) }.toSet().size==Face.entries.size)
        check(Face.MEASURING.pattern !in listOf(Face.NEAR.pattern,Face.STOP.pattern,Face.BLIND.pattern))
        check(Face.entries.none { f -> ui.activity.getString(f.word).lowercase().let { "açık" in it || "temiz" in it || "boş" in it } })
    }
    private fun walk(name:String) {
        val state=androidx.compose.runtime.mutableStateOf(Ui(running=true,guiding=true,nearTest=true))
        var ended=0
        ui.runOnIdle { ui.activity.setContent { AdimTheme { Roomy { WalkScreen(state.value) { ended++ } } } } }
        fun show(tag:String,word:String,u:Ui) { ui.runOnIdle { state.value=u }; ui.onNodeWithText(word,substring=true).assertExists(); capture("$name-$tag") }
        val base=Ui(running=true,guiding=true,nearTest=true,nearReady=true,near=NearState.WATCH)
        show("bekle","Bekle",state.value)
        show("olcum","Ölçüyorum",base)
        show("zemin","Ölçüyorum",base.copy(ground=Risk.ROAD))
        show("yakin","Engel yakın",base.copy(near=NearState.NEAR,nearPace=300))
        show("dur","Dur",base.copy(near=NearState.NEAR,nearStop=true))
        show("kor","Göremiyorum",base.copy(near=NearState.BLIND,loss=Loss.DARK))
        // One touch on the edge must not end the warnings.
        ui.onNodeWithText("Bitir").performClick()
        ui.runOnIdle { check(ended==0) }
        capture("$name-bitir")
        ui.onNodeWithText("Bitirmek için bir daha dokun").performClick()
        ui.runOnIdle { check(ended==1) }
        ui.runOnIdle { ui.activity.setContent { AdimTheme { Roomy { EndScreen(Ui(guiding=true),{},{}) } } } }
        ui.onNodeWithText("Yürüyüş bitti").assertExists(); ui.onNodeWithText("Yeniden yürü").assertIsEnabled()
        capture("$name-bitti")
        ui.runOnIdle { ui.activity.setContent { AdimTheme { EndScreen(Ui(guiding=true,cut=true,saving=true),{},{}) } } }
        ui.onNodeWithText("Uyarılar durdu").assertExists(); ui.onNodeWithText("Yeniden yürü").assertIsNotEnabled()
    }
    @Test fun touchingTheWalkingScreenAsksWhatIsAround() {
        val base=Ui(running=true,guiding=true,nearTest=true,nearReady=true,near=NearState.WATCH)
        val state=androidx.compose.runtime.mutableStateOf(base.copy(names=true,named="Hemen önünde insan var"))
        var asked=0; var ended=0
        ui.runOnIdle { ui.activity.setContent { AdimTheme { Roomy { WalkScreen(state.value,{ asked++ }) { ended++ } } } } }
        ui.onNodeWithText("Hemen önünde insan var",substring=true).assertExists().performClick()
        ui.runOnIdle { check(asked==1 && ended==0) }
        capture("telefon-nesne")
        // Names never replace a warning, and without the object model the area is not a button.
        check(note(state.value.copy(ground=Risk.ROAD))==Note(text=Risk.ROAD.text))
        check(note(state.value.copy(near=NearState.NEAR))==Note(R.string.note_near))
        ui.runOnIdle { state.value=base }
        ui.onNodeWithText("Ölçüyorum",substring=true).assertHasNoClickAction()
    }
    @Test fun theStageShowsPictureBoxesAndTheSameWarnings() {
        val image=Bitmap.createBitmap(480,640,Bitmap.Config.ARGB_8888).apply { eraseColor(0xff6b7a80.toInt()) }
        fun spot(t:Thing,m:Float?,b:Found)=Spot(1,t,Where.AHEAD,m,2f,true,false,b)
        val spots=listOf(spot(Thing.PERSON,1.8f,Found(Thing.PERSON,.9f,.3f,.2f,.6f,.9f)),spot(Thing.CHAIR,null,Found(Thing.CHAIR,.8f,.7f,.5f,.95f,.85f)))
        check(tag(spots[0])=="insan · 1,8 m" && tag(spots[1])=="sandalye")
        val base=Ui(running=true,guiding=true,nearTest=true,nearReady=true,near=NearState.WATCH,stage=true,names=true,liveFrame=image,spots=spots,named="Dikkat, önünde insan var")
        val state=androidx.compose.runtime.mutableStateOf(base)
        var ended=0
        ui.runOnIdle { ui.activity.setContent { AdimTheme { Roomy { StageScreen(state.value) { ended++ } } } } }
        ui.onNodeWithText("Dikkat, önünde insan var").assertExists(); capture("telefon-kamerali")
        ui.runOnIdle { state.value=base.copy(near=NearState.NEAR,nearStop=true) }
        ui.onNodeWithText("Dur").assertExists(); capture("telefon-kamerali-dur")
        ui.runOnIdle { state.value=base.copy(liveFrame=null,near=NearState.BLIND) }
        ui.onNodeWithText("Göremiyorum").assertExists(); ui.onNodeWithText("Kamera açılıyor…").assertExists()
        ui.onNodeWithText("Bitir").performClick(); ui.runOnIdle { check(ended==0) }
        ui.onNodeWithText("Bitirmek için bir daha dokun").performClick(); ui.runOnIdle { check(ended==1) }
    }
    /** Pictures without a lens are skipped, one model run at a time, and a failure is reported once. */
    @Test fun namesRunBesideTheWalkAndFailAlone() {
        val v=View(floatArrayOf(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,0f,1.3f,0f,1f),1)
        val lens=Lens(v,Calibration(50f,50f,24f,32f),48,64,0)
        val image=Bitmap.createBitmap(48,64,Bitmap.Config.ARGB_8888)
        fun frame(t:Long,l:Lens?)=dev.adim.lab.capture.Sample(image,t,t,t,l,t)
        var broken=false; val runs=java.util.concurrent.atomic.AtomicInteger(); val errors=java.util.concurrent.atomic.AtomicInteger()
        val freed=CountDownLatch(1); val got=java.util.concurrent.LinkedBlockingQueue<Long>()
        val n=dev.adim.lab.model.Namer({ object:dev.adim.lab.model.Finder {
            override fun find(source:Bitmap):List<Found> { runs.incrementAndGet(); check(!broken); return emptyList() }
            override fun close() { freed.countDown() } } },{ _,_,f,_ -> got+=f; false },{ errors.incrementAndGet() })
        n.offer(frame(1,null),0); n.offer(frame(2,lens),3)
        val t=dev.adim.lab.model.now()
        n.offer(frame(t,lens),0)
        check(got.poll(5,TimeUnit.SECONDS)==t)
        Thread.sleep(50)
        n.offer(frame(t+1,lens),0)
        broken=true
        val later=t+60_000_000_000L
        n.offer(frame(later,lens),0); Thread.sleep(200); n.offer(frame(2*later,lens),0); Thread.sleep(50)
        check(runs.get()==2) { runs.get() }
        check(errors.get()==1)
        n.close(); check(freed.await(5,TimeUnit.SECONDS))
    }
    @Test fun walkingScreensOnAPhone()=walk("telefon")
    @Test @Config(qualifiers="w800dp-h1280dp-hdpi") fun walkingScreensOnATablet() { walk("tablet"); simulated(ArStatus.READY); capture("tablet-ana"); ui.onNodeWithText("Ayarlar").performClick(); capture("tablet-ayar") }
    @Test @Config(fontScale=2f) fun walkingScreensWithTheLargestFont() {
        walk("buyuk")
        simulated(ArStatus.READY); capture("buyuk-ana")
        ui.onNodeWithText("Ayarlar").performScrollTo().performClick()
        ui.onNodeWithText("Geliştirici araçları").performScrollTo().assertIsDisplayed()
        capture("buyuk-ayar")
    }
    @Test fun observerSettingBringsTheMarksBack() {
        simulated(ArStatus.READY,Preferences(welcomed=true,observer=true),Ui(running=true,guiding=true,nearTest=true,nearReady=true,near=NearState.WATCH))
        ui.onNodeWithText("Geçiş yok").performScrollTo().assertExists()
        ui.onNodeWithText("Durdur ve kaydet").assertExists()
        simulated(ArStatus.READY,state=Ui(running=true,guiding=true,nearTest=true,nearReady=true,near=NearState.WATCH))
        ui.onNodeWithText("Geçiş yok").assertDoesNotExist()
        ui.onNodeWithText("Ölçüyorum").assertExists()
    }

    @Test fun sharedModelWidthAndFeedbackReachFieldAndPersist() {
        ui.onNodeWithText("Ayarlar").performClick()
        ui.onNodeWithText("Türkçe konuşma").performScrollTo().performClick()
        ui.onNodeWithContentDescription("56 santimetre").performScrollTo().assertIsSelected()
        ui.onNodeWithContentDescription("66 santimetre").performClick().assertIsSelected()
        ui.onNodeWithText("Geliştirici araçları").performScrollTo().performClick()
        ui.onNodeWithText("Saha ayarları").performScrollTo().performClick()
        ui.onNodeWithText("PP · Vistas · SANPO · 9. tur + dikey 10 · 512 × 288").assertExists()
        ui.onNodeWithText("Geçiş genişliği · 94 cm").performScrollTo().assertExists()
        ui.onNodeWithText("Türkçe ses").performScrollTo().assertIsOff()
        check(Preferences.load(ui.activity)==Preferences(Model.PPV,66,speech=false,welcomed=true))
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
        ui.onNodeWithText("Bekle. Telefonu yavaşça yana kaydır.").assertExists()
        ui.runOnIdle { data.value=data.value.copy(nearReady=true,near=dev.adim.core.NearState.BLIND) }
        ui.onNodeWithText("Bekle. Telefonu yavaşça yana kaydır.").assertExists()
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
        // Without depth there are no warnings, so walking is not offered at all.
        ui.onNodeWithText("Bu telefonda engel uyarısı çalışmaz").assertExists()
        ui.onNodeWithText("Yürü").assertDoesNotExist()
        ui.onNodeWithText("Hedefe git").assertDoesNotExist()
        tools()
        ui.onNodeWithText("Canlı kamerayı aç").performScrollTo().performClick()
        ui.onNodeWithText("Modelleri karşılaştır").performScrollTo().performClick()
        ui.onNodeWithText("Derinliği de kaydet").assertDoesNotExist()
        ui.onNodeWithText("Kaydı başlat").performClick()
        ui.runOnIdle { check(starts==listOf(Model.LIVE to false,null to true)) }
    }

    @Test fun comparisonLivesInTheToolsAndRequiresConsent() {
        var launched=false
        simulated(ArStatus.READY) { _,_,_,_,_-> launched=true }
        ui.onNodeWithText("Yürü").assertIsDisplayed()
        ui.onNodeWithText("Modelleri karşılaştır").assertDoesNotExist()
        ui.onNodeWithText("PP",substring=true).assertDoesNotExist()
        tools()
        ui.onNodeWithText("Modelleri karşılaştır").performScrollTo().performClick()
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
        tools()
        ui.onNodeWithText("Sonuçlar").performScrollTo().performClick()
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
        ui.onNodeWithText("PP-MobileSeg-Tiny").assertDoesNotExist()
        ui.onNodeWithText("SwiftNet-R18").assertDoesNotExist()
        ui.onNodeWithText("YOLO26n-sem").performClick()
        ui.onNodeWithText("YOLO26n-sem").assertExists().performClick()
        ui.onNodeWithText("PIDNet-S · Vistas 57").performClick()
        ui.onNodeWithText("SANPO · 5. tur · 512 × 288").assertExists()
        ui.onNodeWithText("Karşılaştır").performClick()
        ui.onNodeWithText("Üç modeli karşılaştır").assertIsNotEnabled()
    }
}
