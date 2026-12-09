package ee.nano.ui.diary

import ee.nano.domain.model.SymptomMark
import ee.nano.ui.common.UndoController
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DayMarkRestoreOfferTest {

    private val lang = AppLanguage.ET
    private val mark = SymptomMark(id = 5L, date = "2026-09-20", notes = "aevastab", stationId = 2)
    private val restored = mutableListOf<RemovedDayMark>()
    private var shownPerson: String? = null
    private var restoreApplies = true

    private fun UndoController.offer(removed: RemovedDayMark) =
        offerDayMarkRestore(this, removed, lang, { shownPerson }) { mark, report ->
            restored += mark
            report(restoreApplies)
        }

    @Test
    fun `the offer names the removed mark and offers to restore it`() = runTest {
        val undo = UndoController(backgroundScope)

        undo.offer(RemovedDayMark(mark, RemovedDayMark.Home.Local(null)))

        assertEquals("Päevamärge eemaldatud", undo.pending.value?.message)
        assertEquals("Taasta märge", undo.pending.value?.actionLabel)
        assertEquals(AppStrings.get("undo.restore_mark", lang), undo.pending.value?.actionLabel)
        assertEquals("Restore mark", AppStrings.get("undo.restore_mark", AppLanguage.EN))
    }

    @Test
    fun `the offer is read with its action and a restore is confirmed by voice`() = runTest {
        val spoken = mutableListOf<String>()
        val undo = UndoController(backgroundScope, spoken::add)

        undo.offer(RemovedDayMark(mark, RemovedDayMark.Home.Local(null)))
        undo.undo()

        assertEquals(listOf("Päevamärge eemaldatud, Taasta märge", "Päevamärge taastatud"), spoken)
        assertNull("the confirmation is spoken, not shown", undo.pending.value)
    }

    @Test
    fun `undo restores the mark for the owner, a child and a dependent while each is shown`() = runTest {
        val undo = UndoController(backgroundScope)
        val removals = listOf(
            RemovedDayMark(mark, RemovedDayMark.Home.Local(null)),
            RemovedDayMark(mark, RemovedDayMark.Home.OwnRemote),
            RemovedDayMark(mark, RemovedDayMark.Home.Child("kid")),
            RemovedDayMark(mark, RemovedDayMark.Home.Dependent("dep"))
        )

        removals.forEach { removed ->
            shownPerson = removed.personKey
            undo.offer(removed)
            undo.undo()
        }

        assertEquals(removals, restored)
        assertNull("nothing left to say", undo.pending.value)
    }

    @Test
    fun `undo after a person switch restores nothing`() = runTest {
        val undo = UndoController(backgroundScope)
        shownPerson = "kid"
        undo.offer(RemovedDayMark(mark, RemovedDayMark.Home.Child("kid")))

        shownPerson = null
        undo.undo()

        assertTrue(restored.isEmpty())
        assertNull(undo.pending.value)
    }

    @Test
    fun `a restore that writes nothing says the mark could not be restored`() = runTest {
        val undo = UndoController(backgroundScope)
        restoreApplies = false
        undo.offer(RemovedDayMark(mark, RemovedDayMark.Home.Dependent("dep")).also { shownPerson = it.personKey })

        undo.undo()

        assertEquals(1, restored.size)
        assertEquals("Päevamärget ei saanud tagasi võtta", undo.pending.value?.message)
    }
}
