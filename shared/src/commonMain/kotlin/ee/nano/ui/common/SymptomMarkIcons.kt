package ee.nano.ui.common

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.model.SymptomRecord
import ee.nano.ui.theme.symptomMark
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.Spacing

const val MARKED_DAY_ICON = "⬤"

@Composable
fun iconTint(icon: String): Color =
    if (icon == MARKED_DAY_ICON) MaterialTheme.colorScheme.symptomMark else Color.Unspecified

val RowIconMinSize = 24.dp

private const val ROW_ICON_WIDTH_EM = 1.5f

@Composable
fun RowIcon(
    icon: String,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = TextUnit.Unspecified
) {
    val resolvedSize = if (fontSize.isSpecified) fontSize else LocalTextStyle.current.fontSize
    val width = maxOf(RowIconMinSize, with(LocalDensity.current) { (resolvedSize * ROW_ICON_WIDTH_EM).toDp() })
    Box(
        modifier         = modifier.sizeIn(minWidth = width, minHeight = RowIconMinSize),
        contentAlignment = Alignment.Center
    ) {
        Text(text = icon, color = iconTint(icon), fontSize = fontSize)
    }
}

@Composable
fun MarkedDayMark(
    modifier: Modifier = Modifier,
    fontSize: TextUnit = MaterialTheme.typography.titleMedium.fontSize
) {
    Text(
        text       = MARKED_DAY_ICON,
        style      = MaterialTheme.typography.titleMedium,
        color      = MaterialTheme.colorScheme.symptomMark,
        fontWeight = FontWeight.ExtraBold,
        fontSize   = fontSize,
        modifier   = modifier
    )
}

@Composable
fun SymptomMarkAll(
    modifier: Modifier = Modifier,
    fontSize: TextUnit = MaterialTheme.typography.titleMedium.fontSize
) {
    Text(
        text       = "🔘",
        style      = MaterialTheme.typography.titleMedium,
        fontSize   = fontSize,
        modifier   = modifier
    )
}

@Composable
fun DynamicSymptomMarkIcon(
    symptoms: Set<Long>?,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = MaterialTheme.typography.labelMedium.fontSize,
    allSymptoms: List<SymptomRecord> = emptyList()
) {
    when {
        symptoms == null || symptoms.isEmpty() -> {
            SymptomMarkAll(modifier = modifier, fontSize = fontSize)
        }
        symptoms.size == 1 && symptoms.contains(MARKED_DAY_SYMPTOM_ID) -> {
            MarkedDayMark(modifier = modifier, fontSize = fontSize)
        }
        symptoms.size == 1 -> {
            val sId = symptoms.first()
            val symptom = allSymptoms.find { it.id == sId }
            if (symptom != null) {
                Text(
                    text     = symptom.icon,
                    style    = MaterialTheme.typography.labelMedium,
                    fontSize = fontSize,
                    modifier = modifier
                )
            } else {
                MarkedDayMark(modifier = modifier, fontSize = fontSize)
            }
        }
        else -> {
            val firstId = symptoms.find { it > 0 }
            val firstSymptom = firstId?.let { id -> allSymptoms.find { it.id == id } }
            if (firstSymptom != null) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(
                        text     = firstSymptom.icon,
                        style    = MaterialTheme.typography.labelMedium,
                        fontSize = fontSize,
                        modifier = modifier
                    )
                    val more = moreSymptomCount(symptoms)
                    if (more > 0) {
                        Text(
                            text = "+$more",
                            style = MaterialTheme.typography.labelSmall,
                            fontSize = (fontSize.value * 0.8f).sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = Spacing.xxs)
                        )
                    }
                }
            } else {
                 SymptomMarkAll(modifier = modifier, fontSize = fontSize)
            }
        }
    }
}

@Composable
fun symptomDisplayName(symptom: SymptomRecord?): String {
    val lang = LocalAppLanguage.current
    return symptom?.let { AppStrings.translateSymptomName(it.nameEt, lang) }
        ?: AppStrings.get("pollen.marked_day_default", lang)
}

internal fun moreSymptomCount(symptoms: Set<Long>): Int = (symptoms.count { it > 0 } - 1).coerceAtLeast(0)
