package tr.cevre

import kotlinx.serialization.json.*
import kotlinx.coroutines.async
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class JourneyCloudTest {
    @Test fun fastModeSkipsQueuedFramesAndNeverResendsThePreviousFrame() = kotlinx.coroutines.runBlocking {
        val first = WalkStamp(800, 90, IntArray(48), null)
        val frames = kotlinx.coroutines.flow.MutableStateFlow<WalkStamp?>(first)
        val waiting = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { frames.nextFrameAfter(first.at) }
        assertFalse(waiting.isCompleted)
        frames.value = null
        frames.value = first.copy(at = 1600)
        frames.value = first.copy(at = 2400)
        assertEquals(2400L, waiting.await().at)
        assertEquals(2400L, frames.nextFrameAfter(first.at).at)
    }
    @Test fun responseMustStillMatchTheWalkingScene() {
        val original = WalkStamp(1000,90,IntArray(48) { 90 },.5f)
        val current = original.copy(at=6000)
        assertTrue(original.matches(current,6600))
        assertFalse(original.matches(current.copy(axis=.8f),6600))
        assertFalse(original.matches(current.copy(rotation=270),6600))
        assertFalse(original.matches(current.copy(tones=IntArray(48){130}),6600))
        assertFalse(original.matches(current,9000))
    }
    @Test fun allFourProvidersGetTheSelectedJourneyTask() {
        val options = SpatialOptions(journey=true)
        val task = journeyTask(null, 800)
        for (model in Model.entries.filter { it != Model.LIVE }) {
            val provider = Gemini("fixture",model,model.level).apply { this.options=options }
            val request = provider.request(byteArrayOf(1,2,3),Mode.AUTO,task)
            assertTrue(request.url.toString().contains(model.id))
            val buffer = Buffer(); request.body!!.writeTo(buffer)
            val body = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
            assertTrue(body["systemInstruction"].toString().contains("iki panel"))
            assertTrue(body["contents"].toString().contains(task))
        }
        assertTrue(LiveWire.setup(options).toString().contains("iki panel"))
        assertTrue(LiveWire.turn(byteArrayOf(1,2,3),task,"f1").toString().contains(task))
        assertFalse(LiveWire.setup().toString().contains("iki panel"))
    }

    @Test fun responseFromBeforeACameraInterruptionCannotBeSpokenAfterRecovery() {
        fun stamp(at: Long, rotation: Int = 90) = WalkStamp(at, rotation, IntArray(48) { 90 }, .5f)
        val sent = stamp(1000)
        val next = stamp(1800).following(sent)
        assertTrue(sent.matches(next, 1900))

        val afterBlackout = stamp(2600).following(null)
        assertFalse(sent.matches(afterBlackout, 2700))
        val away = stamp(2600, 270).following(next)
        val back = stamp(3400).following(away)
        assertFalse(sent.matches(back, 3500))
        val afterCameraStall = stamp(5000).following(next)
        assertFalse(sent.matches(afterCameraStall, 5100))
        assertTrue(afterCameraStall.matches(stamp(5800).following(afterCameraStall), 5900))
    }
}
