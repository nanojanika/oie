package ee.nano.domain.usecase

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.AllergenEvent
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.OieMeasurement
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import java.time.LocalDate
import java.time.format.DateTimeParseException
import java.util.Locale

class ExportCsvUseCase {

    data class Input(
        val measurements: List<OieMeasurement>,
        val selectedIndicatorIds: Set<Int>,
        val symptomMarkedDates: Set<String>,
        val symptomSeverityByDate: Map<String, Int>,
        val medicationPeriods: List<MedicationPeriodDisplay>,
        val enesetunneMarkedDates: Set<String> = emptySet(),
        val allergensByDate: Map<String, List<String>> = emptyMap(),
        val symptomsByDate: Map<String, List<String>> = emptyMap(),
        val enesetunneHeaderOverride: String? = null,
        val dateRange: DateRange = DateRange(),
        val stationName: String = "",
        val people: List<PersonExportBlock> = emptyList(),
        val defaultPersonName: String = "Person"
    )

    data class Preview(
        val fileName: String,
        val people: List<String>,
        val dateRangeLabel: String,
        val dataGroups: List<String>
    )

    operator fun invoke(input: Input, lang: AppLanguage = AppLanguage.ET): String {
        val selectedIndicators = OieIndicator.values()
            .filter { it.id in input.selectedIndicatorIds }
            .sortedBy { it.id }
        val byDate = input.measurements.groupByDate()
        val people = input.people.ifEmpty { listOf(input.legacyPersonBlock(lang)) }
        val allDates = buildDateList(input.dateRange, byDate.keys + people.flatMap { it.dates })
        val rows = listOf(input.headerRow(selectedIndicators, people, lang)) +
            allDates.map { date -> input.dataRow(date, selectedIndicators, byDate, people, lang) }

        return rows.joinToString(separator = "\n", postfix = "\n") { row ->
            row.joinToString(",") { csvEscape(it) }
        }
    }

    fun preview(input: Input, lang: AppLanguage = AppLanguage.ET): Preview {
        val people = input.people.ifEmpty { listOf(input.legacyPersonBlock(lang)) }
        val start = input.dateRange.startIso
        val end = input.dateRange.endIso
        val rangeLabel = if (start != null && end != null) {
            "${DateUtils.isoToDisplay(start)} - ${DateUtils.isoToDisplay(end)}"
        } else {
            AppStrings.get("context.no_period", lang)
        }
        return Preview(
            fileName = suggestFileName(input.dateRange, people.map { it.displayName }),
            people = people.map { it.displayName },
            dateRangeLabel = rangeLabel,
            dataGroups = listOf(
                AppStrings.get("analysis.export_group_oie", lang),
                AppStrings.get("analysis.export_group_health", lang),
                AppStrings.get("analysis.export_group_med_periods", lang),
                AppStrings.get("analysis.export_group_med_taken", lang)
            )
        )
    }

    private fun Input.legacyPersonBlock(lang: AppLanguage): PersonExportBlock = PersonExportBlock(
        displayName = defaultPersonName,
        symptomMarkedDates = symptomMarkedDates,
        symptomSeverityByDate = symptomSeverityByDate,
        enesetunneMarkedDates = enesetunneMarkedDates,
        symptomsByDate = symptomsByDate,
        allergensByDate = allergensByDate.mapValues { (_, names) -> names.map { AllergenEvent(it, 0) } },
        medicationPeriods = medicationPeriods
    )

    private fun Input.headerRow(
        selectedIndicators: List<OieIndicator>,
        people: List<PersonExportBlock>,
        lang: AppLanguage
    ): List<String> {
        val input = this
        return buildList {
            add(AppStrings.get("csv.date_header", lang))
            add(AppStrings.get("csv.station_header", lang))
            selectedIndicators.forEach { add(it.displayName(lang)) }
            people.forEach { person -> addAll(person.headerCells(input, lang)) }
        }
    }

