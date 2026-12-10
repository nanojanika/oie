package ee.nano.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import ee.nano.domain.enum.NavSection
import ee.nano.ui.common.isCompactHeight
import ee.nano.ui.common.MIN_TOUCH_TARGET
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.NavLabelSize
import ee.nano.ui.theme.navLabel

internal enum class ShellNavigation(val rail: Boolean, val iconOnly: Boolean) {
    BAR(rail = false, iconOnly = false),
    ICON_BAR(rail = false, iconOnly = true),
    RAIL(rail = true, iconOnly = false),
    ICON_RAIL(rail = true, iconOnly = true)
}

internal fun shellNavigation(sizeClass: WindowSizeClass): ShellNavigation {
    val rail = sizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    return when {
        rail && sizeClass.isCompactHeight -> ShellNavigation.ICON_RAIL
        rail                              -> ShellNavigation.RAIL
        sizeClass.isCompactHeight         -> ShellNavigation.ICON_BAR
        else                              -> ShellNavigation.BAR
    }
}

@Composable
internal fun AppBottomBar(
    activeSection: NavSection,
    iconOnly: Boolean,
    modifier: Modifier = Modifier,
    onSelect: (NavSection) -> Unit
) {
    val lang = LocalAppLanguage.current
    val insets = NavigationBarDefaults.windowInsets.union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
    var consumed by remember { mutableStateOf(WindowInsets(0)) }
    val bottomInset = insets.exclude(consumed).asPaddingValues().calculateBottomPadding()
    val barColors = NavigationBarItemDefaults.colors(
        selectedTextColor = MaterialTheme.colorScheme.onSecondaryContainer,
        indicatorColor = if (iconOnly) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    )
    NavigationBar(
        modifier = modifier
            .onConsumedWindowInsetsChanged { consumed = it }
            .then(if (iconOnly) Modifier.height(MIN_TOUCH_TARGET + bottomInset) else Modifier),
        windowInsets = insets
    ) {
        NavSection.entries.forEach { section ->
            val selected = section == activeSection
            NavigationBarItem(
                modifier = if (iconOnly) Modifier else Modifier
                    .selectionTile(selectionTileColor(selected), MaterialTheme.shapes.medium, BarTileVerticalInset),
                selected = selected,
                onClick  = { onSelect(section) },
                icon     = {
                    Icon(
                        imageVector        = section.icon(selected),
                        contentDescription = if (iconOnly) section.label(lang) else null
                    )
                },
                label = if (!iconOnly) {
                    { NavLabel(section.label(lang), selected, if (selected) barColors.selectedTextColor else barColors.unselectedTextColor) }
                } else null
            )
        }
    }
}

@Composable
internal fun AppNavigationRail(
    activeSection: NavSection,
    iconOnly: Boolean,
    modifier: Modifier = Modifier,
    onSelect: (NavSection) -> Unit
) {
    val lang = LocalAppLanguage.current
    val railColors = NavigationRailItemDefaults.colors(
        selectedTextColor = MaterialTheme.colorScheme.onSecondaryContainer,
        indicatorColor = if (iconOnly) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    )
    NavigationRail(modifier = if (iconOnly) modifier else modifier.width(104.dp)) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Column(
                modifier            = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                NavSection.entries.forEach { section ->
                    val selected = section == activeSection
                    NavigationRailItem(
                        modifier = if (iconOnly) Modifier else Modifier
                            .fillMaxWidth()
                            .padding(horizontal = RailTileHorizontalInset)
                            .selectionTile(selectionTileColor(selected), MaterialTheme.shapes.medium, verticalInset = 0.dp)
                            .heightIn(min = 64.dp),
                        selected = selected,
                        onClick  = { onSelect(section) },
                        icon     = {
                            Icon(
                                imageVector        = section.icon(selected),
                                contentDescription = if (iconOnly) section.label(lang) else null
                            )
                        },
                        label = if (!iconOnly) {
                            { NavLabel(section.label(lang), selected, if (selected) railColors.selectedTextColor else railColors.unselectedTextColor) }
                        } else null
                    )
                }
            }
        }
    }
}

@Composable
private fun selectionTileColor(selected: Boolean): Color {
    val color by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
        tween(M3_NAV_ITEM_COLOR_ANIMATION_MILLIS),
        label = "navTileColor"
    )
    return color
}

private fun Modifier.selectionTile(color: Color, shape: Shape, verticalInset: Dp): Modifier = drawBehind {
    val inset = verticalInset.toPx()
    val tile = shape.createOutline(Size(size.width, size.height - 2 * inset), layoutDirection, this)
    translate(top = inset) { drawOutline(tile, color) }
}

@Composable
private fun NavLabel(text: String, selected: Boolean, targetColor: Color) {
    val color by animateColorAsState(targetColor, tween(M3_NAV_ITEM_COLOR_ANIMATION_MILLIS), label = "navLabelColor")
    val base = MaterialTheme.typography.navLabel
    BasicText(
        text = text,
        style = base.copy(
            fontWeight = if (selected) FontWeight.Bold else base.fontWeight,
            letterSpacing = if (LocalDensity.current.fontScale > 1f) NavLabelSize.TightLetterSpacing else base.letterSpacing,
            textAlign = TextAlign.Center
        ),
        color = { color },
        overflow = TextOverflow.Ellipsis,
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(
            minFontSize = NavLabelSize.Min,
            maxFontSize = NavLabelSize.Max,
            stepSize = NavLabelSize.Step
        )
    )
}

private const val M3_NAV_ITEM_COLOR_ANIMATION_MILLIS = 100

private val BarTileVerticalInset = 4.dp
private val RailTileHorizontalInset = 8.dp
