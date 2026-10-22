package ee.nano.ui.diary

import android.app.Application
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.test.junit4.v2.createComposeRule
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.theme.PollenPreviewTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class MedicationTakenLogOverlayBackTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `back closes the taken-log manager`() {
        var dismissed = 0
        lateinit var dispatcher: OnBackPressedDispatcher
        composeRule.setContent {
            dispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
            PollenPreviewTheme {
                MedicationTakenLogManagementOverlay(
                    entries = emptyList(),
                    medications = emptyList(),
                    calendarState = CalendarUiState.Loading,
                    localEntryIds = emptySet(),
                    activeTargetUid = null,
                    selectedChildUid = null,
                    activeRemoteMedicationTakenLogs = emptyList(),
                    onMarkTaken = { _, _ -> },
                    onUnmarkTaken = { _, _, _ -> },
                    onEntryDelete = {},
                    onDismiss = { dismissed++ },
                    onDeleteAllLogsInRange = { _, _, _ -> },
                    onLoadTakenLogsForEntryInRange = { _, _, _ -> emptyList() }
                )
            }
        }
        composeRule.runOnUiThread { dispatcher.onBackPressed() }
        composeRule.runOnIdle { assertEquals(1, dismissed) }
    }
}
