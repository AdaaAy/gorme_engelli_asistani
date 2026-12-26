package dev.adim.lab

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import dev.adim.core.Mask
import dev.adim.core.Model
import dev.adim.lab.capture.Sample
import dev.adim.lab.data.Outcome
import dev.adim.lab.data.sessionHistory
import dev.adim.lab.data.writeReport
import dev.adim.lab.model.Prediction
import dev.adim.lab.model.Predictor
import dev.adim.lab.model.now
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.io.Closeable
import java.io.File
import java.security.MessageDigest
import java.time.Duration

/** Use a synthetic camera and predictor. Exercise real queues, JPEG, lifecycle, timer and logs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OfflineFlowTest {
    // Sahte tahmincinin girdisi; gerçek ağırlıklar veya ONNX çıkarımı kullanılmaz.
    private fun modelBytes(file:String) = "test predictor: $file".toByteArray(Charsets.UTF_8)

    private fun assertFingerprints(activity:ComponentActivity,run:String) {
        val hashes=org.json.JSONObject(File(dev.adim.lab.data.root(activity),"$run/models.json").readText())
        assertEquals(Model.entries.size,hashes.length())
        for (model in Model.entries) {
            val expected=MessageDigest.getInstance("SHA-256").digest(modelBytes(model.asset))
                .joinToString("") { "%02x".format(it.toInt() and 255) }
            assertEquals(expected,hashes.getString(model.name))
        }
    }

    private fun await(lab:Lab,condition:()->Boolean) {
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idle()
            assertNull(lab.ui.value.error,lab.ui.value.error)
            if (condition()) return
            Thread.sleep(10)
        }
        fail("Oturum zamanında sonlanmadı: ${lab.ui.value}")
    }

    private fun scenario(ar:Boolean=true,test:(Lab,ComponentActivity)->Unit) {
        val controller=Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity=controller.get()
        val source:(dev.adim.lab.capture.Sink)->Closeable={sink ->
            val t=now()
            val image=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888)
            sink.frame(Sample(image,t,t,t))
            Closeable {}
        }
        val lab=Lab(activity,depthSource={ check(ar); source(it) },
            rgbSource={ check(!ar); source(it) },predictor={m,_->object:Predictor {
            override val backend="test"
            override val model=m
            override fun run(source:Bitmap)=Prediction(Mask(2,2,ByteArray(4)),1.0,2.0,1.0)
            override fun close() {}
        }},modelAsset={ modelBytes(it).inputStream() })
        try {
            ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
            lab.start(null,ar,false,true,options=FieldOptions(quickCapture=true))
            await(lab) { lab.ui.value.saved==1 }
            test(lab,activity)
            assertFingerprints(activity,checkNotNull(lab.ui.value.written))
        } finally {
            lab.destroy()
            controller.pause().stop().destroy()
        }
    }

    @Test fun thirtySecondsReplaysEveryModelFromSavedPhoto() = scenario { lab,activity ->
        ShadowSystemClock.advanceBy(Duration.ofSeconds(31))
        await(lab) { lab.ui.value.replay && lab.ui.value.written!=null }
        val ui=lab.ui.value
        assertNull(ui.error)
        assertEquals(Model.entries.toSet(),ui.results.map { it.model }.toSet())
        assertEquals(Model.entries.size,ui.step)
        assertEquals(ui.steps,ui.step)
        val runs=sessionHistory(activity)
        assertEquals(2,runs.size)
        assertTrue(runs.all { it.outcome==Outcome.NO_DEPTH })
        assertEquals(runs.single { it.clip!=null }.id,runs.single { it.id==ui.written }.parent)
        val artifact=File("build/reports/test-data/flow.zip")
        artifact.parentFile?.mkdirs()
        writeReport(activity,checkNotNull(ui.written),artifact.outputStream())
    }

    @Test fun rgbOnlyComparisonUsesNoDepthAndSavesEveryModel() = scenario(ar=false) { lab,activity ->
        ShadowSystemClock.advanceBy(Duration.ofSeconds(31))
        await(lab) { lab.ui.value.replay && lab.ui.value.written!=null }
        val ui=lab.ui.value
        assertNull(ui.error)
        assertTrue(ui.rgbOnly)
        assertEquals(Model.entries.size,ui.results.size)
        assertEquals(Model.entries.size,ui.step)
        val runs=sessionHistory(activity)
        assertEquals(2,runs.size)
        assertTrue(runs.all { it.outcome==Outcome.SAVED })
        val meta=org.json.JSONObject(File(dev.adim.lab.data.root(activity),ui.written+"/meta.json").readText())
        assertEquals(BuildConfig.VERSION_NAME,meta.getString("app"))
        assertTrue(meta.getBoolean("rgbOnly"))
        assertEquals(Model.entries.size,meta.getJSONArray("comparisonModels").length())
        assertTrue(dev.adim.lab.data.clips(activity).single().rgbOnly)
    }

    @Test fun walkTrialLogsRouteScanAndTruthWithoutSpeakingADirection() {
        val controller=Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity=controller.get()
        var sink:dev.adim.lab.capture.Sink?=null
        val lab=Lab(activity,depthSource={ sink=it; Closeable {} },predictor={m,_->object:Predictor {
            override val backend="test"
            override val model=m
            override fun run(source:Bitmap)=Prediction(Mask(2,2,ByteArray(4)),1.0,2.0,1.0)
            override fun close() {}
        }})
        try {
            val route=dev.adim.core.FootRoute(listOf(dev.adim.core.Geo(38.0,27.0),dev.adim.core.Geo(38.001,27.0)))
            lab.start(Model.INITIAL,true,false,false,options=FieldOptions(route=route,compareDepth=true,previewAR=true,nearTest=true,scanTest=true))
            await(lab) { sink!=null }
            val s=sink!!
            assertTrue(s.depthTest && s.nearTest && s.scanTest)
            s.tracking(true,"test")
            val view=dev.adim.core.View(floatArrayOf(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,0f,1.3f,0f,1f),1)
            // Without a GPS permission the route state must be reported, not crash the warning loop.
            await(lab) { lab.ui.value.route?.state==dev.adim.core.RouteState.DENIED }
            repeat(12) { i ->
                s.near(true,i+1L,i+1L,dev.adim.core.NearView(1f,.6f,.7f,4))
                ShadowSystemClock.advanceBy(Duration.ofMillis(33))
            }
            await(lab) { lab.ui.value.near==dev.adim.core.NearState.NEAR }
            s.scan(dev.adim.core.Cloud(1_000_000L,view,emptyList(),0f),false)
            assertNotNull(lab.ui.value.scan)
            assertTrue(lab.ui.value.scan!!.open.isEmpty())
            lab.mark("truth:LEFT+RIGHT")
            lab.mark("truth:../x")
            lab.stop()
            await(lab) { lab.ui.value.written!=null }
            assertNull(lab.ui.value.error)
            val dir=File(dev.adim.lab.data.root(activity),lab.ui.value.written!!)
            val events=File(dir,"events.csv").readLines()
            assertEquals(1,events.count { "truth_" in it })
            assertTrue(events.any { it.endsWith("truth_LEFT+RIGHT_shown_NONE") })
            assertTrue(File(dir,"walk.csv").readLines().any { "DENIED" in it })
            assertEquals(2,File(dir,"scan.csv").readLines().size)
            assertEquals(1,File(dir,"scan").listFiles()!!.size)
            val out=java.io.ByteArrayOutputStream()
            writeReport(activity,dir.name,out)
            java.util.zip.ZipInputStream(out.toByteArray().inputStream()).use { zip ->
                assertTrue(generateSequence { zip.nextEntry }.none { "/scan/" in it.name })
            }
            assertTrue(org.json.JSONObject(File(dir,"meta.json").readText()).getBoolean("scanTest"))
        } finally {
            lab.destroy()
            controller.pause().stop().destroy()
        }
    }

    @Test fun mainGuidanceBeepsStopsAndNamesMissingDepthWithoutAScan() {
        val controller=Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity=controller.get()
        var sink:dev.adim.lab.capture.Sink?=null
        val lab=Lab(activity,depthSource={ sink=it; Closeable {} },predictor={m,_->object:Predictor {
            override val backend="test"
            override val model=m
            override fun run(source:Bitmap)=Prediction(Mask(2,2,ByteArray(4)),1.0,2.0,1.0)
            override fun close() {}
        }})
        try {
            lab.start(Model.YOLO,true,false,false,options=Preferences(Model.YOLO).guidance(activity))
            await(lab) { sink!=null }
            val s=sink!!
            assertTrue(s.nearTest && s.compareDepth && s.depthTest && !s.scanTest && !s.monocular)
            s.tracking(true,"test")
            fun feed(near:Float,stop:Float,n:Int=12) = repeat(n) { i ->
                s.near(false,i+1L,i+1L,dev.adim.core.NearView(.3f,near,near,4,true,stop,1.2f))
                s.near(true,i+1L,i+1L,dev.adim.core.NearView(1f,near,near,4,true,stop,1.2f))
                ShadowSystemClock.advanceBy(Duration.ofMillis(33))
            }
            feed(.6f,0f)
            await(lab) { lab.ui.value.near==dev.adim.core.NearState.NEAR }
            assertFalse(lab.ui.value.nearStop)
            feed(.6f,.6f)
            await(lab) { lab.ui.value.nearStop }
            // The surface model runs next to the beeps.
            await(lab) { lab.ui.value.engine=="test" }
            // Depth stops: never silent, never "clear".
            ShadowSystemClock.advanceBy(Duration.ofSeconds(4))
            await(lab) { lab.ui.value.near==dev.adim.core.NearState.BLIND }
            assertNull(lab.ui.value.scan)
            lab.stop()
            await(lab) { lab.ui.value.written!=null }
            assertNull(lab.ui.value.error)
            val dir=File(dev.adim.lab.data.root(activity),lab.ui.value.written!!)
            assertEquals("YOLO",org.json.JSONObject(File(dir,"meta.json").readText()).getString("liveModel"))
            val events=File(dir,"events.csv").readLines()
            for(e in listOf("near_NEAR","halt_ON","near_BLIND")) assertTrue(e,events.any { it.endsWith(",$e") })
            assertTrue(File(dir,"signals.csv").readLines().any { "tick_" in it })
            assertFalse(File(dir,"scan.csv").exists())
            val meta=org.json.JSONObject(File(dir,"meta.json").readText())
            assertTrue(meta.getBoolean("guiding") && meta.getBoolean("nearTest"))
            assertFalse(meta.getBoolean("scanTest") || meta.getBoolean("avoidanceDirections"))
            assertEquals("Yönlendirme",sessionHistory(activity).single().title)
        } finally {
            lab.destroy()
            controller.pause().stop().destroy()
        }
    }

    /** Runs the main guidance, ends it with [end] and returns the lines of the signal log. */
    private fun ended(end:(Lab,dev.adim.lab.capture.Sink,File)->Unit):List<String> {
        val controller=Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity=controller.get()
        val vibrator=activity.getSystemService(android.os.VibratorManager::class.java).defaultVibrator
        shadowOf(vibrator).setHasVibrator(true)
        var sink:dev.adim.lab.capture.Sink?=null
        val lab=Lab(activity,depthSource={ sink=it; Closeable {} },predictor={m,_->object:Predictor {
            override val backend="test"
            override val model=m
            override fun run(source:Bitmap)=Prediction(Mask(2,2,ByteArray(4)),1.0,2.0,1.0)
            override fun close() {}
        }})
        try {
            lab.start(Model.INITIAL,true,false,false,options=Preferences().guidance(activity))
            await(lab) { sink!=null }
            sink!!.tracking(true,"test")
            val dir=dev.adim.lab.data.root(activity).listFiles()!!.single()
            end(lab,sink!!,dir)
            repeat(500) {
                shadowOf(Looper.getMainLooper()).idle()
                if(!lab.ui.value.running && !lab.ui.value.saving) return@repeat
                Thread.sleep(10)
            }
            assertFalse(lab.ui.value.running || lab.ui.value.saving)
            // The voice, tone and wake lock are let go even if the sentence never reports its end.
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(8))
            val lock=org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock()
            assertFalse(lock?.isHeld ?: false)
            return File(dir,"signals.csv").readLines()
        } finally {
            org.robolectric.shadows.ShadowPowerManager.clearWakeLocks()
            lab.destroy()
            controller.pause().stop().destroy()
        }
    }
    private fun heard(rows:List<String>)=rows.any { "end_vibrate_request" in it } && rows.any { "end_tone_" in it }

    @Test fun leavingTheAppOrTurningTheScreenOffIsAnnounced() = assertTrue(heard(ended { lab,_,_ -> lab.pause() }))
    @Test fun aCameraErrorIsAnnounced() = assertTrue(heard(ended { _,s,_ -> s.fail(IllegalStateException("camera")) }))
    /** The scan folder cannot be made, as on full storage. The announcement does not need the log. */
    @Test fun aFailedRecordIsAnnounced() {
        val before=org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock()
        var held:Any?=null
        ended { lab,s,dir ->
            File(dir,"scan").deleteRecursively()
            File(dir,"scan").writeText("x")
            s.scan(dev.adim.core.Cloud(1L,dev.adim.core.View(floatArrayOf(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,0f,1.3f,0f,1f),1),emptyList(),0f),false)
            repeat(300) { shadowOf(Looper.getMainLooper()).idle(); if(lab.ui.value.running) Thread.sleep(10) }
            held=org.robolectric.shadows.ShadowPowerManager.getLatestWakeLock()
        }
        assertNull(before); assertNotNull(held)
    }
    @Test fun theStopButtonStaysQuiet() = assertTrue(ended { lab,_,_ -> lab.stop() }.none { ",end_" in it })

    @Test fun depthComparisonKeepsWarningAndRecordsPlacesFromTheStart() {
        val controller=Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity=controller.get()
        var sink:dev.adim.lab.capture.Sink?=null
        val lab=Lab(activity,depthSource={ sink=it; Closeable {} })
        try {
            lab.start(null,true,false,false,options=FieldOptions(compareDepth=true,previewAR=true,nearTest=true,pairDepth=true))
            await(lab) { sink!=null }
            val s=sink!!
            assertTrue(s.pairDepth && s.nearTest && !s.scanTest && !s.monocular)
            s.tracking(true,"test")
            val view=dev.adim.core.View(floatArrayOf(1f,0f,0f,0f,0f,1f,0f,0f,0f,0f,1f,0f,0f,1.3f,0f,1f),1)
            s.scan(dev.adim.core.Cloud(1_000_000L,view,emptyList(),0f),false)
            fun feed(stop:Float) = repeat(12) { i ->
                s.near(true,i+1L,i+1L,dev.adim.core.NearView(1f,.6f,.7f,4,true,stop,1.2f))
                ShadowSystemClock.advanceBy(Duration.ofMillis(33))
            }
            feed(0f)
            await(lab) { lab.ui.value.near==dev.adim.core.NearState.NEAR }
            assertFalse(lab.ui.value.nearStop)
            feed(.6f)
            await(lab) { lab.ui.value.nearStop }
            lab.mark("at:TABLE_150")
            lab.mark("at:../x")
            lab.stop()
            await(lab) { lab.ui.value.written!=null }
            assertNull(lab.ui.value.error)
            val dir=File(dev.adim.lab.data.root(activity),lab.ui.value.written!!)
            val events=File(dir,"events.csv").readLines()
            assertEquals(1,events.count { ",at_" in it })
            assertTrue(events.any { it.endsWith(",halt_ON") })
            assertTrue(lab.ui.value.nearReady)
            assertEquals(1,File(dir,"scan").listFiles()!!.size)
            assertTrue(File(dir,"pair.csv").readLines().first().startsWith("time_ns,frame_ns,model"))
        } finally {
            lab.destroy()
            controller.pause().stop().destroy()
        }
    }

    @Test fun backgroundStopsRecordingAndPreservesPartialClip() = scenario { lab,activity ->
        lab.pause()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(31))
        await(lab) { lab.ui.value.written!=null }
        assertFalse(lab.ui.value.replay)
        val run=sessionHistory(activity).single()
        assertEquals(Outcome.INCOMPLETE,run.outcome)
        assertEquals(1,run.clip!!.frames.size)
        lab.resume()
        lab.start(null,false,false,false,run.clip)
        await(lab) { lab.ui.value.replay && lab.ui.value.written!=null }
        assertEquals(Model.entries.size,lab.ui.value.results.size)
    }
}
