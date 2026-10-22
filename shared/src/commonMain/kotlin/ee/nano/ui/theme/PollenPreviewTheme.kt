package ee.nano.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import ee.nano.domain.enum.ThemeMode
import ee.nano.util.AppLanguage
import ee.nano.util.LocalAppLanguage

@Composable
internal fun PollenPreviewTheme(lang: AppLanguage = AppLanguage.ET, content: @Composable () -> Unit) {
    PollenTheme(darkTheme = ThemeMode.SYSTEM.isDarkTheme()) {
        CompositionLocalProvider(LocalAppLanguage provides lang) {
            Surface(color = MaterialTheme.colorScheme.background, content = content)
        }
    }
}
