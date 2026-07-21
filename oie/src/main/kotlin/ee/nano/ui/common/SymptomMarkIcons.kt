package ee.nano.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.material3.Text
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.theme.SymptomMarkColor
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage

@Composable
fun SymptomMarkX(
    modifier: Modifier = Modifier,
    fontSize: TextUnit = MaterialTheme.typography.titleMedium.fontSize
) {
    Text(
        text       = "❌",
        style      = MaterialTheme.typography.titleMedium,
        color      = SymptomMarkColor,
        fontWeight = FontWeight.ExtraBold,
        fontSize   = fontSize,
        modifier   = modifier
    )
}

@Composable
fun DynamicSymptomMarkIcon(
    symptom: SymptomRecord?,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = MaterialTheme.typography.labelMedium.fontSize
) {
    if (symptom == null) {
        SymptomMarkX(modifier = modifier, fontSize = fontSize)
    } else {
        Text(
            text     = symptom.icon,
            style    = MaterialTheme.typography.labelMedium,
            fontSize = fontSize,
            modifier = modifier
        )
    }
}

@Composable
fun symptomDisplayName(symptom: SymptomRecord?): String {
    val lang = LocalAppLanguage.current
    return symptom?.let { AppStrings.translateSymptomName(it.nameEt, lang) }
        ?: AppStrings.get("oie.wellbeing_default", lang)
}
