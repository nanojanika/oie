package ee.nano.notification

import ee.nano.domain.repository.IMedicationReminderScheduler
import ee.nano.ui.navigation.LaunchNavigation
import ee.nano.ui.navigation.LaunchNavigationHandOff
import ee.nano.util.AppLanguage
import ee.nano.util.AppLog
import ee.nano.util.DateUtils
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.launch
import ee.nano.di.metro.appGraphOrNull
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSSystemClockDidChangeNotification
import platform.Foundation.NSSystemTimeZoneDidChangeNotification
import platform.UIKit.UIApplicationSignificantTimeChangeNotification
import platform.UIKit.UIApplicationWillEnterForegroundNotification
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationDefaultActionIdentifier
import platform.UserNotifications.UNNotificationDismissActionIdentifier
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionList
import platform.UserNotifications.UNNotificationPresentationOptionSound
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

internal object IosReminderNotifications {

    val launchNavigation = LaunchNavigationHandOff()

    private val lock = SynchronizedObject()
    private var delegate: IosReminderNotificationDelegate? = null
    private val observers = mutableListOf<Any>()

    internal fun install(scheduler: IosMedicationReminderScheduler) {
        val newDelegate = synchronized(lock) {
            if (delegate != null) return
            IosReminderNotificationDelegate().also { delegate = it }
        }
        UNUserNotificationCenter.currentNotificationCenter().setDelegate(newDelegate)
        IosNotificationCenter.registerCategories(ReminderEntryPoint.profile.getLanguage())
        IosNotificationAuthorization.refresh()
        scheduler.watchRoomChanges()

        observe(UIApplicationWillEnterForegroundNotification, "foreground") { IosNotificationAuthorization.refresh() }
        observe(UIApplicationSignificantTimeChangeNotification, "significant time change")
        observe(NSSystemTimeZoneDidChangeNotification, "time zone change")
        observe(NSSystemClockDidChangeNotification, "clock change")
        replan("launch")
    }

    fun onLanguageChanged(language: AppLanguage) {
        IosNotificationCenter.registerCategories(language)
        appGraphOrNull?.iosReminderScheduler?.requestRefill()
    }

    private fun observe(name: String?, reason: String, alsoRun: () -> Unit = {}) {
        val observer = NSNotificationCenter.defaultCenter.addObserverForName(
            name = name,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
            usingBlock = { _ ->
                alsoRun()
                replan(reason)
            }
        )
        synchronized(lock) { observers += observer }
    }

    private fun replan(reason: String) {
        AppLog.d(TAG) { "Re-scheduling medication reminders on $reason" }
        ReminderEntryPoint.scope.launch {
            completeBootRescheduling(
                reschedule = { rescheduleAfterBoot() },
                onFailure = { error -> AppLog.w(TAG, "Reminder rescheduling failed", error) },
                finish = {}
            )
        }
    }

    private const val TAG = "IosReminderNotifications"
}

internal suspend fun completeBootRescheduling(
    reschedule: suspend () -> Unit,
    onFailure: (Throwable) -> Unit,
    finish: () -> Unit
) {
    try {
        reschedule()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        onFailure(error)
    } finally {
        finish()
    }
}

internal suspend fun rescheduleAfterBoot() {
    ReminderEntryPoint.scheduler.rescheduleAllRemindersGated()
    ReminderSyncRoles.account?.rescheduleSyncedReminders()
}

