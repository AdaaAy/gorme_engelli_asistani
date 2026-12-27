package dev.adim.lab

import android.Manifest
import android.util.Log
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.adim.core.Model
import dev.adim.lab.data.root
import dev.adim.lab.feedback.Feedback
import dev.adim.lab.model.now
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Gerçek kamera/ORT/arayüz ölçümü; doğruluk etiketi veya fiziksel mesafe referansı değildir. */
@RunWith(AndroidJUnit4::class)
class PedestrianDeviceTest {
    private fun measure(model:Model,ar:Boolean) {
        val inst=InstrumentationRegistry.getInstrumentation()
        val ctx=inst.targetContext
        inst.uiAutomation.grantRuntimePermission(ctx.packageName,Manifest.permission.CAMERA)
        ActivityScenario.launch(MainActivity::class.java).use { activity ->
            lateinit var lab:Lab
            activity.onActivity {
                lab=it.lab
                lab.start(model,ar,false,false,options=FieldOptions(
                    feedback=Feedback(speech=ar,tones=ar,vibration=ar),accessible=true))
            }
            try {
                val seconds=InstrumentationRegistry.getArguments().getString("seconds")?.toIntOrNull()?.coerceIn(15,60) ?: 20
                val until=now()+seconds*1_000_000_000L
                while(now()<until) {
                    val state=lab.ui.value
                    assertNull(state.error,state.error)
                    state.scene?.let { scene ->
                        assertNull(scene.guide.angle)
                        assertNull(scene.passage)
                        assertNull(scene.alert.distance)
                    }
                    Thread.sleep(100)
                }
            } finally { activity.onActivity { lab.stop() } }
            val until=now()+15_000_000_000L
            while(lab.ui.value.saving && now()<until) Thread.sleep(100)
            val result=lab.ui.value
            assertFalse("Oturum kaydı bitmedi",result.saving)
            val id=checkNotNull(result.written) { result.error ?: "Kayıt yok" }
            val folder=File(root(ctx),id)
            assertTrue(File(folder,"done").isFile)
            assertFalse("Fotoğraf kaydı açılmamalı",File(folder,"rgb").exists())
            if(ar) assertTrue(File(folder,"depth_diagnostics.csv").readLines().size>1)
            else assertTrue("Gerçek model çıktısı yok",result.frames>3)
            Log.i("AdimProbe","model=${model.name} ar=$ar session=$id frames=${result.frames} error=${result.error}")
        }
    }

    @Test fun fixedSceneRgbCandidates() {
        measure(Model.INITIAL,false)
        measure(Model.YOLO,false)
    }

    @Test fun selectedModelWithArCoreDiagnostics() = measure(Model.INITIAL,true)
}
