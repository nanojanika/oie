package ee.nano.notification

import ee.nano.util.AppLanguage
import ee.nano.util.AppLog
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import platform.Foundation.NSCalendar
import platform.Foundation.NSCalendarIdentifierGregorian
import platform.Foundation.NSDateComponents
import platform.Foundation.NSError
import platform.Foundation.NSTimeZone
import platform.Foundation.timeZoneWithName
import platform.UserNotifications.UNCalendarNotificationTrigger
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationAction
import platform.UserNotifications.UNNotificationActionOptionNone
import platform.UserNotifications.UNNotificationCategory
import platform.UserNotifications.UNNotificationCategoryOptionCustomDismissAction
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNNotificationTrigger
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter
import kotlin.coroutines.resume
import kotlin.time.Instant

internal object IosNotificationCenter {

    const val CATEGORY_ID = "medication_reminders"

    const val ACTION_TAKEN = "ee.nano.MEDICATION_TAKEN"

    const val USER_INFO_PAYLOAD = "ee.nano.reminderPayload"

    const val USER_INFO_ACCOUNT = "ee.nano.reminderAccount"

    private val center: UNUserNotificationCenter get() = UNUserNotificationCenter.currentNotificationCenter()

    fun registerCategories(lang: AppLanguage) {
        val taken = UNNotificationAction.actionWithIdentifier(
            identifier = ACTION_TAKEN,
            title = AppStrings.get("notif.med_taken_btn", lang),
            options = UNNotificationActionOptionNone
        )
        val category = UNNotificationCategory.categoryWithIdentifier(
            identifier = CATEGORY_ID,
            actions = listOf(taken),
            intentIdentifiers = emptyList<String>(),
            hiddenPreviewsBodyPlaceholder = AppStrings.get("notif.med_public_title", lang),
            options = UNNotificationCategoryOptionCustomDismissAction
        )
        center.setNotificationCategories(setOf(category))
    }

    fun content(title: String, body: String, payload: ReminderPayload, accountUid: String?): UNMutableNotificationContent =
        UNMutableNotificationContent().apply {
            setTitle(title)
            setBody(body)
            setSound(UNNotificationSound.defaultSound())
            setCategoryIdentifier(CATEGORY_ID)
            setUserInfo(
                buildMap<Any?, Any?> {
                    put(USER_INFO_PAYLOAD, payload.encode())
                    accountUid?.let { put(USER_INFO_ACCOUNT, it) }
                }
            )
        }

    fun add(identifier: String, content: UNMutableNotificationContent, trigger: UNNotificationTrigger) {
        val request = UNNotificationRequest.requestWithIdentifier(identifier, content, trigger)
        center.addNotificationRequest(request) { error: NSError? ->
            if (error != null) AppLog.w(TAG, "Reminder request not added: ${error.localizedDescription}")
        }
    }

    suspend fun pendingRequests(): List<UNNotificationRequest> = suspendCancellableCoroutine { continuation ->
        center.getPendingNotificationRequestsWithCompletionHandler { requests: List<*>? ->
            continuation.resume(requests.orEmpty().filterIsInstance<UNNotificationRequest>())
        }
    }

    suspend fun deliveredNotifications(): List<UNNotification> = suspendCancellableCoroutine { continuation ->
        center.getDeliveredNotificationsWithCompletionHandler { notifications: List<*>? ->
            continuation.resume(notifications.orEmpty().filterIsInstance<UNNotification>())
        }
    }

    fun removePending(identifiers: Collection<String>) {
        if (identifiers.isNotEmpty()) center.removePendingNotificationRequestsWithIdentifiers(identifiers.toList())
    }

    fun removeDelivered(identifiers: Collection<String>) {
        if (identifiers.isNotEmpty()) center.removeDeliveredNotificationsWithIdentifiers(identifiers.toList())
    }

    fun payloadOf(request: UNNotificationRequest): ReminderPayload? =
        if (!ReminderRolling.isReminderRequest(request.identifier)) null
        else ReminderPayload.decodeOrNull(request.content.userInfo[USER_INFO_PAYLOAD] as? String)

    fun accountOf(request: UNNotificationRequest): String? = request.content.userInfo[USER_INFO_ACCOUNT] as? String

    private const val TAG = "IosNotificationCenter"
}

internal object IosReminderTriggers {

    fun calendarTrigger(triggerMillis: Long): UNCalendarNotificationTrigger {
        val wall = Instant.fromEpochMilliseconds(triggerMillis).toLocalDateTime(DateUtils.APP_ZONE)
        val zone = NSTimeZone.timeZoneWithName(DateUtils.APP_ZONE.id)
        val gregorian = NSCalendar.calendarWithIdentifier(NSCalendarIdentifierGregorian)
        if (gregorian != null && zone != null) gregorian.timeZone = zone
        val components = NSDateComponents().apply {
            calendar = gregorian
            timeZone = zone
            year = wall.year.toLong()
            month = wall.month.number.toLong()
            day = wall.day.toLong()
            hour = wall.hour.toLong()
            minute = wall.minute.toLong()
            second = 0L
        }
        return UNCalendarNotificationTrigger.triggerWithDateMatchingComponents(components, repeats = false)
    }

    fun immediateTrigger(): UNTimeIntervalNotificationTrigger =
        UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(SHORTEST_POSITIVE_INTERVAL_SECONDS, repeats = false)

    fun isImmediate(trigger: UNNotificationTrigger?): Boolean = trigger is UNTimeIntervalNotificationTrigger

    private const val SHORTEST_POSITIVE_INTERVAL_SECONDS = 1.0
}
