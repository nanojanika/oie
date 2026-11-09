package ee.nano.ui.navigation

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import ee.nano.testsupport.RobolectricSdk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class AppForegroundEffectTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class Host : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle: Lifecycle get() = registry
    }

    @Test
    fun `each start of the host's lifecycle calls onForeground once`() {
        val host = Host().apply { registry.currentState = Lifecycle.State.CREATED }
        var calls = 0
        composeRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides host) {
                AppForegroundEffect { calls++ }
            }
        }
        composeRule.waitForIdle()
        assertEquals("nothing before the scene is in the foreground", 0, calls)

        composeRule.runOnIdle { host.registry.currentState = Lifecycle.State.STARTED }
        composeRule.waitForIdle()
        assertEquals(1, calls)

        composeRule.runOnIdle { host.registry.currentState = Lifecycle.State.RESUMED }
        composeRule.waitForIdle()
        assertEquals("becoming active again is the same visit", 1, calls)

        composeRule.runOnIdle { host.registry.currentState = Lifecycle.State.CREATED }
        composeRule.waitForIdle()
        assertEquals("entering the background calls nothing", 1, calls)

        composeRule.runOnIdle { host.registry.currentState = Lifecycle.State.STARTED }
        composeRule.waitForIdle()
        assertEquals("the return retries", 2, calls)
    }
}
