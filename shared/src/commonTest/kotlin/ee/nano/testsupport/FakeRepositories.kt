package ee.nano.testsupport

import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.enum.StartView
import ee.nano.domain.enum.ThemeMode
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.PollenForecastSnapshot
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.domain.repository.IPollenForecastRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.util.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class FakeForecastRepository(
    private val snapshot: PollenForecastSnapshot? = null,
    private val error: Exception? = null,
    private val snapshotsByLocation: Map<String, PollenForecastSnapshot?> = emptyMap()
) : IPollenForecastRepository {
    var calls: Int = 0
        private set
    val requestedLocationIds = mutableListOf<String>()

    override suspend fun getLatestForecast(locationId: String): PollenForecastSnapshot? {
        calls += 1
        requestedLocationIds += locationId
        error?.let { throw it }
        return if (snapshotsByLocation.isEmpty()) snapshot else snapshotsByLocation[locationId]
    }
}


internal class FakeUserProfileRepository(
    private val station: PollenStation = PollenStation.TALLINN
) : IUserProfileRepository {
    var stationWrites: Int = 0
        private set

    private val _profileFlow = MutableStateFlow(UserProfile(selectedStation = station.id))
    override val profileFlow: StateFlow<UserProfile> = _profileFlow.asStateFlow()

    private fun write(change: (UserProfile) -> UserProfile) {
        _profileFlow.value = change(_profileFlow.value)
    }

    override fun get(): UserProfile = _profileFlow.value
    override fun save(profile: UserProfile) {
        write { profile }
        _showSymptomsFlow.value = profile.showSymptoms
    }

    private val _languageFlow = MutableStateFlow(AppLanguage.ET)
    override val languageFlow: StateFlow<AppLanguage> = _languageFlow.asStateFlow()
    override fun getLanguage(): AppLanguage = _languageFlow.value
    override fun setLanguage(lang: AppLanguage) { _languageFlow.value = lang }
    override fun getSelectedStation(): PollenStation = PollenStation.fromIdOrDefault(get().selectedStation)
    override fun setSelectedStation(stationId: Int) {
        stationWrites += 1
        write { it.copy(selectedStation = stationId) }
    }
    override fun isSetupComplete(): Boolean = true
    override fun setFirebaseUid(uid: String) = write { it.copy(firebaseUid = uid) }
    override fun setStartView(view: StartView) = write { it.copy(startView = view) }
    override fun setDiaryTab(tab: DiarySubTab) = write { it.copy(diaryTab = tab) }

    private val _showSymptomsFlow = MutableStateFlow(true)
    override val showSymptomsFlow: StateFlow<Boolean> = _showSymptomsFlow.asStateFlow()
    override fun getShowSymptoms(): Boolean = _showSymptomsFlow.value
    override fun setShowSymptoms(show: Boolean) {
        _showSymptomsFlow.value = show
        write { it.copy(showSymptoms = show) }
    }

    private val _themeModeFlow = MutableStateFlow(ThemeMode.DEFAULT)
    override val themeModeFlow: StateFlow<ThemeMode> = _themeModeFlow.asStateFlow()
    override fun getThemeMode(): ThemeMode = _themeModeFlow.value
    override fun setThemeMode(mode: ThemeMode) { _themeModeFlow.value = mode }

    private var monitoredSymptomIds: Set<Long> = emptySet()
    override fun getMonitoredSymptomIds(): Set<Long> = monitoredSymptomIds
    override fun setMonitoredSymptomIds(ids: Set<Long>) { monitoredSymptomIds = ids }

    private var chosenCourses: Map<PersonTarget, Set<Long>> = emptyMap()
    override fun getChosenCourses(): Map<PersonTarget, Set<Long>> = chosenCourses
    override fun setChosenCourses(chosen: Map<PersonTarget, Set<Long>>) { chosenCourses = chosen }
}

internal class FakePersonCacheRepository(
    private val profile: IUserProfileRepository = FakeUserProfileRepository()
) : IPersonCacheRepository {
    private val names = mutableMapOf<String, String>()
    private val types = mutableMapOf<String, String>()
    private val inactive = mutableMapOf<String, Boolean>()
    private val avatars = mutableMapOf<String, String>()

    override fun getPersonName(uid: String?): String? = if (uid == null) profile.get().nickname else names[uid]
    override fun savePersonName(uid: String, name: String) { names[uid] = name }
    override fun getPersonType(uid: String): String? = types[uid]
    override fun savePersonType(uid: String, type: String) { types[uid] = type }
    override fun getPersonAvatar(uid: String): String? = avatars[uid]
    override fun savePersonAvatar(uid: String, avatar: String) { avatars[uid] = avatar }
    override fun savePersonInactive(uid: String, inactive: Boolean) { this.inactive[uid] = inactive }
    override fun isPersonInactive(uid: String): Boolean = inactive[uid] ?: false

    val held = mutableMapOf<String, Long>()
    override fun removedDependentHeldSince(uid: String): Long? = held[uid]
    override fun holdRemovedDependent(uid: String, sinceMillis: Long) { held[uid] = sinceMillis }
    override fun releaseRemovedDependent(uid: String) { held.remove(uid) }
}


internal class FakePollenRepository(var data: List<PollenMeasurement>) : IPollenRepository {
    var lastStation: PollenStation? = null
    override suspend fun getPollenData(range: String, station: PollenStation): List<PollenMeasurement> {
        lastStation = station
        return data
    }
    override suspend fun getPollenDataCustom(indicators: String, range: String, station: PollenStation): List<PollenMeasurement> {
        lastStation = station
        return data
    }
    override suspend fun getPollenDataForMonth(year: Int, month: Int, station: PollenStation): List<PollenMeasurement> {
        lastStation = station
        return data
    }
}

internal object NoForecastRepository : IPollenForecastRepository {
    override suspend fun getLatestForecast(locationId: String): PollenForecastSnapshot? = null
}
