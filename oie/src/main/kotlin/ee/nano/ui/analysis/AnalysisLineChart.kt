package ee.nano.ui.analysis

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.HealthEvent
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.common.MARKED_DAY_ICON
import ee.nano.ui.common.analysisChartDescription
import ee.nano.ui.common.rememberIsActualTablet
import ee.nano.ui.common.symptomDisplayName
import ee.nano.ui.diary.medicationCategoryColor
import ee.nano.ui.oie.OhuseireOieLevelBadge
import ee.nano.ui.oie.SeverityInfoButton
import ee.nano.ui.oie.severityRangeLabel
import ee.nano.ui.theme.MedicationBandAlpha
import ee.nano.ui.theme.SeverityHigh
import ee.nano.ui.theme.SeverityLow
import ee.nano.ui.theme.SeverityModerate
import ee.nano.ui.theme.SeverityVeryHigh
import ee.nano.ui.theme.SymptomFeelingColors
import ee.nano.ui.theme.SymptomMarkColor
import ee.nano.ui.theme.symptomFeelingColor
import ee.nano.ui.theme.symptomFeelingTextColor
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val IndicatorSeriesColors: List<Color> = listOf(
    Color(0xFF43A047),
    Color(0xFF9C27B0),
    Color(0xFFF9A825),
    Color(0xFF8D6E63),
    Color(0xFF26A69A),
    Color(0xFFEF5350),
    Color(0xFF5C6BC0),
    Color(0xFF29B6F6),
)

private val SymptomVerticalColor = SymptomMarkColor

data class ChartSeries(
    val indicator: OieIndicator?,
    val label:     String,
    val points:    List<Pair<String, Float>>,
    val color:     Color,
    val forecastDates: Set<String> = emptySet()
)

