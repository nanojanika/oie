package ee.nano.sync

import ee.nano.domain.repository.ISyncProfileStore
import ee.nano.util.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile

internal class SessionStart(
    private val profileStore: ISyncProfileStore,
    private val firebase: IFirebaseProvider,
    private val authManager: AuthSyncManager,
    private val scope: CoroutineScope,
    private val signIns: SignIns,
) : InterruptedAccountDeletion.Session {

    class SignIns(
        val signInAnonymously: suspend () -> Unit,
        val onSignedIn: suspend (String) -> Unit,
        val closeDeletedSession: suspend (String) -> Unit,
    )

    @Volatile private var hadLegacyGuestSession = false

    fun startNow() {
        if (initFirebase()) start()
    }

    override fun initFirebase(): Boolean {
        val available = try {
            profileStore.restoreLegacyGuestBackup()
            firebase.isAvailable.also { up ->
                if (up) {
                    authManager.initialize(firebase.auth, firebase.firestore)
                    hadLegacyGuestSession = profileStore.neutralizeLegacyGuestSession()
                }
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "Firebase init failed", e)
            false
        }
        if (!available) authManager.setAvailable(false)
        return available
    }

    override fun signedInUid(): String? = authManager.auth?.currentUser?.uid

    override fun start() {
        try {
            val currentUser = authManager.auth?.currentUser
            if (currentUser != null) {
                scope.launch {
                    if (hadLegacyGuestSession && !currentUser.isAnonymous) {
                        authManager.auth?.signOut()
                        signIns.signInAnonymously()
                    } else {
                        signIns.onSignedIn(currentUser.uid)
                    }
                }
            } else {
                scope.launch { signIns.signInAnonymously() }
            }
        } catch (e: Exception) {
            AppLog.w(TAG, "Firebase init failed", e)
            authManager.setAvailable(false)
        }
    }

    override suspend fun closeDeleted(uid: String) = signIns.closeDeletedSession(uid)

    override fun clearDeletedProfile() = profileStore.clearProfile()

    override fun reportLocalDataLeft() = authManager.setLastError(LOCAL_DATA_LEFT_ERROR)

    private companion object {
        const val TAG = "SyncService"
    }
}
