package ee.nano.ui.diary

import ee.nano.domain.enum.PollenStation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.YearMonth
import kotlinx.datetime.number

internal class CalendarSession(
    today: () -> String,
    station: PollenStation,
    private val reloadCalendar: () -> Unit,
    private val refreshCalendar: () -> Unit = reloadCalendar
) {

    var activeTargetUid: String? = null
        private set

    var activeTargetName: String? = null
        private set

    private val _activeTargetUidFlow = MutableStateFlow<String?>(null)
    val activeTargetUidFlow: StateFlow<String?> = _activeTargetUidFlow.asStateFlow()

    private var month: YearMonth = LocalDate.parse(today()).let { YearMonth(it.year, it.month) }

    var station: PollenStation = station
        private set

    val currentYear: Int get() = month.year

    val currentMonth: Int get() = month.month.number

    fun shownMonth(): ShownMonth = ShownMonth(month, activeTargetUid, station)

    fun reload() = reloadCalendar()

    fun refreshInPlace() = refreshCalendar()

    fun setActiveTarget(uid: String?, name: String?, onPersonChanged: () -> Unit) {
        if (activeTargetUid != uid || activeTargetName != name) {
            if (activeTargetUid != uid) onPersonChanged()
            activeTargetUid = uid
            activeTargetName = name
            _activeTargetUidFlow.value = uid
            reload()
        }
    }

    fun setStation(station: PollenStation) {
        if (this.station == station) return
        this.station = station
        reload()
    }

    fun navigateMonth(delta: Int) {
        val zeroBased = month.year * 12 + month.month.number - 1 + delta
        month = YearMonth(zeroBased.floorDiv(12), zeroBased.mod(12) + 1)
        reload()
    }

    fun navigateToMonth(year: Int, month: Int) {
        this.month = YearMonth(year, month.coerceIn(1, 12))
        reload()
    }

    fun dayChanged(previous: String, today: String) {
        val previousDay = LocalDate.parse(previous)
        if (month == YearMonth(previousDay.year, previousDay.month)) {
            val todayDay = LocalDate.parse(today)
            month = YearMonth(todayDay.year, todayDay.month)
        }
        reload()
    }
}

internal data class ShownMonth(
    val month: YearMonth,
    val targetUid: String?,
    val station: PollenStation
) {
    val key: String get() = month.toString()
    val pollenKey: Pair<PollenStation, String> get() = station to key
    val start: String get() = LocalDate(month.year, month.month, 1).toString()
    val end: String get() = LocalDate(month.year, month.month, month.numberOfDays).toString()
}
