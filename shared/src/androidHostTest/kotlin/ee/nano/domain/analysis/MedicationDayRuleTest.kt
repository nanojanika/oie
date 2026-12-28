package ee.nano.domain.analysis

import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.domain.model.EffectivenessEvidence
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.medicationPeriodsOf
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.Result
import ee.nano.domain.model.SyncedSymptomCatalogue
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.usecase.GetEffectivenessTimelineUseCase
import ee.nano.testsupport.invoke
import ee.nano.domain.usecase.PersonRecords
import ee.nano.util.DateUtils
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate

class MedicationDayRuleTest {

    private val start = "2026-06-01"
    private val end = "2026-06-30"
    private val days = DateUtils.generateDateSequence(start, end).toList()
    private val birchEveryDay = days.map { PollenMeasurement(measured = it, value = "50", station = PollenStation.TALLINN.id, indicator = BIRCH) }

    @Test
    fun `Zyrtec scheduled daily for 30 days with 10 Võetud taps is 30 medication days on both cards`() = runTest {
        val course = MedicationEntry(id = 1, medicationId = ZYRTEC.id, startDate = start, endDate = end)
        val taps = days.take(10).mapIndexed { i, day -> MedicationTakenLog(id = i + 1L, medicationEntryId = course.id, date = day) }
        val records = PersonRecords(medication = MedicationLayer(listOf(course), listOf(ZYRTEC)), takenLogs = taps)

        val overlaps = analyze(listOf(course))
        assertEquals(30, overlaps.totalMedicationDays)

        val evidence = records.toEffectivenessEvidence(start..end, SyncedSymptomCatalogue(emptyList(), SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID))
        val comparison = comparison(evidence)
        assertEquals(30, comparison.timeline.count { it.isMedicationDay })
        val birch = comparison.pollenComparisons.single { it.indicator == PollenIndicator.BIRCH }.evidence
        assertEquals(30, birch.medicationStats.denominator, "every scheduled day is a Ravimiga day, logged or not")
        assertEquals(0, birch.nonMedicationStats.denominator)
    }

    @Test
    fun `ended, mid-range and skipping courses count only their scheduled days on both cards`() = runTest {
        val courses = listOf(
            MedicationEntry(id = 1, medicationId = ZYRTEC.id, startDate = "2026-05-20", endDate = "2026-06-05", status = MedicationStatus.COMPLETED),
            MedicationEntry(id = 2, medicationId = ZYRTEC.id, startDate = "2026-06-20", endDate = null),
            MedicationEntry(id = 3, medicationId = ZYRTEC.id, startDate = "2026-06-08", endDate = "2026-06-16", reminderIntervalDays = 3),
            MedicationEntry(
                id = 4,
                medicationId = ZYRTEC.id,
                startDate = "2026-06-06",
                endDate = "2026-06-19",
                reminderType = ReminderType.WEEKDAYS,
                reminderWeekdays = "6,7"
            )
        )
        val expected = listOf(
            "2026-06-01", "2026-06-02", "2026-06-03", "2026-06-04", "2026-06-05", "2026-06-06", "2026-06-07",
            "2026-06-08", "2026-06-11", "2026-06-13", "2026-06-14",
            "2026-06-20", "2026-06-21", "2026-06-22", "2026-06-23", "2026-06-24", "2026-06-25", "2026-06-26",
            "2026-06-27", "2026-06-28", "2026-06-29", "2026-06-30"
        )

        assertEquals(listOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY), listOf("2026-06-06", "2026-06-07").map { LocalDate.parse(it).dayOfWeek })
        assertEquals(expected, medicationDayCourses(courses, start, end).keys.toList())
        assertEquals(expected.size, analyze(courses).totalMedicationDays)

