package dev.adim.lab.objects

import ai.onnxruntime.*
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import dev.adim.core.objects.*
import org.json.JSONObject
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/** Dik kaynak Bitmap yalnız çağrı boyunca ödünç alınır. Oluşturma/çalıştırma/kapatma worker'da yapılır. */
interface ObjectDetector : Closeable {
    fun detect(bitmap: Bitmap, frame: ObjectFrame): ObjectResult
}

/** Semantik Engine ve onun model dosyalarından bağımsız CPU çalıştırıcısı. */
class V3ObjectDetector private constructor(
    private val session: OrtSession,
    private val options: OrtSession.SessionOptions,
    private val modelId: String,
    private val inputName: String,
) : ObjectDetector {
    private var closed = false

    override fun detect(bitmap: Bitmap, frame: ObjectFrame): ObjectResult {
        check(!closed)
        require(bitmap.width == frame.width && bitmap.height == frame.height)
        val geometry = ObjectLetterbox(frame.width, frame.height, INPUT_SIZE)
        val scratch = Bitmap.createBitmap(INPUT_SIZE, INPUT_SIZE, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(scratch)
            canvas.drawColor(0xff727272.toInt())
            canvas.drawBitmap(bitmap, null, Rect(geometry.left, geometry.top,
                geometry.left + geometry.resizedWidth, geometry.top + geometry.resizedHeight),
                Paint(Paint.FILTER_BITMAP_FLAG))
            val pixels = IntArray(INPUT_SIZE * INPUT_SIZE)
            scratch.getPixels(pixels, 0, INPUT_SIZE, 0, 0, INPUT_SIZE, INPUT_SIZE)
            val buffer = ByteBuffer.allocateDirect(pixels.size * 3 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
            for (shift in intArrayOf(16, 8, 0)) for (pixel in pixels) {
                buffer.put(((pixel ushr shift) and 255) / 255f)
            }
            buffer.rewind()
            OnnxTensor.createTensor(OrtEnvironment.getEnvironment(), buffer,
                longArrayOf(1, 3, INPUT_SIZE.toLong(), INPUT_SIZE.toLong())).use { input ->
                val start = SystemClock.elapsedRealtimeNanos()
                session.run(mapOf(inputName to input)).use { output ->
                    val inferred = SystemClock.elapsedRealtimeNanos()
                    @Suppress("UNCHECKED_CAST")
                    val batch = output[0].value as Array<Array<FloatArray>>
                    check(batch.size == 1)
                    val detections = decodeObjects(batch[0], geometry)
                    return ObjectResult(frame, SystemClock.elapsedRealtimeNanos(), modelId,
                        inferred - start, detections)
                }
            }
        } finally { scratch.recycle() }
    }

    override fun close() {
        if (!closed) {
            closed = true
            try { session.close() } finally { options.close() }
        }
    }

    companion object {
        const val INPUT_SIZE = 640

        fun open(context: Context): V3ObjectDetector {
            val assets = context.applicationContext.assets
            val config = assets.open("objects/v3.json").bufferedReader().use { JSONObject(it.readText()) }
            require(config.getInt("schema") == 1 && config.getInt("input_size") == INPUT_SIZE)
            require(config.getString("layout") == "xyxy_score_class")
            require(config.getDouble("threshold") == .25)
            val labels = config.getJSONArray("labels")
            require((0 until labels.length()).map(labels::getString) == ObjectLabel.entries.map { it.sourceName })
            val bytes = assets.open("objects/v3.onnx").use { it.readBytes() }
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString("") { "%02x".format(it) }
            require(digest == config.getString("sha256")) { "Object model hash mismatch" }
            val options = OrtSession.SessionOptions().apply {
                setIntraOpNumThreads(2)
                setInterOpNumThreads(1)
                addConfigEntry("session.intra_op.allow_spinning", "0")
                addConfigEntry("session.inter_op.allow_spinning", "0")
            }
            var session: OrtSession? = null
            try {
                session = OrtEnvironment.getEnvironment().createSession(bytes, options)
                require(session.inputInfo.size == 1 && session.outputInfo.size == 1)
                val input = session.inputInfo.values.single().info as TensorInfo
                val output = session.outputInfo.values.single().info as TensorInfo
                require(input.type == OnnxJavaType.FLOAT && input.shape.contentEquals(longArrayOf(1, 3, 640, 640)))
                require(output.type == OnnxJavaType.FLOAT && output.shape.size == 3 &&
                    output.shape[0] == 1L && output.shape[1] in 1..300 && output.shape[2] == 6L)
                return V3ObjectDetector(session, options, digest, session.inputNames.single())
            } catch (error: Throwable) {
                try { session?.close() } finally { options.close() }
                throw error
            }
        }
    }
}
