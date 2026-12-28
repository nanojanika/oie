package ee.nano.domain.analysis

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.DoseGroup
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.domain.model.EffectivenessEvidence
import ee.nano.domain.model.FilterGap
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.PollenComparison
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.Result
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.medicationPeriodsOf
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.util.DateUtils
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FilteredOverlapsTest {

    private val days = DateUtils.generateDateSequence("2026-05-04", "2026-05-15").toList()
    private fun day(number: Int) = days[number - 1]

    private val entries = listOf(1, 2, 3, 6, 9, 11).map { DiaryEntry(id = it.toLong(), date = day(it), stationId = if (it == 11) TARTU.id else TALLINN.id) }
    private val diarySymptoms =
        listOf(1 to NOSE, 2 to COUGH, 3 to NOSE, 3 to COUGH, 6 to NOSE, 9 to COUGH, 11 to NOSE).map { (day, symptom) -> DiarySymptom(day.toLong(), symptom, 3) }
    private val marks = listOf(4, 9).map { SymptomMark(id = it.toLong(), date = day(it), stationId = TALLINN.id) }

    private val courses = listOf(
        MedicationEntry(id = DESLORATADINE, medicationId = 1, startDate = day(1), endDate = day(4)),
        MedicationEntry(id = 7, remoteId = AVAMYS, medicationId = 2, startDate = day(4), endDate = day(7)),
        MedicationEntry(id = DESLORATADINE_AGAIN, medicationId = 1, startDate = day(8), endDate = day(10), reminderIntervalDays = 2)
    )

    private fun pollenAt(station: PollenStation) = days.flatMapIndexed { index, day ->
        listOf(
            PollenIndicator.BIRCH to if (index == 11) 0 else if (station == TARTU) 90 else 20,
            PollenIndicator.GRASS to if (index % 2 == 0) 400 else 0
        ).map { (indicator, value) -> PollenMeasurement(measured = day, value = value.toString(), station = station.id, indicator = indicator.id) }
    }

    private suspend fun comparison(filter: OverlapFilter, medicines: List<MedicationEntry> = courses): EffectivenessAnalysis {
        val pollenRepository = mockk<IPollenRepository>()
        val evidenceRepository = mockk<IEffectivenessEvidenceRepository>()
        coEvery { pollenRepository.getPollenData(any(), TALLINN) } returns pollenAt(TALLINN)
        coEvery { pollenRepository.getPollenData(any(), TARTU) } returns pollenAt(TARTU)
        coEvery { evidenceRepository.getEvidenceInRange(any(), any(), any()) } returns
            Result.Success(EffectivenessEvidence(entries, marks, diarySymptoms, medicines, SYMPTOMS, MEDICINES))
        val loaded = GetEffectivenessTimelineUseCase(pollenRepository, evidenceRepository).load(days.first(), days.last(), PersonTarget.Self, TALLINN)
        return (loaded as Result.Success).data.withFilter(filter)
    }

    private fun topCard(filter: OverlapFilter, medicines: List<MedicationEntry> = courses): CorrelationResult = CorrelationAnalyzer.analyze(
        entries = entries,
        symptomMarks = marks.map { DatedStation(it.date, TALLINN) },
        allDiarySymptoms = diarySymptoms,
        symptoms = SYMPTOMS,
        allergens = emptyList(),
        pollenByStation = mapOf(TALLINN to pollenAt(TALLINN), TARTU to pollenAt(TARTU)),
        medicationPeriods = medicationPeriodsOf(medicines, MEDICINES.associateBy { it.id }, today = days.first()),
        startIso = days.first(),
        endIso = days.last(),
        filter = filter
    )

    private fun EffectivenessAnalysis.birch(): PollenComparison = pollenComparisons.single { it.indicator == PollenIndicator.BIRCH }
    private fun Set<String>.numbers() = map { days.indexOf(it) + 1 }

    @Test
    fun `a chosen course is compared with days without any medicine and days with only another one are left out`() = runTest {
        val analysis = comparison(OverlapFilter(symptomIds = setOf(NOSE), courseIds = setOf(DESLORATADINE)))
        val birch = analysis.birch()

        assertEquals(listOf(1, 2, 3, 4), birch.evidence.medicationStats.exposedDates.numbers())
        assertEquals(listOf(1, 3), birch.evidence.medicationStats.overlapDates.numbers())
        assertEquals(listOf(9, 11), birch.evidence.nonMedicationStats.exposedDates.numbers(), "9 is between two doses of a course")
        assertEquals(listOf(11), birch.evidence.nonMedicationStats.overlapDates.numbers())
        assertEquals(5, birch.leftOutDays, "5, 6 and 7 have only Avamys, 8 and 10 only the later Desloratadiin")
        assertEquals(1, birch.alsoOtherMedicineDays, "Avamys was due on day 4 too")
        assertEquals(11, birch.evidence.medicationStats.denominator + birch.evidence.nonMedicationStats.denominator + birch.leftOutDays)
        assertEquals(DoseGroup.OTHER_ONLY, analysis.timeline[5].shown.doses.group)
        assertTrue(analysis.timeline[5].isMedicationDay, "the day itself still has its dose")
    }

    @Test
    fun `two chosen courses of one medicine are one group and a synced course is found by its cloud id`() = runTest {
        val both = comparison(OverlapFilter(courseIds = setOf(DESLORATADINE, DESLORATADINE_AGAIN))).birch()
        assertEquals(listOf(1, 2, 3, 4, 8, 10), both.evidence.medicationStats.exposedDates.numbers())
        assertEquals(3, both.leftOutDays)

        val synced = comparison(OverlapFilter(courseIds = setOf(AVAMYS))).birch()
        assertEquals(listOf(4, 5, 6, 7), synced.evidence.medicationStats.exposedDates.numbers())
    }

    @Test
    fun `each filter that finds nothing is named, and Kõik names none`() = runTest {
        val old = MedicationEntry(id = 50, medicationId = 1, startDate = "2025-05-01", endDate = "2025-05-20")
        suspend fun gaps(filter: OverlapFilter) = comparison(filter, courses + old).filterGaps

        assertEquals(emptyList(), gaps(OverlapFilter()))
        assertEquals(emptyList(), gaps(OverlapFilter(setOf(NOSE), setOf(DESLORATADINE), setOf(PollenIndicator.BIRCH.id))))
        assertEquals(listOf(FilterGap.SYMPTOM), gaps(OverlapFilter(symptomIds = setOf(99L))))
        assertEquals(listOf(FilterGap.MEDICINE), gaps(OverlapFilter(courseIds = setOf(50L))))
        assertEquals(listOf(FilterGap.INDICATOR), gaps(OverlapFilter(indicatorIds = setOf(PollenIndicator.MUGWORT.id))))
        assertEquals(listOf(FilterGap.NO_INDICATOR_CHOSEN), gaps(OverlapFilter(indicatorIds = emptySet())))
        assertEquals(
            listOf(FilterGap.SYMPTOM, FilterGap.MEDICINE, FilterGap.INDICATOR),
            gaps(OverlapFilter(setOf(99L), setOf(50L), setOf(PollenIndicator.MUGWORT.id)))
        )
    }

    @Test
    fun `with every course nothing is left out`() = runTest {
        comparison(OverlapFilter()).pollenComparisons.forEach {
            assertEquals(0, it.leftOutDays)
            assertEquals(0, it.alsoOtherMedicineDays)
        }
    }

    @Test
    fun `a chosen course that schedules no dose in the period leaves its group empty`() = runTest {
        val old = MedicationEntry(id = 50, medicationId = 1, startDate = "2025-05-01", endDate = "2025-05-20")
        val birch = comparison(OverlapFilter(courseIds = setOf(50L)), courses + old).birch()

        assertEquals(0, birch.evidence.medicationStats.denominator)
        assertEquals(listOf(9, 11), birch.evidence.nonMedicationStats.exposedDates.numbers())
        assertEquals(9, birch.leftOutDays)
    }

    @Test
    fun `a weekday course counts only its own weekdays and one day is enough for a group`() = runTest {
        val wednesdays = MedicationEntry(
            id = 60,
            medicationId = 2,
            startDate = day(9),
            endDate = day(11),
            reminderType = ReminderType.WEEKDAYS,
            reminderWeekdays = "3"
        )
        val birch = comparison(OverlapFilter(symptomIds = setOf(COUGH), courseIds = setOf(60L)), listOf(wednesdays)).birch()

        assertEquals(listOf(10), birch.evidence.medicationStats.exposedDates.numbers())
        assertEquals(0, birch.leftOutDays)
        assertTrue(birch.evidence.hasExposure)
        assertEquals(10, birch.evidence.nonMedicationStats.denominator)
    }

    @Test
    fun `a ticked day mark makes a symptom day and is hidden while only a symptom is ticked`() = runTest {
        val markOnly = comparison(OverlapFilter(symptomIds = setOf(MARKED_DAY_SYMPTOM_ID)))
        assertEquals(
            setOf(4, 9),
            (markOnly.birch().evidence.medicationStats.overlapDates + markOnly.birch().evidence.nonMedicationStats.overlapDates).numbers().toSet()
        )
        assertTrue(markOnly.timeline.none { it.shown.hasSymptoms })
        assertTrue(markOnly.birch().evidence.medicationStats.symptomFrequencies.isEmpty())

        val noseOnly = comparison(OverlapFilter(symptomIds = setOf(NOSE)))
        assertTrue(noseOnly.timeline.none { it.shown.hasDayMark })
        assertTrue(noseOnly.timeline[3].hasMarkedDay, "the day itself still has its mark")
        assertEquals(0, noseOnly.birch().evidence.medicationStats.markedDayCount)
        assertFalse(noseOnly.timeline[1].shown.hasSymptoms, "only the cough was recorded")
        assertTrue(noseOnly.timeline[1].hasSymptoms)
    }

    @Test
    fun `pollen items are hidden without changing the numbers of the others`() = runTest {
        val everything = comparison(OverlapFilter())
        val birchOnly = comparison(OverlapFilter(indicatorIds = setOf(PollenIndicator.BIRCH.id)))

        assertEquals(listOf(everything.birch()), birchOnly.pollenComparisons)
        assertEquals(PollenIndicator.GRASS, everything.timeline[0].shown.pollen)
        assertEquals(PollenIndicator.BIRCH, birchOnly.timeline[0].shown.pollen)
        assertEquals(PollenIndicator.GRASS, birchOnly.timeline[0].dominantPollen, "the day sheet still names the strongest")
        assertNull(birchOnly.timeline[11].shown.pollen)
        assertEquals(PollenSeverity.NONE, birchOnly.timeline[11].shown.severity)

        val card = topCard(OverlapFilter(indicatorIds = setOf(PollenIndicator.BIRCH.id)))
        assertEquals(listOf(PollenIndicator.BIRCH), card.dominantTriggers)
        assertEquals(setOf(PollenIndicator.BIRCH), card.allergySymptomPollenValues.flatMap { it.pollenValues }.map { it.indicator }.toSet())

        val none = topCard(OverlapFilter(indicatorIds = emptySet()))
        assertTrue(none.isPollenDataAvailable, "the data was there, it was only not chosen")
        assertTrue(none.dominantTriggers.isEmpty())
        assertTrue(comparison(OverlapFilter(indicatorIds = emptySet())).pollenComparisons.isEmpty())
    }

    @Test
    fun `the top card lists only the ticked symptom and a medicine choice changes its split but never its total`() {
        val everything = topCard(OverlapFilter(symptomIds = setOf(NOSE)))
        val chosen = topCard(OverlapFilter(symptomIds = setOf(NOSE), courseIds = setOf(DESLORATADINE)))

        assertEquals(listOf("Nohu"), chosen.symptomFrequency.map { it.symptom.nameEt })
        assertEquals(0, chosen.markedDayCount)
        assertEquals(4, everything.totalSymptomDays)
        val before = everything.allergySymptomPollenValues.single()
        val after = chosen.allergySymptomPollenValues.single()
        assertEquals(listOf(4, 3, 1, 0), listOf(before.totalCount, before.medicatedCount, before.nonMedicatedCount, before.otherMedicineCount))
        assertEquals(listOf(4, 2, 1, 1), listOf(after.totalCount, after.medicatedCount, after.nonMedicatedCount, after.otherMedicineCount))
        after.pollenValues.forEach { assertEquals(it.totalCount, it.medicatedCount + it.nonMedicatedCount + it.otherMedicineCount) }
        assertEquals(before.pollenValues.map { it.indicator to it.averageValue }, after.pollenValues.map { it.indicator to it.averageValue })
    }

    @Test
    fun `a day keeps the city of all its records whatever symptom is ticked`() = runTest {
        listOf(emptySet(), setOf(COUGH), setOf(NOSE)).forEach { ticked ->
            val day = comparison(OverlapFilter(symptomIds = ticked)).timeline[10]
            assertEquals(90f, day.pollenMeasurements[PollenIndicator.BIRCH], "$ticked")
        }
    }

    @Test
    fun `both calculations agree on the days for every mix of choices`() = runTest {
        val symptomChoices = listOf(emptySet(), setOf(NOSE), setOf(COUGH), setOf(MARKED_DAY_SYMPTOM_ID), setOf(NOSE, MARKED_DAY_SYMPTOM_ID))
        val courseChoices = listOf(emptySet(), setOf(DESLORATADINE), setOf(AVAMYS), setOf(DESLORATADINE_AGAIN, AVAMYS))
        for (symptoms in symptomChoices) for (chosen in courseChoices) {
            val filter = OverlapFilter(symptoms, chosen, setOf(PollenIndicator.BIRCH.id))
            val card = topCard(filter)
            val analysis = comparison(filter)
            val shown = analysis.timeline.map { it.shown }

            assertEquals(shown.count { it.hasSymptoms || it.hasDayMark }, card.totalSymptomDays, "$filter")
            assertEquals(shown.count { it.doses.group == DoseGroup.CHOSEN }, card.totalMedicationDays, "$filter")
            assertEquals(shown.count { it.hasDayMark && it.doses.group == DoseGroup.OTHER_ONLY }, card.markedDayOtherMedicineCount, "$filter")
            val inGroups = analysis.birch().run { evidence.medicationStats.denominator + evidence.nonMedicationStats.denominator + leftOutDays }
            assertEquals(11, inGroups, "every birch day is in one group: $filter")
        }
    }

    private companion object {
        val TALLINN = PollenStation.TALLINN
        val TARTU = PollenStation.TARTU
        const val NOSE = 1L
        const val COUGH = 2L
        const val DESLORATADINE = 11L
        const val AVAMYS = 900L
        const val DESLORATADINE_AGAIN = 13L
        val SYMPTOMS = listOf(SymptomRecord(NOSE, "Nohu", "🤧"), SymptomRecord(COUGH, "Köha", "😮‍💨"))
        val MEDICINES = listOf(MedicationRecord(id = 1, name = "Desloratadiin", createdAt = 0), MedicationRecord(id = 2, name = "Avamys", createdAt = 0))
    }
}
