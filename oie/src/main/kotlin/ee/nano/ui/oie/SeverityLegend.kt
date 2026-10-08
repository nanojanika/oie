package ee.nano.ui.oie

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.sheetContainer
import ee.nano.ui.theme.Spacing

fun severityRangeLabel(
    level: OieSeverity,
    indicator: OieIndicator?,
    lang: AppLanguage
): String {
    val name = level.label(lang)
    val range = indicator?.let { severityRange(level, it) } ?: return name
    return "$name ($range ${AppStrings.get("season.unit", lang)})"
}

fun severityRange(level: OieSeverity, indicator: OieIndicator): String? =
    severityRange(level, indicator.getThresholds())

fun severityRange(level: OieSeverity, thresholds: Pair<Float, Float>): String? {
    val (lowMod, modHigh) = thresholds
    return when (level) {
        OieSeverity.LOW      -> "< ${formatThreshold(lowMod)}"
        OieSeverity.MODERATE -> "${formatThreshold(lowMod)}–${formatThreshold(modHigh)}"
        OieSeverity.HIGH     -> "> ${formatThreshold(modHigh)}"
        else                    -> null
    }
}

private fun formatThreshold(value: Float): String =
    if (value % 1f == 0f) value.toInt().toString() else value.toString()

@Composable
fun SeverityInfoButton(modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    var showSheet by rememberSaveable { mutableStateOf(false) }

    IconButton(onClick = { showSheet = true }, modifier = modifier) {
        Icon(
            imageVector        = Icons.Outlined.Info,
            contentDescription = AppStrings.get("severity.thresholds.info_cd", lang),
            tint               = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
            modifier           = Modifier.size(16.dp)
        )
    }

    if (showSheet) {
        SeverityThresholdsSheet(onDismiss = { showSheet = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeverityThresholdsSheet(onDismiss: () -> Unit) {
    val lang = LocalAppLanguage.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.sheetContainer
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(Spacing.md)
        ) {
            Text(
                text = AppStrings.get("severity.thresholds.title", lang),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = AppStrings.get("severity.thresholds.intro", lang),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = AppStrings.get("severity.thresholds.unit_note", lang)
                    .replace("{unit}", AppStrings.get("season.unit", lang)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
            )

            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                ThresholdRow(
                    species  = AppStrings.get("severity.thresholds.col_species", lang),
                    low      = OieSeverity.LOW.label(lang),
                    moderate = OieSeverity.MODERATE.label(lang),
                    high     = OieSeverity.HIGH.label(lang),
                    isHeader = true
                )
                HorizontalDivider()
                OieIndicator.entries.forEach { indicator ->
                    ThresholdRow(
                        species  = "${indicator.icon} ${indicator.displayName(lang)}",
                        low      = severityRange(OieSeverity.LOW, indicator).orEmpty(),
                        moderate = severityRange(OieSeverity.MODERATE, indicator).orEmpty(),
                        high     = severityRange(OieSeverity.HIGH, indicator).orEmpty()
                    )
                }
                val generic = OieSeverity.GENERIC_THRESHOLDS
                val totalLabel = AppStrings.get("severity.thresholds.row_total", lang)
                ThresholdRow(
                    species  = "Σ $totalLabel",
                    spokenSpecies = totalLabel,
                    low      = severityRange(OieSeverity.LOW, generic).orEmpty(),
                    moderate = severityRange(OieSeverity.MODERATE, generic).orEmpty(),
                    high     = severityRange(OieSeverity.HIGH, generic).orEmpty()
                )
            }

            Text(
                text = AppStrings.get("severity.thresholds.total_note", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
            )

            Text(
                text = AppStrings.get("severity.thresholds.source", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
            )
        }
    }
}

@Composable
private fun ThresholdRow(
    species: String,
    low: String,
    moderate: String,
    high: String,
    isHeader: Boolean = false,
    spokenSpecies: String = species
) {
    val style = if (isHeader) MaterialTheme.typography.labelMedium
                else MaterialTheme.typography.bodySmall
    val weight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal

    val rowSemantics = if (isHeader) Modifier else Modifier.semantics(mergeDescendants = true) {
        contentDescription = "$spokenSpecies: $low, $moderate, $high"
    }

    Row(
        modifier = Modifier.fillMaxWidth().then(rowSemantics),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = species,
            style = style,
            fontWeight = if (isHeader) weight else FontWeight.Medium,
            modifier = Modifier.weight(1.4f)
        )
        listOf(low, moderate, high).forEach { cell ->
            Text(
                text = cell,
                style = style,
                fontWeight = weight,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
    }
}
