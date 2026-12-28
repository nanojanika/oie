package ee.nano.ui.common

import android.app.Application
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import ee.nano.testsupport.RobolectricSdk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class UndoSurvivesRecreationTest {

    private var composed: UndoController? = null

    @Test
    fun `a pending offer is still there after the activity is recreated and can be undone`() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            val before = compose(scenario)
            var undone = 0
            before.request(message = "Asukoht muudetud", actionLabel = "Võta tagasi") { undone++ }
            idleFor(Duration.ofSeconds(1))

            scenario.recreate()
            val after = compose(scenario)

            assertSame("the recreated activity must get the same controller", before, after)
            assertEquals("Asukoht muudetud", after.pending.value?.message)

            runBlocking { after.undo() }
            assertEquals(1, undone)
            assertNull(after.pending.value)
        }
    }

    @Test
    fun `the running timeout still clears the offer after recreation`() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            val controller = compose(scenario)
            controller.request(message = "m", actionLabel = "a") {}
            idleFor(Duration.ofSeconds(1))

            scenario.recreate()
            compose(scenario)

            idleFor(Duration.ofMillis(UNDO_TIMEOUT.inWholeMilliseconds - 1_000 - 200))
            assertNotNull(controller.pending.value)
            idleFor(Duration.ofMillis(400))
            assertNull(controller.pending.value)
        }
    }

    @Test
    fun `disposing the composition releases the accessibility manager`() {
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            val composedController = compose(scenario)
            lateinit var holder: UndoViewModel
            scenario.onActivity { activity ->
                holder = ViewModelProvider(activity)[UndoViewModel::class.java]
                activity.setContent {}
            }
            shadowOf(Looper.getMainLooper()).idle()

            assertSame(holder.controller, composedController)
            assertEquals(UNDO_TIMEOUT, holder.timeLimit())
        }
    }

    private fun compose(scenario: ActivityScenario<ComponentActivity>): UndoController {
        composed = null
        scenario.onActivity { activity ->
            activity.setContent { composed = rememberAppUndoController() }
        }
        shadowOf(Looper.getMainLooper()).idle()
        return requireNotNull(composed)
    }

    private fun idleFor(duration: Duration) = shadowOf(Looper.getMainLooper()).idleFor(duration)
}
