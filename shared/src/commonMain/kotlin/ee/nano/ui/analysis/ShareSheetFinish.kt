package ee.nano.ui.analysis

internal data class ShareSheetFinish(
    val completed: Boolean,
    val activityChosen: Boolean,
    val failed: Boolean,
    val sheetStillShown: Boolean
)

internal fun saveOutcomeOf(finish: ShareSheetFinish): SaveOutcome? = when {
    finish.completed -> SaveOutcome.SAVED
    finish.activityChosen && finish.sheetStillShown -> null
    finish.failed -> SaveOutcome.FAILED
    else -> SaveOutcome.CANCELLED
}
