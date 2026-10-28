package ee.nano

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ee.nano.app.BuildFlags
import ee.nano.app.DatabaseGateContent
import ee.nano.app.DatabaseGateViewModel
import ee.nano.app.LocalBuildFlags
import ee.nano.ui.navigation.AppShell
import ee.nano.ui.navigation.AppViewModel
import ee.nano.ui.navigation.LaunchNavigation
import ee.nano.ui.theme.PollenTheme
import ee.nano.ui.theme.isDarkTheme
import dev.zacsweers.metrox.viewmodel.LocalMetroViewModelFactory
import dev.zacsweers.metrox.viewmodel.metroViewModel
import ee.nano.di.metro.appGraph

@Composable
fun App(
    flags: BuildFlags,
    launchNavigation: LaunchNavigation? = null,
    onLaunchNavigationHandled: (LaunchNavigation) -> Unit = {},
    appViewModel: AppViewModel? = null,
) {
    CompositionLocalProvider(LocalMetroViewModelFactory provides appGraph.metroViewModelFactory) {
        AppContent(flags, launchNavigation, onLaunchNavigationHandled, appViewModel ?: metroViewModel())
    }
}

@Composable
private fun AppContent(
    flags: BuildFlags,
    launchNavigation: LaunchNavigation?,
    onLaunchNavigationHandled: (LaunchNavigation) -> Unit,
    appViewModel: AppViewModel,
    databaseGate: DatabaseGateViewModel = metroViewModel(),
) {
    val themeMode by appViewModel.themeMode.collectAsStateWithLifecycle()
    val darkTheme = themeMode.isDarkTheme()
    CompositionLocalProvider(LocalBuildFlags provides flags) {
        PollenTheme(darkTheme = darkTheme) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                val gate by databaseGate.state.collectAsStateWithLifecycle()
                val language by appViewModel.language.collectAsStateWithLifecycle()
                DatabaseGateContent(gate, language) {
                    AppRoot(appViewModel, launchNavigation, onLaunchNavigationHandled)
                }
            }
        }
    }
}

@Composable
fun AppRoot(
    appViewModel: AppViewModel,
    launchNavigation: LaunchNavigation? = null,
    onLaunchNavigationHandled: (LaunchNavigation) -> Unit = {},
) {
    val profile by appViewModel.profile.collectAsStateWithLifecycle()
    val setupDone = profile.isSetUp

    AppShell(
        forcePollenTab = !setupDone,
        launchNavigation = launchNavigation,
        onLaunchNavigationHandled = onLaunchNavigationHandled,
    )
}
