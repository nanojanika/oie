package ee.nano.ui.common

import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.ui.analysis.AnalysisSyncedSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonTargetIdsTest {

    @Test
    fun `self maps to null`() {
        assertNull(PersonTarget.Self.targetUid())
    }

    @Test
    fun `linked child maps to its uid`() {
        assertEquals("child-1", PersonTarget.LinkedChild("child-1").targetUid())
    }

    @Test
    fun `managed dependent maps to its id`() {
        assertEquals("dep-1", PersonTarget.ManagedDependent("dep-1").targetUid())
    }

    @Test
    fun `a blank id maps to null, not to an empty uid`() {
        assertNull(PersonTarget.LinkedChild("").targetUid())
        assertNull(PersonTarget.ManagedDependent(" ").targetUid())
    }

    @Test
    fun `own records count only with Minu on and no other person as the target`() {
        assertTrue(showsOwnRecords(showOwnData = true, activeTargetUid = null))
        assertFalse(showsOwnRecords(showOwnData = false, activeTargetUid = null))
        assertFalse(showsOwnRecords(showOwnData = true, activeTargetUid = "dep-1"))
        assertFalse(showsOwnRecords(showOwnData = false, activeTargetUid = "child-1"))
    }

    @Test
    fun `the person's own-records rule is the one Tabel, Trendid and Kattuvused apply to the context`() {
        val people = listOf(
            PersonTarget.Self, PersonTarget.LinkedChild("child-1"), PersonTarget.ManagedDependent("dep-1"),
            PersonTarget.LinkedChild(""), PersonTarget.ManagedDependent(" ")
        )
        people.forEach { person ->
            val snapshot = AnalysisSyncedSnapshot(context = SelectedAppContext(activePerson = person))
            assertEquals(person.toString(), showsOwnRecords(snapshot.showOwnData, person.targetUid()), person.showsOwnRecords())
            assertEquals(person.toString(), person == PersonTarget.Self, person.showsOwnRecords())
        }
    }
}
