package ee.nano

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal const val GOOGLE_WEB_CLIENT_ID =
    "000000000000-xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx.apps.googleusercontent.com"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsSectionContent(
    syncViewModel:       SyncViewModel,
    authViewModel:       AuthViewModel? = null,
    onEditProfile:       () -> Unit,
    onDefaultTabChanged: ((String) -> Unit)? = null
) {
    val context        = LocalContext.current
    val profileStore   = remember { UserProfileStore(context) }
    val profile        by syncViewModel.profile.collectAsState()
    val isGuestSession by syncViewModel.isGuestSession.collectAsState()
    val pairingCode    by syncViewModel.pairingCode.collectAsState()
    val linkedChildren by syncViewModel.linkedChildren.collectAsState()
    val dependents     by syncViewModel.dependents.collectAsState()
    val isFirebase     by syncViewModel.isFirebaseAvailable.collectAsState()
    val lastError      by syncViewModel.lastError.collectAsState()
    val authState = authViewModel?.authState?.collectAsState()?.value

    var currentDefaultTab by remember { mutableStateOf(profile.resolvedDefaultTab) }

    var showLinkDialog    by remember { mutableStateOf(false) }
    var linkCodeInput     by remember { mutableStateOf("") }
    var linkingInProgress by remember { mutableStateOf(false) }

    var showAddDependentDialog by remember { mutableStateOf(false) }
    var depNicknameInput       by remember { mutableStateOf("") }
    var depAvatarInput         by remember { mutableStateOf(AVATAR_OPTIONS.first()) }

    if (showLinkDialog) {
        AlertDialog(
            onDismissRequest = { showLinkDialog = false },
            title  = { Text("Lisa laps") },
            text   = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Sisesta lapse jagamiskood:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                    )
                    OutlinedTextField(
                        value         = linkCodeInput,
                        onValueChange = { linkCodeInput = it.uppercase().take(8) },
                        placeholder   = { Text("XXXXXXXX") },
                        singleLine    = true,
                        modifier      = Modifier.fillMaxWidth()
                    )
                    if (lastError != null) {
                        Text(
                            lastError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        linkingInProgress = true
                        syncViewModel.linkChildByCode(linkCodeInput)
                        showLinkDialog = false
                        linkCodeInput  = ""
                        linkingInProgress = false
                    },
                    enabled = linkCodeInput.length == 8 && !linkingInProgress
                ) {
                    if (linkingInProgress) CircularProgressIndicator(modifier = Modifier.size(18.dp))
                    else Text("Seo")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLinkDialog = false; syncViewModel.clearLastError() }) {
                    Text("Tühista")
                }
            }
        )
    }

    if (showAddDependentDialog) {
        AlertDialog(
            onDismissRequest = {
                showAddDependentDialog = false
                depNicknameInput = ""
                depAvatarInput   = AVATAR_OPTIONS.first()
            },
            title = { Text("Lisa hallatav isik") },
            text  = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value         = depNicknameInput,
                        onValueChange = { depNicknameInput = it.take(30) },
                        label         = { Text("Nimi") },
                        placeholder   = { Text("nt. Isa") },
                        singleLine    = true,
                        modifier      = Modifier.fillMaxWidth()
                    )
                    Text(
                        text  = "Vali avatar",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier              = Modifier.fillMaxWidth()
                    ) {
                        AVATAR_OPTIONS.forEach { emoji ->
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (emoji == depAvatarInput)
                                            MaterialTheme.colorScheme.primaryContainer
                                        else
                                            MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .border(
                                        2.dp,
                                        if (emoji == depAvatarInput)
                                            MaterialTheme.colorScheme.primary
                                        else
                                            MaterialTheme.colorScheme.outlineVariant,
                                        CircleShape
                                    )
                                    .clickable { depAvatarInput = emoji },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(emoji, fontSize = 20.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick  = {
                        syncViewModel.createDependent(depNicknameInput.trim(), depAvatarInput)
                        showAddDependentDialog = false
                        depNicknameInput = ""
                        depAvatarInput   = AVATAR_OPTIONS.first()
                    },
                    enabled  = depNicknameInput.isNotBlank()
                ) { Text("Lisa") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showAddDependentDialog = false
                    depNicknameInput = ""
                    depAvatarInput   = AVATAR_OPTIONS.first()
                }) { Text("Tühista") }
            }
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {

        TopAppBar(
            title = {
                Text(
                    text       = "Seaded",
                    style      = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            colors = TopAppBarDefaults.smallTopAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {

            if (profile.nickname.isBlank()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape    = MaterialTheme.shapes.large,
                    colors   = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Column(
                        modifier              = Modifier.padding(16.dp),
                        verticalArrangement   = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text       = "Seadista profiil",
                            style      = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color      = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text  = "Lisa nimi ja avatar, et jälgida sümptomeid ning sünkroonida andmeid.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f)
                        )
                        Button(
                            onClick  = onEditProfile,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Seadista")
                        }
                    }
                }
            } else {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape    = MaterialTheme.shapes.large,
                    colors   = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer
                    )
                ) {
                    Row(
                        modifier              = Modifier.padding(16.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text(profile.avatar, fontSize = 48.sp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text       = profile.nickname,
                                style      = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color      = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text  = if (profile.isParent) "Vanem" else "Laps",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.70f)
                            )
                            if (isGuestSession) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text  = "Sisse logitud teises seadmes",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.60f)
                                )
                            }
                        }
                        if (!isGuestSession) {
                            IconButton(onClick = onEditProfile) {
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = "Muuda profiili",
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            }

            if (!isFirebase) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors   = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Text(
                        text    = "Firebase pole saadaval. Asenda google-services.json " +
                                  "oma Firebase projekti seadistusega, et sünkroonimine lubada.",
                        style   = MaterialTheme.typography.bodySmall,
                        color   = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Divider()

            if (profile.isChild) {
                SectionLabel("Jaga vanemaga")

                var showCode by remember { mutableStateOf(false) }

                if (showCode) {
                    val existingCode = pairingCode ?: profile.pairingCode
                    if (existingCode != null) {
                        PairingCodeCard(
                            code      = existingCode,
                            onCopy    = { copyToClipboard(context, existingCode) },
                            onRefresh = { syncViewModel.generatePairingCode() }
                        )
                    } else {
                        OutlinedButton(
                            onClick  = { syncViewModel.generatePairingCode() },
                            modifier = Modifier.fillMaxWidth(),
                            enabled  = isFirebase
                        ) {
                            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Genereeri jagamiskood")
                        }
                    }
                } else {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape    = MaterialTheme.shapes.large,
                        colors   = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    ) {
                        Row(
                            modifier              = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = isFirebase) {
                                    if ((pairingCode ?: profile.pairingCode) == null) {
                                        syncViewModel.generatePairingCode()
                                    }
                                    showCode = true
                                }
                                .padding(16.dp),
                            verticalAlignment     = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text("🤝", fontSize = 24.sp)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text       = "Jaga koodi vanemaga",
                                style      = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color      = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            if (profile.isChild) {
                Divider()
                SectionLabel("Vaikimisi vaade")

                val tabOptions = listOf(
                    UserProfile.DEFAULT_TAB_SYMPTOM to "Sümptom",
                    UserProfile.DEFAULT_TAB_ALLERGY to "Allergia",
                    UserProfile.DEFAULT_TAB_OIE  to "Õietolm"
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    tabOptions.forEach { (tabKey, tabLabel) ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    currentDefaultTab = tabKey
                                    profileStore.setDefaultTab(tabKey)
                                    onDefaultTabChanged?.invoke(tabKey)
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment     = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector        = if (currentDefaultTab == tabKey)
                                    Icons.Default.RadioButtonChecked
                                else
                                    Icons.Default.RadioButtonUnchecked,
                                contentDescription = null,
                                tint               = if (currentDefaultTab == tabKey)
                                    MaterialTheme.colorScheme.primary
                                else
                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                                modifier           = Modifier.size(20.dp)
                            )
                            Text(
                                text  = tabLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            if (profile.isParent) {
                SectionLabel("Minu lapsed")

                OutlinedButton(
                    onClick  = { showLinkDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled  = isFirebase
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Lisa laps")
                }

                if (linkedChildren.isEmpty()) {
                    Text(
                        text  = "Ühtegi last pole veel seotud.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.50f),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    linkedChildren.forEach { child ->
                        LinkedChildRow(
                            child    = child,
                            onUnlink = { syncViewModel.unlinkChild(child.uid) }
                        )
                    }
                }
            }

            if (profile.isParent) {
                Divider()
                SectionLabel("Hallatavad isikud")

                Text(
                    text  = "Lisa isikuid, kelle sümptomeid haldad ise (nt. vanem pereliige " +
                            "ilma nutitelefonita). Neil ei pea olema rakendust.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f),
                    modifier = Modifier.padding(bottom = 4.dp)
                )

                OutlinedButton(
                    onClick  = { showAddDependentDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                    enabled  = isFirebase
                ) {
                    Icon(Icons.Default.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Lisa isik")
                }

                if (dependents.isEmpty()) {
                    Text(
                        text  = "Ühtegi hallatavat isikut pole lisatud.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.50f),
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                } else {
                    dependents.forEach { dep ->
                        DependentPersonRow(
                            dependent = dep,
                            onDelete  = { syncViewModel.deleteDependent(dep.id) }
                        )
                    }
                }
            }

            if (authViewModel != null) {
                Divider()
                SectionLabel("Google konto")

                when {
                    authState is AuthViewModel.AuthState.SignedIn &&
                    authState.uid != "offline" -> {
                        Row(
                            modifier              = Modifier.fillMaxWidth(),
                            verticalAlignment     = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    text  = authState.displayName ?: "Google konto",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    text  = "Google'iga sisse logitud",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f)
                                )
                            }
                            OutlinedButton(
                                onClick  = { syncViewModel.signOut() },
                                colors   = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                )
                            ) { Text("Logi välja") }
                        }
                    }
                    authState is AuthViewModel.AuthState.Loading -> {
                        Button(
                            onClick  = {},
                            enabled  = false,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            CircularProgressIndicator(
                                modifier    = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color       = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Sisselogimine…")
                        }
                    }
                    else -> {
                        if (authState is AuthViewModel.AuthState.Error) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors   = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer
                                )
                            ) {
                                Text(
                                    text     = (authState as AuthViewModel.AuthState.Error).message,
                                    style    = MaterialTheme.typography.bodySmall,
                                    color    = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                        Text(
                            text  = "Logi Google kontoga sisse, et kasutada rakendust mitmel seadmel.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                        )
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick  = { authViewModel.signInWithGoogle(context, GOOGLE_WEB_CLIENT_ID) },
                            modifier = Modifier.fillMaxWidth(),
                            enabled  = isFirebase && authState !is AuthViewModel.AuthState.Loading
                        ) {
                            Text("Logi sisse Google'iga")
                        }
                        TextButton(
                            onClick  = { authViewModel.signInWithGoogleAnyAccount(context, GOOGLE_WEB_CLIENT_ID) },
                            enabled  = isFirebase && authState !is AuthViewModel.AuthState.Loading
                        ) {
                            Text(
                                text  = "Kasuta teist Google kontot",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)
                            )
                        }
                    }
                }
            }

            lastError?.let { err ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors   = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Row(
                        modifier              = Modifier.padding(12.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text     = err,
                            style    = MaterialTheme.typography.bodySmall,
                            color    = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { syncViewModel.clearLastError() }) {
                            Text("OK")
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
        }
    }
}

@Composable
private fun PairingCodeCard(
    code:      String,
    onCopy:    () -> Unit,
    onRefresh: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape    = MaterialTheme.shapes.medium,
        colors   = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        )
    ) {
        Column(
            modifier              = Modifier.padding(16.dp),
            horizontalAlignment   = Alignment.CenterHorizontally,
            verticalArrangement   = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text       = "Jagamiskood",
                style      = MaterialTheme.typography.labelMedium,
                color      = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.65f)
            )
            Text(
                text       = code,
                style      = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color      = MaterialTheme.colorScheme.onSecondaryContainer,
                letterSpacing = 4.sp
            )
            Text(
                text  = "Anna see kood vanemale. Kood on ühe kasutuse jaoks.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.65f),
                textAlign = TextAlign.Center
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onCopy) {
                    Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Kopeeri")
                }
                TextButton(onClick = onRefresh) { Text("Uuenda") }
            }
        }
    }
}

@Composable
private fun LinkedChildRow(
    child:    LinkedChild,
    onUnlink: () -> Unit
) {
    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment    = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(child.avatar, fontSize = 28.sp)
            Text(
                text  = child.nickname,
                style = MaterialTheme.typography.bodyLarge
            )
        }
        IconButton(onClick = onUnlink) {
            Icon(
                Icons.Default.Delete,
                contentDescription = "Eemalda",
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun DependentPersonRow(
    dependent: DependentPerson,
    onDelete:  () -> Unit
) {
    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(dependent.avatar, fontSize = 28.sp)
            Column {
                Text(
                    text  = dependent.nickname,
                    style = MaterialTheme.typography.bodyLarge
                )
                Text(
                    text  = "Hallatav isik",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.50f)
                )
            }
        }
        IconButton(onClick = onDelete) {
            Icon(
                Icons.Default.Delete,
                contentDescription = "Eemalda",
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Pairing code", text))
}
