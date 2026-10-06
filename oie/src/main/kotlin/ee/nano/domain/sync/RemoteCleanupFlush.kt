package ee.nano.domain.sync

import kotlinx.coroutines.Job

fun interface RemoteCleanupFlush {
    fun flushPendingRemoteCleanups(): Job
}
