package dev.adim.core

import kotlin.math.roundToInt

/** Common labels deliberately exclude a "safe" class. */
enum class Model(val title:String, val asset:String, val epoch:Int, val split:Boolean=false) {
    PID("PIDNet-S", "pidnet-sanpo-e05.onnx", 5),
    YOLO("YOLO26n-sem", "yolo-sanpo-e07.onnx", 7, split=true),
    PP("PP-MobileSeg-Tiny", "pp-sanpo-e03.onnx", 3, split=true),
    SWIFT("SwiftNet-R18", "swift-sanpo-e10.onnx", 10),
    /** Deneme: Vistas ön eğitimli PP. Yalnız araştırma ekranlarında; canlı uyarı yolunda kullanılmaz. */
    PPV("PP · Vistas", "pp-vistas-sanpo-e07.onnx", 7, split=true);

    val input = 512
    val inputHeight = 288
    val description get() = "SANPO · $epoch. tur · $input × $inputHeight"
    fun surface(id:Int):Byte = Surface.fromSanpo(id)
    companion object {
        /** Tek canlı prototip modeli; diğer modeller karşılaştırma deneyinde korunur. */
        val LIVE = YOLO
    }
}

/** IDs 0..8 are shared with Walk8. SANPO has a single unsplit pedestrian crossing class. */
object Surface {
    const val STAIRS=9
    const val PAVED_PATH=10
    const val CROSSING=11
    const val COUNT=12
    private val sanpo=byteArrayOf(0,1,2,5,CROSSING.toByte(),PAVED_PATH.toByte(),7,STAIRS.toByte())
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
