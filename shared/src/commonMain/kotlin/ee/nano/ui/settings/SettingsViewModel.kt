package ee.nano.ui.settings

import ee.nano.domain.model.Nickname
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.domain.model.ChildLinkPreview
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.enum.StudyVariant
import ee.nano.domain.repository.IStudyVariantRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.DependentsData
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.LinkedParentsData
import ee.nano.domain.sync.RelationCommands
import ee.nano.domain.sync.RelationsState
import ee.nano.domain.sync.SyncAuthState
import ee.nano.sync.PairingController
import ee.nano.sync.leaveIfActive
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.SharingCommand
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val profiles: IUserProfileRepository,
    private val contextRepo: ISelectedContextRepository,
    private val syncAuth: SyncAuthState,
    private val linkedChildrenData: LinkedChildrenData,
    private val linkedParentsData: LinkedParentsData,
    private val dependentsData: DependentsData,
    private val relationsState: RelationsState,
    private val relationCommands: RelationCommands,
    private val accountCommands: AccountCommands,
    private val studyVariants: IStudyVariantRepository,
) : ViewModel() {

    private val pairing = PairingController(viewModelScope, relationCommands) { uid ->
        contextRepo.leaveIfActive(PersonTarget.LinkedChild(uid))
    }

    private val _deletingDependentIds = MutableStateFlow<Set<String>>(emptySet())

    val deletingDependentIds: StateFlow<Set<String>> = _deletingDependentIds.asStateFlow()

    private val stateSources: List<StateFlow<*>> = listOf(
        profiles.profileFlow, syncAuth.isAvailable, syncAuth.lastError,
        relationsState.roleChangeRequests, relationsState.accountDeletionRequests,
        pairing.pairingCode, pairing.pairingStatus,
        linkedChildrenData.linkedChildren, linkedParentsData.linkedParentsList, dependentsData.dependents, _deletingDependentIds,
        linkedChildrenData.childrenDiaryEntries, linkedChildrenData.childrenSymptomMarks,
        linkedChildrenData.childrenQuickMarks, linkedChildrenData.childrenMedicationEntries,
        studyVariants.variant,
    )

    private fun stateNow() = SettingsScreenState(
        profile = profiles.profileFlow.value,
        isFirebaseAvailable = syncAuth.isAvailable.value,
        lastError = syncAuth.lastError.value,
        roleChangeRequests = relationsState.roleChangeRequests.value,
        accountDeletionRequests = relationsState.accountDeletionRequests.value,
        pairingCode = pairing.pairingCode.value,
        pairingStatus = pairing.pairingStatus.value,
        linkedChildren = linkedChildrenData.linkedChildren.value,
        linkedParents = linkedParentsData.linkedParentsList.value,
        dependents = dependentsData.dependents.value,
        deletingDependentIds = _deletingDependentIds.value,
        childrenWithData = childrenWithData(),
        studyVariant = studyVariants.variant.value,
    )

    private fun childrenWithData(): Set<String> = listOf(
        linkedChildrenData.childrenDiaryEntries.value, linkedChildrenData.childrenSymptomMarks.value,
        linkedChildrenData.childrenQuickMarks.value, linkedChildrenData.childrenMedicationEntries.value,
    ).flatMap { byChild -> byChild.filterValues { it.isNotEmpty() }.keys }.toSet()

    private val _uiState = MutableStateFlow(stateNow())

    val uiState: StateFlow<SettingsScreenState> = _uiState.asStateFlow()

    fun refreshUiState(): StateFlow<SettingsScreenState> {
        _uiState.value = stateNow()
        return uiState
    }

    fun onEvent(event: SettingsEvent) {
        if (event.changesAccount && accountCommands.accountDeletionRunning.value) return
        when (event) {
            is SettingsEvent.ApproveRoleChange -> relationCommands.approveRoleChange(event.childUid)
            is SettingsEvent.DenyRoleChange -> relationCommands.denyRoleChange(event.childUid)
            is SettingsEvent.ApproveAccountDeletion -> relationCommands.approveAccountDeletion(event.childUid)
            is SettingsEvent.DenyAccountDeletion -> relationCommands.denyAccountDeletion(event.childUid)
            SettingsEvent.GeneratePairingCode -> pairing.generatePairingCode()
            is SettingsEvent.UnlinkChild -> pairing.unlinkChild(event.uid)
            is SettingsEvent.CreateDependent -> createDependent(event.nickname, event.avatar)
            is SettingsEvent.UpdateDependent -> updateDependent(event.id, event.nickname, event.avatar)
            is SettingsEvent.DeleteDependent -> deleteDependent(event.id)
            SettingsEvent.ClearLastError -> syncAuth.clearLastError()
            SettingsEvent.EditProfile, is SettingsEvent.StartViewChanged, is SettingsEvent.DiaryTabChanged, is SettingsEvent.ThemeModeChanged,
            is SettingsEvent.LanguageChanged, is SettingsEvent.StudyVariantChanged -> Unit
        }
    }

    fun setStudyVariant(variant: StudyVariant): Unit = studyVariants.setVariant(variant)

    val childLinkCalls = ChildLinkCalls(preview = ::previewChildLinkByCode, linkAndWait = ::linkChildByCodeAndWait)

    suspend fun previewChildLinkByCode(code: String): ChildLinkPreview? =
        if (accountCommands.accountDeletionRunning.value) null else pairing.previewChildLinkByCode(code)

    suspend fun linkChildByCodeAndWait(code: String, allowExistingUpdate: Boolean = false): LinkedChild? =
        if (accountCommands.accountDeletionRunning.value) null else pairing.linkChildByCodeAndWait(code, allowExistingUpdate)

    fun createDependent(nickname: String, avatar: String) {
        val parentUid = syncAuth.currentUid.value ?: return
        val name = Nickname.normalize(nickname) ?: return
        accountCommands.createDependent(parentUid, name, avatar)
    }

    fun updateDependent(id: String, nickname: String, avatar: String) {
        val parentUid = syncAuth.currentUid.value ?: return
        val name = Nickname.normalize(nickname) ?: return
        accountCommands.updateDependent(parentUid, id, name, avatar)
    }

    fun deleteDependent(id: String) {
        val parentUid = syncAuth.currentUid.value ?: return
        if (id in _deletingDependentIds.getAndUpdate { it + id }) return
        viewModelScope.launch {
            var deleted = false
            try {
                deleted = accountCommands.deleteDependent(parentUid, id)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(SETTINGS_LOG_TAG, "deleteDependent failed", e)
            } finally {
                if (deleted) contextRepo.leaveIfActive(PersonTarget.ManagedDependent(id))
                _deletingDependentIds.update { it - id }
            }
        }
    }

    init {
        viewModelScope.launch {
            linkedParentsData.linkedParentsList.collect { parents -> pairing.onLinkedParents(parents) }
        }
        viewModelScope.launch {
            syncAuth.currentUid.drop(1).distinctUntilChanged().collect { pairing.reset() }
        }
        viewModelScope.launch {
            SharingStarted.WhileSubscribed(5_000).command(_uiState.subscriptionCount)
                .distinctUntilChanged()
                .collectLatest { command ->
                    if (command == SharingCommand.START) {
                        combine(stateSources) { stateNow() }.collect { _uiState.value = it }
                    }
                }
        }
    }
}

private const val SETTINGS_LOG_TAG = "SettingsViewModel"
