package ee.nano.domain.usecase

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.OieMeasurement
import ee.nano.util.DateUtils

class ExportCsvUseCase {

    data class Input(
        val measurements:          List<OieMeasurement>,
        val selectedIndicatorIds:  Set<Int>,
        val symptomMarkedDates:    Set<String>,
        val symptomSeverityByDate: Map<String, Int>,
        val medicationPeriods:     List<MedicationPeriodDisplay>
    )

    operator fun invoke(input: Input): String {
        val selectedIndicators = OieIndicator.values()
            .filter { it.id in input.selectedIndicatorIds }
            .sortedBy { it.id }

        val byDate = mutableMapOf<String, MutableMap<Int, Float>>()
        input.measurements.forEach { m ->
            val date = m.measured.take(10)
            byDate.getOrPut(date) { mutableMapOf() }[m.indicator] = m.value.toFloatOrNull() ?: 0f
        }

        val sb = StringBuilder()
        sb.append("Kuupäev")
        selectedIndicators.forEach { ind -> sb.append(",").append(ind.displayNameEt) }
        sb.append(",Sümptom,Ravim\n")

        val allDates = byDate.keys.sorted()
        allDates.forEach { date ->
            sb.append(DateUtils.isoToDisplay(date))
            selectedIndicators.forEach { ind ->
                val v = byDate[date]?.get(ind.id) ?: 0f
                sb.append(",").append(if (v == 0f) "" else "%.0f".format(v))
            }
            val symCell = when {
                date !in input.symptomMarkedDates                         -> "Ei"
                input.symptomSeverityByDate.containsKey(date)            ->
                    "Jah (${input.symptomSeverityByDate[date]}/10)"
                else                                                      -> "Jah"
            }
            sb.append(",").append(symCell)
            val medNames = input.medicationPeriods
                .filter { it.coversDate(date) }
                .joinToString("; ") { it.medicationName }
            sb.append(",").append(medNames)
            sb.append("\n")
        }
        return sb.toString()
    }
}
