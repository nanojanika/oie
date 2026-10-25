package ee.nano.ui.analysis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SaveOutcomeTest {

    @Test
    fun `each outcome shows pollen's message and only a failure is long`() {
        assertEquals("analysis.export_save_success" to false, saveOutcomeMessageKey(SaveOutcome.SAVED))
        assertEquals("analysis.export_save_cancelled" to false, saveOutcomeMessageKey(SaveOutcome.CANCELLED))
        assertEquals("analysis.export_save_failed" to true, saveOutcomeMessageKey(SaveOutcome.FAILED))
    }

    @Test
    fun `a completed activity is saved whatever else is reported`() {
        assertEquals(SaveOutcome.SAVED, saveOutcomeOf(finish(completed = true, activityChosen = true)))
        assertEquals(SaveOutcome.SAVED, saveOutcomeOf(finish(completed = true, activityChosen = true, failed = true, sheetStillShown = true)))
    }

    @Test
    fun `the sheet dismissed with nothing chosen is cancelled`() {
        assertEquals(SaveOutcome.CANCELLED, saveOutcomeOf(finish(activityChosen = false)))
        assertEquals(SaveOutcome.CANCELLED, saveOutcomeOf(finish(activityChosen = false, sheetStillShown = true)))
    }

    @Test
    fun `backing out of an activity into the sheet still shown waits for the final report`() {
        assertNull(saveOutcomeOf(finish(activityChosen = true, sheetStillShown = true)))
        assertNull(saveOutcomeOf(finish(activityChosen = true, failed = true, sheetStillShown = true)))
    }

    @Test
    fun `an activity that ends the sheet without completing is cancelled or failed by its error`() {
        assertEquals(SaveOutcome.CANCELLED, saveOutcomeOf(finish(activityChosen = true)))
        assertEquals(SaveOutcome.FAILED, saveOutcomeOf(finish(activityChosen = true, failed = true)))
        assertEquals(SaveOutcome.FAILED, saveOutcomeOf(finish(activityChosen = false, failed = true)))
    }

    private fun finish(completed: Boolean = false, activityChosen: Boolean, failed: Boolean = false, sheetStillShown: Boolean = false) =
        ShareSheetFinish(completed = completed, activityChosen = activityChosen, failed = failed, sheetStillShown = sheetStillShown)
}
