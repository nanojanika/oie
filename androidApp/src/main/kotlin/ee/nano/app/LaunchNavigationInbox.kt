package ee.nano.app

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.os.BundleCompat
import ee.nano.ui.navigation.LaunchNavigation

internal class LaunchNavigationInbox {

    var pending: LaunchNavigation? by mutableStateOf(null)
        private set

    private var source: Intent? = null

    fun onCreate(intent: Intent?, savedInstanceState: Bundle?) {
        if (savedInstanceState != null) {
            BundleCompat.getParcelable(savedInstanceState, KEY_PENDING, Intent::class.java)?.let(::receive)
        } else if (intent != null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY == 0) {
            receive(intent)
        }
    }

    fun onNewIntent(intent: Intent) = receive(intent)

    fun onSaveInstanceState(outState: Bundle) {
        source?.let { outState.putParcelable(KEY_PENDING, Intent(it)) }
    }

    fun consume(handled: LaunchNavigation) {
        if (pending != handled) return
        pending = null
        source?.let(::removeLaunchNavigation)
        source = null
    }

    private fun receive(intent: Intent) {
        val request = launchNavigationOf(intent) ?: return
        source?.let(::removeLaunchNavigation)
        pending = request
        source = intent
    }

    private companion object {
        const val KEY_PENDING = "ee.nano.app.pendingLaunchNavigation"
    }
}

