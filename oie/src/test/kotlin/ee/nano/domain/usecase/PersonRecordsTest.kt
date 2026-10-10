package ee.nano.domain.usecase

import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenFact
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.SyncedSymptomCatalogue
import ee.nano.util.AppLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class PersonRecordsTest {

    private val sneeze = SymptomRecord(id = 1L, nameEt = "Aevastamine", icon = "🤧")
    private val catalogue = SyncedSymptomCatalogue(listOf(sneeze), SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
    private val period = "2026-05-01".."2026-05-31"

    private fun PersonRecords.block(): PersonExportBlock =
        toExportBlock("Ann", period, today = "2026-05-15", catalogue = catalogue, monitoredSymptomIds = emptySet(), lang = AppLanguage.ET)

    private fun detail(id: Long, date: String, allergen: String? = null) = DiaryEntryWithDetails(
        DiaryEntry(id = id, date = date, stationId = 8),
        listOf(DiarySymptom(id, 1L, 3)),
        listOfNotNull(allergen?.let { AllergenEntry(diaryEntryId = id, name = it, category = AllergenCategory.entries.first(), severity = 2) })
    )

    @Test
    fun `every dated record is kept to the period, and a taken log in it still finds a course that started before`() {
        val pill = MedicationRecord(id = 7L, name = "Pill")
        val records = PersonRecords(
            symptomMarks = listOf(SymptomMark(id = 1L, date = "2026-04-30"), SymptomMark(id = 2L, date = "2026-05-02", stationId = 3)),
            diaryDetails = listOf(detail(3L, "2026-05-03", allergen = "Kask"), detail(4L, "2026-06-01", allergen = "Lepp")),
            quickMarks = listOf(QuickMark(id = 5L, date = "2026-05-04", icon = "🌧", stationId = 5), QuickMark(id = 6L, date = "2026-06-02", icon = "🌧")),
            medication = MedicationLayer(
                entries = listOf(
                    MedicationEntry(id = 10L, medicationId = 7L, startDate = "2026-03-01", endDate = "2026-05-10"),
                    MedicationEntry(id = 11L, medicationId = 7L, startDate = "2026-01-01", endDate = "2026-02-01")
                ),
                records = listOf(pill)
            ),
            takenLogs = listOf(
                MedicationTakenLog(id = 20L, medicationEntryId = 11L, date = "2026-05-05"),
                MedicationTakenLog(id = 21L, medicationEntryId = 10L, date = "2026-04-29")
            )
        )

        val block = records.block()

        assertEquals("Ann", block.displayName)
        assertEquals(setOf("2026-05-02"), block.symptomMarkedDates)
        assertEquals(block.symptomMarkedDates, block.markedDayDates)
        assertEquals(setOf("2026-05-03"), block.symptomsByDate.keys)
        assertEquals(mapOf("2026-05-03" to listOf(AllergenEvent("Kask", 2))), block.allergensByDate)
        assertEquals(setOf("2026-05-04"), block.quickMarksByDate.keys)
        assertEquals(listOf("2026-03-01"), block.medicationPeriods.map { it.startDate })
        assertEquals(listOf(MedicationTakenFact(date = "2026-05-05", medicationName = "Pill", takenByUid = null, isCustom = false)), block.medicationTakenLogs)
        assertEquals(mapOf("2026-05-02" to setOf(3), "2026-05-03" to setOf(8), "2026-05-04" to setOf(5)), block.stationIdsByDate)
    }

    @Test
    fun `the merge keeps one copy per id, and a newer mirror copy moved out of the period leaves the block`() {
        val local = PersonRecords(
            symptomMarks = listOf(SymptomMark(id = 1L, date = "2026-05-02", updatedAt = 100L), SymptomMark(id = 2L, date = "2026-05-03", updatedAt = 100L)),
            quickMarks = listOf(QuickMark(id = 5L, date = "2026-05-04", icon = "🌧"))
        )
        val mirror = PersonRecords(
            symptomMarks = listOf(SymptomMark(id = 1L, date = "2026-06-02", updatedAt = 200L), SymptomMark(id = 2L, date = "2026-05-09", updatedAt = 50L)),
            quickMarks = listOf(QuickMark(id = 5L, date = "2026-05-04", icon = "🌧"), QuickMark(id = 8L, date = "2026-05-06", icon = "☀"))
        )

        val merged = local.mergedWith(mirror)

        assertEquals(listOf("2026-06-02", "2026-05-03"), merged.symptomMarks.map { it.date })
        assertEquals(listOf(5L, 8L), merged.quickMarks.map { it.id })
        assertEquals(setOf("2026-05-03"), merged.block().symptomMarkedDates)
    }

    @Test
    fun `a person without records gives an empty block under their name`() {
        assertEquals(PersonExportBlock(displayName = "Ann"), PersonRecords().block())
    }
}