    private fun PersonExportBlock.headerCells(input: Input, lang: AppLanguage): List<String> {
        val prefix = displayName.ifBlank { input.defaultPersonName }
        return listOf(
            "$prefix - ${AppStrings.get("csv.symptom_header", lang)}",
            "$prefix - ${input.enesetunneHeaderOverride ?: AppStrings.get("csv.enesetunne_header", lang)}",
            "$prefix - ${AppStrings.get("csv.symptoms_detail_header", lang)}",
            "$prefix - ${AppStrings.get("csv.allergens_header", lang)}",
            "$prefix - ${AppStrings.get("csv.medication_periods_header", lang)}",
            "$prefix - ${AppStrings.get("csv.medication_taken_header", lang)}"
        )
    }

    private fun Input.dataRow(
        date: String,
        selectedIndicators: List<OieIndicator>,
        oieByDate: Map<String, Map<Int, Float>>,
        people: List<PersonExportBlock>,
        lang: AppLanguage
    ): List<String> = buildList {
        add(DateUtils.isoToDisplay(date))
        add(stationName)
        selectedIndicators.forEach { add(oieByDate[date].formattedValue(it)) }
        people.forEach { addAll(it.dataCells(date, lang)) }
    }

    private fun Map<Int, Float>?.formattedValue(indicator: OieIndicator): String {
        val value = this?.get(indicator.id) ?: 0f
        return if (value == 0f) "" else String.format(Locale.US, "%.0f", value)
    }

    private fun PersonExportBlock.dataCells(date: String, lang: AppLanguage): List<String> = listOf(
        symptomCell(date, lang),
        if (date in enesetunneMarkedDates) AppStrings.get("csv.yes", lang) else AppStrings.get("csv.no", lang),
        symptomsByDate[date].orEmpty().distinct().joinToString("; "),
        allergensByDate[date].orEmpty()
            .distinctBy { it.name to it.severity }
            .joinToString("; ") { "${it.name} (${it.severity}/5)" },
        medicationPeriods.filter { it.coversDate(date) }
            .joinToString("; ") { period ->
                val end = period.endDate ?: AppStrings.get("csv.ongoing", lang)
                val name = AppStrings.translateMedicationName(period.medicationName, lang)
                "$name ${period.startDate}-$end ${period.status.label(lang)}"
            },
        medicationTakenLogs
            .filter { it.date == date }
            .joinToString("; ") { AppStrings.translateMedicationName(it.medicationName, lang) }
    )

    private fun List<OieMeasurement>.groupByDate(): Map<String, Map<Int, Float>> =
        groupBy { it.measured.take(10) }.mapValues { (_, measurements) ->
            measurements.associate { it.indicator to (it.value.toFloatOrNull() ?: 0f) }
        }

    private fun PersonExportBlock.symptomCell(date: String, lang: AppLanguage): String = when {
        date !in symptomMarkedDates -> AppStrings.get("csv.no", lang)
        symptomSeverityByDate.containsKey(date) ->
            "${AppStrings.get("csv.yes", lang)} (${symptomSeverityByDate[date]}/10)"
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
        if (end.isBefore(start)) emptyList() else generateSequence(start) { it.plusDays(1) }
            .takeWhile { !it.isAfter(end) }
            .map { it.toString() }
            .toList()
    } catch (_: DateTimeParseException) {
        emptyList()
    }

    companion object {
        fun suggestFileName(dateRange: DateRange, people: List<String>): String {
            val start = dateRange.startIso ?: "start"
            val end = dateRange.endIso ?: "end"
            val scope = when {
                people.isEmpty() -> "person"
                people.size == 1 -> people.first().sanitizeForFileName()
                else -> "${people.size}-people"
            }
            return "oie-export-$scope-$start-$end.csv"
        }

        private fun String.sanitizeForFileName(): String = lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .ifBlank { "person" }

        private fun csvEscape(value: String): String =
            if (value.any { it == ',' || it == ';' || it == '"' || it == '\n' || it == '\r' }) {
                "\"${value.replace("\"", "\"\"")}\""
            } else value
    }
}
