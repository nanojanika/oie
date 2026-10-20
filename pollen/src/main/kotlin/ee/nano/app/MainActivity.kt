package ee.nano.app

import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ee.nano.R
import ee.nano.domain.enum.ThemeMode
import ee.nano.ui.navigation.AppShell
import ee.nano.ui.navigation.AppViewModel
import ee.nano.ui.navigation.LaunchNavigation
import ee.nano.ui.theme.DarkColors
import ee.nano.ui.theme.LightColors
import ee.nano.ui.theme.PollenTheme
import ee.nano.ui.theme.isDarkTheme
import org.koin.androidx.viewmodel.ext.android.viewModel

class MainActivity : ComponentActivity() {

    private val launchNavigation = LaunchNavigationInbox()

    private val appViewModel: AppViewModel by viewModel()

    override fun onCreate(savedInstanceState: Bundle?) {
        val themeMode = appViewModel.themeMode.value
        applySystemBars(themeMode, darkTheme = themeMode.isDark(systemDark = resources.configuration.isNightMode()))
        super.onCreate(savedInstanceState)
        launchNavigation.onCreate(intent, savedInstanceState)
        val databaseGate = viewModel<DatabaseGateViewModel>().value
        setContent {
            val themeMode by appViewModel.themeMode.collectAsStateWithLifecycle()
            val darkTheme = themeMode.isDarkTheme()
            LaunchedEffect(themeMode, darkTheme) { applySystemBars(themeMode, darkTheme) }
            PollenTheme(darkTheme = darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color    = MaterialTheme.colorScheme.background
                ) {
                    val gate by databaseGate.state.collectAsStateWithLifecycle()
                    val language by appViewModel.language.collectAsStateWithLifecycle()
                    DatabaseGateContent(gate, language) {
                        AppRoot(appViewModel, launchNavigation.pending, onLaunchNavigationHandled = launchNavigation::consume)
                    }
                }
            }
        }
    }

    private fun applySystemBars(themeMode: ThemeMode, darkTheme: Boolean) {
        val background = if (darkTheme) DarkColors.background else LightColors.background
        window.setBackgroundDrawable(ColorDrawable(background.toArgb()))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            splashScreen.setSplashScreenTheme(startingWindowTheme(themeMode))
        }
        val transparent = android.graphics.Color.TRANSPARENT
        if (darkTheme) {
            enableEdgeToEdge(
                statusBarStyle     = SystemBarStyle.dark(transparent),
                navigationBarStyle = SystemBarStyle.dark(transparent)
            )
        } else {
            enableEdgeToEdge(
                statusBarStyle     = SystemBarStyle.light(transparent, transparent),
                navigationBarStyle = SystemBarStyle.light(transparent, transparent)
            )
        }
    }

    override fun onStart() {
        super.onStart()
        appViewModel.onForeground()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        launchNavigation.onNewIntent(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        launchNavigation.onSaveInstanceState(outState)
    }
}

internal fun Configuration.isNightMode(): Boolean =
    (uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

internal fun startingWindowTheme(themeMode: ThemeMode): Int = when (themeMode) {
    ThemeMode.SYSTEM -> R.style.Theme_Pollen_Starting_System
    ThemeMode.LIGHT  -> R.style.Theme_Pollen_Starting_Light
    ThemeMode.DARK   -> R.style.Theme_Pollen_Starting_Dark
}

@Composable
fun AppRoot(
    appViewModel: AppViewModel,
    launchNavigation: LaunchNavigation? = null,
    onLaunchNavigationHandled: (LaunchNavigation) -> Unit = {}
) {
    val profile by appViewModel.profile.collectAsStateWithLifecycle()
    val setupDone = profile.isSetUp

    AppShell(
        forcePollenTab            = !setupDone,
        launchNavigation          = launchNavigation,
        onLaunchNavigationHandled = onLaunchNavigationHandled
    )
}
