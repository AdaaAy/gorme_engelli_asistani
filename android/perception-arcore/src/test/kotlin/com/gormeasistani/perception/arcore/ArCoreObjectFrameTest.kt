package com.gormeasistani.perception.arcore

import com.gormeasistani.perception.frame.NormRect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArCoreObjectFrameTest {
    private val box = NormRect(0f, 0f, 1f, 1f)

    private fun snapshot(depth: IntArray?) =
        ArCoreObjectFrame(1_000, 1, 1, intArrayOf(0), depth)

    @Test
    fun consistentMillimeterSamples_areConvertedToMeters() {
        assertEquals(1.5, snapshot(IntArray(32 * 32) { 1500 }).distanceMeters(box)!!, 0.001)
    }

    @Test
    fun missingAndZeroDepth_doNotBecomeNumericDistances() {
        assertNull(snapshot(null).distanceMeters(box))
        assertNull(snapshot(IntArray(32 * 32)).distanceMeters(box))
    }

    @Test
    fun depthAvailabilityAndValidSampleCountAreSeparate() {
        assertEquals("UNAVAILABLE", snapshot(null).depthStatus)
        assertEquals("MATCHED", snapshot(IntArray(32 * 32)).depthStatus)
        assertEquals(0, snapshot(IntArray(32 * 32)).validDepthSamples)
        assertEquals(1024, snapshot(IntArray(32 * 32) { 1500 }).validDepthSamples)
    }

    @Test
    fun widelyDispersedSamples_areRejected() {
        val depth = IntArray(32 * 32) { if (it % 2 == 0) 1000 else 3000 }
        assertNull(snapshot(depth).distanceMeters(box))
    }

    @Test
    fun boxOutsideTheDepthGrid_isRejected() {
        assertNull(snapshot(IntArray(32 * 32) { 1500 })
            .distanceMeters(NormRect(2f, 2f, 3f, 3f)))
    }
}
