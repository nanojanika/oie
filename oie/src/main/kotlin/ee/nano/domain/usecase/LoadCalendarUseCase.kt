package ee.nano.domain.usecase

import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.OieMeasurement
import ee.nano.util.DateUtils
import java.util.Calendar

class LoadCalendarUseCase {

    data class MedicationDayInfo(
        val entryId: Long,
        val category: MedicationCategory,
        val status: MedicationStatus,
        val name: String
    )

    data class CalendarCell(
        val dateStr: String = "",
        val dayNum: Int = 0,
        val oieMaxSeverity: OieSeverity = OieSeverity.NONE,
        val hasDiaryEntry: Boolean = false,
        val isToday: Boolean = false,
        val isPadding: Boolean = false,
        val quickMarkIcons: List<String> = emptyList(),
        val activeMedications: List<MedicationDayInfo> = emptyList()
    )

    operator fun invoke(
        year: Int,
        month: Int,
        oieData: List<OieMeasurement>,
        datesWithEntries: Set<String>,
        quickMarksByDate: Map<String, List<String>> = emptyMap(),
        medicationEntries: List<MedicationEntry> = emptyList(),
        medicationRecords: Map<Long, MedicationRecord> = emptyMap()
    ): List<CalendarCell> {
        val todayStr = DateUtils.today()
        val monthCalendar = Calendar.getInstance().apply { set(year, month - 1, 1) }
        val oieByDate = oieData
            .groupBy { it.measured.take(10) }
            .mapValues { (_, readings) ->
                val maxVal = readings.maxOfOrNull { it.value.toFloatOrNull() ?: 0f } ?: 0f
                OieSeverity.fromValue(maxVal.toString())
            }

        val cells = mutableListOf<CalendarCell>()
        repeat(monthCalendar.leadingPaddingDays()) { cells += CalendarCell(isPadding = true) }

        for (day in 1..monthCalendar.getActualMaximum(Calendar.DAY_OF_MONTH)) {
            val dateStr = isoDate(year, month, day)
            cells += CalendarCell(
                dateStr = dateStr,
                dayNum = day,
                oieMaxSeverity = oieByDate[dateStr] ?: OieSeverity.NONE,
                hasDiaryEntry = dateStr in datesWithEntries,
                isToday = dateStr == todayStr,
                quickMarkIcons = quickMarksByDate[dateStr] ?: emptyList(),
                activeMedications = medicationEntries.activeMedicationsOn(dateStr, medicationRecords)
            )
        }

        val trailing = (7 - cells.size % 7) % 7
        repeat(trailing) { cells += CalendarCell(isPadding = true) }
        return cells
    }

    private fun Calendar.leadingPaddingDays(): Int = (get(Calendar.DAY_OF_WEEK) + 5) % 7

    private fun isoDate(year: Int, month: Int, day: Int): String =
        "$year-${month.twoDigits()}-${day.twoDigits()}"

    private fun Int.twoDigits(): String = toString().padStart(2, '0')

    private fun List<MedicationEntry>.activeMedicationsOn(
        date: String,
        records: Map<Long, MedicationRecord>
    ): List<MedicationDayInfo> = filter { it.covers(date) }.mapNotNull { entry ->
        val record = records[entry.medicationId] ?: return@mapNotNull null
        MedicationDayInfo(
            entryId = entry.id,
            category = record.category,
            status = entry.status,
            name = record.name
        )
    }

    private fun MedicationEntry.covers(date: String): Boolean =
        date >= startDate && (endDate == null || date <= endDate)
}
