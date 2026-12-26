package ee.nano.ui.pollen

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.material3.MaterialTheme
import ee.nano.ui.theme.symptomMark
import ee.nano.ui.common.ChartTextAlign.CENTER
import ee.nano.ui.common.ChartTextPaint
import ee.nano.ui.common.drawChartText

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.PollenDataPoint
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.common.sparklineDescription
import ee.nano.ui.theme.color
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.diary.medicationCategoryColor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import ee.nano.ui.theme.ChartTextSize

@Composable
fun PollenSparkline(
    dataPoints:         List<PollenDataPoint>,
    lineColor:          Color,
    modifier:           Modifier                   = Modifier,
    indicator:          PollenIndicator?           = null,
    markedDates:         Set<String>                = emptySet(),
    medicationPeriods:   List<MedicationPeriodDisplay> = emptyList(),
    useSeverityColoring: Boolean                    = true,
    symptomsByDate:      Map<String, List<String>>  = emptyMap()
) {
    val markColor = MaterialTheme.colorScheme.symptomMark
    val markArgb = markColor.toArgb()
    if (dataPoints.size < 2) return

    val maxValue = dataPoints.maxOf { it.value }.coerceAtLeast(1f)
    val padding  = 0.08f
    val density  = LocalDensity.current
    val lang        = LocalAppLanguage.current
    val description = remember(dataPoints, markedDates, symptomsByDate, medicationPeriods, lang) {
        sparklineDescription(dataPoints, markedDates, lang, symptomsByDate, medicationPeriods)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .then(if (description.isBlank()) Modifier else Modifier.semantics { contentDescription = description })
    ) {
        val w       = size.width
        val h       = size.height
        val count   = dataPoints.size
        val stepX   = w / (count - 1).coerceAtLeast(1)

        fun xOf(i: Int)    = i * stepX
        fun yOf(v: Float)  = h - (v / maxValue) * h * (1f - 2 * padding) - h * padding

        val symptomPaint = ChartTextPaint().apply {
            textSize = with(density) { ChartTextSize.RowIcon.toPx() }
            textAlign = CENTER
            isAntiAlias = true
        }
        val markPaint = ChartTextPaint().apply {
            color = markArgb
            textSize = 10.dp.toPx()
            textAlign = CENTER
            isAntiAlias = true
        }
        val markHalfWidth = markPaint.measureText(MARKED_DAY_ICON) / 2f

        fun drawDayIcons(x: Float, isMarked: Boolean, symptoms: List<String>, maxSymptoms: Int) {
            val canvas = drawContext.canvas
            var slot = 0
            if (isMarked) {
                drawChartText(canvas, MARKED_DAY_ICON, x.coerceIn(markHalfWidth, (w - markHalfWidth).coerceAtLeast(markHalfWidth)), 10.dp.toPx(), markPaint)
                slot++
            }
            symptoms
                .map { s -> s.takeWhile { !it.isLetterOrDigit() && !it.isWhitespace() }.trim() }
                .filter { it.isNotEmpty() && it != MARKED_DAY_ICON }
                .take(minOf(maxSymptoms, 2 - slot))
                .forEach { icon ->
                    drawChartText(canvas, icon, x, (10 + slot * 12).dp.toPx(), symptomPaint)
                    slot++
                }
        }

        if (medicationPeriods.isNotEmpty() && count >= 2) {
            val bandH        = 4.dp.toPx()
            val distinctMeds = medicationPeriods.distinctBy { it.medicationName }
            val medIndexMap  = distinctMeds.mapIndexed { i, m -> m.medicationName to i }.toMap()

            dataPoints.forEachIndexed { i, dp ->
                val activeMedsOnDay = medicationPeriods.filter { it.isActiveOnDate(dp.date) }
                activeMedsOnDay.forEach { period ->
                    val medIdx = medIndexMap[period.medicationName] ?: 0
                    val color  = medicationCategoryColor(period.category, period.medicationName)
                    val x      = xOf(i)
                    val halfStep = stepX / 2f
                    drawRect(
                        color    = color.copy(alpha = 0.25f),
                        topLeft  = Offset((x - halfStep).coerceAtLeast(0f), h - bandH * (medIdx + 1)),
                        size     = Size((halfStep * 2).coerceAtMost(w - (x - halfStep)), bandH)
                    )
                }
            }
        }

        if (markedDates.isNotEmpty() || symptomsByDate.isNotEmpty()) {
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
            dataPoints.forEachIndexed { i, dp ->
                val x = xOf(i)
                val isMarked = dp.date in markedDates
                val symptoms = symptomsByDate[dp.date] ?: emptyList()

                if (isMarked || symptoms.isNotEmpty()) {
                    drawLine(
                        color       = markColor.copy(alpha = if (isMarked) 0.8f else 0.4f),
                        start       = Offset(x, 0f),
                        end         = Offset(x, h),
                        strokeWidth = 1.5.dp.toPx(),
                        pathEffect  = dashEffect
                    )

                    drawDayIcons(x, isMarked, symptoms, maxSymptoms = 2)
                }
            }
        }

        if (markedDates.isNotEmpty() || symptomsByDate.isNotEmpty()) {
            val dpDates = dataPoints.map { it.date }
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
            val symptomDates = symptomsByDate.filterValues { it.isNotEmpty() }.keys
            val allAffectedDates = (markedDates + symptomDates).filter { it !in dpDates && dpDates.isNotEmpty() }

            allAffectedDates.forEach { md ->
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

                        val isMarked = md in markedDates
                        val symptoms = symptomsByDate[md] ?: emptyList()

                        drawLine(
                            color       = markColor.copy(alpha = if (isMarked) 0.8f else 0.4f),
                            start       = Offset(x, 0f),
                            end         = Offset(x, h),
                            strokeWidth = 1.5.dp.toPx(),
                            pathEffect  = dashEffect
                        )

                        drawDayIcons(x, isMarked, symptoms, maxSymptoms = 1)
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
            val baseColor = if (useSeverityColoring) severityColorForSegment(p1.value, p2.value, p2.isForecast, indicator) else lineColor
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
        val peakIsForecast = dataPoints[peakIndex].isForecast
        val peakDotColor = if (useSeverityColoring) {
            if (peakIsForecast) PollenSeverity.fromForecast(peakV, indicator).color
            else PollenSeverity.fromMeasured(peakV, indicator).color
        } else lineColor
        drawCircle(
            color  = peakDotColor,
            radius = 3.5.dp.toPx(),
            center = Offset(xOf(peakIndex), yOf(peakV))
        )

        val lastIndex    = count - 1
        val lastV        = dataPoints[lastIndex].value
        val lastIsForecast = dataPoints[lastIndex].isForecast
        val lastDotColor = if (useSeverityColoring) {
            if (lastIsForecast) PollenSeverity.fromForecast(lastV, indicator).color
            else PollenSeverity.fromMeasured(lastV, indicator).color
        } else lineColor
        drawCircle(
            color  = lastDotColor,
            radius = 3.dp.toPx(),
            center = Offset(xOf(lastIndex), yOf(lastV)),
            style  = Stroke(width = 1.5.dp.toPx())
        )
    }
}

private fun severityColorForSegment(v1: Float, v2: Float, isForecast: Boolean, indicator: PollenIndicator?): Color {
    val m = maxOf(v1, v2)
    return if (isForecast) {
        PollenSeverity.fromForecast(m, indicator)
    } else {
        PollenSeverity.fromMeasured(m, indicator)
    }.color
}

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
