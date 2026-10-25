package ee.nano.sync

import ee.nano.notification.IosNotificationAuthorization
import ee.nano.util.AppLog
import platform.Foundation.NSError
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNUserNotificationCenter

internal class IosSystemNotificationPlatform(
    private val permitted: () -> Boolean = { IosNotificationAuthorization.isGranted(IosNotificationAuthorization.status.value) },
) : SystemNotificationPlatform {
    override fun show(id: Int, title: String, body: String, tag: String?): Boolean {
        if (!permitted()) return false
        val content = UNMutableNotificationContent().apply {
            setTitle(title)
            setBody(body)
        }
        val request = UNNotificationRequest.requestWithIdentifier(systemNotificationRequestId(id, tag), content, trigger = null)
        UNUserNotificationCenter.currentNotificationCenter().addNotificationRequest(request) { error: NSError? ->
            if (error != null) AppLog.w(TAG, "System notification not added: ${error.localizedDescription}")
        }
        return true
    }

    private companion object {
        const val TAG = "SystemNotification"
    }
}
