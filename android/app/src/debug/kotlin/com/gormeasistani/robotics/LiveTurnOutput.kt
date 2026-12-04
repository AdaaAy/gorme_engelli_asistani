package com.gormeasistani.robotics

import org.json.JSONArray
import org.json.JSONObject

internal object LiveFrameTurn {
    /** Görüntü ve istem aynı turdadır; ayrı realtime mesajlarıyla tur sınırı belirsiz bırakılmaz. */
    fun create(encodedJpeg: String, prompt: String): JSONObject = JSONObject().put("clientContent", JSONObject()
        .put("turnComplete", true)
        .put("turns", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray()
            .put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", encodedJpeg)))
            .put(JSONObject().put("text", prompt))))))
}

/** Ham yanıt, düşünce metni ve medya verisini rapora taşımayan sınırlı sayaçlar. */
internal class LiveTurnOutput {
    private val text = StringBuilder()
    private var messages = 0
    private var parts = 0
    private var textParts = 0
    private var thoughtParts = 0
    private var mediaParts = 0
    private var otherParts = 0
    private var transcriptionMessages = 0
    private var generationComplete = false
    private var waitingForInput = false
    private var interactionStatus = "UNREPORTED"

    fun consume(content: JSONObject, onText: () -> Unit) {
        messages++
        generationComplete = generationComplete || content.optBoolean("generationComplete")
        waitingForInput = waitingForInput || content.optBoolean("waitingForInput")
        content.optString("interactionStatus").takeIf {
            it in setOf("INTERACTION_STATUS_UNSPECIFIED", "IN_PROGRESS", "IDLE")
        }?.let { interactionStatus = it }
        if (content.has("outputTranscription")) transcriptionMessages++
        val chunks = content.optJSONObject("modelTurn")?.optJSONArray("parts") ?: return
        for (index in 0 until chunks.length()) {
            val part = chunks.getJSONObject(index)
            parts++
            if (part.has("inlineData")) mediaParts++
            if (part.optBoolean("thought")) {
                thoughtParts++
            } else if (part.has("text")) {
                val chunk = part.getString("text")
                if (chunk.isNotEmpty()) {
                    check(text.length + chunk.length <= 8_000)
                    if (chunk.isNotBlank()) onText()
                    text.append(chunk)
                    textParts++
                }
            } else if (!part.has("inlineData")) otherParts++
        }
    }

    fun answer() = text.toString()

    fun diagnostics(): JSONObject = JSONObject()
        .put("serverContentMessages", messages).put("modelParts", parts)
        .put("visibleTextParts", textParts).put("thoughtParts", thoughtParts)
        .put("inlineDataParts", mediaParts).put("otherParts", otherParts)
        .put("outputTranscriptionMessages", transcriptionMessages)
        .put("generationCompleteSeen", generationComplete).put("waitingForInputSeen", waitingForInput)
        .put("interactionStatus", interactionStatus)
}
