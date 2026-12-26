package ee.nano.ui.common

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.UserProfile
import ee.nano.ui.common.ContextMenu.PERSON
import ee.nano.ui.common.ContextMenu.PLACE
import ee.nano.ui.theme.Spacing
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

private val CHIP_GAP = 6.dp
private val MENU_NOTE_WIDTH = 248.dp

@Composable
fun SharedContextMenus(
    selectedContext: SelectedAppContext,
    profile: UserProfile,
    linkedChildren: List<LinkedChild>,
    dependents: List<DependentPerson>,
    openMenu: ContextMenu?,
    onOpenMenuChanged: (ContextMenu?) -> Unit,
    onPersonTargetChanged: (String?) -> Unit,
    onSelectedStationChanged: (PollenStation) -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val persons = menuPersons(selectedContext.activePerson, profile, linkedChildren, dependents, lang)

    ChipPair(
        modifier = modifier,
        first = {
            ContextMenuChip(
                value = personLabel(selectedContext.activePerson, profile, linkedChildren, dependents, lang),
                nameKey = "context.person",
                open = openMenu == PERSON,
                onOpenChanged = { onOpenMenuChanged(PERSON.takeIf { _ -> it }) },
                enabled = persons.isNotEmpty()
            ) {
                persons.forEach { person ->
                    PersonRow(person, onChoose = {
                        onOpenMenuChanged(null)
                        onPersonTargetChanged(person.id)
                    })
                }
            }
        },
        second = {
            ContextMenuChip(
                value = selectedContext.station.name(lang),
                nameKey = "context.place",
                open = openMenu == PLACE,
                onOpenChanged = { onOpenMenuChanged(PLACE.takeIf { _ -> it }) }
            ) {
                PollenStation.entries.forEach { station ->
                    StationRow(station.name(lang), selected = station == selectedContext.station, onChoose = {
                        onOpenMenuChanged(null)
                        onSelectedStationChanged(station)
                    })
                }
                HorizontalDivider(modifier = Modifier.padding(top = Spacing.xs))
                Text(
                    text = AppStrings.get("context.place_info", lang),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.widthIn(max = MENU_NOTE_WIDTH).padding(horizontal = Spacing.lg, vertical = Spacing.sm)
                )
            }
        }
    )
}

@Composable
private fun ChipPair(first: @Composable () -> Unit, second: @Composable () -> Unit, modifier: Modifier = Modifier) {
    Layout(contents = listOf(first, second), modifier = modifier) { (firstChip, secondChip), constraints ->
        val gap = CHIP_GAP.roundToPx()
        val wanted = firstChip.single().maxIntrinsicWidth(Constraints.Infinity) to secondChip.single().maxIntrinsicWidth(Constraints.Infinity)
        val widths = if (constraints.hasBoundedWidth) chipWidths(wanted.first, wanted.second, constraints.maxWidth - gap) else wanted
        val left = firstChip.single().measure(Constraints(maxWidth = widths.first))
        val right = secondChip.single().measure(Constraints(maxWidth = widths.second))
        val height = maxOf(left.height, right.height)
        layout(left.width + gap + right.width, height) {
            left.placeRelative(0, (height - left.height) / 2)
            right.placeRelative(left.width + gap, (height - right.height) / 2)
        }
    }
}

internal fun chipWidths(first: Int, second: Int, room: Int): Pair<Int, Int> {
    if (first + second <= room) return first to second
    val space = room.coerceAtLeast(0)
    val secondWidth = second.coerceAtMost(maxOf(space / 2, space - first))
    return (space - secondWidth) to secondWidth
}
