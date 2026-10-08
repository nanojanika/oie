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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

internal class AccountDeletionController(
    private val scope: CoroutineScope,
    private val accountCommands: AccountCommands,
    private val profileStore: IUserProfileRepository,
    private val linkedParentsData: LinkedParentsData,
    private val hasOwnRemoteData: () -> Boolean,
    private val ownDataState: () -> OwnDataState,
    private val contextRepo: ISelectedContextRepository,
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
        if (!_accountDeletionInProgress.compareAndSet(expect = false, update = true)) return false

        val before = contextRepo.selectedContext.value
        val emptyProfile = UserProfile()
        val reset = SelectedAppContext(
            activePerson = PersonTarget.Self,
            station = OieStation.fromIdOrDefault(emptyProfile.selectedStation),
            dateRange = DateRange(),
            dateRangePreset = DateRangePreset.DAYS_30,
            useCustomRange = false,
            monitoredSymptomIds = emptySet(),
            forecastDateRange = DateRange.of(DateUtils.today(), DateUtils.daysAhead(forecastHorizonDays - 1))
        )
        contextRepo.updateContext(reset)

        return scope.async {
            var deleted = false
            try {
                deleted = withContext(NonCancellable) { accountCommands.deleteAccount() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(ACCOUNT_DELETION_LOG_TAG, "deleteAccount failed", e)
            } finally {
                try {
                    if (!deleted) contextRepo.transformContext { now -> restored(now, reset, before) }
                } catch (e: Exception) {
                    AppLog.w(ACCOUNT_DELETION_LOG_TAG, "Restoring after a failed account deletion failed", e)
                } finally {
                    _accountDeletionInProgress.value = false
                }
            }
            deleted
        }.await()
    }
}

internal fun restored(now: SelectedAppContext, reset: SelectedAppContext, before: SelectedAppContext): SelectedAppContext {
    fun <T> pick(field: (SelectedAppContext) -> T): T = if (field(now) == field(reset)) field(before) else field(now)
    return SelectedAppContext(
        activePerson = pick { it.activePerson },
        station = pick { it.station },
        dateRange = pick { it.dateRange },
        dateRangePreset = pick { it.dateRangePreset },
        useCustomRange = pick { it.useCustomRange },
        monitoredSymptomIds = pick { it.monitoredSymptomIds },
        forecastDateRange = pick { it.forecastDateRange },
        lastMeasuredDate = pick { it.lastMeasuredDate },
    )
}

private const val ACCOUNT_DELETION_LOG_TAG = "AccountDeletion"
