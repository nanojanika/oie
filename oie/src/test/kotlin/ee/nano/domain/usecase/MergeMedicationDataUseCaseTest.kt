package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class MergeMedicationDataUseCaseTest {

    private val useCase = MergeMedicationDataUseCase()

    @Test
    fun `merge keeps local priority then own remote then external entries`() {
        val localEntry = medicationEntry(id = 1, medicationId = 10)
        val ownRemoteEntry = medicationEntry(id = 2, medicationId = 20)
        val externalEntry = medicationEntry(id = 3, medicationId = 30)

        val output = useCase(
            MergeMedicationDataUseCase.Input(
                startDate = "2026-06-01",
                endDate = "2026-06-30",
                localEntries = listOf(localEntry),
                localRecords = mapOf(10L to medicationRecord(10, "Local")),
                ownRemoteEntries = listOf(localEntry.copy(id = 1), ownRemoteEntry),
                ownRemoteRecords = listOf(medicationRecord(20, "Remote")),
                externalEntries = listOf(ownRemoteEntry.copy(id = 2), externalEntry),
                externalRecords = listOf(medicationRecord(30, "External"))
            )
        )

        assertEquals(listOf(1L, 2L, 3L), output.mergedEntries.map { it.id })
        assertEquals(listOf("Local", "Remote", "External"), output.periods.map { it.medicationName })
    }

    @Test
    fun `own remote records are deduped by id and name while external records preserve id based behavior`() {
        val output = useCase(
            MergeMedicationDataUseCase.Input(
                startDate = "2026-06-01",
                endDate = "2026-06-30",
                localEntries = emptyList(),
                localRecords = mapOf(10L to medicationRecord(10, "Cetirizine")),
                ownRemoteEntries = emptyList(),
                ownRemoteRecords = listOf(
                    medicationRecord(11, "Cetirizine"),
                    medicationRecord(12, "Loratadine")
                ),
                externalEntries = emptyList(),
                externalRecords = listOf(
                    medicationRecord(10, "External duplicate id"),
                    medicationRecord(13, "Cetirizine")
                )
            )
        )

        assertEquals(setOf(10L, 12L, 13L), output.mergedRecords.keys)
        assertFalse(output.mergedRecords.containsKey(11L))
    }

    @Test
    fun `entries outside requested date range are ignored`() {
        val output = useCase(
            MergeMedicationDataUseCase.Input(
                startDate = "2026-06-10",
                endDate = "2026-06-20",
                localEntries = emptyList(),
                localRecords = emptyMap(),
                ownRemoteEntries = listOf(
                    medicationEntry(id = 1, startDate = "2026-06-01", endDate = "2026-06-09"),
                    medicationEntry(id = 2, startDate = "2026-06-20", endDate = null)
                ),
                ownRemoteRecords = listOf(medicationRecord(1, "Before"), medicationRecord(2, "Current")),
                externalEntries = emptyList(),
                externalRecords = emptyList()
            )
        )

        assertEquals(listOf(2L), output.mergedEntries.map { it.id })
        assertEquals(listOf("Current"), output.periods.map { it.medicationName })
    }

    private fun medicationEntry(
        id: Long,
        medicationId: Long = id,
        startDate: String = "2026-06-01",
        endDate: String? = "2026-06-30"
    ) = MedicationEntry(
        id = id,
        medicationId = medicationId,
        startDate = startDate,
        endDate = endDate,
        status = MedicationStatus.ACTIVE
    )

    private fun medicationRecord(id: Long, name: String) = MedicationRecord(
        id = id,
        name = name,
        category = MedicationCategory.ANTIHISTAMINE
    )
}
