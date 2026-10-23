package ee.nano.notification

import android.content.Context

internal class AndroidReminderSyncInstallState(
    context: Context,
    private val marker: InstallReplanMarker,
) : ReminderSyncInstallState {
    private val appContext = context.applicationContext

    override fun isFirstStartForReminders(): Boolean = !marker.isDone()

    override fun exactAlarmGrantWasRevoked(): Boolean = ExactAlarmGrant.revokedSinceLastAlarm(appContext)

    override fun markReminderReplanDone() = marker.markDone()
}

