package ee.nano.domain.usecase

import ee.nano.domain.model.SymptomMark
import ee.nano.testsupport.LocalRecordsHarness
import ee.nano.testsupport.PlatformDatabaseTest
import ee.nano.testsupport.medicationEntriesUploaded
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EntryAuthorSavedTest : PlatformDatabaseTest() {

    private val records = LocalRecordsHarness(name = "pollen_diary_author.db")

    private class Person(val label: String, val targetUid: String?) {
        override fun toString() = label
    }

    private val people = listOf(Person("self", null), Person("linked child", CHILD), Person("dependent", DEPENDENT))

    @BeforeTest
    fun setUp() {
        records.open()
        records.signIn(ME)
        records.linkChild(CHILD)
        records.addDependent(DEPENDENT)
    }

    @AfterTest
    fun tearDown() = records.close()

    @Test
    fun `a new day mark stores the signed-in user as its author for every person type`() = runTest {
        people.forEach { person ->
            records.markDay(DAY, person.targetUid)

            assertEquals(ME, records.dayMarks.getSymptomMarkForDate(DAY, person.targetUid)?.authorUid, person.label)
        }
        val uploaded = records.sync.calls.filter { it.name == "uploadSymptomMark" }.map { it.args[1] as SymptomMark }
        assertEquals(listOf(ME, ME, ME), uploaded.map { it.authorUid })
    }

    @Test
    fun `a day mark made straight into a child's or a dependent's synced data carries the author`() = runTest {
        records.router.toggleChildSymptomMark(CHILD, DAY)
        records.router.toggleDependentSymptomMark(DEPENDENT, DAY)

        val child = records.sync.calls.single { it.name == "uploadSymptomMark" }.args[1] as SymptomMark
        val dependent = records.sync.calls.single { it.name == "uploadDependentSymptomMark" }.args[2] as SymptomMark
        assertEquals(listOf(ME, ME), listOf(child.authorUid, dependent.authorUid))
    }

    @Test
    fun `a new diary entry stores the signed-in user as its author for every person type`() = runTest {
        people.forEach { person ->
            records.saveEntry(DAY, person.targetUid, notes = "nohu")

            assertEquals(ME, records.diaryEntries.getEntryWithRowsForDate(DAY, person.targetUid)?.entry?.authorUid, person.label)
        }
    }

    @Test
    fun `a new medication course stores the signed-in user as its author for every person type`() = runTest {
        people.forEach { person ->
            val course = records.saveCourse(DAY, person.targetUid)

            assertEquals(ME, course.authorUid, person.label)
        }
        assertEquals(listOf(ME, ME, ME), records.sync.medicationEntriesUploaded.map { it.authorUid })
    }

    @Test
    fun `a dose marked as taken stores who marked it for every person type`() = runTest {
        people.forEach { person ->
            val course = records.saveCourse(DAY, person.targetUid)

            records.markTaken(course.id, DAY, person.targetUid, takenByUid = { ME }, onCourseCompleted = {})

            assertEquals(ME, records.medications.getMedicationTakenLogForDate(course.id, DAY, person.targetUid)?.takenByUid, person.label)
        }
    }

    @Test
    fun `editing a record keeps the author who made it`() = runTest {
        records.markDay(DAY, CHILD)
        records.saveEntry(DAY, CHILD, notes = "esimene")
        val course = records.saveCourse(DAY, CHILD)
        records.signIn(OTHER)

        records.editDayMark.updateNote(DAY, "lisatud", 23, null, CHILD)
        records.saveEntry(DAY, CHILD, notes = "muudetud", existing = records.diaryEntries.getEntryWithRowsForDate(DAY, CHILD)?.entry)
        records.editCourse(course.copy(endDate = LATER))

        assertEquals(ME, records.dayMarks.getSymptomMarkForDate(DAY, CHILD)?.authorUid)
        assertEquals(ME, records.diaryEntries.getEntryWithRowsForDate(DAY, CHILD)?.entry?.authorUid)
        val saved = records.courses(CHILD).single()
        assertEquals(course.id, saved.id)
        assertEquals(LATER, saved.endDate)
        assertEquals(ME, saved.authorUid)
    }

    @Test
    fun `signed out the author is the uid this device last signed in with`() = runTest {
        records.sync.currentUid.value = null

        records.markDay(DAY)

        assertEquals(ME, records.dayMarks.getSymptomMarkForDate(DAY, null)?.authorUid)
    }

    @Test
    fun `a device that never signed in records no author`() = runTest {
        val neverSignedIn = LocalRecordsHarness(name = "pollen_diary_author_none.db")
        neverSignedIn.open()
        try {
            neverSignedIn.markDay(DAY)
            neverSignedIn.saveEntry(DAY)

            assertNull(neverSignedIn.dayMarks.getSymptomMarkForDate(DAY, null)?.authorUid)
            assertNull(neverSignedIn.diaryEntries.getEntryWithRowsForDate(DAY, null)?.entry?.authorUid)
        } finally {
            neverSignedIn.close()
        }
    }

    private companion object {
        const val ME = "parent-uid"
        const val OTHER = "other-parent-uid"
        const val CHILD = "child-uid"
        const val DEPENDENT = "dependent-id"
        const val DAY = "2026-06-15"
        const val LATER = "2026-06-20"
    }
}
