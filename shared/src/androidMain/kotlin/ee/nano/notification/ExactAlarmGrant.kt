package ee.nano.notification

import android.app.AlarmManager
import android.content.Context
import android.os.Build

internal object ExactAlarmGrant {

    internal const val PREFS = "exact_alarm_grant"
    private const val KEY_ALLOWED = "allowed"

    fun allowed(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() ?: true
    }

    fun record(context: Context, allowed: Boolean) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_ALLOWED) || prefs.getBoolean(KEY_ALLOWED, allowed) != allowed) {
            prefs.edit().putBoolean(KEY_ALLOWED, allowed).apply()
        }
    }

    fun revokedSinceLastAlarm(context: Context): Boolean {
        val appContext = context.applicationContext
        val wasAllowed = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ALLOWED, false)
        val allowedNow = allowed(appContext)
        record(appContext, allowedNow)
        return wasAllowed && !allowedNow
    }
}

