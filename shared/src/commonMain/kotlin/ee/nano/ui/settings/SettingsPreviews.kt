package ee.nano.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import ee.nano.domain.enum.UserRole.CHILD
import ee.nano.domain.enum.UserRole.PARENT
import ee.nano.domain.model.DependentPerson
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.RoleChangeRequest
import ee.nano.domain.model.UserProfile
import ee.nano.sync.OwnDataState
import ee.nano.ui.common.ProvideAppWindow
import ee.nano.ui.theme.PollenPreviewTheme

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f)
@PreviewScreenSizes
@Composable
private fun SettingsScreenPreview() {
    PollenPreviewTheme {
        ProvideAppWindow {
            SettingsScreen(
                state = SettingsScreenState(
                    profile = UserProfile(nickname = "Mari", avatar = "🦊", role = PARENT),
                    isFirebaseAvailable = true,
                    roleChangeRequests = listOf(RoleChangeRequest(uid = "kid", nickname = "Jüri", avatar = "🐻", timestamp = 0L)),
                    linkedChildren = listOf(LinkedChild(uid = "kid", nickname = "Jüri", avatar = "🐻", colorIndex = 0)),
                    dependents = listOf(DependentPerson(id = "dep", nickname = "Vanaisa", avatar = "👴", colorIndex = 0))
                ),
                linkCalls = ChildLinkCalls.NONE,
                onEvent = {}
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun ProfileEditorPreview() {
    PollenPreviewTheme {
        SetupScreen(
            existingProfile = UserProfile(nickname = "Jüri", avatar = "🐻", role = CHILD),
            onCancel = {},
            onRequestRoleChange = {},
            onDeleteAccount = {},
            onRequestAccountDeletion = {},
            hasLinkedParents = true,
            linkedParentsLoaded = true,
            hasOwnRemoteData = true,
            ownDataState = OwnDataState.READY,
            onComplete = {}
        )
    }
}

@PreviewLightDark
@Preview(name = "Font 2x", fontScale = 2f)
@Composable
private fun SetupScreenFirstRunPreview() {
    PollenPreviewTheme {
        SetupScreen(onComplete = {})
    }
}
