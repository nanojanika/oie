package ee.nano.notification

internal class IosReminderSyncInstallState(private val marker: InstallReplanMarker) : ReminderSyncInstallState {
    override fun isFirstStartForReminders(): Boolean = !marker.isDone()

    override fun exactAlarmGrantWasRevoked(): Boolean = false

    override fun markReminderReplanDone() = marker.markDone()
}
