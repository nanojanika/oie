package ee.nano.ui.common

import androidx.compose.runtime.staticCompositionLocalOf
import ee.nano.util.DefaultClock
import ee.nano.util.IClock

val LocalAppClock = staticCompositionLocalOf<IClock> { DefaultClock() }
