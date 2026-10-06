package ee.nano.ui.navigation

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
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
    NavigationBar(
        modifier = Modifier
            .onConsumedWindowInsetsChanged { consumed = it }
            .then(if (isLandscape) Modifier.height(40.dp + bottomInset) else Modifier),
        windowInsets = insets
    ) {
        NavSection.values().forEach { section ->
            val selected = section == activeSection
            NavigationBarItem(
                selected = selected,
                onClick  = { onSelect(section) },
                icon     = {
                    Icon(
                        imageVector        = if (selected) section.filledIcon else section.outlinedIcon,
                        contentDescription = section.label(lang)
                    )
                },
                label = if (!isLandscape) {
                    {
                        Text(
                            text = section.label(lang),
                            style = androidx.compose.material3.MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                lineHeight = 13.sp
                            ),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Clip
                        )
                    }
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
    NavigationRail(modifier = Modifier.width(104.dp)) {
        Spacer(Modifier.weight(1f))
        NavSection.values().forEach { section ->
            val selected = section == activeSection
            NavigationRailItem(
                modifier = Modifier.heightIn(min = 64.dp),
                selected = selected,
                onClick  = { onSelect(section) },
                icon     = {
                    Icon(
                        imageVector        = if (selected) section.filledIcon else section.outlinedIcon,
                        contentDescription = section.label(lang)
                    )
                },
                label = {
                    Text(
                        text = section.label(lang),
                        style = androidx.compose.material3.MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            lineHeight = 13.sp
                        ),
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Clip
                    )
                }
            )
        }
        Spacer(Modifier.weight(1f))
    }
}
