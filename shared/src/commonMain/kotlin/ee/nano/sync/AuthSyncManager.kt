package ee.nano.sync

import dev.gitlive.firebase.auth.FirebaseAuth
import dev.gitlive.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import ee.nano.util.AppLog
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class AuthSyncManager(
    private val scope: CoroutineScope
) {
    private val _isAvailable = MutableStateFlow(false)
    val isAvailable: StateFlow<Boolean> = _isAvailable.asStateFlow()

    private val _currentUid = MutableStateFlow<String?>(null)
    val currentUid: StateFlow<String?> = _currentUid.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    var auth: FirebaseAuth? = null
        private set
    var db: FirebaseFirestore? = null
        private set

    fun initialize(auth: FirebaseAuth?, db: FirebaseFirestore?) {
        this.auth = auth
        this.db = db
        _isAvailable.value = auth != null && db != null
    }

    fun setAvailable(available: Boolean) {
        _isAvailable.value = available
    }

    fun setLastError(error: String?) {
        _lastError.value = error
    }

    fun setCurrentUid(uid: String?) {
        _currentUid.value = uid
    }

    fun signOutAndRestore(
        resetListeners: () -> Unit,
        clearRemoteDataFlows: () -> Unit,
        onAnonymousSignIn: suspend () -> Unit
    ) {
        resetListeners()
        clearRemoteDataFlows()
        _currentUid.value = null
        scope.launch {
            try {
                auth?.signOut()
            } catch (e: Exception) {
                AppLog.w(TAG, "Sign-out before the new anonymous session failed", e)
            }
            onAnonymousSignIn()
        }
    }

    suspend fun signInAnonymously(onSignedIn: suspend (String) -> Unit) {
        val authInstance = auth ?: return
        try {
            val result = authInstance.signInAnonymously().await()
            val uid = result.user?.uid ?: return
            onSignedIn(uid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Anonymous sign-in failed", e)
            _lastError.value = "sync.error.auth_failed"
        }
    }

    suspend fun awaitCurrentUid(timeout: Duration = 5.seconds): String? {
        _currentUid.value?.let { return it }
        if (!_isAvailable.value) return null
        return withTimeoutOrNull(timeout) { _currentUid.filterNotNull().first() }
    }

    suspend fun deleteUserAndRestore(
        deletedUid: String,
        resetListeners: () -> Unit,
        clearRemoteDataFlows: () -> Unit,
        onSignedIn: suspend (String) -> Unit
    ) {
        resetListeners()
        clearRemoteDataFlows()
        _currentUid.value = null
        if (!deleteAuthUser(deletedUid)) {
            try {
                auth?.signOut()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w(TAG, "Sign-out before the new anonymous session failed", e)
            }
        }
        scope.launch {
            signInAnonymously { uid ->
                if (uid == deletedUid) AppLog.w(TAG, "The new anonymous session has the deleted account's uid")
                onSignedIn(uid)
            }
        }
    }

    private suspend fun deleteAuthUser(deletedUid: String): Boolean {
        val user = auth?.currentUser
        if (user == null || user.uid != deletedUid || !user.isAnonymous) {
            AppLog.w(TAG, "The signed-in user is not the deleted anonymous account; signing out only")
            return false
        }
        return try {
            withTimeoutOrNull(AUTH_DELETE_TIMEOUT) {
                user.delete().await()
                true
            }
                ?: false.also { AppLog.w(TAG, "Deleting the anonymous user timed out; signing out only") }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Deleting the anonymous user failed; signing out only", e)
            false
        }
    }

    companion object {
        private const val TAG = "AuthSyncManager"
        internal val AUTH_DELETE_TIMEOUT = 10.seconds
    }
}
