package dev.adim.lab.objects

import android.graphics.Paint
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.adim.core.objects.*
import dev.adim.lab.R

@StringRes
internal fun ObjectLabel.labelResource(): Int = when (this) {
    ObjectLabel.PERSON -> R.string.object_person
    ObjectLabel.TRAFFIC_LIGHT -> R.string.object_traffic_light
    ObjectLabel.POLE -> R.string.object_pole
    ObjectLabel.TREE -> R.string.object_tree
    ObjectLabel.CROSSWALK -> R.string.object_crosswalk
    ObjectLabel.STAIRS -> R.string.object_stairs
}

/** Kaynak görüntü de aynı alanda ContentScale.Fit ile çizilmelidir. */
@Composable
fun ObjectOverlay(frame: ObjectFrame, result: ObjectResult?, modifier: Modifier = Modifier) {
    val objects = result?.takeIf { it.frame == frame }?.detections.orEmpty()
    val labels = objects.map {
        stringResource(R.string.object_detection_label, stringResource(it.label.labelResource()),
            (it.confidence * 100).toInt())
    }
    val description = stringResource(R.string.object_overlay_description, objects.size)
    Canvas(modifier.semantics { contentDescription = description }) {
        if (size.width <= 0 || size.height <= 0) return@Canvas
        val viewport = ObjectViewport.fit(frame, size.width, size.height)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = 14.dp.toPx()
        }
        for ((index, obj) in objects.withIndex()) {
            val box = obj.box
            val x = viewport.left + box.left * viewport.width
            val y = viewport.top + box.top * viewport.height
            drawRect(Color.Black, Offset(x, y),
                Size((box.right - box.left) * viewport.width, (box.bottom - box.top) * viewport.height),
                style = Stroke(4.dp.toPx()))
            drawRect(Color.Yellow, Offset(x, y),
                Size((box.right - box.left) * viewport.width, (box.bottom - box.top) * viewport.height),
                style = Stroke(2.dp.toPx()))
            val labelX = x.coerceAtMost((size.width - text.measureText(labels[index])).coerceAtLeast(0f))
            val labelY = (y - 4.dp.toPx()).coerceAtLeast(-text.ascent())
            text.setShadowLayer(3.dp.toPx(), 0f, 0f, android.graphics.Color.BLACK)
            drawContext.canvas.nativeCanvas.drawText(labels[index], labelX, labelY, text)
        }
    }
}
