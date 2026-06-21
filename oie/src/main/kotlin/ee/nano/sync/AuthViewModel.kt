package ee.nano.sync

import ee.nano.data.local.UserProfileStore

import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.credentials.Credential
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class AuthViewModel(
    private val profileStore: UserProfileStore
) : ViewModel() {

    sealed class AuthState {
        object Loading           : AuthState()
        object SignedOut         : AuthState()
        object RestoringSession  : AuthState()
        data class SignedIn(val uid: String, val displayName: String?) : AuthState()
        data class Error(val message: String) : AuthState()
    }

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

                val credential = getGoogleCredential(context, webClientId)
                handleGoogleCredential(authInstance, credential)
            } catch (e: GetCredentialCancellationException) {
                Log.d(TAG, "Google Sign-In cancelled by user")
                profileStore.restoreFromBackup()
                _authState.value = AuthState.SignedOut
            } catch (e: NoCredentialException) {
                Log.w(TAG, "Google Sign-In: no credentials available: ${e.message}")
                profileStore.restoreFromBackup()
                _authState.value = AuthState.Error(
                    "Google kontot ei leitud. Veendu, et su seadmes on Google konto ja Google Play teenused on ajakohased."
                )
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

    private suspend fun getGoogleCredential(
        context: Context,
        webClientId: String
    ): Credential {
        val credentialManager = CredentialManager.create(context)

        val googleIdOption = GetGoogleIdOption.Builder()
            .setFilterByAuthorizedAccounts(false)
            .setServerClientId(webClientId)
            .build()

        return try {
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            credentialManager.getCredential(context, request).credential
        } catch (e: NoCredentialException) {
            Log.d(TAG, "No device accounts — falling back to GetSignInWithGoogleOption")
            val signInOption = GetSignInWithGoogleOption.Builder(webClientId)
                .build()
            val fallbackRequest = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()
            credentialManager.getCredential(context, fallbackRequest).credential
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
                try { firebaseUser.reload().await() } catch (e: Exception) { Log.d(TAG, "User reload failed (non-critical): ${e.message}") }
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

    fun linkGoogleAccount(context: Context, webClientId: String) {
        val authInstance = auth ?: run {
            _authState.value = AuthState.SignedIn("offline", null)
            return
        }

        viewModelScope.launch {
            _authState.value = AuthState.Loading
            try {
                val credential = getGoogleCredential(context, webClientId)
                handleLinkGoogleCredential(authInstance, credential)
            } catch (e: GetCredentialCancellationException) {
                Log.d(TAG, "Google Link cancelled by user")
                _authState.value = AuthState.SignedOut
            } catch (e: NoCredentialException) {
                Log.w(TAG, "Google Link: no credentials available: ${e.message}")
                _authState.value = AuthState.Error(
                    "Google kontot ei leitud. Veendu, et su seadmes on Google konto ja Google Play teenused on ajakohased."
                )
            } catch (e: GetCredentialException) {
                Log.w(TAG, "Google Link credential failed: ${e.message}")
                _authState.value = AuthState.Error(
                    "Google sisselogimine ebaõnnestus: ${e.errorMessage ?: e.message}"
                )
            } catch (e: Exception) {
                Log.w(TAG, "Link error: ${e.message}")
                _authState.value = AuthState.Error("Viga: ${e.message}")
            }
        }
    }

    private suspend fun handleLinkGoogleCredential(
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

            val currentUser = authInstance.currentUser ?: run {
                _authState.value = AuthState.Error("Kasutaja pole sisse logitud.")
                return
            }

            try {
                val linkedUser = currentUser.linkWithCredential(firebaseCredential).await().user

                if (linkedUser != null) {
                    try { linkedUser.reload().await() } catch (e: Exception) {
                        Log.d(TAG, "User reload failed (non-critical): ${e.message}")
                    }
                    val freshUser = authInstance.currentUser
                    val uid = freshUser?.uid ?: linkedUser.uid
                    _isGuestSession.value = false
                    _authState.value = AuthState.SignedIn(
                        uid         = uid,
                        displayName = freshUser?.displayName
                    )
                } else {
                    _authState.value = AuthState.Error("Sisselogimine ebaõnnestus.")
                }
            } catch (e: FirebaseAuthUserCollisionException) {
                Log.w(TAG, "Google account collision — falling back to guest sign-in: ${e.message}")
                profileStore.backupForGuestSession()
                try {
                    val firebaseUser = authInstance.signInWithCredential(firebaseCredential).await().user
                    if (firebaseUser != null) {
                        try { firebaseUser.reload().await() } catch (re: Exception) {
                            Log.d(TAG, "User reload failed (non-critical): ${re.message}")
                        }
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
                } catch (e2: Exception) {
                    Log.w(TAG, "Guest sign-in fallback failed: ${e2.message}")
                    profileStore.restoreFromBackup()
                    _authState.value = AuthState.Error("Sisselogimine ebaõnnestus: ${e2.message}")
                }
            }
        } else {
            _authState.value = AuthState.Error("Tundmatu credential tüüp.")
        }
    }

    fun unlinkGoogleAccount() {
        viewModelScope.launch {
            _authState.value = AuthState.Loading
            try {
                val user = auth?.currentUser ?: run {
                    _authState.value = AuthState.SignedOut
                    return@launch
                }
                user.unlink(GoogleAuthProvider.PROVIDER_ID).await()
                _isGuestSession.value = false
                _authState.value = AuthState.SignedOut
            } catch (e: Exception) {
                Log.w(TAG, "Unlink failed: ${e.message}")
                _authState.value = AuthState.Error(
                    "Google konto lahutamine ebaõnnestus: ${e.message}"
                )
            }
        }
    }

    fun clearGoogleCredentials(context: Context) {
        viewModelScope.launch {
            try {
                val credentialManager = CredentialManager.create(context)
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            } catch (e: Exception) {
                Log.d(TAG, "clearCredentialState failed (non-critical): ${e.message}")
            }
        }
    }

    fun signOut() {
        val wasGuest = _isGuestSession.value
        try { auth?.signOut() } catch (e: Exception) { Log.d(TAG, "Sign-out failed (non-critical): ${e.message}") }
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
