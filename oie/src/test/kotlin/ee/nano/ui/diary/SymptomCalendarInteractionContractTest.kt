package ee.nano.ui.diary

import ee.nano.domain.enum.OieStation
import ee.nano.domain.model.SymptomMark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SymptomCalendarInteractionContractTest {

    private val date = "2026-09-03"

    @Test
    fun `selected person uses symptom marks and ignores diary dates`() {
        val symptomOnlyDate = "2026-09-03"
        val unrelatedDiaryDate = "2026-09-04"

        val markedDates = resolveSymptomMarkedDates(
            activeTargetUid = "child",
            showOwnData = false,
            activeChildSymptomMarks = listOf(
                SymptomMark(id = 1, date = symptomOnlyDate, targetUid = "child")
            ),
            localMarkedDates = emptySet(),
            remoteOwnSymptomDates = emptySet()
        )

        assertEquals(setOf(symptomOnlyDate), markedDates)
        assertEquals(false, unrelatedDiaryDate in markedDates)
    }

    @Test
    fun `own person receives deduplicated local and remote mark union`() {
        assertEquals(
            setOf("2026-09-01", "2026-09-02", "2026-09-03"),
            resolveSymptomMarkedDates(
                activeTargetUid = null,
                showOwnData = true,
                activeChildSymptomMarks = emptyList(),
                localMarkedDates = setOf("2026-09-01", "2026-09-02"),
                remoteOwnSymptomDates = setOf("2026-09-02", "2026-09-03")
            )
        )
    }

    @Test
    fun `hidden own data has no marked dates`() {
        assertEquals(
            emptySet<String>(),
            resolveSymptomMarkedDates(
                activeTargetUid = null,
                showOwnData = false,
                activeChildSymptomMarks = emptyList(),
                localMarkedDates = setOf(date),
                remoteOwnSymptomDates = setOf(date)
            )
        )
    }

    @Test
    fun `read only calendar ignores tap and long press`() {
        assertEquals(
            SymptomDayTapAction.NONE,
            tapAction(isReadOnly = true)
        )
        assertNull(
            createSymptomNoteDraft(
                isReadOnly = true,
                activeTargetUid = null,
                date = date,
                localMarks = emptyList(),
                remoteOwnMarks = emptyList(),
                childMarks = emptyList()
            )
        )
    }

    @Test
    fun `child and remote only taps delegate while local and empty dates toggle locally`() {
        assertEquals(
            SymptomDayTapAction.DELEGATE,
            tapAction(activeTargetUid = "child")
        )
        assertEquals(
            SymptomDayTapAction.DELEGATE,
            tapAction(remoteOwnSymptomDates = setOf(date))
        )
        assertEquals(
            SymptomDayTapAction.TOGGLE_LOCAL,
            tapAction(localMarkedDates = setOf(date), remoteOwnSymptomDates = setOf(date))
        )
        assertEquals(SymptomDayTapAction.TOGGLE_LOCAL, tapAction())
    }

    @Test
    fun `long press carries the existing mark's station into the draft`() {
        val remoteOwn = SymptomMark(id = 3, date = date, notes = "kauge", stationId = OieStation.TARTU.id)

        val draft = createSymptomNoteDraft(
            isReadOnly = false,
            activeTargetUid = null,
            date = date,
            localMarks = emptyList(),
            remoteOwnMarks = listOf(remoteOwn),
            childMarks = emptyList()
        )

        assertEquals(SymptomNoteOrigin.REMOTE_OWN, draft?.origin)
        assertEquals(OieStation.TARTU.id, draft?.markStationId)
    }

    @Test
    fun `long press on an empty date seeds the draft with the default station`() {
        val draft = createSymptomNoteDraft(
            isReadOnly = false,
            activeTargetUid = null,
            date = date,
            localMarks = emptyList(),
            remoteOwnMarks = emptyList(),
            childMarks = emptyList()
        )

        assertEquals(SymptomNoteOrigin.NEW_LOCAL, draft?.origin)
        assertEquals(OieStation.DEFAULT.id, draft?.markStationId)
    }

    @Test
    fun `long press uses the active person's note and context`() {
        val own = SymptomMark(id = 1, date = date, notes = "own")
        val child = SymptomMark(id = 2, date = date, notes = "child", targetUid = "child")

        assertEquals(
            SymptomNoteDraft(
                date = date,
                text = "own",
                origin = SymptomNoteOrigin.LOCAL,
                targetUid = null,
                markId = own.id,
                markCreatedAt = own.createdAt,
                markStationId = own.stationId
            ),
            createSymptomNoteDraft(
                isReadOnly = false,
                activeTargetUid = null,
                date = date,
                localMarks = listOf(own),
                remoteOwnMarks = emptyList(),
                childMarks = listOf(child)
            )
        )
        assertEquals(
            SymptomNoteDraft(
                date = date,
                text = "child",
                origin = SymptomNoteOrigin.CHILD,
                targetUid = "child",
                markId = child.id,
                markCreatedAt = child.createdAt,
                markStationId = child.stationId
            ),
            createSymptomNoteDraft(
                isReadOnly = false,
                activeTargetUid = "child",
                date = date,
                localMarks = listOf(own),
                remoteOwnMarks = emptyList(),
                childMarks = listOf(child)
            )
        )
    }

    @Test
    fun `draft pins new and remote mark routing across restoration`() {
        val remote = SymptomMark(id = 2, date = date, notes = "remote", createdAt = 42)

        assertEquals(
            SymptomNoteOrigin.REMOTE_OWN,
            createSymptomNoteDraft(
                isReadOnly = false,
                activeTargetUid = null,
                date = date,
                localMarks = emptyList(),
                remoteOwnMarks = listOf(remote),
                childMarks = emptyList()
            )?.origin
        )
        assertEquals(
            SymptomNoteOrigin.NEW_CHILD,
            createSymptomNoteDraft(
                isReadOnly = false,
                activeTargetUid = "child",
                date = date,
                localMarks = emptyList(),
                remoteOwnMarks = emptyList(),
                childMarks = emptyList()
            )?.origin
        )
    }

    @Test
    fun `restored dialog date rederives the correct edit identity`() {
        val local = SymptomMark(id = 1, date = date)
        val remote = SymptomMark(id = 2, date = date)
        val child = SymptomMark(id = 3, date = date, targetUid = "child")

        assertEquals(
            SymptomDialogMarks(local = local, remote = null),
            resolveSymptomDialogMarks(date, false, listOf(local), listOf(remote), listOf(child))
        )
        assertEquals(
            SymptomDialogMarks(local = null, remote = child),
            resolveSymptomDialogMarks(date, true, listOf(local), listOf(remote), listOf(child))
        )
    }

    private fun tapAction(
        isReadOnly: Boolean = false,
        activeTargetUid: String? = null,
        localMarkedDates: Set<String> = emptySet(),
        remoteOwnSymptomDates: Set<String> = emptySet()
    ) = resolveSymptomDayTapAction(
        isReadOnly = isReadOnly,
        activeTargetUid = activeTargetUid,
        date = date,
        localMarkedDates = localMarkedDates,
        remoteOwnSymptomDates = remoteOwnSymptomDates
    )
}
