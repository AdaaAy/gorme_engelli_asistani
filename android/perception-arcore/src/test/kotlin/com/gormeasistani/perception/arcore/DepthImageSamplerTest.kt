package com.gormeasistani.perception.arcore

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class DepthImageSamplerTest {

    /** 16 bit işaretsiz milimetre, yerel bayt sırası, `rowStride` kadar satır dolgusu ile. */
    private fun depthImage(width: Int, height: Int, rowStrideBytes: Int = width * 2, value: (x: Int, y: Int) -> Int): ByteBuffer {
        val buffer = ByteBuffer.allocate(rowStrideBytes * height).order(ByteOrder.nativeOrder())
        for (y in 0 until height) {
            for (x in 0 until width) {
                buffer.putShort(y * rowStrideBytes + x * 2, value(x, y).toShort())
            }
        }
        return buffer
    }

    private val sampler = DepthImageSampler(windowRadius = 1, minValidRatio = 0.5f)

    private fun DepthImageSampler.center(image: ByteBuffer, width: Int, height: Int, rowStride: Int = width * 2) =
        sample(image, width, height, rowStride, pixelStride = 2, u = 0.5f, v = 0.5f)

    @Test
    fun uniformDepth_isReturnedInMeters() {
        val image = depthImage(10, 10) { _, _ -> 1500 }

        val sample = sampler.center(image, 10, 10)

        assertEquals(1.5, sample.distance!!.value, 1e-9)
        assertEquals(1f, sample.validRatio, 0f)
    }

    @Test
    fun medianIgnoresSingleOutlier() {
        // 3x3 pencerenin ortasında tek bir aşırı hatalı piksel.
        val image = depthImage(10, 10) { x, y -> if (x == 5 && y == 5) 9000 else 2000 }

        assertEquals(2.0, sampler.center(image, 10, 10).distance!!.value, 1e-9)
    }

    @Test
    fun zeroPixels_areInvalid_andExcludedFromMedian() {
        // 9 pikselin 4'ü geçersiz (0): geçerli oran 5/9 >= 0.5.
        val image = depthImage(10, 10) { x, y -> if (x == 4 || (x == 5 && y == 4)) 0 else 3000 }

        val sample = sampler.center(image, 10, 10)

        assertEquals(3.0, sample.distance!!.value, 1e-9)
        assertEquals(5f / 9f, sample.validRatio, 1e-6f)
    }

    @Test
    fun tooFewValidPixels_returnNullDistance_notAGuess() {
        // Pencerenin yalnızca 1/9'u geçerli.
        val image = depthImage(10, 10) { x, y -> if (x == 5 && y == 5) 2500 else 0 }

        val sample = sampler.center(image, 10, 10)

        assertNull(sample.distance)
        assertEquals(1f / 9f, sample.validRatio, 1e-6f)
    }

    @Test
    fun allInvalid_returnsNull() {
        val image = depthImage(10, 10) { _, _ -> 0 }

        assertNull(sampler.center(image, 10, 10).distance)
    }

    @Test
    fun rowStridePadding_isHonored() {
        // Her satır 8 bayt dolgulu: yanlış stride, komşu satırın değerini okurdu.
        val width = 10
        val stride = width * 2 + 8
        val image = depthImage(width, 10, stride) { _, y -> if (y == 5) 4000 else 1000 }

        val sample = sampler.sample(image, width, 10, stride, pixelStride = 2, u = 0.5f, v = 0.55f)

        // Merkez satırı y=5; 3x3 penceresinin 3 satırı: 1000, 4000, 1000 → medyan 1000.
        assertEquals(1.0, sample.distance!!.value, 1e-9)
        // Tek satırlık pencere ile doğrudan değeri okuduğumuzu da doğrula.
        val rowOnly = DepthImageSampler(windowRadius = 0, minValidRatio = 1f)
            .sample(image, width, 10, stride, pixelStride = 2, u = 0.5f, v = 0.55f)
        assertEquals(4.0, rowOnly.distance!!.value, 1e-9)
    }

    @Test
    fun valuesAbove32767_areReadAsUnsigned() {
        val image = depthImage(4, 4) { _, _ -> 40000 }

        assertEquals(40.0, sampler.center(image, 4, 4).distance!!.value, 1e-9)
    }

    @Test
    fun coordinatesOutsideImage_areClamped_andWindowStaysInside() {
        val image = depthImage(4, 4) { _, _ -> 1200 }

        val corner = sampler.sample(image, 4, 4, 8, pixelStride = 2, u = 1.7f, v = -0.3f)

        assertNotNull(corner.distance)
        assertEquals(1.2, corner.distance!!.value, 1e-9)
        // Köşede pencere 3x3 yerine 2x2 piksele sığar; oran yine de 1.
        assertEquals(1f, corner.validRatio, 0f)
    }

    @Test
    fun sampling_doesNotMutateCallersBuffer() {
        val image = depthImage(4, 4) { _, _ -> 1000 }
        val positionBefore = image.position()

        sampler.center(image, 4, 4)

        assertEquals(positionBefore, image.position())
    }

    @Test(expected = IllegalArgumentException::class)
    fun negativeRadius_isRejected() {
        DepthImageSampler(windowRadius = -1, minValidRatio = 0.5f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun validRatioOutOfRange_isRejected() {
        DepthImageSampler(windowRadius = 1, minValidRatio = 1.5f)
    }
}
