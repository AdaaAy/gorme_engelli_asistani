package tr.cevre

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.*
import okhttp3.*
import okio.ByteString
import java.util.UUID

// Live has no structured-output guarantee. Bind one complete turn to one nonce.
internal object LiveWire {
    val schema get() = forTurn(Prompt.schema.jsonObject)
    private fun forTurn(base:JsonObject) = base.let { root ->
        JsonObject(root + mapOf(
            "required" to JsonArray(root.getValue("required").jsonArray + JsonPrimitive("turn")),
            "properties" to JsonObject(root.getValue("properties").jsonObject +
                ("turn" to buildJsonObject { put("type","string") }))
        ))
    }

    const val REPORT = "report_scene"
    // FunctionDeclaration.parameters uses the API Schema enum, not JSON Schema.
    private fun parameter(node:JsonObject):JsonObject = buildJsonObject {
        node.forEach { (k,v) ->
            when(k) {
                "type" -> put(k,v.jsonPrimitive.content.uppercase())
                "items" -> put(k,parameter(v.jsonObject))
                "properties" -> put(k,JsonObject(v.jsonObject.mapValues { parameter(it.value.jsonObject) }))
                "maxItems" -> Unit // enforced locally
                else -> put(k,v)
            }
        }
    }
    fun receipt(id:String) = buildJsonObject {
        putJsonObject("toolResponse") {
            putJsonArray("functionResponses") { addJsonObject {
                put("id",id)
                put("name",REPORT)
                putJsonObject("response") { put("result","Report received. End this turn now.") }
            } }
        }
    }
    fun setup(options:SpatialOptions?=null) = buildJsonObject {
        putJsonObject("setup") {
            put("model","models/${Model.LIVE.id}")
            putJsonObject("generationConfig") { putJsonArray("responseModalities") { add("TEXT") } }
            putJsonArray("tools") { addJsonObject {
                putJsonArray("functionDeclarations") { addJsonObject {
                    put("name",REPORT)
                    put("description","Report the current image analysis to the user. Call once for each new image.")
                    put("behavior","BLOCKING")
                    put("parameters",parameter(if(options == null) schema else forTurn(SpatialPrompt.schema(options.geometry, options.journey))))
                } }
            } }
            putJsonObject("systemInstruction") {
                putJsonArray("parts") { addJsonObject {
                    put("text",(if(options==null) Prompt.system else SpatialPrompt.instruction(options) + (if(options.geometry) " box [ymin,xmin,ymax,xmax] 0–1000." else "")) + "\nYalnız bu isteğin görselini kullan. Sonucu report_scene işlevini bir kez çağırarak bildir. " +
                        "turn alanına kare kodunu aynen yaz. İşlev sonucu onaylandığında turu bitir.")
                } }
            }
        }
    }
    fun turn(jpeg: ByteArray, task: String, tag: String) = buildJsonObject {
        putJsonObject("clientContent") {
            putJsonArray("turns") { add(Prompt.turn(jpeg,"$task\nreport_scene çağır. Bu kare için turn = \"$tag\"")) }
            put("turnComplete",true)
        }
    }
    fun video(jpeg: ByteArray) = buildJsonObject {
        putJsonObject("realtimeInput") {
            putJsonObject("video") {
                put("mimeType", "image/jpeg")
                put("data", java.util.Base64.getEncoder().encodeToString(jpeg))
            }
        }
    }
    fun trigger(task: String, tag: String) = buildJsonObject {
        putJsonObject("realtimeInput") {
            put("text", "$task\nSon gönderilen görsel için report_scene çağır. turn = \"$tag\"")
        }
    }
    fun message(raw:String):JsonObject {
        val m = Json.parseToJsonElement(raw).jsonObject
        if ("error" in m) throw httpIssue(m["error"]?.jsonObject?.get("code")?.jsonPrimitive?.intOrNull ?: 0,m.getValue("error").toString())
        if ("goAway" in m || "toolCallCancellation" in m) throw Issue(Fault.PARTIAL)
        return m
    }
}

