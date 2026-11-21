package ee.nano.ui.common

import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import androidx.compose.material3.CalendarLocale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.SoundEffectOnInteraction
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogProperties
import androidx.activity.compose.BackHandler
import ee.nano.notification.NotificationChannels
import ee.nano.util.AppLanguage

actual fun monotonicNowMillis(): Long = SystemClock.elapsedRealtime()
actual fun wallClockNowMillis(): Long = System.currentTimeMillis()

@Composable
actual fun NotificationCategoriesLanguageEffect(language: AppLanguage) {
    val context = LocalContext.current.applicationContext
    LaunchedEffect(context, language) { NotificationChannels.refresh(context, language) }
}

@Composable
actual fun PlatformInteractionEffects(content: @Composable () -> Unit) {
    SoundEffectOnInteraction(enabled = false, content = content)
}

actual fun calendarLocale(languageTag: String): CalendarLocale = java.util.Locale.forLanguageTag(languageTag)

actual class PickerLocaleHold actual constructor(locale: CalendarLocale) : RememberObserver {
    private val hold = PickerDefaultLocale.Hold(locale)
    actual override fun onRemembered() = Unit
    actual override fun onForgotten() = hold.onForgotten()
    actual override fun onAbandoned() = hold.onAbandoned()
}

internal object PickerDefaultLocale {
    private val lock = Any()
    private var holds = 0
    private var saved: java.util.Locale? = null
    private var applied: java.util.Locale? = null

    fun acquire(locale: java.util.Locale) = kotlin.synchronized(lock) {
        if (holds == 0) saved = java.util.Locale.getDefault()
        holds++
        applied = locale
        java.util.Locale.setDefault(locale)
    }

    fun release() = kotlin.synchronized(lock) {
        if (holds == 0) return@synchronized
        holds--
        if (holds == 0) {
            val previous = saved
            if (previous != null && java.util.Locale.getDefault() == applied) java.util.Locale.setDefault(previous)
            saved = null
            applied = null
        }
    }

    class Hold(locale: java.util.Locale) : RememberObserver {
        private var released = false

        init { acquire(locale) }

        private fun end() {
            if (!released) {
                released = true
                release()
            }
        }

        override fun onRemembered() = Unit
        override fun onForgotten() = end()
        override fun onAbandoned() = end()
    }
}

@Composable
actual fun WithPlatformPickerLocale(locale: CalendarLocale, content: @Composable () -> Unit) {
    val currentConfig = LocalConfiguration.current
    val context = LocalContext.current
    val localizedConfig = remember(currentConfig, locale) {
        Configuration(currentConfig).also { it.setLocale(locale) }
    }
    val localizedContext = remember(context, context.theme, localizedConfig) {
        ContextThemeWrapper(context, 0).also {
            it.applyOverrideConfiguration(localizedConfig)
            it.theme.setTo(context.theme)
        }
    }
    CompositionLocalProvider(
        LocalConfiguration provides localizedConfig,
        LocalContext provides localizedContext,
        content = content,
    )
}

actual fun runOnUiThread(block: () -> Unit) {
    if (Looper.myLooper() === Looper.getMainLooper()) block() else Handler(Looper.getMainLooper()).post(block)
}

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = BackHandler(enabled, onBack)

@Composable
actual fun rememberAccessibilityAnnouncer(): (String) -> Unit {
    val view = LocalView.current
    return remember(view) {
        { message ->
            @Suppress("DEPRECATION")
            view.announceForAccessibility(message)
        }
    }
}

actual fun screenReaderUndoTimeoutMillis(): Long? = null

@Composable
@OptIn(ExperimentalLayoutApi::class)
actual fun isPlatformImeVisible(): Boolean = WindowInsets.isImeVisible

actual fun fullScreenSheetDialogProperties() =
    DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
