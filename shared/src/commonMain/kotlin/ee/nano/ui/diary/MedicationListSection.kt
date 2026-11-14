package ee.nano.ui.diary

import ee.nano.domain.model.statusOn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ee.nano.ui.common.ClearWhenTurnedReadOnly
import ee.nano.domain.enum.MedicationStatus
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.ui.theme.AppIcons
import ee.nano.ui.theme.MedicationBlue
import ee.nano.ui.theme.MedicationGrey
import ee.nano.ui.theme.MedicationStripAlpha
import ee.nano.util.AppLanguage
import ee.nano.util.AppStrings
import ee.nano.util.DateUtils
import ee.nano.util.LocalAppLanguage
import ee.nano.ui.theme.EmojiSize
import ee.nano.ui.theme.labelExtraSmall
import ee.nano.ui.theme.labelTiny
import ee.nano.ui.theme.Spacing

@Composable
fun MedicationListSection(
    entries:         List<MedicationEntry>,
    medications:     List<MedicationRecord>,
    onEdit:          (MedicationEntry) -> Unit,
    onDelete:        (MedicationEntry) -> Unit,
    onAdd:           () -> Unit,
    today:           String,
    modifier:        Modifier                = Modifier,
    takenToday:      Set<Long>               = emptySet(),
    onMarkTaken:     ((Long) -> Unit)?       = null,
    onUnmarkTaken:   ((Long) -> Unit)?       = null,
    onManageTakenLogs: (() -> Unit)?         = null,
    readOnly:        Boolean                 = false,
    highlight:       CourseHighlight?        = null
) {
    val lang = LocalAppLanguage.current
    val medMap = medications.associateBy { it.id }

    val sorted = entries.sortedWith(
        compareBy<MedicationEntry> { when (it.statusOn(today)) {
            MedicationStatus.ACTIVE    -> 0
            MedicationStatus.PLANNED   -> 1
            MedicationStatus.COMPLETED -> 2
        } }.thenByDescending { it.startDate }
    )

    var confirmDeleteEntryId by rememberSaveable { mutableStateOf<Long?>(null) }
    val confirmDeleteEntry = confirmDeleteEntryId?.let { id -> entries.firstOrNull { it.id == id } }
    ClearWhenTurnedReadOnly(readOnly) { confirmDeleteEntryId = null }

    confirmDeleteEntry?.takeIf { !readOnly }?.let { entryToDelete ->
        val record = medMap[entryToDelete.medicationId]
        val displayName = record?.let { AppStrings.translateMedicationName(it.name, lang, it.isCustom) }
            ?: AppStrings.get("med.unknown", lang)
        val dateRange = buildString {
            append(DateUtils.isoToDisplay(entryToDelete.startDate))
            if (entryToDelete.endDate != null) append(" – ${DateUtils.isoToDisplay(entryToDelete.endDate)}")
        }
        AlertDialog(
            onDismissRequest = { confirmDeleteEntryId = null },
            title            = { Text(AppStrings.get("med.delete_course_title", lang)) },
            text             = {
                Text("$displayName\n$dateRange")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDelete(entryToDelete)
                        confirmDeleteEntryId = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text(AppStrings.get("action.delete", lang))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteEntryId = null }) {
                    Text(AppStrings.get("action.cancel", lang))
                }
            }
        )
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        FlowRow(
            modifier              = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text       = AppStrings.get("med.title", lang),
                style      = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color      = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.70f),
                modifier   = Modifier.align(Alignment.CenterVertically)
            )
            FlowRow(modifier = Modifier.align(Alignment.CenterVertically)) {
                if (onManageTakenLogs != null && sorted.isNotEmpty()) {
                    TextButton(onClick = onManageTakenLogs) {
                        Text(AppStrings.get("med.manage_doses", lang), style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (!readOnly) {
                    TextButton(onClick = onAdd) {
                        Text(AppStrings.get("med.add_course", lang), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        if (sorted.isEmpty()) {
            Text(
                text  = AppStrings.get("med.no_medications", lang),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            )
        } else {
            sorted.forEach { entry ->
                val record = medMap[entry.medicationId]
                val status = entry.statusOn(today)
                val alpha  = if (status == MedicationStatus.COMPLETED) 0.55f else 1.0f
                val color  = record?.let { medicationCategoryColor(it.category, it.name) } ?: MedicationGrey
                val displayName = record?.let { AppStrings.translateMedicationName(it.name, lang, it.isCustom) }
                    ?: AppStrings.get("med.unknown", lang)

                Card(
                    modifier  = Modifier.fillMaxWidth().courseHighlight(highlight, entry.id),
                    shape     = MaterialTheme.shapes.small,
                    colors    = CardDefaults.cardColors(
                        containerColor = color.copy(alpha = highlight.cardAlpha(entry.id))
                    ),
                    border    = highlight.cardBorder(entry.id),
                    elevation = CardDefaults.cardElevation(0.dp)
                ) {
                    Row(
                        modifier          = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                    ) {
                        Text(
                            text  = record?.icon?.ifEmpty { "💊" } ?: "💊",
                            fontSize = EmojiSize.Row
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text  = displayName,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
                            )
                            val dateRange = buildString {
                                append(DateUtils.isoToDisplay(entry.startDate))
                                if (entry.endDate != null) append(" – ${DateUtils.isoToDisplay(entry.endDate)}")
                                else if (status == MedicationStatus.ACTIVE) append(" –")
                            }
                            Text(
                                text  = dateRange,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha * 0.65f)
                            )
                        }
                        if (entry.reminderEnabled) {
                            Icon(
                                imageVector        = Icons.Default.Notifications,
                                contentDescription = AppStrings.get("med.reminder_active", lang),
                                modifier           = Modifier.size(14.dp),
                                tint               = color.copy(alpha = 0.70f)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(color.copy(alpha = 0.20f))
                                .padding(horizontal = 6.dp, vertical = Spacing.xxs)
                        ) {
                            Text(
                                text  = status.label(lang),
                                style = MaterialTheme.typography.labelTiny,
                                color = color
                            )
                        }
                        if (!readOnly) {
                            val courseLabel = courseA11yName(displayName, entry, status, lang)
                            IconButton(onClick = { confirmDeleteEntryId = entry.id }) {
                                Icon(
                                    imageVector        = Icons.Default.Delete,
                                    contentDescription = "${AppStrings.get("action.delete", lang)}: $courseLabel",
                                    modifier           = Modifier.size(16.dp),
                                    tint               = MaterialTheme.colorScheme.error.copy(alpha = 0.70f)
                                )
                            }
                            IconButton(onClick = { onEdit(entry) }) {
                                Icon(
                                    imageVector        = AppIcons.ChevronRight,
                                    contentDescription = "${AppStrings.get("action.edit", lang)}: $courseLabel",
                                    modifier           = Modifier.size(16.dp),
                                    tint               = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                                )
                            }
                        }
                    }

                    if (onMarkTaken != null &&
                        showsTakenRow(status, entry.id in takenToday, readOnly, entry.isActiveOnDate(today))) {
                        val isTaken = entry.id in takenToday
                        Row(
                            modifier              = Modifier
                                .fillMaxWidth()
                                .padding(start = 42.dp, bottom = Spacing.xs),
                            verticalAlignment     = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.sm)
                        ) {
                            if (isTaken) {
                                Text(
                                    text  = AppStrings.get("med.taken_today", lang),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = color.copy(alpha = 0.70f)
                                )
                                if (onUnmarkTaken != null && !readOnly) {
                                    TextButton(
                                        onClick      = { onUnmarkTaken(entry.id) },
                                        contentPadding = PaddingValues(
                                            horizontal = 6.dp, vertical = 0.dp
                                        )
                                    ) {
                                        Text(
                                            text  = AppStrings.get("med.undo_taken", lang),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                                        )
                                    }
                                }
                            } else if (!readOnly) {
                                Button(
                                    onClick        = { onMarkTaken(entry.id) },
                                    contentPadding = PaddingValues(
                                        horizontal = 10.dp, vertical = 2.dp
                                    ),
                                    colors         = ButtonDefaults.buttonColors(
                                        containerColor = color.copy(alpha = 0.15f),
                                        contentColor   = color
                                    )
                                ) {
                                    Text(
                                        text  = AppStrings.get("med.mark_taken", lang),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                        if (isTaken) {
                            EntryAuthorLine(
                                LocalDoseTakers.current.takerOf(entry.id, today),
                                Modifier.padding(start = 42.dp, bottom = Spacing.xs)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MedicationCalendarLegend(modifier: Modifier = Modifier) {
    val lang = LocalAppLanguage.current
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        FlowRow(
            modifier              = Modifier.fillMaxWidth().testTag(MEDICATION_LEGEND_TAG),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            verticalArrangement   = Arrangement.spacedBy(Spacing.xs)
        ) {
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 3.dp, height = 16.dp)
                        .background(MedicationBlue.copy(alpha = MedicationStripAlpha))
                )
                Text(
                    text     = AppStrings.get("calendar.med_active_legend", lang),
                    style    = MaterialTheme.typography.labelExtraSmall,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
                )
            }
            Row(
                verticalAlignment     = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs)
            ) {
                Canvas(modifier = Modifier.size(width = 3.dp, height = 16.dp)) {
                    drawLine(
                        color       = MedicationGrey.copy(alpha = MedicationStripAlpha),
                        start       = Offset(size.width / 2f, 0f),
                        end         = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height),
                        strokeWidth = size.width,
                        pathEffect  = PathEffect.dashPathEffect(floatArrayOf(4f, 4f))
                    )
                }
                Text(
                    text     = AppStrings.get("calendar.med_planned_legend", lang),
                    style    = MaterialTheme.typography.labelExtraSmall,
                    color    = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.60f)
                )
            }
            PollenLevelLegendItems()
        }
    }
}

internal const val MEDICATION_LEGEND_TAG = "medication-calendar-legend"

internal fun courseA11yName(displayName: String, entry: MedicationEntry, status: MedicationStatus, lang: AppLanguage): String {
    val dates = DateUtils.formatFullDate(entry.startDate, lang) +
        (entry.endDate?.let { " – ${DateUtils.formatFullDate(it, lang)}" } ?: "")
    return "$displayName, ${status.label(lang)}, $dates"
}

internal fun showsTakenRow(status: MedicationStatus, isTaken: Boolean, readOnly: Boolean, scheduled: Boolean): Boolean =
    status == MedicationStatus.ACTIVE && (isTaken || (!readOnly && scheduled))