internal class LiveTurn(private val tag:String, private val spatial:Boolean=false, private val acknowledge:(String)->Unit = {}) {
    private var report:Reply? = null
    private var sawThought = false
    fun validatedReport() = report?.copy(tokens=tokens)
    val reported get() = report != null
    private val text = StringBuilder()
    private var tokens:Int? = null
    fun accept(m:JsonObject):Reply? {
        tokens = m.tokens() ?: tokens
        m["toolCall"]?.jsonObject?.let { msg ->
            val call = msg["functionCalls"]?.jsonArray?.singleOrNull()?.jsonObject
                ?: throw Issue(Fault.PROTOCOL)
            if (reported || call["name"]?.jsonPrimitive?.content != LiveWire.REPORT)
                throw Issue(Fault.PROTOCOL)
            val id = call["id"]?.jsonPrimitive?.takeIf { it.isString && it.content.length in 1..512 }
                ?.content ?: throw Issue(Fault.PROTOCOL)
            val args = call["args"] as? JsonObject ?: throw Issue(Fault.SCENE)
            report = parse(args.toString())
            acknowledge(id)
        }
        val content = m["serverContent"]?.jsonObject ?: return null
        if (content["interrupted"]?.jsonPrimitive?.boolean == true) throw Issue(Fault.PARTIAL)
        content["modelTurn"]?.jsonObject?.get("parts")?.jsonArray?.let { parts ->
            if (parts.any { it.jsonObject["thought"]?.jsonPrimitive?.booleanOrNull == true })
                sawThought = true
            text.append(finalText(parts))
        }
        require(text.length < 64000)
        if (content["turnComplete"]?.jsonPrimitive?.boolean != true) return null
        report?.let { return it.copy(tokens=tokens) }
        val wire = text.toString().trim().replace("\r\n","\n")
        if (wire.isEmpty()) throw Issue(if (sawThought) Fault.THOUGHT_ONLY else Fault.EMPTY)
        // Only unwrap a single complete JSON fence. Never salvage a truncated document.
        val fence = wire.substringBefore('\n')
        val raw = if ((fence.equals("```json",true) || fence == "```") && wire.endsWith("\n```"))
            wire.substringAfter('\n').removeSuffix("\n```").trim() else wire
        return parse(raw)
    }
    private fun parse(raw:String):Reply {
        val obj = try { Json.parseToJsonElement(raw).jsonObject }
                  catch(e:Exception) { throw Issue(Fault.JSON) }
        if(spatial && obj["version"]!=JsonPrimitive("3")) throw Issue(Fault.SCENE)
        val actual = obj["turn"] as? JsonPrimitive
        if (actual?.isString != true || actual.content != tag) throw Issue(Fault.TURN)
        return Reply(validatedScene(raw),tokens,raw,null)
    }
}

