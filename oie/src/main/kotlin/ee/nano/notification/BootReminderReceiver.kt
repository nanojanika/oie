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
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        Log.d(TAG, "Boot completed — re-scheduling medication reminders")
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
