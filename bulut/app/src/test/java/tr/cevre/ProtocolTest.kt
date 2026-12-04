package tr.cevre

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.*
import okhttp3.mockwebserver.*
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

class ProtocolTest {
    private val jpeg = byteArrayOf(1,2,3)
    private val scene = """{"version":"2","summary":"Zemin görünüyor.","visibility":"good","objects":[]}"""
    private val candidate = """{"modelVersion":"gemini-robotics-er-2-preview","usageMetadata":{"totalTokenCount":9},
        "candidates":[{"finishReason":"STOP","content":{"parts":[{"thought":true,"text":"discard"},
        {"thoughtSignature":"ignored"},{"text":${JsonPrimitive(scene)}}]}}]}"""

    @Test fun sameImageTaskAndModelLevels() {
        val expected = Prompt.turn(jpeg,Prompt.task(Mode.SPATIAL,""))
        for (model in Model.entries.filterNot { it == Model.LIVE }) {
            for (level in model.levels) {
                val req = Gemini("sample",model,level).request(jpeg,Mode.SPATIAL,"")
                assertEquals(model.endpoint,req.url.toString())
                assertNull(req.url.query)
                assertEquals("sample",req.header("x-goog-api-key"))
                val buffer = Buffer()
                req.body!!.writeTo(buffer)
                val obj = Json.parseToJsonElement(buffer.readUtf8()).jsonObject
                assertEquals(expected,obj["contents"]!!.jsonArray.single())
                val config = obj["generationConfig"]!!.jsonObject
                assertEquals(level,config["thinkingConfig"]!!.jsonObject["thinkingLevel"]!!.jsonPrimitive.content)
                assertEquals(Prompt.schema,config["responseJsonSchema"])
                assertFalse("tools" in obj)
            }
        }
        assertTrue(runCatching { Gemini("",Model.FLASH,"MINIMAL") }.isFailure)
        assertTrue(runCatching { Gemini("",Model.LIVE,"LOW") }.isFailure)
    }

    @Test fun restRejectsPartialBlockedBadOrThoughtOnly() {
        val g = Gemini("",Model.ROBOTICS,"LOW")
        for (bad in listOf("{}",candidate.replace("STOP","MAX_TOKENS"),
            candidate.replace("STOP","SAFETY"),candidate.replace("true","\"true\""),
            candidate.replace("{\"text\":","{\"thought\":true,\"text\":"),
            candidate.replace("good","unknown")))
            assertTrue(runCatching { g.parse(bad) }.isFailure)
    }

    @Test fun localHttpAndErrors() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            val transport = Call.Factory { req ->
                Gemini.http.newCall(req.newBuilder().url(server.url(req.url.encodedPath)).build())
            }
            val g = Gemini("fixture",Model.ROBOTICS,"LOW",transport)
            server.enqueue(MockResponse().setBody(candidate))
            val reply = g.analyze(jpeg,Mode.SINGLE,"")
            assertEquals(scene,reply.raw)
            assertEquals(9,reply.tokens)
            assertEquals(Model.ROBOTICS.id,reply.returned)
            for (code in listOf(400,401,403,404,429,503)) {
                server.enqueue(MockResponse().setResponseCode(code).setBody("private"))
                val e = runCatching { g.analyze(jpeg,Mode.SINGLE,"") }.exceptionOrNull() as Issue
                assertTrue(e.reason.contains(code.toString()))
                assertFalse(e.reason.contains("private"))
            }
            assertEquals(7,server.requestCount)
        }
    }
    private fun chunk(text:String,done:Boolean = false):String =
        """{"serverContent":{"modelTurn":{"parts":[{"text":${JsonPrimitive(text)}}]},"turnComplete":$done}}"""

    @Test fun liveRejectsWrongTurnAndInterruptedMessages() {
        val wrong = scene.dropLast(1)+""","turn":"old"}"""
        for (message in listOf(chunk(wrong,true),chunk(scene,true),
            """{"serverContent":{"interrupted":true}}""","""{"goAway":{}}""",
            """{"error":{"code":429}}""","""{"toolCall":{}}"""))
            assertTrue(runCatching { LiveTurn("new").accept(LiveWire.message(message)) }.isFailure)
    }
    @Test fun localWebSocketReusesSessionAndJoinsOnlyFinalText() = runBlocking {
        MockWebServer().use { server ->
            val listener = object : WebSocketListener() {
                override fun onMessage(webSocket:WebSocket,text:String) {
                    val m = Json.parseToJsonElement(text).jsonObject
                    if ("setup" in m) {
                        webSocket.send("""{"setupComplete":{}}""")
                        return
                    }
                    val parts = m["clientContent"]!!.jsonObject["turns"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
                    val tag = parts[1].jsonObject["text"]!!.jsonPrimitive.content.substringAfterLast("turn = ").trim('"')
                    val content = scene.dropLast(1)+""","turn":"$tag"}"""
                    webSocket.send("""{"serverContent":{"modelTurn":{"parts":[{"thought":true,"text":"ignore"}]}}}""")
                    webSocket.send(chunk(content.take(24)))
                    webSocket.send(chunk(content.drop(24),true))
                }
            }
            server.enqueue(MockResponse().withWebSocketUpgrade(listener))
            server.start()
            val socket = WebSocket.Factory { request,l ->
                assertNull(request.url.query)
                Gemini.http.newWebSocket(request.newBuilder().url(server.url("/live")).build(),l)
            }
            val client = RoboticsLive("fixture",socket) { System.nanoTime()/1_000_000 }
            val setup = LiveWire.setup()["setup"]!!.jsonObject
            assertEquals("models/gemini-robotics-er-2-streaming-preview",setup["model"]!!.jsonPrimitive.content)
            assertFalse(setup["generationConfig"]!!.jsonObject.containsKey("responseJsonSchema"))
            try {
                client.open()
                val t = System.nanoTime()
                repeat(2) { assertTrue(client.analyze(jpeg,Mode.AUTO,"").scene.clear) }
                assertTrue(TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-t) >= 990)
                assertEquals(1,server.requestCount)
            } finally { client.close() }
        }
    }
}