@Composable
fun AnalysisLineChart(
    series:                 List<ChartSeries>,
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
    modifier:               Modifier                   = Modifier.fillMaxWidth(),
    onZoomChange:           ((Float) -> Unit)?         = null
) {
    val activeSeries = series.filter { it.points.size >= 2 }
    if (activeSeries.isEmpty()) {
        EmptyChartPlaceholder(modifier)
        return
    }

    val allDates = if (startDate != null && endDate != null) {
        ee.nano.util.DateUtils.generateDateSequence(startDate, endDate).toList()
    } else {
        activeSeries.flatMap { s -> s.points.map { it.first } }
            .distinct().sorted()
    }
    if (allDates.isEmpty()) { EmptyChartPlaceholder(modifier); return }

    val maxValue = activeSeries.flatMap { s -> s.points.map { it.second } }.maxOrNull()
        ?.coerceAtLeast(1f) ?: 1f

    val valueByDateMap: Map<ChartSeries, Map<String, Float>> = activeSeries.associateWith { s ->
        s.points.toMap()
    }

    val density        = LocalDensity.current
    val isActualTablet = rememberIsActualTablet()
    val yAxisWidth     = if (isActualTablet) 52.dp else 44.dp
    val vPadding       = 0.08f

    var localZoom by remember { mutableFloatStateOf(if (isActualTablet) zoomLevel.coerceAtLeast(1.5f) else zoomLevel) }
    LaunchedEffect(zoomLevel) {
        if (localZoom != zoomLevel) localZoom = zoomLevel
    }

    val chartLang = LocalAppLanguage.current
    val chartDescription = remember(activeSeries, allDates, markedDates, symptomSeverityByDate, showSymptoms, chartLang) {
        analysisChartDescription(activeSeries, allDates, markedDates, symptomSeverityByDate, showSymptoms, chartLang)
    }

    Column(modifier = modifier) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val screenWidth    = maxWidth
            val chartBodyWidth = (screenWidth - yAxisWidth) * localZoom

            Row(modifier = Modifier.fillMaxWidth()) {
                YAxisLabels(
                    maxValue = maxValue,
                    height   = chartHeight,
                    isTablet = isActualTablet,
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
                        val stepX = w / (count - 1).coerceAtLeast(1).toFloat()

                        fun xOf(dateIndex: Int) = dateIndex * stepX
                        fun yOf(value: Float)   = h - (value / maxValue) * h * (1f - 2 * vPadding) - h * vPadding

                        if (medicationPeriods.isNotEmpty() && allDates.isNotEmpty()) {
                            allDates.forEachIndexed { i, date ->
                                val activeMedsOnDay = medicationPeriods.filter { it.isActiveOnDate(date) }
                                activeMedsOnDay.forEach { period ->
                                    val color  = medicationCategoryColor(period.category, period.medicationName)
                                    val x      = xOf(i)
                                    val halfStep = stepX / 2f
                                    drawRect(
                                        color    = color.copy(alpha = MedicationBandAlpha),
                                        topLeft  = Offset((x - halfStep).coerceAtLeast(0f), 0f),
                                        size     = Size((halfStep * 2).coerceAtMost(w - (x - halfStep)), h)
                                    )
                                }
                            }
                        }

                        val singleIndicator = activeSeries.map { it.indicator }.distinct().singleOrNull()
                        val (t1, t2) = singleIndicator?.getThresholds() ?: (null to null)

                        if (t1 != null && t2 != null) {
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
                                        color = Color.Gray.copy(alpha = 0.25f),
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
                                        val x = xOf(i)
                                        val stripOpacity = 0.08f + (severity.coerceIn(1, 5) / 5f) * 0.22f
                                        val halfStep     = stepX / 2f
                                        val stripH       = 8.dp.toPx()
                                        drawRect(
                                            color    = SymptomMarkColor.copy(alpha = stripOpacity),
                                            topLeft  = Offset((x - halfStep).coerceAtLeast(0f), h - stripH),
                                            size     = Size(halfStep * 2, stripH)
                                        )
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
                                        color       = SymptomVerticalColor.copy(alpha = opacity),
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
                                    OieSeverity.fromForecast(v.toString(), chartSeries.indicator).color
                                } else {
                                    OieSeverity.fromMeasured(v.toString(), chartSeries.indicator).color
                                }
                                drawCircle(
                                    color  = sevColor,
                                    radius = 2.5.dp.toPx(),
                                    center = Offset(xOf(i), yOf(v))
                                )
                            }
                        }

                        if (showSymptoms && markedDates.isNotEmpty()) {
                            val badgePaint = android.graphics.Paint().apply {
                                textSize    = with(density) { 9.sp.toPx() }
                                textAlign   = android.graphics.Paint.Align.CENTER
                                isAntiAlias = true
                                typeface    = android.graphics.Typeface.DEFAULT_BOLD
                                color       = android.graphics.Color.WHITE
                            }
                            val crossSz = 4.dp.toPx()

                            allDates.forEachIndexed { i, date ->
                                if (date in markedDates) {
                                    val x        = xOf(i)
                                    val severity = symptomSeverityByDate[date]
                                    val event    = healthEventsByDate[date]

                            activeSeries.forEach { chartSeries ->
                                if (chartSeries.indicator == null) return@forEach
                                val valueMap = valueByDateMap[chartSeries]
                                    ?: return@forEach
                                        val v = valueMap[date] ?: return@forEach
                                        val crossY = yOf(v)
                                        drawLine(
                                            color       = SymptomVerticalColor.copy(alpha = 0.80f),
                                            start       = Offset(x - crossSz, crossY - crossSz),
                                            end         = Offset(x + crossSz, crossY + crossSz),
                                            strokeWidth = 1.5.dp.toPx()
                                        )
                                        drawLine(
                                            color       = SymptomVerticalColor.copy(alpha = 0.80f),
                                            start       = Offset(x + crossSz, crossY - crossSz),
                                            end         = Offset(x - crossSz, crossY + crossSz),
                                            strokeWidth = 1.5.dp.toPx()
                                        )
                                    }

                                    val badgeCenterY = 10.dp.toPx()
                                    val isMarkedDay  = event != null && event.hasQuickMark
                                    if (event != null && event.hasQuickMark) {
                                        val monitoredIcon = monitoredSymptomIds.firstOrNull()?.let { id ->
                                            if (id == -1L) null else allSymptoms.find { it.id == id }?.icon
                                        }

                                        if (monitoredIcon != null) {
                                            val iconPaint = android.graphics.Paint().apply {
                                                textSize = with(density) { 12.sp.toPx() }
                                                textAlign = android.graphics.Paint.Align.CENTER
                                                isAntiAlias = true
                                            }
                                            drawContext.canvas.nativeCanvas.drawText(monitoredIcon, x, badgeCenterY, iconPaint)
                                        } else {
                                            val iconPaint = android.graphics.Paint().apply {
                                                textSize = with(density) { 12.sp.toPx() }
                                                textAlign = android.graphics.Paint.Align.CENTER
                                                isAntiAlias = true
                                            }
                                            drawContext.canvas.nativeCanvas.drawText(MARKED_DAY_ICON, x, badgeCenterY, iconPaint)
                                        }
                                    }

                                    if (severity != null && !isMarkedDay) {
                                        drawCircle(
                                            color  = symptomFeelingColor(severity),
                                            radius = 8.dp.toPx(),
                                            center = Offset(x, badgeCenterY)
                                        )
                                        badgePaint.color = symptomFeelingTextColor(severity).toArgb()
                                        val textY = badgeCenterY -
                                            (badgePaint.ascent() + badgePaint.descent()) / 2f
                                        drawContext.canvas.nativeCanvas.drawText(
                                            "${severity.coerceIn(1, 5)}", x, textY, badgePaint
                                        )
                                    }

                                    if (severity != null || isMarkedDay) {
                                        val extraIcons = mutableListOf<String>()
                                        if (event?.hasAllergenEvent == true) extraIcons.add(if (event.allergens.size > 1) "🤧+" else "🤧")
                                        event?.symptomIds?.forEach { id ->
                                            val icon = allSymptoms.find { it.id == id }?.icon
                                            if (!icon.isNullOrEmpty()) extraIcons.add(icon)
                                        }
                                        
                                        val iconPaint = android.graphics.Paint().apply {
                                            textSize = with(density) { 11.sp.toPx() }
                                            textAlign = android.graphics.Paint.Align.CENTER
                                            isAntiAlias = true
                                        }
                                        extraIcons.distinct().take(3).forEachIndexed { idx, icon ->
                                            drawContext.canvas.nativeCanvas.drawText(icon, x, badgeCenterY + (20 + idx * 14).dp.toPx(), iconPaint)
                                        }

                                    } else if (event != null && (event.hasAllergenEvent || event.symptomIds.isNotEmpty())) {
                                        val iconPaint = android.graphics.Paint().apply {
                                            textSize = with(density) { 10.sp.toPx() }
                                            textAlign = android.graphics.Paint.Align.CENTER
                                            isAntiAlias = true
                                        }
                                        val icons = mutableListOf<String>()
                                        if (event.hasAllergenEvent) icons.add(if (event.allergens.size > 1) "🤧+" else "🤧")
                                        event.symptomIds.forEach { id ->
                                            val icon = allSymptoms.find { it.id == id }?.icon
                                            if (!icon.isNullOrEmpty()) icons.add(icon)
                                        }
                                        val marker = icons.distinct().joinToString("")
                                        drawContext.canvas.nativeCanvas.drawText(marker, x, 12.dp.toPx(), iconPaint)
                                    }
                                }
                            }
                        }

                        if (showSymptoms && markedDates.isNotEmpty() && allDates.isNotEmpty()) {
                            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                            markedDates.forEach { md ->
                                if (md !in allDates) {
                                    val first = allDates.first()
                                    val last  = allDates.last()
                                    if (md in first..last) {
                                        val leftIdx  = allDates.indexOfLast  { it <= md }
                                        val rightIdx = allDates.indexOfFirst { it >= md }
                                        if (leftIdx >= 0 && rightIdx >= 0 && leftIdx != rightIdx) {
                                            val daysLeft = daysBetween(allDates[leftIdx], md)
                                            val daysSpan = daysBetween(allDates[leftIdx], allDates[rightIdx])
                                            val fraction = if (daysSpan > 0) daysLeft.toFloat() / daysSpan else 0.5f
                                            val x = xOf(leftIdx) + (xOf(rightIdx) - xOf(leftIdx)) * fraction
                                            val event = healthEventsByDate[md]
                                            drawLine(
                                                color       = SymptomMarkColor.copy(alpha = 0.60f),
                                                start       = Offset(x, 0f),
                                                end         = Offset(x, h),
                                                strokeWidth = 1.dp.toPx(),
                                                pathEffect  = dashEffect
                                            )
                                            if (event != null && event.hasQuickMark) {
                                                val monitoredIcon = monitoredSymptomIds.firstOrNull()?.let { id ->
                                                    if (id == -1L) null else allSymptoms.find { it.id == id }?.icon
                                                }

                                                if (monitoredIcon != null) {
                                                    val iconPaint = android.graphics.Paint().apply {
                                                        textSize = with(density) { 12.sp.toPx() }
                                                        textAlign = android.graphics.Paint.Align.CENTER
                                                        isAntiAlias = true
                                                    }
                                                    drawContext.canvas.nativeCanvas.drawText(monitoredIcon, x, 12.dp.toPx(), iconPaint)
                                                } else {
                                                    val iconPaint = android.graphics.Paint().apply {
                                                        textSize = with(density) { 12.sp.toPx() }
                                                        textAlign = android.graphics.Paint.Align.CENTER
                                                        isAntiAlias = true
                                                    }
                                                    drawContext.canvas.nativeCanvas.drawText(MARKED_DAY_ICON, x, 12.dp.toPx(), iconPaint)
                                                }
                                            }

                                            if (event != null && (event.hasAllergenEvent || event.symptomIds.isNotEmpty())) {
                                                val iconPaint = android.graphics.Paint().apply {
                                                    textSize = with(density) { 12.sp.toPx() }
                                                    textAlign = android.graphics.Paint.Align.CENTER
                                                    isAntiAlias = true
                                                }
                                                val icons = mutableListOf<String>()
                                                if (event.hasAllergenEvent) icons.add(if (event.allergens.size > 1) "🤧+" else "🤧")
                                                event.symptomIds.forEach { id ->
                                                    val icon = allSymptoms.find { it.id == id }?.icon
                                                    if (!icon.isNullOrEmpty()) icons.add(icon)
                                                }
                                                val marker = icons.distinct().joinToString("")
                                                drawContext.canvas.nativeCanvas.drawText(marker, x, 12.dp.toPx(), iconPaint)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val labelCount  = minOf(count, if (zoomLevel >= 2f) count else 7)
                        val step        = (count.toFloat() / labelCount).coerceAtLeast(1f)
                        val labelColor  = android.graphics.Color.argb(153, 100, 100, 100)
                        val xLabelSp    = if (isActualTablet) 12.sp else 10.sp
                        val labelPaint  = android.graphics.Paint().apply {
                            color     = labelColor
                            textSize  = with(density) { xLabelSp.toPx() }
                            textAlign = android.graphics.Paint.Align.CENTER
                            isAntiAlias = true
                        }
                        var nextLabel = 0f
                        allDates.forEachIndexed { i, date ->
                            if (i >= nextLabel.toInt()) {
                                val x     = xOf(i)
                                val label = formatChartDate(date)
                                drawContext.canvas.nativeCanvas.drawText(label, x, h - 2.dp.toPx(), labelPaint)
                                nextLabel += step
                            }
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
private fun YAxisLabels(
    maxValue: Float,
    height:   Dp,
    isTablet: Boolean  = false,
    modifier: Modifier = Modifier
) {
    val density    = LocalDensity.current
    val vPadding   = 0.08f
    val ticks      = listOf(maxValue, maxValue * 0.75f, maxValue * 0.5f, maxValue * 0.25f, 0f)
    val yLabelSp   = if (isTablet) 11.sp else 9.sp

    Canvas(modifier = modifier.height(height)) {
        val canvasH = size.height
        val paint   = android.graphics.Paint().apply {
            color       = android.graphics.Color.argb(153, 100, 100, 100)
            textSize    = with(density) { yLabelSp.toPx() }
            textAlign   = android.graphics.Paint.Align.RIGHT
            isAntiAlias = true
        }
        ticks.forEach { tick ->
            val yFraction = 1f - (tick / maxValue) * (1f - 2 * vPadding) - vPadding
            val y = yFraction * canvasH
            val label = if (tick >= 1000f) "${(tick / 1000).toInt()}k"
                        else "${tick.toInt()}"
            drawContext.canvas.nativeCanvas.drawText(label, size.width - 2.dp.toPx(), y + 4.dp.toPx(), paint)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChartLegend(
    activeSeries:      List<ChartSeries>,
    showSymptoms:      Boolean,
    healthEventsByDate: Map<String, HealthEvent> = emptyMap(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList(),
    monitoredSymptomIds: Set<Long> = emptySet(),
    allSymptoms:       List<SymptomRecord> = emptyList()
) {
    val lang = LocalAppLanguage.current
    val healthLegendItems = healthEventsByDate.values
        .flatMap { event ->
            event.symptomIds.mapNotNull { id ->
                allSymptoms.find { it.id == id }?.let { s ->
                    Pair(s.icon, AppStrings.translateSymptomName(s.nameEt, lang))
                }
            } + event.allergens.map { _ -> Pair("🤧", AppStrings.get("allergen.name_label", lang)) }
        }
        .distinctBy { it.second }
        .take(10)

    val monitoredLabel: String
    val monitoredIcon: String?
    if (monitoredSymptomIds.size == 1) {
        val id = monitoredSymptomIds.first()
        if (id == -1L) {
            monitoredLabel = AppStrings.get("oie.marked_day_default", lang)
            monitoredIcon = null
        } else {
            val s = allSymptoms.find { it.id == id }
            monitoredLabel = s?.let { AppStrings.translateSymptomName(it.nameEt, lang) } ?: AppStrings.get("oie.marked_day_default", lang)
            monitoredIcon = s?.icon
        }
    } else {
        monitoredLabel = AppStrings.get("oie.marked_day_default", lang)
        monitoredIcon = null
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = MaterialTheme.shapes.small,
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f)
        )
    ) {
        FlowRow(
            modifier              = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement   = Arrangement.spacedBy(4.dp)
        ) {
            activeSeries.forEach { s ->
                LegendItem(color = s.color, label = s.label, lineThicknessDp = 1.5f)
            }
            if (activeSeries.any { it.forecastDates.isNotEmpty() }) {
                LegendItem(
                    color = Color.Gray.copy(alpha = 0.6f),
                    label = AppStrings.get("analysis.prognosed_label", lang),
                    dashed = true,
                    lineThicknessDp = 1.5f
                )
            }
            val singleIndicator = activeSeries.map { it.indicator }.distinct().singleOrNull()

            OhusereLegendItem(OieSeverity.LOW,      severityRangeLabel(OieSeverity.LOW, singleIndicator, lang))
            OhusereLegendItem(OieSeverity.MODERATE, severityRangeLabel(OieSeverity.MODERATE, singleIndicator, lang))
            OhusereLegendItem(OieSeverity.HIGH,     severityRangeLabel(OieSeverity.HIGH, singleIndicator, lang))
            SeverityInfoButton()
            if (showSymptoms) {
                LegendItem(
                    color           = SymptomVerticalColor,
                    label           = AppStrings.get("chart.symptom_day", lang),
                    lineThicknessDp = 1.5f
                )
                SymptomFeelingLegendItem(label = AppStrings.get("chart.feeling_scale", lang))
                LegendItem(
                    color = SymptomMarkColor,
                    label = monitoredLabel,
                    icon  = monitoredIcon
                )
                healthLegendItems.forEach { (icon, label) ->
                    LegendItem(color = Color.Unspecified, label = label, icon = icon)
                }
            }
            if (medicationPeriods.isNotEmpty()) {
                medicationPeriods.distinctBy { it.medicationName }.forEach { med ->
                    val color = medicationCategoryColor(med.category, med.medicationName)
                    val displayName = AppStrings.translateMedicationName(med.medicationName, lang)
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
private fun SymptomFeelingLegendItem(label: String) {
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            SymptomFeelingColors.indices.forEach { idx ->
                val feeling = idx + 1
                Box(
                    modifier         = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(symptomFeelingColor(feeling)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text       = "$feeling",
                        color      = symptomFeelingTextColor(feeling),
                        fontSize   = 8.sp,
                        fontWeight = FontWeight.Bold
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
    icon:            String? = null
) {
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        when {
            icon != null -> {
                Text(
                    text       = icon,
                    style      = MaterialTheme.typography.labelMedium,
                    fontSize   = 12.sp
                )
            }
            label == symptomDisplayName(null) && !isFill && lineThicknessDp == null -> {
                Text(
                    text       = MARKED_DAY_ICON,
                    style      = MaterialTheme.typography.titleSmall,
                    color      = color,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize   = 14.sp
                )
            }
            lineThicknessDp != null -> {
                Canvas(modifier = Modifier.size(width = 16.dp, height = 8.dp)) {
                    drawLine(
                        color       = color,
                        start       = Offset(0f, size.height / 2f),
                        end         = Offset(size.width, size.height / 2f),
                        strokeWidth = lineThicknessDp.dp.toPx(),
                        cap         = StrokeCap.Round,
                        pathEffect  = if (dashed) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())) else null
                    )
                }
            }
            isFill -> {
                Box(
                    modifier = Modifier
                        .size(width = 14.dp, height = 8.dp)
                        .background(color, shape = androidx.compose.foundation.shape.RoundedCornerShape(2.dp))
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
private fun OhusereLegendItem(severity: OieSeverity, label: String) {
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        OhuseireOieLevelBadge(severity = severity, sizeDp = 12)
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
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
        )
    }
}

private fun formatChartDate(iso: String): String {
    val parts = iso.split("-")
    if (parts.size != 3) return iso
    return "${parts[2].trimStart('0')}.${parts[1].trimStart('0')}"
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
