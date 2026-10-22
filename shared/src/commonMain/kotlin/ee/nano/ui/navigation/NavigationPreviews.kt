package ee.nano.ui.navigation

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import ee.nano.domain.enum.NavSection
import ee.nano.domain.model.SystemMessage
import ee.nano.ui.common.AdaptiveTopBar
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.common.rememberIsCompactHeight
import ee.nano.ui.common.rememberWindowSizeClass
import ee.nano.ui.pollen.PollenCard
import ee.nano.ui.pollen.samplePollenMeasurement
import ee.nano.ui.pollen.samplePollenStats
import ee.nano.ui.theme.PollenPreviewTheme
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.Spacing

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f)
@Composable
private fun AppBottomBarPreview() {
    PollenPreviewTheme {
        AppBottomBar(activeSection = NavSection.DIARY, iconOnly = false, onSelect = {})
    }
}

@Preview(name = "English, font 2x", fontScale = 2f)
@Composable
private fun AppBottomBarEnglishPreview() {
    PollenPreviewTheme(lang = AppLanguage.EN) {
        AppBottomBar(activeSection = NavSection.DIARY, iconOnly = false, onSelect = {})
    }
}

@PreviewLightDark
@Composable
private fun AppBottomBarIconOnlyPreview() {
    PollenPreviewTheme {
        AppBottomBar(activeSection = NavSection.DIARY, iconOnly = true, onSelect = {})
    }
}

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f, heightDp = 640)
@Composable
private fun AppNavigationRailPreview() {
    PollenPreviewTheme {
        AppNavigationRail(activeSection = NavSection.POLLEN, iconOnly = false, onSelect = {})
    }
}

@Preview(name = "English, font 2x", fontScale = 2f, heightDp = 640)
@Composable
private fun AppNavigationRailEnglishPreview() {
    PollenPreviewTheme(lang = AppLanguage.EN) {
        AppNavigationRail(activeSection = NavSection.POLLEN, iconOnly = false, onSelect = {})
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@PreviewScreenSizes
@Composable
private fun ShellScaffoldPreview() {
    PollenPreviewTheme {
        ProvideAppWindow {
            ShellScaffold(
                navigation    = shellNavigation(rememberWindowSizeClass()),
                activeSection = NavSection.POLLEN,
                startSection  = NavSection.POLLEN,
                onSelect      = {}
            ) {
                Column {
                    AdaptiveTopBar(
                        title         = NavSection.POLLEN.label(LocalAppLanguage.current),
                        compactHeight = rememberIsCompactHeight()
                    )
                    Column(Modifier.padding(Spacing.lg)) {
                        PollenCard(measurement = samplePollenMeasurement, stats = samplePollenStats)
                    }
                }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun SystemMessageDialogPreview() {
    PollenPreviewTheme {
        SystemMessageDialog(message = SystemMessage(id = "m", type = "removal"), onDismiss = {})
    }
}
