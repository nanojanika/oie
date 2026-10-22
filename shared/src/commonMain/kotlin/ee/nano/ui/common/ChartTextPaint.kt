package ee.nano.ui.common

import androidx.compose.ui.graphics.Canvas

enum class ChartTextAlign { LEFT, CENTER, RIGHT }

expect class ChartTextPaint() {
    var color: Int
    var textSize: Float
    var textAlign: ChartTextAlign
    var isAntiAlias: Boolean
    var isBold: Boolean

    fun measureText(text: String): Float
    fun ascent(): Float
    fun descent(): Float
}

expect fun drawChartText(canvas: Canvas, text: String, x: Float, y: Float, paint: ChartTextPaint)
