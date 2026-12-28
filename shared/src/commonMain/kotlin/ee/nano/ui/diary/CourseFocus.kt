package ee.nano.ui.diary

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import ee.nano.domain.model.MedicationEntry
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import ee.nano.ui.common.monotonicNowMillis
import kotlin.time.Duration.Companion.milliseconds

data class CourseFocus(
    val targetUid: String?,
    val entryId: Long,
    val byRemoteId: Boolean,
    val token: Long,
    val deadlineMillis: Long
) {
    fun isLive(nowMillis: Long = monotonicNowMillis()): Boolean = nowMillis < deadlineMillis

    companion object {
        val Saver: Saver<CourseFocus?, Any> = listSaver(
            save = { focus -> focus?.let { listOf(it.targetUid, it.entryId, it.byRemoteId, it.token, it.deadlineMillis) } ?: emptyList() },
            restore = { values ->
                values.takeIf { it.size == 5 }?.let {
                    CourseFocus(it[0] as String?, it[1] as Long, it[2] as Boolean, it[3] as Long, it[4] as Long)
                }
            }
        )
    }
}

internal const val COURSE_HIGHLIGHT_MS = 3_000L

internal const val COURSE_FOCUS_WAIT_MS = 15_000L

internal fun focusedCourse(
    entries: List<MedicationEntry>,
    localEntryIds: Set<Long>,
    focus: CourseFocus?,
    shownTargetUid: String?
): MedicationEntry? {
    if (focus == null || focus.targetUid != shownTargetUid) return null
    return entries.firstOrNull { entry ->
        val local = entry.id in localEntryIds
        val samePerson = !local || entry.targetUid == focus.targetUid
        val sameId = if (focus.byRemoteId) entry.remoteId == focus.entryId else local && entry.id == focus.entryId
        samePerson && sameId
    }
}

private data class ShownHighlight(val token: Long, val entryId: Long, val endsAtMillis: Long)

private const val SHOWN_HIGHLIGHT_FIELDS = 3

private val ShownHighlightSaver: Saver<ShownHighlight?, Any> = listSaver(
    save = { shown -> shown?.let { listOf(it.token, it.entryId, it.endsAtMillis) } ?: emptyList() },
    restore = { values -> values.takeIf { it.size == SHOWN_HIGHLIGHT_FIELDS }?.let { ShownHighlight(it[0], it[1], it[2]) } }
)

@Stable
class CourseHighlight internal constructor(
    val entryId: Long?,
    internal val requester: BringIntoViewRequester,
    private val color: Color,
    private val onPlaced: () -> Unit
) {
    internal fun border(id: Long): BorderStroke? = if (id == entryId) BorderStroke(2.dp, color) else null

    internal fun placed() = onPlaced()
}

private const val CARD_ALPHA = 0.08f
private const val HIGHLIGHTED_CARD_ALPHA = 0.20f

internal fun CourseHighlight?.cardAlpha(id: Long): Float = if (this != null && id == entryId) HIGHLIGHTED_CARD_ALPHA else CARD_ALPHA

internal fun CourseHighlight?.cardBorder(id: Long): BorderStroke? = this?.border(id)

internal fun Modifier.courseHighlight(highlight: CourseHighlight?, id: Long): Modifier =
    if (highlight == null || id != highlight.entryId) this
    else bringIntoViewRequester(highlight.requester).onPlaced { highlight.placed() }.testTag(COURSE_HIGHLIGHT_TAG)

@Composable
internal fun rememberCourseHighlight(
    focus: CourseFocus?,
    focused: MedicationEntry?,
    shownTargetUid: String?,
    onFocusShown: () -> Unit
): CourseHighlight {
    var shown by rememberSaveable(shownTargetUid, stateSaver = ShownHighlightSaver) { mutableStateOf<ShownHighlight?>(null) }
    var placed by remember(shown?.token) { mutableStateOf(false) }
    val requester = remember { BringIntoViewRequester() }
    val currentOnFocusShown by rememberUpdatedState(onFocusShown)

    LaunchedEffect(focus?.token, focused?.id) {
        val tap = focus ?: return@LaunchedEffect
        val course = focused ?: return@LaunchedEffect
        if (shown?.token != tap.token) shown = ShownHighlight(tap.token, course.id, endsAtMillis = 0L)
    }
    LaunchedEffect(focus?.token) {
        if (shown?.let { it.endsAtMillis == 0L && it.token != focus?.token } == true) shown = null
    }
    LaunchedEffect(shown?.token) {
        val current = shown ?: return@LaunchedEffect
        snapshotFlow { placed }.first { it }
        var endsAt = current.endsAtMillis
        if (endsAt == 0L) {
            requester.bringIntoView()
            endsAt = monotonicNowMillis() + COURSE_HIGHLIGHT_MS
            shown = current.copy(endsAtMillis = endsAt)
            currentOnFocusShown()
        }
        delay((endsAt - monotonicNowMillis()).coerceAtLeast(0L).milliseconds)
        shown = null
    }
    return CourseHighlight(shown?.entryId, requester, MaterialTheme.colorScheme.primary) { placed = true }
}

internal const val COURSE_HIGHLIGHT_TAG = "medication_course_highlight"
