package ee.nano.ui.oie

import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.OieDataPoint
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.diary.medicationCategoryColor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val SymptomOverlayColor = Color(0xFFE53935)

@Composable
fun OieSparkline(
    dataPoints:         List<OieDataPoint>,
    lineColor:          Color,
    markedDates:         Set<String>                = emptySet(),
    medicationPeriods:   List<MedicationPeriodDisplay> = emptyList(),
    useSeverityColoring: Boolean                    = true,
    monitoredSymptom:    SymptomRecord?             = null,
    modifier:            Modifier                   = Modifier
        .fillMaxWidth()
        .height(56.dp)
) {
    if (dataPoints.size < 2) return

    val maxValue = dataPoints.maxOf { it.value }.coerceAtLeast(1f)
    val padding  = 0.08f
    val density  = androidx.compose.ui.platform.LocalDensity.current

    Canvas(modifier = modifier) {
        val w       = size.width
        val h       = size.height
        val count   = dataPoints.size
        val stepX   = w / (count - 1).coerceAtLeast(1)

        fun xOf(i: Int)    = i * stepX
        fun yOf(v: Float)  = h - (v / maxValue) * h * (1f - 2 * padding) - h * padding

        val symptomPaint = android.graphics.Paint().apply {
            textSize = with(density) { 10.sp.toPx() }
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
        }

        if (medicationPeriods.isNotEmpty() && count >= 2) {
            val firstDate = dataPoints.first().date
            val lastDate  = dataPoints.last().date
            val bandH     = 4.dp.toPx()
            val distinctMeds = medicationPeriods.distinctBy { it.medicationName }
            val medIndexMap  = distinctMeds.mapIndexed { i, m -> m.medicationName to i }.toMap()
            medicationPeriods.forEach { period ->
                val pStart = maxOf(period.startDate, firstDate)
                val pEnd   = period.endDate?.let { minOf(it, lastDate) } ?: lastDate
                val startIdx = dataPoints.indexOfFirst { it.date >= pStart }
                val endIdx   = dataPoints.indexOfLast  { it.date <= pEnd   }
                if (startIdx < 0 || endIdx < 0 || startIdx > endIdx) return@forEach
                val xStart  = (xOf(startIdx) - stepX / 2f).coerceAtLeast(0f)
                val xEnd    = (xOf(endIdx)   + stepX / 2f).coerceAtMost(w)
                val medIdx  = medIndexMap[period.medicationName] ?: 0
                val color   = medicationCategoryColor(period.category, period.medicationName)
                drawRect(
                    color    = color.copy(alpha = 0.25f),
                    topLeft  = Offset(xStart, h - bandH * (medIdx + 1)),
                    size     = androidx.compose.ui.geometry.Size((xEnd - xStart).coerceAtLeast(0f), bandH)
                )
            }
        }

        if (markedDates.isNotEmpty()) {
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
            dataPoints.forEachIndexed { i, dp ->
                if (dp.date in markedDates) {
                    val x = xOf(i)
                    drawLine(
                        color       = SymptomOverlayColor,
                        start       = Offset(x, 0f),
                        end         = Offset(x, h),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect  = dashEffect
                    )
                    if (monitoredSymptom != null) {
                        drawContext.canvas.nativeCanvas.drawText(
                            monitoredSymptom.icon,
                            x,
                            10.dp.toPx(),
                            symptomPaint
                        )
                    } else {
                        val xSize = 3.dp.toPx()
                        val yTop  = 2.dp.toPx()
                        drawLine(
                            color       = SymptomOverlayColor,
                            start       = Offset(x - xSize, yTop),
                            end         = Offset(x + xSize, yTop + xSize * 2),
                            strokeWidth = 1.5.dp.toPx()
                        )
                        drawLine(
                            color       = SymptomOverlayColor,
                            start       = Offset(x + xSize, yTop),
                            end         = Offset(x - xSize, yTop + xSize * 2),
                            strokeWidth = 1.5.dp.toPx()
                        )
                    }
                }
            }
        }

        if (markedDates.isNotEmpty()) {
            val dpDates = dataPoints.map { it.date }
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
            markedDates.forEach { md ->
                if (md !in dpDates && dpDates.isNotEmpty()) {
                    val first = dpDates.first()
                    val last  = dpDates.last()
                    if (md in first..last) {
                        val leftIdx  = dpDates.indexOfLast  { it <= md }
                        val rightIdx = dpDates.indexOfFirst { it >= md }
                        if (leftIdx >= 0 && rightIdx >= 0 && leftIdx != rightIdx) {
                            val daysLeft = daysBetween(dpDates[leftIdx], md)
                            val daysSpan = daysBetween(dpDates[leftIdx], dpDates[rightIdx])
                            val fraction = if (daysSpan > 0) daysLeft.toFloat() / daysSpan else 0.5f
                            val x = xOf(leftIdx) + (xOf(rightIdx) - xOf(leftIdx)) * fraction
                            drawLine(
                                color       = SymptomOverlayColor,
                                start       = Offset(x, 0f),
                                end         = Offset(x, h),
                                strokeWidth = 1.5.dp.toPx(),
                                pathEffect  = dashEffect
                            )
                            if (monitoredSymptom != null) {
                                drawContext.canvas.nativeCanvas.drawText(
                                    monitoredSymptom.icon,
                                    x,
                                    10.dp.toPx(),
                                    symptomPaint
                                )
                            }
                        }
                    }
                }
            }
        }

        val forecastDash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)

        for (i in 0 until count - 1) {
            val p1 = dataPoints[i]
            val p2 = dataPoints[i + 1]
            val x1 = xOf(i); val y1 = yOf(p1.value)
            val x2 = xOf(i + 1); val y2 = yOf(p2.value)
            
            val isForecastSegment = p2.isForecast

            val segFill = Path().apply {
                moveTo(x1, y1); lineTo(x2, y2); lineTo(x2, h); lineTo(x1, h); close()
            }
            val baseColor = if (useSeverityColoring) severityColorForSegment(p1.value, p2.value) else lineColor
            drawPath(segFill, color = baseColor.copy(alpha = 0.13f))

            drawLine(
                color       = baseColor,
                start       = Offset(x1, y1),
                end         = Offset(x2, y2),
                strokeWidth = 2.dp.toPx(),
                cap         = StrokeCap.Round,
                pathEffect  = if (isForecastSegment) forecastDash else null
            )
        }

        val peakIndex    = dataPoints.indices.maxByOrNull { dataPoints[it].value } ?: 0
        val peakV        = dataPoints[peakIndex].value
        val peakDotColor = if (useSeverityColoring) OieSeverity.fromValue(peakV.toString()).color else lineColor
        drawCircle(
            color  = peakDotColor,
            radius = 3.5.dp.toPx(),
            center = Offset(xOf(peakIndex), yOf(peakV))
        )

        val lastIndex    = count - 1
        val lastV        = dataPoints[lastIndex].value
        val lastDotColor = if (useSeverityColoring) OieSeverity.fromValue(lastV.toString()).color else lineColor
        drawCircle(
            color  = lastDotColor,
            radius = 3.dp.toPx(),
            center = Offset(xOf(lastIndex), yOf(lastV)),
            style  = Stroke(width = 1.5.dp.toPx())
        )
    }
}

private fun severityColorForSegment(v1: Float, v2: Float): Color =
    OieSeverity.fromValue(maxOf(v1, v2).toString()).color

private fun daysBetween(isoA: String, isoB: String): Int {
    fun toJdn(iso: String): Int {
        val p = iso.split("-")
        if (p.size != 3) return 0
        val y = p[0].toIntOrNull() ?: return 0
        val m = p[1].toIntOrNull() ?: return 0
        val d = p[2].toIntOrNull() ?: return 0
        val a  = (14 - m) / 12
        val y2 = y + 4800 - a
        val m2 = m + 12 * a - 3
        return d + (153 * m2 + 2) / 5 + 365 * y2 + y2 / 4 - y2 / 100 + y2 / 400 - 32045
    }
    return toJdn(isoB) - toJdn(isoA)
}
