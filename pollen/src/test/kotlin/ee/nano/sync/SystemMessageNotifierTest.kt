package ee.nano.sync

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import ee.nano.R
import ee.nano.app.launchNavigationOf
import ee.nano.data.local.UserProfileStore
import ee.nano.domain.enum.NavSection
import ee.nano.domain.model.SystemMessage
import ee.nano.notification.NotificationChannels
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.navigation.LaunchNavigation
import ee.nano.ui.navigation.target
import ee.nano.util.AppStrings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SystemMessageNotifierTest {

    private lateinit var app: Application
    private lateinit var manager: NotificationManager
    private lateinit var store: UserProfileStore
    private lateinit var notifier: SystemMessageNotifier

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        manager = app.getSystemService(NotificationManager::class.java)
        store = UserProfileStore(app)
        notifier = SystemMessageNotifier(app, store)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun posted(): List<Notification> = shadowOf(manager).allNotifications

    @Test
    fun `a new message is posted once, tagged with its child and named after it`() {
        val request = SystemMessage("m1", "role_request", mapOf("childUid" to "kid", "childNickname" to "Mari"), timestamp = 5L)

        notifier.notifyNewMessages(UID, listOf(request), complete = true)
        notifier.notifyNewMessages(UID, listOf(request), complete = true)

        assertEquals(1, posted().size)
        val notification = shadowOf(manager).getNotification("kid", 1001)
        assertNotNull(notification)
        val body = notification.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertEquals(AppStrings.get("notif.role_request_body", store.getLanguage()).replace("{name}", "Mari"), body)
        assertEquals(setOf(request.shownKey), store.getShownMessageIds(UID))
    }

    @Test
    fun `requests from two children do not replace each other`() {
        val first = SystemMessage("m1", "delete_request", mapOf("childUid" to "kid1", "childNickname" to "Mari"))
        val second = SystemMessage("m2", "delete_request", mapOf("childUid" to "kid2", "childNickname" to "Jaan"))

        notifier.notifyNewMessages(UID, listOf(first, second), complete = true)

        assertEquals(2, posted().size)
        assertNotNull(shadowOf(manager).getNotification("kid1", 1002))
        assertNotNull(shadowOf(manager).getNotification("kid2", 1002))
    }

    @Test
    fun `a type without a notification is remembered as handled and posts nothing`() {
        val unknown = SystemMessage("m1", "something_new")

        notifier.notifyNewMessages(UID, listOf(unknown), complete = true)

        assertTrue(posted().isEmpty())
        assertEquals(setOf(unknown.shownKey), store.getShownMessageIds(UID))
    }

    @Test
    fun `a type without a notification is handled even without the permission`() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val unknown = SystemMessage("m1", "something_new")

        notifier.notifyNewMessages(UID, listOf(unknown), complete = true)

        assertEquals(setOf(unknown.shownKey), store.getShownMessageIds(UID))
    }

    @Test
    fun `a repeated request with the same id and a new time is shown again`() {
        val first = SystemMessage("role", "role_request", mapOf("childUid" to "kid", "childNickname" to "Mari"), timestamp = 1L)
        notifier.notifyNewMessages(UID, listOf(first), complete = true)
        manager.cancelAll()

        notifier.notifyNewMessages(UID, listOf(first.copy(timestamp = 2L)), complete = true)

        assertEquals(1, posted().size)
        assertEquals(setOf("role@2"), store.getShownMessageIds(UID))
    }

    @Test
    fun `a message held back by a missing permission is posted once the permission is granted`() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val removal = SystemMessage("m1", "removal")

        notifier.notifyNewMessages(UID, listOf(removal), complete = true)

        assertTrue(posted().isEmpty())
        assertTrue(store.getShownMessageIds(UID).isEmpty())

        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.notifyNewMessages(UID, listOf(removal), complete = true)

        assertEquals(1, posted().size)
        assertEquals(setOf(removal.shownKey), store.getShownMessageIds(UID))
    }

    @Test
    fun `only a server snapshot forgets the keys of messages that are gone`() {
        val old = SystemMessage("m1", "removal")
        val new = SystemMessage("m2", "role_denied")
        notifier.notifyNewMessages(UID, listOf(old), complete = true)

        notifier.notifyNewMessages(UID, listOf(new), complete = false)
        assertEquals(setOf(old.shownKey, new.shownKey), store.getShownMessageIds(UID))

        notifier.notifyNewMessages(UID, listOf(new), complete = true)
        assertEquals(setOf(new.shownKey), store.getShownMessageIds(UID))
        assertEquals(2, posted().size)
    }

    @Test
    fun `tapping a system message opens seaded through the single-top launch path`() {
        val kinds = listOf("role_request", "delete_request", "delete_approved", "child_deletion_approved", "removal", "role_denied")
        notifier.notifyNewMessages(UID, kinds.mapIndexed { i, type -> SystemMessage("m$i", type, mapOf("childUid" to "kid")) }, complete = true)

        assertEquals(kinds.size, posted().size)
        kinds.forEach { type ->
            val kind = checkNotNull(systemNotificationKind(type))
            val notification = checkNotNull(shadowOf(manager).getNotification("kid", kind.id))
            assertEquals(NotificationChannels.SYSTEM_CHANNEL_ID, notification.channelId)
            assertEquals("the app's own small icon", R.drawable.ic_notification, notification.smallIcon.resId)
            val tap = shadowOf(checkNotNull(notification.contentIntent))
            assertTrue("the tap's PendingIntent is immutable", tap.isImmutable)
            assertTrue(tap.isActivity)
            assertEquals("one PendingIntent per kind", kind.id, tap.requestCode)
            val singleTop = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            assertEquals("a running app gets the tap in onNewIntent", singleTop, tap.savedIntent.flags and singleTop)
            assertEquals(SystemMessageNotifier.ACTION_OPEN_SETTINGS, tap.savedIntent.action)
            val reminderLaunch = checkNotNull(app.packageManager.getLaunchIntentForPackage(app.packageName))
            assertFalse("a reminder PendingIntent with the same request code is a different PendingIntent", tap.savedIntent.filterEquals(reminderLaunch))
            val request = launchNavigationOf(tap.savedIntent)
            assertEquals(LaunchNavigation.Settings, request)
            assertEquals(NavSection.SETTINGS, checkNotNull(request).target().section)
        }
    }

    private companion object {
        const val UID = "parent"
    }
}
