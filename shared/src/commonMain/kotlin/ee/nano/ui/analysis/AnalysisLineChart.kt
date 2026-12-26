package ee.nano.ui.analysis

import ee.nano.ui.theme.cardContainer
import ee.nano.ui.theme.cardHintText
import ee.nano.ui.theme.symptomMark
import ee.nano.ui.common.ChartTextAlign.CENTER
import ee.nano.ui.common.ChartTextAlign.RIGHT
import ee.nano.ui.common.ChartTextPaint
import ee.nano.ui.common.drawChartText

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.enum.PollenSeverity.HIGH
import ee.nano.domain.enum.PollenSeverity.LOW
import ee.nano.domain.enum.PollenSeverity.MODERATE
import ee.nano.domain.model.HealthEvent
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.common.analysisChartDescription
import ee.nano.ui.common.rememberIsLargeWindow
import ee.nano.ui.common.symptomDisplayName
import ee.nano.ui.diary.medicationCategoryColor
import ee.nano.ui.pollen.OhuseirePollenLevelBadge
import ee.nano.ui.pollen.SeverityInfoButton
import ee.nano.ui.pollen.severityRangeLabel
import ee.nano.ui.theme.MedicationBandAlpha
import ee.nano.ui.theme.SeverityHigh
import ee.nano.ui.theme.SeverityLow
import ee.nano.ui.theme.SeverityModerate
import ee.nano.ui.theme.SymptomFeelingColors
import ee.nano.ui.theme.symptomFeelingColor
import ee.nano.ui.theme.symptomFeelingTextColor
import ee.nano.ui.theme.color
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import kotlin.math.ceil

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import ee.nano.ui.theme.ChartTextSize
import ee.nano.ui.theme.chartAxisLabel
import ee.nano.ui.theme.feelingBadgeDigit
import ee.nano.ui.theme.Spacing
import ee.nano.ui.theme.chartGridLine
import ee.nano.ui.theme.forecastLineLegend
import androidx.compose.ui.graphics.RectangleShape

private val SymptomDayMarkerRadius = 4.5.dp

private class SymptomDayMarkerPainter(scope: DrawScope, private val haloColor: Color, private val markColor: Color) {
    private val path    = Path()
    private val radius  = with(scope) { SymptomDayMarkerRadius.toPx() }
    private val outline = Stroke(width = with(scope) { 1.5.dp.toPx() }, join = StrokeJoin.Miter)
    private val halo    = Stroke(width = with(scope) { 3.5.dp.toPx() }, join = StrokeJoin.Miter)

    fun DrawScope.draw(x: Float, y: Float) {
        path.reset()
        symptomDayMarkerCorners(x, y, radius).forEachIndexed { i, (cx, cy) ->
            if (i == 0) path.moveTo(cx, cy) else path.lineTo(cx, cy)
        }
        path.close()
        drawPath(path = path, color = haloColor, style = halo)
        drawPath(path = path, color = markColor.copy(alpha = 0.80f), style = outline)
    }
}


data class ChartSeries(
    val indicator: PollenIndicator?,
    val label:     String,
    val points:    List<Pair<String, Float>>,
    val color:     Color,
    val forecastDates: Set<String> = emptySet()
)

