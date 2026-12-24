package ee.nano.domain.usecase

import ee.nano.util.DateUtils
import ee.nano.util.DefaultClock
import ee.nano.testsupport.today
import ee.nano.domain.model.statusOn
import ee.nano.domain.model.courseKey
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import ee.nano.testsupport.FakeSyncRoles
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class LoadForecastMarkOverlaysUseCaseTest {

    private val sneeze = SymptomRecord(id = 1L, nameEt = "Aevastamine", icon = "🤧")
    private val cough = SymptomRecord(id = 2L, nameEt = "Köha", icon = "😮‍💨")
    private val catalog = FakeSymptomCatalogRepository(listOf(sneeze, cough))
    private val dayMarks = FakeDayMarkRepository()
    private val diaryEntries = FakeDiaryEntryRepository(dayMarks = dayMarks, catalog = catalog)
    private val drops = MedicationRecord(id = 3L, name = "Tilgad")
    private val sync = FakeSyncRoles()

    private suspend fun load(
        person: PersonTarget,
        symptomIds: Set<Long> = emptySet(),
        start: String = START,
        end: String = END,
        medications: FakeMedicationRepository = FakeMedicationRepository(),
        symptomsOf: (DiaryEntryWithDetails) -> List<DiarySymptom> = { it.symptoms },
        symptomRecords: () -> List<SymptomRecord> = { listOf(sneeze, cough) },
    ) = LoadForecastMarkOverlaysUseCase(diaryEntries, catalog, dayMarks, medications, sync, sync, sync, DefaultClock())(
        start, end, symptomIds, person, symptomsOf, symptomRecords
    )

    private fun detail(id: Long, date: String, vararg symptomIds: Long) =
        DiaryEntryWithDetails(DiaryEntry(id = id, date = date), symptomIds.map { DiarySymptom(id, it) }, emptyList())

    private fun period(entry: MedicationEntry, record: MedicationRecord) = MedicationPeriodDisplay(
        medicationName = record.name, category = record.category, startDate = entry.startDate, endDate = entry.endDate,
        status = entry.statusOn(DateUtils.today()), isCustom = record.isCustom, courseId = entry.courseKey
    )

    @Test
    fun `self with an empty own mirror reads room`() = runTest {
        dayMarks.insertSymptomMark(SymptomMark(id = 1L, date = "2026-05-02"))
        dayMarks.insertQuickMark(QuickMark(id = 1L, date = "2026-05-03", icon = "🌧"))
        diaryEntries.insertEntry(DiaryEntry(id = 5L, date = "2026-05-04"))
        diaryEntries.insertDiarySymptom(DiarySymptom(5L, 1L))
        val course = MedicationEntry(id = 9L, medicationId = 3L, startDate = "2026-04-20", endDate = "2026-05-02")
        val medications = FakeMedicationRepository(records = listOf(drops), entries = listOf(course))

        val all = load(PersonTarget.Self, medications = medications)

        assertEquals(setOf("2026-05-02"), all.trendMarkedDates, "room's trend dates are the plain day marks")
        assertEquals(mapOf("2026-05-04" to listOf("🤧"), "2026-05-03" to listOf("🌧")), all.markIconsByDate)
        assertEquals(mapOf("2026-05-04" to listOf("🤧 Aevastamine")), all.symptomsByDate)
        assertEquals(listOf(period(course, drops)), all.medicationPeriods)

        val coughOnly = load(PersonTarget.Self, symptomIds = setOf(2L), medications = medications)
        assertEquals(emptySet<String>(), coughOnly.trendMarkedDates)
        assertEquals(emptyMap<String, List<String>>(), coughOnly.markIconsByDate)
        assertEquals(emptyMap<String, List<String>>(), coughOnly.symptomsByDate)

        val anyMark = load(PersonTarget.Self, symptomIds = setOf(MARKED_DAY_SYMPTOM_ID), medications = medications)
        assertEquals(setOf("2026-05-02"), anyMark.trendMarkedDates)
        assertEquals(setOf("2026-05-04"), load(PersonTarget.Self, symptomIds = setOf(1L), medications = medications).trendMarkedDates)
        assertEquals(mapOf("2026-05-03" to listOf("🌧")), anyMark.markIconsByDate)
    }

    @Test
    fun `self shows Room and the own synced records together - each once`() = runTest {
        sync.remoteOwnSymptomMarks.value = listOf(SymptomMark(id = 1L, date = "2026-05-02"))
        sync.remoteOwnDiaryEntries.value = listOf(DiaryEntry(id = 5L, date = "2026-05-04"))
        sync.remoteOwnDiaryDetails.value = listOf(detail(5L, "2026-05-04", 2L))
        sync.remoteOwnQuickMarks.value = listOf(QuickMark(id = 1L, date = "2026-05-02", icon = "🌧"))
        val course = MedicationEntry(id = 9L, medicationId = 3L, startDate = "2026-05-01")
        sync.remoteOwnMedicationEntries.value = listOf(course)
        sync.remoteOwnMedicationRecords.value = listOf(drops)
        dayMarks.insertSymptomMark(SymptomMark(id = 7L, date = "2026-05-05"))
        dayMarks.insertQuickMark(QuickMark(id = 1L, date = "2026-05-02", icon = "🌧"))
        diaryEntries.insertEntry(DiaryEntry(id = 5L, date = "2026-05-04"))
        diaryEntries.insertDiarySymptom(DiarySymptom(5L, 2L))
        val localCourse = MedicationEntry(id = 4L, remoteId = 9L, medicationId = 3L, startDate = "2026-05-01")
        val medications = FakeMedicationRepository(records = listOf(drops), entries = listOf(localCourse))

        val overlays = load(PersonTarget.Self, medications = medications)

        assertEquals(setOf("2026-05-02", "2026-05-04", "2026-05-05"), overlays.trendMarkedDates)
        assertEquals(mapOf("2026-05-04" to listOf("😮‍💨"), "2026-05-02" to listOf("🌧")), overlays.markIconsByDate)
        assertEquals(mapOf("2026-05-04" to listOf("😮‍💨 Köha")), overlays.symptomsByDate)
        assertEquals(listOf(period(localCourse, drops)), overlays.medicationPeriods, "the course once, Room's copy")
        assertEquals(setOf("2026-05-04"), load(PersonTarget.Self, symptomIds = setOf(2L), medications = medications).trendMarkedDates)
    }

    @Test
    fun `a child's and a managed person's courses of an own medicine show from the device - each once`() = runTest {
        listOf(PersonTarget.LinkedChild("kid") to "kid", PersonTarget.ManagedDependent("dep") to "dep").forEach { (person, uid) ->
            val own = MedicationRecord(id = 30L, name = "Vanaema tilgad", isCustom = true, targetUid = uid)
            val saved = MedicationEntry(id = 9L, medicationId = 30L, startDate = "2026-05-01", targetUid = uid)
            val medications = FakeMedicationRepository(records = listOf(own), entries = listOf(saved))
            assertEquals(listOf(period(saved, own)), load(person, medications = medications).medicationPeriods)

            val synced = mapOf(uid to listOf(saved.copy(targetUid = null)))
            sync.childrenMedicationEntries.value = synced
            sync.dependentMedicationEntries.value = synced
            assertEquals(listOf(period(saved, own)), load(person, medications = medications).medicationPeriods)
        }
    }

    @Test
    fun `a linked child's overlays come from the child's synced data - placed through the symptom resolver`() = runTest {
        sync.childrenSymptomMarks.value = mapOf("child" to listOf(SymptomMark(id = 1L, date = "2026-05-02")))
        sync.childrenDiaryEntries.value = mapOf("child" to listOf(DiaryEntry(id = 5L, date = "2026-05-04")))
        sync.childrenDiaryDetails.value = mapOf("child" to listOf(detail(5L, "2026-05-04", 77L)))
        sync.childrenQuickMarks.value = mapOf("child" to listOf(QuickMark(id = 1L, date = "2026-04-01", icon = "🌧")))
        val outside = MedicationEntry(id = 8L, medicationId = 3L, startDate = "2026-06-01")
        val inside = MedicationEntry(id = 9L, medicationId = 3L, startDate = "2026-04-01", endDate = "2026-05-01", status = MedicationStatus.COMPLETED)
        sync.childrenMedicationEntries.value = mapOf("child" to listOf(outside, inside))
        sync.childrenMedicationRecords.value = mapOf("child" to listOf(drops))

        val overlays = load(PersonTarget.LinkedChild("child"), symptomIds = setOf(1L), symptomsOf = { d -> d.symptoms.map { it.copy(symptomId = 1L) } })

        assertEquals(setOf("2026-05-04"), overlays.trendMarkedDates)
        assertEquals(mapOf("2026-05-04" to listOf("🤧")), overlays.markIconsByDate, "quick marks are not shown for a specific symptom")
        assertEquals(mapOf("2026-05-04" to listOf("🤧 Aevastamine")), overlays.symptomsByDate)
        assertEquals(listOf(period(inside, drops)), overlays.medicationPeriods)
    }

    @Test
    fun `a dependent's show-all overlays join day marks - diary details and quick marks in range - and its medication`() = runTest {
        sync.dependentSymptomMarks.value = mapOf("dep" to listOf(SymptomMark(id = 1L, date = "2026-05-02"), SymptomMark(id = 2L, date = "2026-06-02")))
        sync.dependentDiaryDetails.value = mapOf("dep" to listOf(detail(5L, "2026-05-04", 2L), detail(6L, "2026-06-04", 1L)))
        sync.dependentQuickMarks.value = mapOf("dep" to listOf(QuickMark(id = 1L, date = "2026-05-04", icon = "🌧"), QuickMark(id = 2L, date = "2026-06-05", icon = "☀")))
        val course = MedicationEntry(id = 9L, medicationId = 3L, startDate = "2026-05-01")
        sync.dependentMedicationEntries.value = mapOf("dep" to listOf(course))
        sync.dependentMedicationRecords.value = mapOf("dep" to emptyList())

        val overlays = load(PersonTarget.ManagedDependent("dep"))

        assertEquals(setOf("2026-05-02", "2026-05-04"), overlays.trendMarkedDates)
        assertEquals(mapOf("2026-05-04" to listOf("😮‍💨", "🌧")), overlays.markIconsByDate)
        assertEquals(mapOf("2026-05-04" to listOf("😮‍💨 Köha")), overlays.symptomsByDate)
        assertEquals(emptyList<Any>(), overlays.medicationPeriods, "a course without its record is left out")
    }

    @Test
    fun `a dependent's monitored symptom and any-mark filters work as for a linked child`() = runTest {
        sync.dependentSymptomMarks.value = mapOf("dep" to listOf(SymptomMark(id = 1L, date = "2026-05-02")))
        sync.dependentDiaryDetails.value = mapOf("dep" to listOf(detail(5L, "2026-05-04", 77L)))
        sync.dependentQuickMarks.value = mapOf("dep" to listOf(QuickMark(id = 1L, date = "2026-05-06", icon = "🌧")))
        val resolver: (DiaryEntryWithDetails) -> List<DiarySymptom> = { d -> d.symptoms.map { it.copy(symptomId = 1L) } }

        val sneezing = load(PersonTarget.ManagedDependent("dep"), symptomIds = setOf(1L), symptomsOf = resolver)
        assertEquals(setOf("2026-05-04"), sneezing.trendMarkedDates)
        assertEquals(mapOf("2026-05-04" to listOf("🤧")), sneezing.markIconsByDate, "quick marks are not shown for a specific symptom")
        assertEquals(mapOf("2026-05-04" to listOf("🤧 Aevastamine")), sneezing.symptomsByDate)

        val coughing = load(PersonTarget.ManagedDependent("dep"), symptomIds = setOf(2L), symptomsOf = resolver)
        assertEquals(ForecastMarkOverlays(emptySet(), emptyMap(), emptyMap(), emptyList()), coughing)

        val anyMark = load(PersonTarget.ManagedDependent("dep"), symptomIds = setOf(MARKED_DAY_SYMPTOM_ID), symptomsOf = resolver)
        assertEquals(setOf("2026-05-02"), anyMark.trendMarkedDates)
        assertEquals(mapOf("2026-05-06" to listOf("🌧")), anyMark.markIconsByDate)
        assertEquals(emptyMap<String, List<String>>(), anyMark.symptomsByDate)
    }

    @Test
    fun `a range holding no data - or a person with none - gives empty overlays`() = runTest {
        sync.childrenSymptomMarks.value = mapOf("child" to listOf(SymptomMark(id = 1L, date = "2026-05-02")))
        dayMarks.insertSymptomMark(SymptomMark(id = 1L, date = "2026-05-02"))
        val empty = ForecastMarkOverlays(emptySet(), emptyMap(), emptyMap(), emptyList())

        assertEquals(empty, load(PersonTarget.Self, start = "2026-07-01", end = "2026-07-31"))
        assertEquals(empty, load(PersonTarget.LinkedChild("child"), start = "2026-07-01", end = "2026-07-31"))
        assertEquals(empty, load(PersonTarget.LinkedChild("unknown")))
        assertEquals(empty, load(PersonTarget.ManagedDependent("unknown")))
    }

    @Test
    fun `a linked child's show-all overlays join day marks - entries - entry icons and quick marks in range`() = runTest {
        sync.childrenSymptomMarks.value = mapOf("child" to listOf(SymptomMark(id = 1L, date = "2026-05-02")))
        sync.childrenDiaryEntries.value = mapOf("child" to listOf(DiaryEntry(id = 5L, date = "2026-05-04")))
        sync.childrenDiaryDetails.value = mapOf("child" to listOf(detail(5L, "2026-05-04", 2L)))
        sync.childrenQuickMarks.value = mapOf("child" to listOf(QuickMark(id = 1L, date = "2026-05-04", icon = "🌧")))

        val overlays = load(PersonTarget.LinkedChild("child"))

        assertEquals(setOf("2026-05-02", "2026-05-04"), overlays.trendMarkedDates)
        assertEquals(mapOf("2026-05-04" to listOf("😮‍💨", "🌧")), overlays.markIconsByDate)
        assertEquals(mapOf("2026-05-04" to listOf("😮‍💨 Köha")), overlays.symptomsByDate)
    }

    @Test
    fun `under any-mark monitoring synced data shows the day marks and quick marks - not the entries' symptoms`() = runTest {
        sync.childrenSymptomMarks.value = mapOf("child" to listOf(SymptomMark(id = 1L, date = "2026-05-02")))
        sync.childrenDiaryEntries.value = mapOf("child" to listOf(DiaryEntry(id = 5L, date = "2026-05-04")))
        sync.childrenDiaryDetails.value = mapOf("child" to listOf(detail(5L, "2026-05-04", 2L)))
        sync.childrenQuickMarks.value = mapOf("child" to listOf(QuickMark(id = 1L, date = "2026-05-06", icon = "🌧")))
        val child = load(PersonTarget.LinkedChild("child"), symptomIds = setOf(-1L))
        assertEquals(setOf("2026-05-02"), child.trendMarkedDates)
        assertEquals(mapOf("2026-05-06" to listOf("🌧")), child.markIconsByDate)
        assertEquals(emptyMap<String, List<String>>(), child.symptomsByDate)

        sync.remoteOwnSymptomMarks.value = listOf(SymptomMark(id = 1L, date = "2026-05-03"))
        sync.remoteOwnDiaryDetails.value = listOf(detail(5L, "2026-05-04", 2L))
        sync.remoteOwnQuickMarks.value = listOf(QuickMark(id = 1L, date = "2026-05-07", icon = "☀"))
        val self = load(PersonTarget.Self, symptomIds = setOf(-1L))
        assertEquals(setOf("2026-05-03"), self.trendMarkedDates)
        assertEquals(mapOf("2026-05-07" to listOf("☀")), self.markIconsByDate)
    }

    @Test
    fun `the symptom records are read after the synced entries are placed - so records placing them added are named`() = runTest {
        val records = mutableListOf(sneeze)
        sync.childrenDiaryDetails.value = mapOf("child" to listOf(detail(5L, "2026-05-04", 99L)))

        val overlays = load(
            PersonTarget.LinkedChild("child"),
            symptomsOf = { d ->
                records += SymptomRecord(id = -2L, nameEt = "Tundmatu", icon = "❓")
                d.symptoms.map { it.copy(symptomId = -2L) }
            },
            symptomRecords = { records.toList() },
        )

        assertEquals(mapOf("2026-05-04" to listOf("❓ Tundmatu")), overlays.symptomsByDate)
    }

    @Test
    fun `a person's synced entries are placed only when that person's overlays are shown`() = runTest {
        sync.remoteOwnDiaryDetails.value = listOf(detail(5L, "2026-05-04", 2L))
        sync.childrenDiaryDetails.value = mapOf("child" to listOf(detail(6L, "2026-05-05", 1L)))
        sync.dependentDiaryDetails.value = mapOf("dep" to listOf(detail(7L, "2026-05-06", 1L)), "other" to listOf(detail(8L, "2026-05-07", 1L)))
        val placed = mutableListOf<Long>()
        val recordingResolver: (DiaryEntryWithDetails) -> List<DiarySymptom> = { d -> placed += d.entry.id; d.symptoms }

        load(PersonTarget.LinkedChild("child"), symptomsOf = recordingResolver)
        load(PersonTarget.ManagedDependent("dep"), symptomsOf = recordingResolver)
        assertEquals(listOf(6L, 7L), placed, "only the shown child's and dependent's entries were placed")

        load(PersonTarget.Self, symptomsOf = recordingResolver)
        assertEquals(listOf(6L, 7L, 5L), placed)
    }

    private companion object {
        const val START = "2026-05-01"
        const val END = "2026-05-31"
    }
}
