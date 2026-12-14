package ee.nano.data.local

import ee.nano.domain.enum.PollenStation
import ee.nano.domain.repository.IUserProfileRepository

interface UsedPollenStations {

    suspend fun since(startIso: String): Set<PollenStation>

    suspend fun firstRecordDay(): String?
}

class RecordedPollenStations(
    private val dao: DiaryDao,
    private val profile: IUserProfileRepository
) : UsedPollenStations {

    override suspend fun since(startIso: String): Set<PollenStation> {
        val people = listOf<String?>(null) + dao.getRowTargets()
        val stationIds = people.flatMap { person ->
            dao.getEntriesInRange(startIso, LAST_DAY, person).map { it.stationId } +
                dao.getSymptomMarksInRange(startIso, LAST_DAY, person).filter { it.marked }.map { it.stationId } +
                dao.getQuickMarksInRange(startIso, LAST_DAY, person).map { it.stationId }
        }
        return stationIds.mapTo(mutableSetOf(profile.getSelectedStation())) { PollenStation.fromIdOrDefault(it) }
    }

    override suspend fun firstRecordDay(): String? = dao.getFirstRecordDate()

    private companion object {
        const val LAST_DAY = "9999-12-31"
    }
}

data class YearFillMark(val filledOn: String, val settledThrough: String, val settledFrom: String = filledOn.take(YEAR) + "-01-01") {
    private companion object {
        const val YEAR = 4
    }
}

interface YearFillLedger {

    fun read(station: PollenStation): YearFillMark?

    fun write(station: PollenStation, mark: YearFillMark)
}

class KeyValueYearFillLedger(private val store: KeyValueStore) : YearFillLedger {

    override fun read(station: PollenStation): YearFillMark? =
        store.getString(key(station), null)
            ?.split(SEPARATOR)
            ?.takeIf { it.size == FIELDS_BEFORE_SETTLED_FROM || it.size == FIELDS }
            ?.let { parts -> YearFillMark(parts[0], parts[1]).let { if (parts.size == FIELDS) it.copy(settledFrom = parts[2]) else it } }

    override fun write(station: PollenStation, mark: YearFillMark) =
        store.edit { putString(key(station), listOf(mark.filledOn, mark.settledThrough, mark.settledFrom).joinToString(SEPARATOR)) }

    private fun key(station: PollenStation) = KEY_PREFIX + station.id

    companion object {
        const val KEY_PREFIX = "measured_pollen_year_fill_"
        private const val SEPARATOR = "|"
        private const val FIELDS_BEFORE_SETTLED_FROM = 2
        private const val FIELDS = 3
    }
}

class MeasuredPollenYearFillSetup(
    val savedCopy: MeasuredPollenCache,
    val stations: UsedPollenStations,
    val ledger: YearFillLedger,
    val everyStation: Boolean = false
)