@Composable
fun AnalysisLineChart(
    series:                 List<ChartSeries>,
    modifier:               Modifier                   = Modifier,
    startDate:              String?                    = null,
    endDate:                String?                    = null,
    markedDates:            Set<String>                = emptySet(),
    symptomSeverityByDate:  Map<String, Int>           = emptyMap(),
    healthEventsByDate:     Map<String, HealthEvent>   = emptyMap(),
    zoomLevel:              Float                      = 1f,
    showSymptoms:           Boolean                    = true,
    medicationPeriods:      List<MedicationPeriodDisplay> = emptyList(),
    monitoredSymptomIds:    Set<Long>                  = emptySet(),
    allSymptoms:            List<SymptomRecord>        = emptyList(),
    chartHeight:            Dp                         = 220.dp,
    onZoomChange:           ((Float) -> Unit)?         = null
) {
    val markColor = MaterialTheme.colorScheme.symptomMark
    val markArgb = markColor.toArgb()
    val activeSeries = series.filter { it.points.size >= 2 }
    if (activeSeries.isEmpty()) {
        EmptyChartPlaceholder(modifier.fillMaxWidth())
        return
    }

    val allDates = if (startDate != null && endDate != null) {
        DateUtils.generateDateSequence(startDate, endDate).toList()
    } else {
        activeSeries.flatMap { s -> s.points.map { it.first } }
            .distinct().sorted()
    }
    if (allDates.isEmpty()) { EmptyChartPlaceholder(modifier.fillMaxWidth()); return }

    val yAxis = trendYAxis(activeSeries.flatMap { s -> s.points.map { it.second } }.maxOrNull() ?: 0f)
    val maxValue = yAxis.top

    val valueByDateMap: Map<ChartSeries, Map<String, Float>> = activeSeries.associateWith { s ->
        s.points.toMap()
    }

    val density        = LocalDensity.current
    val largeWindow    = rememberIsLargeWindow()
    val axisLabelColor = MaterialTheme.colorScheme.chartAxisLabel.toArgb()
    val gridLineColor  = MaterialTheme.colorScheme.chartGridLine
    val chartSurface   = MaterialTheme.colorScheme.cardContainer
    val yAxisWidth     = if (largeWindow) 52.dp else 44.dp
    val vPadding       = 0.08f

    var localZoom by remember { mutableFloatStateOf(zoomLevel) }
    LaunchedEffect(zoomLevel) {
        if (localZoom != zoomLevel) localZoom = zoomLevel
    }

    val chartLang = LocalAppLanguage.current
    val chartDescription = remember(activeSeries, allDates, markedDates, symptomSeverityByDate, showSymptoms, chartLang) {
        analysisChartDescription(activeSeries, allDates, markedDates, symptomSeverityByDate, showSymptoms, chartLang)
    }
    val dateLabels = remember(allDates) { allDates.map(::formatChartDate) }
    val longestDateLabels = remember(dateLabels) {
        val longest = dateLabels.maxOf { it.length }
        dateLabels.filter { it.length == longest }.distinct()
    }

    Column(modifier = modifier.fillMaxWidth()) {
        YAxisUnitLabel(largeWindow = largeWindow)
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val screenWidth    = maxWidth
            val chartBodyWidth = (screenWidth - yAxisWidth) * localZoom

            Row(modifier = Modifier.fillMaxWidth()) {
                YAxisLabels(
                    axis     = yAxis,
                    height   = chartHeight,
                    largeWindow = largeWindow,
                    modifier = Modifier.width(yAxisWidth)
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                var prevSpan = 0f
                                do {
                                    val event   = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }
                                    if (pressed.size >= 2) {
                                        val span = (pressed[1].position - pressed[0].position)
                                            .getDistance()
                                        if (prevSpan > 0f) {
                                            val newZoom = (localZoom * (span / prevSpan))
                                                .coerceIn(1f, 4f)
                                            localZoom = newZoom
                                            onZoomChange?.invoke(newZoom)
                                        }
                                        prevSpan = span
                                        pressed.forEach { it.consume() }
                                    } else {
                                        prevSpan = 0f
                                    }
                                } while (event.changes.any { it.pressed })
                            }
                        }
                        .horizontalScroll(rememberScrollState())
                ) {
                    Canvas(
                        modifier = Modifier
                            .width(chartBodyWidth)
                            .height(chartHeight)
                            .then(
                                if (chartDescription.isBlank()) Modifier
                                else Modifier.semantics { contentDescription = chartDescription }
                            )
                    ) {
                        val w     = size.width
                        val h     = size.height
                        val count = allDates.size

                        fun iconPaint(size: TextUnit) = ChartTextPaint().apply {
                            color       = markArgb
                            textSize    = with(density) { size.toPx() }
                            textAlign   = CENTER
                            isAntiAlias = true
                        }
                        val markedIconPaint = iconPaint(ChartTextSize.MarkedDayIcon)
                        val stackIconPaint  = iconPaint(ChartTextSize.StackIcon)
                        val rowIconPaint    = iconPaint(ChartTextSize.RowIcon)
                        val badgePaint = ChartTextPaint().apply {
                            textSize    = with(density) { ChartTextSize.BadgeDigit.toPx() }
                            textAlign   = CENTER
                            isAntiAlias = true
                            isBold = true
                        }
                        val markedDayIcon = monitoredSymptomIds.firstOrNull()
                            ?.let { id -> if (id == MARKED_DAY_SYMPTOM_ID) null else allSymptoms.find { it.id == id }?.icon }
                            ?: MARKED_DAY_ICON
                        val xLabelSp    = if (largeWindow) ChartTextSize.AxisLabelLarge else ChartTextSize.AxisLabel
                        val labelPaint  = ChartTextPaint().apply {
                            color     = axisLabelColor
                            textSize  = with(density) { xLabelSp.toPx() }
                            textAlign = CENTER
                            isAntiAlias = true
                        }
                        val maxStackIcons = 3
                        val topLayout = symptomDayTopLayout(
                            pxPerDp     = 1.dp.toPx(),
                            digitHeight = badgePaint.descent() - badgePaint.ascent(),
                            iconAscent  = stackIconPaint.ascent(),
                            iconDescent = stackIconPaint.descent(),
                            iconCount   = maxStackIcons
                        )
                        val badgeRadius = topLayout.badgeRadius

                        fun dayTopHalfWidth(date: String): Float {
                            if (!showSymptoms || date !in markedDates) return 0f
                            val event       = healthEventsByDate[date]
                            val isMarkedDay = event?.hasMarkedDay == true
                            val badge       = symptomDayBadgeFeeling(symptomSeverityByDate[date], isMarkedDay)
                            val icons       = healthEventIcons(event, allSymptoms)
                            return if (badge != null || isMarkedDay) {
                                maxOf(
                                    if (badge != null) badgeRadius else 0f,
                                    if (isMarkedDay) markedIconPaint.measureText(markedDayIcon) / 2f else 0f,
                                    icons.take(maxStackIcons).maxOfOrNull { stackIconPaint.measureText(it) / 2f } ?: 0f
                                )
                            } else {
                                rowIconPaint.measureText(icons.joinToString("")) / 2f
                            }
                        }

                        val inset = maxOf(
                            labelPaint.measureText(dateLabels.first()) / 2f,
                            labelPaint.measureText(dateLabels.last()) / 2f,
                            dayTopHalfWidth(allDates.first()),
                            dayTopHalfWidth(allDates.last())
                        ) + 2.dp.toPx()
                        val stepX = trendDayStep(count, w, inset)

                        fun xOf(dateIndex: Int) = trendDayX(dateIndex, count, w, inset)
                        fun yOf(value: Float)   = h - (value / maxValue) * h * (1f - 2 * vPadding) - h * vPadding
                        fun drawDayBand(i: Int, top: Float, height: Float, color: Color, toEdge: Boolean = false) {
                            val x     = xOf(i)
                            val left  = if (toEdge && i == 0) 0f else (x - stepX / 2f).coerceAtLeast(0f)
                            val right = if (toEdge && i == count - 1) w else (x + stepX / 2f).coerceAtMost(w)
                            if (right > left) drawRect(color = color, topLeft = Offset(left, top), size = Size(right - left, height))
                        }

                        if (medicationPeriods.isNotEmpty() && allDates.isNotEmpty()) {
                            allDates.forEachIndexed { i, date ->
                                val activeMedsOnDay = medicationPeriods.filter { it.isActiveOnDate(date) }
                                activeMedsOnDay.forEach { period ->
                                    val color  = medicationCategoryColor(period.category, period.medicationName)
                                    drawDayBand(i, 0f, h, color.copy(alpha = MedicationBandAlpha), toEdge = true)
                                }
                            }
                        }

                        val singleIndicator = activeSeries.map { it.indicator }.distinct().singleOrNull()
                        val thresholds = singleIndicator?.getThresholds()

                        if (thresholds != null) {
                            val (t1, t2) = thresholds
                            val severityBands = listOf(
                                Triple(0f, t1, SeverityLow.copy(alpha = 0.04f)),
                                Triple(t1, t2, SeverityModerate.copy(alpha = 0.06f)),
                                Triple(t2, Float.MAX_VALUE, SeverityHigh.copy(alpha = 0.06f))
                            )
                            severityBands.forEach { (bandLow, bandHigh, bandColor) ->
                                val clampedHigh = minOf(bandHigh, maxValue)
                                val clampedLow = maxOf(bandLow, 0f)
                                if (clampedHigh <= clampedLow) return@forEach
                                val topY = yOf(clampedHigh)
                                val bottomY = yOf(clampedLow)
                                drawRect(
                                    color = bandColor,
                                    topLeft = Offset(0f, topY),
                                    size = Size(w, (bottomY - topY).coerceAtLeast(0f))
                                )
                            }
                            val thresholdDash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
                            listOf(t1, t2).forEach { tv ->
                                if (tv <= maxValue) {
                                    drawLine(
                                        color = gridLineColor,
                                        start = Offset(0f, yOf(tv)),
                                        end = Offset(w, yOf(tv)),
                                        strokeWidth = 0.5.dp.toPx(),
                                        pathEffect = thresholdDash
                                    )
                                }
                            }
                        }

                        if (showSymptoms && markedDates.isNotEmpty()) {
                            allDates.forEachIndexed { i, date ->
                                if (date in markedDates) {
                                    val severity = symptomSeverityByDate[date]
                                    if (severity != null && severity > 0) {
                                        val stripOpacity = 0.08f + (severity.coerceIn(1, 5) / 5f) * 0.22f
                                        val stripH       = 8.dp.toPx()
                                        drawDayBand(i, h - stripH, stripH, markColor.copy(alpha = stripOpacity))
                                    }
                                }
                            }
                        }

                        if (showSymptoms && markedDates.isNotEmpty()) {
                            allDates.forEachIndexed { i, date ->
                                if (date in markedDates) {
                                    val x        = xOf(i)
                                    val severity = symptomSeverityByDate[date]
                                    val opacity: Float
                                    val strokeWidthPx: Float
                                    if (severity != null) {
                                        val t = (severity.coerceIn(1, 5) / 5f)
                                        opacity       = 0.30f + t * 0.55f
                                        strokeWidthPx = (1f + 1.5f * t).dp.toPx()
                                    } else {
                                        opacity       = 0.40f
                                        strokeWidthPx = 1.dp.toPx()
                                    }
                                    drawLine(
                                        color       = markColor.copy(alpha = opacity),
                                        start       = Offset(x, 0f),
                                        end         = Offset(x, h),
                                        strokeWidth = strokeWidthPx
                                    )
                                }
                            }
                        }

                        activeSeries.forEachIndexed { _, chartSeries ->
                            val valueMap = valueByDateMap[chartSeries] ?: return@forEachIndexed
                            val points   = allDates.mapIndexedNotNull { i, date ->
                                val v = valueMap[date] ?: return@mapIndexedNotNull null
                                Pair(xOf(i), yOf(v))
                            }
                            if (points.size < 2) return@forEachIndexed

                            val fillPath = Path().apply {
                                points.forEachIndexed { idx, (x, y) ->
                                    if (idx == 0) moveTo(x, y) else lineTo(x, y)
                                }
                                lineTo(points.last().first, h)
                                lineTo(points.first().first, h)
                                close()
                            }
                            drawPath(fillPath, color = chartSeries.color.copy(alpha = 0.12f))

                            val forecastDash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)

                            val indexedPoints = allDates.mapIndexedNotNull { i, date ->
                                val v = valueMap[date] ?: return@mapIndexedNotNull null
                                Triple(xOf(i), yOf(v), date)
                            }

                            indexedPoints.zipWithNext().forEach { (p1, p2) ->
                                val (x1, y1, _) = p1
                                val (x2, y2, date2) = p2

                                val isForecastSegment = date2 in chartSeries.forecastDates

                                drawLine(
                                    color = chartSeries.color,
                                    start = Offset(x1, y1),
                                    end = Offset(x2, y2),
                                    strokeWidth = 2.dp.toPx(),
                                    cap = StrokeCap.Round,
                                    pathEffect = if (isForecastSegment) forecastDash else null
                                )
                            }

                            val peak = points.maxByOrNull { (_, y) -> -y } ?: points.first()
                            drawCircle(
                                color  = chartSeries.color,
                                radius = 3.5.dp.toPx(),
                                center = Offset(peak.first, peak.second)
                            )

                            allDates.forEachIndexed severityDots@{ i, date ->
                                val v = valueMap[date] ?: return@severityDots
                                val isForecastPoint = date in chartSeries.forecastDates

                                val sevColor = if (isForecastPoint) {
                                    PollenSeverity.fromForecast(v, chartSeries.indicator).color
                                } else {
                                    PollenSeverity.fromMeasured(v, chartSeries.indicator).color
                                }
                                drawCircle(
                                    color  = sevColor,
                                    radius = 2.5.dp.toPx(),
                                    center = Offset(xOf(i), yOf(v))
                                )
                            }
                        }

                        fun drawSymptomDayTop(x: Float, isMarkedDay: Boolean, badgeFeeling: Int?, event: HealthEvent?) {
                            val badgeCenterY = topLayout.badgeCenterY
                            if (isMarkedDay) {
                                drawChartText(drawContext.canvas, markedDayIcon, x, badgeCenterY, markedIconPaint)
                            }
                            if (badgeFeeling != null) {
                                drawCircle(
                                    color  = symptomFeelingColor(badgeFeeling),
                                    radius = badgeRadius,
                                    center = Offset(x, badgeCenterY)
                                )
                                badgePaint.color = symptomFeelingTextColor(badgeFeeling).toArgb()
                                val textY = badgeCenterY - (badgePaint.ascent() + badgePaint.descent()) / 2f
                                drawChartText(drawContext.canvas, "$badgeFeeling", x, textY, badgePaint)
                            }
                            val icons = healthEventIcons(event, allSymptoms)
                            if (badgeFeeling != null || isMarkedDay) {
                                icons.take(maxStackIcons).forEachIndexed { idx, icon ->
                                    drawChartText(drawContext.canvas, icon, x, topLayout.iconBaselines[idx], stackIconPaint)
                                }
                            } else if (icons.isNotEmpty()) {
                                val row     = icons.joinToString("")
                                val halfRow = rowIconPaint.measureText(row) / 2f
                                val rowX    = if (halfRow * 2 < w) x.coerceIn(halfRow, w - halfRow) else x
                                drawChartText(drawContext.canvas, row, rowX, 12.dp.toPx(), rowIconPaint)
                            }
                        }

                        if (showSymptoms && markedDates.isNotEmpty()) {
                            val marker = SymptomDayMarkerPainter(this, chartSurface, markColor)
                            allDates.forEachIndexed { i, date ->
                                if (date in markedDates) {
                                    val x        = xOf(i)
                                    val severity = symptomSeverityByDate[date]
                                    val event    = healthEventsByDate[date]

                                    activeSeries.forEach { chartSeries ->
                                        if (chartSeries.indicator == null) return@forEach
                                        val valueMap = valueByDateMap[chartSeries] ?: return@forEach
                                        val v = valueMap[date] ?: return@forEach
                                        with(marker) { draw(x, yOf(v)) }
                                    }

                                    val isMarkedDay = event?.hasMarkedDay == true
                                    drawSymptomDayTop(
                                        x            = x,
                                        isMarkedDay  = isMarkedDay,
                                        badgeFeeling = symptomDayBadgeFeeling(severity, isMarkedDay),
                                        event        = event
                                    )
                                }
                            }
                        }

                        if (showSymptoms && markedDates.isNotEmpty()) {
                            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                            inBetweenSymptomDays(markedDates, allDates, symptomSeverityByDate, healthEventsByDate).forEach { day ->
                                val x = xOf(day.leftIndex) + (xOf(day.rightIndex) - xOf(day.leftIndex)) * day.fraction
                                drawLine(
                                    color       = markColor.copy(alpha = 0.60f),
                                    start       = Offset(x, 0f),
                                    end         = Offset(x, h),
                                    strokeWidth = 1.dp.toPx(),
                                    pathEffect  = dashEffect
                                )
                                drawSymptomDayTop(x, day.isMarkedDay, day.badgeFeeling, healthEventsByDate[day.date])
                            }
                        }

                        val labelCount  = minOf(count, if (localZoom >= 2f) count else 7)
                        val widestLabel = longestDateLabels.maxOf { labelPaint.measureText(it) }
                        val minLabelStep = if (stepX > 0f) ceil((widestLabel + 6.dp.toPx()) / stepX) else count.toFloat()
                        val step        = maxOf(count.toFloat() / labelCount, minLabelStep, 1f)
                        trendLabelIndices(count, step, minLabelStep.toInt()).forEach { i ->
                            drawChartText(drawContext.canvas, dateLabels[i], xOf(i), h - 2.dp.toPx(), labelPaint)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        ChartLegend(
            activeSeries      = activeSeries,
            showSymptoms      = showSymptoms,
            healthEventsByDate = healthEventsByDate,
            medicationPeriods = medicationPeriods,
            monitoredSymptomIds = monitoredSymptomIds,
            allSymptoms       = allSymptoms
        )
    }
}

