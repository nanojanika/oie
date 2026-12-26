package ee.nano.ui.analysis

import ee.nano.ui.analysis.SaveOutcome.CANCELLED
import ee.nano.ui.analysis.SaveOutcome.FAILED
import ee.nano.ui.analysis.SaveOutcome.SAVED

internal data class ShareSheetFinish(
    val completed: Boolean,
    val activityChosen: Boolean,
    val failed: Boolean,
    val sheetStillShown: Boolean
)

internal fun saveOutcomeOf(finish: ShareSheetFinish): SaveOutcome? = when {
    finish.completed -> SAVED
    finish.activityChosen && finish.sheetStillShown -> null
    finish.failed -> FAILED
    else -> CANCELLED
}
