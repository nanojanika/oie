package ee.nano.ui.oie

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.OieTrend
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.OieMeasurement
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.bodyFinePrint
import ee.nano.ui.theme.Spacing
import ee.nano.ui.theme.forecastLineLegend

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SeasonBanner(
    modifier: Modifier = Modifier,
    station: OieStation = OieStation.DEFAULT,
    showForecastLegend: Boolean = false,
    lastMeasuredDate: String? = null,
    dateRange: DateRange? = null,
    measurements: List<OieMeasurement> = emptyList(),
    showLegend: Boolean = true
) {
    val lang = LocalAppLanguage.current
    val uriHandler = LocalUriHandler.current
    val compactHeight = rememberIsCompactHeight()

    val formattedLastMeasured = lastMeasuredDate?.let { date ->
        val iso = date.take(10)
        if (iso.length == 10) DateUtils.isoToDisplay(iso) else date
    }
    val periodText = oiePeriodText(dateRange, measurements, lang)
    val legendIndicator = measurements
        .map { it.indicator }
        .distinct()
        .singleOrNull()
        ?.let { OieIndicator.fromId(it) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape    = MaterialTheme.shapes.large,
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f)
        )
    ) {
        val vPad  = if (compactHeight) 12.dp else 16.dp
        val hPad  = if (compactHeight) 16.dp else 20.dp
        val emojiSize = if (compactHeight) EmojiSize.Avatar else EmojiSize.EmptyState

        Column(modifier = Modifier.padding(horizontal = hPad, vertical = vPad)) {
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compactHeight) 12.dp else 16.dp)
            ) {
                Text("🌸", fontSize = emojiSize)
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
                    if (showLegend) {
                        Text(
                            text       = AppStrings.get("legend.oie.title", lang),
                            style      = if (compactHeight) MaterialTheme.typography.titleSmall
                                         else MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color      = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    BannerSourceLocationLine(
                        text = "${AppStrings.get("oie.source.brand", lang)}  •  ${station.name(lang)}",
                        isHeadline = !showLegend,
                        clickLabel = AppStrings.get("oie.source.open_site", lang),
                        onClick    = { uriHandler.openUri("https://ohuseire.ee") }
                    )
                    formattedLastMeasured?.let {
                        BannerLastMeasuredLine("${AppStrings.get("oie.source.latestMeasured", lang)} $it")
                    }
                }
            }

            periodText?.let {
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    text = it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                )
            }
            
            if (showLegend) {
                Spacer(Modifier.height(if (compactHeight) 10.dp else 14.dp))
                
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    SeverityLegendRow(spacing = if (compactHeight) 16.dp else 20.dp) {
                        OieSeverityLegendItem(OieSeverity.LOW,      severityRangeLabel(OieSeverity.LOW, legendIndicator, lang))
                        OieSeverityLegendItem(OieSeverity.MODERATE, severityRangeLabel(OieSeverity.MODERATE, legendIndicator, lang))
                        OieSeverityLegendItem(OieSeverity.HIGH,     severityRangeLabel(OieSeverity.HIGH, legendIndicator, lang))
                    }
                    
                    FlowRow(
                        modifier              = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(if (compactHeight) 16.dp else 20.dp),
                        verticalArrangement   = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        TrendLegendItem(OieTrend.UP, AppStrings.get("legend.trend.up", lang))
                        TrendLegendItem(OieTrend.DOWN, AppStrings.get("legend.trend.down", lang))
                        TrendLegendItem(OieTrend.STABLE, AppStrings.get("legend.trend.stable", lang))
                        
                        if (showForecastLegend) {
                            ForecastLineLegendItem()
                        }
                    }
                }
            }

            Spacer(Modifier.height(Spacing.md))
            val disclaimer = AppStrings.get("oie.disclaimer", lang)
            Text(
                text = disclaimer,
                style = MaterialTheme.typography.bodyFinePrint,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}

private fun oiePeriodText(dateRange: DateRange?, measurements: List<OieMeasurement>, lang: AppLanguage): String? {
    val dates = measurements.map { it.measured.take(10) }.filter { it.length == 10 }.sorted()
    val start = if (dates.isNotEmpty()) dates.first() else dateRange?.startIso ?: return null
    val end = if (dates.isNotEmpty()) dates.last() else dateRange?.endIso ?: return null
    
    return if (start == end) {
        AppStrings.get("oie.trends.single_period_info", lang)
            .replace("{date}", DateUtils.isoToDisplay(start))
    } else {
        AppStrings.get("oie.trends.period_info", lang)
            .replace("{start}", DateUtils.isoToDisplay(start))
            .replace("{end}", DateUtils.isoToDisplay(end))
    }
}

@Composable
internal fun BannerSourceLocationLine(
    text: String,
    isHeadline: Boolean,
    modifier: Modifier = Modifier,
    clickLabel: String? = null,
    onClick: (() -> Unit)? = null
) {
    if (onClick == null) {
        BannerSourceLocationText(text, isHeadline, isLink = false, modifier = modifier)
        return
    }
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick),
        contentAlignment = Alignment.CenterStart
    ) {
        BannerSourceLocationText(text, isHeadline, isLink = true)
    }
}

@Composable
private fun BannerSourceLocationText(text: String, isHeadline: Boolean, isLink: Boolean, modifier: Modifier = Modifier) {
    val compactHeight = rememberIsCompactHeight()
    Text(
        text       = text,
        modifier   = modifier,
        style      = when {
            !isHeadline -> MaterialTheme.typography.bodyMedium
            compactHeight -> MaterialTheme.typography.titleSmall
            else        -> MaterialTheme.typography.titleMedium
        },
        fontWeight = if (isHeadline) FontWeight.Bold else FontWeight.Normal,
        color      = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (isHeadline) 1.0f else 0.75f),
        textDecoration = if (isLink) TextDecoration.Underline else null
    )
}

@Composable
internal fun BannerLastMeasuredLine(text: String, modifier: Modifier = Modifier) {
    Text(
        text  = text,
        modifier = modifier,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SeverityLegendRow(spacing: Dp, modifier: Modifier = Modifier, items: @Composable () -> Unit) {
    Row(
        modifier          = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FlowRow(
            modifier              = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalArrangement   = Arrangement.spacedBy(Spacing.sm)
        ) {
            items()
        }
        SeverityInfoButton()
    }
}

@Composable
internal fun OieSeverityLegendItem(severity: OieSeverity, label: String, modifier: Modifier = Modifier) {
    Row(
        modifier              = modifier,
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        OhuseireOieLevelBadge(severity = severity, sizeDp = 18)
        Text(
            text  = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.80f)
        )
    }
}

@Composable
internal fun TrendLegendItem(trend: OieTrend, label: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        TrendArrow(trend = trend)
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.80f)
        )
    }
}

@Composable
internal fun ForecastLineLegendItem(modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    val lineColor = MaterialTheme.colorScheme.forecastLineLegend
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Canvas(modifier = Modifier.size(width = 24.dp, height = 4.dp)) {
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
            drawLine(
                color = lineColor,
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width, size.height / 2f),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = dashEffect
            )
        }
        Text(
            text = AppStrings.get("forecast.label.forecasted", lang),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.80f)
        )
    }
}
