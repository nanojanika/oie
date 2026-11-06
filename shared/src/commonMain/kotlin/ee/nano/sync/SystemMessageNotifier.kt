package ee.nano.sync

import ee.nano.data.remote.FirestoreFields
import ee.nano.domain.model.SystemMessage
import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.util.AppStrings
import ee.nano.util.NicknameKind
import ee.nano.util.displayNickname

interface SystemNotificationPlatform {
    fun show(id: Int, title: String, body: String, tag: String?): Boolean
}
internal class SystemMessageNotifier(
    private val profileStore: ISyncProfileStore,
    private val platform: SystemNotificationPlatform,
) {
    fun notifyNewMessages(uid: String, messages: List<SystemMessage>, complete: Boolean) {
        val shown = profileStore.getShownMessageIds(uid)
        val handled = newMessageNotifications(messages, shown)
            .filter { (message, name) -> showSystemNotification(message.type, name, message.notificationTag) }
            .map { it.first.shownKey }
        profileStore.setShownMessageIds(uid, nextShownMessageIds(shown, handled, messages.map { it.shownKey }, complete))
    }

    fun showSystemNotification(type: String, name: String = "", childUid: String? = null): Boolean {
        val kind = systemNotificationKind(type) ?: return true
        val language = profileStore.getLanguage()
        val title = AppStrings.get(kind.titleKey, language)
        val body = AppStrings.get(kind.bodyKey, language)
            .replace("{name}", displayNickname(name, NicknameKind.CHILD, language))
        return platform.show(kind.id, title, body, childUid)
    }
}

object SystemNotificationContract {
    const val EXTRA_OPEN_SETTINGS = "ee.nano.extra.OPEN_SETTINGS"
    const val ACTION_OPEN_SETTINGS = "ee.nano.action.OPEN_SETTINGS"
}

internal fun systemNotificationRequestId(id: Int, tag: String?): String = if (tag == null) "system-$id" else "system-$id.$tag"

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

internal val SystemMessage.notificationTag: String? get() = payload[FirestoreFields.CHILD_UID] as? String
internal val SystemMessage.shownKey: String get() = "$id@${timestamp ?: 0L}"

internal fun nextShownMessageIds(
    previous: Set<String>,
    shown: List<String>,
    presentKeys: List<String>,
    complete: Boolean,
): Set<String> {
    val all = previous + shown
    return if (complete) all.intersect(presentKeys.toSet()) else all
}

internal fun newMessageNotifications(
    messages: List<SystemMessage>,
    seenKeys: Set<String>,
): List<Pair<SystemMessage, String>> = messages.filter { it.shownKey !in seenKeys }.map { message ->
    message to when (message.type) {
        "delete_request", "child_deletion_approved", "role_request" -> message.payload[FirestoreFields.CHILD_NICKNAME] as? String ?: ""
        else -> ""
    }
}
