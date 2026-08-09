package ee.nano.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import ee.nano.data.local.UserProfileStore
import ee.nano.notification.MedicationReminderReceiver
import ee.nano.ui.navigation.AppShell
import ee.nano.ui.theme.OieTheme

class MainActivity : ComponentActivity() {

    private var navigationIntent by mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        super.onCreate(savedInstanceState)
        navigationIntent = intent
        setContent {
            OieTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color    = MaterialTheme.colorScheme.background
                ) {
                    AppRoot(navigationIntent)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        navigationIntent = intent
    }
}

@Composable
fun AppRoot(intent: Intent? = null) {
    val context      = LocalContext.current
    val profileStore = remember { UserProfileStore(context) }
    val setupDone    = profileStore.isSetupComplete()

    val gotoDiaryMed = intent?.getBooleanExtra(MedicationReminderReceiver.EXTRA_GOTO_DIARY_MED, false) ?: false
    val targetUid    = intent?.getStringExtra(MedicationReminderReceiver.EXTRA_TARGET_UID)
    val entryId      = intent?.getLongExtra(MedicationReminderReceiver.EXTRA_ENTRY_ID, -1L) ?: -1L

    AppShell(
        forceOieTab = !setupDone,
        gotoDiaryMed   = gotoDiaryMed,
        initialTargetUid = targetUid,
        reminderEntryId = entryId
    )
}
