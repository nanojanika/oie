package ee.nano.domain.usecase

import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.PollenMeasurement
import ee.nano.util.AppLanguage
import ee.nano.util.AppLanguage.EN
import ee.nano.util.AppLanguage.ET
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.collatorComparator
import ee.nano.util.normalizeNfc
import ee.nano.util.toPlainDecimalHalfUp
import ee.nano.util.toWholeNumberHalfUp
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

class ExportCsvUseCase {

    operator fun invoke(input: ExportInput, lang: AppLanguage = ET): String {
        val selectedIndicators = PollenIndicator.values()
            .filter { it.id in input.selectedIndicatorIds }
            .sortedBy { it.id }
        val pollenByDate = input.measurements.groupBy { it.date }
        val people = input.people
        val allDates = buildDateList(input.dateRange, pollenByDate.keys + people.flatMap { it.dates })
        val columns = people.map { PersonColumns(it, showAllergens = it.hasAllergensOn(allDates)) }
        val rows = listOf(input.headerRow(selectedIndicators, columns, lang)) +
            allDates.map { date -> input.dataRow(date, selectedIndicators, pollenByDate, columns, lang) }

        return rows.joinToString(separator = "\n", prefix = UTF8_BOM, postfix = "\n") { row ->
            row.joinToString(",") { csvEscape(it) }
        }
    }

    private class PersonColumns(val person: PersonExportBlock, val showAllergens: Boolean)

    private fun ExportInput.headerRow(
        selectedIndicators: List<PollenIndicator>,
        people: List<PersonColumns>,
        lang: AppLanguage
    ): List<String> {
        val input = this
        return buildList {
            add(AppStrings.get("csv.date_header", lang))
            add(AppStrings.get("csv.station_header", lang))
            add(AppStrings.get("analysis.data_type_header", lang))
            selectedIndicators.forEach { add(it.displayName(lang)) }
            people.forEach { addAll(it.person.headerCells(input, it.showAllergens, lang)) }
        }
    }

    private fun PersonExportBlock.headerCells(input: ExportInput, showAllergens: Boolean, lang: AppLanguage): List<String> {
        val prefix = displayName.ifBlank { input.defaultPersonName }
        return listOfNotNull(
            "$prefix - ${AppStrings.get("csv.symptom_header", lang)}",
            "$prefix - ${AppStrings.get("csv.marked_day_header", lang)}",
            "$prefix - ${AppStrings.get("csv.marked_day_note_header", lang)}",
            "$prefix - ${AppStrings.get("csv.symptoms_detail_header", lang)}",
            "$prefix - ${AppStrings.get("csv.allergens_header", lang)}".takeIf { showAllergens },
            "$prefix - ${AppStrings.get("csv.quick_marks_header", lang)}",
            "$prefix - ${AppStrings.get("csv.medication_periods_header", lang)}",
            "$prefix - ${AppStrings.get("csv.medication_taken_header", lang)}",
            "$prefix - ${AppStrings.get("csv.location_header", lang)}"
        )
    }

    private fun ExportInput.dataRow(
        date: String,
        selectedIndicators: List<PollenIndicator>,
        pollenByDate: Map<String, List<PollenMeasurement>>,
        people: List<PersonColumns>,
        lang: AppLanguage
    ): List<String> = buildList {
        add(DateUtils.isoToDisplay(date))
        add(stationName)

        val measurementsForDate = pollenByDate[date].orEmpty()
        val sourceLabel = when {
            measurementsForDate.any { it.isForecast } -> AppStrings.get("analysis.prognosed_label", lang)
            measurementsForDate.isNotEmpty() -> AppStrings.get("analysis.measured_label", lang)
            else -> ""
        }
        add(sourceLabel)

        selectedIndicators.forEach { ind ->
            val m = measurementsForDate.find { it.indicator == ind.id }
            add(m.formattedValue())
        }
        people.forEach { addAll(it.person.dataCells(date, it.showAllergens, lang)) }
    }

    private fun PollenMeasurement?.formattedValue(): String {
        val v = this?.concentration ?: 0f
        return when {
            !v.isFinite() || v <= 0f -> ""
            v < WHOLE_NUMBER_FROM -> v.toPlainDecimalHalfUp(1)
                .let { rounded -> if (rounded.toDouble() < SMALLEST_SHOWN.toDouble()) SMALLEST_SHOWN else rounded }
            else -> v.toWholeNumberHalfUp()
        }
    }

