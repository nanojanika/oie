package ee.nano.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Spacer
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
import ee.nano.domain.enum.NavSection
import ee.nano.util.LocalAppLanguage

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AppBottomBar(
    activeSection: NavSection,
    isLandscape: Boolean,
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
            .then(if (isLandscape) Modifier.height(40.dp + bottomInset) else Modifier),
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
                        contentDescription = if (isLandscape) section.label(lang) else null
                    )
                },
                label = if (!isLandscape) {
                    { NavLabel(section.label(lang), if (selected) barColors.selectedTextColor else barColors.unselectedTextColor) }
                } else null
            )
        }
    }
}

@Composable
internal fun AppNavigationRail(
    activeSection: NavSection,
    onSelect: (NavSection) -> Unit
) {
    val lang = LocalAppLanguage.current
    val railColors = NavigationRailItemDefaults.colors()
    NavigationRail(modifier = Modifier.width(104.dp)) {
        Spacer(Modifier.weight(1f))
        NavSection.entries.forEach { section ->
            val selected = section == activeSection
            NavigationRailItem(
                modifier = Modifier.heightIn(min = 64.dp),
                selected = selected,
                onClick  = { onSelect(section) },
                icon     = {
                    Icon(
                        imageVector        = if (selected) section.filledIcon else section.outlinedIcon,
                        contentDescription = null
                    )
                },
                label = { NavLabel(section.label(lang), if (selected) railColors.selectedTextColor else railColors.unselectedTextColor) }
            )
        }
        Spacer(Modifier.weight(1f))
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
