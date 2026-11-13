package tr.edu.gormeasistani

import org.junit.Assert.*
import org.junit.Test

class ObjectDistanceCacheTest {
    private fun box(x: Float = 0f, kind: Int = 0) = Box(x,0f,x+100,100f,.9f,kind,"Nesne")
    private fun frame(at: Long, vararg boxes: Box) = DetectionFrame(at,1000,1000,boxes.toList())
    private fun values(request: DepthRequest) = request.frame.boxes.map { ObjectDistance(it,DepthEstimate(3f,100,.1f,"estimated_box_interior")) }
    @Test fun newDetectionsProceedWhileDepthIsPending() {
        val cache = ObjectDistanceCache()
        val first = frame(1000,box())
        val id = cache.observe(first).single().id
        val request = cache.beginDepth(first)
        assertEquals(id,cache.observe(frame(1100,box(3f))).single().id)
        assertEquals(id,cache.observe(frame(1200,box(6f))).single().id)
        assertTrue(cache.readings(listOf(id),1200).isEmpty())
        assertEquals(1,cache.complete(request,values(request),1500))
        assertEquals(1000L,cache.readings(listOf(id),1500)[id]!!.capturedAt)
    }
    @Test fun missingObjectCannotReceiveLateDistanceOnReappearance() {
        val cache=ObjectDistanceCache(); val first=frame(1000,box())
        val old=cache.observe(first).single().id; val request=cache.beginDepth(first)
        cache.observe(frame(1100))
        val current=cache.observe(frame(1200,box())).single().id
        assertNotEquals(old,current)
        assertEquals(0,cache.complete(request,values(request),1500))
    }
    @Test fun crossingAmbiguityDropsBothIdentities() {
        val cache=ObjectDistanceCache(); val first=frame(1000,box(),box(30f))
        val old=cache.observe(first).map{it.id}; val request=cache.beginDepth(first)
        val current=cache.observe(frame(1100,box(14f),box(16f))).map{it.id}
        assertTrue(current.none{it in old})
        assertEquals(0,cache.complete(request,values(request),1500))
    }
    @Test fun motionThenReturnDoesNotResurrectPendingDistance() {
        val cache=ObjectDistanceCache(); val first=frame(1000,box())
        val id=cache.observe(first).single().id; val request=cache.beginDepth(first)
        for ((index,x) in listOf(10f,20f,10f,0f).withIndex())
            assertEquals(id,cache.observe(frame(1100L+index*100,box(x))).single().id)
        assertEquals(0,cache.complete(request,values(request),1550))
    }
    @Test fun cachedDistanceExpiresWithoutNewDepth() {
        val cache=ObjectDistanceCache(); val first=frame(1000,box())
        val id=cache.observe(first).single().id; val request=cache.beginDepth(first)
        cache.complete(request,values(request),1500)
        assertTrue(cache.readings(listOf(id),2501).isEmpty())
    }
    @Test fun oversizedLatencyIsRejected() {
        val cache=ObjectDistanceCache(); val first=frame(1000,box())
        cache.observe(first); val request=cache.beginDepth(first)
        assertEquals(0,cache.complete(request,values(request),2501))
    }
    @Test fun classChangeNeverInheritsDistance() {
        val cache=ObjectDistanceCache(); val first=frame(1000,box())
        val id=cache.observe(first).single().id; val request=cache.beginDepth(first)
        assertNotEquals(id,cache.observe(frame(1100,box(kind=1))).single().id)
        assertEquals(0,cache.complete(request,values(request),1500))
    }
    @Test fun resetDoesNotReuseIdsOrAcceptPreviousSession() {
        val cache=ObjectDistanceCache(); val first=frame(1000,box())
        val id=cache.observe(first).single().id; val request=cache.beginDepth(first)
        cache.clear()
        assertNotEquals(id,cache.observe(frame(1200,box())).single().id)
        assertEquals(0,cache.complete(request,values(request),1500))
    }
    @Test fun movingCachedBoxLosesItsDistance() {
        val cache=ObjectDistanceCache(); val first=frame(1000,box())
        val id=cache.observe(first).single().id; val request=cache.beginDepth(first)
        cache.complete(request,values(request),1500)
        cache.observe(frame(1600,box(20f)))
        assertTrue(cache.readings(listOf(id),1600).isEmpty())
    }
    @Test fun imageSizeChangeInvalidatesCoordinates() {
        val cache=ObjectDistanceCache(); val first=frame(1000,box())
        cache.observe(first); val request=cache.beginDepth(first)
        cache.observe(DetectionFrame(1100,500,500,listOf(box())))
        assertEquals(0,cache.complete(request,values(request),1500))
    }
}
