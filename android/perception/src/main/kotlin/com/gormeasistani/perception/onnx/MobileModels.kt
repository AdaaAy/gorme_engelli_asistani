package com.gormeasistani.perception.onnx

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import com.gormeasistani.core.time.MonotonicClock
import com.gormeasistani.core.time.SystemMonotonicClock
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

internal data class ModelOutput(
    val boxes: List<Box>,
    val depth: FloatArray?,
    val inferenceStartedAtNs: Long,
    val inferenceFinishedAtNs: Long,
) {
    val inferMs get() = (inferenceFinishedAtNs - inferenceStartedAtNs) / 1e6
}

internal class MobileModel(private val context: Context, val kind: String, val threads: Int = 2) : AutoCloseable {
    val manifest = JSONObject(context.assets.open("models.json").bufferedReader().use { it.readText() })
    private val description = manifest.getJSONObject("models").getJSONObject(kind)
    val hash: String = description.getString("sha256")
    private val isDetector = kind != "depth"
    val width = description.getJSONArray("input_shape").getInt(3)
    val height = description.getJSONArray("input_shape").getInt(2)
    private val environment = OrtEnvironment.getEnvironment()
    private val modelFile = copyVerifiedModel()
    private val options = OrtSession.SessionOptions().apply {
        setIntraOpNumThreads(threads)
        setInterOpNumThreads(1)
        setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        addConfigEntry("session.intra_op.allow_spinning", "0")
        addConfigEntry("session.inter_op.allow_spinning", "0")
    }
    private val session = environment.createSession(modelFile.absolutePath, options)
    private val inputName = session.inputNames.first()
    private val floats = ByteBuffer.allocateDirect(3 * width * height * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val input = OnnxTensor.createTensor(environment, floats, longArrayOf(1, 3, height.toLong(), width.toLong()))
    private val scratch = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(scratch)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pixels = IntArray(width * height)
    private val labels = description.optJSONObject("labels") ?: manifest.getJSONObject("labels")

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
            val partial = File.createTempFile(name, ".part", context.filesDir)
            try {
                context.assets.open(name).use { source -> partial.outputStream().use { source.copyTo(it) } }
                check(fileHash(partial) == expected) { "Model dosyası doğrulanamadı: $name" }
                android.system.Os.rename(partial.absolutePath, file.absolutePath)
            } finally {
                if (partial.exists() && !partial.delete()) {
                    android.util.Log.w("OnnxModel", "Geçici model dosyası silinemedi")
                }
            }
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
        val mean = if (isDetector) floatArrayOf(0f, 0f, 0f) else floatArrayOf(.485f, .456f, .406f)
        val std = if (isDetector) floatArrayOf(1f, 1f, 1f) else floatArrayOf(.229f, .224f, .225f)
        for (i in pixels.indices) {
            val pixel = pixels[i]
            val red = ((pixel shr 16) and 255) / 255f
            val green = ((pixel shr 8) and 255) / 255f
            val blue = (pixel and 255) / 255f
            floats.put(i, (red - mean[0]) / std[0])
            floats.put(plane + i, (green - mean[1]) / std[1])
            floats.put(2 * plane + i, (blue - mean[2]) / std[2])
        }
        return geometry
    }

    @Suppress("UNCHECKED_CAST")
    fun run(bitmap: Bitmap, clock: MonotonicClock = SystemMonotonicClock): ModelOutput {
        val geometry = prepare(bitmap)
        val prepared = clock.nowNanos()
        session.run(mapOf(inputName to input)).use { result ->
            val inferred = clock.nowNanos()
            val output = result[0].value as Array<Array<FloatArray>>
            val boxes = if (isDetector) decodeBoxes(output[0], geometry) else emptyList()
            val depth = if (isDetector) null else decodeDepth(output[0])
            return ModelOutput(boxes, depth, prepared, inferred)
        }
    }

    private fun decodeBoxes(rows: Array<FloatArray>, geometry: Letterbox): List<Box> =
        rows.mapNotNull { row ->
            if (!row.all { it.isFinite() } || row[4] < .15f) return@mapNotNull null
            val classId = row[5].toInt()
            val box = Box(geometry.x(row[0]), geometry.y(row[1]), geometry.x(row[2]), geometry.y(row[3]),
                row[4], classId, labels.optString(classId.toString(), "Nesne"))
            box.takeIf { it.right > it.left && it.bottom > it.top }
        }

    private fun decodeDepth(rows: Array<FloatArray>): FloatArray {
        val depth = FloatArray(width * height)
        for (y in 0 until height) rows[y].copyInto(depth, y * width)
        check(depth.all { it.isFinite() && it >= 0 }) { "Geçersiz derinlik çıktısı" }
        return depth
    }

    override fun close() {
        input.close()
        session.close()
        options.close()
        scratch.recycle()
    }
}
