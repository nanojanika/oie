package ee.nano.ui.analysis

import ee.nano.domain.analysis.OverlapFilter
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.model.FilterGap
import ee.nano.domain.model.FilterGap.INDICATOR
import ee.nano.domain.model.FilterGap.MEDICINE
import ee.nano.domain.model.FilterGap.NO_INDICATOR_CHOSEN
import ee.nano.domain.model.FilterGap.SYMPTOM
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

private const val MOST_NAMES_SHOWN = 2

internal data class OverlapFilterNames(
    val symptoms: List<String> = emptyList(),
    val medicines: List<String> = emptyList(),
    val indicators: List<String> = emptyList()
)

internal fun overlapFilterNames(state: AnalysisScreenState, lang: AppLanguage): OverlapFilterNames {
    val filter = state.overlapFilter
    val mark = if (MARKED_DAY_SYMPTOM_ID in filter.symptomIds) listOf(AppStrings.get("pollen.marked_day_default", lang)) else emptyList()
    return OverlapFilterNames(
        symptoms = mark + state.allSymptoms.filter { it.id in filter.symptomIds }.map { AppStrings.translateSymptomName(it.nameEt, lang) },
        medicines = state.medicationChoice.courses.filter { it.courseId in filter.courseIds }
            .map { AppStrings.translateMedicationName(it.medicationName, lang, it.isCustom) }.distinct(),
        indicators = if (filter.everyIndicator) emptyList() else PollenIndicator.entries.filter { it.id in filter.indicatorIds }.map { it.displayName(lang) }
    )
}

private fun namesOrCount(names: List<String>, countKey: String, lang: AppLanguage): String =
    if (names.size <= MOST_NAMES_SHOWN) names.joinToString(", ") else AppStrings.get(countKey, lang).replace("{count}", names.size.toString())

internal fun chosenMedicinesLabel(names: OverlapFilterNames, lang: AppLanguage): String =
    if (names.medicines.size in 1..MOST_NAMES_SHOWN) names.medicines.joinToString(", ") else AppStrings.get("overlaps.filter.chosen_medicines", lang)

internal fun activeFilterText(filter: OverlapFilter, names: OverlapFilterNames, lang: AppLanguage): String? {
    if (filter.showsEverything) return null
    val parts = listOfNotNull(
        if (filter.everySymptom) null else namesOrCount(names.symptoms, "overlaps.filter.symptom_count", lang),
        if (filter.everyCourse) null else chosenMedicinesLabel(names, lang),
        when {
            filter.everyIndicator -> null
            filter.indicatorIds.isEmpty() -> AppStrings.get("overlaps.filter.no_indicators", lang)
            else -> namesOrCount(names.indicators, "overlaps.filter.indicator_count", lang)
        }
    )
    return AppStrings.get("overlaps.filter.active", lang).replace("{choices}", parts.filter { it.isNotEmpty() }.joinToString(" · "))
}

internal fun filterGapText(gap: FilterGap, names: OverlapFilterNames, lang: AppLanguage): String {
    val (key, chosen) = when (gap) {
        SYMPTOM -> "overlaps.filter.gap.symptom" to names.symptoms.joinToString(", ")
        MEDICINE -> "overlaps.filter.gap.medicine" to chosenMedicinesLabel(names, lang)
        INDICATOR -> "overlaps.filter.gap.indicator" to namesOrCount(names.indicators, "overlaps.filter.indicator_count", lang)
        NO_INDICATOR_CHOSEN -> "overlaps.filter.gap.no_indicator_chosen" to ""
    }
    return AppStrings.get(key, lang).replace("{names}", chosen)
}

internal data class FilterGapAction(val labelKey: String, val event: AnalysisEvent)

internal fun filterGapAction(gaps: List<FilterGap>): FilterGapAction = when (gaps.singleOrNull()) {
    SYMPTOM -> FilterGapAction("overlaps.filter.show_every_symptom", AnalysisEvent.MonitoredSymptomsCleared)
    MEDICINE -> FilterGapAction("overlaps.filter.show_every_medicine", AnalysisEvent.EveryMedicationCourseShown)
    INDICATOR, NO_INDICATOR_CHOSEN -> FilterGapAction("overlaps.filter.show_every_indicator", AnalysisEvent.AllIndicatorsSelected)
    null -> FilterGapAction("overlaps.filter.clear", AnalysisEvent.OverlapFiltersCleared)
}
