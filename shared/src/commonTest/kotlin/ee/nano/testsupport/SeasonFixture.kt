package ee.nano.testsupport

import ee.nano.domain.enum.AllergenCategory
import ee.nano.domain.enum.MedicationCategory
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.enum.TimeSlot
import ee.nano.domain.model.AllergenEntry
import ee.nano.domain.model.DiaryEntry
import ee.nano.domain.model.DiarySymptom
import ee.nano.domain.model.EffectivenessEvidence
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.QuickMark
import ee.nano.domain.model.Result
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.IEffectivenessEvidenceRepository
import ee.nano.domain.repository.IPollenRepository
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

const val SEASON_START_DATE = "2026-05-16"
const val SEASON_END_DATE = "2026-08-13"

const val SECOND_PERSON_UID = "child-uid-1"

data class SeasonFixture(
    val pollen: List<PollenMeasurement>,
    val evidence: EffectivenessEvidence,
    val allergens: List<AllergenEntry>,
    val quickMarks: List<QuickMark> = emptyList(),
    val medicationPeriods: List<MedicationPeriodDisplay> = emptyList()
) {
    fun materialize() = copy(
        pollen = pollen.map { it.copy() },
        evidence = materializeEvidence(),
        allergens = allergens.map { it.copy() },
        quickMarks = quickMarks.map { it.copy() }
    )

    fun materializeEvidence() = evidence.copy(
        diaryEntries = evidence.diaryEntries.map { it.copy() },
        symptomMarks = evidence.symptomMarks.map { it.copy() },
        diarySymptoms = evidence.diarySymptoms.map { it.copy() },
        medicationEntries = evidence.medicationEntries.map { it.copy() },
        symptomRecords = evidence.symptomRecords.map { it.copy() },
        medicationRecords = evidence.medicationRecords.map { it.copy() }
    )

    companion object {
        fun dates(): List<String> =
            (0L until 90L).map { LocalDate.parse(SEASON_START_DATE).plus(it.toInt(), DateTimeUnit.DAY).toString() }

        fun create(stationId: Int = PollenStation.DEFAULT.id): SeasonFixture {
            val dates = dates()
            val pollen = dates.flatMapIndexed { dayIndex, date ->
                PollenIndicator.entries.mapIndexed { indicatorIndex, indicator ->
                    PollenMeasurement(
                        id = dayIndex * 10 + indicatorIndex,
                        measured = "${date}T10:00:00Z",
                        value = ((dayIndex + indicatorIndex) % 80 + 1).toString(),
                        station = PollenStation.DEFAULT.id,
                        indicator = indicator.id
                    )
                }
            }
            val entries = dates.mapIndexed { index, date ->
                DiaryEntry(
                    id = index.toLong() + 1,
                    date = date,
                    overallSeverity = if (index % 3 == 0) 5 else 0,
                    createdAt = index.toLong(),
                    stationId = stationId
                )
            }
            val symptomRecords = listOf(
                SymptomRecord(id = 1, nameEt = "Aevastamine", icon = ""),
                SymptomRecord(id = 2, nameEt = "Vesine nina", icon = "")
            )
            val diarySymptoms = entries.filterIndexed { index, _ -> index % 4 == 0 }
                .flatMap { entry ->
                    listOf(
                        DiarySymptom(entry.id, symptomRecords[0].id, 3),
                        DiarySymptom(entry.id, symptomRecords[1].id, 2)
                    )
                }
            val allergens = entries.flatMapIndexed { index, entry ->
                listOf(
                    AllergenEntry(
                        id = index.toLong() * 3 + 1,
                        diaryEntryId = entry.id,
                        name = "Dust",
                        category = AllergenCategory.DUST,
                        severity = 3
                    ),
                    AllergenEntry(
                        id = index.toLong() * 3 + 2,
                        diaryEntryId = entry.id,
                        name = "Animal",
                        category = AllergenCategory.ANIMAL,
                        severity = 2
                    ),
                    AllergenEntry(
                        id = index.toLong() * 3 + 3,
                        diaryEntryId = entry.id,
                        name = "Chemical",
                        category = AllergenCategory.CHEMICAL,
                        severity = 1
                    )
                )
            }
            val medicationRecord = MedicationRecord(id = 1, name = "Test medication", createdAt = 0)
            val medicationEntry = MedicationEntry(
                id = 1,
                medicationId = medicationRecord.id,
                startDate = SEASON_START_DATE,
                endDate = SEASON_END_DATE,
                createdAt = 0,
                reminderType = ReminderType.DAYS,
                reminderIntervalDays = 2
            )

            return SeasonFixture(
                pollen = pollen,
                evidence = EffectivenessEvidence(
                    diaryEntries = entries,
                    symptomMarks = dates.filterIndexed { index, _ -> index % 5 == 0 }
                        .mapIndexed { index, date ->
                            SymptomMark(
                                index.toLong() + 1,
                                date,
                                createdAt = index.toLong(),
                                stationId = stationId
                            )
                        },
                    diarySymptoms = diarySymptoms,
                    medicationEntries = listOf(medicationEntry),
                    symptomRecords = symptomRecords,
                    medicationRecords = listOf(medicationRecord)
                ),
                allergens = allergens
            )
        }

        fun createRich(stationId: Int = PollenStation.DEFAULT.id): SeasonFixture {
            val base = create(stationId)
            val dates = dates()

            val quickMarks = dates.filterIndexed { index, _ -> index % 7 == 0 }
                .mapIndexed { index, date ->
                    QuickMark(
                        id = index.toLong() + 1,
                        date = date,
                        timeSlot = TimeSlot.MORNING,
                        hour = 9,
                        icon = "🤧",
                        createdAt = index.toLong(),
                        stationId = stationId
                    )
                }

            val secondPersonMarks = dates.filterIndexed { index, _ -> index % 11 == 0 }
                .mapIndexed { index, date ->
                    SymptomMark(
                        id = 1000L + index,
                        date = date,
                        createdAt = index.toLong(),
                        targetUid = SECOND_PERSON_UID,
                        stationId = stationId
                    )
                }

            val secondPersonQuickMarks = dates.filterIndexed { index, _ -> index % 13 == 0 }
                .mapIndexed { index, date ->
                    QuickMark(
                        id = 2000L + index,
                        date = date,
                        timeSlot = TimeSlot.EVENING,
                        hour = 20,
                        icon = "😷",
                        createdAt = index.toLong(),
                        targetUid = SECOND_PERSON_UID,
                        stationId = stationId
                    )
                }

            val scheduledRecord = MedicationRecord(id = 2, name = "Scheduled medication", createdAt = 0)
            val scheduledEntry = MedicationEntry(
                id = 2,
                medicationId = scheduledRecord.id,
                startDate = SEASON_START_DATE,
                endDate = SEASON_END_DATE,
                createdAt = 0,
                reminderType = ReminderType.DAYS,
                reminderIntervalDays = 3
            )

            val periods = listOf(
                MedicationPeriodDisplay(
                    medicationName = "Test medication",
                    category = MedicationCategory.ANTIHISTAMINE,
                    startDate = SEASON_START_DATE,
                    endDate = SEASON_END_DATE,
                    status = MedicationStatus.ACTIVE,
                    reminderType = ReminderType.DAYS,
                    reminderIntervalDays = 2,
                    isCustom = false
                ),
                MedicationPeriodDisplay(
                    medicationName = "Scheduled medication",
                    category = MedicationCategory.ANTIHISTAMINE,
                    startDate = SEASON_START_DATE,
                    endDate = SEASON_END_DATE,
                    status = MedicationStatus.ACTIVE,
                    reminderType = ReminderType.DAYS,
                    reminderIntervalDays = 3,
                    isCustom = false
                )
            )

            return base.copy(
                evidence = base.evidence.copy(
                    symptomMarks = base.evidence.symptomMarks + secondPersonMarks,
                    medicationEntries = base.evidence.medicationEntries + scheduledEntry,
                    medicationRecords = base.evidence.medicationRecords + scheduledRecord
                ),
                quickMarks = quickMarks + secondPersonQuickMarks,
                medicationPeriods = periods
            )
        }

        fun createMixed(
            stationIds: List<Int> = listOf(
                PollenStation.TALLINN.id,
                PollenStation.TARTU.id,
                PollenStation.PARNU.id
            )
        ): SeasonFixture {
            require(stationIds.isNotEmpty()) { "createMixed needs at least one station" }
            val base = createRich(stationIds.first())
            val indexByDate = dates().withIndex().associate { (index, date) -> date to index }
            fun stationFor(date: String, kind: Int): Int =
                stationIds[((indexByDate[date] ?: 0) + kind) % stationIds.size]

            return base.copy(
                evidence = base.evidence.copy(
                    diaryEntries = base.evidence.diaryEntries.map { it.copy(stationId = stationFor(it.date, 0)) },
                    symptomMarks = base.evidence.symptomMarks.map { it.copy(stationId = stationFor(it.date, 1)) }
                ),
                quickMarks = base.quickMarks.map { it.copy(stationId = stationFor(it.date, 2)) }
            )
        }
    }

    fun recordStationIds(): Set<Int> = stationIdsByKind().values.flatten().toSet()

    fun stationIdsByKind(monthPrefix: String? = null): Map<String, Set<Int>> {
        fun inMonth(date: String) = monthPrefix == null || date.startsWith(monthPrefix)
        return mapOf(
            "owner diary entries" to evidence.diaryEntries.filter { it.targetUid == null && inMonth(it.date) },
            "owner day marks" to evidence.symptomMarks.filter { it.targetUid == null && inMonth(it.date) },
            "owner quick marks" to quickMarks.filter { it.targetUid == null && inMonth(it.date) },
            "child day marks" to evidence.symptomMarks.filter { it.targetUid == SECOND_PERSON_UID && inMonth(it.date) },
            "child quick marks" to quickMarks.filter { it.targetUid == SECOND_PERSON_UID && inMonth(it.date) }
        ).mapValues { (_, records) ->
            records.map {
                when (it) {
                    is ee.nano.domain.model.DiaryEntry -> it.stationId
                    is ee.nano.domain.model.SymptomMark -> it.stationId
                    is ee.nano.domain.model.QuickMark -> it.stationId
                    else -> error("unexpected record type")
                }
            }.toSet()
        }
    }
}

class FixedPollenRepository(private val fixture: SeasonFixture) : IPollenRepository {
    override suspend fun getPollenData(range: String, station: PollenStation) = fixture.pollen.map { it.copy() }
    override suspend fun getPollenDataCustom(indicators: String, range: String, station: PollenStation) =
        getPollenData(range, station)
    override suspend fun getPollenDataForMonth(year: Int, month: Int, station: PollenStation) =
        getPollenData("", station)
}

class FixedEvidenceRepository(private val fixture: SeasonFixture) : IEffectivenessEvidenceRepository {
    override suspend fun getEvidenceInRange(startDate: String, endDate: String, target: PersonTarget) =
        Result.Success(fixture.materializeEvidence())
}
