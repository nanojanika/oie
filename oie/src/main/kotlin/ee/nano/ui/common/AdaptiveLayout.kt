package ee.nano.ui.common

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.window.core.layout.WindowSizeClass
import ee.nano.util.AppLanguage
import ee.nano.ui.theme.Spacing

@Immutable
class AppWindow(val sizeClass: WindowSizeClass, val size: DpSize)

internal val AppWindow.isWiderThanTall: Boolean
    get() = size.width > size.height

private val LocalAppWindow = staticCompositionLocalOf<AppWindow?> { null }

@Composable
fun ProvideAppWindow(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalAppWindow provides readAppWindow(), content = content)
}

@Composable
private fun readAppWindow(): AppWindow {
    val sizeClass = currentWindowAdaptiveInfoV2().windowSizeClass
    val size = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.toSize().toDpSize() }
    return AppWindow(sizeClass, size)
}

@Composable
private fun appWindow(): AppWindow = LocalAppWindow.current ?: readAppWindow()

@Composable
internal fun rememberAppWindow(): AppWindow = appWindow()

@Composable
fun rememberWindowSizeClass(): WindowSizeClass = appWindow().sizeClass

val WindowSizeClass.isCompactHeight: Boolean
    get() = !isHeightAtLeastBreakpoint(WindowSizeClass.HEIGHT_DP_MEDIUM_LOWER_BOUND)

val WindowSizeClass.isLargeWindow: Boolean
    get() = isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) && !isCompactHeight

@Composable
fun rememberIsCompactHeight(): Boolean = rememberWindowSizeClass().isCompactHeight

@Composable
fun rememberIsLargeWindow(): Boolean = rememberWindowSizeClass().isLargeWindow

@Composable
fun rememberIsWiderThanTall(): Boolean = appWindow().isWiderThanTall

@Composable
fun rememberWindowHeight(): Dp = appWindow().size.height

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdaptiveTopBar(
    title: String,
    compactHeight: Boolean,
    modifier: Modifier = Modifier,
    onLanguageChanged: ((AppLanguage) -> Unit)? = null,
    centerContent: @Composable () -> Unit = {},
    actions: @Composable () -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior? = null
) {
    val trailing: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            actions()
            if (onLanguageChanged != null) LanguageSwitcher(onLanguageChanged = onLanguageChanged)
        }
    }
    if (compactHeight) {
        Row(
            modifier              = modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .windowInsetsPadding(TopAppBarDefaults.windowInsets)
                .padding(horizontal = Spacing.lg, vertical = Spacing.xxs),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Box(modifier = Modifier.weight(1f)) {
                centerContent()
            }
            trailing()
        }
    } else {
        TopAppBar(
            modifier = modifier,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                ) {
                    Text(
                        text = title,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        centerContent()
                    }
                }
            },
            actions = { trailing() },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor         = MaterialTheme.colorScheme.surface,
                scrolledContainerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
            scrollBehavior = scrollBehavior
        )
    }
}
