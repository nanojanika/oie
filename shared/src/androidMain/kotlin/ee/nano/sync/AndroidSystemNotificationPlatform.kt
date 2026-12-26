package ee.nano.sync

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import ee.nano.notification.NotificationChannels
import ee.nano.notification.reminderLanguage
import ee.nano.shared.R

internal class AndroidSystemNotificationPlatform(context: Context) : SystemNotificationPlatform {
    private val context = context.applicationContext

    override fun show(id: Int, title: String, body: String, tag: String?): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        NotificationChannels.ensureSystem(context, reminderLanguage(), renameExisting = false)
        val notification = NotificationCompat.Builder(context, NotificationChannels.SYSTEM_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openSettingsIntent(id))
            .build()
        (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(tag, id, notification)
        return true
    }

    private fun openSettingsIntent(id: Int): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.apply {
                action = SystemNotificationContract.ACTION_OPEN_SETTINGS
                putExtra(SystemNotificationContract.EXTRA_OPEN_SETTINGS, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            ?.let { PendingIntent.getActivity(context, id, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) }
}

