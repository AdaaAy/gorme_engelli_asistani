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

    @Test fun thirtySecondsReplaysFourModelsFromSavedPhoto() = scenario { lab,activity ->
        ShadowSystemClock.advanceBy(Duration.ofSeconds(31))
        await(lab) { lab.ui.value.replay && lab.ui.value.written!=null }
        val ui=lab.ui.value
        assertNull(ui.error)
        assertEquals(Model.entries.toSet(),ui.results.map { it.model }.toSet())
        assertEquals(4,ui.step)
        assertEquals(ui.steps,ui.step)
        val runs=sessionHistory(activity)
        assertEquals(2,runs.size)
        assertTrue(runs.all { it.outcome==Outcome.NO_DEPTH })
        assertEquals(runs.single { it.clip!=null }.id,runs.single { it.id==ui.written }.parent)
        val artifact=File("build/reports/test-data/flow.zip")
        artifact.parentFile?.mkdirs()
        writeReport(activity,checkNotNull(ui.written),artifact.outputStream())
    }

    @Test fun rgbOnlyComparisonUsesNoDepthAndSavesAllFour() = scenario(ar=false) { lab,activity ->
        ShadowSystemClock.advanceBy(Duration.ofSeconds(31))
        await(lab) { lab.ui.value.replay && lab.ui.value.written!=null }
        val ui=lab.ui.value
        assertNull(ui.error)
        assertTrue(ui.rgbOnly)
        assertEquals(4,ui.results.size)
        assertEquals(4,ui.step)
        val runs=sessionHistory(activity)
        assertEquals(2,runs.size)
        assertTrue(runs.all { it.outcome==Outcome.SAVED })
        val meta=org.json.JSONObject(File(dev.adim.lab.data.root(activity),ui.written+"/meta.json").readText())
        assertEquals(BuildConfig.VERSION_NAME,meta.getString("app"))
        assertTrue(meta.getBoolean("rgbOnly"))
        assertEquals(4,meta.getJSONArray("comparisonModels").length())
        assertTrue(dev.adim.lab.data.clips(activity).single().rgbOnly)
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
        assertEquals(4,lab.ui.value.results.size)
    }
}
