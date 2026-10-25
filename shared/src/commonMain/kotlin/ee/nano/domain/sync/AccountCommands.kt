package ee.nano.domain.sync

import kotlinx.coroutines.flow.StateFlow

interface AccountCommands {
    suspend fun deleteAccount(): Boolean
    val accountDeletionRunning: StateFlow<Boolean>
    fun createDependent(parentUid: String, nickname: String, avatar: String)
    fun updateDependent(parentUid: String, depId: String, nickname: String, avatar: String)
    suspend fun deleteDependent(parentUid: String, depId: String): Boolean
    fun uploadCurrentProfile()
    fun getOwnerNickname(): String?
    fun rescheduleSyncedReminders()
    fun reloadOwnData()
    fun retryGivenUpListeners()
}
