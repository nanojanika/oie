package ee.nano.notification

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import ee.nano.testsupport.RobolectricSdk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class ExactAlarmGrantTest {

    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Before
    fun clear() {
        app.getSharedPreferences("exact_alarm_grant", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun `a grant recorded with the last alarm and gone now counts as revoked once`() {
        ExactAlarmGrant.record(app, allowed = true)
        ShadowAlarmManager.setCanScheduleExactAlarms(false)

        assertTrue(ExactAlarmGrant.revokedSinceLastAlarm(app))
        assertFalse("recorded, so the next start does not replan again", ExactAlarmGrant.revokedSinceLastAlarm(app))
    }

    @Test
    fun `no record, a kept grant or a grant never held is not a revocation`() {
        ShadowAlarmManager.setCanScheduleExactAlarms(false)
        assertFalse(ExactAlarmGrant.revokedSinceLastAlarm(app))

        ShadowAlarmManager.setCanScheduleExactAlarms(true)
        ExactAlarmGrant.record(app, allowed = true)
        assertFalse(ExactAlarmGrant.revokedSinceLastAlarm(app))
    }

    @Test
    fun `the boot receiver replans on the exact-alarm grant broadcast`() {
        assertTrue(AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED in RESCHEDULE_ACTIONS)
    }
}
