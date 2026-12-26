package ee.nano.domain.analysis

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenIndicator.ALDER
import ee.nano.domain.enum.PollenIndicator.BIRCH
import ee.nano.domain.enum.PollenIndicator.GOOSEFOOT
import ee.nano.domain.enum.PollenIndicator.GRASS
import ee.nano.domain.enum.PollenIndicator.HAZEL
import ee.nano.domain.enum.PollenIndicator.JUNIPER
import ee.nano.domain.enum.PollenIndicator.MUGWORT
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.ComparisonEvidence
import ee.nano.domain.model.DailyEffectiveness
import ee.nano.domain.model.DoseGroup
import ee.nano.domain.model.EffectivenessAnalysis
import ee.nano.domain.model.EffectivenessEvidence
import ee.nano.domain.model.FilterGap
import ee.nano.domain.model.FilterGap.INDICATOR
import ee.nano.domain.model.FilterGap.MEDICINE
import ee.nano.domain.model.FilterGap.NO_INDICATOR_CHOSEN
import ee.nano.domain.model.FilterGap.SYMPTOM
import ee.nano.domain.model.MedicationCohort
import ee.nano.domain.model.MedicationCohort.MEDICATION
import ee.nano.domain.model.MedicationCohort.NON_MEDICATION
import ee.nano.domain.model.MedicationCohortStats
import ee.nano.domain.model.PollenComparison
import ee.nano.domain.model.ShownDay
import ee.nano.domain.model.SymptomDayCount
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.model.courseKey
import ee.nano.util.DateUtils

fun interface FilterableEffectiveness {
    fun withFilter(filter: OverlapFilter): EffectivenessAnalysis
}

internal class LoadedPollen(
    val byDate: Map<String, Map<PollenIndicator, Float>>,
    val unknownDays: Set<String>,
    val unavailableStations: Set<PollenStation>,
    val savedCopyUpTo: String?
)

private const val TREE_PRIORITY = 3

