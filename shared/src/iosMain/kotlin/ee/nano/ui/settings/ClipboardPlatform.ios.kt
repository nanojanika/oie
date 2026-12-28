package ee.nano.ui.settings

import androidx.compose.runtime.Composable
import platform.UIKit.UIPasteboard

@Composable
internal actual fun rememberClipboardWriter(): (String) -> Unit = { text -> UIPasteboard.generalPasteboard.string = text }
