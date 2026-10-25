package ee.nano.app

import android.app.Application
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import ee.nano.data.local.DiaryDatabase
import ee.nano.di.androidPlatformModule
import ee.nano.di.coroutineModule
import ee.nano.di.databaseModule
import ee.nano.di.medicationModule
import ee.nano.di.profileModule
import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.NavSection
import ee.nano.domain.enum.ReminderType
import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.notification.MedicationReminderReceiver
import ee.nano.notification.MedicationReminderScheduler
import ee.nano.notification.ReminderPayload
import ee.nano.sync.SystemNotificationContract
import ee.nano.testsupport.RobolectricSdk
import ee.nano.ui.navigation.LaunchNavigation
import ee.nano.ui.navigation.LaunchNavigationEffect
import ee.nano.ui.navigation.LaunchTarget
import ee.nano.ui.navigation.target
import ee.nano.util.DefaultClock
import ee.nano.util.IClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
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
    fun `a posted reminder's tap opens the diary's medications for its person`() {
        val app = RuntimeEnvironment.getApplication()
        startReceiverKoin(app)
        try {
            MedicationReminderReceiver().showNotification(app, reminderPayload())
            val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val tap = shadowOf(shadowOf(manager).allNotifications.single().contentIntent).savedIntent

            val singleTop = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            assertEquals("a tap on a running app arrives in onNewIntent", singleTop, tap.flags and singleTop)
            val request = checkNotNull(launchNavigationOf(tap))
            assertEquals(LaunchNavigation.DiaryMedication(targetUid = "child-uid", entryId = 7L), request)
            assertEquals(LaunchTarget(NavSection.DIARY, DiarySubTab.MEDICATION, selectsPerson = true, personUid = "child-uid"), request.target())
        } finally {
            stopReceiverKoin()
        }
    }

    @Test
    fun `the user's own reminder selects the user`() {
        val own = Intent(Intent.ACTION_MAIN)
            .putExtra(MedicationReminderReceiver.EXTRA_GOTO_DIARY_MED, true)
            .putExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, 3L)

        val request = checkNotNull(launchNavigationOf(own))
        assertEquals(LaunchNavigation.DiaryMedication(targetUid = null, entryId = 3L), request)
        assertNull(request.target().personUid)
    }

    @Test
    fun `a system-message tap opens seaded once and its extra is stripped after handling`() {
        fun settingsTap() = Intent(SystemNotificationContract.ACTION_OPEN_SETTINGS)
            .putExtra(SystemNotificationContract.EXTRA_OPEN_SETTINGS, true)
        val tap = settingsTap()
        assertEquals(LaunchTarget(NavSection.SETTINGS), checkNotNull(launchNavigationOf(tap)).target())

        start(Host(tap, null))
        assertEquals(listOf<LaunchNavigation>(LaunchNavigation.Settings), navigations)
        assertNull(launchNavigationOf(checkNotNull(host).intent))

        recreate(checkNotNull(host).intent)
        assertEquals("a recreation does not open Seaded again", 1, navigations.size)

        checkNotNull(host).newIntent(settingsTap())
        compose.waitForIdle()
        assertEquals("a second tap on the running app opens Seaded again", 2, navigations.size)
    }

    @Test
    fun `main activity is single top so a repeated tap arrives in onNewIntent`() {
        val context = RuntimeEnvironment.getApplication()
        val info = context.packageManager.getActivityInfo(ComponentName(context, MainActivity::class.java), 0)
        assertEquals(ActivityInfo.LAUNCH_SINGLE_TOP, info.launchMode)
    }

    private fun reminderPayload() = ReminderPayload(
        entryId = 7L, medicationId = 1L, medicationName = "", notes = "", triggerMillis = 0L,
        targetUid = "child-uid", targetName = "Mia", isSnooze = false, reminderType = ReminderType.entries.first(),
        reminderTime = "08:00", intervalDays = 1, weekdays = "", startDate = null, endDate = null, remoteId = null,
        isCustom = false
    )

    private fun startReceiverKoin(app: Application, clock: IClock = DefaultClock()) {
        stopKoin()
        startKoin {
            androidContext(app)
            modules(
                coroutineModule, databaseModule, profileModule, medicationModule,
                module { singleOf(::MedicationReminderScheduler) { bind<IMedicationReminderScheduler>() } },
                androidPlatformModule(
                    app,
                    BuildFlags(debug = true, useFirebaseEmulators = false, firebaseEmulatorHost = "", firebaseDebugProduction = false),
                ),
                module { single { clock } },
            )
        }
    }

    private fun stopReceiverKoin() {
        GlobalContext.getOrNull()?.getOrNull<CoroutineScope>()?.let { scope ->
            runBlocking { withTimeout(10_000) { scope.coroutineContext[Job]?.cancelAndJoin() } }
        }
        GlobalContext.getOrNull()?.let { koin -> runCatching { koin.getOrNull<DiaryDatabase>()?.close() } }
        stopKoin()
    }
}
