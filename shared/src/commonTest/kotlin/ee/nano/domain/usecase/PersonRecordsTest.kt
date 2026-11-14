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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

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
    fun `every dated record is kept to the period - and a taken log in it still finds a course that started before`() {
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
        assertEquals(setOf("2026-05-03"), block.symptomDates)
        assertEquals(setOf("2026-05-02"), block.markedDayDates)
        assertEquals(setOf("2026-05-03"), block.symptomsByDate.keys)
        assertEquals(mapOf("2026-05-03" to listOf(AllergenEvent("Kask", 2))), block.allergensByDate)
        assertEquals(setOf("2026-05-04"), block.quickMarksByDate.keys)
        assertEquals(listOf("2026-03-01"), block.medicationPeriods.map { it.startDate })
        assertEquals(listOf(MedicationTakenFact(date = "2026-05-05", medicationName = "Pill", takenByUid = null, isCustom = false)), block.medicationTakenLogs)
        assertEquals(mapOf("2026-05-02" to setOf(3), "2026-05-03" to setOf(8), "2026-05-04" to setOf(5)), block.stationIdsByDate)
    }

    @Test
    fun `the merge keeps one copy per id - and a newer mirror copy moved out of the period leaves the block`() {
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
        assertEquals(setOf("2026-05-03"), merged.block().markedDayDates)
    }

    @Test
    fun `a diary entry is one record by id and creation time - so another phone's entry under the same id stays`() {
        fun entry(createdAt: Long, date: String, updatedAt: Long) =
            DiaryEntryWithDetails(DiaryEntry(id = 3L, date = date, createdAt = createdAt, updatedAt = updatedAt), emptyList(), emptyList())
        val local = PersonRecords(diaryDetails = listOf(entry(createdAt = 5L, date = "2026-05-03", updatedAt = 10L)))
        val mirror = PersonRecords(diaryDetails = listOf(
            entry(createdAt = 5L, date = "2026-05-03", updatedAt = 10L),
            entry(createdAt = 6L, date = "2026-05-07", updatedAt = 30L)
        ))

        val merged = local.mergedWith(mirror)

        assertEquals(listOf(5L to "2026-05-03", 6L to "2026-05-07"), merged.diaryDetails.map { it.entry.createdAt to it.entry.date })
    }

    @Test
    fun `symptom days come from diary symptoms and day marks only from day marks`() {
        val cough = SymptomRecord(id = 2L, nameEt = "Köha", icon = "😮‍💨")
        val withCough = SyncedSymptomCatalogue(listOf(sneeze, cough), SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
        val records = PersonRecords(
            symptomMarks = listOf(SymptomMark(id = 1L, date = "2026-05-04")),
            diaryDetails = listOf(
                DiaryEntryWithDetails(DiaryEntry(id = 2L, date = "2026-05-02"), listOf(DiarySymptom(2L, 1L, 4)), emptyList()),
                DiaryEntryWithDetails(DiaryEntry(id = 3L, date = "2026-05-03"), listOf(DiarySymptom(3L, 1L, null)), emptyList()),
                detail(4L, "2026-05-05", allergen = "Kass").copy(symptoms = emptyList()),
                DiaryEntryWithDetails(DiaryEntry(id = 5L, date = "2026-05-06"), listOf(DiarySymptom(5L, 2L, 5)), emptyList())
            )
        )
        fun block(monitored: Set<Long>) =
            records.toExportBlock("Ann", period, today = "2026-05-15", catalogue = withCough, monitoredSymptomIds = monitored, lang = AppLanguage.ET)

        val all = block(emptySet())
        assertEquals(setOf("2026-05-02", "2026-05-03", "2026-05-06"), all.symptomDates)
        assertEquals(mapOf("2026-05-02" to 4, "2026-05-06" to 5), all.symptomSeverityByDate)
        assertEquals(setOf("2026-05-04"), all.markedDayDates)
        assertTrue(all.symptomDates.containsAll(all.symptomSeverityByDate.keys), "a feeling day is a symptom day")

        val sneezeOnly = block(setOf(1L))
        assertEquals(all.symptomDates, sneezeOnly.symptomDates, "a day with only an unmonitored symptom is a symptom day as in the analysis")
        assertEquals(setOf("2026-05-02", "2026-05-03"), sneezeOnly.symptomsByDate.keys)
        assertEquals(all.symptomSeverityByDate, sneezeOnly.symptomSeverityByDate)
        assertEquals(setOf("2026-05-04"), sneezeOnly.markedDayDates)
    }

    @Test
    fun `an unknown or unnamed symptom makes a symptom day - and is listed as Tundmatu only without a monitored set`() {
        val unknown = PersonRecords(
            diaryDetails = listOf(DiaryEntryWithDetails(DiaryEntry(id = 2L, date = "2026-05-02"), listOf(DiarySymptom(2L, 99L, 4)), emptyList()))
        )
        fun block(records: PersonRecords, catalogue: SyncedSymptomCatalogue, monitored: Set<Long>) =
            records.toExportBlock("Ann", period, today = "2026-05-15", catalogue = catalogue, monitoredSymptomIds = monitored, lang = AppLanguage.ET)
        fun loaded() = SyncedSymptomCatalogue(listOf(sneeze), SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)

        val all = block(unknown, loaded(), emptySet())
        assertEquals(setOf("2026-05-02"), all.symptomDates)
        assertEquals(mapOf("2026-05-02" to 4), all.symptomSeverityByDate)
        assertEquals(mapOf("2026-05-02" to listOf("❔ Tundmatu sümptom")), all.symptomsByDate)

        val monitored = block(unknown, loaded(), setOf(1L))
        assertEquals(setOf("2026-05-02"), monitored.symptomDates)
        assertEquals(mapOf("2026-05-02" to 4), monitored.symptomSeverityByDate)
        assertEquals(emptyMap<String, List<String>>(), monitored.symptomsByDate)

        val notLoaded = SyncedSymptomCatalogue(emptyList(), SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID)
        for (set in listOf(emptySet(), setOf(99L))) {
            val unnamed = block(unknown, notLoaded, set)
            assertEquals(setOf("2026-05-02"), unnamed.symptomDates)
            assertEquals(mapOf("2026-05-02" to 4), unnamed.symptomSeverityByDate)
            assertEquals(emptyMap<String, List<String>>(), unnamed.symptomsByDate)
        }
    }

    @Test
    fun `a person without records gives an empty block under their name`() {
        assertEquals(PersonExportBlock(displayName = "Ann"), PersonRecords().block())
    }
}
