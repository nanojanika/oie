package ee.nano.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.onConsumedWindowInsetsChanged
import androidx.compose.foundation.layout.only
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.window.core.layout.WindowSizeClass
import ee.nano.domain.enum.NavSection
import ee.nano.ui.common.isCompactHeight
import ee.nano.util.LocalAppLanguage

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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppBottomBar(
    activeSection: NavSection,
    iconOnly: Boolean,
    onSelect: (NavSection) -> Unit
) {
    val lang = LocalAppLanguage.current
    val insets = NavigationBarDefaults.windowInsets.union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
    var consumed by remember { mutableStateOf(WindowInsets(0)) }
    val bottomInset = insets.exclude(consumed).asPaddingValues().calculateBottomPadding()
    val barColors = NavigationBarItemDefaults.colors()
    NavigationBar(
        modifier = Modifier
            .onConsumedWindowInsetsChanged { consumed = it }
            .then(if (iconOnly) Modifier.height(40.dp + bottomInset) else Modifier),
        windowInsets = insets
    ) {
        NavSection.entries.forEach { section ->
            val selected = section == activeSection
            NavigationBarItem(
                selected = selected,
                onClick  = { onSelect(section) },
                icon     = {
                    Icon(
                        imageVector        = if (selected) section.filledIcon else section.outlinedIcon,
                        contentDescription = if (iconOnly) section.label(lang) else null
                    )
                },
                label = if (!iconOnly) {
                    { NavLabel(section.label(lang), if (selected) barColors.selectedTextColor else barColors.unselectedTextColor) }
                } else null
            )
        }
    }
}

@Composable
internal fun AppNavigationRail(
    activeSection: NavSection,
    iconOnly: Boolean,
    onSelect: (NavSection) -> Unit
) {
    val lang = LocalAppLanguage.current
    val railColors = NavigationRailItemDefaults.colors()
    NavigationRail(modifier = if (iconOnly) Modifier else Modifier.width(104.dp)) {
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            Column(
                modifier            = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                NavSection.entries.forEach { section ->
                    val selected = section == activeSection
                    NavigationRailItem(
                        modifier = if (iconOnly) Modifier else Modifier.heightIn(min = 64.dp),
                        selected = selected,
                        onClick  = { onSelect(section) },
                        icon     = {
                            Icon(
                                imageVector        = if (selected) section.filledIcon else section.outlinedIcon,
                                contentDescription = if (iconOnly) section.label(lang) else null
                            )
                        },
                        label = if (!iconOnly) {
                            { NavLabel(section.label(lang), if (selected) railColors.selectedTextColor else railColors.unselectedTextColor) }
                        } else null
                    )
                }
            }
        }
    }
}

@Composable
private fun NavLabel(text: String, targetColor: Color) {
    val color by animateColorAsState(targetColor, tween(NAV_LABEL_COLOR_MILLIS), label = "navLabelColor")
    val base = MaterialTheme.typography.labelSmall
    BasicText(
        text = text,
        style = base.copy(
            fontSize = NAV_LABEL_MAX_SIZE,
            lineHeight = 13.sp,
            letterSpacing = if (LocalDensity.current.fontScale > 1f) 0.sp else base.letterSpacing,
            textAlign = TextAlign.Center
        ),
        color = { color },
        overflow = TextOverflow.Ellipsis,
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(
            minFontSize = NAV_LABEL_MIN_SIZE,
            maxFontSize = NAV_LABEL_MAX_SIZE,
            stepSize = 0.5.sp
        )
    )
}

private val NAV_LABEL_MAX_SIZE = 10.sp
private val NAV_LABEL_MIN_SIZE = 8.sp
private const val NAV_LABEL_COLOR_MILLIS = 100
