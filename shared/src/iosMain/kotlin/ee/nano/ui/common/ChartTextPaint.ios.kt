package ee.nano.ui.common

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.skiaCanvas
import ee.nano.util.AppLog
import org.jetbrains.skia.Font
import org.jetbrains.skia.FontMgr
import org.jetbrains.skia.FontStyle
import org.jetbrains.skia.FontWeight
import org.jetbrains.skia.Paint
import org.jetbrains.skia.TextLine
import org.jetbrains.skia.Typeface

actual class ChartTextPaint actual constructor() {
    actual var color: Int = 0xFF000000.toInt()
    actual var textSize: Float = 12f
    actual var textAlign: ChartTextAlign = ChartTextAlign.LEFT
    actual var isAntiAlias: Boolean = true
    actual var isBold: Boolean = false

    private var font: Font? = null
    private var fontSize = 0f
    private var fontBold = false
    private val lines = HashMap<String, TextLine>()
    private val paint = Paint()

    private fun font(): Font {
        val current = font
        if (current != null && fontSize == textSize && fontBold == isBold) return current
        current?.close()
        lines.values.forEach { it.close() }
        lines.clear()
        val face = if (isBold) boldFace else regularFace
        return Font(face.typeface, textSize).also {
            it.isEmboldened = isBold && !face.isBold
            font = it
            fontSize = textSize
            fontBold = isBold
        }
    }

    private fun line(text: String): TextLine {
        val font = font()
        lines[text]?.let { return it }
        if (lines.size >= MAX_CACHED_LINES) {
            lines.values.forEach { it.close() }
            lines.clear()
        }
        return TextLine.make(text, font).also { lines[text] = it }
    }

    private fun paint(): Paint = paint.also {
        it.color = color
        it.isAntiAlias = isAntiAlias
    }

    actual fun measureText(text: String): Float = if (text.isEmpty()) 0f else line(text).width
    actual fun ascent(): Float = font().metrics.ascent
    actual fun descent(): Float = font().metrics.descent

    internal fun draw(canvas: Canvas, text: String, x: Float, y: Float) {
        if (text.isEmpty()) return
        val line = line(text)
        val adjustedX = when (textAlign) {
            ChartTextAlign.LEFT -> x
            ChartTextAlign.CENTER -> x - line.width / 2f
            ChartTextAlign.RIGHT -> x - line.width
        }
        canvas.skiaCanvas.drawTextLine(line, adjustedX, y, paint())
    }

    private companion object {
        const val MAX_CACHED_LINES = 256
    }
}

internal const val CHART_SYSTEM_FAMILY = ".AppleSystemUIFont"

internal class ChartFace(val typeface: Typeface?, val isBold: Boolean)

private val regularFace: ChartFace by lazy { chartFace(FontStyle.NORMAL) }
private val boldFace: ChartFace by lazy { chartFace(FontStyle.BOLD) }

internal fun chartFace(style: FontStyle): ChartFace {
    val manager = FontMgr.default
    val typeface = manager.matchFamilyStyle(CHART_SYSTEM_FAMILY, style)
        ?: manager.matchFamilyStyle("Helvetica", style)
        ?: manager.legacyMakeTypeface("", style)
    if (typeface == null) AppLog.w("ChartTextPaint", "no typeface for the chart text; it will not be drawn")
    return ChartFace(typeface, typeface != null && typeface.fontStyle.weight >= FontWeight.SEMI_BOLD)
}

actual fun drawChartText(canvas: Canvas, text: String, x: Float, y: Float, paint: ChartTextPaint) =
    paint.draw(canvas, text, x, y)
