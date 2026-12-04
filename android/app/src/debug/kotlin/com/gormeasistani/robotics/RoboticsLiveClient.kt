package com.gormeasistani.robotics

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import com.gormeasistani.R
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Yalnızca debug deneyinde kullanılır. Tüm durum değişimleri ana iş parçacığındadır. */
internal class RoboticsLiveClient(
    private val instruction: String,
    private val prompt: String,
    private val onStatus: (Int, Int?) -> Unit,
    private val onResult: (String, LiveTurnGate.Timing) -> Unit,
) {
    companion object { const val MODEL = "gemini-robotics-er-2-streaming-preview" }

    private val handler = Handler(Looper.getMainLooper())
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(10, TimeUnit.SECONDS)
        .build()
    private val gate = LiveTurnGate(SystemClock::elapsedRealtime)
    private var socket: WebSocket? = null
    private var token = 0L
    private val answer = StringBuilder()
    private val watchdog = object : Runnable {
        override fun run() {
            if (gate.timedOut()) fail(R.string.robotics_timeout)
            else if (gate.current(token)) handler.postDelayed(this, 500)
        }
    }

    fun connect(key: String) {
        disconnect()
        token = gate.begin()
        val connection = token
        onStatus(R.string.robotics_connecting, null)
        val url = "https://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
            .toHttpUrl().newBuilder().scheme("https").addQueryParameter("key", key).build()
        // URL ve Throwable günlüğe yazılmaz: sorgu parametresi API anahtarı içerir.
        socket = http.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            private fun dispatch(action: () -> Unit) {
                handler.post { if (gate.current(connection)) action() }
            }
            override fun onOpen(webSocket: WebSocket, response: Response) = dispatch {
                val setup = JSONObject().put("setup", JSONObject()
                    .put("model", "models/$MODEL")
                    .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("TEXT")))
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", instruction)))))
                if (!webSocket.send(setup.toString())) fail(R.string.robotics_connection_failed)
            }
            override fun onMessage(webSocket: WebSocket, text: String) = dispatch { receive(text, connection) }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) = dispatch { receive(bytes.utf8(), connection) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = dispatch {
                fail(R.string.robotics_connection_failed, response?.code)
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) = dispatch {
                fail(R.string.robotics_closed, code)
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = dispatch {
                fail(R.string.robotics_closed, code)
            }
        })
        handler.postDelayed(watchdog, 500)
    }

    fun canSend() = gate.canSend(token)

    fun sendFrame(jpeg: ByteArray, capturedAt: Long) {
        if (!gate.sent(token, capturedAt)) return
        answer.clear()
        val video = JSONObject().put("realtimeInput", JSONObject().put("video", JSONObject()
            .put("mimeType", "image/jpeg").put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP))))
        val text = JSONObject().put("realtimeInput", JSONObject().put("text", prompt))
        if (socket?.send(video.toString()) != true || socket?.send(text.toString()) != true) {
            fail(R.string.robotics_connection_failed)
        } else onStatus(R.string.robotics_waiting, null)
    }

    private fun receive(raw: String, connection: Long) {
        try {
            val message = JSONObject(raw)
            if (message.has("error")) {
                fail(R.string.robotics_connection_failed,
                    message.optJSONObject("error")?.optInt("code")?.takeIf { it > 0 })
                return
            }
            if (message.has("toolCall") || message.has("goAway")) {
                fail(R.string.robotics_protocol_error)
                return
            }
            if (message.has("setupComplete")) {
                gate.ready(connection)
                onStatus(R.string.robotics_ready, null)
            }
            val content = message.optJSONObject("serverContent") ?: return
            if (content.optBoolean("interrupted")) {
                fail(R.string.robotics_interrupted)
                return
            }
            val parts = content.optJSONObject("modelTurn")?.optJSONArray("parts")
            if (parts != null && gate.phase == LiveTurnGate.Phase.WAITING) {
                for (index in 0 until parts.length()) {
                    val part = parts.getJSONObject(index)
                    val text = part.optString("text")
                    if (!part.optBoolean("thought") && text.isNotBlank()) {
                        gate.text(connection)
                        if (answer.length + text.length > 8_000) {
                            fail(R.string.robotics_protocol_error)
                            return
                        }
                        answer.append(text)
                    }
                }
            }
            if (content.optBoolean("turnComplete")) {
                gate.complete(connection)?.let { timing ->
                    onResult(answer.toString(), timing)
                    onStatus(R.string.robotics_ready, null)
                }
            }
        } catch (_: Exception) { fail(R.string.robotics_protocol_error) }
    }

    private fun fail(message: Int, code: Int? = null) {
        disconnect()
        onStatus(message, code)
    }

    fun disconnect() {
        gate.close()
        handler.removeCallbacks(watchdog)
        socket?.cancel()
        socket = null
        answer.clear()
    }

    fun destroy() {
        disconnect()
        http.dispatcher.executorService.shutdown()
        http.connectionPool.evictAll()
    }
}
