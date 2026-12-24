package ee.nano.domain.usecase

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationLayer
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PersonCourses
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.medicationPeriodsOf
import ee.nano.domain.model.mergeMedicationLayers
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.util.AppLog
import ee.nano.util.DateUtils
import ee.nano.util.IClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map

class ObservePersonCoursesUseCase(
    private val medications: IMedicationRepository,
    private val contextRepo: ISelectedContextRepository,
    private val ownRemoteData: OwnRemoteData,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    private val clock: IClock
) {

    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(): Flow<PersonCourses> =
        contextRepo.selectedContext.map { it.activePerson }.distinctUntilChanged().flatMapLatest(::coursesOf)

    private fun coursesOf(person: PersonTarget): Flow<PersonCourses> {
        val targetUid = when (person) {
            PersonTarget.Self -> null
            is PersonTarget.LinkedChild -> person.uid
            is PersonTarget.ManagedDependent -> person.id
        }
        return combine(
            medications.observeMedicationEntries(targetUid),
            medications.getAllMedications(targetUid),
            syncedEntries(person),
            syncedRecords(person)
        ) { entries, records, syncedEntries, syncedRecords ->
            val merged = mergeMedicationLayers(MedicationLayer(entries, records), MedicationLayer(syncedEntries, syncedRecords))
            val periods = medicationPeriodsOf(merged.entries, merged.records.associateBy { it.id }, DateUtils.today(clock))
            PersonCourses(person, periods.sortedByDescending { it.startDate })
        }.catch { e -> AppLog.w("PersonCourses", "Medication courses for the chooser failed to load", e) }
    }

    private fun syncedEntries(person: PersonTarget): Flow<List<MedicationEntry>> = when (person) {
        PersonTarget.Self -> ownRemoteData.remoteOwnMedicationEntries
        is PersonTarget.LinkedChild -> linkedChildrenData.childrenMedicationEntries.map { it[person.uid].orEmpty() }
        is PersonTarget.ManagedDependent -> dependentsData.dependentMedicationEntries.map { it[person.id].orEmpty() }
    }

    private fun syncedRecords(person: PersonTarget): Flow<List<MedicationRecord>> = when (person) {
        PersonTarget.Self -> ownRemoteData.remoteOwnMedicationRecords
        is PersonTarget.LinkedChild -> linkedChildrenData.childrenMedicationRecords.map { it[person.uid].orEmpty() }
        is PersonTarget.ManagedDependent -> dependentsData.dependentMedicationRecords.map { it[person.id].orEmpty() }
    }
}
