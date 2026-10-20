package ee.nano.notification

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.local.DiaryDatabase
import ee.nano.domain.sync.AccountCommands
import ee.nano.domain.sync.LinkedChildrenData
import ee.nano.domain.sync.MedicationRemoteWrites
import ee.nano.domain.sync.SyncAuthState
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.startReceiverKoin
import ee.nano.testsupport.stopReceiverKoin
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.loadKoinModules
import org.koin.core.context.stopKoin
import org.koin.dsl.binds
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ReminderSyncRolesTest {

    private lateinit var app: Application
    private val roles = FakeSyncRoles()

    @Before
    fun setUp() {
        DiaryDatabase.resetInstanceForTests()
        app = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        stopReceiverKoin()
        DiaryDatabase.resetInstanceForTests()
    }

    @Test
    fun `every role is null while koin is not running`() {
        stopKoin()

        assertAllNull()
    }

    @Test
    fun `every role is null when koin binds no sync roles`() {
        startReceiverKoin(app)

        assertAllNull()
    }

    @Test
    fun `every role is the bound instance when koin binds them`() {
        startReceiverKoin(app)
        bindRoles()

        assertSame(roles, ReminderSyncRoles.auth)
        assertSame(roles, ReminderSyncRoles.linkedChildren)
        assertSame(roles, ReminderSyncRoles.medicationWrites)
        assertSame(roles, ReminderSyncRoles.account)
    }

    @Test
    fun `a boot reschedule also replans the synced reminders when the roles are bound`() {
        startReceiverKoin(app)
        bindRoles()

        runBlocking { rescheduleAfterBoot() }

        assertEquals(listOf("rescheduleSyncedReminders"), roles.callNames())
    }

    private fun bindRoles() = loadKoinModules(module {
        single { roles } binds arrayOf(SyncAuthState::class, LinkedChildrenData::class, MedicationRemoteWrites::class, AccountCommands::class)
    })

    private fun assertAllNull() {
        assertNull(ReminderSyncRoles.auth)
        assertNull(ReminderSyncRoles.linkedChildren)
        assertNull(ReminderSyncRoles.medicationWrites)
        assertNull(ReminderSyncRoles.account)
    }
}
