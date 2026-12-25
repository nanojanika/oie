package ee.nano.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.MedicationChoice
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.ui.diary.coursePeriodLabel
import ee.nano.ui.diary.medicationCategoryColor
import ee.nano.ui.theme.MedicationBlue
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

@Composable
fun MedicationSelector(
    choice: MedicationChoice,
    onToggleCourse: (Long) -> Unit,
    onShowEvery: () -> Unit,
    modifier: Modifier = Modifier,
    showIcon: Boolean = false
) {
    if (!choice.canChoose) return

    val lang = LocalAppLanguage.current
    val label = choice.label(lang)
    ChoiceMenuChip(
        label = label,
        containerColor = MedicationBlue.copy(alpha = 0.18f),
        labelColor = MaterialTheme.colorScheme.onSurface,
        everythingShown = choice.chosenIds.isEmpty(),
        onShowEverything = onShowEvery,
        modifier = modifier,
        spokenLabel = AppStrings.get("med.choose_shown_cd", lang).replace("{choice}", label),
        chipIcon = { if (showIcon) Text("💊", style = MaterialTheme.typography.labelMedium) }
    ) {
        choice.courses.forEach { course ->
            ChoiceMenuItem(checked = course.courseId in choice.chosenIds, onToggle = { onToggleCourse(course.courseId) }) {
                CourseColourDot(course)
                CourseNameAndDates(course, lang)
            }
        }
    }
}

@Composable
private fun CourseColourDot(course: MedicationPeriodDisplay) {
    Box(
        modifier = Modifier
            .size(10.dp)
            .clip(CircleShape)
            .background(medicationCategoryColor(course.category, course.medicationName))
    )
}

@Composable
private fun CourseNameAndDates(course: MedicationPeriodDisplay, lang: AppLanguage) {
    val name = course.shownName(lang)
    val spoken = listOfNotNull(course.startDate, course.endDate).joinToString(" – ") { DateUtils.formatFullDate(it, lang) }
    Column(modifier = Modifier.clearAndSetSemantics { contentDescription = "$name, $spoken" }) {
        Text(name, style = MaterialTheme.typography.labelMedium)
        Text(
            coursePeriodLabel(course.startDate, course.endDate),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun MedicationChoice.label(lang: AppLanguage): String = when (chosenIds.size) {
    0 -> AppStrings.get("pollen.all_symptoms", lang)
    1 -> courses.firstOrNull { it.courseId in chosenIds }?.shownName(lang).orEmpty()
    else -> AppStrings.getPlural("pollen.symptoms_selected_count", chosenIds.size, lang).replace("{count}", chosenIds.size.toString())
}

private fun MedicationPeriodDisplay.shownName(lang: AppLanguage): String =
    AppStrings.translateMedicationName(medicationName, lang, isCustom)
