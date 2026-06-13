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

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MedicationReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TAKEN -> handleTaken(context, intent)
            else         -> handleAlarm(context, intent)
        }
    }

    private fun handleAlarm(context: Context, intent: Intent) {
        val entryId     = intent.getLongExtra(EXTRA_ENTRY_ID, -1L)
        val medName     = intent.getStringExtra(EXTRA_MED_NAME) ?: "Ravim"
        val notes       = intent.getStringExtra(EXTRA_NOTES) ?: ""
        val triggerMs   = intent.getLongExtra(EXTRA_TRIGGER_MS, System.currentTimeMillis())

        if (entryId < 0) return

        val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel(notifManager)

        val takenIntent = Intent(context, MedicationReminderReceiver::class.java).apply {
            action = ACTION_TAKEN
            putExtra(EXTRA_ENTRY_ID, entryId)
        }
        val takenPending = PendingIntent.getBroadcast(
            context,
            (entryId + 10_000).toInt(),
            takenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val appLaunchPending = context.packageManager
            .getLaunchIntentForPackage(context.packageName)
            ?.let { launchIntent ->
                PendingIntent.getActivity(
                    context, 0, launchIntent,
                    PendingIntent.FLAG_IMMUTABLE
                )
            }

        val bodyText = notes.ifBlank { "Aeg ravimit võtta" }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(medName)
            .setContentText(bodyText)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .apply { if (appLaunchPending != null) setContentIntent(appLaunchPending) }
            .addAction(
                android.R.drawable.checkbox_on_background,
                "Võetud",
                takenPending
            )
            .build()

        notifManager.notify(entryId.toInt(), notification)
        Log.d(TAG, "Notification shown for entry $entryId")

        val scope = CoroutineScope(Dispatchers.IO)
        scope.launch {
            try {
                val db      = DiaryDatabase.getInstance(context)
                val dao     = db.diaryDao()
                val entries = dao.getActiveMedicationEntries()
                val entry   = entries.find { it.id == entryId } ?: return@launch
                val records = dao.getAllMedicationsOnce().associateBy { it.id }
                val name    = records[entry.medicationId]?.name ?: medName
                MedicationReminderScheduler.scheduleNextReminder(context, entry, name, triggerMs)
            } catch (e: Exception) {
                Log.w(TAG, "Re-schedule after alarm failed: ${e.message}")
            }
        }
    }

    private fun handleTaken(context: Context, intent: Intent) {
        val entryId = intent.getLongExtra(EXTRA_ENTRY_ID, -1L)
        if (entryId < 0) return

        val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notifManager.cancel(entryId.toInt())

        val scope = CoroutineScope(Dispatchers.IO)
        scope.launch {
            try {
                val db    = DiaryDatabase.getInstance(context)
                val dao   = db.diaryDao()
                val today = java.util.Calendar.getInstance().let { c ->
                    "%04d-%02d-%02d".format(
                        c.get(java.util.Calendar.YEAR),
                        c.get(java.util.Calendar.MONTH) + 1,
                        c.get(java.util.Calendar.DAY_OF_MONTH)
                    )
                }
                val existing = dao.getMedicationTakenLogForDate(entryId, today)
                if (existing == null) {
                    dao.insertMedicationTakenLog(
                        MedicationTakenLog(medicationEntryId = entryId, date = today)
                    )
                    Log.d(TAG, "Marked entry $entryId as taken for $today")
                }
            } catch (e: Exception) {
                Log.w(TAG, "handleTaken failed: ${e.message}")
            }
        }
    }

    private fun ensureChannel(manager: NotificationManager) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Ravimi meeldetuletused",
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        description = "Meeldetuletused planeeritud ravimite võtmiseks"
                    }
                )
            }
        }
    }

    companion object {
        private const val TAG = "MedReminderReceiver"

        const val CHANNEL_ID      = "medication_reminders"
        const val ACTION_TAKEN    = "ee.nano.MEDICATION_TAKEN"

        const val EXTRA_ENTRY_ID   = "entryId"
        const val EXTRA_MED_NAME   = "medicationName"
        const val EXTRA_NOTES      = "notes"
        const val EXTRA_TRIGGER_MS = "triggerMs"
    }
}
