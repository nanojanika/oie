package ee.nano.ui.diary

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.RemovedMedicationCourse
import ee.nano.ui.common.UndoController
import ee.nano.ui.common.UndoOutcomeMessages
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

internal class MedicationCourseUndo(
    val onRemoved: (RemovedMedicationCourse) -> Unit = {},
    val onAdded: (MedicationEntry) -> Unit = {}
) {
    companion object {
        val None = MedicationCourseUndo()
    }
}

internal fun offerCourseRestore(
    undoController: UndoController,
    removed: RemovedMedicationCourse,
    lang: AppLanguage,
    currentPersonKey: () -> String?,
    restore: (RemovedMedicationCourse, (Boolean) -> Unit) -> Unit
) {
    undoController.requestReported(
        message = AppStrings.get("med.undo.course_deleted", lang),
        actionLabel = AppStrings.get("med.undo.restore", lang),
        outcome = UndoOutcomeMessages(
            nothingRestored = AppStrings.get("med.undo.course_not_restored", lang),
            restored = AppStrings.get("med.undo.course_restored", lang)
        ),
        guard = { currentPersonKey() == removed.personKey }
    ) { report -> restore(removed, report) }
}

internal fun offerCourseAddUndo(
    undoController: UndoController,
    added: MedicationEntry,
    lang: AppLanguage,
    currentPersonKey: () -> String?,
    remove: (MedicationEntry) -> Unit
) {
    val personAtSave = currentPersonKey()
    undoController.request(
        message = AppStrings.get("med.undo.course_added", lang),
        actionLabel = AppStrings.get("med.undo.take_back", lang),
        guard = { currentPersonKey() == personAtSave }
    ) { remove(added) }
}
