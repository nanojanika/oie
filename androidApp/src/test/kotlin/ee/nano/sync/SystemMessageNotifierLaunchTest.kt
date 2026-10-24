package ee.nano.sync

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import ee.nano.app.launchNavigationOf
import ee.nano.data.local.UserProfileStore
import ee.nano.data.local.keyValueStore
import ee.nano.domain.enum.NavSection
import ee.nano.domain.model.SystemMessage
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.notification.NotificationChannels
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.navigation.LaunchNavigation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.reflect.Method

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class SystemMessageNotifierLaunchTest {

    private lateinit var app: Application
    private lateinit var manager: NotificationManager
    private lateinit var store: UserProfileStore
    private lateinit var notifier: Any

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        manager = app.getSystemService(NotificationManager::class.java)
        store = UserProfileStore(app.keyValueStore("user_profile"))
        stopKoin()
        startKoin { modules(module { single<IUserProfileRepository> { store } }) }
        notifier = Shared.notifier(store, Shared.androidPlatform(app))
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @After
    fun tearDown() {
        stopKoin()
    }

    private fun posted(): List<Notification> = shadowOf(manager).allNotifications

    @Test
    fun `tapping a system message opens seaded through the single-top launch path`() {
        val kinds = listOf("role_request", "delete_request", "delete_approved", "child_deletion_approved", "removal", "role_denied")
        Shared.notifyNewMessages(notifier, UID, kinds.mapIndexed { i, type -> SystemMessage("m$i", type, mapOf("childUid" to "kid")) }, complete = true)

        assertEquals(kinds.size, posted().size)
        kinds.forEach { type ->
            val kindId = checkNotNull(Shared.systemNotificationKindId(type))
            val notification = checkNotNull(shadowOf(manager).getNotification("kid", kindId))
            assertEquals(NotificationChannels.SYSTEM_CHANNEL_ID, notification.channelId)
            assertEquals("the app's own small icon", ee.nano.shared.R.drawable.ic_notification, notification.smallIcon.resId)
            val tap = shadowOf(checkNotNull(notification.contentIntent))
            assertTrue("the tap's PendingIntent is immutable", tap.isImmutable)
            assertTrue(tap.isActivity)
            assertEquals("one PendingIntent per kind", kindId, tap.requestCode)
            val singleTop = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            assertEquals("a running app gets the tap in onNewIntent", singleTop, tap.savedIntent.flags and singleTop)
            assertEquals(SystemNotificationContract.ACTION_OPEN_SETTINGS, tap.savedIntent.action)
            val reminderLaunch = checkNotNull(app.packageManager.getLaunchIntentForPackage(app.packageName))
            assertFalse("a reminder PendingIntent with the same request code is a different PendingIntent", tap.savedIntent.filterEquals(reminderLaunch))
            val request = launchNavigationOf(tap.savedIntent)
            assertEquals(LaunchNavigation.Settings, request)
            assertEquals(NavSection.SETTINGS, Shared.targetSection(checkNotNull(request)))
        }
    }

    private object Shared {
        private fun Class<*>.method(name: String): Method =
            methods.single { it.name == name || it.name.startsWith(name + "$") }

        fun androidPlatform(context: Context): SystemNotificationPlatform =
            Class.forName("ee.nano.sync.AndroidSystemNotificationPlatform")
                .getConstructor(Context::class.java)
                .newInstance(context) as SystemNotificationPlatform

        fun notifier(store: ISyncProfileStore, platform: SystemNotificationPlatform): Any =
            Class.forName("ee.nano.sync.SystemMessageNotifier")
                .getConstructor(ISyncProfileStore::class.java, SystemNotificationPlatform::class.java)
                .newInstance(store, platform)

        fun notifyNewMessages(notifier: Any, uid: String, messages: List<SystemMessage>, complete: Boolean) {
            notifier.javaClass.method("notifyNewMessages").invoke(notifier, uid, messages, complete)
        }

        fun systemNotificationKindId(type: String): Int? {
            val kind = Class.forName("ee.nano.sync.SystemMessageNotifierKt").method("systemNotificationKind").invoke(null, type)
                ?: return null
            return kind.javaClass.method("getId").invoke(kind) as Int
        }

        fun targetSection(request: LaunchNavigation): NavSection {
            val target = checkNotNull(Class.forName("ee.nano.ui.navigation.LaunchNavigationKt").method("target").invoke(null, request))
            return target.javaClass.method("getSection").invoke(target) as NavSection
        }
    }

    private companion object {
        const val UID = "parent"
    }
}
