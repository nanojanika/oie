package ee.nano.domain.usecase

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.OieMeasurement
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils

class ExportCsvUseCase {

    data class Input(
        val measurements:          List<OieMeasurement>,
        val selectedIndicatorIds:  Set<Int>,
        val symptomMarkedDates:    Set<String>,
        val symptomSeverityByDate: Map<String, Int>,
        val medicationPeriods:     List<MedicationPeriodDisplay>,
        val enesetunneMarkedDates: Set<String>               = emptySet(),
        val allergensByDate:       Map<String, List<String>> = emptyMap(),
        val symptomsByDate:        Map<String, List<String>> = emptyMap(),
        val enesetunneHeaderOverride: String?                = null
    )

    operator fun invoke(input: Input, lang: AppLanguage = AppLanguage.ET): String {
        val selectedIndicators = OieIndicator.values()
            .filter { it.id in input.selectedIndicatorIds }
            .sortedBy { it.id }

        val byDate = mutableMapOf<String, MutableMap<Int, Float>>()
        input.measurements.forEach { m ->
            val date = m.measured.take(10)
            byDate.getOrPut(date) { mutableMapOf() }[m.indicator] = m.value.toFloatOrNull() ?: 0f
        }

        val yes = AppStrings.get("csv.yes", lang)
        val no  = AppStrings.get("csv.no", lang)

        val sb = StringBuilder()
        sb.append(AppStrings.get("csv.date_header", lang))
        selectedIndicators.forEach { ind -> sb.append(",").append(ind.displayName(lang)) }
        sb.append(",${AppStrings.get("csv.symptom_header", lang)}")
        val enesetunneHeader = input.enesetunneHeaderOverride
            ?: AppStrings.get("csv.enesetunne_header", lang)
        sb.append(",$enesetunneHeader")
        sb.append(",${AppStrings.get("csv.symptoms_detail_header", lang)}")
        sb.append(",${AppStrings.get("csv.allergens_header", lang)}")
        sb.append(",${AppStrings.get("csv.medication_header", lang)}\n")

        val allDates = byDate.keys.sorted()
        allDates.forEach { date ->
            sb.append(DateUtils.isoToDisplay(date))
            selectedIndicators.forEach { ind ->
                val v = byDate[date]?.get(ind.id) ?: 0f
                sb.append(",").append(if (v == 0f) "" else "%.0f".format(v))
            }
            val symCell = when {
                date !in input.symptomMarkedDates                         -> no
                input.symptomSeverityByDate.containsKey(date)            ->
                    "$yes (${input.symptomSeverityByDate[date]}/10)"
                else                                                      -> yes
            }
            sb.append(",").append(symCell)
            val enesetunneCell = if (date in input.enesetunneMarkedDates) yes else no
            sb.append(",").append(enesetunneCell)
            val symptomsCell = input.symptomsByDate[date]?.distinct()?.joinToString("; ")
                ?.let { csvEscape(it) } ?: ""
            sb.append(",").append(symptomsCell)
            val allergenCell = input.allergensByDate[date]?.distinct()?.joinToString("; ") ?: ""
            sb.append(",").append(allergenCell)
            val medNames = input.medicationPeriods
                .filter { it.coversDate(date) }
                .joinToString("; ") { it.medicationName }
            sb.append(",").append(medNames)
            sb.append("\n")
        }
        return sb.toString()
    }

    private fun csvEscape(value: String): String =
        if (value.contains(',') || value.contains(';') || value.contains('"')) {
            "\"${value.replace("\"", "\"\"")}\""
        } else value
}
