package ee.nano.sync

import ee.nano.util.*
import ee.nano.ui.theme.*
import ee.nano.domain.enum.*
import ee.nano.domain.model.*
import ee.nano.domain.analysis.*
import ee.nano.data.local.*
import ee.nano.data.remote.*
import ee.nano.sync.*
import ee.nano.sync.firestore.*
import ee.nano.notification.*
import ee.nano.ui.common.*
import ee.nano.ui.navigation.*
import ee.nano.ui.oie.*
import ee.nano.ui.diary.*
import ee.nano.ui.analysis.*
import ee.nano.ui.settings.*
import ee.nano.ui.auth.*
import ee.nano.app.*

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.credentials.Credential
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class AuthViewModel(application: Application) : AndroidViewModel(application) {

    sealed class AuthState {
        object Loading           : AuthState()
        object SignedOut         : AuthState()
        object RestoringSession  : AuthState()
        data class SignedIn(val uid: String, val displayName: String?) : AuthState()
        data class Error(val message: String) : AuthState()
    }

    private val profileStore = UserProfileStore(application)

    private val _authState = MutableStateFlow<AuthState>(AuthState.Loading)
    val authState: StateFlow<AuthState> = _authState

    private val _isGuestSession = MutableStateFlow(profileStore.isGuestSession())
    val isGuestSession: StateFlow<Boolean> = _isGuestSession

    private var auth: FirebaseAuth? = null

    init {
        tryInit()
    }

    private fun tryInit() {
        try {
            auth = FirebaseAuth.getInstance()
            val user = auth?.currentUser
            if (user != null && !user.isAnonymous) {
                _isGuestSession.value = profileStore.isGuestSession()
                _authState.value = AuthState.SignedIn(user.uid, user.displayName)
            } else {
                _authState.value = AuthState.SignedOut
            }
        } catch (e: Exception) {
            Log.w(TAG, "Firebase init failed: ${e.message}")
            _authState.value = AuthState.SignedIn("offline", null)
        }
    }

    fun signInWithGoogle(context: Context, webClientId: String) {
        val authInstance = auth ?: run {
            _authState.value = AuthState.SignedIn("offline", null)
            return
        }

        viewModelScope.launch {
            _authState.value = AuthState.Loading
            try {
                profileStore.backupForGuestSession()

                val credentialManager = CredentialManager.create(context)

                val googleIdOption = GetGoogleIdOption.Builder()
                    .setFilterByAuthorizedAccounts(false)
                    .setServerClientId(webClientId)
                    .setAutoSelectEnabled(false)
                    .build()

                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleIdOption)
                    .build()

                val result = credentialManager.getCredential(context, request)
                handleGoogleCredential(authInstance, result.credential)
            } catch (e: GetCredentialCancellationException) {
                Log.d(TAG, "Google Sign-In cancelled by user")
                profileStore.restoreFromBackup()
                _authState.value = AuthState.SignedOut
            } catch (e: GetCredentialException) {
                Log.w(TAG, "Google Sign-In failed: ${e.message}")
                profileStore.restoreFromBackup()
                _authState.value = AuthState.Error(
                    "Google sisselogimine ebaõnnestus: ${e.errorMessage ?: e.message}"
                )
            } catch (e: Exception) {
                Log.w(TAG, "Sign-in error: ${e.message}")
                profileStore.restoreFromBackup()
                _authState.value = AuthState.Error("Viga: ${e.message}")
            }
        }
    }

    fun signInWithGoogleAnyAccount(context: Context, webClientId: String) {
        val authInstance = auth ?: run {
            _authState.value = AuthState.SignedIn("offline", null)
            return
        }

        viewModelScope.launch {
            _authState.value = AuthState.Loading
            try {
                profileStore.backupForGuestSession()

                val credentialManager = CredentialManager.create(context)

                val signInOption = GetSignInWithGoogleOption.Builder(webClientId)
                    .build()

                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(signInOption)
                    .build()

                val result = credentialManager.getCredential(context, request)
                handleGoogleCredential(authInstance, result.credential)
            } catch (e: GetCredentialCancellationException) {
                Log.d(TAG, "Google Sign-In (any account) cancelled by user")
                profileStore.restoreFromBackup()
                _authState.value = AuthState.SignedOut
            } catch (e: GetCredentialException) {
                Log.w(TAG, "Google Sign-In (any account) failed: ${e.message}")
                profileStore.restoreFromBackup()
                _authState.value = AuthState.Error(
                    "Google sisselogimine ebaõnnestus: ${e.errorMessage ?: e.message}"
                )
            } catch (e: Exception) {
                Log.w(TAG, "Sign-in (any account) error: ${e.message}")
                profileStore.restoreFromBackup()
                _authState.value = AuthState.Error("Viga: ${e.message}")
            }
        }
    }

    private suspend fun handleGoogleCredential(
        authInstance: FirebaseAuth,
        credential:   Credential
    ) {
        if (credential is CustomCredential &&
            credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
        ) {
            val googleIdToken = GoogleIdTokenCredential
                .createFrom(credential.data)
                .idToken

            val firebaseCredential = GoogleAuthProvider.getCredential(googleIdToken, null)

            val firebaseUser = authInstance.signInWithCredential(firebaseCredential).await().user

            if (firebaseUser != null) {
                try { firebaseUser.reload().await() } catch (_: Exception) {}
                val freshUser = authInstance.currentUser
                val uid = freshUser?.uid ?: firebaseUser.uid
                profileStore.setFirebaseUid(uid)
                _isGuestSession.value = true
                _authState.value = AuthState.SignedIn(
                    uid         = uid,
                    displayName = freshUser?.displayName
                )
            } else {
                profileStore.restoreFromBackup()
                _authState.value = AuthState.Error("Sisselogimine ebaõnnestus.")
            }
        } else {
            profileStore.restoreFromBackup()
            _authState.value = AuthState.Error("Tundmatu credential tüüp.")
        }
    }

    fun signOut() {
        val wasGuest = _isGuestSession.value
        try { auth?.signOut() } catch (_: Exception) {}
        if (wasGuest) {
            profileStore.restoreFromBackup()
        }
        _isGuestSession.value = false
        _authState.value = if (wasGuest) AuthState.RestoringSession else AuthState.SignedOut
    }

    fun finalizeSignOut() {
        if (_authState.value is AuthState.RestoringSession) {
            _authState.value = AuthState.SignedOut
        }
    }

    fun onSignOutCompleted() {
        _isGuestSession.value = false
        _authState.value = AuthState.SignedOut
    }

    companion object {
        private const val TAG = "AuthViewModel"
    }
}
