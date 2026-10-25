package ee.nano.sync

import ee.nano.util.AppLog
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import platform.BackgroundTasks.BGAppRefreshTask
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGTask
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSDate
import platform.Foundation.NSError
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationWillEnterForegroundNotification
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi

@OptIn(ExperimentalAtomicApi::class)
internal class IosBackgroundSync(
    private val scope: CoroutineScope,
    private val backlog: Flow<Int?>,
    private val drains: List<BacklogDrain>,
    private val awaitReady: suspend () -> Unit,
    private val reminders: Reminders,
) {
    class Reminders(val planned: () -> Boolean, val replan: suspend () -> Unit)

    private val lock = SynchronizedObject()
    private var latestBacklog: Int? = null
    private var attempt = 0
    private var installed = false
    private val observers = mutableListOf<Any>()

    private val running = Mutex()

    fun install() {
        synchronized(lock) {
            if (installed) return
            installed = true
        }
        val registered = BGTaskScheduler.sharedScheduler.registerForTaskWithIdentifier(TASK_IDENTIFIER, usingQueue = null) { task ->
            onTask(task)
        }
        if (!registered) AppLog.w(TAG, "Background refresh not registered")
        scope.launch {
            backlog
                .catch { e -> AppLog.w(TAG, "sync backlog unreadable", e) }
                .collect { value -> synchronized(lock) { latestBacklog = value } }
        }
        observe(UIApplicationDidEnterBackgroundNotification) { onBackground() }
        observe(UIApplicationWillEnterForegroundNotification) { onForeground() }
    }

    private fun onBackground() {
        val backlogNow = synchronized(lock) {
            attempt = 0
            latestBacklog
        }
        submit(BackgroundSyncCadence.onBackground(backlogNow, remindersPlanned()))
    }

    private fun onForeground() {
        val backlogNow = synchronized(lock) { latestBacklog } ?: return
        if (backlogNow <= 0) return
        scope.launch {
            if (!running.tryLock()) return@launch
            try {
                val outcome = runBacklogDrains(drains, awaitReady)
                AppLog.d(TAG) { "Foreground sync pass: $outcome" }
            } finally {
                running.unlock()
            }
        }
    }

    private fun onTask(task: BGTask?) {
        if (task !is BGAppRefreshTask) {
            task?.setTaskCompletedWithSuccess(false)
            return
        }
        val outcome = AtomicReference<BackgroundSyncOutcome?>(null)
        val job = scope.launch(start = CoroutineStart.LAZY) {
            running.withLock {
                completeReplan()
                outcome.store(runBacklogDrains(drains, awaitReady))
            }
        }
        task.expirationHandler = {
            AppLog.d(TAG) { "Background refresh expired" }
            job.cancel()
        }
        job.invokeOnCompletion { cause ->
            val result = if (cause == null) outcome.load() else null
            val retry = synchronized(lock) {
                val current = attempt
                attempt = if (result == BackgroundSyncOutcome.RETRY || result == null) current + 1 else 0
                current
            }
            submit(BackgroundSyncCadence.afterRun(result, retry, remindersPlanned()))
            AppLog.d(TAG) { "Background refresh ended: ${result ?: "stopped"}" }
            task.setTaskCompletedWithSuccess(result == BackgroundSyncOutcome.CLEAR || result == BackgroundSyncOutcome.LEFT)
        }
        job.start()
    }

    private suspend fun completeReplan() {
        try {
            reminders.replan()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Reminder rescheduling failed", e)
        }
    }

    private fun remindersPlanned(): Boolean = try {
        reminders.planned()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLog.w(TAG, "Reminder plan unreadable", e)
        false
    }

    @OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
    private fun submit(delaySeconds: Long?) {
        val scheduler = BGTaskScheduler.sharedScheduler
        if (delaySeconds == null) {
            scheduler.cancelTaskRequestWithIdentifier(TASK_IDENTIFIER)
            return
        }
        val request = BGAppRefreshTaskRequest(identifier = TASK_IDENTIFIER).apply {
            earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(delaySeconds.toDouble())
        }
        memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            if (!scheduler.submitTaskRequest(request, error.ptr)) {
                AppLog.w(TAG, "Background refresh not scheduled: ${error.value?.localizedDescription}")
            }
        }
    }

    private fun observe(name: String?, action: () -> Unit) {
        val observer = NSNotificationCenter.defaultCenter.addObserverForName(
            name = name,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
            usingBlock = { _ -> action() }
        )
        synchronized(lock) { observers += observer }
    }

    companion object {
        const val TASK_IDENTIFIER = "ee.nano.oie.sync"
        private const val TAG = "SyncBacklogScheduler"
    }
}
