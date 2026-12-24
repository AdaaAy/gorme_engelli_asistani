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

    @Test fun optionalResearchModesStartDisabledAndTuningRequiresCalibration() {
        dev.adim.lab.feedback.storeProfile(ui.activity,SoundProfile())
        ui.onNodeWithText("Yön deneyi · GPS ve ses").performScrollTo().performClick()
        ui.onNodeWithText("Kişisel ses deneyi").assertDoesNotExist()
        ui.onNodeWithText("PP-MobileSeg-Tiny").performClick()
        ui.onNodeWithText("SwiftNet-R18").performClick()
        ui.onNodeWithText("SANPO · 10. tur · 512 × 288").assertExists()
        ui.onNodeWithText("Tek kameradan derinlik").performScrollTo().assertIsOff().performClick()
        ui.onNodeWithText("Tek kameradan derinlik").assertIsOn()
        if(ui.activity.assets.list("models")?.contains("outdoor-238.onnx")==true)
            ui.onNodeWithText("Outdoor · 238 × 238").performScrollTo().assertExists()
        ui.onNodeWithText("Donanım hızlandırma").assertIsOff()
        capture("experiments")
        ui.onNodeWithText("Ana ekran").performClick()
        dev.adim.lab.feedback.storeProfile(ui.activity,SoundProfile(calibrated=true))
        ui.onNodeWithText("Yön deneyi · GPS ve ses").performScrollTo().performClick()
        ui.onNodeWithText("Kişisel ses deneyi").performScrollTo().performClick()
        ui.onNodeWithText("Telefon ortada · Başla").performScrollTo().assertExists()
        capture("personal")
        ui.onNodeWithText("Geri").performClick()
    }
    @Test fun navigationRequiresConsentAndGpsIsOptional() {
        ui.onNodeWithText("Yön deneyi · GPS ve ses").performScrollTo().performClick()
        ui.onNodeWithText("GPS ile rota izle").assertIsOff()
        ui.onNodeWithText("Yerel deneyi başlat").assertIsEnabled()
        capture("guidance")
        ui.onNodeWithText("Yerel deneyi başlat").performClick()
        ui.onNodeWithText("Gözlemciyle başlat").assertExists()
        ui.onNodeWithText("Vazgeç").performClick()
        ui.onNodeWithText("GPS ile rota izle").performScrollTo().performClick()
        ui.onNodeWithText("Rotalı deneyi başlat").assertIsNotEnabled()
        ui.onNodeWithText("Konuma izin ver").performScrollTo().assertExists()
        ui.onNodeWithText("GPS ile rota izle").performClick()
        ui.onNodeWithText("Sesi ayarla ve dene").performScrollTo().performClick()
        ui.onNodeWithText("6 sesle yön testi").performScrollTo().performClick()
        ui.onNodeWithText("Sesi dinle").assertIsEnabled()
        ui.onNodeWithText("Sol").assertIsNotEnabled()
        ui.onNodeWithText("Geri").performClick()
        ui.onNodeWithText("Ana ekran").performClick()
        ui.onNodeWithText("Saha testini başlat").assertExists()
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

    @Test fun simpleStartShowsBothPathsAndRequiresConsent() {
        ui.onNodeWithText("Saha testini başlat").assertIsDisplayed().assertIsEnabled()
        ui.onNodeWithText("Dört modeli karşılaştır").assertIsDisplayed()
        val out=File("build/reports/quick.png")
        out.parentFile?.mkdirs()
        val shot=ui.runOnIdle {
            val view=ui.activity.window.decorView
            Bitmap.createBitmap(view.width,view.height,Bitmap.Config.ARGB_8888).apply { view.draw(Canvas(this)) }
        }
        out.outputStream().use { shot.compress(Bitmap.CompressFormat.PNG,100,it) }
        ui.onNodeWithText("Dört modeli karşılaştır").performClick()
        ui.onNodeWithText("Yalnız kamera ile kaydet").assertIsDisplayed()
        ui.onNodeWithText("ARCore ile kaydet").assertIsDisplayed()
        ui.onNodeWithText("ARCore gerekmez. Derinlik ölçülmez.").assertExists()
        ui.onNodeWithText("Vazgeç").performClick()
        ui.onNodeWithText("Yalnız kamera ile kaydet").assertDoesNotExist()
        ui.onNodeWithText("Gelişmiş").performClick()
        ui.onNodeWithContentDescription("Ana ekran").performClick()
        ui.onNodeWithText("Saha testini başlat").assertIsDisplayed()
    }

    @Test fun historyShowsInterruptedSessionsAndOffersNumericZip() {
        ui.onNodeWithText("Gelişmiş").performClick()
        val log=SessionLog(ui.activity,"ARCORE",null,false,{throw it})
        val done=CountDownLatch(1)
        log.finish(Outcome.INCOMPLETE) { if (it) done.countDown() }
        check(done.await(3,TimeUnit.SECONDS))
        ui.onNodeWithContentDescription("Ana ekran").performClick()
        ui.waitUntil(timeoutMillis=3000) { ui.onAllNodesWithText("Yarım kaldı").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Yarım kaldı").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("ZIP kaydet").performScrollTo().assertIsEnabled()
    }

    @Test fun fieldIsAccessibleAndRecordingIsHidden() {
        ui.onNodeWithText("Gelişmiş").performClick()
        ui.onNodeWithText("Saha modu").performClick()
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
        ui.onNodeWithText("Gelişmiş").performClick()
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
        ui.onNodeWithText("PIDNet-S").performClick()
        ui.onNodeWithText("YOLO26n-sem").performClick()
        ui.onNodeWithText("YOLO26n-sem").assertExists().performClick()
        ui.onNodeWithText("PP-MobileSeg-Tiny").performClick()
        ui.onNodeWithText("PP-MobileSeg-Tiny").assertExists().performClick()
        ui.onNodeWithText("SwiftNet-R18").performClick()
        ui.onNodeWithText("SANPO · 10. tur · 512 × 288").assertExists()
        ui.onNodeWithText("Karşılaştır").performClick()
        ui.onNodeWithText("Dört modeli karşılaştır").assertIsNotEnabled()
    }
}
