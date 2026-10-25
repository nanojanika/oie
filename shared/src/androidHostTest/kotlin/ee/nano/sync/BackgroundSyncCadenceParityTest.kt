package ee.nano.sync

import androidx.work.WorkRequest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.TimeUnit

class BackgroundSyncCadenceParityTest {

    @Test
    fun `the iOS cadence is the Android scheduler's and worker's`() {
        assertEquals(SyncBacklogScheduler.FIRST_RUN_DELAY_SECONDS, BackgroundSyncCadence.FIRST_RUN_DELAY_SECONDS)
        assertEquals(SyncBacklogScheduler.BACKOFF_SECONDS, BackgroundSyncCadence.BACKOFF_SECONDS)
        assertEquals(TimeUnit.MINUTES.toSeconds(SyncBacklogScheduler.PERIOD_MINUTES), BackgroundSyncCadence.PERIOD_SECONDS)
        assertEquals(TimeUnit.MILLISECONDS.toSeconds(WorkRequest.MAX_BACKOFF_MILLIS), BackgroundSyncCadence.MAX_BACKOFF_SECONDS)
        assertEquals(SyncWorker.READY_TIMEOUT_MILLIS, BackgroundSyncCadence.READY_TIMEOUT_MILLIS)
    }
}
