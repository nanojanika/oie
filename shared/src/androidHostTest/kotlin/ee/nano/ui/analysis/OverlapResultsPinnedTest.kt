package ee.nano.ui.analysis

import androidx.lifecycle.viewModelScope
import ee.nano.data.repository.EffectivenessEvidenceRepositoryImpl
import ee.nano.domain.analysis.CorrelationResult
import ee.nano.domain.analysis.IndicatorCorrelation
import ee.nano.domain.analysis.PollenValueSummary
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiaryEntryWithDetails
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.domain.model.MedicationCohortStats
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.Result
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.testsupport.invoke
import ee.nano.domain.usecase.GetMergedPollenDataUseCase
import ee.nano.domain.usecase.PersonRecordsReader
import ee.nano.sync.SyncReadinessSource
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeDiaryEntryRepository
import ee.nano.testsupport.FakeForecastRepository
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakePendingCleanupRepository
import ee.nano.testsupport.FakeSymptomCatalogRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.correlationViewModel
import ee.nano.testsupport.selectedContextRepository
import ee.nano.util.DateUtils
import ee.nano.util.DefaultClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class OverlapResultsPinnedTest {

    private val days = DateUtils.generateDateSequence(START, END).toList()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private class Places(val person: PersonTarget, val synced: Boolean, val firstSymptomId: Long = 1L) {
        val targetUid: String? = when (person) {
            PersonTarget.Self -> null
            is PersonTarget.LinkedChild -> person.uid
            is PersonTarget.ManagedDependent -> person.id
        }
    }

    private val everyPlace = mapOf(
        "own records on this device" to Places(PersonTarget.Self, synced = false),
        "own records from the cloud" to Places(PersonTarget.Self, synced = true),
        "a managed person" to Places(PersonTarget.ManagedDependent("dep"), synced = false),
        "a linked child whose device numbers its symptoms differently" to Places(PersonTarget.LinkedChild("kid"), synced = true, firstSymptomId = 2L)
    )

    @Test
    fun `the top card keeps its numbers for every kind of person`() = runTest {
        everyPlace.forEach { (name, place) -> assertEquals(name, TOP_CARD, topCard(place)) }
    }

    @Test
    fun `the medication comparison and the timeline keep their numbers for every kind of person`() = runTest {
        everyPlace.forEach { (name, place) -> assertEquals(name, COMPARISON, comparison(place)) }
    }

    private suspend fun topCard(place: Places): String {
        val world = World(place)
        val vm = correlationViewModel(
            diaryEntries = world.diary,
            symptomCatalog = world.catalog,
            dayMarks = world.marks,
            medications = world.medications,
            getMergedPollenData = GetMergedPollenDataUseCase(TwoCities, FakeForecastRepository(), DefaultClock()),
            contextRepo = world.context,
            sync = world.sync
        )
        val state = vm.uiState.value
        vm.viewModelScope.cancel()
        return (state as CorrelationUiState.Ready).result.asText()
    }

    private suspend fun comparison(place: Places): String {
        val world = World(place)
        val evidence = EffectivenessEvidenceRepositoryImpl(
            PersonRecordsReader(world.diary, world.marks, world.medications, FakePendingCleanupRepository(), world.sync, world.sync),
            world.catalog,
            world.medications,
            world.sync,
            world.sync,
            SyncReadinessSource(world.sync, world.sync, world.sync, world.sync)
        )
        val result = GetEffectivenessTimelineUseCase(TwoCities, evidence)(START, END, place.person, PollenStation.TALLINN)
        return (result as Result.Success).data.asText()
    }

    private suspend fun World(place: Places): World {
        val symptoms = SYMPTOMS.mapIndexed { index, (name, icon) -> SymptomRecord(id = place.firstSymptomId + index, nameEt = name, icon = icon) }
        val details = days.mapIndexedNotNull { index, day ->
            val chosen = when {
                index % 9 == 4 -> emptyList()
                index % 3 == 0 -> listOf(symptoms[0])
                index % 7 == 1 -> listOf(symptoms[1])
                index % 11 == 2 -> listOf(symptoms[0], symptoms[1], symptoms[2])
                else -> return@mapIndexedNotNull null
            }
            val id = index + 1L
            DiaryEntryWithDetails(
                DiaryEntry(id = id, date = day, stationId = cityOf(index).id, targetUid = place.targetUid, createdAt = 1L),
                chosen.map { DiarySymptom(id, it.id, 2 + index % 3) },
                emptyList(),
                chosen
            )
        }
        val marks = days.withIndex().filter { it.index % 5 == 3 }.map { (index, day) ->
            SymptomMark(id = index + 1L, date = day, stationId = cityOf(index + index / 10).id, targetUid = place.targetUid, createdAt = 1L)
        }
        val medicines = listOf("Desloratadiin", "Avamys", "Silmatilgad").mapIndexed { i, name -> MedicationRecord(id = i + 1L, name = name, createdAt = 1L) }
        val courses = listOf(
            MedicationEntry(id = 11, medicationId = 1, startDate = days[5], endDate = days[18]),
            MedicationEntry(id = 12, medicationId = 2, startDate = days[12], endDate = days[30], reminderIntervalDays = 3),
            MedicationEntry(id = 13, medicationId = 3, startDate = days[24], reminderType = ReminderType.WEEKDAYS, reminderWeekdays = "1,3"),
            MedicationEntry(id = 14, medicationId = 1, startDate = "2025-05-01", endDate = "2025-06-01")
        ).map { it.copy(targetUid = place.targetUid, createdAt = 1L) }

        val catalog = FakeSymptomCatalogRepository(SYMPTOMS.mapIndexed { index, (name, icon) -> SymptomRecord(id = index + 1L, nameEt = name, icon = icon) })
        val local = !place.synced
        val world = World(
            place.person,
            catalog,
            FakeDayMarkRepository(),
            FakeMedicationRepository(records = medicines, entries = if (local) courses else emptyList())
        )
        if (local) {
            details.forEach { val _ = world.diary.insertEntryWithRows(it.entry, it.symptoms, it.allergens) }
            marks.forEach { val _ = world.marks.insertSymptomMark(it) }
        } else if (place.person == PersonTarget.Self) {
            world.sync.remoteOwnDiaryDetails.value = details
            world.sync.remoteOwnSymptomMarks.value = marks
            world.sync.remoteOwnMedicationEntries.value = courses
            world.sync.remoteOwnMedicationRecords.value = medicines
        } else {
            val uid = checkNotNull(place.targetUid)
            world.sync.childrenDiaryDetails.value = mapOf(uid to details)
            world.sync.childrenSymptomMarks.value = mapOf(uid to marks)
            world.sync.childrenMedicationEntries.value = mapOf(uid to courses)
            world.sync.childrenMedicationRecords.value = mapOf(uid to medicines)
        }
        return world
    }

    private class World(
        person: PersonTarget,
        val catalog: FakeSymptomCatalogRepository,
        val marks: FakeDayMarkRepository,
        val medications: FakeMedicationRepository
    ) {
        val diary = FakeDiaryEntryRepository(dayMarks = marks, catalog = catalog)
        val sync = FakeSyncRoles().apply {
            isAvailable.value = true
            currentUid.value = "me"
        }
        val context = selectedContextRepository(FakeUserProfileRepository(PollenStation.TALLINN)).apply {
            transformContext { it.copy(activePerson = person, dateRange = DateRange.of(START, END)) }
        }
    }

    private fun cityOf(index: Int) = if (index % 4 == 1) PollenStation.TARTU else PollenStation.TALLINN

    private object TwoCities : IPollenRepository {
        private val days = DateUtils.generateDateSequence(START, END).toList()

        override suspend fun getPollenData(range: String, station: PollenStation): List<PollenMeasurement> {
            val shift = if (station == PollenStation.TARTU) 7 else 0
            return days.flatMapIndexed { index, day ->
                listOf(
                    PollenIndicator.BIRCH to (index + shift) * 13 % 90 - 20,
                    PollenIndicator.ALDER to 24 - index - shift,
                    PollenIndicator.GRASS to (index + shift) * 5 % 17 - 6
                ).map { (indicator, value) ->
                    PollenMeasurement(measured = "$day 10:00:00", value = value.coerceAtLeast(0).toString(), station = station.id, indicator = indicator.id)
                }
            }
        }

        override suspend fun getPollenDataCustom(indicators: String, range: String, station: PollenStation) = getPollenData(range, station)
        override suspend fun getPollenDataForMonth(year: Int, month: Int, station: PollenStation) = getPollenData("", station)
    }

    private fun Float.shown() = String.format(Locale.ROOT, "%.3f", this)

    private fun CorrelationResult.asText(): String = buildList {
        add("days $totalSymptomDays/$totalDays, medicine days $totalMedicationDays, marks $markedDayCount=$markedDayMedicatedCount+$markedDayNonMedicatedCount")
        add("most frequent $dominantTriggers $dominantCount $dominantStrength")
        symptomFrequency.forEach { add("recorded ${it.symptom.nameEt} ${it.totalCount}=${it.medicatedCount}+${it.nonMedicatedCount}") }
        add("mark values: " + markedDayPollenValues.joinToString { it.asText() })
        allergySymptomPollenValues.forEach { summary ->
            add(
                "${summary.symptom.nameEt} ${summary.totalCount}=${summary.medicatedCount}+${summary.nonMedicatedCount}: " +
                    summary.pollenValues.joinToString { it.asText() }
            )
        }
        markedDayCorrelations.forEach { add("mark overlap ${it.asText()}") }
        allergyImpacts.forEach { add("symptom overlap ${it.asText()}") }
    }.joinToString("\n")

    private fun PollenValueSummary.asText() =
        "$indicator ${averageValue.shown()} $totalCount=$medicatedCount+$nonMedicatedCount of $exposedCount=$medicatedExposedCount+$nonMedicatedExposedCount"

    private fun IndicatorCorrelation.asText() =
        "$indicator $strength $overlapCount ${overlapRatio.shown()} ${markedDayAvg.shown()}/${nonMarkedDayAvg.shown()}=${ratio.shown()} " +
            "points ${dataPoints.size} ${symptomFrequencies.map { "${it.symptom.nameEt} ${it.count}" }}"

    private fun EffectivenessAnalysis.asText(): String = buildList {
        timeline.forEach { day ->
            add(
                "${day.date} ${day.dominantPollen ?: "-"} ${day.pollenSeverity}" +
                    (if (day.hasSymptoms) " symptoms ${day.symptoms.map { it.nameEt }}" else "") +
                    (if (day.hasMarkedDay) " mark" else "") +
                    (if (day.isMedicationDay) " due ${day.medications.map { it.name }}" else "") +
                    (if (day.isMedicationCourseActive) " running ${day.runningMedications.map { it.name }}" else "")
            )
        }
        pollenComparisons.filter { it.evidence.hasExposure }.forEach {
            add("${it.indicator} with ${it.evidence.medicationStats.asText()}")
            add("${it.indicator} without ${it.evidence.nonMedicationStats.asText()}")
        }
    }.joinToString("\n")

    private fun MedicationCohortStats.asText() =
        "$numerator/$denominator ${rate.shown()} marks $markedDayCount symptoms $symptomCount avg ${pollenAvg.shown()} " +
            "${symptomFrequencies.map { "${it.symptom.nameEt} ${it.count}" }.sorted()} exposed ${exposedDates.dayNumbers()} overlap ${overlapDates.dayNumbers()}"

    private fun Set<String>.dayNumbers() = map { days.indexOf(it) }.joinToString(" ")

    private companion object {
        const val START = "2026-04-20"
        const val END = "2026-05-29"
        val SYMPTOMS = listOf("Nohu" to "🤧", "Köha" to "😮‍💨", "Silmade sügelus" to "👁")
        const val TOP_CARD = """days 23/40, medicine days 21, marks 8=4+4
most frequent [GRASS] 12 HIGH
recorded Nohu 16=10+6
recorded Köha 5=2+3
recorded Silmade sügelus 2=1+1
mark values: BIRCH 32.667 6=2+4 of 28=14+14, GRASS 7.750 4=1+3 of 25=12+13, ALDER 13.500 4=3+1 of 24=15+9
Köha 5=2+3: ALDER 18.000 3=1+2 of 24=15+9, GRASS 4.000 2=0+2 of 25=12+13, BIRCH 6.000 1=0+1 of 28=14+14
Nohu 16=10+6: GRASS 5.545 11=6+5 of 25=12+13, BIRCH 31.909 11=7+4 of 28=14+14, ALDER 15.000 8=5+3 of 24=15+9
Silmade sügelus 2=1+1: BIRCH 6.000 1=0+1 of 28=14+14, GRASS 4.000 1=0+1 of 25=12+13, ALDER 22.000 1=0+1 of 24=15+9
mark overlap BIRCH HIGH 6 0.750 24.500/23.438=1.045 points 40 []
mark overlap ALDER MODERATE 4 0.500 6.750/7.656=0.882 points 40 []
mark overlap GRASS HIGH 4 0.500 3.875/3.531=1.097 points 40 []
symptom overlap GRASS HIGH 12 0.632 3.421/3.524=0.971 points 40 [Nohu 11, Köha 2, Silmade sügelus 1]
symptom overlap BIRCH MODERATE 11 0.579 18.474/28.095=0.658 points 40 [Nohu 11, Köha 1, Silmade sügelus 1]
symptom overlap ALDER MODERATE 10 0.526 8.000/6.238=1.282 points 40 [Nohu 8, Köha 3, Silmade sügelus 1]"""
        const val COMPARISON = """2026-04-20 ALDER MODERATE symptoms [Nohu]
2026-04-21 ALDER MODERATE symptoms [Köha]
2026-04-22 ALDER MODERATE symptoms [Köha, Nohu, Silmade sügelus]
2026-04-23 ALDER MODERATE symptoms [Nohu] mark
2026-04-24 BIRCH MODERATE
2026-04-25 BIRCH MODERATE due [Desloratadiin] running []
2026-04-26 BIRCH MODERATE symptoms [Nohu] due [Desloratadiin] running []
2026-04-27 ALDER MODERATE due [Desloratadiin] running []
2026-04-28 ALDER MODERATE symptoms [Köha] mark due [Desloratadiin] running []
2026-04-29 ALDER LOW symptoms [Nohu] due [Desloratadiin] running []
2026-04-30 BIRCH MODERATE due [Desloratadiin] running []
2026-05-01 BIRCH MODERATE due [Desloratadiin] running []
2026-05-02 BIRCH MODERATE symptoms [Nohu] due [Avamys, Desloratadiin] running []
2026-05-03 BIRCH MODERATE mark due [Desloratadiin] running [Avamys]
2026-05-04 ALDER MODERATE due [Desloratadiin] running [Avamys]
2026-05-05 ALDER LOW symptoms [Nohu] due [Avamys, Desloratadiin] running []
2026-05-06 ALDER LOW due [Desloratadiin] running [Avamys]
2026-05-07 BIRCH MODERATE due [Desloratadiin] running [Avamys]
2026-05-08 BIRCH MODERATE symptoms [Nohu] mark due [Avamys, Desloratadiin] running []
2026-05-09 BIRCH MODERATE running [Avamys]
2026-05-10 BIRCH MODERATE running [Avamys]
2026-05-11 - NONE symptoms [Nohu] due [Avamys] running []
2026-05-12 ALDER LOW running [Avamys]
2026-05-13 BIRCH MODERATE mark running [Avamys]
2026-05-14 BIRCH MODERATE symptoms [Nohu] due [Avamys] running [Silmatilgad]
2026-05-15 BIRCH MODERATE running [Avamys, Silmatilgad]
2026-05-16 BIRCH MODERATE running [Avamys, Silmatilgad]
2026-05-17 BIRCH MODERATE symptoms [Nohu] due [Avamys] running [Silmatilgad]
2026-05-18 - NONE mark due [Silmatilgad] running [Avamys]
2026-05-19 GRASS LOW symptoms [Köha] running [Avamys, Silmatilgad]
2026-05-20 BIRCH MODERATE symptoms [Nohu] due [Avamys, Silmatilgad] running []
2026-05-21 BIRCH MODERATE running [Silmatilgad]
2026-05-22 BIRCH MODERATE running [Silmatilgad]
2026-05-23 BIRCH MODERATE symptoms [Nohu] mark running [Silmatilgad]
2026-05-24 BIRCH MODERATE running [Silmatilgad]
2026-05-25 - NONE symptoms [Köha, Nohu, Silmade sügelus] due [Silmatilgad] running []
2026-05-26 GRASS LOW symptoms [Nohu] running [Silmatilgad]
2026-05-27 BIRCH MODERATE due [Silmatilgad] running []
2026-05-28 BIRCH MODERATE mark running [Silmatilgad]
2026-05-29 BIRCH MODERATE symptoms [Nohu] running [Silmatilgad]
GRASS with 6/11 0.545 marks 1 symptoms 6 avg 5.833 [Nohu 6] exposed 5 6 9 10 12 13 15 16 27 30 37 overlap 6 9 12 15 27 30
GRASS without 6/12 0.500 marks 3 symptoms 6 avg 5.000 [Köha 2, Nohu 5, Silmade sügelus 1] exposed 2 3 19 20 22 23 26 29 32 33 36 39 overlap 2 3 29 33 36 39
BIRCH with 7/14 0.500 marks 2 symptoms 7 avg 34.143 [Nohu 7] exposed 5 6 9 10 11 12 13 16 17 18 24 27 30 37 overlap 6 9 12 18 24 27 30
BIRCH without 4/14 0.286 marks 4 symptoms 4 avg 28.000 [Köha 1, Nohu 4, Silmade sügelus 1] exposed 2 3 4 19 20 23 25 26 31 32 33 34 38 39 overlap 2 3 33 39
ALDER with 6/14 0.429 marks 3 symptoms 6 avg 11.500 [Köha 1, Nohu 5] exposed 5 6 7 8 9 10 11 12 13 14 15 16 17 18 overlap 6 8 9 12 15 18
ALDER without 4/8 0.500 marks 1 symptoms 4 avg 20.750 [Köha 2, Nohu 3, Silmade sügelus 1] exposed 0 1 2 3 4 19 20 22 overlap 0 1 2 3"""
    }
}
