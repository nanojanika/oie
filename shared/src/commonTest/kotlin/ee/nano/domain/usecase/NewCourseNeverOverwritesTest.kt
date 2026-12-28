package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.testsupport.LocalRecordsHarness
import ee.nano.testsupport.PlatformDatabaseTest
import ee.nano.testsupport.medicationEntriesUploaded
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class NewCourseNeverOverwritesTest : PlatformDatabaseTest() {

    private val records = LocalRecordsHarness(name = "pollen_diary_new_course.db")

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

    private suspend fun add(startDate: String, endDate: String?, targetUid: String?, notes: String) {
        val requested = MedicationEntry(
            medicationId = records.firstMedicationId(),
            startDate = startDate,
            endDate = endDate,
            status = MedicationStatus.ACTIVE,
            notes = notes,
            targetUid = targetUid
        )
        assertEquals(emptySet(), records.saveMedicationCourse(requested, null, targetUid = { targetUid }, personName = { "" }))
    }

    @Test
    fun `a single-day add on the start day of a stored course of the same medication is a second course for every person type`() = runTest {
        people.forEach { person ->
            add(DAY, endDate = null, person.targetUid, notes = "kuur")
            val first = records.courses(person.targetUid).single()

            add(DAY, endDate = DAY, person.targetUid, notes = "ühekordne")

            val courses = records.courses(person.targetUid)
            assertEquals(2, courses.size, person.label)
            assertEquals(first, courses.single { it.id == first.id }, person.label)
            val added = courses.single { it.id != first.id }
            assertEquals(listOf(DAY, DAY, "ühekordne"), listOf(added.startDate, added.endDate, added.notes), person.label)
        }
    }

    @Test
    fun `two identical adds on one day give two courses with their own ids and uploads`() = runTest {
        people.forEach { person ->
            add(DAY, endDate = DAY, person.targetUid, notes = "")
            add(DAY, endDate = DAY, person.targetUid, notes = "")

            val ids = records.courses(person.targetUid).map { it.id }
            assertEquals(2, ids.size, person.label)
            assertNotEquals(ids[0], ids[1], person.label)
        }
        val uploaded = records.sync.medicationEntriesUploaded
        assertEquals(6, uploaded.size)
        assertEquals(6, uploaded.map { it.id }.distinct().size)
    }

    private companion object {
        const val ME = "parent-uid"
        const val CHILD = "child-uid"
        const val DEPENDENT = "dependent-id"
        const val DAY = "2026-06-15"
    }
}
