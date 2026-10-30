package ee.nano.ui.pollen

import ee.nano.ui.common.describedByParent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.MultiContentMeasurePolicy
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.PollenSeverity
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.Spacing
import ee.nano.ui.theme.textColor
import ee.nano.util.LocalAppLanguage
import kotlin.math.max
import kotlin.math.min

internal const val SPECIES_CHIP_LEVEL_TAG = "species-chip-level"

internal const val SPECIES_CHIP_VALUE_TAG = "species-chip-value"

internal const val SPECIES_CHIP_NAME_TAG = "species-chip-name"

private val MIN_NAME_WIDTH = 24.dp

@Composable
internal fun SpeciesLevelChip(
    icon: String,
    name: String,
    value: String,
    severity: PollenSeverity,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.surfaceVariant
) {
    val lang = LocalAppLanguage.current
    val textColor = severity.textColor(MaterialTheme.colorScheme)
    val description = speciesChipDescription(name, value, severity, lang)
    Layout(
        contents = listOf(
            { Text(text = icon, fontSize = EmojiSize.SpeciesChip, modifier = Modifier.describedByParent()) },
            {
                Text(
                    text     = name,
                    style    = MaterialTheme.typography.labelSmall,
                    color    = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag(SPECIES_CHIP_NAME_TAG).describedByParent()
                )
            },
            {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        text       = value,
                        style      = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color      = textColor,
                        maxLines   = 1,
                        softWrap   = false,
                        modifier   = Modifier.testTag(SPECIES_CHIP_VALUE_TAG).describedByParent()
                    )
                    LevelWord(severity, Modifier.testTag(SPECIES_CHIP_LEVEL_TAG).describedByParent())
                }
            }
        ),
        modifier = modifier
            .semantics(mergeDescendants = true) { contentDescription = description }
            .clip(RoundedCornerShape(8.dp))
            .background(container)
            .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
        measurePolicy = speciesChipMeasurePolicy
    )
}

internal const val TOTAL_CHIP_LEVEL_TAG = "total-chip-level"

@Composable
internal fun LevelWord(severity: PollenSeverity, modifier: Modifier = Modifier) {
    if (severity == PollenSeverity.NONE) return
    Text(
        text       = severity.label(LocalAppLanguage.current),
        style      = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color      = severity.textColor(MaterialTheme.colorScheme),
        maxLines   = 1,
        softWrap   = false,
        modifier   = modifier
    )
}

private val speciesChipMeasurePolicy = MultiContentMeasurePolicy { (iconPart, namePart, tailPart), constraints ->
    val gap = Spacing.xs.roundToPx()
    val tailGap = (Spacing.xs + Spacing.xxs).roundToPx()
    val maxWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else Constraints.Infinity
    val iconPlaceable = iconPart.single().measure(Constraints())
    val tailWidth = tailPart.single().maxIntrinsicWidth(Constraints.Infinity)
    val nameWidth = namePart.single().maxIntrinsicWidth(Constraints.Infinity)
    val beside = maxWidth - iconPlaceable.width - gap - tailGap - tailWidth
    val oneLine = beside >= min(nameWidth, MIN_NAME_WIDTH.roundToPx())
    if (oneLine) {
        val namePlaceable = namePart.single().measure(Constraints(maxWidth = max(0, min(nameWidth, beside))))
        val tailPlaceable = tailPart.single().measure(Constraints(maxWidth = tailWidth))
        val width = iconPlaceable.width + gap + namePlaceable.width + tailGap + tailPlaceable.width
        val height = maxOf(iconPlaceable.height, namePlaceable.height, tailPlaceable.height)
        layout(width, height) {
            var x = 0
            iconPlaceable.place(x, (height - iconPlaceable.height) / 2)
            x += iconPlaceable.width + gap
            namePlaceable.place(x, (height - namePlaceable.height) / 2)
            x += namePlaceable.width + tailGap
            tailPlaceable.place(x, (height - tailPlaceable.height) / 2)
        }
    } else {
        val nameMax = max(0, maxWidth - iconPlaceable.width - gap)
        val namePlaceable = namePart.single().measure(Constraints(maxWidth = min(nameWidth, nameMax)))
        val tailPlaceable = tailPart.single().measure(Constraints(maxWidth = maxWidth))
        val firstHeight = max(iconPlaceable.height, namePlaceable.height)
        val width = max(iconPlaceable.width + gap + namePlaceable.width, tailPlaceable.width)
        layout(width, firstHeight + tailPlaceable.height) {
            iconPlaceable.place(0, (firstHeight - iconPlaceable.height) / 2)
            namePlaceable.place(iconPlaceable.width + gap, (firstHeight - namePlaceable.height) / 2)
            tailPlaceable.place(0, firstHeight)
        }
    }
}