@OptIn(DelicateCoroutinesApi::class)
internal class IosReminderNotificationDelegate : NSObject(), UNUserNotificationCenterDelegateProtocol {

    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        willPresentNotification: UNNotification,
        withCompletionHandler: (UNNotificationPresentationOptions) -> Unit
    ) {
        val payload = IosNotificationCenter.payloadOf(willPresentNotification.request)
        if (payload == null) {
            withCompletionHandler(UNNotificationPresentationOptionSound or UNNotificationPresentationOptionList)
            return
        }
        val what = "Reminder ${willPresentNotification.request.identifier}"
        if (droppedForAccountDeletion(ReminderEntryPoint.deletionGuard.since(), DELEGATE_TAG, what) ||
            heldAfterRemoval(ReminderEntryPoint.personCache, payload.targetUid, DELEGATE_TAG, what)
        ) {
            withCompletionHandler(0UL)
        } else {
            ReminderEntryPoint.scheduler.requestRefill()
            withCompletionHandler(UNNotificationPresentationOptionBanner or UNNotificationPresentationOptionSound or UNNotificationPresentationOptionList)
        }
    }

    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        didReceiveNotificationResponse: UNNotificationResponse,
        withCompletionHandler: () -> Unit
    ) {
        val request = didReceiveNotificationResponse.notification.request
        val payload = IosNotificationCenter.payloadOf(request)
        val action = didReceiveNotificationResponse.actionIdentifier
        if (payload == null) {
            if (action == UNNotificationDefaultActionIdentifier) IosReminderNotifications.launchNavigation.offer(LaunchNavigation.Settings)
            withCompletionHandler()
            return
        }
        when (action) {
            IosNotificationCenter.ACTION_TAKEN -> handleTaken(payload, request, withCompletionHandler)
            UNNotificationDismissActionIdentifier -> handleDismissed(payload, withCompletionHandler)
            UNNotificationDefaultActionIdentifier -> {
                AppLog.d(DELEGATE_TAG) { "Reminder tapped: targetUid=${payload.targetUid}, entryId=${payload.entryId}" }
                IosReminderNotifications.launchNavigation.offer(
                    LaunchNavigation.DiaryMedication(
                        targetUid = payload.targetUid,
                        entryId = payload.entryId,
                        entryIdIsRemote = payload.remoteId != null && payload.remoteId == payload.entryId
                    )
                )
                withCompletionHandler()
            }
            else -> withCompletionHandler()
        }
    }

    private fun handleDismissed(shown: ReminderPayload, finish: () -> Unit) {
        ReminderEntryPoint.scope.launch(start = CoroutineStart.ATOMIC) {
            try {
                ReminderEntryPoint.scheduler.snoozeAndApply(shown)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(DELEGATE_TAG, "Snooze failed", e)
            } finally {
                onMainThread(finish)
            }
        }
    }

    private fun handleTaken(shown: ReminderPayload, request: UNNotificationRequest, finish: () -> Unit) {
        val identifier = request.identifier
        val course = ReminderCourseRef(
            shown.entryId,
            shown.remoteId,
            shown.medicationId,
            shown.startDate,
            medicationName = shown.medicationName,
            isCustom = shown.isCustom
        )
        IosNotificationCenter.removeDelivered(listOf(identifier))
        ReminderEntryPoint.scheduler.cancelSnoozeReminder(shown.entryId, shown.targetUid)

        val deletions = ReminderEntryPoint.deletionGuard.since()
        if (droppedForAccountDeletion(deletions, DELEGATE_TAG, "Taken action for ${shown.entryId}")) {
            finish()
            return
        }

        ReminderEntryPoint.scope.launch(start = CoroutineStart.ATOMIC) {
            completeTakenAction(
                work = {
                    recordReminderTaken(
                        course    = course,
                        targetUid = shown.targetUid,
                        doseDay   = shown.doseDay ?: DateUtils.today(ReminderEntryPoint.clock),
                        sync      = TakenActionSync(
                            ReminderSyncRoles.auth,
                            ReminderSyncRoles.linkedChildren,
                            ReminderSyncRoles.medicationWrites,
                            ReminderSyncRoles.remoteDeletes,
                            deletions,
                            shownForUid = IosNotificationCenter.accountOf(request)
                        )
                    )
                },
                onFailure = { AppLog.w(DELEGATE_TAG, "handleTaken failed", it) },
                finish = { onMainThread(finish) }
            )
        }
    }
}

private fun onMainThread(block: () -> Unit) {
    dispatch_async(dispatch_get_main_queue()) { block() }
}

private const val DELEGATE_TAG = "MedReminderReceiver"
