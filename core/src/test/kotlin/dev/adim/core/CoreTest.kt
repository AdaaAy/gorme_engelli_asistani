package dev.adim.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.*

class CoreTest {
    @Test fun modelsDecodeTheirOwnLabelSpace() {
        for (m in Model.entries) {
            assertEquals(512,m.input)
            assertEquals(288,m.inputHeight)
            if (m==Model.EVIT) {
                assertEquals(listOf(1,2,0,0,0,0,0,0,0,7,0,0,0,0,0,0,0,0,0),(0..18).map { m.surface(it).toInt() })
                assertFailsWith<IllegalArgumentException> { m.surface(19) }
                assertFailsWith<IllegalArgumentException> { m.surface(-1) }
                assertEquals("Cityscapes",m.trainingTag)
                continue
            }
            assertEquals(listOf(0,1,2,5,11,10,7,9),(0..7).map { m.surface(it).toInt() })
            assertFailsWith<IllegalArgumentException> { m.surface(8) }
            assertFailsWith<IllegalArgumentException> { m.surface(-1) }
        }
        assertEquals(mapOf("YOLO" to 7, "EVIT" to null, "PID" to 5, "PPV" to 9),
            Model.entries.associate { it.name to it.epoch })
        assertEquals(listOf(Model.YOLO,Model.PPV),Model.entries.filter { it.portrait==10 && it.trained.endsWith("+ dikey 10") })
    }
    @Test fun sanpoPortraitAndLandscapeUndoHorizontalAndVerticalPadding() {
        for ((w,h) in listOf(384 to 512, 1080 to 1920, 1920 to 1080, 2048 to 768)) {
            val fit=Fit(w,h,512,288)
            val data=ByteArray(512*288) { i ->
                val x=i%512-fit.left
                val y=i/512-fit.top
                if(x !in 0 until fit.width || y !in 0 until fit.height) 0
                else (1+(if(x>=fit.width/2) 1 else 0)+(if(y>=fit.height/2) 2 else 0)).toByte()
            }
            val mask=fit.unpack(data,512,288)
            assertEquals(256,maxOf(mask.width,mask.height))
            assertFalse(0.toByte() in mask.data)
            assertEquals(1,mask.data.first().toInt())
            assertEquals(2,mask.data[mask.width-1].toInt())
            assertEquals(3,mask.data[mask.data.size-mask.width].toInt())
            assertEquals(4,mask.data.last().toInt())
        }
    }
    @Test fun stripSidePadding() {
        val f = Fit(2,4,4)
        val result = f.unpack(ByteArray(16) { (it%4).toByte() },4)
        assertEquals(128,result.width)
        assertEquals(256,result.height)
        assertEquals(setOf<Byte>(1,2),result.data.toSet())
    }
    @Test fun stripTopPaddingAtLowResolution() {
        val f = Fit(640,320,1024)
        val result = f.unpack(ByteArray(128*128) { (it/128).toByte() },128)
        assertEquals(32.toByte(),result.data.first())
        assertEquals(95.toByte(),result.data.last())
    }
    @Test fun missingMeasurementsAreNotZero() {
        assertNull(percentile(emptyList(),.95))
        assertEquals(19.0,percentile((20 downTo 1).map { it.toDouble() },.95))
        val mask = Mask(2,1,byteArrayOf(2,1))
        assertNull(mask.change(null))
        assertEquals(.5,mask.change(Mask(2,1,byteArrayOf(1,1))))
    }

    private val detector = Corridor()
    private val pose = FloatArray(16) { if(it%5==0) 1f else 0f }
    private fun read(t: Long,confidence: Int=220, mm: Int=1100,
                     centerY: Float=4f,centerX: Float=4f): DepthEvidence? {
        val depth = ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN)
        val conf = ByteBuffer.allocate(256)
        depth.position(3)
        conf.position(1)
        repeat(8) { y -> repeat(8) { x ->
            depth.putShort(3+y*26+x*3,mm.toShort())
            conf.put(1+y*20+x*2,confidence.toByte())
        } }
        return detector.update(t,8,8,Plane(depth,26,3),Plane(conf,20,2),
            Calibration(16f,16f,centerX,centerY),pose)
    }
    @Test fun signedBytesAndStridesAndTwoFreshFrames() {
        assertNull(read(100)!!.distanceM)
        assertNull(read(100))
        assertNull(read(99))
        val d = read(200)!!
        assertEquals(1.0,d.coverage)
        assertEquals(1.15f,d.distanceM!!,.001f)
    }
    @Test fun zeroOrLowConfidenceCannotConfirm() {
        assertEquals(0.0,read(1,127)!!.coverage)
        assertNull(read(2,mm=0)!!.distanceM)
        assertNull(read(3)!!.distanceM)
    }
    @Test fun discontinuityClearsHistory() {
        read(1)
        assertNull(read(500_000_000)!!.distanceM)
        detector.reset()
        assertNull(read(501_000_000)!!.distanceM)
    }
    @Test fun excludeGroundAndLateralObjects() {
        assertEquals(0,read(100,centerY=-20f)!!.points)
        assertEquals(0,read(200,centerX=-20f)!!.points)
    }
    @Test fun tiltDoesNotImplyPassage() {
        pose[10]=0f
        val d=read(100)!!
        assertNull(d.distanceM)
        assertEquals(0,d.points)
    }
}
