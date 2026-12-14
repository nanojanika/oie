package ee.nano.ui.diary

import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.statusOn
import ee.nano.domain.enum.PollenSeverity
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.dominantSeverity
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.util.fallbackOnError
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber

internal class CalendarMonthGrid(
    private val today: () -> String,
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val pollenRepo: IPollenRepository,
    private val externalMedicationEntries: () -> List<MedicationEntry>,
    private val externalMedicationRecords: () -> List<MedicationRecord>
) {

    private val pollenCache = mutableMapOf<Pair<PollenStation, String>, List<PollenMeasurement>>()

    data class SymptomMarksResult(
        val dates: Set<String>,
        val marks: List<SymptomMark>
    )

    data class MedicationDataResult(val entries: List<MedicationEntry>, val records: Map<Long, MedicationRecord>)

    fun pollenForDay(dateStr: String, station: PollenStation): List<PollenMeasurement> =
        (pollenCache[station to dateStr.take(7)] ?: emptyList()).filter { it.date == dateStr }

    suspend fun loadPollenForMonth(shown: ShownMonth): List<PollenMeasurement> {
        pollenCache[shown.pollenKey]?.let { return it }
        val fetched = fallbackOnError(null, "Month pollen data") {
            pollenRepo.getPollenDataForMonth(shown.month.year, shown.month.month.ordinal + 1, shown.station)
        } ?: return emptyList()
        pollenCache[shown.pollenKey] = fetched
        return fetched
    }

    suspend fun loadSymptomMarksForMonth(shown: ShownMonth): SymptomMarksResult {
        val rawSymptomMarks = fallbackOnError(emptyList(), "Month day marks") { dayMarks.getSymptomMarksInRange(shown.start, shown.end, shown.targetUid) }
        return SymptomMarksResult(dates = rawSymptomMarks.filter { it.marked }.map { it.date }.toSet(), marks = rawSymptomMarks)
    }

    suspend fun loadMonthDiary(shown: ShownMonth): MonthDiary =
        fallbackOnError(MonthDiary(), "Month symptom icons") {
            val entries = diaryEntries.getEntriesInRange(shown.start, shown.end, shown.targetUid)
            val entriesById = entries.associateBy { it.id }
            val symptomsById = symptomCatalog.getAllSymptomsOnce().associateBy { it.id }
            val icons = diaryEntries.getDiarySymptomsInRange(shown.start, shown.end, shown.targetUid)
                .mapNotNull { symptom ->
                    val date = entriesById[symptom.diaryEntryId]?.date ?: return@mapNotNull null
                    val icon = symptomsById[symptom.symptomId]?.icon ?: return@mapNotNull null
                    date to icon
                }
                .groupBy({ it.first }, { it.second })
                .mapValues { (_, icons) -> icons.distinct() }
            MonthDiary(entries, icons)
        }

    class MonthDiary(val entries: List<DiaryEntry> = emptyList(), val iconsByDate: Map<String, List<String>> = emptyMap())

    suspend fun loadMedicationDataForMonth(shown: ShownMonth): MedicationDataResult {
        val monthStart = shown.start
        val monthEnd   = shown.end
        val targetUid  = shown.targetUid

        val entries = fallbackOnError(emptyList(), "Month medication courses") {
            val local = if (targetUid != null) {
                medications.getMedicationEntriesForMonthTarget(monthStart, monthEnd, targetUid)
            } else {
                medications.getMedicationEntriesForMonthOwn(monthStart, monthEnd)
            }
            val external = externalMedicationEntries().filter { entry ->
                entry.startDate <= monthEnd && (entry.endDate == null || entry.endDate >= monthStart)
            }
            (local + external).distinctBy { it.id }
        }

        val records = fallbackOnError(emptyMap(), "Month medication records") {
            val local = medications.getAllMedicationsOnce(targetUid).associateBy { it.id }
            val external = externalMedicationRecords().associateBy { it.id }
            local + external
        }

        return MedicationDataResult(entries, records)
    }

    fun buildCalendarDays(
        shown:              ShownMonth,
        pollenData:         List<PollenMeasurement>,
        datesWithEntries:   Set<String>,
        quickMarksByDate:   Map<String, List<String>> = emptyMap(),
        symptomIconsByDate:  Map<String, List<String>> = emptyMap(),
        medicationEntries:  List<MedicationEntry>     = emptyList(),
        medicationRecords:  Map<Long, MedicationRecord> = emptyMap()
    ): List<CalendarDay> {
        val todayStr = today()

        val isoDayOfWeek = LocalDate(shown.month.year, shown.month.month, 1).dayOfWeek.isoDayNumber
        val startOffset = (isoDayOfWeek - 1) % 7
        val daysInMonth = shown.month.numberOfDays

        val maxPollenSeverityByDate = pollenData
            .groupBy { it.date }
            .mapValues { (_, readings) -> readings.dominantSeverity() }

        val cells = mutableListOf<CalendarDay>()

        repeat(startOffset) { cells += CalendarDay(isPadding = true) }

        for (day in 1..daysInMonth) {
            val dateStr = LocalDate(shown.month.year, shown.month.month, day).toString()

            val activeMeds = medicationEntries
                .filter { it.isActiveOnDate(dateStr) }
                .mapNotNull { entry ->
                    val record = medicationRecords[entry.medicationId] ?: return@mapNotNull null
                    MedicationDayInfo(
                        entryId  = entry.id,
                        category = record.category,
                        status   = entry.statusOn(todayStr),
                        name     = record.name,
                        isCustom = record.isCustom
                    )
                }

            cells += CalendarDay(
                dateStr            = dateStr,
                dayNum             = day,
                pollenMaxSeverity  = maxPollenSeverityByDate[dateStr] ?: PollenSeverity.NONE,
                hasDiaryEntry      = dateStr in datesWithEntries,
                isToday            = dateStr == todayStr,
                quickMarkIcons     = quickMarksByDate[dateStr] ?: emptyList(),
                symptomIcons       = symptomIconsByDate[dateStr] ?: emptyList(),
                activeMedications  = activeMeds
            )
        }

        val trailing = (7 - cells.size % 7) % 7
        repeat(trailing) { cells += CalendarDay(isPadding = true) }

        return cells
    }
}