@Composable
private fun YAxisUnitLabel(largeWindow: Boolean, modifier: Modifier = Modifier) {
    Text(
        text     = AppStrings.get("season.unit", LocalAppLanguage.current),
        color    = MaterialTheme.colorScheme.chartAxisLabel,
        fontSize = if (largeWindow) ChartTextSize.ValueLabelLarge else ChartTextSize.ValueLabel,
        maxLines = 1,
        softWrap = false,
        modifier = modifier
            .padding(start = Spacing.xxs, bottom = Spacing.xxs)
            .clearAndSetSemantics { }
    )
}

@Composable
private fun YAxisLabels(
    axis:     TrendYAxis,
    height:   Dp,
    largeWindow: Boolean  = false,
    modifier: Modifier = Modifier
) {
    val density    = LocalDensity.current
    val vPadding   = 0.08f
    val yLabelSp   = if (largeWindow) ChartTextSize.ValueLabelLarge else ChartTextSize.ValueLabel
    val labelColor = MaterialTheme.colorScheme.chartAxisLabel.toArgb()

    Canvas(modifier = modifier.height(height)) {
        val canvasH = size.height
        val paint   = ChartTextPaint().apply {
            color       = labelColor
            textSize    = with(density) { yLabelSp.toPx() }
            textAlign   = RIGHT
            isAntiAlias = true
        }
        axis.ticks.forEach { tick ->
            val yFraction = 1f - (tick / axis.top) * (1f - 2 * vPadding) - vPadding
            val y = yFraction * canvasH
            drawChartText(drawContext.canvas, trendYAxisLabel(tick), size.width - 2.dp.toPx(), y + 4.dp.toPx(), paint)
        }
    }
}

