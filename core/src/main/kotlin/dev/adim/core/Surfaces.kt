package dev.adim.core

import kotlin.math.roundToInt

/** Common labels deliberately exclude a "safe" class. */
enum class Model(val title:String, val asset:String, val epoch:Int?, val split:Boolean=false,
                 /** Extra passes with portrait crops after SANPO. */ val portrait:Int=0) {
    PID("PIDNet-S", "pidnet-sanpo-e05.onnx", 5),
    YOLO("YOLO26n-sem", "yolo-vistas62-sanpo07-mixed10.onnx", 7, split=true, portrait=10),
    EVIT("EfficientViT-B1", "efficientvit-b1-cityscapes-512.onnx", null),
    /** Vistas ön eğitimli PP. Canlı model (ADR 0014); ağırlık 0.9.20 ile yenilendi (ADR 0019). */
    PPV("PP · Vistas", "pp-vistas50-sanpo09-portrait10.onnx", 9, split=true, portrait=10);

    val input = 512
    val inputHeight = 288
    val trained get() = if(this==EVIT) "Cityscapes · 19 sınıf" else "$epoch. tur"+if(portrait>0) " + dikey $portrait" else ""
    val description get() = (if(this==EVIT) "" else "SANPO · ") + "$trained · $input × $inputHeight"
    val trainingTag get() = if(this==EVIT) "Cityscapes" else "SANPO E$epoch" + if(portrait>0) "+P$portrait" else ""
    fun surface(id:Int):Byte = if(this==EVIT) Surface.fromCityscapes(id) else Surface.fromSanpo(id)
    companion object {
        /** Initial selection only. Every live session uses the current user preference. */
        val INITIAL = PPV
    }
}

/** IDs 0..8 are shared with Walk8. SANPO has a single unsplit pedestrian crossing class. */
object Surface {
    const val STAIRS=9
    const val PAVED_PATH=10
    const val CROSSING=11
    const val COUNT=12
    private val sanpo=byteArrayOf(0,1,2,5,CROSSING.toByte(),PAVED_PATH.toByte(),7,STAIRS.toByte())
    /** Cityscapes train IDs. No dedicated curb, stairs, crossing or paved path. */
    fun fromCityscapes(id:Int):Byte = when(id) {
        0 -> 1 // road
        1 -> 2 // sidewalk
        9 -> 7 // terrain
        in 2..18 -> 0
        else -> throw IllegalArgumentException("Geçersiz Cityscapes etiketi")
    }
    fun fromSanpo(id:Int):Byte {
        require(id in sanpo.indices) { "Geçersiz SANPO etiketi" }
        return sanpo[id]
    }
}

/** Coordinates for aspect-preserving, symmetric RGB padding and its nearest-label inverse. */
class Fit(val w: Int, val h: Int, val side: Int, val inputHeight: Int=side) {
    init { require(w > 0 && h > 0 && side > 0 && inputHeight > 0) }
    private val scale = minOf(side.toDouble()/w, inputHeight.toDouble()/h)
    val width = (w * scale).roundToInt().coerceAtLeast(1)
    val height = (h * scale).roundToInt().coerceAtLeast(1)
    val left = (side - width) / 2
    val top = (inputHeight - height) / 2

    fun unpack(labels: ByteArray, grid: Int, gridHeight: Int=grid): Mask {
        require(grid>0 && gridHeight>0 && labels.size == grid * gridHeight)
        val mw = (256.0 * w / maxOf(w,h)).roundToInt().coerceAtLeast(1)
        val mh = (256.0 * h / maxOf(w,h)).roundToInt().coerceAtLeast(1)
        val xs = IntArray(mw) { ((left + (it + .5) * width / mw) * grid / side).toInt() }
        val out = ByteArray(mw * mh)
        for (y in 0 until mh) {
            val row = ((top + (y + .5) * height / mh) * gridHeight / inputHeight).toInt() * grid
            for (x in 0 until mw) out[y * mw + x] = labels[row + xs[x]]
        }
        return Mask(mw, mh, out)
    }
}

data class Mask(val width: Int, val height: Int, val data: ByteArray) {
    init { require(data.size == width * height && width > 0 && height > 0) }
    fun change(previous: Mask?): Double? {
        if (previous == null || width != previous.width || height != previous.height) return null
        return data.indices.count { data[it] != previous.data[it] }.toDouble() / data.size
    }
}

fun percentile(values: List<Double>, fraction: Double): Double? {
    require(fraction in 0.0..1.0)
    if (values.isEmpty()) return null
    val i = kotlin.math.ceil(fraction * values.size).toInt().coerceAtLeast(1) - 1
    return values.sorted()[i]
}
