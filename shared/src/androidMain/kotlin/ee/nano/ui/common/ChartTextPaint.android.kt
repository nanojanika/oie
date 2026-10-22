package ee.nano.ui.common

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.nativeCanvas

actual class ChartTextPaint actual constructor() {
    private val delegate = Paint()

    actual var color: Int
        get() = delegate.color
        set(value) { delegate.color = value }
    actual var textSize: Float
        get() = delegate.textSize
        set(value) { delegate.textSize = value }
    actual var textAlign: ChartTextAlign = ChartTextAlign.LEFT
    actual var isAntiAlias: Boolean
        get() = delegate.isAntiAlias
        set(value) { delegate.isAntiAlias = value }
    actual var isBold: Boolean = false
        set(value) {
            field = value
            delegate.typeface = if (value) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

    actual fun measureText(text: String): Float = delegate.measureText(text)
    actual fun ascent(): Float = delegate.ascent()
    actual fun descent(): Float = delegate.descent()

    internal fun draw(canvas: Canvas, text: String, x: Float, y: Float) {
        delegate.textAlign = when (textAlign) {
            ChartTextAlign.LEFT -> Paint.Align.LEFT
            ChartTextAlign.CENTER -> Paint.Align.CENTER
            ChartTextAlign.RIGHT -> Paint.Align.RIGHT
        }
        canvas.nativeCanvas.drawText(text, x, y, delegate)
    }
}

actual fun drawChartText(canvas: Canvas, text: String, x: Float, y: Float, paint: ChartTextPaint) =
    paint.draw(canvas, text, x, y)
