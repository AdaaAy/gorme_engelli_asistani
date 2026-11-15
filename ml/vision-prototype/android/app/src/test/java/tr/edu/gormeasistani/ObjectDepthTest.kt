package tr.edu.gormeasistani

import org.junit.Assert.*
import org.junit.Test

class ObjectDepthTest {
    private fun box(l: Float, t: Float, r: Float, b: Float) = Box(l,t,r,b,.9f,0,"Kişi")
    @Test fun eachObjectUsesItsOwnRegionWithResizeMapping() {
        val depth = FloatArray(100 * 100) { if (it % 100 < 50) 2f else 7f }
        val results = ObjectDepth.fuse(DetectionFrame(1, 200, 400,
            listOf(box(0f,0f,100f,400f), box(100f,0f,200f,400f))), DepthFrame(1,100,100,depth))
        assertEquals(2f, results[0].estimate.meters!!, .001f)
        assertEquals(7f, results[1].estimate.meters!!, .001f)
    }
    @Test(expected = IllegalArgumentException::class) fun differentFramesCannotBeFused() {
        ObjectDepth.fuse(DetectionFrame(10,100,100,emptyList()),DepthFrame(11,100,100,FloatArray(10000)))
    }
    @Test fun boundaryBackgroundAndSingleOutlierDoNotSetObjectDistance() {
        val values = FloatArray(10000) { 30f }
        for (y in 30 until 70) for (x in 30 until 70) values[y*100+x] = 3f
        values[50*100+50] = 65f
        val result = ObjectDepth.fuse(DetectionFrame(1,100,100,listOf(box(0f,0f,100f,100f))),DepthFrame(1,100,100,values)).single()
        assertEquals(3f, result.estimate.meters!!, .001f)
    }
    @Test fun mixedForegroundAndBackgroundIsMarkedUncertain() {
        val values = FloatArray(10000) { if (it % 100 < 50) 2f else 12f }
        val result = ObjectDepth.fuse(DetectionFrame(1,100,100,listOf(box(0f,0f,100f,100f))),DepthFrame(1,100,100,values)).single()
        assertNull(result.estimate.meters)
        assertEquals("mixed_depth",result.estimate.reason)
    }
    @Test fun invalidOrSaturatedDepthIsNotShownAsMeters() {
        for (bad in listOf(Float.NaN, Float.POSITIVE_INFINITY, 0f, -1f, 80f)) {
            val result = ObjectDepth.fuse(DetectionFrame(1,100,100,listOf(box(0f,0f,100f,100f))),DepthFrame(1,100,100,FloatArray(10000){bad})).single()
            assertNull(result.estimate.meters)
        }
    }
    @Test fun tinyOrOutsideBoxesHaveNoDistance() {
        val results = ObjectDepth.fuse(DetectionFrame(1,100,100,listOf(box(0f,0f,1f,1f),box(110f,0f,120f,100f))),
            DepthFrame(1,100,100,FloatArray(10000){2f}))
        assertTrue(results.all { it.estimate.meters == null })
    }
    @Test fun partiallyClippedBoxStaysInsideDepthBuffer() {
        val result = ObjectDepth.fuse(DetectionFrame(1,100,100,listOf(box(-50f,-50f,150f,150f))),
            DepthFrame(1,100,100,FloatArray(10000){4f})).single()
        assertEquals(4f,result.estimate.meters!!,.001f)
    }
}
