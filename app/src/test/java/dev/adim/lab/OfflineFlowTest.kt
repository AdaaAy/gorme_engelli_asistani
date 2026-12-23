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
import java.time.Duration

/** Use a synthetic camera and predictor. Exercise real queues, JPEG, lifecycle, timer and logs. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OfflineFlowTest {
    private fun await(condition:()->Boolean) {
        repeat(500) {
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
            Thread.sleep(10)
        }
        fail("Oturum zamanında sonlanmadı")
    }

    private fun scenario(test:(Lab,ComponentActivity)->Unit) {
        val controller=Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity=controller.get()
        val lab=Lab(activity,depthSource={sink ->
            val t=now()
            val image=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888)
            sink.frame(Sample(image,t,t,t))
            Closeable {}
        },predictor={m,_->object:Predictor {
            override val backend="test"
            override val model=m
            override fun run(source:Bitmap)=Prediction(Mask(2,2,ByteArray(4)),1.0,2.0,1.0)
            override fun close() {}
        }})
        try {
            ShadowSystemClock.advanceBy(Duration.ofSeconds(1))
            lab.start(null,true,false,true,options=FieldOptions(quickCapture=true))
            await { lab.ui.value.saved==1 }
            test(lab,activity)
        } finally {
            lab.destroy()
            controller.pause().stop().destroy()
        }
    }

    @Test fun thirtySecondsReplaysThreeModelsFromSavedPhoto() = scenario { lab,activity ->
        ShadowSystemClock.advanceBy(Duration.ofSeconds(31))
        await { lab.ui.value.replay && lab.ui.value.written!=null }
        val ui=lab.ui.value
        assertNull(ui.error)
        assertEquals(Model.entries.toSet(),ui.results.map { it.model }.toSet())
        assertEquals(3,ui.step)
        val runs=sessionHistory(activity)
        assertEquals(2,runs.size)
        assertTrue(runs.all { it.outcome==Outcome.NO_DEPTH })
        assertEquals(runs.single { it.clip!=null }.id,runs.single { it.id==ui.written }.parent)
        val artifact=File("build/reports/test-data/flow.zip")
        artifact.parentFile?.mkdirs()
        writeReport(activity,checkNotNull(ui.written),artifact.outputStream())
    }

    @Test fun backgroundStopsRecordingAndPreservesPartialClip() = scenario { lab,activity ->
        lab.pause()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(31))
        await { lab.ui.value.written!=null }
        assertFalse(lab.ui.value.replay)
        val run=sessionHistory(activity).single()
        assertEquals(Outcome.INCOMPLETE,run.outcome)
        assertEquals(1,run.clip!!.frames.size)
        lab.resume()
        lab.start(null,false,false,false,run.clip)
        await { lab.ui.value.replay && lab.ui.value.written!=null }
        assertEquals(3,lab.ui.value.results.size)
    }
}