    private fun PersonExportBlock.dataCells(date: String, showAllergens: Boolean, lang: AppLanguage): List<String> = listOfNotNull(
        symptomCell(date, lang),
        if (date in markedDayDates) AppStrings.get("csv.yes", lang) else AppStrings.get("csv.no", lang),
        dayMarkNotesByDate[date].orEmpty(),
        symptomsByDate[date].orEmpty().distinct().joinToString("; "),
        allergensByDate[date].orEmpty()
            .distinctBy { it.name to it.severity }
            .joinToString("; ") { "${it.name} (${it.severity}/5)" }
            .takeIf { showAllergens },
        quickMarksByDate[date].orEmpty().joinToString("; "),
        medicationPeriods.filter { it.coversDate(date) }
            .joinToString("; ") { period ->
                val start = DateUtils.isoToDisplay(period.startDate)
                val end = period.endDate?.let(DateUtils::isoToDisplay) ?: AppStrings.get("csv.ongoing", lang)
                val name = AppStrings.translateMedicationName(period.medicationName, lang, period.isCustom)
                "$name $start–$end ${period.status.label(lang)}"
            },
        medicationTakenByDate[date].orEmpty()
            .joinToString("; ") { AppStrings.translateMedicationName(it.medicationName, lang, it.isCustom) },
        stationIdsByDate[date].orEmpty()
            .map { PollenStation.fromIdOrDefault(it).name(lang) }
            .distinct()
            .sortedWith(collator(lang))
            .joinToString("; ")
    )

    private fun PersonExportBlock.symptomCell(date: String, lang: AppLanguage): String = when {
        date !in symptomDates && date !in symptomSeverityByDate -> AppStrings.get("csv.no", lang)
        symptomSeverityByDate.containsKey(date) ->
            "${AppStrings.get("csv.yes", lang)} (${symptomSeverityByDate[date]}/5)"
        else -> AppStrings.get("csv.yes", lang)
    }

    private fun buildDateList(range: DateRange, fallbackDates: Collection<String>): List<String> {
        val start = range.startIso
        val end = range.endIso
        if (start != null && end != null) {
            val dates = datesBetweenInclusive(start, end)
            if (dates.isNotEmpty()) return dates
        }
        return fallbackDates.filter { it.length >= 10 }.map { it.take(10) }.distinct().sorted()
    }

    private fun datesBetweenInclusive(startIso: String, endIso: String): List<String> = try {
        val start = LocalDate.parse(startIso)
        val end = LocalDate.parse(endIso)
        if (end < start) emptyList() else generateSequence(start) { it.plus(1, DateTimeUnit.DAY) }
            .takeWhile { it <= end }
            .map { it.toString() }
            .toList()
    } catch (_: IllegalArgumentException) {
        emptyList()
    }

    companion object {
        const val UTF8_BOM = "\uFEFF"

        private const val WHOLE_NUMBER_FROM = 0.5f

        private const val SMALLEST_SHOWN = "0.1"

        private val englishCollator: Comparator<String> by lazy { collatorComparator("en") }
        private val estonianCollator: Comparator<String> by lazy { collatorComparator("et") }

        private fun collator(lang: AppLanguage): Comparator<String> = when (lang) {
            EN -> englishCollator
            else -> estonianCollator
        }

        fun suggestFileName(dateRange: DateRange, people: List<String>): String {
            val start = dateRange.startIso ?: "start"
            val end = dateRange.endIso ?: "end"
            val scope = when {
                people.isEmpty() -> "person"
                people.size == 1 -> people.first().sanitizeForFileName()
                else -> "${people.size}-people"
            }
            return "pollen-export-$scope-$start-$end.csv"
        }

        private fun String.sanitizeForFileName(): String {
            val lower = normalizeNfc(this).lowercase()
                .replace("i\u0307", "i")
            val slug = buildString { lower.forEach { append(ESTONIAN_LETTERS[it] ?: it) } }
                .replace(NON_SLUG, "-")
                .trim('-')
            return slug.take(MAX_SCOPE_LENGTH).trim('-').ifBlank { "person" }
        }

        private val ESTONIAN_LETTERS = mapOf('õ' to 'o', 'ä' to 'a', 'ö' to 'o', 'ü' to 'u', 'š' to 's', 'ž' to 'z')
        private val NON_SLUG = Regex("[^a-z0-9]+")
        private const val MAX_SCOPE_LENGTH = 64

        private fun csvEscape(raw: String): String {
            val value = if (raw.firstOrNull() in FORMULA_TRIGGERS) "'$raw" else raw
            return if (value.any { it == ',' || it == ';' || it == '"' || it == '\n' || it == '\r' }) {
                "\"${value.replace("\"", "\"\"")}\""
            } else value
        }

        private val FORMULA_TRIGGERS = setOf('=', '+', '-', '@', '\t', '\r')
    }
}
