package ee.nano.ui.common

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.skiaCanvas
import org.jetbrains.skia.Font
import org.jetbrains.skia.Paint

actual class ChartTextPaint actual constructor() {
    actual var color: Int = 0xFF000000.toInt()
    actual var textSize: Float = 12f
    actual var textAlign: ChartTextAlign = ChartTextAlign.LEFT
    actual var isAntiAlias: Boolean = true
    actual var isBold: Boolean = false

    private fun font(): Font = Font(null, textSize).also { it.isEmboldened = isBold }
    private fun paint(): Paint = Paint().also {
        it.color = color
        it.isAntiAlias = isAntiAlias
    }

    actual fun measureText(text: String): Float = font().measureTextWidth(text, paint())
    actual fun ascent(): Float = font().metrics.ascent
    actual fun descent(): Float = font().metrics.descent

    internal fun draw(canvas: Canvas, text: String, x: Float, y: Float) {
        val adjustedX = when (textAlign) {
            ChartTextAlign.LEFT -> x
            ChartTextAlign.CENTER -> x - measureText(text) / 2f
            ChartTextAlign.RIGHT -> x - measureText(text)
        }
        canvas.skiaCanvas.drawString(text, adjustedX, y, font(), paint())
    }
}

actual fun drawChartText(canvas: Canvas, text: String, x: Float, y: Float, paint: ChartTextPaint) =
    paint.draw(canvas, text, x, y)
