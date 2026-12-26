package ee.nano.sync

import ee.nano.sync.AccountDeletionMarker.Phase
import ee.nano.sync.AccountDeletionMarker.Phase.AUTH
import ee.nano.sync.AccountDeletionMarker.Phase.LOCAL
import ee.nano.sync.AccountDeletionMarker.Phase.REMOTE
import ee.nano.util.AppLog
import kotlinx.io.IOException
import kotlin.concurrent.Volatile

class DeletionMarkerRun internal constructor(private val marker: AccountDeletionMarker?) {

    @Volatile var uid: String? = null
        private set

    @Volatile var phase: Phase? = null
        private set

    @Volatile private var replaced: AccountDeletionMarker.State? = null

    @Volatile internal var keptForLater = false

    internal fun read(): AccountDeletionMarker.State? = marker?.read()

    internal fun remoteStarting(uid: String) {
        val earlier = marker?.read()?.takeIf { it.phase != REMOTE && it.uid != null }
        if (earlier?.phase != LOCAL) marker?.write(REMOTE, uid)
        replaced = earlier
        this.uid = uid
        phase = REMOTE
    }

    internal fun remoteFinished() {
        val marked = uid ?: return
        phase = LOCAL
        write(LOCAL, marked)
    }

    internal fun wiped(uid: String) {
        if (this.uid != null) phase = AUTH
        write(AUTH, uid)
    }

    internal fun finished() {
        reset()
        clear()
    }

    internal fun endedUnfinished() {
        val earlier = replaced
        if (uid == null) return
        val earlierUid = earlier?.uid
        if (earlier != null && earlierUid != null) write(earlier.phase, earlierUid) else clear()
    }

    internal fun reset() {
        uid = null
        phase = null
        replaced = null
        keptForLater = false
    }

    internal fun clear() {
        marker?.clear()
    }

    internal fun write(phase: Phase, uid: String) {
        repeat(WRITE_ATTEMPTS) { attempt ->
            try {
                marker?.write(phase, uid)
                return
            } catch (e: IOException) {
                AppLog.w(TAG, "The account deletion marker could not be moved to $phase (attempt ${attempt + 1})", e)
            }
        }
    }

    private companion object {
        const val TAG = "AccountDeletionMarker"
        const val WRITE_ATTEMPTS = 2
    }
}
