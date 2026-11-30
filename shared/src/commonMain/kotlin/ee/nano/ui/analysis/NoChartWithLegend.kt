package ee.nano.ui.analysis

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import ee.nano.domain.enum.PollenIndicator
import ee.nano.ui.pollen.PollenLevelLegendRow
import ee.nano.ui.theme.Spacing

@Composable
internal fun NoChartWithLegend(
    selectedIndicatorIds: Set<Int>,
    modifier: Modifier = Modifier,
    message: @Composable () -> Unit
) {
    val indicator = selectedIndicatorIds.singleOrNull()?.let { PollenIndicator.fromId(it) }
    Column(
        modifier = modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        message()
        PollenLevelLegendRow(indicator = indicator, spacing = Spacing.lg)
    }
}
