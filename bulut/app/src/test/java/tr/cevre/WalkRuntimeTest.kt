package tr.cevre

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.*
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class WalkRuntimeTest {
    private val base = WalkStamp(1000, 90, IntArray(48) { 90 }, .5f)
    private val reply = Reply(Scene(true, "", emptyList()), null, "", null)

    @Test fun slowWalkingNeedsTwoConsistentPreciseFixesIncludingAtNorth() {
        val prev = TravelFix(1000, .5f, .1f, 354f, 7f)
        val now = prev.copy(at = 2000, course = 4f)
        assertTrue(reliableCourse(now, prev))
        assertFalse(reliableCourse(now, null))
        assertFalse(reliableCourse(now.copy(speedError = .45f), prev))
        assertFalse(reliableCourse(now.copy(course = 42f), prev))
        assertFalse(reliableCourse(now.copy(at = 5000), prev))
        assertFalse(reliableCourse(now.copy(speed = .1f), prev))
        assertTrue(reliableCourse(now.copy(speed = 1f), null))
    }

    @Test fun deadlineCancelsBlockedRequestAndNextFrameCanProceed() = runBlocking {
        val frames = MutableStateFlow<WalkStamp?>(base)
        var cancelled = false
        val result = awaitWalkReply(frames, base, 120) {
            try { awaitCancellation() } finally { cancelled = true }
        }
        assertNull(result)
        assertTrue(cancelled)
        val newest = base.copy(at = 1600)
        frames.value = newest
        assertSame(reply, awaitWalkReply(frames, newest, 500) { reply })
    }

    @Test fun interruptionCancelsWithoutWaitingAndPauseIsNotAnError() = runBlocking {
        val frames = MutableStateFlow<WalkStamp?>(base)
        val started = CompletableDeferred<Unit>()
        val blocked = async {
            awaitWalkReply(frames, base, 7000) { started.complete(Unit); awaitCancellation() }
        }
        started.await()
        frames.value = base.copy(at = 1900, continuousSince = 1900)
        assertNull(withTimeout(500) { blocked.await() })
        val cancelled = async { awaitWalkReply(frames, frames.value!!, 7000) { awaitCancellation() } }
        yield()
        cancelled.cancelAndJoin()
        assertTrue(cancelled.isCancelled)
        val error = runCatching {
            awaitWalkReply(frames, frames.value!!, 500) { throw Issue(Fault.QUOTA) }
        }.exceptionOrNull()
        assertEquals(Fault.QUOTA, (error as Issue).fault)
    }

    @Test fun anUnheardObstacleBecomesEligibleAgainOnAFreshFrame() {
        val memory = SceneMemory()
        val obstacle = Finding("araç", Relation.path, false, null,
            spatial = SpatialRole(Priority.P1, "orta", "Geçişte bir araç var", 1, "occupies", "partial"))
        val scene = Scene(true, "", listOf(obstacle))
        val speech = WalkSpeech(1, base, memory.propose(scene, base.at)!!)
        val current = base.copy(at = 7900L)
        val check = { stamp: WalkStamp, now: Long, max: Long -> stamp.rejection(current, now, max) }
        assertNull(speech.invalidAt(7999, check))
        assertEquals("EXPIRED", speech.invalidAt(8001, check))
        assertEquals("INTERRUPTED", speech.invalidAt(7999) { stamp, now, max -> stamp.rejection(null, now, max) })
        speech.proposal.finish(false)
        val confirmed = memory.propose(scene, 8200)!!
        assertEquals("SUPERSEDED", speech.invalidAt(8001, check))
        confirmed.finish(true)
        assertNull(memory.propose(scene, 9300))
        assertTrue(shouldYieldToMedia(true, 100))
        assertFalse(shouldYieldToMedia(true, 1000))
        assertTrue(shouldYieldToMedia(false, 1000))
        assertFalse(shouldYieldToMedia(false, 2500))
    }

    @Test fun retriesDistinguishQuotaFromConnectivityAndStayBounded() {
        assertEquals(R.string.walk_connection, Fault.DNS.walkRetryMessage())
        assertEquals(R.string.walk_connection, Fault.NETWORK.walkRetryMessage())
        assertEquals(R.string.walk_delay, Fault.TIMEOUT.walkRetryMessage())
        assertEquals(R.string.walk_quota, Fault.QUOTA.walkRetryMessage())
        assertEquals(1000L, Fault.NETWORK.walkRetryMs(1))
        assertEquals(32000L, Fault.NETWORK.walkRetryMs(9))
        assertEquals(60000L, Fault.QUOTA.walkRetryMs(1))
        assertEquals(300000L, Fault.QUOTA.walkRetryMs(9))
    }

    @Test fun identicalSceneAfterCameraGapRejectsTheOldResult() {
        val next = base.copy(at = 2401, continuousSince = 2401).following(base)
        assertEquals("INTERRUPTED", base.rejection(next, 2401))
        assertNull(next.rejection(next, 2401))
    }

    @Test fun rejectionKeepsTheReasonForLaterDiagnosis() {
        assertEquals("INTERRUPTED", base.rejection(null, 1200))
        assertEquals("CAMERA_STALE", base.rejection(base, 2401))
        assertEquals("HEADING_CHANGED", base.rejection(base.copy(axis = null), 1350))
        assertEquals("SCENE_CHANGED", base.rejection(base.copy(tones = IntArray(48)), 1350))
        assertEquals("EXPIRED", base.rejection(base.copy(at = 9000), 9050))
        assertNull(base.rejection(base.copy(at = 7900), 8000))
    }

    @Test fun liveDeliversTheValidatedReportBeforeTurnEndAndDrainsBeforeReusing() = runBlocking {
        MockWebServer().use { server ->
            val receipts = LinkedBlockingQueue<String>()
            val frames = LinkedBlockingQueue<String>()
            val peer = CompletableDeferred<WebSocket>()
            val listener = object : WebSocketListener() {
                override fun onMessage(webSocket: WebSocket, text: String) {
                    val packet = Json.parseToJsonElement(text).jsonObject
                    when {
                        "setup" in packet -> {
                            peer.complete(webSocket)
                            webSocket.send("""{"setupComplete":{}}""")
                        }
                        "toolResponse" in packet -> receipts.add(text)
                        else -> {
                            val realtime = packet.getValue("realtimeInput").jsonObject
                            val video = realtime["video"]
                            if (video != null) {
                                frames.add(video.jsonObject.getValue("data").jsonPrimitive.content)
                                return
                            }
                            val tag = realtime.getValue("text").jsonPrimitive.content.substringAfterLast("turn = ").trim('"')
                            val args = """{"version":"3","turn":"$tag","visibility":"good","objects":[]}"""
                            webSocket.send("""{"toolCall":{"functionCalls":[{"name":"report_scene","id":"ok","args":$args}]}}""")
                        }
                    }
                }
            }
            server.enqueue(MockResponse().withWebSocketUpgrade(listener))
            server.start()
            val factory = WebSocket.Factory { request, callback ->
                Gemini.http.newWebSocket(request.newBuilder().url(server.url("/live")).build(), callback)
            }
            val client = RoboticsLive("fixture", factory) { System.nanoTime() / 1_000_000 }.apply {
                continuous = SpatialOptions(journey = true)
                videoInput = true
            }
            try {
                client.open()
                suspend fun send(value: Byte) = withTimeout(3500L) {
                    client.analyze(byteArrayOf(value), Mode.AUTO, journeyTask(null, WALK_SAMPLE_MS))
                }
                assertTrue(send(1).scene.clear)
                assertEquals("AQ==", frames.poll())
                assertNotNull(receipts.poll(1, TimeUnit.SECONDS))
                val next = async(start = CoroutineStart.UNDISPATCHED) { send(2) }
                assertFalse(next.isCompleted)
                peer.await().send("""{"serverContent":{"turnComplete":true}}""")
                assertTrue(next.await().scene.clear)
                assertEquals("Ag==", frames.poll())
                assertNotNull(receipts.poll(1, TimeUnit.SECONDS))
                assertEquals(1, server.requestCount)
            } finally {
                client.close()
            }
        }
    }
}
