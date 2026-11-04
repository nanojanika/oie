package ee.nano.ui.diary

import androidx.compose.ui.input.key.KeyEvent

internal actual val KeyEvent.isKeyRepeat: Boolean
    get() = nativeKeyEvent.repeatCount > 0
