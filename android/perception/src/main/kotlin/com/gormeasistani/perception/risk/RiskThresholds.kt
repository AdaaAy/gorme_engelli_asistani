package com.gormeasistani.perception.risk

import com.gormeasistani.core.model.Direction
import com.gormeasistani.core.model.Meters
import com.gormeasistani.core.safety.Risk
import com.gormeasistani.perception.frame.NormRect
import kotlin.math.abs

/**
 * [TemporalRiskAssessor]'un eşikleri. Bilerek varsayılan değer YOK: değerler seçilen
 * model, derinlik kaynağı ve ölçümle belirlenir; kodda tahmini sayı bırakılmaz.
 *
 * @param confirmedConfidence Bu güven ve üstü: engel adayı.
 * @param uncertainConfidence Bu güven ile [confirmedConfidence] arası: "emin değiliz"
 *   (StopAndScan). Bunun altı yok sayılır.
 * @param windowFrames Zamansal tutarlılık penceresi (kare sayısı).
 * @param requiredHits Penceredeki kaç karede görülürse engel "tutarlı" sayılır.
 * @param criticalWithin Bu mesafe ve yakını CRITICAL.
 * @param highWithin Bu mesafe ve yakını HIGH.
 * @param mediumWithin Bu mesafe ve yakını MEDIUM; daha uzağı LOW.
 * @param aheadHalfWidth Karenin ortasından bu normalize uzaklık (0..0.5) içi: AHEAD.
 * @param slightHalfWidth [aheadHalfWidth] ile bu uzaklık arası: SLIGHT_LEFT/RIGHT; dışı LEFT/RIGHT.
 */
data class RiskThresholds(
    val confirmedConfidence: Float,
    val uncertainConfidence: Float,
    val windowFrames: Int,
    val requiredHits: Int,
    val criticalWithin: Meters,
    val highWithin: Meters,
    val mediumWithin: Meters,
    val aheadHalfWidth: Float,
    val slightHalfWidth: Float,
) {
    init {
        require(confirmedConfidence in 0f..1f) { "confirmedConfidence 0..1: $confirmedConfidence" }
        require(uncertainConfidence in 0f..confirmedConfidence) {
            "uncertainConfidence 0..confirmedConfidence olmalı: $uncertainConfidence"
        }
        require(requiredHits in 1..windowFrames) { "requiredHits 1..windowFrames olmalı: $requiredHits" }
        require(criticalWithin <= highWithin && highWithin <= mediumWithin) {
            "Mesafe eşikleri sıralı olmalı: critical <= high <= medium"
        }
        require(aheadHalfWidth in 0f..slightHalfWidth && slightHalfWidth <= 0.5f) {
            "0 <= aheadHalfWidth <= slightHalfWidth <= 0.5 olmalı"
        }
    }

    fun levelFor(distance: Meters): Risk = when {
        distance <= criticalWithin -> Risk.CRITICAL
        distance <= highWithin -> Risk.HIGH
        distance <= mediumWithin -> Risk.MEDIUM
        else -> Risk.LOW
    }

    fun directionOf(box: NormRect): Direction {
        val offset = box.centerX - 0.5f
        val isRight = offset > 0f
        return when {
            abs(offset) <= aheadHalfWidth -> Direction.AHEAD
            abs(offset) <= slightHalfWidth -> if (isRight) Direction.SLIGHT_RIGHT else Direction.SLIGHT_LEFT
            else -> if (isRight) Direction.RIGHT else Direction.LEFT
        }
    }
}
