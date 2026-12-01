package ee.nano.data.local

import ee.nano.domain.enum.PollenStation
import ee.nano.domain.repository.IUserProfileRepository

fun interface UsedPollenStations {

    suspend fun since(startIso: String): Set<PollenStation>
}

class RecordedPollenStations(
    private val dao: DiaryDao,
    private val profile: IUserProfileRepository
) : UsedPollenStations {

    override suspend fun since(startIso: String): Set<PollenStation> {
        val people = listOf<String?>(null) + dao.getRowTargets()
        val stationIds = people.flatMap { person ->
            dao.getEntriesInRange(startIso, LAST_DAY, person).map { it.stationId } +
                dao.getSymptomMarksInRange(startIso, LAST_DAY, person).map { it.stationId } +
                dao.getQuickMarksInRange(startIso, LAST_DAY, person).map { it.stationId }
        }
        return stationIds.mapTo(mutableSetOf(profile.getSelectedStation())) { PollenStation.fromIdOrDefault(it) }
    }

    private companion object {
        const val LAST_DAY = "9999-12-31"
    }
}

data class YearFillMark(val filledOn: String, val settledThrough: String)

interface YearFillLedger {

    fun read(station: PollenStation): YearFillMark?

    fun write(station: PollenStation, mark: YearFillMark)
}

class KeyValueYearFillLedger(private val store: KeyValueStore) : YearFillLedger {

    override fun read(station: PollenStation): YearFillMark? =
        store.getString(key(station), null)
            ?.split(SEPARATOR)
            ?.takeIf { it.size == 2 }
            ?.let { (filledOn, settledThrough) -> YearFillMark(filledOn, settledThrough) }

    override fun write(station: PollenStation, mark: YearFillMark) =
        store.edit { putString(key(station), mark.filledOn + SEPARATOR + mark.settledThrough) }

    private fun key(station: PollenStation) = KEY_PREFIX + station.id

    companion object {
        const val KEY_PREFIX = "measured_pollen_year_fill_"
        private const val SEPARATOR = "|"
    }
}

class MeasuredPollenYearFillSetup(
    val savedCopy: MeasuredPollenCache,
    val stations: UsedPollenStations,
    val ledger: YearFillLedger,
    val everyStation: Boolean = false
)
