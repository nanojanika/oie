package ee.nano.ui.diary

import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.SymptomMark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class SymptomCalendarInteractionContractTest {

    private val date = "2026-09-03"

    @Test
    fun `selected person uses symptom marks and ignores diary dates`() {
        val symptomOnlyDate = "2026-09-03"
        val unrelatedDiaryDate = "2026-09-04"
        val unrelatedRemoteDate = "2026-09-05"

        listOf(false, true).forEach { showOwnData ->
            val markedDates = resolveSymptomMarkedDates(
                activeTargetUid = "child",
                showOwnData = showOwnData,
                activeChildSymptomMarks = listOf(
                    SymptomMark(id = 1, date = symptomOnlyDate, targetUid = "child")
                ),
                localMarkedDates = setOf(unrelatedDiaryDate),
                remoteOwnSymptomDates = setOf(unrelatedRemoteDate)
            )

            assertEquals("showOwnData = $showOwnData", setOf(symptomOnlyDate), markedDates)
        }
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
        val remoteOwn = SymptomMark(id = 3, date = date, notes = "kauge", stationId = PollenStation.TARTU.id)

        val draft = createSymptomNoteDraft(
            isReadOnly = false,
            activeTargetUid = null,
            date = date,
            localMarks = emptyList(),
            remoteOwnMarks = listOf(remoteOwn),
            childMarks = emptyList()
        )

        assertEquals(SymptomNoteOrigin.REMOTE_OWN, draft?.origin)
        assertEquals(PollenStation.TARTU.id, draft?.markStationId)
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
        assertEquals(PollenStation.DEFAULT.id, draft?.markStationId)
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
    fun `the card snapshots the person's home and the day's synced mark ids`() {
        val marks = listOf(
            SymptomMark(id = 2, date = date),
            SymptomMark(id = 3, date = date),
            SymptomMark(id = 3, date = date),
            SymptomMark(id = 4, date = "2026-01-01")
        )

        assertEquals(listOf(2L, 3L), dayMarkIdsAtOpen(SymptomNoteOrigin.CHILD, date, remoteOwnMarks = emptyList(), childMarks = marks))
        assertEquals(listOf(2L, 3L), dayMarkIdsAtOpen(SymptomNoteOrigin.REMOTE_OWN, date, remoteOwnMarks = marks, childMarks = emptyList()))
        assertEquals(emptyList<Long>(), dayMarkIdsAtOpen(SymptomNoteOrigin.LOCAL, date, remoteOwnMarks = marks, childMarks = marks))
        assertEquals(RemovedDayMark.Home.Dependent("dep"), remoteMarkHome("dep", isDependent = true))
        assertEquals(RemovedDayMark.Home.Child("kid"), remoteMarkHome("kid", isDependent = false))
        assertEquals(RemovedDayMark.Home.OwnRemote, remoteMarkHome(null, isDependent = true))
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

    @Test
    fun `every existing-mark origin seeds the draft with the mark's own station`() {
        val stored = SymptomMark(id = 7, date = date, stationId = PollenStation.PARNU.id)

        val local = createSymptomNoteDraft(
            isReadOnly = false,
            activeTargetUid = null,
            date = date,
            localMarks = listOf(stored),
            remoteOwnMarks = emptyList(),
            childMarks = emptyList()
        )
        val remoteOwn = createSymptomNoteDraft(
            isReadOnly = false,
            activeTargetUid = null,
            date = date,
            localMarks = emptyList(),
            remoteOwnMarks = listOf(stored),
            childMarks = emptyList()
        )
        val child = createSymptomNoteDraft(
            isReadOnly = false,
            activeTargetUid = "child-1",
            date = date,
            localMarks = emptyList(),
            remoteOwnMarks = emptyList(),
            childMarks = listOf(stored)
        )

        listOf(local, remoteOwn, child).forEach { draft ->
            assertEquals(true, draft?.origin?.isExisting)
            assertEquals(PollenStation.PARNU.id, draft?.markStationId)
        }
    }

    @Test
    fun `an existing mark is corrected to the station the card was showing`() {
        val existing = SymptomMark(id = 7, date = date, notes = "vana", createdAt = 111L, stationId = PollenStation.TALLINN.id)

        val result = buildSymptomMarkForUpload(
            existing = existing,
            date = date,
            note = "uus",
            stationId = PollenStation.TARTU.id,
            now = 999L
        )

        assertEquals(PollenStation.TARTU.id, result.stationId)
        assertEquals("uus", result.notes)
        assertEquals(7L, result.id)
        assertEquals(111L, result.createdAt)
    }

    @Test
    fun `a note-only edit leaves an existing mark's station alone`() {
        val existing = SymptomMark(id = 7, date = date, notes = "vana", stationId = PollenStation.JOHVI.id)

        val result = buildSymptomMarkForUpload(
            existing = existing,
            date = date,
            note = "uus",
            stationId = existing.stationId,
            now = 999L
        )

        assertEquals(PollenStation.JOHVI.id, result.stationId)
    }

    @Test
    fun `a new mark takes the station chosen on its card`() {
        val result = buildSymptomMarkForUpload(
            existing = null,
            date = date,
            note = "uus",
            stationId = PollenStation.TARTU.id,
            now = 999L
        )

        assertEquals(PollenStation.TARTU.id, result.stationId)
        assertTrue(result.id > 0L && result.id != 999L)
        assertEquals(999L, result.createdAt)
    }

    @Test
    fun `a new mark's card opens at the selected station and an existing one at its own`() {
        val fresh = createSymptomNoteDraft(
            isReadOnly = false,
            activeTargetUid = null,
            date = "2026-09-04",
            localMarks = emptyList(),
            remoteOwnMarks = emptyList(),
            childMarks = emptyList()
        )
        val existing = createSymptomNoteDraft(
            isReadOnly = false,
            activeTargetUid = null,
            date = "2026-09-04",
            localMarks = listOf(SymptomMark(id = 3, date = "2026-09-04", stationId = PollenStation.PARNU.id)),
            remoteOwnMarks = emptyList(),
            childMarks = emptyList()
        )

        assertEquals(SymptomNoteOrigin.NEW_LOCAL, fresh?.origin)
        assertEquals(PollenStation.TARTU.id, fresh?.dialogStationId(PollenStation.TARTU.id))
        assertEquals(PollenStation.PARNU.id, existing?.dialogStationId(PollenStation.TARTU.id))
    }

    @Test
    fun `a local mark opens as LOCAL with its own id and station`() {
        val plain = SymptomMark(id = 3, date = "2026-09-04", notes = "plain", stationId = PollenStation.PARNU.id)
        val draft = createSymptomNoteDraft(
            isReadOnly = false,
            activeTargetUid = null,
            date = "2026-09-04",
            localMarks = listOf(plain),
            remoteOwnMarks = emptyList(),
            childMarks = emptyList()
        )

        assertEquals(SymptomNoteOrigin.LOCAL, draft?.origin)
        assertEquals(3L, draft?.markId)
        assertEquals(PollenStation.PARNU.id, draft?.markStationId)
    }

    @Test
    fun `a child card corrects the mark it opened on even after the listener dropped it`() {
        val opened = SymptomMark(id = 7, date = date, notes = "vana", createdAt = 111L, stationId = PollenStation.TALLINN.id)

        val result = resolveSymptomMarkForSave(
            opened = opened,
            live = null,
            date = date,
            note = "uus",
            stationId = PollenStation.TARTU.id,
            now = 999L
        )

        assertEquals(7L, result.id)
        assertEquals(111L, result.createdAt)
        assertEquals(PollenStation.TARTU.id, result.stationId)
    }

    @Test
    fun `a new child mark saved after one appeared adds the note to it and keeps its city`() {
        val live = SymptomMark(id = 5, date = date, notes = "teise seadme märkus", createdAt = 50L, stationId = PollenStation.JOHVI.id)

        val result = resolveSymptomMarkForSave(
            opened = null,
            live = live,
            date = date,
            note = "uus",
            stationId = PollenStation.DEFAULT.id,
            now = 999L
        )

        assertEquals(5L, result.id)
        assertEquals("the other writer's note stays", "teise seadme märkus\nuus", result.notes)
        assertEquals("the card never showed this mark's city, so the default must not overwrite it", PollenStation.JOHVI.id, result.stationId)
    }

    @Test
    fun `a new child mark with none appearing is new at the card's station`() {
        val result = resolveSymptomMarkForSave(
            opened = null,
            live = null,
            date = date,
            note = "uus",
            stationId = PollenStation.KURESSAARE.id,
            now = 999L
        )

        assertTrue("a random record id, not the clock", result.id > 0L && result.id != 999L)
        assertEquals(999L, result.createdAt)
        assertEquals(PollenStation.KURESSAARE.id, result.stationId)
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

    @Test
    fun `a selected linked child routes to the child's own path`() {
        assertEquals(
            SymptomMarkRoute.CHILD,
            resolveSymptomMarkRoute(childUid = "child-1", dependentId = null)
        )
    }

    @Test
    fun `a selected managed dependent routes to the dependent's own path`() {
        assertEquals(
            SymptomMarkRoute.DEPENDENT,
            resolveSymptomMarkRoute(childUid = null, dependentId = "dependent-7")
        )
    }

    @Test
    fun `a linked child takes precedence over a managed dependent`() {
        assertEquals(
            SymptomMarkRoute.CHILD,
            resolveSymptomMarkRoute(childUid = "child-1", dependentId = "dependent-7")
        )
    }

    @Test
    fun `no selected person routes nowhere rather than silently swallowing the write`() {
        assertEquals(
            SymptomMarkRoute.NONE,
            resolveSymptomMarkRoute(childUid = null, dependentId = null)
        )
    }
}
