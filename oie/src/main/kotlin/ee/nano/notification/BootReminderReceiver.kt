package ee.nano.notification



import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

class BootReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        Log.d(TAG, "Boot completed — re-scheduling medication reminders")
        MedicationReminderScheduler.rescheduleAllReminders(context)
    }

    companion object {
        private const val TAG = "BootReminderReceiver"
    }
}
