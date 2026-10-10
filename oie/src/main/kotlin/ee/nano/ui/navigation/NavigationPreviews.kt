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
import ee.nano.ui.oie.OieCard
import ee.nano.ui.oie.sampleOieMeasurement
import ee.nano.ui.oie.sampleOieStats
import ee.nano.ui.theme.OiePreviewTheme
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.Spacing

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f)
@Composable
private fun AppBottomBarPreview() {
    OiePreviewTheme {
        AppBottomBar(activeSection = NavSection.DIARY, iconOnly = false, onSelect = {})
    }
}

@Preview(name = "English, font 2x", fontScale = 2f)
@Composable
private fun AppBottomBarEnglishPreview() {
    OiePreviewTheme(lang = AppLanguage.EN) {
        AppBottomBar(activeSection = NavSection.DIARY, iconOnly = false, onSelect = {})
    }
}

@PreviewLightDark
@Composable
private fun AppBottomBarIconOnlyPreview() {
    OiePreviewTheme {
        AppBottomBar(activeSection = NavSection.DIARY, iconOnly = true, onSelect = {})
    }
}

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f, heightDp = 640)
@Composable
private fun AppNavigationRailPreview() {
    OiePreviewTheme {
        AppNavigationRail(activeSection = NavSection.OIE, iconOnly = false, onSelect = {})
    }
}

@Preview(name = "English, font 2x", fontScale = 2f, heightDp = 640)
@Composable
private fun AppNavigationRailEnglishPreview() {
    OiePreviewTheme(lang = AppLanguage.EN) {
        AppNavigationRail(activeSection = NavSection.OIE, iconOnly = false, onSelect = {})
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@PreviewScreenSizes
@Composable
private fun ShellScaffoldPreview() {
    OiePreviewTheme {
        ProvideAppWindow {
            ShellScaffold(
                navigation    = shellNavigation(rememberWindowSizeClass()),
                activeSection = NavSection.OIE,
                startSection  = NavSection.OIE,
                onSelect      = {}
            ) {
                Column {
                    AdaptiveTopBar(
                        title         = NavSection.OIE.label(LocalAppLanguage.current),
                        compactHeight = rememberIsCompactHeight()
                    )
                    Column(Modifier.padding(Spacing.lg)) {
                        OieCard(measurement = sampleOieMeasurement, stats = sampleOieStats)
                    }
                }
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun SystemMessageDialogPreview() {
    OiePreviewTheme {
        SystemMessageDialog(message = SystemMessage(id = "m", type = "removal"), onDismiss = {})
    }
}
