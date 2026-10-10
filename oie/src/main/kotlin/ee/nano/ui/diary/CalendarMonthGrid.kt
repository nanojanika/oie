package ee.nano.ui.diary

import ee.nano.domain.model.statusOn
import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.MARKED_DAY_SYMPTOM_ID
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.util.fallbackOnError

internal class CalendarMonthGrid(
    private val today: () -> String,
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val oieRepo: IOieRepository,
    private val monitoredSymptomIds: () -> Set<Long>,
    private val externalMedicationEntries: () -> List<MedicationEntry>,
    private val externalMedicationRecords: () -> List<MedicationRecord>
) {

    private val oieCache = mutableMapOf<Pair<OieStation, String>, List<OieMeasurement>>()

    data class SymptomMarksResult(
        val dates: Set<String>,
        val marks: List<SymptomMark>,
        val entryDates: Set<String> = emptySet()
    )

    data class MedicationDataResult(val entries: List<MedicationEntry>, val records: Map<Long, MedicationRecord>)

    fun oieForDay(dateStr: String, station: OieStation): List<OieMeasurement> =
        (oieCache[station to dateStr.take(7)] ?: emptyList()).filter { it.measured.startsWith(dateStr) }

    suspend fun loadOieForMonth(shown: ShownMonth): List<OieMeasurement> {
        oieCache[shown.oieKey]?.let { return it }
        val fetched = fallbackOnError(null, "Month pollen data") {
            oieRepo.getOieDataForMonth(shown.month.year, shown.month.monthValue, shown.station)
        } ?: return emptyList()
        oieCache[shown.oieKey] = fetched
        return fetched
    }

    suspend fun loadSymptomMarksForMonth(shown: ShownMonth): SymptomMarksResult {
        val monthStart = shown.start
        val monthEnd   = shown.end
        val targetUid  = shown.targetUid
        val symptomIds = monitoredSymptomIds()
        return if (symptomIds.isNotEmpty()) {
            val specificIds = symptomIds.filter { it > 0 }
            val plainMarks = if (MARKED_DAY_SYMPTOM_ID in symptomIds) {
                fallbackOnError(emptyList(), "Month day marks") { dayMarks.getSymptomMarksInRange(monthStart, monthEnd, targetUid) }
            } else emptyList()

            val deEntries = if (specificIds.isNotEmpty()) {
                fallbackOnError(emptyList(), "Month diary entries with the monitored symptoms") { diaryEntries.getEntriesWithSymptomsInRange(specificIds, monthStart, monthEnd, targetUid) }
            } else emptyList()

            val entryMarks = deEntries.map { entry ->
                SymptomMark(id = entry.id, date = entry.date, notes = entry.notes, createdAt = entry.createdAt, targetUid = entry.targetUid, stationId = entry.stationId)
            }
            val entryDates = entryMarks.map { it.date }.toSet()
            SymptomMarksResult(
                dates = plainMarks.map { it.date }.toSet() + entryDates,
                marks = entryMarks + plainMarks.filter { it.date !in entryDates },
                entryDates = entryDates
            )
        } else {
            val rawSymptomMarks = fallbackOnError(emptyList(), "Month day marks") { dayMarks.getSymptomMarksInRange(monthStart, monthEnd, targetUid) }
            SymptomMarksResult(dates = rawSymptomMarks.map { it.date }.toSet(), marks = rawSymptomMarks)
        }
    }

    suspend fun loadSymptomIconsByDate(shown: ShownMonth): Map<String, List<String>> =
        fallbackOnError(emptyMap(), "Month symptom icons") {
            val entriesById = diaryEntries.getEntriesInRange(shown.start, shown.end, shown.targetUid).associateBy { it.id }
            val symptomsById = symptomCatalog.getAllSymptomsOnce().associateBy { it.id }
            diaryEntries.getDiarySymptomsInRange(shown.start, shown.end, shown.targetUid)
                .mapNotNull { symptom ->
                    val date = entriesById[symptom.diaryEntryId]?.date ?: return@mapNotNull null
                    val icon = symptomsById[symptom.symptomId]?.icon ?: return@mapNotNull null
                    date to icon
                }
                .groupBy({ it.first }, { it.second })
                .mapValues { (_, icons) -> icons.distinct() }
        }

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
        oieData:         List<OieMeasurement>,
        datesWithEntries:   Set<String>,
        quickMarksByDate:   Map<String, List<String>> = emptyMap(),
        symptomIconsByDate:  Map<String, List<String>> = emptyMap(),
        medicationEntries:  List<MedicationEntry>     = emptyList(),
        medicationRecords:  Map<Long, MedicationRecord> = emptyMap()
    ): List<CalendarDay> {
        val todayStr = today()

        val isoDayOfWeek = shown.month.atDay(1).dayOfWeek.value
        val startOffset = (isoDayOfWeek - 1) % 7
        val daysInMonth = shown.month.lengthOfMonth()

        val maxOieSeverityByDate = oieData
            .groupBy { it.measured.take(10) }
            .mapValues { (_, readings) ->
                val dominantReading = readings.maxByOrNull { it.value.toFloatOrNull() ?: 0f }
                val maxVal = dominantReading?.value?.toFloatOrNull() ?: 0f
                val ind = dominantReading?.let { OieIndicator.fromId(it.indicator) }
                OieSeverity.fromMeasured(maxVal.toString(), ind)
            }

        val cells = mutableListOf<CalendarDay>()

        repeat(startOffset) { cells += CalendarDay(isPadding = true) }

        for (day in 1..daysInMonth) {
            val dateStr = shown.month.atDay(day).toString()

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
                oieMaxSeverity  = maxOieSeverityByDate[dateStr] ?: OieSeverity.NONE,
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
