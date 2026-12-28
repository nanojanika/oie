package ee.nano.ui.settings

import ee.nano.domain.model.Nickname
import ee.nano.domain.sync.RelationCommandErrors
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.LinkedParentsData
import ee.nano.domain.sync.ListenerSettlement
import ee.nano.domain.sync.OwnRemoteData
import ee.nano.domain.sync.RelationCommands
import ee.nano.domain.sync.RelationsState
import ee.nano.domain.sync.SyncAuthState
import ee.nano.sync.AccountDeletionController
import ee.nano.sync.AccountDeletionReadiness
import ee.nano.sync.OwnDataState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingCommand
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.WhileSubscribed
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile
import kotlin.time.Duration.Companion.seconds

class ProfileEditorViewModel(
    private val profiles: IUserProfileRepository,
    contextRepo: ISelectedContextRepository,
    private val syncAuth: SyncAuthState,
    private val ownRemoteData: OwnRemoteData,
    private val linkedParentsData: LinkedParentsData,
    private val listenerSettlement: ListenerSettlement,
    private val relationsState: RelationsState,
    private val relationCommands: RelationCommands,
    private val accountCommands: AccountCommands,
) : ViewModel() {

    private val accountDeletion = AccountDeletionController(
        viewModelScope,
        accountCommands,
        profiles,
        linkedParentsData,
        ::hasOwnRemoteDataNow,
        ::ownDataStateNow,
        contextRepo
    )

    private val deletion = MutableStateFlow(DeletionPhase.IDLE)

    @Volatile private var profileWhileDeleting: UserProfile? = null

    @Volatile private var profileWhileOthersDelete: UserProfile? = null

    private val ownDataLists: List<StateFlow<List<*>>> = listOf(
        ownRemoteData.remoteOwnSymptomMarks,
        ownRemoteData.remoteOwnDiaryEntries,
        ownRemoteData.remoteOwnMedicationEntries,
        ownRemoteData.remoteOwnMedicationRecords,
        ownRemoteData.remoteOwnMedicationTakenLogs,
    )

    private val stateSources: List<StateFlow<*>> = listOf(
        profiles.profileFlow, relationsState.roleChangePending, accountDeletion.accountDeletionInProgress, deletion,
        accountCommands.accountDeletionRunning,
        syncAuth.currentUid, linkedParentsData.hasLinkedParents, linkedParentsData.linkedParentsLoaded,
        linkedParentsData.linkedParentsSettled, listenerSettlement.settledListenerKeys, listenerSettlement.failedListenerKeys,
        syncAuth.lastError,
    ) + ownDataLists

    private fun ownDataStateNow(): OwnDataState = AccountDeletionReadiness(
        syncAuth.currentUid.value != null,
        linkedParentsData.linkedParentsSettled.value,
        linkedParentsData.linkedParentsLoaded.value,
        linkedParentsData.hasLinkedParents.value,
        listenerSettlement.settledListenerKeys.value,
        listenerSettlement.failedListenerKeys.value
    ).state

    private fun hasOwnRemoteDataNow(): Boolean =
        linkedParentsData.hasLinkedParents.value && ownDataLists.any { it.value.isNotEmpty() }

    private fun deletionRunningNow(): Boolean = ownDeletionRunning || accountCommands.accountDeletionRunning.value

    private val ownDeletionRunning: Boolean
        get() = accountDeletion.accountDeletionInProgress.value || deletion.value == DeletionPhase.RUNNING

    private fun stateNow() = ProfileEditorState(
        profile = profileWhileDeleting?.takeIf { deletion.value != DeletionPhase.IDLE }
            ?: profileWhileOthersDelete?.takeIf { accountCommands.accountDeletionRunning.value }
            ?: profiles.profileFlow.value,
        roleChangePending = relationsState.roleChangePending.value,
        hasLinkedParents = linkedParentsData.hasLinkedParents.value,
        linkedParentsLoaded = linkedParentsData.linkedParentsLoaded.value,
        hasOwnRemoteData = hasOwnRemoteDataNow(),
        ownDataState = ownDataStateNow(),
        accountDeletionInProgress = deletionRunningNow(),
        ownAccountDeletionInProgress = ownDeletionRunning,
        accountDeleted = deletion.value == DeletionPhase.DONE,
        requestError = syncAuth.lastError.value?.takeIf { it == RelationCommandErrors.REQUEST_FAILED },
    )

    private val _uiState = MutableStateFlow(stateNow())

    val uiState: StateFlow<ProfileEditorState> = _uiState.asStateFlow()

    fun refreshUiState(): StateFlow<ProfileEditorState> {
        _uiState.value = stateNow()
        return uiState
    }

    fun onEvent(event: ProfileEditorEvent) {
        when (event) {
            ProfileEditorEvent.RequestRoleChange -> if (!deletionRunningNow()) relationCommands.requestRoleChange()
            ProfileEditorEvent.RequestAccountDeletion -> if (!deletionRunningNow()) relationCommands.requestAccountDeletion()
            ProfileEditorEvent.ReloadOwnData -> accountCommands.reloadOwnData()
            is ProfileEditorEvent.Save -> saveProfile(event.profile)
            ProfileEditorEvent.DeleteAccount -> startDeletion()
            ProfileEditorEvent.DeletionSeen -> deletionSeen()
            ProfileEditorEvent.DismissRequestError -> syncAuth.clearLastError()
        }
    }

    private fun startDeletion() {
        if (accountCommands.accountDeletionRunning.value) return
        if (!deletion.compareAndSet(DeletionPhase.IDLE, DeletionPhase.RUNNING)) return
        profileWhileDeleting = profiles.profileFlow.value
        viewModelScope.launch {
            var deleted = false
            try {
                deleted = deleteAccount()
            } finally {
                deletion.value = if (deleted) DeletionPhase.DONE else DeletionPhase.IDLE
                if (!deleted) profileWhileDeleting = null
            }
        }
    }

    private fun deletionSeen() {
        if (deletion.compareAndSet(DeletionPhase.DONE, DeletionPhase.IDLE)) profileWhileDeleting = null
    }

    suspend fun deleteAccount(): Boolean = accountDeletion.deleteAccount()

    private fun saveProfile(profile: UserProfile) {
        if (deletionRunningNow() || deletion.value != DeletionPhase.IDLE) return
        val name = Nickname.normalize(profile.nickname) ?: return
        val stored = profiles.get()
        val role = if (profiles.isSetupComplete()) stored.role else profile.role
        profiles.save(
            profile.copy(
                nickname = name,
                role = role,
                isInactive = stored.isInactive,
                pendingDeletion = stored.pendingDeletion,
                firebaseUid = profile.firebaseUid ?: stored.firebaseUid
            )
        )
        accountCommands.uploadCurrentProfile()
    }

    init {
        viewModelScope.launch {
            accountCommands.accountDeletionRunning.collect { running ->
                profileWhileOthersDelete = if (running) profiles.profileFlow.value else null
            }
        }
        viewModelScope.launch {
            SharingStarted.WhileSubscribed(5.seconds).command(_uiState.subscriptionCount)
                .distinctUntilChanged()
                .collectLatest { command ->
                    if (command == SharingCommand.START) {
                        combine(stateSources) { stateNow() }.collect { _uiState.value = it }
                    }
                }
        }
    }
}

private enum class DeletionPhase { IDLE, RUNNING, DONE }
