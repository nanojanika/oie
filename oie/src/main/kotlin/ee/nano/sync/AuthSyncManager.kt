package ee.nano.sync

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import ee.nano.data.local.UserProfileStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

class AuthSyncManager(
    private val scope: CoroutineScope,
    private val profileStore: UserProfileStore
) {
    private val _isAvailable = MutableStateFlow(false)
    val isAvailable: StateFlow<Boolean> = _isAvailable

    private val _currentUid = MutableStateFlow<String?>(null)
    val currentUid: StateFlow<String?> = _currentUid

    private val _isGuestSession = MutableStateFlow(false)
    val isGuestSession: StateFlow<Boolean> = _isGuestSession

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError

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

    fun setGuestSession(isGuest: Boolean) {
        _isGuestSession.value = isGuest
    }

    fun onGoogleSignInComplete(uid: String, onSignedIn: suspend (String) -> Unit) {
        scope.launch { onSignedIn(uid) }
    }

    fun onGuestSignedIn(
        uid: String,
        resetListeners: () -> Unit,
        clearRemoteDataFlows: () -> Unit,
        fetchRemoteProfile: (String) -> Unit,
        listenToLinkedChildren: (String) -> Unit,
        listenToDependents: (String) -> Unit,
        listenToLinkedParents: (String) -> Unit,
        listenToOwnRemoteData: (String) -> Unit
    ) {
        scope.launch {
            resetListeners()
            clearRemoteDataFlows()
            _currentUid.value = uid
            _isGuestSession.value = true
            profileStore.setFirebaseUid(uid)
            fetchRemoteProfile(uid)
            listenToLinkedChildren(uid)
            listenToDependents(uid)
            listenToLinkedParents(uid)
            listenToOwnRemoteData(uid)
        }
    }

    fun signOutAndRestore(
        resetListeners: () -> Unit,
        clearRemoteDataFlows: () -> Unit,
        onAnonymousSignIn: suspend () -> Unit
    ) {
        resetListeners()
        clearRemoteDataFlows()
        _currentUid.value = null
        _isGuestSession.value = false
        if (profileStore.isGuestSession()) {
            profileStore.restoreFromBackup()
        }
        try { auth?.signOut() } catch (_: Exception) {}
        scope.launch { onAnonymousSignIn() }
    }

    suspend fun signInAnonymously(onSignedIn: suspend (String) -> Unit) {
        val authInstance = auth ?: return
        try {
            val result = authInstance.signInAnonymously().await()
            val uid = result.user?.uid ?: return
            onSignedIn(uid)
        } catch (e: Exception) {
            Log.w(TAG, "Anonymous sign-in failed: ${e.message}")
            _lastError.value = "Firebase auth failed: ${e.message}"
        }
    }

    suspend fun awaitCurrentUid(timeoutMillis: Long = 5_000L): String? {
        _currentUid.value?.let { return it }
        if (!_isAvailable.value) return null
        return withTimeoutOrNull(timeoutMillis) { _currentUid.filterNotNull().first() }
    }

    companion object {
        private const val TAG = "AuthSyncManager"
    }
}
