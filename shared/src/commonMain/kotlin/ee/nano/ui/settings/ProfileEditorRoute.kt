package ee.nano.ui.settings

import ee.nano.ui.common.PlatformBackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ee.nano.domain.model.UserProfile
import ee.nano.sync.OwnDataState
import ee.nano.util.AppStrings
import ee.nano.util.LocalAppLanguage
import androidx.compose.material3.MaterialTheme

data class ProfileEditorState(
    val profile: UserProfile = UserProfile(),
    val roleChangePending: Boolean = false,
    val hasLinkedParents: Boolean = false,
    val linkedParentsLoaded: Boolean = false,
    val hasOwnRemoteData: Boolean = false,
    val ownDataState: OwnDataState = OwnDataState.LOADING,
    val accountDeletionInProgress: Boolean = false,
    val ownAccountDeletionInProgress: Boolean = false,
    val accountDeleted: Boolean = false,
    val requestError: String? = null,
)

sealed interface ProfileEditorEvent {
    data object RequestRoleChange : ProfileEditorEvent
    data object RequestAccountDeletion : ProfileEditorEvent
    data object ReloadOwnData : ProfileEditorEvent
    data class Save(val profile: UserProfile) : ProfileEditorEvent
    data object DeleteAccount : ProfileEditorEvent
    data object DismissRequestError : ProfileEditorEvent
    data object DeletionSeen : ProfileEditorEvent
}

@Composable
fun ProfileEditorRoute(viewModel: ProfileEditorViewModel, onClose: () -> Unit) {
    val state by remember(viewModel) { viewModel.refreshUiState() }.collectAsStateWithLifecycle()
    LifecycleStartEffect(viewModel) {
        viewModel.refreshUiState()
        onStopOrDispose { }
    }
    LaunchedEffect(state.accountDeleted) {
        if (state.accountDeleted) {
            viewModel.onEvent(ProfileEditorEvent.DeletionSeen)
            onClose()
        }
    }
    if (state.accountDeleted) return
    val setupComplete = state.profile.isSetUp

    SetupScreen(
        existingProfile = if (setupComplete) state.profile else null,
        onCancel = if (!state.ownAccountDeletionInProgress) onClose else null,
        roleChangePending = state.roleChangePending,
        onRequestRoleChange = { viewModel.onEvent(ProfileEditorEvent.RequestRoleChange) },
        onDeleteAccount = { viewModel.onEvent(ProfileEditorEvent.DeleteAccount) },
        onRequestAccountDeletion = { viewModel.onEvent(ProfileEditorEvent.RequestAccountDeletion) },
        hasLinkedParents = state.hasLinkedParents,
        linkedParentsLoaded = state.linkedParentsLoaded,
        hasOwnRemoteData = state.hasOwnRemoteData,
        ownDataState = state.ownDataState,
        onReloadOwnData = { viewModel.onEvent(ProfileEditorEvent.ReloadOwnData) },
        accountDeletionInProgress = state.accountDeletionInProgress,
    ) { updated ->
        viewModel.onEvent(ProfileEditorEvent.Save(updated))
        onClose()
    }
    state.requestError?.let { key ->
        val lang = LocalAppLanguage.current
        AlertDialog(
            onDismissRequest = { viewModel.onEvent(ProfileEditorEvent.DismissRequestError) },
            text = { Text(AppStrings.get(key, lang)) },
            confirmButton = {
                TextButton(onClick = { viewModel.onEvent(ProfileEditorEvent.DismissRequestError) }, shape = MaterialTheme.shapes.small) {
                    Text(AppStrings.get("action.ok", lang))
                }
            }
        )
    }
    PlatformBackHandler(enabled = state.ownAccountDeletionInProgress) { }
}
