package dev.adim.core.objects

import kotlin.math.min
import kotlin.math.roundToInt

/** V3 kimlikleri semantik yüzey kimliklerinden bağımsızdır. */
enum class ObjectLabel(val sourceName: String) {
    PERSON("person"), TRAFFIC_LIGHT("traffic light"), POLE("pole"),
    TREE("tree"), CROSSWALK("crosswalk"), STAIRS("stairs")
}

/** Boyutlar döndürülmüş/dik kaynak görüntüye aittir; saat monoton nanosaniyedir. */
data class ObjectFrame(val id: Long, val capturedAtNs: Long, val width: Int, val height: Int) {
    init { require(id >= 0 && capturedAtNs > 0 && width > 0 && height > 0) }
}

data class ObjectBox(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init {
        require(listOf(left, top, right, bottom).all { it.isFinite() && it in 0f..1f })
        require(left < right && top < bottom)
    }
}

data class DetectedObject(val label: ObjectLabel, val confidence: Float, val box: ObjectBox) {
    init { require(confidence.isFinite() && confidence in 0f..1f) }
}

/** Boş liste yalnızca tespit bulunmadığını belirtir; geçiş/yön veya mesafe kararı içermez. */
data class ObjectResult(
    val frame: ObjectFrame,
    val finishedAtNs: Long,
    val modelId: String,
    val inferenceNs: Long,
    val detections: List<DetectedObject>,
) {
    init { require(finishedAtNs >= frame.capturedAtNs && inferenceNs >= 0 && modelId.isNotBlank()) }

    fun isCurrentFor(expected: ObjectFrame, nowNs: Long, maxAgeNs: Long): Boolean =
        maxAgeNs > 0 && frame == expected && nowNs >= finishedAtNs &&
            nowNs - frame.capturedAtNs <= maxAgeNs
}

/** Modelin kare girişine yapılan letterbox dönüşümünün tam tersi. */
class ObjectLetterbox(val width: Int, val height: Int, val inputSize: Int) {
    init { require(width > 0 && height > 0 && inputSize > 0) }
    private val scale = min(inputSize.toDouble() / width, inputSize.toDouble() / height)
    val resizedWidth = (width * scale).roundToInt().coerceAtLeast(1)
    val resizedHeight = (height * scale).roundToInt().coerceAtLeast(1)
    val left = (inputSize - resizedWidth) / 2
    val top = (inputSize - resizedHeight) / 2
    fun x(value: Float) = ((value - left) / resizedWidth).coerceIn(0f, 1f)
    fun y(value: Float) = ((value - top) / resizedHeight).coerceIn(0f, 1f)
}

/** Yalnız [x1,y1,x2,y2,score,class] biçimindeki NMS tamamlanmış YOLO çıktısı. */
fun decodeObjects(
    rows: Array<FloatArray>, geometry: ObjectLetterbox, threshold: Float = .25f,
): List<DetectedObject> {
    require(threshold.isFinite() && threshold in 0f..1f)
    return rows.mapNotNull { row ->
        require(row.size == 6) { "Unsupported object output" }
        if (!row.all { it.isFinite() } || row[4] !in threshold..1f) return@mapNotNull null
        val classId = row[5].toInt()
        if (row[5] != classId.toFloat()) return@mapNotNull null
        val label = ObjectLabel.entries.getOrNull(classId) ?: return@mapNotNull null
        if (row[2] <= row[0] || row[3] <= row[1]) return@mapNotNull null
        val l = geometry.x(row[0]); val t = geometry.y(row[1])
        val r = geometry.x(row[2]); val b = geometry.y(row[3])
        if (r <= l || b <= t) null else DetectedObject(label, row[4], ObjectBox(l, t, r, b))
    }
}

/** ContentScale.Fit ile görüntü ve kutular için aynı görünüm dönüşümü. */
data class ObjectViewport(val left: Float, val top: Float, val width: Float, val height: Float) {
    companion object {
        fun fit(frame: ObjectFrame, canvasWidth: Float, canvasHeight: Float): ObjectViewport {
            require(canvasWidth.isFinite() && canvasHeight.isFinite() && canvasWidth > 0 && canvasHeight > 0)
            val scale = min(canvasWidth / frame.width, canvasHeight / frame.height)
            val w = frame.width * scale; val h = frame.height * scale
            return ObjectViewport((canvasWidth - w) / 2, (canvasHeight - h) / 2, w, h)
        }
    }
}
