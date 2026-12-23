package dev.adim.lab.objects

import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.adim.core.objects.ObjectFrame
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class V3ObjectDetectorTest {
    @Test fun androidCpuMatchesExportReference() {
        val instrument = InstrumentationRegistry.getInstrumentation()
        val expected = instrument.context.assets.open("reference/objects-v3-expected.json")
            .bufferedReader().use { JSONObject(it.readText()) }
        val bitmap = instrument.context.assets.open("reference/objects-v3-input.png").use {
            requireNotNull(BitmapFactory.decodeStream(it))
        }
        try {
            val frame = ObjectFrame(42, SystemClock.elapsedRealtimeNanos(), bitmap.width, bitmap.height)
            V3ObjectDetector.open(instrument.targetContext).use { detector ->
                val actual = detector.detect(bitmap, frame)
                assertEquals(frame, actual.frame)
                assertEquals(expected.getString("model_sha256"), actual.modelId)
                assertTrue(actual.inferenceNs > 0)
                val rows = expected.getJSONArray("detections")
                assertTrue("Pozitif Android referansı gerekli", rows.length() > 0)
                assertEquals(rows.length(), actual.detections.size)
                val remaining = actual.detections.toMutableList()
                for (index in 0 until rows.length()) {
                    val row = rows.getJSONArray(index)
                    val found = remaining.firstOrNull { obj ->
                        obj.label.ordinal == row.getInt(5) && abs(obj.confidence - row.getDouble(4)) <= .002 &&
                            listOf(obj.box.left, obj.box.top, obj.box.right, obj.box.bottom).indices.all { k ->
                                val coordinate = listOf(obj.box.left, obj.box.top, obj.box.right, obj.box.bottom)[k]
                                abs(coordinate - row.getDouble(k)) <= .002
                            }
                    }
                    assertNotNull("Android kutusu referansla eşleşmedi", found)
                    remaining.remove(found)
                }
            }
        } finally { bitmap.recycle() }
    }
}
