package ee.nano.notification

import android.content.Context
import androidx.core.content.edit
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

    fun forget(context: Context, targetUid: String?, alarmEntryId: Long) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { remove(key(targetUid, alarmEntryId)) }
        } catch (e: Exception) {
            AppLog.w(TAG, "Could not forget a delivered reminder", e)
        }
    }

    fun forgetPerson(context: Context, targetUid: String?) {
        if (targetUid.isNullOrBlank()) return
        try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val prefix = personPrefix(targetUid)
            val keys = prefs.all.keys.filter { it.startsWith(prefix) }
            if (keys.isNotEmpty()) prefs.edit { keys.forEach { remove(it) } }
        } catch (e: Exception) {
            AppLog.w(TAG, "Could not forget a person's delivered reminders", e)
        }
    }

    fun clear(context: Context) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { clear() }
        } catch (e: Exception) {
            AppLog.w(TAG, "Could not clear the delivered reminders", e)
        }
    }

    private fun personPrefix(targetUid: String?): String = "${targetUid?.takeIf { it.isNotBlank() } ?: "self"}|"

    private fun key(targetUid: String?, alarmEntryId: Long): String = "${personPrefix(targetUid)}$alarmEntryId"

    private const val NONE = Long.MIN_VALUE
}
