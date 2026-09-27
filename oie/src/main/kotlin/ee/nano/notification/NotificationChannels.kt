package ee.nano.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

object NotificationChannels {
    const val SYSTEM_CHANNEL_ID = "system_changes"

    fun refresh(context: Context, lang: AppLanguage) {
        ensureMedication(context, lang, renameExisting = true)
        ensureSystem(context, lang, renameExisting = true)
    }

    fun ensureMedication(context: Context, lang: AppLanguage, renameExisting: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!renameExisting && manager.getNotificationChannel(MedicationReminderReceiver.CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                MedicationReminderReceiver.CHANNEL_ID,
                AppStrings.get("notif.med_channel_name", lang),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = AppStrings.get("notif.med_channel_desc", lang)
                enableLights(true)
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
    }

    fun ensureSystem(context: Context, lang: AppLanguage, renameExisting: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!renameExisting && manager.getNotificationChannel(SYSTEM_CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                SYSTEM_CHANNEL_ID,
                AppStrings.get("notif.system_channel_name", lang),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = AppStrings.get("notif.system_channel_desc", lang) }
        )
    }
}
