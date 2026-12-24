package com.gormeasistani.perception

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
import java.nio.ByteBuffer

fun testFrame(timestampNs: Long, readyAtNs: Long? = null): Frame =
    Frame(timestampNs, width = 1, height = 1, rotationDegrees = 0, PixelFormat.RGBA_8888, ByteBuffer.allocate(4), readyAtNs)

/** Kutu, verilen yatay merkez etrafında küçük bir dikdörtgen. */
fun obstacle(label: ObstacleClass, confidence: Float, centerX: Float = 0.5f) =
    Detection(label, confidence, NormRect(centerX - 0.05f, 0.4f, centerX + 0.05f, 0.6f))

fun detectionResult(timestampNs: Long, vararg detections: Detection) =
    DetectionResult(timestampNs, detections.toList(), inferenceMs = 0f)

/** Kutuya göre mesafe veren sahte derinlik haritası; null = güvenilir mesafe yok. */
class FakeDepthMap(
    override val frameTimestampNs: Long = 0,
    private val distance: (NormRect) -> Meters?,
) : DepthMap {
    override fun distanceIn(box: NormRect): Meters? = distance(box)
}

fun constantDepth(meters: Double?, frameTs: Long = 0) =
    FakeDepthMap(frameTs) { meters?.let { Meters(it) } }

class FakeDetector(private val onDetect: suspend (Frame) -> DetectionResult) : Detector {
    override val modelInfo = ModelInfo("fake", "0", "fake-engine")
    override suspend fun detect(frame: Frame): DetectionResult = onDetect(frame)
    override fun close() = Unit
}

class FakeDepthProvider(private val onEstimate: suspend (Frame) -> DepthMap?) : DepthProvider {
    override val id = "fake-depth"
    override val kind = DepthKind.METRIC
    override suspend fun availability(): Availability = Availability.Supported
    override suspend fun estimate(frame: Frame): DepthMap? = onEstimate(frame)
    override fun close() = Unit
}
