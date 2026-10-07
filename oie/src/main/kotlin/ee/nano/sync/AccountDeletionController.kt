package ee.nano.sync

import ee.nano.domain.enum.DateRangePreset
import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.LinkedParentsData
import ee.nano.util.AppLog
import ee.nano.util.DateUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class ResettableState(val snapshot: () -> (() -> Unit), val reset: () -> Unit)

internal class AccountDeletionController(
    private val scope: CoroutineScope,
    private val accountCommands: AccountCommands,
    private val profileStore: IUserProfileRepository,
    private val linkedParentsData: LinkedParentsData,
    private val hasOwnRemoteData: () -> Boolean,
    private val ownDataState: () -> OwnDataState,
    private val contextRepo: ISelectedContextRepository,
    private val selection: PersonSelectionState,
    private val monitoredSymptoms: ResettableState,
    private val rangeAndOverlays: ResettableState,
    private val forecastHorizonDays: Int
) {

    private val _accountDeletionInProgress = MutableStateFlow(false)
    val accountDeletionInProgress: StateFlow<Boolean> = _accountDeletionInProgress.asStateFlow()

    suspend fun deleteAccount(): Boolean {
        if (ownDataState() != OwnDataState.READY) return false
        val currentProfile = profileStore.profileFlow.value
        val hasData = hasOwnRemoteData()

        if (currentProfile.isChild && linkedParentsData.hasLinkedParents.value && !currentProfile.isInactive && hasData) {
            return false
        }
        if (_accountDeletionInProgress.value) return false
        _accountDeletionInProgress.value = true

        val snapshot = UiResetSnapshot(
            restoreMonitoredSymptoms = monitoredSymptoms.snapshot(),
            selection = selection.snapshot(),
            restoreRangeAndOverlays = rangeAndOverlays.snapshot(),
            context = contextRepo.selectedContext.value
        )
        val emptyProfile = UserProfile()
        monitoredSymptoms.reset()
        selection.reset()
        rangeAndOverlays.reset()

        contextRepo.updateContext(SelectedAppContext(
            activePerson = PersonTarget.Self,
            station = OieStation.fromIdOrDefault(emptyProfile.selectedStation),
            dateRange = DateRange(),
            dateRangePreset = DateRangePreset.DAYS_30,
            useCustomRange = false,
            monitoredSymptomIds = emptySet(),
            forecastDateRange = DateRange.of(DateUtils.today(), DateUtils.daysAhead(forecastHorizonDays - 1))
        ))

        return scope.async {
            var deleted = false
            try {
                deleted = accountCommands.deleteAccount()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(SYNC_VIEW_MODEL_LOG_TAG, "deleteAccount failed", e)
            } finally {
                try {
                    if (!deleted) snapshot.restore()
                } catch (e: Exception) {
                    AppLog.w(SYNC_VIEW_MODEL_LOG_TAG, "Restoring after a failed account deletion failed", e)
                } finally {
                    _accountDeletionInProgress.value = false
                }
            }
            deleted
        }.await()
    }

    private inner class UiResetSnapshot(
        val restoreMonitoredSymptoms: () -> Unit,
        val selection: PersonSelectionState.Snapshot,
        val restoreRangeAndOverlays: () -> Unit,
        val context: SelectedAppContext
    ) {
        fun restore() {
            restoreMonitoredSymptoms()
            this@AccountDeletionController.selection.restore(selection)
            restoreRangeAndOverlays()
            contextRepo.updateContext(context)
        }
    }
}
