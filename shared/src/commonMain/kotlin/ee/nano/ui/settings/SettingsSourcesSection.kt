package ee.nano.ui.settings

import ee.nano.util.AppLanguage
import ee.nano.ui.common.LocalAppClock
import ee.nano.util.DateUtils
import ee.nano.util.AppStrings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ee.nano.ui.theme.Spacing

@Composable
internal fun SettingsSourcesSection(lang: AppLanguage, onOpen: (String) -> Unit) {
    HorizontalDivider()
    SourceCredits(lang = lang, onOpen = onOpen)
}

@Composable
internal fun SourceCredits(lang: AppLanguage, modifier: Modifier = Modifier, onOpen: (String) -> Unit) {
    Column(
        modifier            = modifier.fillMaxWidth().padding(vertical = Spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text     = AppStrings.get("settings.attribution.title", lang),
            modifier = Modifier.semantics { heading() },
            style    = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SourceLink(
            text       = AppStrings.get("settings.attribution.measured", lang),
            clickLabel = AppStrings.get("pollen.source.open_site", lang),
            onClick    = { onOpen(OHUSEIRE_URL) }
        )
        SourceLink(
            text       = AppStrings.get("settings.attribution.forecast", lang),
            clickLabel = AppStrings.get("settings.attribution.open_meteo_open", lang),
            onClick    = { onOpen(OPEN_METEO_URL) }
        )
        Text(
            text      = camsAttribution(lang, DateUtils.today(LocalAppClock.current).take(4)),
            style     = MaterialTheme.typography.bodySmall,
            color     = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SourceLink(text: String, clickLabel: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick)
            .padding(horizontal = Spacing.md),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text      = text,
            style     = MaterialTheme.typography.bodySmall,
            color     = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center
        )
    }
}

internal fun camsAttribution(lang: AppLanguage, year: String): String =
    AppStrings.get("settings.attribution.cams", lang).replace("{year}", year)

internal const val OHUSEIRE_URL = "https://ohuseire.ee/pollen"
internal const val OPEN_METEO_URL = "https://open-meteo.com/"
