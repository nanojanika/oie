package ee.nano

import androidx.compose.ui.window.ComposeUIViewController
import ee.nano.app.BuildFlags
import ee.nano.di.startIosRuntime
import platform.UIKit.UIViewController

fun MainViewController(debug: Boolean): UIViewController {
    val flags = if (debug) BuildFlags.PRODUCTION.copy(debug = true) else BuildFlags.PRODUCTION
    startIosRuntime(flags)
    return ComposeUIViewController { App(flags) }
}
