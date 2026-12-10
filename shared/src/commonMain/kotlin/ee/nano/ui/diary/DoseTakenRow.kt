package ee.nano.ui.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ee.nano.ui.common.rememberAccessibilityAnnouncer
import ee.nano.ui.theme.Spacing
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings

@Composable
internal fun DoseTakenRow(
    displayName: String,
    takenLabel: String,
    isTaken: Boolean,
    color: Color,
    canMark: Boolean,
    canUndo: Boolean,
    lang: AppLanguage,
    onMark: () -> Unit,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val announce = rememberAccessibilityAnnouncer()
    Row(
        modifier              = modifier.fillMaxWidth(),
        verticalAlignment     = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
    ) {
        if (isTaken) {
            Text(text = takenLabel, style = MaterialTheme.typography.labelSmall, color = color.copy(alpha = 0.70f))
        }
        if (if (isTaken) canUndo else canMark) {
            Button(
                onClick        = {
                    if (isTaken) onUndo() else onMark()
                    announce(doseTakenAnnouncement(displayName, taken = !isTaken, lang))
                },
                contentPadding = if (isTaken) PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                 else PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                colors         = if (isTaken) {
                    ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
                } else {
                    ButtonDefaults.buttonColors(containerColor = color.copy(alpha = 0.15f), contentColor = color)
                },
                shape = MaterialTheme.shapes.small
            ) {
                Text(
                    text  = AppStrings.get(if (isTaken) "med.undo_taken" else "med.mark_taken", lang),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
    }
}

internal fun doseTakenAnnouncement(displayName: String, taken: Boolean, lang: AppLanguage): String =
    AppStrings.get(if (taken) "med.taken_announcement" else "med.untaken_announcement", lang).replace("{name}", displayName)
