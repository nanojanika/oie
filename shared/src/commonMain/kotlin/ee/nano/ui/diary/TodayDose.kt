package ee.nano.ui.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import ee.nano.domain.enum.MedicationStatus.COMPLETED
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.statusOn
import ee.nano.ui.common.StandardCard
import ee.nano.ui.theme.MedicationGrey
import ee.nano.ui.theme.Spacing
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage

internal data class TodayDose(
    val today: String,
    val takenIds: Set<Long>,
    val readOnly: Boolean,
    val onMark: (Long) -> Unit,
    val onUndo: (Long) -> Unit
)

internal val LocalTodayDose = compositionLocalOf<TodayDose?> { null }

@Composable
internal fun TodayDoseSection(savedCourse: MedicationEntry?, medications: List<MedicationRecord>, modifier: Modifier = Modifier) {
    val dose = LocalTodayDose.current
    if (dose != null && savedCourse != null && dose.isShownFor(savedCourse)) TodayDoseCard(dose, savedCourse, medications, modifier)
}

@Composable
internal fun isTakenToday(savedCourse: MedicationEntry?): Boolean =
    savedCourse != null && savedCourse.id in LocalTodayDose.current?.takenIds.orEmpty()

private fun TodayDose.isShownFor(course: MedicationEntry): Boolean =
    showsTakenRow(course.statusOn(today), course.id in takenIds, readOnly, course.isActiveOnDate(today))

@Composable
private fun TodayDoseCard(dose: TodayDose, course: MedicationEntry, medications: List<MedicationRecord>, modifier: Modifier) {
    val isTaken = course.id in dose.takenIds
    val lang = LocalAppLanguage.current
    val record = medications.firstOrNull { it.id == course.medicationId }
    val spokenHeading = AppStrings.get("med.today_dose.a11y", lang).replace("{date}", DateUtils.formatFullDate(dose.today, lang))
    StandardCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            SectionLabel(
                AppStrings.get("med.today_dose", lang).replace("{date}", DateUtils.isoToDisplay(dose.today)),
                modifier = Modifier.semantics {
                    heading()
                    contentDescription = spokenHeading
                }
            )
            DoseTakenRow(
                displayName = record?.let { AppStrings.translateMedicationName(it.name, lang, it.isCustom) } ?: AppStrings.get("med.unknown", lang),
                takenLabel = AppStrings.get("med.taken_today", lang),
                isTaken = isTaken,
                color = record?.let { medicationCategoryColor(it.category, it.name) } ?: MedicationGrey,
                canMark = !dose.readOnly,
                canUndo = !dose.readOnly,
                lang = lang,
                onMark = { dose.onMark(course.id) },
                onUndo = { dose.onUndo(course.id) }
            )
            if (isTaken) EntryAuthorLine(LocalDoseTakers.current.takerOf(course.id, dose.today))
            if (!dose.readOnly) {
                Text(
                    text = AppStrings.get("med.today_dose_hint", lang),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = HINT_ALPHA)
                )
            }
        }
    }
}

@Composable
internal fun FollowSavedCompletion(state: MedicationPickerState, savedCourse: MedicationEntry?) {
    val completed = savedCourse?.status == COMPLETED
    var followed by rememberSaveable { mutableStateOf(completed) }
    LaunchedEffect(completed) {
        if (savedCourse == null || followed == completed) return@LaunchedEffect
        followed = completed
        state.followSavedCompletion(savedCourse)
    }
}

private const val HINT_ALPHA = 0.65f
