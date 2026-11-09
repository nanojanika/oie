package ee.nano

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.gitlive.firebase.Firebase
import dev.gitlive.firebase.app
import dev.zacsweers.metrox.viewmodel.LocalMetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.metroViewModel
import ee.nano.app.BuildFlags
import ee.nano.di.metro.appGraph
import ee.nano.di.metro.startIosRuntime
import ee.nano.notification.IosReminderNotifications
import ee.nano.ui.common.FollowSystemTextSize
import ee.nano.ui.navigation.AppForegroundEffect
import ee.nano.ui.navigation.AppViewModel
import platform.UIKit.UIViewController

fun MainViewController(debug: Boolean): UIViewController {
    val flags = buildFlags(debug)
    startIosRuntime(flags)
    val launchNavigation = IosReminderNotifications.launchNavigation
    return ComposeUIViewController {
        val pending by launchNavigation.pending.collectAsStateWithLifecycle()
        CompositionLocalProvider(LocalMetroViewModelFactory provides appGraph.metroViewModelFactory) {
            val appViewModel: AppViewModel = metroViewModel()
            AppForegroundEffect(appViewModel::onForeground)
            FollowSystemTextSize {
                App(
                    flags = flags,
                    launchNavigation = pending,
                    onLaunchNavigationHandled = launchNavigation::consume,
                    appViewModel = appViewModel,
                )
            }
        }
    }
}

fun startIosApp(debug: Boolean) {
    startIosRuntime(buildFlags(debug))
}

private fun buildFlags(debug: Boolean): BuildFlags {
    val flags = if (debug) BuildFlags.PRODUCTION.copy(debug = true) else BuildFlags.PRODUCTION
    return flags.copy(firebaseConfigured = runCatching { Firebase.app }.isSuccess)
}
