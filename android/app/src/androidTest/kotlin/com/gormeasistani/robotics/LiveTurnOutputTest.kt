package com.gormeasistani.robotics

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LiveTurnOutputTest {
    @Test fun imageAndPromptShareOneExplicitUserTurn() {
        val message = LiveFrameTurn.create("encoded-frame", "question")
        assertFalse(message.has("realtimeInput"))
        val content = message.getJSONObject("clientContent")
        assertTrue(content.getBoolean("turnComplete"))
        val turns = content.getJSONArray("turns")
        assertEquals(1, turns.length())
        assertEquals("user", turns.getJSONObject(0).getString("role"))
        val parts = turns.getJSONObject(0).getJSONArray("parts")
        assertEquals("image/jpeg", parts.getJSONObject(0).getJSONObject("inlineData").getString("mimeType"))
        assertEquals("encoded-frame", parts.getJSONObject(0).getJSONObject("inlineData").getString("data"))
        assertEquals("question", parts.getJSONObject(1).getString("text"))
    }

    @Test fun splitTextPreservesSpacesAndExcludesThoughtsFromAnswerAndReport() {
        val output = LiveTurnOutput()
        var textEvents = 0
        output.consume(JSONObject("""{"modelTurn":{"parts":[{"thought":true,"text":"private-thought"},{"text":"visible"},{"text":" "}]}}""")) { textEvents++ }
        output.consume(JSONObject("""{"modelTurn":{"parts":[{"text":"answer"}]},"turnComplete":true,"generationComplete":true,"interactionStatus":"IDLE"}""")) { textEvents++ }
        assertEquals("visible answer", output.answer())
        assertEquals(2, textEvents)
        val diagnostic = output.diagnostics()
        assertEquals(1, diagnostic.getInt("thoughtParts"))
        assertEquals(3, diagnostic.getInt("visibleTextParts"))
        assertTrue(diagnostic.getBoolean("generationCompleteSeen"))
        assertFalse(diagnostic.toString().contains("private-thought"))
        assertFalse(diagnostic.toString().contains("visible" + " answer"))
    }

    @Test fun transcriptionIsUsedWithoutModelPartsAndItsContentStaysOutOfReport() {
        val output = LiveTurnOutput()
        output.consume(JSONObject("""{"modelTurn":{"parts":[{"inlineData":{"data":"private-media","mimeType":"audio/pcm"}}]},"outputTranscription":{"text":"private-transcript"},"waitingForInput":true,"interactionStatus":"private-value","turnComplete":true}""")) {}
        assertEquals("private-transcript", output.answer())
        val diagnostic = output.diagnostics()
        assertEquals(1, diagnostic.getInt("inlineDataParts"))
        assertEquals(1, diagnostic.getInt("outputTranscriptionMessages"))
        assertEquals("private-transcript".length, diagnostic.getInt("outputTranscriptionCharacters"))
        assertEquals("outputTranscription", diagnostic.getString("answerSource"))
        assertTrue(diagnostic.getBoolean("waitingForInputSeen"))
        assertEquals("UNREPORTED", diagnostic.getString("interactionStatus"))
        assertFalse(diagnostic.toString().contains("private-"))
    }

    @Test fun splitTranscriptionPreservesSpacesAndSignalsFirstText() {
        val output = LiveTurnOutput()
        var events = 0
        for (chunk in listOf("Otobüs", " ", "619")) {
            output.consume(JSONObject().put("outputTranscription", JSONObject().put("text", chunk))) { events++ }
        }
        assertEquals("Otobüs 619", output.answer())
        assertEquals(2, events)
    }

    @Test fun modelTextTakesPriorityWithoutDuplicatingTranscription() {
        val output = LiveTurnOutput()
        output.consume(JSONObject("""{"outputTranscription":{"text":"transcript"},"modelTurn":{"parts":[{"text":"model-answer"}]}}""")) {}
        assertEquals("model-answer", output.answer())
        assertEquals("modelTurn", output.diagnostics().getString("answerSource"))
    }

    @Test fun emptyTranscriptionDoesNotCountAsAnAnswer() {
        val output = LiveTurnOutput()
        var events = 0
        output.consume(JSONObject("""{"outputTranscription":{"finished":true},"turnComplete":true}""")) { events++ }
        assertEquals("", output.answer())
        assertEquals(0, events)
        assertEquals("empty", output.diagnostics().getString("answerSource"))
    }

    @Test fun oversizedTextIsRejected() {
        val output = LiveTurnOutput()
        try {
            output.consume(JSONObject().put("modelTurn", JSONObject().put("parts", org.json.JSONArray()
                .put(JSONObject().put("text", "a".repeat(8_001)))))) {}
            fail("Oversized answer accepted")
        } catch (_: IllegalStateException) {
            assertEquals("", output.answer())
        }
    }
}
