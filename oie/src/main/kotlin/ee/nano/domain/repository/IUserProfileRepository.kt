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
    fun setFirebaseUid(uid: String)
    fun setDefaultTab(tab: String)

    val profileFlow: kotlinx.coroutines.flow.StateFlow<UserProfile>

    fun getShowSymptoms(): Boolean
    fun setShowSymptoms(show: Boolean)
    val showSymptomsFlow: kotlinx.coroutines.flow.StateFlow<Boolean>

    fun isDarkTheme(): Boolean
    fun setDarkTheme(dark: Boolean)
    val darkThemeFlow: kotlinx.coroutines.flow.StateFlow<Boolean>

    fun getMonitoredSymptomIds(): Set<Long>
    fun setMonitoredSymptomIds(ids: Set<Long>)
}
