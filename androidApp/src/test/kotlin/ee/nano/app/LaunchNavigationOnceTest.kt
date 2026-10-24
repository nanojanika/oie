package ee.nano.app

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import ee.nano.notification.MedicationReminderReceiver
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.navigation.LaunchNavigation
import ee.nano.ui.navigation.LaunchNavigationEffect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class LaunchNavigationOnceTest {

    @get:Rule
    val compose = createComposeRule()

    private val navigations = mutableListOf<LaunchNavigation>()
    private val childReminder = LaunchNavigation.DiaryMedication(targetUid = "child-uid", entryId = 7L)

    private class Host(var intent: Intent, savedInstanceState: Bundle?) {
        val inbox = LaunchNavigationInbox().apply { onCreate(intent, savedInstanceState) }

        fun newIntent(next: Intent) {
            intent = next
            inbox.onNewIntent(next)
        }

        fun saveState(): Bundle = Bundle().also(inbox::onSaveInstanceState)
    }

    private var host by mutableStateOf<Host?>(null)

    private fun reminderTap(uid: String = "child-uid", entryId: Long = 7L): Intent = Intent(Intent.ACTION_MAIN)
        .putExtra(MedicationReminderReceiver.EXTRA_GOTO_DIARY_MED, true)
        .putExtra(MedicationReminderReceiver.EXTRA_TARGET_UID, uid)
        .putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, entryId)

    private fun start(first: Host) {
        host = first
        compose.setContent {
            val current = host ?: return@setContent
            key(current) { LaunchNavigationEffect(current.inbox.pending, current.inbox::consume) { navigations += it } }
        }
        compose.waitForIdle()
    }

    private fun recreate(intent: Intent) {
        host = Host(intent, checkNotNull(host).saveState())
        compose.waitForIdle()
    }

    @Test
    fun `a reminder tap navigates once and a recreation with the same intent does not navigate again`() {
        val tap = reminderTap()
        start(Host(tap, savedInstanceState = null))

        assertEquals(listOf(childReminder), navigations)
        assertFalse("the handled tap's extras are stripped", tap.hasExtra(MedicationReminderReceiver.EXTRA_GOTO_DIARY_MED))

        recreate(tap)
        recreate(reminderTap())
        assertEquals(listOf(childReminder), navigations)
    }

    @Test
    fun `tapping the same reminder again on a running app navigates again`() {
        start(Host(reminderTap(), savedInstanceState = null))

        checkNotNull(host).newIntent(reminderTap())
        compose.waitForIdle()

        assertEquals(listOf(childReminder, childReminder), navigations)
    }

    @Test
    fun `a relaunch from recents does not replay the tap`() {
        start(Host(reminderTap().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY), savedInstanceState = null))

        assertEquals(emptyList<LaunchNavigation>(), navigations)
    }

    @Test
    fun `a tap not yet handled survives a recreation`() {
        val saved = Bundle()
        LaunchNavigationInbox().apply { onCreate(reminderTap(), null) }.onSaveInstanceState(saved)

        val restored = LaunchNavigationInbox().apply { onCreate(reminderTap(), saved) }
        assertEquals(childReminder, restored.pending)

        restored.consume(childReminder)
        val savedAfter = Bundle().also(restored::onSaveInstanceState)
        assertNull("a handled tap is not saved", LaunchNavigationInbox().apply { onCreate(reminderTap(), savedAfter) }.pending)
    }

    @Test
    fun `an intent without a request keeps a pending one`() {
        val inbox = LaunchNavigationInbox().apply { onCreate(reminderTap(), null) }
        inbox.onNewIntent(Intent(Intent.ACTION_MAIN))

        assertEquals(childReminder, inbox.pending)
    }

    @Test
    fun `handling an older tap keeps a different newer one and absorbs an equal one`() {
        val inbox = LaunchNavigationInbox().apply { onCreate(reminderTap(), null) }
        val other = LaunchNavigation.DiaryMedication(targetUid = "other-uid", entryId = 9L)

        inbox.onNewIntent(reminderTap(uid = "other-uid", entryId = 9L))
        inbox.consume(childReminder)
        assertEquals(other, inbox.pending)

        inbox.onNewIntent(reminderTap(uid = "other-uid", entryId = 9L))
        inbox.consume(other)
        assertNull(inbox.pending)
    }

    @Test
    fun `main activity is single top so a repeated tap arrives in onNewIntent`() {
        val context = RuntimeEnvironment.getApplication()
        val info = context.packageManager.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, info.launchMode)
    }
}
