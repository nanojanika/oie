package ee.nano

import androidx.compose.ui.window.ComposeUIViewController
import ee.nano.app.BuildFlags
import platform.UIKit.UIViewController

fun MainViewController(debug: Boolean): UIViewController = ComposeUIViewController {
    App(if (debug) BuildFlags.PRODUCTION.copy(debug = true) else BuildFlags.PRODUCTION)
}
