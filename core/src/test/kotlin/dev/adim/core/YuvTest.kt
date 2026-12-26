package dev.adim.core

import kotlin.test.*

class YuvTest {
    /** The previous per pixel formula, with padded rows and interleaved chroma as cameras deliver them. */
    @Test fun sameColoursAsThePixelFormula() {
        val w=22; val h=14; val r=kotlin.random.Random(4)
        val y=Bytes(r.nextBytes(32*h),32,1)
        val uv=r.nextBytes(32*(h/2)+1)
        val u=Bytes(uv.copyOf(32*(h/2)),32,2); val v=Bytes(uv.copyOfRange(1,uv.size),32,2)
        val out=IntArray(w*h)
        argb(w,h,y,u,v,out)
        for(j in 0 until h) for(i in 0 until w) {
            val yy=298*((y.data[j*32+i].toInt() and 255)-16).coerceAtLeast(0)
            val uu=(u.data[j/2*32+i/2*2].toInt() and 255)-128
            val vv=(v.data[j/2*32+i/2*2].toInt() and 255)-128
            val red=((yy+409*vv+128) shr 8).coerceIn(0,255)
            val green=((yy-100*uu-208*vv+128) shr 8).coerceIn(0,255)
            val blue=((yy+516*uu+128) shr 8).coerceIn(0,255)
            assertEquals((255 shl 24) or (red shl 16) or (green shl 8) or blue,out[j*w+i])
        }
    }
}
