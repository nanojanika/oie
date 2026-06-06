package ee.ohuseire.oie

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

@Composable
fun OieSparkline(
    dataPoints: List<Pair<String, Float>>,
    lineColor: Color,
    modifier: Modifier = Modifier
        .fillMaxWidth()
        .height(56.dp)
) {
    if (dataPoints.size < 2) return

    val maxValue = dataPoints.maxOf { it.second }.coerceAtLeast(1f)
    val padding  = 0.08f

    Canvas(modifier = modifier) {
        val w       = size.width
        val h       = size.height
        val count   = dataPoints.size
        val stepX   = w / (count - 1).coerceAtLeast(1)

        fun xOf(i: Int)    = i * stepX
        fun yOf(v: Float)  = h - (v / maxValue) * h * (1f - 2 * padding) - h * padding

        val fillPath = Path().apply {
            dataPoints.forEachIndexed { i, (_, v) ->
                val x = xOf(i); val y = yOf(v)
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
            lineTo(xOf(count - 1), h)
            lineTo(xOf(0), h)
            close()
        }
        drawPath(fillPath, color = lineColor.copy(alpha = 0.15f))

        val linePath = Path().apply {
            dataPoints.forEachIndexed { i, (_, v) ->
                val x = xOf(i); val y = yOf(v)
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
        }
        drawPath(
            path  = linePath,
            color = lineColor,
            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        val peakIndex = dataPoints.indices.maxByOrNull { dataPoints[it].second } ?: 0
        val (_, peakV) = dataPoints[peakIndex]
        drawCircle(
            color  = lineColor,
            radius = 3.5.dp.toPx(),
            center = Offset(xOf(peakIndex), yOf(peakV))
        )

        val lastIndex = count - 1
        val (_, lastV) = dataPoints[lastIndex]
        drawCircle(
            color  = lineColor,
            radius = 3.dp.toPx(),
            center = Offset(xOf(lastIndex), yOf(lastV)),
            style  = Stroke(width = 1.5.dp.toPx())
        )
    }
}
