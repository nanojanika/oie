package ee.nano.ui.diary

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate

internal class CalendarSession(private val reloadCalendar: () -> Unit) {

    var activeTargetUid: String? = null
        private set

    var activeTargetName: String? = null
        private set

    private val _activeTargetUidFlow = MutableStateFlow<String?>(null)
    val activeTargetUidFlow: StateFlow<String?> = _activeTargetUidFlow

    var currentYear: Int
        private set

    var currentMonth: Int
        private set

    init {
        val now = LocalDate.now()
        currentYear  = now.year
        currentMonth = now.monthValue
    }

    val monthKey: String get() = "$currentYear-${currentMonth.toString().padStart(2, '0')}"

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
        currentMonth += delta
        when {
            currentMonth > 12 -> { currentMonth = 1;  currentYear++ }
            currentMonth < 1  -> { currentMonth = 12; currentYear-- }
        }
        reload()
    }

    fun navigateToMonth(year: Int, month: Int) {
        currentYear  = year
        currentMonth = month.coerceIn(1, 12)
        reload()
    }
}
