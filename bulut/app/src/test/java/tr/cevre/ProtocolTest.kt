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
            var turnIndex = 0
            val lastReceipt = java.util.concurrent.CountDownLatch(1)
            val listener = object : WebSocketListener() {
                override fun onClosing(webSocket:WebSocket,code:Int,reason:String) { webSocket.close(1000,null) }
                override fun onMessage(webSocket:WebSocket,text:String) {
                    val m = Json.parseToJsonElement(text).jsonObject
                    if ("setup" in m) {
                        webSocket.send("""{"setupComplete":{}}""")
                        return
                    }
                    if ("toolResponse" in m) {
                        if (turnIndex == 3 && m == LiveWire.receipt("call-1")) lastReceipt.countDown()
                        else if (m == LiveWire.receipt("call-1")) webSocket.send(chunk("",true))
                        else webSocket.close(1008,"bad receipt")
                        return
                    }
                    val parts = m["clientContent"]!!.jsonObject["turns"]!!.jsonArray[0].jsonObject["parts"]!!.jsonArray
                    val tag = parts[1].jsonObject["text"]!!.jsonPrimitive.content.substringAfterLast("turn = ").trim('"')
                    val content = scene.dropLast(1)+""","turn":"$tag"}"""
                    webSocket.send("""{"serverContent":{"modelTurn":{"parts":[{"thought":true,"text":"ignore"}]}}}""")
                    if (++turnIndex >= 2) {
                        webSocket.send("""{"toolCall":{"functionCalls":[{"name":"report_scene","id":"call-1","args":$content}]}}""")
                        return
                    }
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
                assertTrue(client.receivedReport)
                val events = mutableListOf<Stage>()
                client.trace = { events.add(it) }
                val reply = kotlinx.coroutines.withTimeout(4000) { client.analyze(jpeg,Mode.SINGLE,"") }
                assertTrue(reply.scene.clear)
                assertTrue(Stage.WS_ACK in events && Stage.WS_COMPLETE !in events)
                client.close()
                assertTrue(lastReceipt.await(2,TimeUnit.SECONDS))
                assertEquals(1,server.requestCount)
            } finally { client.close() }
        }
    }

    @Test fun safeDiagnostics() {
        assertEquals(Fault.MODEL,remoteFault(1008,"models/x is not found for API version"))
        assertEquals(Fault.QUOTA,remoteFault(1011,"quota exceeded"))
        assertEquals(Fault.UNKNOWN,remoteFault(1008,""))
        val e = httpIssue(400,"API key not valid: secret-sentinel")
        assertEquals(Fault.KEY,e.fault)
        assertFalse(e.reason.contains("secret-sentinel"))
        assertEquals(Fault.DNS,networkIssue(java.net.UnknownHostException("hidden")).fault)
    }
    @Test fun liveRequiresTagAndAcceptsCompleteFences() {
        assertTrue(JsonPrimitive("turn") in LiveWire.schema.getValue("required").jsonArray)
        val body = scene.dropLast(1)+""","turn":"f123"}"""
        val fence = "\u0060".repeat(3)
        for (label in listOf("JSON","json","")) {
            val msg = chunk("$fence$label\r\n$body\r\n$fence",true)
            assertEquals(body,LiveTurn("f123").accept(LiveWire.message(msg))!!.raw)
        }
        val cases = mapOf("" to Fault.EMPTY,scene to Fault.TURN,"{" to Fault.JSON,
            body.replace("good","bad") to Fault.SCENE)
        for ((raw,fault) in cases) {
            val error = runCatching { LiveTurn("f123").accept(LiveWire.message(chunk(raw,true))) }.exceptionOrNull()
            assertEquals(fault,(error as Issue).fault)
        }
    }

    @Test fun liveRejectsInvalidCallsWithoutAcknowledging() {
        val args = scene.dropLast(1)+""","turn":"f1"}"""
        val call = """{"toolCall":{"functionCalls":[{"name":"report_scene","id":"x","args":$args}]}}"""
        for(bad in listOf(call.replace("f1","f2"),call.replace("report_scene","other"),
            call.replace("\"id\":\"x\",",""),call.replace("good","bad"))) {
            var sent = false
            val t = LiveTurn("f1") { sent = true }
            assertTrue(runCatching { t.accept(LiveWire.message(bad)) }.isFailure)
            assertFalse(sent)
        }
        val t = LiveTurn("f1")
        assertNull(t.accept(LiveWire.message(call)))
        assertTrue(runCatching { t.accept(LiveWire.message(call)) }.isFailure)
        val decl = LiveWire.setup()["setup"]!!.jsonObject["tools"]!!.jsonArray.single()
            .jsonObject["functionDeclarations"]!!.jsonArray.single().jsonObject
        assertEquals("BLOCKING",decl["behavior"]!!.jsonPrimitive.content)
        assertEquals("OBJECT",decl["parameters"]!!.jsonObject["type"]!!.jsonPrimitive.content)
    }
    @Test fun thoughtOnlyDoesNotBecomeAScene() {
        val m = """{"serverContent":{"modelTurn":{"parts":[{"thought":true,"text":"hidden"}]},"turnComplete":true}}"""
        val issue = runCatching { LiveTurn("x").accept(LiveWire.message(m)) }.exceptionOrNull() as Issue
        assertEquals(Fault.THOUGHT_ONLY,issue.fault)
        assertFalse(issue.reason.contains("hidden"))
    }

    @Test fun continuousRestUsesV3ForRepeatedImages() = runBlocking {
        val raw="""{"version":"3","visibility":"good","objects":[{"name":"koltuk","p":"P2","zone":"iki yan","detail":"İki koltuk geçiş alanını sınırlıyor","count":2,"link":"bounds","uncertain":false}]}"""
        MockWebServer().use { server ->
            server.start()
            val g=Gemini("fixture",Model.ROBOTICS,"LOW",Call.Factory { req ->
                Gemini.http.newCall(req.newBuilder().url(server.url(req.url.encodedPath)).build())
            })
            val mem=SceneMemory()
            for(i in 1..2) {
                server.enqueue(MockResponse().setBody(candidate.replace(JsonPrimitive(scene).toString(),JsonPrimitive(raw).toString())))
                val r=g.analyze(jpeg,Mode.AUTO,"")
                val update=mem.update(r.scene,3000L*i)
                assertEquals(i==1,update.message!=null)
                assertNotNull(r.validated)
                assertTrue(r.validated!!>=r.firstResponse!!)
                assertTrue("P2" in server.takeRequest().body.readUtf8())
            }
        }
    }
    @Test fun webSocketUpgrade503ClassifiedAtSetup() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503));server.start()
            val client=RoboticsLive("fixture",WebSocket.Factory { req,l ->
                Gemini.http.newWebSocket(req.newBuilder().url(server.url("/live")).build(),l)
            })
            try {
                val issue=runCatching {client.open()}.exceptionOrNull() as Issue
                assertEquals(503,issue.code);assertEquals(Fault.SERVER,issue.fault)
                assertEquals(1,server.requestCount)
            } finally {client.close()}
        }
    }
}
