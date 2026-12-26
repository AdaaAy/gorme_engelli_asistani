package dev.adim.core

/** Byte copy of one image plane. Reading an array is much faster than reading the camera buffer pixel by pixel. */
class Bytes(val data:ByteArray,val row:Int,val pixel:Int)

/** Limited range YUV 4:2:0 to ARGB. */
fun argb(w:Int,h:Int,y:Bytes,u:Bytes,v:Bytes,out:IntArray) {
    require(out.size>=w*h)
    for(j in 0 until h) {
        val yr=j*y.row
        val ur=j/2*u.row
        val vr=j/2*v.row
        var i=0
        while(i<w) {
            val uu=(u.data[ur+i/2*u.pixel].toInt() and 255)-128
            val vv=(v.data[vr+i/2*v.pixel].toInt() and 255)-128
            val r=409*vv+128
            val g= -100*uu-208*vv+128
            val b=516*uu+128
            for(k in i until minOf(i+2,w)) {
                val yy=298*maxOf((y.data[yr+k*y.pixel].toInt() and 255)-16,0)
                out[j*w+k]=(255 shl 24) or (clip((yy+r) shr 8) shl 16) or (clip((yy+g) shr 8) shl 8) or clip((yy+b) shr 8)
            }
            i+=2
        }
    }
}
private fun clip(x:Int)=if(x<0) 0 else if(x>255) 255 else x
