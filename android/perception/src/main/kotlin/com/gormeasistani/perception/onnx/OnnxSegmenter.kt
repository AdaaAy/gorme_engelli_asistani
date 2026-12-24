package com.gormeasistani.perception.onnx

import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import com.gormeasistani.perception.frame.Frame
import com.gormeasistani.perception.segmentation.SegmentationResult
import com.gormeasistani.perception.segmentation.Segmenter
import com.gormeasistani.perception.segmentation.Surface
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.math.roundToInt

/** Adım Lab SANPO sözleşmesi. Aday seçimi, üretim modeli onayı değildir. */
enum class SemanticCandidate(val file: String, val sha256: String) {
    PP("pp-sanpo-e03.onnx", "24f53a7007565befc24712213e4f78279aa8ce0db85317ab4b63593423b76943"),
    YOLO("yolo-sanpo-e07.onnx", "86c9c3d9e8832737d356bbc251cc6d21d2fc2f93e0012f05852d9086cc12e50f"),
}

/** Mevcut Engine'in CPU yolu: RGB, ImageNet, letterbox, NCHW → SANPO INT32. Seri çağrılır. */
class OnnxSegmenter(context: Context, candidate: SemanticCandidate) : Segmenter {
    override val id = "${candidate.name}:${candidate.sha256}"
    private val env = OrtEnvironment.getEnvironment()
    private val shape = longArrayOf(1, 3, H.toLong(), W.toLong())
    private val session: OrtSession = run {
        val target = File(context.filesDir, candidate.file)
        fun digest(file: File): String {
            val sha = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { stream ->
                val buffer = ByteArray(65536)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    sha.update(buffer, 0, n)
                }
            }
            return sha.digest().joinToString("") { "%02x".format(it) }
        }
        if (!target.exists() || digest(target) != candidate.sha256) {
            val part = File.createTempFile("semantic-", ".part", context.filesDir)
            try {
                context.assets.open(candidate.file).use { input -> part.outputStream().use { input.copyTo(it) } }
                check(digest(part) == candidate.sha256) { "Semantik model özeti eşleşmedi" }
                android.system.Os.rename(part.absolutePath, target.absolutePath)
            } finally { part.delete() }
        }
        OrtSession.SessionOptions().use { options ->
            options.setIntraOpNumThreads(2)
            options.setInterOpNumThreads(1)
            options.addConfigEntry("session.intra_op.allow_spinning", "0")
            env.createSession(target.absolutePath, options)
        }.also { opened ->
            try {
                check(opened.inputNames.size == 1 && opened.outputNames.size == 1)
                val input = opened.inputInfo.values.single().info as TensorInfo
                val output = opened.outputInfo.values.single().info as TensorInfo
                check(input.type == OnnxJavaType.FLOAT && input.shape.contentEquals(shape))
                check(output.type == OnnxJavaType.INT32 && output.shape.contentEquals(longArrayOf(1, H.toLong(), W.toLong())))
            } catch (error: Throwable) { opened.close(); throw error }
        }
    }
    private val image = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(image)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pixels = IntArray(W * H)
    private val floats = ByteBuffer.allocateDirect(W * H * 12).order(ByteOrder.nativeOrder()).asFloatBuffer()
    private val means = floatArrayOf(.485f, .456f, .406f)
    private val stds = floatArrayOf(.229f, .224f, .225f)

    override suspend fun segment(frame: Frame): SegmentationResult = frame.withUprightBitmap { bitmap ->
        val scale = minOf(W.toDouble() / bitmap.width, H.toDouble() / bitmap.height)
        val w = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val h = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        val left = (W - w) / 2
        val top = (H - h) / 2
        canvas.apply {
            drawColor(0xff727272.toInt())
            drawBitmap(bitmap, null, Rect(left, top, left + w, top + h), paint)
        }
        image.getPixels(pixels, 0, W, 0, 0, W, H)
        floats.clear()
        for (c in 0..2) for (pixel in pixels) {
            floats.put(((pixel ushr (16 - 8 * c) and 255) / 255f - means[c]) / stds[c])
        }
        floats.rewind()
        OnnxTensor.createTensor(env, floats, shape).use { tensor ->
            session.run(mapOf(session.inputNames.single() to tensor)).use { output ->
                val ids = (output[0] as OnnxTensor).intBuffer
                // Tüm çıktı etiketleri doğrulanır; padding içindeki bozuk değer de reddedilir.
                for (index in 0 until W * H) {
                    val value = ids.get(index)
                    require(value in 0..7) { "Geçersiz SANPO etiketi: $value" }
                }
                val mw = (256.0 * bitmap.width / maxOf(bitmap.width, bitmap.height)).roundToInt().coerceAtLeast(1)
                val mh = (256.0 * bitmap.height / maxOf(bitmap.width, bitmap.height)).roundToInt().coerceAtLeast(1)
                SegmentationResult(frame.timestampNs, bitmap.width, bitmap.height, mw, mh,
                    List(mw * mh) { i ->
                        val x = (left + (i % mw + .5) * w / mw).toInt().coerceIn(0, W - 1)
                        val y = (top + (i / mw + .5) * h / mh).toInt().coerceIn(0, H - 1)
                        Surface.entries[ids.get(y * W + x)]
                    })
            }
        }
    }

    override fun close() {
        try { session.close() } finally { image.recycle() }
    }
    private companion object { const val W = 512; const val H = 288 }
}
