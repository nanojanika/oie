package ee.nano.sync

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import ee.nano.R
import ee.nano.domain.model.SystemMessage
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.notification.NotificationChannels
import ee.nano.util.AppStrings
import ee.nano.util.NicknameKind
import ee.nano.util.displayNickname

internal class SystemMessageNotifier(
    private val context: Context,
    private val profileStore: ISyncProfileStore
) {

    fun notifyNewMessages(uid: String, messages: List<SystemMessage>, complete: Boolean) {
        val shown = profileStore.getShownMessageIds(uid)
        val handled = newMessageNotifications(messages, shown)
            .filter { (msg, name) -> showSystemNotification(msg.type, name, msg.notificationTag) }
            .map { it.first.shownKey }
        profileStore.setShownMessageIds(
            uid,
            nextShownMessageIds(shown, handled, messages.map { it.shownKey }, complete)
        )
    }

    fun showSystemNotification(type: String, name: String = "", childUid: String? = null): Boolean {
        val kind = systemNotificationKind(type) ?: return true
        if (android.os.Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        val lang = profileStore.getLanguage()
        val title = AppStrings.get(kind.titleKey, lang)
        val body = AppStrings.get(kind.bodyKey, lang).replace("{name}", displayNickname(name, NicknameKind.CHILD, lang))
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        NotificationChannels.ensureSystem(context, lang, renameExisting = false)
        val builder = NotificationCompat.Builder(context, NotificationChannels.SYSTEM_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .apply { openSettingsIntent(kind)?.let { setContentIntent(it) } }
        manager.notify(childUid, kind.id, builder.build())
        return true
    }

    private fun openSettingsIntent(kind: SystemNotificationKind): PendingIntent? =
        context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.apply {
                action = ACTION_OPEN_SETTINGS
                putExtra(EXTRA_OPEN_SETTINGS, true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            ?.let { PendingIntent.getActivity(context, kind.id, it, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE) }

    companion object {
        const val EXTRA_OPEN_SETTINGS = "ee.nano.extra.OPEN_SETTINGS"
        const val ACTION_OPEN_SETTINGS = "ee.nano.action.OPEN_SETTINGS"
    }
}

internal data class SystemNotificationKind(val id: Int, val titleKey: String, val bodyKey: String)

internal fun systemNotificationKind(type: String): SystemNotificationKind? = when (type) {
    "role_request" -> SystemNotificationKind(1001, "notif.role_request_title", "notif.role_request_body")
    "delete_request" -> SystemNotificationKind(1002, "notif.delete_request_title", "notif.delete_request_body")
    "delete_approved" -> SystemNotificationKind(1003, "notif.delete_approved_title", "notif.delete_approved_body")
    "child_deletion_approved" -> SystemNotificationKind(1004, "notif.child_deletion_title", "notif.child_deletion_body")
    "removal" -> SystemNotificationKind(1005, "notif.removal_title", "notif.removal_body")
    "role_denied" -> SystemNotificationKind(1006, "notif.role_denied_title", "notif.role_denied_body")
    else -> null
}

internal val SystemMessage.notificationTag: String? get() = payload["childUid"] as? String

internal val SystemMessage.shownKey: String get() = "$id@${timestamp ?: 0L}"

internal fun nextShownMessageIds(previous: Set<String>, shown: List<String>, presentKeys: List<String>, complete: Boolean): Set<String> {
    val all = previous + shown
    return if (complete) all.intersect(presentKeys.toSet()) else all
}

internal fun newMessageNotifications(messages: List<SystemMessage>, seenKeys: Set<String>): List<Pair<SystemMessage, String>> =
    messages.filter { it.shownKey !in seenKeys }.map { msg ->
        msg to when (msg.type) {
            "delete_request", "child_deletion_approved", "role_request" -> msg.payload["childNickname"] as? String ?: ""
            else -> ""
        }
    }
