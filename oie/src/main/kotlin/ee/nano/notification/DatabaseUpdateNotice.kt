package ee.nano.notification

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ee.nano.data.local.DiaryDatabase
import ee.nano.util.AppLog
import ee.nano.util.AppStrings

object DatabaseUpdateNotice {
    const val NOTIFICATION_TAG = "database_update"
    const val NOTIFICATION_ID = 1

    fun openOrNotify(
        context: Context,
        open: (Context) -> DiaryDatabase = ::openDiaryDatabase
    ): DiaryDatabase? {
        val db = try {
            open(context)
        } catch (e: Exception) {
            AppLog.w(TAG, "Diary database could not be opened", e)
            if (needsUpdate(e)) runCatching { show(context) }.onFailure { AppLog.w(TAG, "Database update notice failed", it) }
            return null
        }
        runCatching { clear(context) }
        return db
    }

    internal fun needsUpdate(error: Exception): Boolean = error is IllegalStateException

    fun show(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            AppLog.w(TAG, "Database update notice not shown: notification permission missing")
            return
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) {
            AppLog.w(TAG, "Database update notice not shown: notifications are turned off")
            return
        }
        val lang = reminderLanguage()
        NotificationChannels.ensureMedication(context, lang, renameExisting = false)
        val body = AppStrings.get("notif.db_update_body", lang)
        val notification = NotificationCompat.Builder(context, MedicationReminderReceiver.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(AppStrings.get("notif.db_update_title", lang))
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setOngoing(true)
            .setAutoCancel(false)
            .setOnlyAlertOnce(true)
            .apply { launchIntent(context)?.let { setContentIntent(it) } }
            .build()
        manager(context)?.notify(NOTIFICATION_TAG, NOTIFICATION_ID, notification)
    }

    fun clear(context: Context) {
        manager(context)?.cancel(NOTIFICATION_TAG, NOTIFICATION_ID)
    }

    private fun launchIntent(context: Context): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP) }
            ?.let { PendingIntent.getActivity(context, NOTIFICATION_ID, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) }

    private fun manager(context: Context): NotificationManager? =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    private fun openDiaryDatabase(context: Context): DiaryDatabase =
        DiaryDatabase.getInstance(context).also { it.openHelper.writableDatabase }

    private const val TAG = "DatabaseUpdateNotice"
}
