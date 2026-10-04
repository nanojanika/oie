package ee.nano.ui.diary

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate
import java.time.YearMonth

internal class CalendarSession(today: () -> String, private val reloadCalendar: () -> Unit) {

    var activeTargetUid: String? = null
        private set

    var activeTargetName: String? = null
        private set

    private val _activeTargetUidFlow = MutableStateFlow<String?>(null)
    val activeTargetUidFlow: StateFlow<String?> = _activeTargetUidFlow.asStateFlow()

    private var month: YearMonth = YearMonth.from(LocalDate.parse(today()))

    val currentYear: Int get() = month.year

    val currentMonth: Int get() = month.monthValue

    fun shownMonth(): ShownMonth = ShownMonth(month, activeTargetUid)

    fun reload() = reloadCalendar()

    fun setActiveTarget(uid: String?, name: String?, onPersonChanged: () -> Unit) {
        if (activeTargetUid != uid || activeTargetName != name) {
            if (activeTargetUid != uid) onPersonChanged()
            activeTargetUid = uid
            activeTargetName = name
            _activeTargetUidFlow.value = uid
            reload()
        }
    }

    fun navigateMonth(delta: Int) {
        month = month.plusMonths(delta.toLong())
        reload()
    }

    fun navigateToMonth(year: Int, month: Int) {
        this.month = YearMonth.of(year, month.coerceIn(1, 12))
        reload()
    }

    fun dayChanged(previous: String, today: String) {
        if (month == YearMonth.from(LocalDate.parse(previous))) month = YearMonth.from(LocalDate.parse(today))
        reload()
    }
}

internal data class ShownMonth(val month: YearMonth, val targetUid: String?) {
    val key: String get() = month.toString()
    val start: String get() = month.atDay(1).toString()
    val end: String get() = month.atEndOfMonth().toString()
}
