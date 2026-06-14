package ee.nano.ui.diary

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

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickMarkPicker(
    viewModel: CalendarViewModel,
    onPick:    (icon: String, timeSlot: TimeSlot, hour: Int?) -> Unit,
    onDismiss: () -> Unit
) {
    val customIcons by viewModel.allCustomIcons.collectAsState()

    var selectedIcon  by remember { mutableStateOf<String?>(null) }
    var timeSlot      by remember { mutableStateOf(TimeSlot.FULL_DAY) }
    var hour          by remember { mutableStateOf(0) }
    var showCustomDlg by remember { mutableStateOf(false) }

    if (showCustomDlg) {
        CustomIconDialog(
            onConfirm = { emoji ->
                if (emoji.isNotBlank()) {
                    viewModel.addCustomIcon(emoji.trim())
                    selectedIcon = emoji.trim()
                }
                showCustomDlg = false
            },
            onDismiss = { showCustomDlg = false }
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title  = { Text("Lisa kiirmärgis", fontWeight = FontWeight.Bold) },
        text   = {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {

                Text(
                    text      = "Ajavahemik",
                    style     = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color     = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TimeSlot.values().forEach { slot ->
                        FilterChip(
                            selected = slot == timeSlot,
                            onClick  = {
                                timeSlot = slot
                                if (slot != TimeSlot.HOURLY) hour = 0
                            },
                            label    = {
                                Text(
                                    slot.labelEt,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor     = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }

                Text(
                    text       = "Vali märgis",
                    style      = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
                )

                val allIcons = PREDEFINED_QUICK_MARK_ICONS + customIcons.map { it.icon }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    allIcons.forEach { emoji ->
                        EmojiButton(
                            emoji    = emoji,
                            selected = emoji == selectedIcon,
                            onClick  = { selectedIcon = if (selectedIcon == emoji) null else emoji }
                        )
                    }

                    OutlinedButton(
                        onClick = { showCustomDlg = true },
                        modifier = Modifier.height(44.dp)
                    ) {
                        Text("+", fontSize = 16.sp)
                        Spacer(Modifier.width(4.dp))
                        Text("Lisa oma", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val icon = selectedIcon
                    if (icon != null) {
                        onPick(icon, timeSlot, if (timeSlot == TimeSlot.HOURLY) hour else null)
                    }
                },
                enabled = selectedIcon != null
            ) {
                Text("Lisa")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Tühista") }
        }
    )
}

@Composable
private fun EmojiButton(
    emoji:    String,
    selected: Boolean,
    onClick:  () -> Unit
) {
    val bg = if (selected) MaterialTheme.colorScheme.primaryContainer
             else MaterialTheme.colorScheme.surfaceVariant

    Text(
        text      = emoji,
        fontSize  = 24.sp,
        textAlign = TextAlign.Center,
        modifier  = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick)
            .padding(8.dp)
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomIconDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Lisa oma märgis") },
        text  = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Sisesta emoji (kopeerige kleepimine on OK):",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
                )
                OutlinedTextField(
                    value         = text,
                    onValueChange = { text = it },
                    placeholder   = { Text("🌿") },
                    singleLine    = true,
                    modifier      = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(text) },
                enabled = text.isNotBlank()
            ) { Text("Lisa") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Tühista") }
        }
    )
}
