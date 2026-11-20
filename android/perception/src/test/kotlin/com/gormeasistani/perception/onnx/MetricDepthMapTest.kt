package com.gormeasistani.perception.onnx

import com.gormeasistani.perception.frame.NormRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MetricDepthMapTest {
    private val box = NormRect(0f, 0f, 1f, 1f)

    @Test
    fun interiorMedianPreservesMetersAndFrameIdentity() {
        val map = MetricDepthMap(123, 10, 10, FloatArray(100) { 1.5f })
        assertEquals(123L, map.frameTimestampNs)
        assertEquals(1.5, map.distanceIn(box)!!.value, 0.001)
    }

    @Test
    fun missingSmallOrInvalidRegionsRemainUnknown() {
        val map = MetricDepthMap(123, 10, 10, FloatArray(100))
        assertNull(map.distanceIn(box))
        assertNull(map.distanceIn(NormRect(0f, 0f, .01f, .01f)))
        assertNull(map.distanceIn(NormRect(Float.NaN, 0f, 1f, 1f)))
        assertNull(map.distanceIn(NormRect(2f, 2f, 3f, 3f)))
    }

    @Test
    fun inconsistentDepthIsRejected() {
        val map = MetricDepthMap(123, 10, 10, FloatArray(100) { if (it % 2 == 0) 1f else 5f })
        assertNull(map.distanceIn(box))
    }

    @Test
    fun backgroundOutsideTheInteriorDoesNotChangeDistance() {
        val values = FloatArray(100) { 10f }
        for (y in 3..6) for (x in 3..6) values[y * 10 + x] = 1.5f
        assertEquals(1.5, MetricDepthMap(123, 10, 10, values).distanceIn(box)!!.value, 0.001)
    }
}
