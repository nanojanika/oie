package ee.nano.testsupport

import android.util.Log
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic

fun stubAndroidLog() {
    mockkStatic(Log::class)
    every { Log.w(any(), any<String>()) } returns 0
    every { Log.w(any(), any<Throwable>()) } returns 0
    every { Log.w(any(), any<String>(), any()) } returns 0
    every { Log.e(any(), any()) } returns 0
    every { Log.e(any(), any(), any()) } returns 0
    every { Log.i(any(), any()) } returns 0
    every { Log.d(any(), any()) } returns 0
}

fun unstubAndroidLog() = unmockkStatic(Log::class)
