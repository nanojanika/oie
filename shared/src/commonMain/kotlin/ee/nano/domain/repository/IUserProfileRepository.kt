package ee.nano.domain.repository

import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.StartView
import ee.nano.domain.enum.ThemeMode
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.UserProfile
import ee.nano.util.AppLanguage

interface IUserProfileRepository {
    fun get(): UserProfile
    fun save(profile: UserProfile)
    fun getLanguage(): AppLanguage
    fun setLanguage(lang: AppLanguage)

    val languageFlow: kotlinx.coroutines.flow.StateFlow<AppLanguage>
    fun getSelectedStation(): PollenStation
    fun setSelectedStation(stationId: Int)
    fun isSetupComplete(): Boolean
    fun setFirebaseUid(uid: String)
    fun setStartView(view: StartView)
    fun setDiaryTab(tab: DiarySubTab)

    val profileFlow: kotlinx.coroutines.flow.StateFlow<UserProfile>

    fun getShowSymptoms(): Boolean
    fun setShowSymptoms(show: Boolean)
    val showSymptomsFlow: kotlinx.coroutines.flow.StateFlow<Boolean>

    fun getThemeMode(): ThemeMode
    fun setThemeMode(mode: ThemeMode)
    val themeModeFlow: kotlinx.coroutines.flow.StateFlow<ThemeMode>

    fun getMonitoredSymptomIds(): Set<Long>
    fun setMonitoredSymptomIds(ids: Set<Long>)

    fun getChosenCourses(): Map<PersonTarget, Set<Long>>
    fun setChosenCourses(chosen: Map<PersonTarget, Set<Long>>)
}
