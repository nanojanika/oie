package ee.nano.ui.oie

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.enum.OieStation
import ee.nano.ui.common.rememberIsLandscape
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SeasonBanner(station: OieStation = OieStation.DEFAULT) {
    val lang = LocalAppLanguage.current
    val unit = AppStrings.get("season.unit", lang)
    val uriHandler = LocalUriHandler.current
    val isLandscape = rememberIsLandscape()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { uriHandler.openUri("https://ohuseire.ee") },
        shape    = MaterialTheme.shapes.large,
        colors   = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        val vPad  = if (isLandscape) 10.dp else 16.dp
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
                        text       = AppStrings.get("season.title", lang),
                        style      = if (isLandscape) MaterialTheme.typography.titleSmall
                                     else MaterialTheme.typography.titleMedium,
                        color      = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text  = "Ohuseire.ee  •  ${station.name(lang)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                    )
                    if (!isLandscape) {
                        Text(
                            text  = AppStrings.get("oie.data_source", lang),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.55f)
                        )
                    }
                }
            }
            Spacer(Modifier.height(if (isLandscape) 6.dp else 10.dp))
            FlowRow(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement   = Arrangement.spacedBy(4.dp)
            ) {
                OhusereSeverityLegendItem(OieSeverity.LOW,      "${OieSeverity.LOW.label(lang)} (< 10 $unit)")
                OhusereSeverityLegendItem(OieSeverity.MODERATE, "${OieSeverity.MODERATE.label(lang)} (10–100 $unit)")
                OhusereSeverityLegendItem(OieSeverity.HIGH,     "${OieSeverity.HIGH.label(lang)} (> 100 $unit)")
            }
        }
    }
}

@Composable
internal fun OhusereSeverityLegendItem(severity: OieSeverity, label: String) {
    Row(
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        OhuseireOieLevelBadge(severity = severity, sizeDp = 18)
        Text(
            text  = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.80f)
        )
    }
}
