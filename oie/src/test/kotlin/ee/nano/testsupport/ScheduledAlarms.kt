package ee.nano.testsupport

import android.app.PendingIntent
import org.robolectric.shadows.ShadowAlarmManager.ScheduledAlarm

@Suppress("DEPRECATION")
val ScheduledAlarm.pendingIntent: PendingIntent
    get() = checkNotNull(operation) { "the alarm has a listener, not a PendingIntent" }
