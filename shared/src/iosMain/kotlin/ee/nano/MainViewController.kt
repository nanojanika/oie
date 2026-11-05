package ee.nano

import androidx.compose.runtime.getValue
import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ee.nano.app.BuildFlags
import ee.nano.di.metro.startIosRuntime
import ee.nano.notification.IosReminderNotifications
import ee.nano.ui.common.FollowSystemTextSize
import platform.UIKit.UIViewController

fun MainViewController(debug: Boolean): UIViewController {
    val flags = buildFlags(debug)
    startIosRuntime(flags)
    val launchNavigation = IosReminderNotifications.launchNavigation
    return ComposeUIViewController {
        val pending by launchNavigation.pending.collectAsStateWithLifecycle()
        FollowSystemTextSize {
            App(
                flags = flags,
                launchNavigation = pending,
                onLaunchNavigationHandled = launchNavigation::consume,
            )
        }
    }
}

fun startIosApp(debug: Boolean) {
    startIosRuntime(buildFlags(debug))
}

private fun buildFlags(debug: Boolean): BuildFlags = if (debug) BuildFlags.PRODUCTION.copy(debug = true) else BuildFlags.PRODUCTION
