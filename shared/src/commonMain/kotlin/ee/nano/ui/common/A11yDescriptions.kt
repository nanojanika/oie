package ee.nano.ui.common

import ee.nano.domain.enum.MedicationStatus.ACTIVE
import ee.nano.domain.enum.MedicationStatus.COMPLETED
import ee.nano.domain.enum.MedicationStatus.PLANNED
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.PollenDataPoint
import ee.nano.ui.analysis.ChartSeries
import ee.nano.ui.diary.CalendarDay
import ee.nano.ui.theme.style
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.fixedDecimal

fun symptomDayDescription(day: CalendarDay, lang: AppLanguage, isMarked: Boolean, isNoteOnly: Boolean): String {
    val base = calendarDayDescription(day = day, lang = lang, isMarked = isMarked)
    return if (isNoteOnly && !isMarked) "$base, ${AppStrings.get("calendar.day.note_only", lang)}" else base
}

fun calendarDayDescription(
    day: CalendarDay,
    lang: AppLanguage,
    isMarked: Boolean = false,
    hasDiaryEntry: Boolean = false,
    symptomIcons: List<String> = emptyList(),
    quickMarkIcons: List<String> = emptyList()
): String {
    val parts = mutableListOf(DateUtils.formatFullDate(day.dateStr, lang))
    if (day.isToday) parts += AppStrings.get("forecast.day.today", lang)
    if (isMarked) parts += AppStrings.get("calendar.legend.symptom", lang)
    pollenLevelLabel(day.pollenMaxSeverity, lang)?.let { parts += it }
    if (hasDiaryEntry) parts += AppStrings.get("calendar.legend.diary_entry", lang)
    symptomIcons.distinct().takeIf { it.isNotEmpty() }?.let { parts += it.joinToString(" ") }
    quickMarkIcons.distinct().takeIf { it.isNotEmpty() }?.let { parts += it.joinToString(" ") }
    listOf(
        ACTIVE    to "calendar.legend.medication",
        COMPLETED to "entry.medications",
        PLANNED   to "calendar.med_planned_legend"
    ).forEach { (status, key) ->
        val names = day.activeMedications.filter { it.status == status }
            .map { AppStrings.translateMedicationName(it.name, lang, it.isCustom) }
            .distinct()
        if (names.isNotEmpty()) parts += "${AppStrings.get(key, lang)}: ${names.joinToString(", ")}"
    }
    return parts.joinToString(", ")
}

internal fun pollenLevelLabel(severity: PollenSeverity, lang: AppLanguage): String? =
    severity.style.a11yKey?.let { AppStrings.get(it, lang) }

fun sparklineDescription(
    dataPoints: List<PollenDataPoint>,
    markedDates: Set<String>,
    lang: AppLanguage,
    symptomsByDate: Map<String, List<String>> = emptyMap(),
    medicationPeriods: List<MedicationPeriodDisplay> = emptyList()
): String {
    val finite = dataPoints.filter { it.value.isFinite() }
    val summarised = finite.filterNot { it.isForecast }.ifEmpty { finite }
    val values = summarised.map { it.value }
    if (values.isEmpty()) return ""
    val days = summarised.map { it.date }.distinct().size
    val parts = mutableListOf(
        AppStrings.getPlural("chart.a11y.sparkline", days, lang)
            .replace("{days}", days.toString())
            .replace("{min}", formatA11yValue(values.min()))
            .replace("{max}", formatA11yValue(values.max()))
            .replace("{last}", formatA11yValue(values.last()))
            .replace("{unit}", AppStrings.get("season.unit", lang))
    )
    val pointDates = dataPoints.map { it.date }
    val first = pointDates.firstOrNull()
    val last = pointDates.lastOrNull()
    fun inRange(date: String) = first != null && last != null && date in first..last
    val marked = markedDates.count(::inRange)
    if (marked > 0) parts += markedDaysText(marked, lang)
    val symptomDays = symptomsByDate.count { (date, symptoms) -> symptoms.isNotEmpty() && inRange(date) }
    if (symptomDays > 0) {
        parts += AppStrings.getPlural("chart.a11y.symptom_days", symptomDays, lang).replace("{count}", symptomDays.toString())
    }
    val medications = medicationPeriods
        .filter { period -> pointDates.any(period::isActiveOnDate) }
        .map { AppStrings.translateMedicationName(it.medicationName, lang, it.isCustom) }
        .distinct()
    if (medications.isNotEmpty()) {
        parts += AppStrings.get("chart.a11y.medications", lang).replace("{names}", medications.joinToString(", "))
    }
    return parts.joinToString(", ")
}

fun analysisChartDescription(
    series: List<ChartSeries>,
    dates: List<String>,
    markedDates: Set<String>,
    symptomSeverityByDate: Map<String, Int>,
    showSymptoms: Boolean,
    lang: AppLanguage
): String {
    val sentences = mutableListOf<String>()
    if (dates.isNotEmpty()) {
        sentences += AppStrings.get("chart.a11y.analysis", lang)
            .replace("{start}", DateUtils.formatFullDate(dates.first(), lang))
            .replace("{end}", DateUtils.formatFullDate(dates.last(), lang))
    }
    if (series.isNotEmpty()) {
        sentences += AppStrings.get("chart.a11y.y_axis", lang)
            .replace("{unit}", AppStrings.get("season.unit", lang))
    }
    val inRange = dates.toSet()
    series.forEach { s ->
        val peak = s.points
            .filter { it.second.isFinite() && (inRange.isEmpty() || it.first in inRange) }
            .maxByOrNull { it.second } ?: return@forEach
        var sentence = AppStrings.get("chart.a11y.series", lang)
            .replace("{label}", s.label)
            .replace("{max}", formatA11yValue(peak.second))
            .replace("{date}", DateUtils.formatFullDate(peak.first, lang))
        if (peak.first in s.forecastDates) sentence += ", ${AppStrings.get("forecast.label.forecasted", lang)}"
        sentences += sentence
    }
    if (showSymptoms) {
        val symptomParts = mutableListOf<String>()
        val marked = markedDates.count { it in inRange }
        if (marked > 0) symptomParts += markedDaysText(marked, lang)
        symptomSeverityByDate
            .filterKeys { it in inRange }
            .values.filter { it in 1..5 }
            .maxOrNull()
            ?.let { symptomParts += AppStrings.get("chart.a11y.feeling_max", lang).replace("{value}", it.toString()) }
        if (symptomParts.isNotEmpty()) sentences += symptomParts.joinToString(", ").replaceFirstChar { it.uppercase() }
    }
    return sentences.joinToString(". ")
}

private fun markedDaysText(count: Int, lang: AppLanguage): String =
    AppStrings.getPlural("chart.a11y.marked_days", count, lang).replace("{count}", count.toString())

internal fun formatA11yValue(value: Float): String =
    if (value == value.toLong().toFloat()) value.toLong().toString()
    else fixedDecimal(value, 1)
