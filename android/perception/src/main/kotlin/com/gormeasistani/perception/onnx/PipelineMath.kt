package com.gormeasistani.perception.onnx


import kotlin.math.min
import kotlin.math.roundToInt

internal data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float,
               val score: Float, val classId: Int, val label: String)

internal data class Letterbox(val width: Int, val height: Int, val left: Int, val top: Int,
                     val originalWidth: Int, val originalHeight: Int) {
    fun x(value: Float) = ((value - left) * originalWidth / width).coerceIn(0f, originalWidth.toFloat())
    fun y(value: Float) = ((value - top) * originalHeight / height).coerceIn(0f, originalHeight.toFloat())

    companion object {
        fun fit(width: Int, height: Int, size: Int): Letterbox {
            require(width > 0 && height > 0 && size > 0)
            val scale = min(size.toDouble() / width, size.toDouble() / height)
            val w = (width * scale).roundToInt().coerceAtLeast(1)
            val h = (height * scale).roundToInt().coerceAtLeast(1)
            return Letterbox(w, h, (size - w) / 2, (size - h) / 2, width, height)
        }
    }
}
