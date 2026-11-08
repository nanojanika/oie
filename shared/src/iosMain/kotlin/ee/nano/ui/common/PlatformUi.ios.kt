package ee.nano.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.material3.CalendarLocale
import androidx.compose.runtime.remember
import androidx.compose.ui.window.DialogProperties
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import ee.nano.notification.IosReminderNotifications
import ee.nano.util.AppLanguage
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSLocale
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIAccessibilityAnnouncementNotification
import platform.UIKit.UIAccessibilityIsSwitchControlRunning
import platform.UIKit.UIAccessibilityIsVoiceOverRunning
import platform.UIKit.UIAccessibilityPostNotification
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

actual fun monotonicNowMillis(): Long = (NSProcessInfo.processInfo.systemUptime * 1_000.0).toLong()
actual fun wallClockNowMillis(): Long =
    (NSDate().timeIntervalSince1970 * 1_000.0).toLong()

@Composable
actual fun NotificationCategoriesLanguageEffect(language: AppLanguage) {
    LaunchedEffect(language) { IosReminderNotifications.onLanguageChanged(language) }
}

@Composable
actual fun PlatformInteractionEffects(content: @Composable () -> Unit) = content()

actual fun calendarLocale(languageTag: String): CalendarLocale = NSLocale(languageTag)

actual class PickerLocaleHold actual constructor(locale: CalendarLocale) : RememberObserver {
    actual override fun onRemembered() = Unit
    actual override fun onForgotten() = Unit
    actual override fun onAbandoned() = Unit
}

@Composable
actual fun WithPlatformPickerLocale(locale: CalendarLocale, content: @Composable () -> Unit) = content()

actual fun runOnUiThread(block: () -> Unit) = dispatch_async(dispatch_get_main_queue(), block)

@Composable
actual fun PlatformBackHandler(enabled: Boolean, onBack: () -> Unit) = NavigationBackHandler(
    state = rememberNavigationEventState(NavigationEventInfo.None),
    isBackEnabled = enabled,
    onBackCompleted = onBack,
)

@Composable
actual fun rememberAccessibilityAnnouncer(): (String) -> Unit = remember {
    { message -> UIAccessibilityPostNotification(UIAccessibilityAnnouncementNotification, message) }
}

actual fun screenReaderUndoTimeoutMillis(): Long? =
    if (UIAccessibilityIsVoiceOverRunning() || UIAccessibilityIsSwitchControlRunning()) SCREEN_READER_UNDO_TIMEOUT_MS else null

@Composable
actual fun isPlatformImeVisible(): Boolean = false

actual fun fullScreenSheetDialogProperties() =
    DialogProperties(usePlatformDefaultWidth = false, usePlatformInsets = false, useSoftwareKeyboardInset = false)
