package com.gormeasistani.perception.risk

import com.gormeasistani.core.safety.Guidance
import com.gormeasistani.perception.depth.DepthMap
import com.gormeasistani.perception.detection.DetectionResult

/**
 * Tespit + derinlikten kullanıcıya yönelik `Guidance` üretir. Uygulamaları şu kurallara uymalı:
 *  1. Zamansal tutarlılık: tek karelik tespit doğrudan yön komutuna dönüşmez; engel birkaç
 *     kare boyunca tutarlı görülmeden `Warn` üretilmez.
 *  2. Güvenli varsayılan: güven düşükse, derinlik yoksa veya kareler gecikiyorsa
 *     `Guidance.StopAndScan` döner, yön önerilmez.
 *  3. Durumludur (geçmiş kareleri tutar); tek bir thread'den, kare sırasıyla çağrılmalı.
 */
interface RiskAssessor {
    fun update(detections: DetectionResult, depth: DepthMap?): Guidance

    fun refine(detections: DetectionResult, depth: DepthMap): Guidance? = null

    fun reset()
}
