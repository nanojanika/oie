package ee.nano.notification

import android.content.Context
import ee.nano.data.local.KeyValueStore
import ee.nano.data.local.keyValueStore

private fun Context.fireLog(): KeyValueStore = keyValueStore(ReminderFireLog.PREFS)

internal fun ReminderFireLog.record(context: Context, targetUid: String?, alarmEntryId: Long, triggerMillis: Long) =
    record(context.fireLog(), targetUid, alarmEntryId, triggerMillis)

internal fun ReminderFireLog.lastFired(context: Context, targetUid: String?, alarmEntryId: Long): Long? =
    lastFired(context.fireLog(), targetUid, alarmEntryId)

internal fun ReminderFireLog.forget(context: Context, targetUid: String?, alarmEntryId: Long) =
    forget(context.fireLog(), targetUid, alarmEntryId)

internal fun ReminderFireLog.forgetPerson(context: Context, targetUid: String?) =
    forgetPerson(context.fireLog(), targetUid)

internal fun ReminderFireLog.clear(context: Context) = clear(context.fireLog())
