package ee.nano.ui.diary

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import ee.nano.util.AppLog

@Composable
internal actual fun rememberReminderPlatformChecker(): () -> ReminderPlatformStatus {
    val context = LocalContext.current
    return remember(context) { { reminderPlatformStatus(context) } }
}

@Composable
internal actual fun rememberNotificationPermissionRequester(onResult: (Boolean) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission(), onResult)
    return { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) }
}

@Composable
internal actual fun rememberNotificationSettingsOpener(): () -> Unit {
    val context = LocalContext.current
    return remember(context) { { openNotificationSettings(context) } }
}

@Composable
internal actual fun rememberExactAlarmSettingsOpener(): () -> Unit {
    val context = LocalContext.current
    return remember(context) { { openExactAlarmSettings(context) } }
}

internal fun reminderPlatformStatus(context: Context): ReminderPlatformStatus {
    val needsRuntimePermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val granted = !needsRuntimePermission ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val activity = context.findActivity()
    val showRationale = needsRuntimePermission && !granted && activity != null &&
        ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS)
    return ReminderPlatformStatus(
        permissionGranted = granted,
        showRationale = showRationale,
        notificationsAvailable = medicationNotificationsAvailable(context),
        exactAlarmsAllowed = exactAlarmsAllowed(context),
    )
}

private fun exactAlarmsAllowed(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        (context.getSystemService(AlarmManager::class.java)?.canScheduleExactAlarms() ?: true)

internal fun medicationNotificationsAvailable(context: Context): Boolean {
    if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return false
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return true
    val manager = context.getSystemService(NotificationManager::class.java) ?: return false
    val channel = manager.getNotificationChannel(MEDICATION_CHANNEL_ID) ?: return true
    if (channel.importance == NotificationManager.IMPORTANCE_NONE) return false
    val group = channel.group
    return group == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.P ||
        manager.getNotificationChannelGroup(group)?.isBlocked != true
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current != null) {
        if (current is Activity) return current
        val base = (current as? ContextWrapper)?.baseContext
        current = if (base === current) null else base
    }
    return null
}

private fun Context.appDetailsSettingsIntent(): Intent =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))

internal fun openNotificationSettings(context: Context) {
    val primary = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else context.appDetailsSettingsIntent()
    context.startSettings(primary, context.appDetailsSettingsIntent())
}

internal fun openExactAlarmSettings(context: Context) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    context.startSettings(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", context.packageName, null)))
}

private fun Context.startSettings(vararg intents: Intent) {
    val newTask = findActivity() == null
    for (intent in intents) {
        if (newTask) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
            return
        } catch (error: ActivityNotFoundException) {
            AppLog.w(TAG, "No settings screen for ${intent.action}", error)
        } catch (error: SecurityException) {
            AppLog.w(TAG, "Settings screen refused for ${intent.action}", error)
        }
    }
}

private const val MEDICATION_CHANNEL_ID = "medication_reminders"
private const val TAG = "NotificationPermission"
