package tr.cevre

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.json.*
import okhttp3.*
import okio.ByteString
import java.util.UUID

// Live has no structured-output guarantee. Bind one complete turn to one nonce.
internal object LiveWire {
    fun setup() = buildJsonObject {
        putJsonObject("setup") {
            put("model","models/${Model.LIVE.id}")
            putJsonObject("generationConfig") { putJsonArray("responseModalities") { add("TEXT") } }
            putJsonObject("systemInstruction") {
                putJsonArray("parts") { addJsonObject {
                    put("text",Prompt.system + "\nÖnceki kareleri kullanma. Yalnız JSON döndür, Markdown kullanma. " +
                        "En üst düzeyde turn alanında verilen kodu aynen yaz. Diğer alanların şeması: ${Prompt.schema}")
                } }
            }
        }
    }
    fun turn(jpeg: ByteArray, task: String, tag: String) = buildJsonObject {
        putJsonObject("clientContent") {
            putJsonArray("turns") { add(Prompt.turn(jpeg,"$task\nBu kare için turn = \"$tag\"")) }
            put("turnComplete",true)
        }
    }
    fun message(raw:String):JsonObject {
        val m = Json.parseToJsonElement(raw).jsonObject
        if ("error" in m) throw httpIssue(m["error"]?.jsonObject?.get("code")?.jsonPrimitive?.intOrNull ?: 500)
        if ("goAway" in m || "toolCall" in m) throw Issue("Live oturumu sona erdi veya beklenmeyen araç çağrısı geldi.")
        return m
    }
}

internal class LiveTurn(private val tag:String) {
    private val text = StringBuilder()
    private var tokens:Int? = null
    fun accept(m:JsonObject):Reply? {
        val content = m["serverContent"]?.jsonObject ?: return null
        tokens = m.tokens() ?: tokens
        if (content["interrupted"]?.jsonPrimitive?.boolean == true) throw Issue("Live yanıtı kesildi.")
        content["modelTurn"]?.jsonObject?.get("parts")?.jsonArray?.let { text.append(finalText(it)) }
        require(text.length < 64000)
        if (content["turnComplete"]?.jsonPrimitive?.boolean != true) return null
        val wire = text.toString().trim()
        // Only unwrap a single complete JSON fence. Never salvage a truncated document.
        val raw = if (wire.startsWith("```json\n") && wire.endsWith("\n```"))
            wire.removePrefix("```json\n").removeSuffix("\n```") else wire
        val actual = Json.parseToJsonElement(raw).jsonObject["turn"]?.jsonPrimitive
        if (actual?.isString != true || actual.content != tag) throw Issue("Live yanıtı kareyle eşleşmedi.")
        return Reply(SceneParser.parse(raw),tokens,raw,null)
    }
}

class RoboticsLive internal constructor(private val key:String,
    private val factory:WebSocket.Factory = Gemini.http,
    private val now:() -> Long = ::clock) : VisionProvider {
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
            if (!webSocket.send(LiveWire.setup().toString())) fail(Issue("Live kurulumu gönderilemedi."))
        }
        override fun onMessage(webSocket: WebSocket,text:String) {
            if (text.length > 256000 || inbox.trySend(text).isFailure) {
                fail(Issue("Live yanıt sınırı aşıldı."))
                webSocket.cancel()
            }
        }
        override fun onMessage(webSocket:WebSocket,bytes:ByteString) = onMessage(webSocket,bytes.utf8())
        override fun onClosing(webSocket:WebSocket,code:Int,reason:String) {
            fail(Issue("Live bağlantısı kapandı ($code). Model erişimini ve kotayı kontrol edin."))
            webSocket.cancel()
        }
        override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?) {
            if (failure == null) fail(response?.let { httpIssue(it.code) } ?: Issue("Live bağlantısı kurulamadı veya kesildi."))
        }
    }
    override suspend fun open() {
        check(socket == null)
        val req = Request.Builder().url(Model.LIVE.endpoint).header("x-goog-api-key",key).build()
        socket = factory.newWebSocket(req, listener)
        withTimeoutOrNull(15_000) {
            val message = LiveWire.message(inbox.receive())
            if (message["setupComplete"] !is JsonObject) throw Issue("Live kurulum onayı gelmedi.")
            true
        } ?: throw Issue("Live kurulum süresi doldu.")
    }
    override suspend fun analyze(jpeg:ByteArray,mode:Mode,question:String):Reply {
        val tag = UUID.randomUUID().toString().take(8)
        val turn = LiveTurn(tag)
        val packet = LiveWire.turn(jpeg,Prompt.task(mode,question),tag).toString()
        delay(cooldown(now()))
        currentCoroutineContext().ensureActive()
        failure?.let { throw it }
        if (socket?.send(packet) != true) throw Issue("Live karesi gönderilemedi.")
        lastSend = now()
        return withTimeoutOrNull(45_000) {
            var reply:Reply? = null
            while (reply == null) reply = turn.accept(LiveWire.message(inbox.receive()))
            reply
        } ?: throw Issue("Live yanıt süresi doldu.")
    }
    override fun close() {
        socket?.cancel()
        socket = null
        inbox.cancel()
    }
}
