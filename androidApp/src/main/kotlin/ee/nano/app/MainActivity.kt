package ee.nano.app

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.ViewModelProvider
import ee.nano.di.metro.appViewModelFactory
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ee.nano.App
import ee.nano.R
import ee.nano.domain.enum.ThemeMode
import ee.nano.domain.enum.ThemeMode.DARK
import ee.nano.domain.enum.ThemeMode.LIGHT
import ee.nano.domain.enum.ThemeMode.SYSTEM
import ee.nano.ui.navigation.AppViewModel
import ee.nano.ui.theme.isDark
import ee.nano.ui.theme.isDarkTheme
import ee.nano.ui.theme.pollenBackground
import androidx.compose.ui.graphics.toArgb

class MainActivity : ComponentActivity() {
    private val launchNavigation = LaunchNavigationInbox()
    private val appViewModel: AppViewModel by viewModels()

    override val defaultViewModelProviderFactory: ViewModelProvider.Factory
        get() = appViewModelFactory()

    override fun onCreate(savedInstanceState: Bundle?) {
        val themeMode = appViewModel.themeMode.value
        applySystemBars(themeMode, themeMode.isDark(resources.configuration.isNightMode()))
        super.onCreate(savedInstanceState)
        launchNavigation.onCreate(intent, savedInstanceState)
        val flags = (application as PollenApp).flags
        setContent {
            val themeMode by appViewModel.themeMode.collectAsStateWithLifecycle()
            val darkTheme = themeMode.isDarkTheme()
            LaunchedEffect(themeMode, darkTheme) { applySystemBars(themeMode, darkTheme) }
            App(
                flags = flags,
                launchNavigation = launchNavigation.pending,
                onLaunchNavigationHandled = launchNavigation::consume,
                appViewModel = appViewModel,
            )
        }
    }

    private fun applySystemBars(themeMode: ThemeMode, darkTheme: Boolean) {
        val background = pollenBackground(darkTheme)
        window.setBackgroundDrawable(ColorDrawable(background.toArgb()))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            splashScreen.setSplashScreenTheme(startingWindowTheme(themeMode))
        }
        val transparent = Color.TRANSPARENT
        if (darkTheme) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(transparent),
                navigationBarStyle = SystemBarStyle.dark(transparent),
            )
        } else {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.light(transparent, transparent),
                navigationBarStyle = SystemBarStyle.light(transparent, transparent),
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

internal fun startingWindowTheme(themeMode: ThemeMode): Int = when (themeMode) {
    SYSTEM -> R.style.Theme_Pollen_Starting_System
    LIGHT -> R.style.Theme_Pollen_Starting_Light
    DARK -> R.style.Theme_Pollen_Starting_Dark
}
