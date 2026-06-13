package ee.nano.notification

import ee.nano.util.*
import ee.nano.ui.theme.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.analysis.*
import ee.nano.data.local.*
import ee.nano.data.remote.*
import ee.nano.sync.*
import ee.nano.sync.firestore.*
import ee.nano.notification.*
import ee.nano.ui.common.*
import ee.nano.ui.navigation.*
import ee.nano.ui.oie.*
import ee.nano.ui.diary.*
import ee.nano.ui.analysis.*
import ee.nano.ui.settings.*
import ee.nano.ui.auth.*
import ee.nano.app.*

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
