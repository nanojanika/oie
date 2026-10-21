package ee.nano.notification

import ee.nano.data.local.KeyValueStore
import ee.nano.util.AppLog

internal const val REMINDER_FIRE_LOG_PREFS = "medication_reminder_fire_log"

internal object ReminderFireLog {

    internal const val PREFS = REMINDER_FIRE_LOG_PREFS
    private const val TAG = "ReminderFireLog"

    fun record(store: KeyValueStore, targetUid: String?, alarmEntryId: Long, triggerMillis: Long) {
        try {
            store.edit { putLong(key(targetUid, alarmEntryId), triggerMillis) }
        } catch (e: Exception) {
            AppLog.w(TAG, "Could not record a delivered reminder", e)
        }
    }

    fun lastFired(store: KeyValueStore, targetUid: String?, alarmEntryId: Long): Long? = try {
        store.getLong(key(targetUid, alarmEntryId), NONE)
            .takeIf { it != NONE }
    } catch (e: Exception) {
        AppLog.w(TAG, "Could not read a delivered reminder", e)
        null
    }

    fun forget(store: KeyValueStore, targetUid: String?, alarmEntryId: Long) {
        try {
            store.edit { remove(key(targetUid, alarmEntryId)) }
        } catch (e: Exception) {
            AppLog.w(TAG, "Could not forget a delivered reminder", e)
        }
    }

    fun forgetPerson(store: KeyValueStore, targetUid: String?) {
        if (targetUid.isNullOrBlank()) return
        try {
            val prefix = personPrefix(targetUid)
            val keys = store.all().keys.filter { it.startsWith(prefix) }
            if (keys.isNotEmpty()) store.edit { keys.forEach { remove(it) } }
        } catch (e: Exception) {
            AppLog.w(TAG, "Could not forget a person's delivered reminders", e)
        }
    }

    fun clear(store: KeyValueStore) {
        try {
            store.edit { clear() }
        } catch (e: Exception) {
            AppLog.w(TAG, "Could not clear the delivered reminders", e)
        }
    }

    private fun personPrefix(targetUid: String?): String = "${targetUid?.takeIf { it.isNotBlank() } ?: "self"}|"

    private fun key(targetUid: String?, alarmEntryId: Long): String = "${personPrefix(targetUid)}$alarmEntryId"

    private const val NONE = Long.MIN_VALUE
}