class RoboticsLive internal constructor(private val key:String,
    private val factory:WebSocket.Factory = Gemini.http,
    private val now:() -> Long = ::clock) : VisionProvider {
    var trace:(Stage) -> Unit = {}
    @Volatile var progress:Stage? = null
        private set
    @Volatile private var singleReportFinished = false
    var continuous:SpatialOptions?=null
    var videoInput = false
    private var completing: LiveTurn? = null
    var receivedReport = false
        private set
    private val inbox = Channel<String>(128)
    @Volatile private var socket: WebSocket? = null
    @Volatile var failure:Issue? = null
        private set
    companion object {
        @Volatile private var lastSend = -1000L
        fun cooldown(at:Long = clock()) = (1000 + lastSend - at).coerceAtLeast(0)
    }
    private fun fail(e:Issue) { failure = e; inbox.close(e) }
    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket,response:Response) {
            if (!webSocket.send(LiveWire.setup(continuous).toString())) fail(Issue("Live kurulumu gönderilemedi."))
        }
        override fun onMessage(webSocket: WebSocket,text:String) {
            if (singleReportFinished) return
            if (text.length > 256000 || inbox.trySend(text).isFailure) {
                fail(Issue("Live yanıt sınırı aşıldı."))
                webSocket.cancel()
            }
        }
        override fun onMessage(webSocket:WebSocket,bytes:ByteString) = onMessage(webSocket,bytes.utf8())
        override fun onClosing(webSocket:WebSocket,code:Int,reason:String) {
            val fault = remoteFault(code,reason)
            fail(Issue("Live kapandı (WS $code) · ${fault.label}.",fault,code))
            webSocket.cancel()
        }
        override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?) {
            if (failure == null) fail(response?.let { httpIssue(it.code) } ?: networkIssue(t))
        }
    }
    override suspend fun open() {
        check(socket == null)
        val req = Request.Builder().url(Model.LIVE.endpoint).header("x-goog-api-key",key).build()
        socket = factory.newWebSocket(req, listener)
        withTimeoutOrNull(15_000) {
            val message = LiveWire.message(inbox.receive())
            if (message["setupComplete"] !is JsonObject) throw Issue(Fault.SETUP)
            true
        } ?: throw Issue("Live kurulum süresi doldu.",Fault.TIMEOUT)
    }
    // Deliver the validated tool result immediately. Only the next request waits for the
    // server to finish the preceding turn, before selecting a new pair of images.
    internal suspend fun awaitNextTurn() {
        val pending = completing ?: return
        withTimeoutOrNull(2000L) {
            while (pending.accept(LiveWire.message(inbox.receive())) == null) {
                currentCoroutineContext().ensureActive()
            }
            completing = null
            true
        } ?: throw Issue(Fault.ACK_TIMEOUT)
    }

    override suspend fun analyze(jpeg:ByteArray,mode:Mode,question:String):Reply {
        check(!singleReportFinished) // single-shot connections cannot be reused
        awaitNextTurn()
        progress = null
        val seen = mutableSetOf<Stage>()
        fun note(stage:Stage) {
            if (seen.add(stage)) { progress = stage; trace(stage) }
        }
        val tag = "f" + UUID.randomUUID().toString().take(8)
        receivedReport = false
        val turn = LiveTurn(tag,continuous!=null) { id ->
            if (socket?.send(LiveWire.receipt(id).toString()) != true) throw Issue(Fault.NETWORK)
            receivedReport = true
            note(Stage.WS_ACK)
        }
        val task = if(mode == Mode.AUTO && continuous?.journey == true) question
            else if(mode == Mode.AUTO && continuous != null) SpatialPrompt.task("") else Prompt.task(mode,question)
        val walking = mode == Mode.AUTO && continuous?.journey == true
        val packets = if (walking && videoInput)
            listOf(LiveWire.video(jpeg).toString(), LiveWire.trigger(task, tag).toString())
        else listOf(LiveWire.turn(jpeg,task,tag).toString())
        delay(cooldown(now()))
        currentCoroutineContext().ensureActive()
        failure?.let { throw it }
        for (packet in packets) {
            if (socket?.send(packet) != true) throw Issue("Live karesi gönderilemedi.", Fault.NETWORK)
        }
        lastSend = now()
        note(Stage.WS_SENT)
        return withTimeoutOrNull(45_000) {
            var reply:Reply? = null
            var first:Long?=null
            var done:Long
            var usage:JsonObject?=null
            while (reply == null) {
                val raw = inbox.receive()
                currentCoroutineContext().ensureActive()
                note(Stage.WS_RECEIVED)
                done=tick()
                if(first==null) first=done
                val message = LiveWire.message(raw)
                usage=message.safeUsage() ?: usage
                if ("toolCall" in message) note(Stage.WS_CALL)
                message["serverContent"]?.jsonObject?.let {
                    if ("modelTurn" in it) note(Stage.WS_PARTS)
                    if (it["turnComplete"]?.jsonPrimitive?.boolean == true) note(Stage.WS_COMPLETE)
                }
                reply = turn.accept(message)
                // A complete, nonce-matched function call is the requested result.
                // Only reusable sessions must drain the follow-up before the next frame.
                if (mode != Mode.AUTO && turn.reported) {
                    singleReportFinished = true
                    reply = turn.validatedReport()
                } else if (walking && turn.reported && reply == null) {
                    completing = turn
                    reply = turn.validatedReport()
                }
                if(reply!=null) reply=reply.copy(firstResponse=first,wireDone=done,validated=tick(),usage=usage)
            }
            reply
        } ?: throw Issue(if (turn.reported) Fault.ACK_TIMEOUT else Fault.TIMEOUT)
    }
    override fun close() {
        // Queue the close after the receipt, rather than discarding a pending write.
        if (singleReportFinished) socket?.close(1000,null) else socket?.cancel()
        socket = null
        inbox.cancel()
    }
}
