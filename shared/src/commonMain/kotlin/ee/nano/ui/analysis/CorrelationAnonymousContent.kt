package ee.nano.ui.analysis

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.Spacing

@Composable
fun CorrelationAnonymousContent(
    hasAnyDataOverall: Boolean,
    modifier: Modifier = Modifier,
    onOpenDiary: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val titleKey = if (hasAnyDataOverall) "analysis.overlaps.no_data_period.title" else "analysis.overlaps.title"
    val descKey  = if (hasAnyDataOverall) "analysis.overlaps.no_data_period.description" else "analysis.overlaps.description"

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(Spacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = if (hasAnyDataOverall) "📅" else "🤔",
            style = MaterialTheme.typography.displayLarge
        )
        Spacer(modifier = Modifier.height(Spacing.lg))
        Text(
            text = AppStrings.get(titleKey, lang),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(Spacing.sm))
        Text(
            text = AppStrings.get(descKey, lang),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
        )
        Spacer(modifier = Modifier.height(Spacing.xl))
        Button(onClick = onOpenDiary, shape = MaterialTheme.shapes.small) {
            Text(text = AppStrings.get("analysis.overlaps.button.diary", lang))
        }
    }
}
