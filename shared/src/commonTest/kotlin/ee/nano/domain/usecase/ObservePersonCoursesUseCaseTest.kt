package ee.nano.domain.usecase

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PersonTarget
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.selectedContextRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ObservePersonCoursesUseCaseTest {

    private val context = selectedContextRepository(FakeUserProfileRepository())
    private val sync = FakeSyncRoles()
    private val drops = MedicationRecord(id = 3L, name = "Tilgad", isCustom = true)

    private suspend fun courses(medications: FakeMedicationRepository = FakeMedicationRepository()) =
        ObservePersonCoursesUseCase(medications, context, sync, sync, sync, TestClock("2026-12-24T09:00:00Z"))().first()

    private fun course(id: Long, start: String, end: String? = null, remoteId: Long? = null) =
        MedicationEntry(id = id, medicationId = 3L, startDate = start, endDate = end, remoteId = remoteId)

    @Test
    fun `past - current and coming courses are listed - the newest start first`() = runTest {
        val medications = FakeMedicationRepository(
            listOf(drops),
            listOf(course(1L, "2024-05-01", "2024-06-01"), course(2L, "2027-05-01"), course(4L, "2026-12-01"))
        )

        assertEquals(listOf(2L, 4L, 1L), courses(medications).courses.map { it.courseId })
    }

    @Test
    fun `a course on the device and its synced copy are one course with one key`() = runTest {
        val medications = FakeMedicationRepository(listOf(drops), listOf(course(1L, "2026-05-01", remoteId = 71L), course(72L, "2026-06-01")))
        val before = courses(medications).courses.map { it.courseId }
        sync.remoteOwnMedicationRecords.value = listOf(drops)
        sync.remoteOwnMedicationEntries.value = listOf(course(71L, "2026-05-01"), course(72L, "2026-06-01"), course(73L, "2026-07-01"))

        assertEquals(listOf(72L, 71L), before)
        assertEquals(listOf(73L, 72L, 71L), courses(medications).courses.map { it.courseId })
    }

    @Test
    fun `a linked child and a managed person have their own courses`() = runTest {
        sync.childrenMedicationRecords.value = mapOf("mari" to listOf(drops))
        sync.childrenMedicationEntries.value = mapOf("mari" to listOf(course(11L, "2026-12-15"), course(12L, "2026-12-21")))
        sync.dependentMedicationRecords.value = mapOf("vanaema" to listOf(drops))
        sync.dependentMedicationEntries.value = mapOf("vanaema" to listOf(course(21L, "2026-12-01")))

        assertEquals(emptyList(), courses().courses)
        context.transformContext { it.copy(activePerson = PersonTarget.LinkedChild("mari")) }
        assertEquals(listOf(12L, 11L), courses().courses.map { it.courseId })
        context.transformContext { it.copy(activePerson = PersonTarget.ManagedDependent("vanaema")) }
        assertEquals(PersonTarget.ManagedDependent("vanaema"), courses().person)
        assertEquals(listOf(21L), courses().courses.map { it.courseId })
    }
}
