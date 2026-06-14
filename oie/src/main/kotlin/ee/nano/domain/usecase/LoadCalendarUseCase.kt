package ee.nano.domain.usecase

import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.OieMeasurement
import ee.nano.util.DateUtils
import java.util.Calendar

class LoadCalendarUseCase {

    data class MedicationDayInfo(
        val entryId:  Long,
        val category: ee.nano.domain.enum.MedicationCategory,
        val status:   ee.nano.domain.enum.MedicationStatus,
        val name:     String
    )

    data class CalendarCell(
        val dateStr:           String = "",
        val dayNum:            Int = 0,
        val oieMaxSeverity: OieSeverity = OieSeverity.NONE,
        val hasDiaryEntry:     Boolean = false,
        val isToday:           Boolean = false,
        val isPadding:         Boolean = false,
        val quickMarkIcons:    List<String> = emptyList(),
        val activeMedications: List<MedicationDayInfo> = emptyList()
    )

    operator fun invoke(
        year:               Int,
        month:              Int,
        oieData:         List<OieMeasurement>,
        datesWithEntries:   Set<String>,
        quickMarksByDate:   Map<String, List<String>> = emptyMap(),
        medicationEntries:  List<MedicationEntry>       = emptyList(),
        medicationRecords:  Map<Long, MedicationRecord> = emptyMap()
    ): List<CalendarCell> {
        val todayStr = DateUtils.today()

        val cal = Calendar.getInstance()
        cal.set(year, month - 1, 1)

        val firstDow    = cal.get(Calendar.DAY_OF_WEEK)
        val startOffset = (firstDow + 5) % 7
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)

        val oieByDate = oieData
            .groupBy { it.measured.take(10) }
            .mapValues { (_, readings) ->
                val maxVal = readings.maxOfOrNull { it.value.toFloatOrNull() ?: 0f } ?: 0f
                OieSeverity.fromValue(maxVal.toString())
            }

        val cells = mutableListOf<CalendarCell>()
        repeat(startOffset) { cells += CalendarCell(isPadding = true) }

        for (day in 1..daysInMonth) {
            val dateStr = "$year-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"
            val activeMeds = medicationEntries
                .filter { entry ->
                    dateStr >= entry.startDate && (entry.endDate == null || dateStr <= entry.endDate)
                }
                .mapNotNull { entry ->
                    val record = medicationRecords[entry.medicationId] ?: return@mapNotNull null
                    MedicationDayInfo(
                        entryId  = entry.id,
                        category = record.category,
                        status   = entry.status,
                        name     = record.name
                    )
                }

            cells += CalendarCell(
                dateStr           = dateStr,
                dayNum            = day,
                oieMaxSeverity = oieByDate[dateStr] ?: OieSeverity.NONE,
                hasDiaryEntry     = dateStr in datesWithEntries,
                isToday           = dateStr == todayStr,
                quickMarkIcons    = quickMarksByDate[dateStr] ?: emptyList(),
                activeMedications = activeMeds
            )
        }

        val trailing = (7 - cells.size % 7) % 7
        repeat(trailing) { cells += CalendarCell(isPadding = true) }
        return cells
    }
}
