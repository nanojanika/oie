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
import androidx.room3.useReaderConnection
import ee.nano.R
import ee.nano.data.local.DiaryDatabase
import ee.nano.domain.enum.DatabaseOpenFailure
import ee.nano.util.AppLanguage
import ee.nano.util.AppLog
import ee.nano.util.AppStrings
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import kotlinx.coroutines.runBlocking

object DatabaseUpdateNotice {
    const val NOTIFICATION_TAG = "database_update"
    const val NOTIFICATION_ID = 1

    fun openOrNotify(context: Context, open: (Context) -> DiaryDatabase = ::openDiaryDatabase): DiaryDatabase? =
        (openForResult(context, open) as? DatabaseOpenResult.Opened)?.db

    internal fun needsUpdate(error: Exception): Boolean =
        error is IllegalStateException && !error.message.orEmpty().startsWith(ROOM_LOCK_FAILURE)

    internal const val ROOM_LOCK_FAILURE = "Unable to open database"

    fun show(context: Context, failure: DatabaseOpenFailure) {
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
        val body = AppStrings.get(failure.bodyKey, lang)
        val notification = NotificationCompat.Builder(context, channelFor(context, lang))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(AppStrings.get(failure.titleKey, lang))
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

    internal fun channelFor(context: Context, lang: AppLanguage): String {
        NotificationChannels.ensureSystem(context, lang, renameExisting = false)
        if (!NotificationChannels.isBlocked(context, NotificationChannels.SYSTEM_CHANNEL_ID)) return NotificationChannels.SYSTEM_CHANNEL_ID
        NotificationChannels.ensureMedication(context, lang, renameExisting = false)
        if (NotificationChannels.isBlocked(context, MedicationReminderReceiver.CHANNEL_ID)) {
            AppLog.w(TAG, "Database update notice not shown: both notification channels are blocked")
        }
        return MedicationReminderReceiver.CHANNEL_ID
    }

    fun clear(context: Context) {
        manager(context)?.cancel(NOTIFICATION_TAG, NOTIFICATION_ID)
    }

    private fun launchIntent(context: Context): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.apply {
                action = ACTION_OPEN_APP
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            ?.let { PendingIntent.getActivity(context, NOTIFICATION_ID, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) }

    private fun manager(context: Context): NotificationManager? =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

    private fun openDiaryDatabase(context: Context): DiaryDatabase =
        DiaryDatabase.getInstance(context).also { db ->
            uninterruptibly { runBlocking { db.useReaderConnection { it.usePrepared("PRAGMA user_version") { version -> version.step() } } } }
        }

    internal fun <T> uninterruptibly(block: () -> T): T {
        val task = FutureTask(block)
        Thread(task, "pollen-diary-open").start()
        var interrupted = false
        try {
            while (true) {
                try {
                    return task.get()
                } catch (_: InterruptedException) {
                    interrupted = true
                } catch (e: ExecutionException) {
                    throw e.cause ?: e
                }
            }
        } finally {
            if (interrupted) Thread.currentThread().interrupt()
        }
    }

    private const val ACTION_OPEN_APP = "ee.nano.action.OPEN_FROM_DATABASE_NOTICE"
    private const val TAG = "DatabaseUpdateNotice"

    fun openForResult(context: Context, open: (Context) -> DiaryDatabase = ::openDiaryDatabase): DatabaseOpenResult {
        val db = try {
            open(context)
        } catch (e: Exception) {
            AppLog.w(TAG, "Diary database could not be opened", e)
            val failure = failureOf(e)
            runCatching { show(context, failure) }.onFailure { AppLog.w(TAG, "Database update notice failed", it) }
            return DatabaseOpenResult.Failed(failure)
        }
        runCatching { clear(context) }.onFailure { AppLog.w(TAG, "Clearing the database update notice failed", it) }
        return DatabaseOpenResult.Opened(db)
    }
}

sealed interface DatabaseOpenResult {
    data class Opened(val db: DiaryDatabase) : DatabaseOpenResult
    data class Failed(val failure: DatabaseOpenFailure) : DatabaseOpenResult
}

internal fun failureOf(error: Exception): DatabaseOpenFailure =
    if (DatabaseUpdateNotice.needsUpdate(error)) DatabaseOpenFailure.NEEDS_UPDATE else DatabaseOpenFailure.CANNOT_OPEN