internal class EffectivenessCalculator(
    private val days: List<String>,
    private val evidence: EffectivenessEvidence,
    private val pollen: LoadedPollen,
    private val selectedStation: PollenStation?
) : FilterableEffectiveness {

    private val entriesByDate = symptomDayEntries(evidence.diaryEntries, evidence.diarySymptoms) { DateUtils.dayKey(it.date) }
    private val markedDates = evidence.symptomMarks.mapTo(HashSet()) { DateUtils.dayKey(it.date) }
    private val symptomsById = evidence.symptomRecords.associateBy { it.id }
    private val medicationsById = evidence.medicationRecords.associateBy { it.id }
    private val courses = dayKeyedCourses(evidence.medicationEntries.filter { it.medicationId in medicationsById })
    private val dueCourses = if (days.isEmpty()) emptyMap() else medicationDayCourses(courses, days.first(), days.last())
    private val symptomIdsByEntry = evidence.diarySymptoms.groupBy({ it.diaryEntryId }, { it.symptomId })

    private class Day(val facts: DailyEffectiveness, val shownSymptoms: List<SymptomRecord>, val isSymptomDay: Boolean)

    override fun withFilter(filter: OverlapFilter): EffectivenessAnalysis {
        val filtered = days.map { dayOf(it, filter) }
        val comparisons = PollenIndicator.entries.filter { filter.showsIndicator(it.id) }.map { comparisonOf(it, filtered) }
        return EffectivenessAnalysis(
            timeline = filtered.map { it.facts },
            pollenComparisons = comparisons.sortedWith(MOST_RECORDED_FIRST),
            unavailableStations = pollen.unavailableStations,
            selectedStation = selectedStation,
            savedCopyUpTo = pollen.savedCopyUpTo,
            deviceRecordsOnly = !evidence.isComplete,
            filter = filter,
            filterGaps = gapsOf(filter, filtered.map { it.facts }, comparisons)
        )
    }

    private fun gapsOf(filter: OverlapFilter, timeline: List<DailyEffectiveness>, comparisons: List<PollenComparison>): List<FilterGap> = buildList {
        if (!filter.everySymptom && timeline.none { it.shown.hasSymptoms || it.shown.hasDayMark }) add(SYMPTOM)
        if (!filter.everyCourse && timeline.none { it.shown.doses.group == DoseGroup.CHOSEN }) add(MEDICINE)
        if (filter.indicatorIds.isEmpty()) {
            add(NO_INDICATOR_CHOSEN)
        } else if (!filter.everyIndicator && pollen.unknownDays.isEmpty() && comparisons.none { it.hasDays }) {
            add(INDICATOR)
        }
    }

    private fun dayOf(date: String, filter: OverlapFilter): Day {
        val measured = pollen.byDate[date].orEmpty()
        val strongest = strongestOf(measured)
        val shownMeasured = measured.filterKeys { filter.showsIndicator(it.id) }
        val shownStrongest = strongestOf(shownMeasured)

        val symptomIds = entriesByDate[date].orEmpty().flatMap { symptomIdsByEntry[it.id].orEmpty() }.distinct()
        val shownIds = symptomIds.filter { filter.showsSymptom(evidence.localSymptomIds[it] ?: it) }
        val hasMark = date in markedDates

        val due = dueCourses[date].orEmpty()
        val dueMedications = due.mapNotNull { medicationsById[it.medicationId] }.distinctBy { it.id }.sortedBy { it.name }
        val running = courses.filter { it.covers(date) }
        val runningMedications = running.mapNotNull { medicationsById[it.course.medicationId] }
            .filter { medication -> dueMedications.none { it.id == medication.id } }
            .distinctBy { it.id }.sortedBy { it.name }

        val facts = DailyEffectiveness(
            date = date,
            dominantPollen = strongest?.first,
            pollenSeverity = strongest.severity(),
            hasSymptoms = date in entriesByDate,
            hasMarkedDay = hasMark,
            symptoms = recordsOf(symptomIds),
            isMedicationDay = due.isNotEmpty(),
            isMedicationCourseActive = running.isNotEmpty(),
            medications = dueMedications,
            runningMedications = runningMedications,
            pollenMeasurements = measured,
            isPollenUnknown = date in pollen.unknownDays,
            shown = ShownDay(
                pollen = shownStrongest?.first,
                severity = shownStrongest.severity(),
                hasSymptoms = shownIds.isNotEmpty(),
                hasDayMark = hasMark && filter.showsDayMarks,
                doses = filter.dosesOf(due.map { it.courseKey }),
                isCompared = shownMeasured.values.any { it >= CorrelationAnalyzer.OVERLAP_THRESHOLD }
            )
        )
        return Day(facts, recordsOf(shownIds), filter.isSymptomDay(shownIds.isNotEmpty(), hasMark))
    }

    private fun recordsOf(ids: List<Long>): List<SymptomRecord> =
        ids.mapNotNull { symptomsById[it] }.distinctBy { it.id }.sortedBy { it.nameEt }

    private fun comparisonOf(indicator: PollenIndicator, days: List<Day>): PollenComparison {
        val exposed = days.filter { (it.facts.pollenMeasurements[indicator] ?: 0f) >= CorrelationAnalyzer.OVERLAP_THRESHOLD }
        val byGroup = exposed.groupBy { it.facts.shown.doses.group }
        val chosen = byGroup[DoseGroup.CHOSEN].orEmpty()
        return PollenComparison(
            indicator = indicator,
            evidence = ComparisonEvidence.Comparable(
                statsOf(MEDICATION, indicator, chosen),
                statsOf(NON_MEDICATION, indicator, byGroup[DoseGroup.NONE].orEmpty())
            ),
            leftOutDays = byGroup[DoseGroup.OTHER_ONLY].orEmpty().size,
            alsoOtherMedicineDays = chosen.count { it.facts.shown.doses.alsoOther }
        )
    }

    private fun statsOf(cohort: MedicationCohort, indicator: PollenIndicator, exposed: List<Day>): MedicationCohortStats {
        val overlapping = exposed.filter { it.isSymptomDay }
        var pollenSum = 0f
        overlapping.forEach { pollenSum += it.facts.pollenMeasurements[indicator] ?: 0f }
        val frequencies = exposed.flatMap { it.shownSymptoms }.groupBy { it.id }.values
            .map { sameSymptom -> SymptomDayCount(sameSymptom.last(), sameSymptom.size) }
            .sortedByDescending { it.count }
        return MedicationCohortStats(
            cohort = cohort,
            numerator = overlapping.size,
            denominator = exposed.size,
            rate = if (exposed.isEmpty()) 0f else overlapping.size.toFloat() / exposed.size,
            exposedDates = exposed.mapTo(LinkedHashSet()) { it.facts.date },
            overlapDates = overlapping.mapTo(LinkedHashSet()) { it.facts.date },
            markedDayCount = exposed.count { it.facts.shown.hasDayMark },
            symptomCount = exposed.count { it.shownSymptoms.isNotEmpty() },
            pollenAvg = if (overlapping.isEmpty()) 0f else pollenSum / overlapping.size,
            symptomFrequencies = frequencies
        )
    }

    private fun strongestOf(measured: Map<PollenIndicator, Float>): Pair<PollenIndicator, Float>? =
        measured.entries.maxWithOrNull(STRONGEST_LAST)?.toPair()

    private fun Pair<PollenIndicator, Float>?.severity(): PollenSeverity =
        this?.let { (indicator, value) -> PollenSeverity.fromMeasured(value, indicator) } ?: PollenSeverity.NONE

    private companion object {
        val STRONGEST_LAST: Comparator<Map.Entry<PollenIndicator, Float>> =
            compareBy<Map.Entry<PollenIndicator, Float>> { it.value }.thenBy { priorityOf(it.key) }.thenBy { it.key.id }

        val MOST_RECORDED_FIRST: Comparator<PollenComparison> =
            compareByDescending<PollenComparison> { it.evidence.hasExposure }
                .thenByDescending { it.evidence.nonMedicationStats.markedDayCount + it.evidence.nonMedicationStats.symptomCount }
                .thenByDescending { it.evidence.nonMedicationStats.rate }
                .thenBy { it.indicator.ordinal }

        fun priorityOf(indicator: PollenIndicator): Int = when (indicator) {
            BIRCH, ALDER, HAZEL, JUNIPER -> TREE_PRIORITY
            GRASS -> 2
            MUGWORT, GOOSEFOOT -> 1
            else -> 0
        }
    }
}
