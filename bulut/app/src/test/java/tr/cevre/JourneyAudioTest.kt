package tr.cevre

import android.media.AudioAttributes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class JourneyAudioTest {
    @Test fun ordinaryMediaUsesAudioFocusWithoutSpendingTheAgeBudget() {
        for (urgent in listOf(false, true)) {
            for (content in listOf(AudioAttributes.CONTENT_TYPE_MUSIC, AudioAttributes.CONTENT_TYPE_MOVIE,
                AudioAttributes.CONTENT_TYPE_UNKNOWN)) {
                assertNull(playbackWaitReason(AudioAttributes.USAGE_MEDIA, content, urgent, 0))
            }
        }
    }

    @Test fun ongoingNavigationAndCallsTakePrecedenceForTheEntireWait() {
        val speech = AudioAttributes.CONTENT_TYPE_SPEECH
        assertEquals("NAVIGATION_BUSY", playbackWaitReason(
            AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, speech, true, 6000))
        for (usage in listOf(AudioAttributes.USAGE_VOICE_COMMUNICATION, AudioAttributes.USAGE_NOTIFICATION_RINGTONE)) {
            assertEquals("CALL_ACTIVE", playbackWaitReason(usage, speech, true, 6000))
        }
    }

    @Test fun spokenMediaAndAccessibilityGetABoundedHeadStart() {
        for (usage in listOf(AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)) {
            val speech = AudioAttributes.CONTENT_TYPE_SPEECH
            assertEquals("SPEECH_PLAYING", playbackWaitReason(usage, speech, true, 0))
            assertNull(playbackWaitReason(usage, speech, true, 180))
            assertEquals("SPEECH_PLAYING", playbackWaitReason(usage, speech, false, 180))
            assertNull(playbackWaitReason(usage, speech, false, 1200))
        }
    }
}
