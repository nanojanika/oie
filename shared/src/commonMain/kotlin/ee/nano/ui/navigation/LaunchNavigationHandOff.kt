package ee.nano.ui.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class LaunchNavigationHandOff {

    private val request = MutableStateFlow<LaunchNavigation?>(null)

    val pending: StateFlow<LaunchNavigation?> = request.asStateFlow()

    fun offer(navigation: LaunchNavigation) {
        request.value = navigation
    }

    fun consume(handled: LaunchNavigation) {
        request.compareAndSet(handled, null)
    }
}
