package com.gormeasistani.perception.arcore

import com.gormeasistani.core.model.Meters
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Bir noktanın çevresinden okunan derinlik. Güvenilir değilse [distance] null (mesafe uydurulmaz). */
data class DepthSample(val distance: Meters?, val validRatio: Float)

/**
 * ARCore derinlik görüntüsünden (tek düzlem, piksel başına 16 bit işaretsiz milimetre,
 * 0 = geçersiz) bir noktanın çevresindeki pencerenin medyan mesafesini hesaplar.
 * Android'e bağlı değildir, JVM'de test edilir.
 *
 * Medyan seçildi: tek bir hatalı piksel (kenar, yansıma) sonucu bozmasın.
 *
 * @param windowRadius Pencere yarıçapı (piksel). 2 → 5x5.
 * @param minValidRatio Penceredeki geçerli piksel oranı bunun altındaysa mesafe verilmez.
 *   Bu bir ölçüm aracı ayarıdır; ürün eşiği değildir.
 */
class DepthImageSampler(
    private val windowRadius: Int,
    private val minValidRatio: Float,
) {
    init {
        require(windowRadius >= 0) { "windowRadius >= 0 olmalı: $windowRadius" }
        require(minValidRatio in 0f..1f) { "minValidRatio 0..1 olmalı: $minValidRatio" }
    }

    /**
     * @param u Normalize yatay konum (0..1), derinlik görüntüsü koordinatında.
     * @param v Normalize dikey konum (0..1).
     */
    fun sample(
        depth: ByteBuffer,
        width: Int,
        height: Int,
        rowStride: Int,
        pixelStride: Int,
        u: Float,
        v: Float,
    ): DepthSample {
        val buffer = depth.duplicate().order(ByteOrder.nativeOrder())
        val centerX = (u * width).toInt().coerceIn(0, width - 1)
        val centerY = (v * height).toInt().coerceIn(0, height - 1)

        val validMillimeters = ArrayList<Int>()
        var total = 0
        for (y in (centerY - windowRadius)..(centerY + windowRadius)) {
            if (y !in 0 until height) continue
            for (x in (centerX - windowRadius)..(centerX + windowRadius)) {
                if (x !in 0 until width) continue
                total++
                val millimeters = buffer.getShort(x * pixelStride + y * rowStride).toInt() and 0xFFFF
                if (millimeters > 0) validMillimeters += millimeters
            }
        }

        val validRatio = if (total == 0) 0f else validMillimeters.size.toFloat() / total
        if (validMillimeters.isEmpty() || validRatio < minValidRatio) return DepthSample(null, validRatio)

        validMillimeters.sort()
        val median = validMillimeters[validMillimeters.size / 2]
        return DepthSample(Meters(median / MILLIMETERS_PER_METER), validRatio)
    }

    private companion object {
        const val MILLIMETERS_PER_METER = 1000.0
    }
}
