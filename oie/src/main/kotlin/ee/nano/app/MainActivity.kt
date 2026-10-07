package ee.nano.app

import android.content.Intent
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
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.ui.navigation.AppShell
import ee.nano.ui.navigation.LaunchNavigation
import ee.nano.ui.theme.DarkColors
import ee.nano.ui.theme.LightColors
import ee.nano.ui.theme.OieTheme
import org.koin.android.ext.android.get
import org.koin.compose.koinInject

class MainActivity : ComponentActivity() {

    private val launchNavigation = LaunchNavigationInbox()

    override fun onCreate(savedInstanceState: Bundle?) {
        applySystemBars(darkTheme = get<IUserProfileRepository>().isDarkTheme())
        super.onCreate(savedInstanceState)
        launchNavigation.onCreate(intent, savedInstanceState)
        setContent {
            val profileStore: IUserProfileRepository = koinInject()
            val darkTheme by profileStore.darkThemeFlow.collectAsStateWithLifecycle()
            LaunchedEffect(darkTheme) { applySystemBars(darkTheme) }
            OieTheme(darkTheme = darkTheme) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color    = MaterialTheme.colorScheme.background
                ) {
                    AppRoot(launchNavigation.pending, onLaunchNavigationHandled = launchNavigation::consume)
                }
            }
        }
    }

    private fun applySystemBars(darkTheme: Boolean) {
        val background = if (darkTheme) DarkColors.background else LightColors.background
        window.setBackgroundDrawable(ColorDrawable(background.toArgb()))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            splashScreen.setSplashScreenTheme(startingWindowTheme(darkTheme))
        }
        val transparent = android.graphics.Color.TRANSPARENT
        if (darkTheme) {
            enableEdgeToEdge(
                statusBarStyle     = SystemBarStyle.dark(transparent),
                navigationBarStyle = SystemBarStyle.dark(transparent)
            )
        } else {
            enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(transparent, transparent))
        }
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

internal fun startingWindowTheme(darkTheme: Boolean): Int =
    if (darkTheme) R.style.Theme_Oie_Starting_Dark else R.style.Theme_Oie_Starting_Light

@Composable
fun AppRoot(launchNavigation: LaunchNavigation? = null, onLaunchNavigationHandled: (LaunchNavigation) -> Unit = {}) {
    val profileStore = koinInject<IUserProfileRepository>()
    val setupDone    = profileStore.isSetupComplete()

    AppShell(
        forceOieTab            = !setupDone,
        launchNavigation          = launchNavigation,
        onLaunchNavigationHandled = onLaunchNavigationHandled
    )
}
