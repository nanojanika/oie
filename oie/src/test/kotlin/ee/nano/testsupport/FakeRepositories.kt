package ee.nano.testsupport

import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.OieForecastSnapshot
import ee.nano.domain.model.OieMeasurement
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IOieForecastRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.util.AppLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class FakeForecastRepository(
    private val snapshot: OieForecastSnapshot? = null,
    private val error: Exception? = null,
    private val snapshotsByLocation: Map<String, OieForecastSnapshot?> = emptyMap()
) : IOieForecastRepository {
    var calls: Int = 0
        private set
    val requestedLocationIds = mutableListOf<String>()

    override suspend fun getLatestForecast(locationId: String): OieForecastSnapshot? {
        calls += 1
        requestedLocationIds += locationId
        error?.let { throw it }
        return if (snapshotsByLocation.isEmpty()) snapshot else snapshotsByLocation[locationId]
    }
}


internal class FakeUserProfileRepository(
    private val station: OieStation = OieStation.TALLINN
) : IUserProfileRepository {
    var stationWrites: Int = 0
        private set

    override fun get(): UserProfile = UserProfile(selectedStation = station.id)
    override fun save(profile: UserProfile) = Unit
    override fun getLanguage(): AppLanguage = AppLanguage.ET
    override fun setLanguage(lang: AppLanguage) = Unit
    override fun getSelectedStation(): OieStation = station
    override fun setSelectedStation(stationId: Int) {
        stationWrites += 1
    }
    override fun isSetupComplete(): Boolean = true
    override fun setFirebaseUid(uid: String) = Unit

    private val _showSymptomsFlow = MutableStateFlow(true)
    override val showSymptomsFlow: StateFlow<Boolean> = _showSymptomsFlow.asStateFlow()
    override fun getShowSymptoms(): Boolean = _showSymptomsFlow.value
    override fun setShowSymptoms(show: Boolean) { _showSymptomsFlow.value = show }

    private val personTypes = mutableMapOf<String, String>()
    override fun savePersonType(uid: String, type: String) { personTypes[uid] = type }
    override fun getPersonType(uid: String): String? = personTypes[uid]
}


internal class FakeOieRepository(var data: List<OieMeasurement>) : IOieRepository {
    var lastStation: OieStation? = null
    override suspend fun getOieData(range: String, station: OieStation): List<OieMeasurement> {
        lastStation = station
        return data
    }
    override suspend fun getOieDataCustom(indicators: String, range: String, station: OieStation): List<OieMeasurement> {
        lastStation = station
        return data
    }
    override suspend fun getOieDataForMonth(year: Int, month: Int, station: OieStation): List<OieMeasurement> {
        lastStation = station
        return data
    }
}

internal object NoForecastRepository : IOieForecastRepository {
    override suspend fun getLatestForecast(locationId: String): OieForecastSnapshot? = null
}
