package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.OieMeasurement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoadCalendarUseCaseTest {

    private val useCase = LoadCalendarUseCase()

    @Test
    fun `calendar builds monday first grid with trailing padding`() {
        val cells = useCase(
            year = 2026,
            month = 6,
            oieData = emptyList(),
            datesWithEntries = emptySet()
        )

        assertEquals(35, cells.size)
        assertEquals("2026-06-01", cells.first().dateStr)
        assertEquals("2026-06-30", cells[29].dateStr)
        assertTrue(cells.takeLast(5).all { it.isPadding })
    }

    @Test
    fun `calendar keeps diary quick mark oie and active medication facts on their dates`() {
        val cells = useCase(
            year = 2026,
            month = 6,
            oieData = listOf(
                OieMeasurement(
                    measured = "2026-06-15T08:00:00Z",
                    value = "42",
                    station = 23,
                    indicator = OieIndicator.BIRCH.id
                )
            ),
            datesWithEntries = setOf("2026-06-15"),
            quickMarksByDate = mapOf("2026-06-15" to listOf("🤧")),
            medicationEntries = listOf(
                MedicationEntry(
                    id = 7,
                    medicationId = 70,
                    startDate = "2026-06-14",
                    endDate = "2026-06-16",
                    status = MedicationStatus.ACTIVE
                )
            ),
            medicationRecords = mapOf(
                70L to MedicationRecord(
                    id = 70,
                    name = "Cetirizine",
                    category = MedicationCategory.ANTIHISTAMINE
                )
            )
        )

        val day = cells.first { it.dateStr == "2026-06-15" }

        assertEquals(OieSeverity.HIGH, day.oieMaxSeverity)
        assertTrue(day.hasDiaryEntry)
        assertEquals(listOf("🤧"), day.quickMarkIcons)
        assertEquals(listOf("Cetirizine"), day.activeMedications.map { it.name })
    }
}
