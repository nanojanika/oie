package ee.nano.ui.pollen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.enum.PollenSeverity.HIGH
import ee.nano.domain.enum.PollenSeverity.LOW
import ee.nano.domain.enum.PollenSeverity.MODERATE
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.PollenTrend
import ee.nano.domain.enum.PollenTrend.DOWN
import ee.nano.domain.enum.PollenTrend.STABLE
import ee.nano.domain.enum.PollenTrend.UP
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.savedCopyUpTo
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.bodyFinePrint
import ee.nano.ui.theme.Spacing
import ee.nano.ui.theme.SeverityTints

@Composable
fun SeasonBanner(
    modifier: Modifier = Modifier,
    station: PollenStation = PollenStation.DEFAULT,
    lastMeasuredDate: String? = null,
    dateRange: DateRange? = null,
    measurements: List<PollenMeasurement> = emptyList(),
    showLegend: Boolean = true
) {
    val lang = LocalAppLanguage.current
    val uriHandler = LocalUriHandler.current
    val compactHeight = rememberIsCompactHeight()

    val formattedLastMeasured = lastMeasuredDate?.let { date ->
        val iso = date.take(10)
        if (iso.length == 10) DateUtils.isoToDisplay(iso) else date
    }
    val periodText = pollenPeriodText(dateRange, measurements, lang)
    val savedCopyUpTo = measurements.savedCopyUpTo()
    val legendIndicator = measurements
        .map { it.indicator }
        .distinct()
        .singleOrNull()
        ?.let { PollenIndicator.fromId(it) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape    = MaterialTheme.shapes.medium,
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = SeverityTints.Banner)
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
                            text       = AppStrings.get("legend.pollen.title", lang),
                            style      = if (compactHeight) MaterialTheme.typography.titleSmall
                                         else MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color      = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    BannerSourceLocationLine(
                        text = "${AppStrings.get("pollen.source.brand", lang)}  •  ${station.name(lang)}",
                        isHeadline = !showLegend,
                        clickLabel = AppStrings.get("pollen.source.open_site", lang),
                        onClick    = { uriHandler.openUri("https://ohuseire.ee") }
                    )
                    formattedLastMeasured?.let {
                        BannerLastMeasuredLine("${AppStrings.get("pollen.source.latestMeasured", lang)} $it")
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

            savedCopyUpTo?.let {
                Spacer(Modifier.height(Spacing.sm))
                SavedPollenCopyNote(it)
            }

            if (showLegend) {
                Spacer(Modifier.height(if (compactHeight) 10.dp else 14.dp))

                Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    PollenLevelLegendRow(indicator = legendIndicator, spacing = if (compactHeight) 16.dp else 20.dp)

                    FlowRow(
                        modifier              = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(if (compactHeight) 16.dp else 20.dp),
                        verticalArrangement   = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        TrendLegendItem(UP, AppStrings.get("legend.trend.up", lang))
                        TrendLegendItem(DOWN, AppStrings.get("legend.trend.down", lang))
                        TrendLegendItem(STABLE, AppStrings.get("legend.trend.stable", lang))
                    }
                }
            }

            Spacer(Modifier.height(Spacing.md))
            val disclaimer = AppStrings.get("pollen.disclaimer", lang)
            Text(
                text = disclaimer,
                style = MaterialTheme.typography.bodyFinePrint,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
        }
    }
}

private fun pollenPeriodText(dateRange: DateRange?, measurements: List<PollenMeasurement>, lang: AppLanguage): String? {
    val dates = measurements.map { it.date }.filter { it.length == 10 }.sorted()
    val start = if (dates.isNotEmpty()) dates.first() else dateRange?.startIso ?: return null
    val end = if (dates.isNotEmpty()) dates.last() else dateRange?.endIso ?: return null

    return if (start == end) {
        AppStrings.get("pollen.trends.single_period_info", lang)
            .replace("{date}", DateUtils.isoToDisplay(start))
    } else {
        AppStrings.get("pollen.trends.period_info", lang)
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

@Composable
internal fun SeverityLegendRow(
    spacing: Dp,
    modifier: Modifier = Modifier,
    last: (@Composable () -> Unit)? = null,
    items: @Composable () -> Unit
) {
    FlowRow(
        modifier              = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalArrangement   = Arrangement.spacedBy(Spacing.sm),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        items()
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (last != null) Box(modifier = Modifier.weight(1f, fill = false)) { last() }
            SeverityInfoButton()
        }
    }
}

@Composable
internal fun PollenLevelLegendRow(indicator: PollenIndicator?, spacing: Dp, modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    SeverityLegendRow(
        spacing = spacing,
        modifier = modifier,
        last = { PollenSeverityLegendItem(HIGH, severityRangeLabel(HIGH, indicator, lang)) }
    ) {
        PollenSeverityLegendItem(LOW,      severityRangeLabel(LOW, indicator, lang))
        PollenSeverityLegendItem(MODERATE, severityRangeLabel(MODERATE, indicator, lang))
    }
}

@Composable
internal fun PollenSeverityLegendItem(severity: PollenSeverity, label: String, modifier: Modifier = Modifier) {
    Row(
        modifier              = modifier,
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        OhuseirePollenLevelBadge(severity = severity, sizeDp = 18)
        Text(
            text  = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.80f)
        )
    }
}

@Composable
internal fun TrendLegendItem(trend: PollenTrend, label: String, modifier: Modifier = Modifier) {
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

