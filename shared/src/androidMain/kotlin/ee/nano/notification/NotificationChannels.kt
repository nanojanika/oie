package ee.nano.notification

import android.content.Context
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

object NotificationChannels {
    const val SYSTEM_CHANNEL_ID = "system_changes"

    fun refresh(context: Context, lang: AppLanguage) {
        ensureMedication(context, lang, renameExisting = true)
        ensureSystem(context, lang, renameExisting = true)
    }

    fun ensureMedication(context: Context, lang: AppLanguage, renameExisting: Boolean) {
        val manager = NotificationManagerCompat.from(context)
        if (!renameExisting && manager.getNotificationChannelCompat(MedicationReminderReceiver.CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(MedicationReminderReceiver.CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_HIGH)
                .setName(AppStrings.get("notif.med_channel_name", lang))
                .setDescription(AppStrings.get("notif.med_channel_desc", lang))
                .setLightsEnabled(true)
                .setVibrationEnabled(true)
                .build()
        )
    }

    fun isBlocked(context: Context, channelId: String): Boolean =
        NotificationManagerCompat.from(context).getNotificationChannelCompat(channelId)?.importance == NotificationManagerCompat.IMPORTANCE_NONE

    fun ensureSystem(context: Context, lang: AppLanguage, renameExisting: Boolean) {
        val manager = NotificationManagerCompat.from(context)
        if (!renameExisting && manager.getNotificationChannelCompat(SYSTEM_CHANNEL_ID) != null) return
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(SYSTEM_CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(AppStrings.get("notif.system_channel_name", lang))
                .setDescription(AppStrings.get("notif.system_channel_desc", lang))
                .build()
        )
    }
}