@Composable
private fun ChartLegend(
    activeSeries:      List<ChartSeries>,
    showSymptoms:      Boolean,
    healthEventsByDate: Map<String, HealthEvent> = emptyMap(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    monitoredSymptomIds: Set<Long> = emptySet(),
    allSymptoms:       List<SymptomRecord> = emptyList()
) {
    val markColor = MaterialTheme.colorScheme.symptomMark
    val lang = LocalAppLanguage.current
    val healthLegendItems = trendLegendHealthEntries(healthEventsByDate, allSymptoms, lang)

    val monitoredLabel: String
    val monitoredIcon: String?
    if (monitoredSymptomIds.size == 1) {
        val id = monitoredSymptomIds.first()
        if (id == MARKED_DAY_SYMPTOM_ID) {
            monitoredLabel = AppStrings.get("pollen.marked_day_default", lang)
            monitoredIcon = null
        } else {
            val s = allSymptoms.find { it.id == id }
            monitoredLabel = s?.let { AppStrings.translateSymptomName(it.nameEt, lang) } ?: AppStrings.get("pollen.marked_day_default", lang)
            monitoredIcon = s?.icon
        }
    } else {
        monitoredLabel = AppStrings.get("pollen.marked_day_default", lang)
        monitoredIcon = null
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = MaterialTheme.shapes.medium,
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f)
        )
    ) {
        FlowRow(
            modifier              = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalArrangement   = Arrangement.spacedBy(Spacing.xs),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            activeSeries.forEach { s ->
                LegendItem(color = s.color, label = s.label, lineThicknessDp = 1.5f)
            }
            if (activeSeries.any { it.forecastDates.isNotEmpty() }) {
                LegendItem(
                    color = MaterialTheme.colorScheme.forecastLineLegend,
                    label = AppStrings.get("analysis.prognosed_label", lang),
                    dashed = true,
                    lineThicknessDp = 1.5f
                )
            }
            val singleIndicator = activeSeries.map { it.indicator }.distinct().singleOrNull()

            OhusereLegendItem(LOW,      severityRangeLabel(LOW, singleIndicator, lang))
            OhusereLegendItem(MODERATE, severityRangeLabel(MODERATE, singleIndicator, lang))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OhusereLegendItem(
                    HIGH,
                    severityRangeLabel(HIGH, singleIndicator, lang),
                    Modifier.weight(1f, fill = false)
                )
                SeverityInfoButton()
            }
            if (showSymptoms) {
                LegendItem(
                    color           = markColor,
                    label           = AppStrings.get("chart.symptom_day", lang),
                    lineThicknessDp = 1.5f,
                    symptomDayMarker = true
                )
                SymptomFeelingLegendItem(label = AppStrings.get("chart.feeling_scale", lang))
                if (trendLegendShowsMarkedDay(healthEventsByDate)) {
                    LegendItem(
                        color = markColor,
                        label = monitoredLabel,
                        icon  = monitoredIcon
                    )
                }
                healthLegendItems.forEach { (icon, label) ->
                    LegendItem(color = Color.Unspecified, label = label, icon = icon)
                }
            }
            if (medicationPeriods.isNotEmpty()) {
                medicationPeriods.distinctBy { it.medicationName to it.isCustom }.forEach { med ->
                    val color = medicationCategoryColor(med.category, med.medicationName)
                    val displayName = AppStrings.translateMedicationName(med.medicationName, lang, med.isCustom)
                    LegendItem(
                        color  = color.copy(alpha = 0.40f),
                        label  = "💊 $displayName",
                        isFill = true
                    )
                }
            }
        }
    }
}

