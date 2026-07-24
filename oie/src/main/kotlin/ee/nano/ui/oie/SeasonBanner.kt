package ee.nano.ui.oie

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.enum.OieStation
import ee.nano.domain.enum.OieTrend
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SeasonBanner(
    station: OieStation = OieStation.DEFAULT,
    showForecastLegend: Boolean = false
) {
    val lang = LocalAppLanguage.current
    val unit = AppStrings.get("season.unit", lang)
    val uriHandler = LocalUriHandler.current
    val isLandscape = rememberIsLandscape()
    
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { uriHandler.openUri("https://ohuseire.ee") },
        shape    = MaterialTheme.shapes.large,
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f)
        )
    ) {
        val vPad  = if (isLandscape) 12.dp else 16.dp
        val hPad  = if (isLandscape) 16.dp else 20.dp
        val emoji = if (isLandscape) 28 else 36

        Column(modifier = Modifier.padding(horizontal = hPad, vertical = vPad)) {
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (isLandscape) 12.dp else 16.dp)
            ) {
                Text("🌸", style = MaterialTheme.typography.headlineMedium.copy(fontSize = emoji.toFloat().let { androidx.compose.ui.unit.TextUnit(it, androidx.compose.ui.unit.TextUnitType.Sp) }))
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text       = AppStrings.get("legend.oie.title", lang),
                        style      = if (isLandscape) MaterialTheme.typography.titleSmall
                                     else MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color      = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text  = "Ohuseire.ee  •  ${station.name(lang)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                    )
                }
            }
            
            Spacer(Modifier.height(if (isLandscape) 10.dp else 14.dp))
            
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (isLandscape) 16.dp else 20.dp),
                    verticalArrangement   = Arrangement.spacedBy(8.dp)
                ) {
                    OieSeverityLegendItem(OieSeverity.LOW,      "${OieSeverity.LOW.label(lang)} (< 10 $unit)")
                    OieSeverityLegendItem(OieSeverity.MODERATE, "${OieSeverity.MODERATE.label(lang)} (10–100 $unit)")
                    OieSeverityLegendItem(OieSeverity.HIGH,     "${OieSeverity.HIGH.label(lang)} (> 100 $unit)")
                }
                
                FlowRow(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(if (isLandscape) 16.dp else 20.dp),
                    verticalArrangement   = Arrangement.spacedBy(8.dp)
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
    }
}

@Composable
internal fun OieSeverityLegendItem(severity: OieSeverity, label: String) {
    Row(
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
internal fun TrendLegendItem(trend: OieTrend, label: String) {
    Row(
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
internal fun ForecastLineLegendItem() {
    val lang = LocalAppLanguage.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Canvas(modifier = Modifier.size(width = 24.dp, height = 4.dp)) {
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
            drawLine(
                color = Color.Gray.copy(alpha = 0.6f),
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
