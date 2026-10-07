package ee.nano.notification

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch

internal suspend fun completeBootRescheduling(
    reschedule: suspend () -> Unit,
    onFailure: (Throwable) -> Unit,
    finish: () -> Unit
) {
    try {
        reschedule()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        onFailure(error)
    } finally {
        finish()
    }
}

internal suspend fun rescheduleAfterBoot(appContext: Context) {
    MedicationReminderScheduler.rescheduleAllRemindersGated(appContext)
    ReminderSyncRoles.account?.rescheduleSyncedReminders()
}

internal val RESCHEDULE_ACTIONS: Set<String> = setOf(
    Intent.ACTION_BOOT_COMPLETED,
    Intent.ACTION_MY_PACKAGE_REPLACED,
    "android.intent.action.QUICKBOOT_POWERON",
    "com.htc.intent.action.QUICKBOOT_POWERON",
    Intent.ACTION_TIME_CHANGED,
    Intent.ACTION_TIMEZONE_CHANGED,
    AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED
)

@OptIn(ExperimentalCoroutinesApi::class)
class BootReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in RESCHEDULE_ACTIONS) return

        AppLog.d(TAG) { "Re-scheduling medication reminders on action: $action" }
        val scope = ReminderCoroutines.scope
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        scope.launch(start = CoroutineStart.ATOMIC) {
            completeBootRescheduling(
                reschedule = { rescheduleAfterBoot(appContext) },
                onFailure = { error ->
                    AppLog.w(TAG, "Boot reminder rescheduling failed", error)
                },
                finish = pendingResult::finish
            )
        }
    }

    companion object {
        private const val TAG = "BootReminderReceiver"
    }
}
