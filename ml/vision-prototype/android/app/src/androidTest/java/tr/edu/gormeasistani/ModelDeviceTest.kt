package tr.edu.gormeasistani

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject
import java.io.File
import android.graphics.BitmapFactory
import org.junit.Assert.assertTrue

@RunWith(AndroidJUnit4::class)
class ModelDeviceTest {
    @Test fun modelsRunOnAndroidAndMatchReference() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val report = JSONObject().put("device", android.os.Build.MODEL)
        val bitmap = context.assets.open("sample.jpg").use { BitmapFactory.decodeStream(it) }
        try {
            for (name in listOf("yolo", "yoloe", "depth")) {
                MobileModel(context, name).use { model ->
                    report.put(name, model.benchmark(30))
                    // Exercise Android RGB resize/normalization and reused input tensor too.
                    val result = model.run(bitmap)
                    if (name != "depth") assertTrue(result.boxes.any { it.classId == 5 })
                    else assertTrue(result.depth!!.size == 252 * 336 && result.depth.all { it.isFinite() && it >= 0 })
                    report.getJSONObject(name).put("bitmap_pipeline_passed", true).put("bitmap_pipeline_ms", result.totalMs)
                }
            }
        } finally { bitmap.recycle() }
        File(context.getExternalFilesDir(null), "instrumentation-benchmark.json").writeText(report.toString(2))
    }
}
