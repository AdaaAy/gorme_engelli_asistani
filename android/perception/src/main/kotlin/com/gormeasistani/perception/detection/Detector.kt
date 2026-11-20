package com.gormeasistani.perception.detection

import com.gormeasistani.perception.frame.Frame
import com.gormeasistani.perception.frame.NormRect

/** Açık karar: YOLO11n / YOLO26n / MobileNet SSD karşılaştırılacak. */
interface Detector : AutoCloseable {
    val modelInfo: ModelInfo

    suspend fun detect(frame: Frame): DetectionResult
}

data class ModelInfo(val name: String, val version: String, val engineId: String)

/** Model sınıfları bu ortak listeye eşlenir; risk mantığı model değişince değişmesin. */
enum class ObstacleClass { PERSON, BICYCLE, CAR, BUS, MOTORCYCLE, POLE, BENCH, CHAIR, STAIRS, CURB, HOLE, OTHER }

data class Detection(
    val label: ObstacleClass,
    val confidence: Float,
    val box: NormRect,
    val modelLabel: String = label.name,
)

data class DetectionResult(
    val frameTimestampNs: Long,
    val detections: List<Detection>,
    val inferenceMs: Float,
)
