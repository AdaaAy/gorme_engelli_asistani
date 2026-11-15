package com.gormeasistani.perception.depth

import com.gormeasistani.core.model.Meters
import com.gormeasistani.perception.frame.Frame
import com.gormeasistani.perception.frame.NormRect

/**
 * Birincil aday: Depth Anything V2 Small (iki cihazda da çalışır).
 * ARCore yalnızca destekleyen cihazda, isteğe bağlı ve kalibrasyon/referans amaçlı
 * (bkz. docs/adr/0001-derinlik-arcore-vs-depth-anything-v2.md).
 */
interface DepthProvider : AutoCloseable {
    val id: String
    val kind: DepthKind

    /** Cihazda çalışıp çalışamayacağı. Desteklenmiyorsa uygulama çökmez, sağlayıcı atlanır. */
    suspend fun availability(): Availability

    /** Tahmin üretilemezse null. */
    suspend fun estimate(frame: Frame): DepthMap?
}

enum class DepthKind {
    /** Gerçek metre (ARCore). */
    METRIC,

    /** Göreli derinlik (monoküler modeller); metreye çevirmek için kalibrasyon gerekir. */
    RELATIVE,
}

sealed interface Availability {
    data object Supported : Availability
    data class Unsupported(val reason: String) : Availability
}

interface DepthMap {
    val frameTimestampNs: Long

    /** Kutu içindeki temsilî mesafe. Güvenilir değilse null; asla tahmin uydurulmaz. */
    fun distanceIn(box: NormRect): Meters?
}
