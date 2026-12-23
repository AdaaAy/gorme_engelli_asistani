package com.gormeasistani.core.safety

import com.gormeasistani.core.model.Direction
import com.gormeasistani.core.model.Meters

enum class Risk { LOW, MEDIUM, HIGH, CRITICAL }

/**
 * Algılama hattının kullanıcıya verdiği tek çıktı türü. `core`'da durur, böylece
 * `audio` ve `app` modülleri `perception`'a bağımlı olmadan bunu seslendirebilir.
 */
sealed interface Guidance {
    /** Hangi kareye dayanarak üretildi; uçtan uca gecikme ölçümü için. */
    val sourceFrameTimestampNs: Long

    /** Ölçüm oturumunda üretim anında atanan kimlik; risk kararını etkilemez. */
    val decisionId: String?

    /** Birkaç kare boyunca tutarlı görülen engel. */
    data class Warn(
        override val sourceFrameTimestampNs: Long,
        val level: Risk,
        val direction: Direction,
        /** Mesafe güvenilir değilse null; tahmini mesafe asla uydurulmaz. */
        val distance: Meters?,
        override val decisionId: String? = null,
    ) : Guidance

    /**
     * Güvenli varsayılan: model emin değilse, kamera kapalı/karanlıksa veya kareler gecikiyorsa
     * yön ÖNERİLMEZ. Kullanıcıya "dur ve çevreyi tara" denir.
     */
    data class StopAndScan(
        override val sourceFrameTimestampNs: Long,
        val reason: Reason,
        /** Watchdog/kaynak hatası bir analiz karesinden türemez. */
        val frameBased: Boolean = true,
        override val decisionId: String? = null,
    ) : Guidance {
        enum class Reason {
            LOW_CONFIDENCE,
            CAMERA_UNAVAILABLE,
            PIPELINE_STALLED,
            POOR_VISIBILITY,

            /** Engel görüldü ama güvenilir mesafe yok; yön/risk seviyesi verilemez. */
            DEPTH_UNAVAILABLE,
        }
    }

    data class Clear(
        override val sourceFrameTimestampNs: Long,
        override val decisionId: String? = null,
    ) : Guidance
}
