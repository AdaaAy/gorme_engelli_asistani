package tr.cevre

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.widget.Button
import android.widget.TextView

internal object AppStyle {
    val background = Color.rgb(11, 21, 35)
    val accent = Color.rgb(163, 241, 218)
    val tile = Color.rgb(24, 40, 59)
    val muted = Color.rgb(189, 203, 220)
    val panel = Color.rgb(19, 34, 55)
    val warning = Color.rgb(255, 213, 125)
    val border = Color.rgb(118, 137, 159)
    const val heading = 32
    const val body = 18
    const val caption = 16
    const val primary = 22
}

private fun View.pixels(dp: Int) = (dp * resources.displayMetrics.density + .5f).toInt()

internal fun View.surface(fill: Int, stroke: Int = AppStyle.border) = GradientDrawable().apply {
    setColor(fill)
    setStroke(pixels(1), stroke)
    cornerRadius = pixels(14).toFloat()
}

internal fun TextView.wrapText(size: Int = AppStyle.body) {
    textSize = size.toFloat()
    setHorizontallyScrolling(false)
    maxLines = Int.MAX_VALUE
    ellipsize = null
}

internal fun Button.actionStyle(prominent: Boolean = false) {
    isAllCaps = false
    isSingleLine = false
    wrapText(if (prominent) AppStyle.primary else AppStyle.body)
    minimumWidth = pixels(48)
    minHeight = pixels(if (prominent) 72 else 56)
    if (prominent) typeface = Typeface.DEFAULT_BOLD
    if (prominent) tint(AppStyle.accent, AppStyle.background, AppStyle.accent)
    else tint(AppStyle.tile, Color.WHITE)
    setPadding(pixels(14), pixels(12), pixels(14), pixels(12))
}

internal fun Button.tint(fill: Int, foreground: Int, stroke: Int = AppStyle.border) {
    setTextColor(foreground)
    backgroundTintList = null
    background = RippleDrawable(ColorStateList.valueOf(0x44777777), surface(fill, stroke), null)
}
