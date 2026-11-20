package com.gormeasistani.perception.onnx

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import com.gormeasistani.core.metrics.LatencyRecorder
import com.gormeasistani.core.metrics.NoOpLatencyRecorder
import com.gormeasistani.core.metrics.PipelineStage
import com.gormeasistani.core.time.MonotonicClock
import com.gormeasistani.core.time.SystemMonotonicClock
import com.gormeasistani.core.model.Meters
import com.gormeasistani.perception.depth.Availability
import com.gormeasistani.perception.depth.DepthKind
import com.gormeasistani.perception.depth.DepthMap
import com.gormeasistani.perception.depth.DepthProvider
import com.gormeasistani.perception.detection.Detection
import com.gormeasistani.perception.detection.DetectionResult
import com.gormeasistani.perception.detection.Detector
import com.gormeasistani.perception.detection.ModelInfo
import com.gormeasistani.perception.detection.ObstacleClass
import com.gormeasistani.perception.frame.Frame
import com.gormeasistani.perception.frame.NormRect
import com.gormeasistani.perception.frame.PixelFormat

class OnnxDetector(
    context: Context,
    kind: String,
    private val clock: MonotonicClock = SystemMonotonicClock,
    private val latency: LatencyRecorder = NoOpLatencyRecorder,
) : Detector {
    private val model = MobileModel(context.applicationContext, kind)
    override val modelInfo = ModelInfo(kind, model.hash, "onnx-cpu")

    override suspend fun detect(frame: Frame): DetectionResult = frame.withUprightBitmap { bitmap ->
        detectBitmap(bitmap, frame.timestampNs)
    }

    fun detectBitmap(bitmap: Bitmap, timestampNs: Long): DetectionResult {
        val result = model.run(bitmap, clock)
        latency.record(timestampNs, PipelineStage.MODEL_INFERENCE_STARTED, result.inferenceStartedAtNs)
        latency.record(timestampNs, PipelineStage.MODEL_INFERENCE_FINISHED, result.inferenceFinishedAtNs)
        return DetectionResult(timestampNs, result.boxes.map { box ->
            Detection(
                obstacleClasses[box.label] ?: ObstacleClass.OTHER,
                box.score,
                NormRect(box.left / bitmap.width, box.top / bitmap.height,
                    box.right / bitmap.width, box.bottom / bitmap.height),
                modelLabel = box.label,
            )
        }, result.inferMs.toFloat())
    }

    override fun close() = model.close()

    private companion object {
        val obstacleClasses = mapOf(
            "person" to ObstacleClass.PERSON, "bicycle" to ObstacleClass.BICYCLE,
            "car" to ObstacleClass.CAR, "bus" to ObstacleClass.BUS,
            "motorcycle" to ObstacleClass.MOTORCYCLE, "bench" to ObstacleClass.BENCH,
            "chair" to ObstacleClass.CHAIR,
            "Direk" to ObstacleClass.POLE, "Merdiven" to ObstacleClass.STAIRS,
            "Kaldırım kenarı" to ObstacleClass.CURB, "Çukur" to ObstacleClass.HOLE,
            "Açık rögar" to ObstacleClass.HOLE,
        )
    }
}

class OnnxMetricDepth(context: Context) : DepthProvider {
    private val model = MobileModel(context.applicationContext, "depth")
    override val id = model.hash
    override val kind = DepthKind.METRIC
    override suspend fun availability() = Availability.Supported

    override suspend fun estimate(frame: Frame): DepthMap = frame.withUprightBitmap { bitmap ->
        val depth = DepthFrame(frame.timestampNs, model.width, model.height, checkNotNull(model.run(bitmap).depth))
        val width = bitmap.width
        val height = bitmap.height
        object : DepthMap {
            override val frameTimestampNs = frame.timestampNs

            override fun distanceIn(box: NormRect): Meters? {
                val pixels = Box(box.left * width, box.top * height,
                    box.right * width, box.bottom * height, 1f, 0, "")
                return ObjectDepth.estimate(pixels, width, height, depth).meters?.let { Meters(it.toDouble()) }
            }
        }
    }

    override fun close() = model.close()
}

private inline fun <T> Frame.withUprightBitmap(block: (Bitmap) -> T): T {
    require(format == PixelFormat.RGBA_8888)
    val raw = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
        raw.copyPixelsFromBuffer(pixels.asReadOnlyBuffer())
        if (rotationDegrees == 0) return block(raw)
        val upright = Bitmap.createBitmap(raw, 0, 0, width, height,
            Matrix().apply { postRotate(rotationDegrees.toFloat()) }, true)
        try {
            return block(upright)
        } finally {
            if (upright !== raw) upright.recycle()
        }
    } finally {
        raw.recycle()
    }
}
