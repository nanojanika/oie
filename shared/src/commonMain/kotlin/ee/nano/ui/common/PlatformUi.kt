package ee.nano.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.RememberObserver
import androidx.compose.material3.CalendarLocale
import androidx.compose.ui.window.DialogProperties
import ee.nano.util.AppLanguage
import kotlin.time.Duration

expect fun monotonicNowMillis(): Long

expect fun wallClockNowMillis(): Long

@Composable
expect fun NotificationCategoriesLanguageEffect(language: AppLanguage)

@Composable
expect fun PlatformInteractionEffects(content: @Composable () -> Unit)

expect fun calendarLocale(languageTag: String): CalendarLocale

expect class PickerLocaleHold(locale: CalendarLocale) : RememberObserver {
    override fun onRemembered()
    override fun onForgotten()
    override fun onAbandoned()
}

@Composable
expect fun WithPlatformPickerLocale(locale: CalendarLocale, content: @Composable () -> Unit)

expect fun runOnUiThread(block: () -> Unit)

@Composable
expect fun PlatformBackHandler(enabled: Boolean = true, onBack: () -> Unit)

@Composable
expect fun rememberAccessibilityAnnouncer(): (String) -> Unit

expect fun screenReaderUndoTimeout(): Duration?

@Composable
expect fun isPlatformImeVisible(): Boolean

expect fun fullScreenSheetDialogProperties(): DialogProperties
