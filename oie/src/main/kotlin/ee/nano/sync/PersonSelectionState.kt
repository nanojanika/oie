package ee.nano.sync

import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_CHILD
import ee.nano.domain.repository.IPersonCacheRepository.Companion.TYPE_DEPENDENT
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.SyncAuthState
import ee.nano.util.AppLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal class PersonSelectionState(
    private val contextRepo: ISelectedContextRepository,
    private val personCache: IPersonCacheRepository,
    private val syncAuth: SyncAuthState,
    private val linkedChildrenData: LinkedChildrenData,
    private val dependentsData: DependentsData,
    private val reloadForecastOverlays: () -> Unit
) {

    private val _selectedContext = MutableStateFlow(contextRepo.selectedContext.value)
    val selectedContext: StateFlow<SelectedAppContext> = _selectedContext.asStateFlow()

    fun mirror(context: SelectedAppContext) {
        if (_selectedContext.value != context) {
            _selectedContext.value = context
        }
    }

    private val _selectedChildUids = MutableStateFlow(filtersFor(contextRepo.selectedContext.value.activePerson).first)
    val selectedChildUids: StateFlow<Set<String>> = _selectedChildUids.asStateFlow()

    private val _selectedDependentIds = MutableStateFlow(filtersFor(contextRepo.selectedContext.value.activePerson).second)
    val selectedDependentIds: StateFlow<Set<String>> = _selectedDependentIds.asStateFlow()

    private val _showOwnData = MutableStateFlow(filtersFor(contextRepo.selectedContext.value.activePerson).third)
    val showOwnData: StateFlow<Boolean> = _showOwnData.asStateFlow()

    fun toggleOwnData() {
        if (_selectedContext.value.activePerson == PersonTarget.Self) {
            _showOwnData.value = true
        } else {
            setActivePerson(PersonTarget.Self)
        }
    }

    fun toggleChildSelection(uid: String) {
        if (_selectedContext.value.activePerson == PersonTarget.LinkedChild(uid)) {
            setActivePerson(PersonTarget.Self)
        } else {
            setActivePerson(PersonTarget.LinkedChild(uid))
        }
    }

    fun selectAllChildren() {
        _selectedChildUids.value = linkedChildrenData.linkedChildren.value.map { it.uid }.toSet()
    }

    fun deselectAllChildren() {
        _selectedChildUids.value = emptySet()
    }

    fun toggleDependentSelection(id: String) {
        if (_selectedContext.value.activePerson == PersonTarget.ManagedDependent(id)) {
            setActivePerson(PersonTarget.Self)
        } else {
            setActivePerson(PersonTarget.ManagedDependent(id))
        }
    }

    fun setActivePerson(target: PersonTarget) {
        applyFilters(target)
        contextRepo.transformContext { it.copy(activePerson = target) }
        reloadForecastOverlays()
    }

    private fun filtersFor(target: PersonTarget): Triple<Set<String>, Set<String>, Boolean> = when (target) {
        PersonTarget.Self -> Triple(emptySet(), emptySet(), true)
        is PersonTarget.LinkedChild -> Triple(setOf(target.uid), emptySet(), false)
        is PersonTarget.ManagedDependent -> Triple(emptySet(), setOf(target.id), false)
    }

    private fun applyFilters(target: PersonTarget) {
        val (children, dependents, own) = filtersFor(target)
        _selectedChildUids.value = children
        _selectedDependentIds.value = dependents
        _showOwnData.value = own
    }

    fun selectExclusivePerson(uid: String?) {
        val currentUidVal = syncAuth.currentUid.value
        AppLog.d(SYNC_VIEW_MODEL_LOG_TAG) { "selectExclusivePerson: targetUid=$uid, currentUid=$currentUidVal" }

        if (uid.isNullOrBlank() || (currentUidVal != null && uid == currentUidVal)) {
            AppLog.d(SYNC_VIEW_MODEL_LOG_TAG) { "Selecting Self" }
            setActivePerson(PersonTarget.Self)
            return
        }

        if (linkedChildrenData.linkedChildren.value.any { it.uid == uid }) {
            setActivePerson(PersonTarget.LinkedChild(uid))
            return
        }
        if (dependentsData.dependents.value.any { it.id == uid }) {
            setActivePerson(PersonTarget.ManagedDependent(uid))
            return
        }

        val cachedType = personCache.getPersonType(uid)
        if (cachedType == TYPE_CHILD) {
            setActivePerson(PersonTarget.LinkedChild(uid))
            return
        }
        if (cachedType == TYPE_DEPENDENT) {
            setActivePerson(PersonTarget.ManagedDependent(uid))
            return
        }

        setActivePerson(PersonTarget.LinkedChild(uid))
    }

    fun deselectDependent(id: String) {
        _selectedDependentIds.update { it - id }
    }

    fun leaveIfActive(target: PersonTarget) {
        if (_selectedContext.value.activePerson == target) {
            setActivePerson(PersonTarget.Self)
        }
    }

    class Snapshot(val selectedChildUids: Set<String>, val selectedDependentIds: Set<String>, val showOwnData: Boolean)

    fun snapshot() = Snapshot(_selectedChildUids.value, _selectedDependentIds.value, _showOwnData.value)

    fun reset() {
        _selectedChildUids.value = emptySet()
        _selectedDependentIds.value = emptySet()
        _showOwnData.value = true
    }

    fun restore(snapshot: Snapshot) {
        _selectedChildUids.value = snapshot.selectedChildUids
        _selectedDependentIds.value = snapshot.selectedDependentIds
        _showOwnData.value = snapshot.showOwnData
    }
}

internal fun PersonTarget.toSavedKey(): String = when (this) {
    PersonTarget.Self -> SAVED_SELF
    is PersonTarget.LinkedChild -> SAVED_CHILD_PREFIX + uid
    is PersonTarget.ManagedDependent -> SAVED_DEPENDENT_PREFIX + id
}

internal fun personTargetFromSavedKey(key: String?): PersonTarget? = when {
    key == null -> null
    key == SAVED_SELF -> PersonTarget.Self
    key.startsWith(SAVED_CHILD_PREFIX) -> key.removePrefix(SAVED_CHILD_PREFIX).takeIf { it.isNotBlank() }?.let { PersonTarget.LinkedChild(it) }
    key.startsWith(SAVED_DEPENDENT_PREFIX) -> key.removePrefix(SAVED_DEPENDENT_PREFIX).takeIf { it.isNotBlank() }?.let { PersonTarget.ManagedDependent(it) }
    else -> null
}

private const val SAVED_SELF = "self"
private const val SAVED_CHILD_PREFIX = "child:"
private const val SAVED_DEPENDENT_PREFIX = "dependent:"