@Composable
internal fun SymptomFeelingLegendItem(label: String, modifier: Modifier = Modifier) {
    Row(
        modifier              = modifier,
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        val badgeSize = with(LocalDensity.current) { ChartTextSize.BadgeDiameter.toDp() }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
            SymptomFeelingColors.indices.forEach { idx ->
                val feeling = idx + 1
                Box(
                    modifier         = Modifier
                        .size(badgeSize)
                        .clip(CircleShape)
                        .background(symptomFeelingColor(feeling))
                        .testTag("feeling-legend-$feeling"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text       = "$feeling",
                        color      = symptomFeelingTextColor(feeling),
                        style      = MaterialTheme.typography.feelingBadgeDigit
                    )
                }
            }
        }
        Text(
            text       = label,
            style      = MaterialTheme.typography.labelSmall,
            color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f),
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun LegendItem(
    color:           Color,
    label:           String,
    dashed:          Boolean = false,
    lineThicknessDp: Float?  = null,
    isFill:          Boolean = false,
    icon:            String? = null,
    symptomDayMarker: Boolean = false
) {
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        when {
            icon != null -> {
                Text(
                    text       = icon,
                    style      = MaterialTheme.typography.labelMedium
                )
            }
            label == symptomDisplayName(null) && !isFill && lineThicknessDp == null -> {
                Text(
                    text       = MARKED_DAY_ICON,
                    style      = MaterialTheme.typography.titleSmall,
                    color      = color,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            lineThicknessDp != null -> LegendLineSwatch(color, lineThicknessDp, dashed, symptomDayMarker)
            isFill -> {
                Box(
                    modifier = Modifier
                        .size(width = 14.dp, height = 8.dp)
                        .background(color, shape = RectangleShape)
                )
            }
            else -> {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(color)
                )
            }
        }
        Text(
            text       = label,
            style      = MaterialTheme.typography.labelSmall,
            color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f),
            fontWeight = if (dashed) FontWeight.Normal else FontWeight.Medium
        )
    }
}

