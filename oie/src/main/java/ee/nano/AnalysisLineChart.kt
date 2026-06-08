package ee.nano

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val IndicatorSeriesColors: List<Color> = listOf(
    Color(0xFF43A047),
    Color(0xFF7CB342),
    Color(0xFFF9A825),
    Color(0xFF8D6E63),
    Color(0xFF26A69A),
    Color(0xFFEF5350),
    Color(0xFF5C6BC0),
    Color(0xFF29B6F6),
)

private val SymptomLineColor = Color(0xFFE53935)

data class ChartSeries(
    val indicator: OieIndicator,
    val points: List<Pair<String, Float>>,
    val color: Color
)

@Composable
fun AnalysisLineChart(
    series:       List<ChartSeries>,
    markedDates:  Set<String>     = emptySet(),
    zoomLevel:    Float           = 1f,
    showSymptoms: Boolean         = true,
    chartHeight:  Dp              = 220.dp,
    modifier:     Modifier        = Modifier.fillMaxWidth()
) {
    val activeSeries = series.filter { it.points.size >= 2 }
    if (activeSeries.isEmpty()) {
        EmptyChartPlaceholder(modifier)
        return
    }

    val allDates = activeSeries.flatMap { s -> s.points.map { it.first } }
        .distinct().sorted()
    if (allDates.isEmpty()) { EmptyChartPlaceholder(modifier); return }

    val maxValue = activeSeries.flatMap { s -> s.points.map { it.second } }.maxOrNull()
        ?.coerceAtLeast(1f) ?: 1f

    val valueByDateMap: Map<Int, Map<String, Float>> = activeSeries.associate { s ->
        s.indicator.id to s.points.toMap()
    }

    val density    = LocalDensity.current
    val yAxisWidth = 44.dp
    val xAxisHeight = 28.dp
    val vPadding   = 0.08f

    Column(modifier = modifier) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val screenWidth   = maxWidth
            val chartBodyWidth = (screenWidth - yAxisWidth) * zoomLevel

            Row(modifier = Modifier.fillMaxWidth()) {
                YAxisLabels(
                    maxValue = maxValue,
                    height   = chartHeight,
                    modifier = Modifier.width(yAxisWidth)
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState())
                ) {
                    Canvas(
                        modifier = Modifier
                            .width(chartBodyWidth)
                            .height(chartHeight)
                    ) {
                        val w     = size.width
                        val h     = size.height
                        val count = allDates.size
                        val stepX = w / (count - 1).coerceAtLeast(1).toFloat()

                        fun xOf(dateIndex: Int) = dateIndex * stepX
                        fun yOf(value: Float)   = h - (value / maxValue) * h * (1f - 2 * vPadding) - h * vPadding

                        if (showSymptoms && markedDates.isNotEmpty()) {
                            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                            allDates.forEachIndexed { i, date ->
                                if (date in markedDates) {
                                    val x = xOf(i)
                                    drawLine(
                                        color       = SymptomLineColor,
                                        start       = Offset(x, 0f),
                                        end         = Offset(x, h),
                                        strokeWidth = 1.5.dp.toPx(),
                                        pathEffect  = dashEffect
                                    )
                                    val sz  = 3.dp.toPx()
                                    val top = 2.dp.toPx()
                                    drawLine(SymptomLineColor, Offset(x - sz, top), Offset(x + sz, top + sz * 2), 1.5.dp.toPx())
                                    drawLine(SymptomLineColor, Offset(x + sz, top), Offset(x - sz, top + sz * 2), 1.5.dp.toPx())
                                }
                            }
                        }

                        activeSeries.forEachIndexed { _, chartSeries ->
                            val valueMap = valueByDateMap[chartSeries.indicator.id] ?: return@forEachIndexed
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

                            val linePath = Path().apply {
                                points.forEachIndexed { idx, (x, y) ->
                                    if (idx == 0) moveTo(x, y) else lineTo(x, y)
                                }
                            }
                            drawPath(
                                path  = linePath,
                                color = chartSeries.color,
                                style = Stroke(
                                    width = 2.dp.toPx(),
                                    cap   = StrokeCap.Round,
                                    join  = StrokeJoin.Round
                                )
                            )

                            val peak = points.maxByOrNull { (_, y) -> -y } ?: points.first()
                            drawCircle(
                                color  = chartSeries.color,
                                radius = 3.5.dp.toPx(),
                                center = Offset(peak.first, peak.second)
                            )
                        }

                        val labelCount  = minOf(count, if (zoomLevel >= 2f) count else 7)
                        val step        = (count.toFloat() / labelCount).coerceAtLeast(1f)
                        val labelColor  = android.graphics.Color.argb(153, 100, 100, 100)
                        val labelPaint  = android.graphics.Paint().apply {
                            color     = labelColor
                            textSize  = with(density) { 10.sp.toPx() }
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
        ChartLegend(activeSeries = activeSeries, showSymptoms = showSymptoms)
    }
}

@Composable
private fun YAxisLabels(
    maxValue: Float,
    height:   Dp,
    modifier: Modifier = Modifier
) {
    val density    = LocalDensity.current
    val vPadding   = 0.08f
    val ticks      = listOf(maxValue, maxValue * 0.75f, maxValue * 0.5f, maxValue * 0.25f, 0f)

    Canvas(modifier = modifier.height(height)) {
        val h       = size.width
        val canvasH = size.height
        val paint   = android.graphics.Paint().apply {
            color       = android.graphics.Color.argb(153, 100, 100, 100)
            textSize    = with(density) { 9.sp.toPx() }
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

@Composable
private fun ChartLegend(
    activeSeries: List<ChartSeries>,
    showSymptoms: Boolean
) {
    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment     = Alignment.CenterVertically
    ) {
        activeSeries.forEach { s ->
            LegendItem(color = s.color, label = "${s.indicator.icon} ${s.indicator.displayNameEt}")
        }
        if (showSymptoms) {
            LegendItem(color = SymptomLineColor, label = "✕ Sümptomipäev", dashed = true)
        }
    }
}

@Composable
private fun LegendItem(color: Color, label: String, dashed: Boolean = false) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text  = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f),
            fontWeight = if (dashed) FontWeight.Normal else FontWeight.Medium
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
            text  = "Andmeid pole valitud vahemiku jaoks",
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