        val taps = listOf(
            MedicationTakenLog(id = 1, medicationEntryId = 3, date = "2026-06-09"),
            MedicationTakenLog(id = 2, medicationEntryId = 1, date = "2026-06-10")
        )
        val comparison = comparison(personEvidence(courses, taps))
        assertEquals(expected, comparison.timeline.filter { it.isMedicationDay }.map { it.date })
        val birch = comparison.pollenComparisons.single { it.indicator == PollenIndicator.BIRCH }.evidence
        assertEquals(expected.toSet(), birch.medicationStats.exposedDates)
        assertEquals(days.size - expected.size, birch.nonMedicationStats.denominator)
        val june9 = comparison.timeline.single { it.date == "2026-06-09" }
        assertTrue(june9.isMedicationCourseActive && !june9.isMedicationDay && june9.medications.isEmpty())
        assertEquals(listOf(ZYRTEC), june9.runningMedications, "the sheet names the running course")
    }

    @Test
    fun `a course whose medication is unknown makes no medication day on either card`() = runTest {
        val orphan = MedicationEntry(id = 1, medicationId = 99, startDate = start, endDate = end)

        val periods = medicationPeriodsOf(listOf(orphan), mapOf(ZYRTEC.id to ZYRTEC), today = start)
        assertTrue(periods.isEmpty(), "Kattuvused gets no period for it")
        assertEquals(0, analyze(periods = periods).totalMedicationDays)
        val comparison = comparison(evidence(listOf(orphan)))
        assertTrue(comparison.timeline.none { it.isMedicationDay || it.isMedicationCourseActive })
    }

    @Test
    fun `a timestamped start anchors an every-other-day course on its Tallinn day on both cards`() = runTest {
        val course = MedicationEntry(id = 1, medicationId = ZYRTEC.id, startDate = "2026-06-07T22:30:00Z", endDate = null, reminderIntervalDays = 2)
        val expected = days.filter { it >= "2026-06-08" && DateUtils.daysBetween("2026-06-08", it) % 2 == 0 }

        assertEquals(expected, medicationDayCourses(listOf(course), start, end).keys.toList())
        assertEquals(expected.size, analyze(listOf(course)).totalMedicationDays)
        assertEquals(expected, comparison(evidence(listOf(course))).timeline.filter { it.isMedicationDay }.map { it.date })
    }

    @Test
    fun `Päevik, the reminders and the Analüüs overlays mark the days both cards count`() = runTest {
        val timestamped =
            MedicationEntry(id = 1, medicationId = ZYRTEC.id, startDate = "2026-06-07T22:30:00Z", endDate = "2026-06-20T21:30:00Z", reminderIntervalDays = 2)
        val period = medicationPeriodsOf(listOf(timestamped), mapOf(ZYRTEC.id to ZYRTEC), today = start).single()
        val counted = medicationDayCourses(listOf(timestamped), start, end).keys.toList()

        assertEquals((8..20 step 2).map { "2026-06-${it.toString().padStart(2, '0')}" }, counted, "8 June to 21 June, every other day")
        assertEquals(counted, days.filter(timestamped::isActiveOnDate), "Päevik and the reminders (MedicationEntry)")
        assertEquals(counted, days.filter(period::isActiveOnDate), "the table and chart overlays (MedicationPeriodDisplay)")
        val plain = timestamped.copy(startDate = "2026-06-08", endDate = "2026-06-21")
        assertEquals(counted, days.filter(plain::isActiveOnDate), "a plain day reads as before")

        val unreadable = listOf("", "8.6.2026").map { timestamped.copy(startDate = it) } + timestamped.copy(endDate = "bad")
        unreadable.forEach { course -> assertTrue(days.none(course::isActiveOnDate)) }
    }

    @Test
    fun `a course whose start or end is not a day is left out on both cards instead of failing them`() = runTest {
        val unreadable = listOf(
            MedicationEntry(id = 1, medicationId = ZYRTEC.id, startDate = "", endDate = end, reminderIntervalDays = 2),
            MedicationEntry(id = 2, medicationId = ZYRTEC.id, startDate = "8.6.2026", endDate = end),
            MedicationEntry(id = 3, medicationId = ZYRTEC.id, startDate = start, endDate = "bad", reminderIntervalDays = 3)
        )
        val readable = MedicationEntry(id = 4, medicationId = ZYRTEC.id, startDate = "2026-06-10", endDate = "2026-06-11")
        val courses = unreadable + readable

        assertEquals(listOf("2026-06-10", "2026-06-11"), medicationDayCourses(courses, start, end).keys.toList())
        assertEquals(2, analyze(courses).totalMedicationDays)
        val comparison = comparison(evidence(courses))
        assertEquals(listOf("2026-06-10", "2026-06-11"), comparison.timeline.filter { it.isMedicationDay }.map { it.date })
    }

    private fun evidence(courses: List<MedicationEntry>) = EffectivenessEvidence(
        diaryEntries = emptyList(),
        symptomMarks = emptyList(),
        diarySymptoms = emptyList(),
        medicationEntries = courses,
        symptomRecords = emptyList(),
        medicationRecords = listOf(ZYRTEC)
    )

    private fun personEvidence(courses: List<MedicationEntry>, taps: List<MedicationTakenLog>) =
        PersonRecords(medication = MedicationLayer(courses, listOf(ZYRTEC)), takenLogs = taps)
            .toEffectivenessEvidence(start..end, SyncedSymptomCatalogue(emptyList(), SyncedSymptomCatalogue.ANALYSIS_FIRST_SYNTHETIC_ID))

    private fun analyze(
        courses: List<MedicationEntry> = emptyList(),
        periods: List<MedicationPeriodDisplay> = medicationPeriodsOf(courses, mapOf(ZYRTEC.id to ZYRTEC), today = start)
    ) = CorrelationAnalyzer.analyze(
        entries = emptyList(),
        allDiarySymptoms = emptyList(),
        symptoms = emptyList(),
        allergens = emptyList(),
        pollenByStation = mapOf(PollenStation.TALLINN to birchEveryDay),
        medicationPeriods = periods,
        startIso = start,
        endIso = end
    )

    private suspend fun comparison(evidence: EffectivenessEvidence): EffectivenessAnalysis {
        val pollenRepository = mockk<IPollenRepository>()
        val evidenceRepository = mockk<IEffectivenessEvidenceRepository>()
        coEvery { pollenRepository.getPollenData(any(), any()) } returns birchEveryDay
        coEvery { evidenceRepository.getEvidenceInRange(any(), any(), any()) } returns Result.Success(evidence)
        val result = GetEffectivenessTimelineUseCase(pollenRepository, evidenceRepository)(start, end, PersonTarget.Self)
        return (result as Result.Success).data
    }

    private companion object {
        val BIRCH = PollenIndicator.BIRCH.id
        val ZYRTEC = MedicationRecord(id = 1, name = "Zyrtec", createdAt = 0)
    }
}