@Composable
private fun LegendLineSwatch(color: Color, thicknessDp: Float, dashed: Boolean, symptomDayMarker: Boolean) {
    val haloColor = MaterialTheme.colorScheme.cardContainer
    Canvas(
        modifier = Modifier
            .size(width = 16.dp, height = if (symptomDayMarker) 12.dp else 8.dp)
            .then(if (symptomDayMarker) Modifier.testTag("symptom-day-legend-marker") else Modifier)
    ) {
        drawLine(
            color       = color,
            start       = Offset(0f, size.height / 2f),
            end         = Offset(size.width, size.height / 2f),
            strokeWidth = thicknessDp.dp.toPx(),
            cap         = StrokeCap.Round,
            pathEffect  = if (dashed) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())) else null
        )
        if (symptomDayMarker) with(SymptomDayMarkerPainter(this, haloColor, color)) { draw(size.width / 2f, size.height / 2f) }
    }
}

@Composable
private fun OhusereLegendItem(severity: PollenSeverity, label: String, modifier: Modifier = Modifier) {
    Row(
        modifier              = modifier,
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
    ) {
        OhuseirePollenLevelBadge(severity = severity, sizeDp = 12)
        Text(
            text       = label,
            style      = MaterialTheme.typography.labelSmall,
            color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f),
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun EmptyChartPlaceholder(modifier: Modifier) {
    Box(
        modifier         = modifier.height(120.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text  = AppStrings.get("analysis.no_data_period", LocalAppLanguage.current),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.cardHintText(0.45f)
        )
    }
}

private fun formatChartDate(iso: String): String {
    val parts = iso.split("-")
    if (parts.size != 3) return iso
    return "${parts[2].trimStart('0')}.${parts[1].trimStart('0')}"
}
