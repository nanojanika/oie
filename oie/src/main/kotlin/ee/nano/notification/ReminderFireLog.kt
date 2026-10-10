package ee.nano.notification

import android.content.Context
import ee.nano.util.AppLog

internal object ReminderFireLog {

    internal const val PREFS = "medication_reminder_fire_log"
    private const val TAG = "ReminderFireLog"

    fun record(context: Context, targetUid: String?, alarmEntryId: Long, triggerMillis: Long) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putLong(key(targetUid, alarmEntryId), triggerMillis)
                .apply()
        } catch (e: Exception) {
            AppLog.w(TAG, "Could not record a delivered reminder", e)
        }
    }

    fun lastFired(context: Context, targetUid: String?, alarmEntryId: Long): Long? = try {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getLong(key(targetUid, alarmEntryId), NONE)
            .takeIf { it != NONE }
    } catch (e: Exception) {
        AppLog.w(TAG, "Could not read a delivered reminder", e)
        null
    }

    private fun key(targetUid: String?, alarmEntryId: Long): String =
        "${targetUid?.takeIf { it.isNotBlank() } ?: "self"}|$alarmEntryId"

    private const val NONE = Long.MIN_VALUE
}
