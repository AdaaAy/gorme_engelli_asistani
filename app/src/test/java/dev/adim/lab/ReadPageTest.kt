package dev.adim.lab

import android.Manifest
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import dev.adim.core.TextBlock
import dev.adim.lab.capture.PhotoText
import dev.adim.lab.capture.TextCamera
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowTextToSpeech
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35],qualifiers="w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReadPageTest {
    @get:Rule(order=0) val accepted=object:org.junit.rules.ExternalResource() {
        override fun before()=Preferences(welcomed=true,ask=false).save(ApplicationProvider.getApplicationContext())
    }
    @get:Rule(order=1) val ui=createAndroidComposeRule<MainActivity>()

    private class Fake:TextCamera {
        var found:((PhotoText)->Unit)?=null
        var failed:((Throwable)->Unit)?=null
        var closed=false
        var photos=0
        override fun read(found:(PhotoText)->Unit,failed:(Throwable)->Unit) { photos++; this.found=found; this.failed=failed }
        override fun close() { closed=true }
    }
    private val camera=Fake()
    private var left=0
    private val sign=PhotoText(listOf(TextBlock(listOf("DİKKAT","Kaygan zemin"),.2f,.2f,.8f,.4f)))

    @Before fun clean()=ShadowTextToSpeech.reset()

    private fun open(voice:Boolean=true,allowed:Boolean=true) {
        if(voice) ShadowTextToSpeech.addVoice(Voice("tr",Locale.forLanguageTag("tr-TR"),400,200,false,emptySet()))
        if(allowed) shadowOf(ui.activity.application).grantPermissions(Manifest.permission.CAMERA)
        ui.runOnIdle { ui.activity.setContent { AdimTheme { Roomy { ReadPage(1f,{ _,_,_,_ -> camera }) { left++ } } } } }
        ui.waitForIdle()
        ui.runOnIdle { tts().onInitListener.onInit(TextToSpeech.SUCCESS) }
        ui.waitForIdle()
    }
    private fun tts()=shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
    /** What was spoken, without the sentence that names the next step. */
    private fun read()=tts().spokenTextList.filterNot { it.startsWith("Yeni yazı için") }
    private fun answer(text:PhotoText) { ui.runOnIdle { camera.found!!(text) }; ui.waitForIdle() }

    @Test fun aPhotoIsShownAndSpoken() {
        open()
        check("engel uyarısı yok" in tts().spokenTextList.first())
        ui.onNodeWithText("Yazıyı oku").performClick()
        ui.onNodeWithText("Okunuyor…").assertIsNotEnabled()
        answer(sign)
        ui.onNodeWithText("DİKKAT Kaygan zemin").assertIsDisplayed()
        ui.onNodeWithText("Yanlış veya eksik",substring=true).assertIsDisplayed()
        check("dikkat Kaygan zemin." in tts().spokenTextList)
        ui.onNodeWithText("Ana ekran").performClick()
        ui.runOnIdle { check(left==1) }
    }
    private val cut=PhotoText(listOf(TextBlock(listOf("Eczane"),.5f,.2f,1f,.4f)))
    private val move="Yazının sağı kesik olabilir. Telefonu biraz sağa kaydır."
    /** The voice finishes what it says, the tablet is moved, and "Sabit tut." is said. */
    private fun moved() {
        ui.waitForIdle()
        ui.mainClock.advanceTimeBy(1500)
        shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(2))
        ui.waitForIdle()
    }
    @Test fun cutTextGuidesAndTakesTheNextPhotoItself() {
        open()
        ui.onNodeWithText("Yazıyı oku").performClick()
        answer(cut)
        check(move in tts().spokenTextList && "Eczane." !in tts().spokenTextList)
        moved()
        check(camera.photos==2)
        answer(sign)
        check(read().last()=="dikkat Kaygan zemin.")
        moved()
        check(camera.photos==2)
    }
    @Test fun afterTwoRetakesTheCutTextIsReadAnyway() {
        open()
        ui.onNodeWithText("Yazıyı oku").performClick()
        repeat(2) { answer(cut); moved() }
        check(camera.photos==3)
        answer(cut)
        check(read().takeLast(2)==listOf("Eczane.",move))
        moved()
        check(camera.photos==3)
    }
    @Test fun anEmptyRetakeKeepsTheEarlierText() {
        open()
        ui.onNodeWithText("Yazıyı oku").performClick()
        answer(cut); moved()
        answer(PhotoText(emptyList()))
        ui.onNodeWithText("Eczane").assertIsDisplayed()
        check("Eczane." in tts().spokenTextList)
    }
    @Test fun theCutTextCanBeReadWithoutWaiting() {
        open()
        // The voice is still talking, so nothing follows by itself yet.
        ui.onNodeWithText("Yazıyı oku").performClick()
        ui.runOnIdle { camera.found!!(cut) }
        ui.onNodeWithText("Beklemeden oku").performClick()
        ui.onNodeWithText("Eczane").assertIsDisplayed()
        moved()
        check(camera.photos==1)
    }
    @Test fun englishUsesAnEnglishVoice() {
        ShadowTextToSpeech.addVoice(Voice("en",Locale.US,400,200,false,emptySet()))
        open()
        ui.onNodeWithText("Yazıyı oku").performClick()
        answer(PhotoText(listOf(TextBlock(listOf("EXIT ONLY"),.2f,.2f,.8f,.4f,true))))
        check("exit only." in tts().spokenTextList)
        // The next Turkish sentence needs the Turkish voice again.
        check(ShadowTextToSpeech.getLastTextToSpeechInstance().voice.name=="tr")
    }
    @Test fun nothingFoundDarknessAndErrorsAreSpoken() {
        open()
        for((answer,words) in listOf<Pair<()->Unit,String>>({ camera.found!!(PhotoText(emptyList())) } to "Yazı bulamadım",
            { camera.found!!(PhotoText(emptyList(),true)) } to "Çok karanlık",{ camera.failed!!(IllegalStateException("x")) } to "Fotoğraf okunamadı")) {
            ui.onNodeWithText("Yazıyı oku").performClick()
            ui.runOnIdle(answer); ui.waitForIdle()
            ui.onNodeWithText(words,substring=true).assertIsDisplayed()
            check(tts().spokenTextList.last().startsWith(words))
            ui.onNodeWithText("Tekrar oku").assertDoesNotExist()
        }
    }
    @Test fun withoutAVoiceTheTextIsStillShown() {
        open(voice=false)
        ui.onNodeWithText("Yazıyı oku").performClick()
        answer(sign)
        ui.onNodeWithText("DİKKAT Kaygan zemin").assertIsDisplayed()
        ui.onNodeWithText("Türkçe çevrimdışı ses bulunamadı",substring=true).assertIsDisplayed()
        check(tts().spokenTextList.isEmpty())
    }
    @Test fun anAnswerAfterLeavingTheAppIsDropped() {
        open()
        ui.onNodeWithText("Yazıyı oku").performClick()
        ui.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        camera.found!!(sign)
        ui.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        ui.waitForIdle()
        ui.onNodeWithText("DİKKAT Kaygan zemin").assertDoesNotExist()
        ui.onNodeWithText("Yazıyı oku").assertIsEnabled()
        check(tts().spokenTextList.none { "dikkat" in it })
    }
    @Test fun withoutPermissionItAsksInsteadOfOpeningTheCamera() {
        open(allowed=false)
        ui.onNodeWithText("Kameraya izin ver").assertIsDisplayed()
        ui.onNodeWithText("Yazıyı oku").assertDoesNotExist()
    }
    private fun shot(name:String) {
        val out=java.io.File("build/reports/$name.png"); out.parentFile?.mkdirs()
        val picture=ui.runOnIdle { val v=ui.activity.window.decorView
            android.graphics.Bitmap.createBitmap(v.width,v.height,android.graphics.Bitmap.Config.ARGB_8888).apply { v.draw(android.graphics.Canvas(this)) } }
        out.outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it) }
    }
    @Test @Config(qualifiers="w800dp-h1280dp-hdpi") fun onATablet() {
        open()
        shot("yazi-1")
        ui.onNodeWithText("Yazıyı oku").performClick()
        answer(sign)
        shot("yazi-2")
        ui.onNodeWithText("DİKKAT Kaygan zemin").assertIsDisplayed()
        ui.onNodeWithText("Ana ekran").assertIsDisplayed()
    }
    @Test @Config(fontScale=2f) fun withTheLargestFontEveryButtonIsReachable() {
        open()
        ui.onNodeWithText("Yazıyı oku").performClick()
        answer(sign)
        shot("yazi-buyuk")
        ui.onNodeWithText("Yazıyı oku").assertIsDisplayed()
        ui.onNodeWithText("Ana ekran").assertIsDisplayed()
    }
}
