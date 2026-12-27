package dev.adim.lab

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import dev.adim.lab.feedback.VoiceChoice
import dev.adim.lab.feedback.speechEngine
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[35])
class VoicesTest {
    private val ctx=ApplicationProvider.getApplicationContext<Context>()

    @Test fun thePickedVoiceIsRemembered() {
        assertEquals(VoiceChoice(),VoiceChoice.load(ctx))
        VoiceChoice("engine","tr-1").save(ctx)
        // The other settings live in the same file and must not erase it.
        Preferences(ask=false).save(ctx)
        assertEquals(VoiceChoice("engine","tr-1"),VoiceChoice.load(ctx))
        assertFalse(Preferences.load(ctx).ask)
    }
    @Test fun aRemovedEngineFallsBackToTheDevice() {
        var called=false
        val tts=speechEngine(ctx,VoiceChoice("gone.engine","x")) { called=true }
        shadowOf(Looper.getMainLooper()).idle()
        shadowOf(tts).onInitListener.onInit(0)
        assertTrue(called)
        tts.shutdown()
    }
}
