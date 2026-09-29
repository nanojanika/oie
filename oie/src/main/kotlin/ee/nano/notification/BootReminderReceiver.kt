package ee.nano.notification

import android.content.BroadcastReceiver
import ee.nano.app.OieApp
import android.content.Context
import android.content.Intent
import ee.nano.util.AppLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
    if (DatabaseUpdateNotice.openOrNotify(appContext) != null) {
        MedicationReminderScheduler.rescheduleAllRemindersAndAwait(appContext)
    }
    (appContext as? OieApp)?.syncService?.rescheduleSyncedReminders()
}

internal val RESCHEDULE_ACTIONS: Set<String> = setOf(
    Intent.ACTION_BOOT_COMPLETED,
    Intent.ACTION_MY_PACKAGE_REPLACED,
    "android.intent.action.QUICKBOOT_POWERON",
    "com.htc.intent.action.QUICKBOOT_POWERON",
    Intent.ACTION_TIME_CHANGED,
    Intent.ACTION_TIMEZONE_CHANGED
)

class BootReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in RESCHEDULE_ACTIONS) return

        AppLog.d(TAG) { "Re-scheduling medication reminders on action: $action" }
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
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
