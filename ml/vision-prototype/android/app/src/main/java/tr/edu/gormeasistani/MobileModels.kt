package tr.edu.gormeasistani

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

data class ModelOutput(val boxes: List<Box>, val depth: FloatArray?, val preMs: Double, val inferMs: Double, val postMs: Double) {
    val totalMs get() = preMs + inferMs + postMs
}

class MobileModel(private val context: Context, val kind: String, val threads: Int = 2) : AutoCloseable {
    val manifest = JSONObject(context.assets.open("models.json").bufferedReader().use { it.readText() })
    private val description = manifest.getJSONObject("models").getJSONObject(kind)
    private val isDetector = kind != "depth"
    val width = description.getJSONArray("input_shape").getInt(3)
    val height = description.getJSONArray("input_shape").getInt(2)
    private val environment = OrtEnvironment.getEnvironment()
    private val options = OrtSession.SessionOptions().apply {
        setIntraOpNumThreads(threads)
        setInterOpNumThreads(1)
        setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        addConfigEntry("session.intra_op.allow_spinning", "0")
        addConfigEntry("session.inter_op.allow_spinning", "0")
    }
    private val modelFile = copyVerifiedModel()
    private val session = environment.createSession(modelFile.absolutePath, options)
    private val inputName = session.inputNames.first()
    private val floats = ByteBuffer.allocateDirect(3 * width * height * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val input = OnnxTensor.createTensor(environment, floats, longArrayOf(1, 3, height.toLong(), width.toLong()))
    private val scratch = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(scratch)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pixels = IntArray(width * height)
    private val labels = description.optJSONObject("labels") ?: manifest.getJSONObject("labels")
    private val translations = mapOf("person" to "Kişi", "bus" to "Otobüs", "car" to "Araba", "truck" to "Kamyon",
        "bicycle" to "Bisiklet", "motorcycle" to "Motosiklet", "chair" to "Sandalye", "dog" to "Köpek", "cat" to "Kedi")

    private fun fileHash(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val block = ByteArray(1024 * 128)
            while (true) {
                val count = stream.read(block)
                if (count < 0) break
                digest.update(block, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun copyVerifiedModel(): File {
        val name = description.getString("file")
        val file = File(context.filesDir, name)
        val expected = description.getString("sha256")
        if (!file.exists() || fileHash(file) != expected) {
            val partial = File(context.filesDir, "$name.part")
            context.assets.open(name).use { source -> partial.outputStream().use { source.copyTo(it) } }
            check(fileHash(partial) == expected) { "Model dosyası doğrulanamadı: $name" }
            partial.copyTo(file, overwrite = true)
            partial.delete()
        }
        return file
    }

    private fun prepare(bitmap: Bitmap): Letterbox {
        val geometry = Letterbox.fit(bitmap.width, bitmap.height, width)
        if (isDetector) {
            canvas.drawColor(Color.rgb(114, 114, 114))
            canvas.drawBitmap(bitmap, null, Rect(geometry.left, geometry.top, geometry.left + geometry.width, geometry.top + geometry.height), paint)
        } else {
            canvas.drawBitmap(bitmap, null, Rect(0, 0, width, height), paint)
        }
        scratch.getPixels(pixels, 0, width, 0, 0, width, height)
        val plane = pixels.size
        val mean = floatArrayOf(.485f, .456f, .406f)
        val std = floatArrayOf(.229f, .224f, .225f)
        for (i in pixels.indices) {
            val pixel = pixels[i]
            val red = ((pixel shr 16) and 255) / 255f
            val green = ((pixel shr 8) and 255) / 255f
            val blue = (pixel and 255) / 255f
            floats.put(i, if (isDetector) red else (red - mean[0]) / std[0])
            floats.put(plane + i, if (isDetector) green else (green - mean[1]) / std[1])
            floats.put(2 * plane + i, if (isDetector) blue else (blue - mean[2]) / std[2])
        }
        return geometry
    }

    @Suppress("UNCHECKED_CAST")
    fun run(bitmap: Bitmap): ModelOutput {
        val begin = SystemClock.elapsedRealtimeNanos()
        val geometry = prepare(bitmap)
        val prepared = SystemClock.elapsedRealtimeNanos()
        session.run(mapOf(inputName to input)).use { result ->
            val inferred = SystemClock.elapsedRealtimeNanos()
            val output = result[0].value as Array<Array<FloatArray>>
            val boxes = ArrayList<Box>()
            var depth: FloatArray? = null
            if (isDetector) {
                for (row in output[0]) {
                    if (row[4] < .35f) continue
                    val label = labels.optString(row[5].toInt().toString(), "Nesne")
                    val box = Box(geometry.x(row[0]), geometry.y(row[1]), geometry.x(row[2]), geometry.y(row[3]),
                        row[4], row[5].toInt(), translations[label] ?: label)
                    if (box.right > box.left && box.bottom > box.top) boxes.add(box)
                }
            } else {
                depth = FloatArray(width * height)
                for (y in 0 until height) output[0][y].copyInto(depth, y * width)
                check(depth.all { it.isFinite() && it >= 0 }) { "Geçersiz derinlik çıktısı" }
            }
            val end = SystemClock.elapsedRealtimeNanos()
            return ModelOutput(boxes, depth, (prepared - begin) / 1e6, (inferred - prepared) / 1e6, (end - inferred) / 1e6)
        }
    }

    fun benchmark(repeats: Int = 30, progress: (Int) -> Unit = {}): JSONObject {
        require(repeats >= 1)
        val bytes = context.assets.open("sample_$kind.bin").use { it.readBytes() }
        val sample = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        floats.position(0)
        floats.put(sample)
        floats.position(0)
        val measurements = ArrayList<Double>()
        var first = 0.0
        var finite = true
        repeat(repeats + 3) { index ->
            val start = SystemClock.elapsedRealtimeNanos()
            session.run(mapOf(inputName to input)).use { output ->
                val elapsed = (SystemClock.elapsedRealtimeNanos() - start) / 1e6
                if (index == 0) {
                    first = elapsed
                    @Suppress("UNCHECKED_CAST")
                    val values = output[0].value as Array<Array<FloatArray>>
                    finite = values[0].all { row -> row.all { it.isFinite() } }
                    if (kind == "depth") {
                        val center = values[0][height / 2][width / 2]
                        check(kotlin.math.abs(center - description.getDouble("sample_center_m")) < .1) { "Android derinlik sayısal kontrolü başarısız" }
                    } else {
                        check(values[0].any { it[4] > .25 && it[5].toInt() == 5 }) { "Android YOLO örnek otobüsü bulamadı" }
                        description.optJSONArray("sample_reference_boxes")?.let { reference ->
                            for (i in 0 until reference.length()) {
                                val row = reference.getJSONArray(i)
                                check(values[0].any { candidate ->
                                    candidate[5].toInt() == row.getInt(5) && candidate[4] > .2f &&
                                        (0..3).all { axis -> kotlin.math.abs(candidate[axis] - row.getDouble(axis)) < 1.0 }
                                }) { "Android YOLOE referans kutu kontrolü başarısız" }
                            }
                        }
                    }
                }
                if (index >= 3) measurements.add(elapsed)
            }
            progress(index + 1)
        }
        check(finite)
        val stats = RollingStats(repeats)
        measurements.forEach(stats::add)
        return JSONObject(stats.snapshot()).put("first_call_ms", first).put("samples_ms", org.json.JSONArray(measurements))
            .put("model", kind).put("threads", threads).put("provider", "CPUExecutionProvider")
            .put("model_sha256", description.getString("sha256")).put("numeric_check_passed", true)
            .put("scope", "prepacked_input_inference_only_no_camera_no_preprocessing")
    }

    override fun close() {
        input.close()
        session.close()
        options.close()
        scratch.recycle()
    }
}
