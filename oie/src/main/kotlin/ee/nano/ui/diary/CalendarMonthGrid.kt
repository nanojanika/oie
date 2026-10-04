package ee.nano.ui.diary

import ee.nano.domain.enum.OieIndicator
import ee.nano.domain.enum.OieSeverity
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import java.time.LocalDate

internal class CalendarMonthGrid(
    private val session: CalendarSession,
    private val diaryEntries: IDiaryEntryRepository,
    private val symptomCatalog: ISymptomCatalogRepository,
    private val dayMarks: IDayMarkRepository,
    private val medications: IMedicationRepository,
    private val oieRepo: IOieRepository,
    private val monitoredSymptomIds: () -> Set<Long>,
    private val externalMedicationEntries: () -> List<MedicationEntry>,
    private val externalMedicationRecords: () -> List<MedicationRecord>
) {

    private val oieCache = mutableMapOf<String, List<OieMeasurement>>()

    data class SymptomMarksResult(
        val dates: Set<String>,
        val marks: List<SymptomMark>,
        val entryDates: Set<String> = emptySet()
    )

    data class MedicationDataResult(val entries: List<MedicationEntry>, val records: Map<Long, MedicationRecord>)

    fun oieForDay(dateStr: String): List<OieMeasurement> =
        (oieCache[dateStr.take(7)] ?: emptyList()).filter { it.measured.startsWith(dateStr) }

    suspend fun loadOieForMonth(cacheKey: String): List<OieMeasurement> {
        if (!oieCache.containsKey(cacheKey)) {
            oieCache[cacheKey] = try {
                oieRepo.getOieDataForMonth(session.currentYear, session.currentMonth)
            } catch (_: Exception) { emptyList() }
        }
        return oieCache[cacheKey] ?: emptyList()
    }

    suspend fun loadSymptomMarksForMonth(cacheKey: String): SymptomMarksResult {
        val monthStart = "$cacheKey-01"
        val monthEnd   = "$cacheKey-31"
        val symptomIds = monitoredSymptomIds()
        return if (symptomIds.isNotEmpty()) {
            val specificIds = symptomIds.filter { it > 0 }
            val plainMarks = if (-1L in symptomIds) {
                try { dayMarks.getSymptomMarksInRange(monthStart, monthEnd, session.activeTargetUid) } catch (_: Exception) { emptyList() }
            } else emptyList()

            val deEntries = if (specificIds.isNotEmpty()) {
                try { diaryEntries.getEntriesWithSymptomsInRange(specificIds, monthStart, monthEnd, session.activeTargetUid) } catch (_: Exception) { emptyList() }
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
            val rawSymptomMarks = try { dayMarks.getSymptomMarksInRange(monthStart, monthEnd, session.activeTargetUid) } catch (_: Exception) { emptyList() }
            SymptomMarksResult(dates = rawSymptomMarks.map { it.date }.toSet(), marks = rawSymptomMarks)
        }
    }

    suspend fun loadSymptomIconsByDate(cacheKey: String): Map<String, List<String>> {
        val monthStart = "$cacheKey-01"
        val monthEnd   = "$cacheKey-31"
        return try {
            val entriesById = diaryEntries.getEntriesInRange(monthStart, monthEnd, session.activeTargetUid).associateBy { it.id }
            val symptomsById = symptomCatalog.getAllSymptomsOnce().associateBy { it.id }
            diaryEntries.getDiarySymptomsInRange(monthStart, monthEnd, session.activeTargetUid)
                .mapNotNull { symptom ->
                    val date = entriesById[symptom.diaryEntryId]?.date ?: return@mapNotNull null
                    val icon = symptomsById[symptom.symptomId]?.icon ?: return@mapNotNull null
                    date to icon
                }
                .groupBy({ it.first }, { it.second })
                .mapValues { (_, icons) -> icons.distinct() }
        } catch (_: Exception) { emptyMap() }
    }

    suspend fun loadMedicationDataForMonth(cacheKey: String): MedicationDataResult {
        val monthStart = "$cacheKey-01"
        val monthEnd   = "$cacheKey-31"

        val entries = try {
            val local = if (session.activeTargetUid != null) {
                medications.getMedicationEntriesForMonthTarget(monthStart, monthEnd, session.activeTargetUid!!)
            } else {
                medications.getMedicationEntriesForMonthOwn(monthStart, monthEnd)
            }
            val external = externalMedicationEntries().filter { entry ->
                entry.startDate <= monthEnd && (entry.endDate == null || entry.endDate >= monthStart)
            }
            (local + external).distinctBy { it.id }
        } catch (_: Exception) { emptyList() }

        val records = try {
            val local = medications.getAllMedicationsOnce(session.activeTargetUid).associateBy { it.id }
            val external = externalMedicationRecords().associateBy { it.id }
            local + external
        } catch (_: Exception) { emptyMap() }

        return MedicationDataResult(entries, records)
    }

    fun buildCalendarDays(
        oieData:         List<OieMeasurement>,
        datesWithEntries:   Set<String>,
        quickMarksByDate:   Map<String, List<String>> = emptyMap(),
        symptomIconsByDate:  Map<String, List<String>> = emptyMap(),
        medicationEntries:  List<MedicationEntry>     = emptyList(),
        medicationRecords:  Map<Long, MedicationRecord> = emptyMap()
    ): List<CalendarDay> {
        val todayStr = LocalDate.now().toString()
        val currentYear = session.currentYear
        val currentMonth = session.currentMonth

        val firstOfMonth = LocalDate.of(currentYear, currentMonth, 1)
        val isoDayOfWeek = firstOfMonth.dayOfWeek.value
        val startOffset = (isoDayOfWeek - 1) % 7
        val daysInMonth = firstOfMonth.lengthOfMonth()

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
            val dateStr = "$currentYear-" +
                          "${currentMonth.toString().padStart(2,'0')}-" +
                          "${day.toString().padStart(2,'0')}"

            val activeMeds = medicationEntries
                .filter { it.isActiveOnDate(dateStr) }
                .mapNotNull { entry ->
                    val record = medicationRecords[entry.medicationId] ?: return@mapNotNull null
                    MedicationDayInfo(
                        entryId  = entry.id,
                        category = record.category,
                        status   = entry.status,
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
