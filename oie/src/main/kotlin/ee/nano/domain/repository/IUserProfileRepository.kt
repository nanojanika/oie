package ee.nano.domain.repository

import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.UserProfile
import ee.nano.util.AppLanguage

interface IUserProfileRepository {
    fun get(): UserProfile
    fun save(profile: UserProfile)
    fun getLanguage(): AppLanguage
    fun setLanguage(lang: AppLanguage)
    fun getSelectedStation(): OieStation
    fun setSelectedStation(stationId: Int)
    fun isSetupComplete(): Boolean
    fun isGuestSession(): Boolean
    fun setFirebaseUid(uid: String)
    fun backupForGuestSession()
    fun restoreFromBackup()

    fun getShowSymptoms(): Boolean
    fun setShowSymptoms(show: Boolean)
    val showSymptomsFlow: kotlinx.coroutines.flow.StateFlow<Boolean>

    fun savePersonType(uid: String, type: String)
    fun getPersonType(uid: String): String?

    companion object {
        const val TYPE_CHILD     = "child"
        const val TYPE_DEPENDENT = "dependent"
    }
}
