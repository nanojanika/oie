package ee.nano.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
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

class BootReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && 
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON" &&
            action != "com.htc.intent.action.QUICKBOOT_POWERON") return

        Log.d(TAG, "Re-scheduling medication reminders on action: $action")
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            completeBootRescheduling(
                reschedule = {
                    MedicationReminderScheduler.rescheduleAllRemindersAndAwait(appContext)
                },
                onFailure = { error ->
                    Log.w(TAG, "Boot reminder rescheduling failed", error)
                },
                finish = pendingResult::finish
            )
        }
    }

    companion object {
        private const val TAG = "BootReminderReceiver"
    }
}
