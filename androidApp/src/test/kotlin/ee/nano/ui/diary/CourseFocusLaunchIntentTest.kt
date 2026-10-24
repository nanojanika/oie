package ee.nano.ui.diary

import android.app.Application
import android.content.Intent
import ee.nano.app.launchNavigationOf
import ee.nano.notification.MedicationReminderReceiver
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.navigation.LaunchNavigation
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class CourseFocusLaunchIntentTest {

    @Test
    fun `the launch intent carries the id's kind, and an older one reads as a room id`() {
        val intent = Intent().putExtra(MedicationReminderReceiver.EXTRA_GOTO_DIARY_MED, true)
            .putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, 9L)
        assertEquals(LaunchNavigation.DiaryMedication(null, 9L, entryIdIsRemote = false), launchNavigationOf(intent))
        intent.putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID_IS_REMOTE, true)
        assertEquals(LaunchNavigation.DiaryMedication(null, 9L, entryIdIsRemote = true), launchNavigationOf(intent))
    }
}
