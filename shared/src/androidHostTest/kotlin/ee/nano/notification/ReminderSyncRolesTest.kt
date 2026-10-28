package ee.nano.notification

import ee.nano.testsupport.bindReceiverSyncRoles
import android.app.Application
import androidx.test.core.app.ApplicationProvider
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.startReceiverGraph
import ee.nano.testsupport.stopReceiverGraph
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ReminderSyncRolesTest {

    private lateinit var app: Application
    private val roles = FakeSyncRoles()

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
    }

    @After
    fun tearDown() {
        stopReceiverGraph()
    }

    @Test
    fun `every role is null while no graph is installed`() {
        stopReceiverGraph()

        assertAllNull()
    }

    @Test
    fun `every role is null when the receiver graph binds no sync roles`() {
        startReceiverGraph(app)

        assertAllNull()
    }

    @Test
    fun `every role is the bound instance when they are bound`() {
        startReceiverGraph(app)
        bindRoles()

        assertSame(roles, ReminderSyncRoles.auth)
        assertSame(roles, ReminderSyncRoles.linkedChildren)
        assertSame(roles, ReminderSyncRoles.medicationWrites)
        assertSame(roles, ReminderSyncRoles.account)
    }

    @Test
    fun `a boot reschedule also replans the synced reminders when the roles are bound`() {
        startReceiverGraph(app)
        bindRoles()

        runBlocking { rescheduleAfterBoot() }

        assertEquals(listOf("rescheduleSyncedReminders"), roles.callNames())
    }

    private fun bindRoles() = bindReceiverSyncRoles(roles)

    private fun assertAllNull() {
        assertNull(ReminderSyncRoles.auth)
        assertNull(ReminderSyncRoles.linkedChildren)
        assertNull(ReminderSyncRoles.medicationWrites)
        assertNull(ReminderSyncRoles.account)
    }
}
