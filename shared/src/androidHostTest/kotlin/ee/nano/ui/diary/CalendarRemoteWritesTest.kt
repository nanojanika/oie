package ee.nano.ui.diary

import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.MedicationTakenLog
import ee.nano.domain.model.SymptomMark
import ee.nano.domain.sync.RemoteWriteRouter
import ee.nano.testsupport.FakeDayMarkRepository
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.FakePollenRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.calendarViewModel
import ee.nano.testsupport.selectedContextRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarRemoteWritesTest {

    private val dispatcher = StandardTestDispatcher()
    private val profiles = FakeUserProfileRepository()
    private val sync = FakeSyncRoles().apply { currentUid.value = "me" }
    private val router = mockk<RemoteWriteRouter>(relaxed = true)
    private val dayMarks = FakeDayMarkRepository()

    init {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private val viewModel = calendarViewModel(
        pollenRepo = FakePollenRepository(emptyList()),
        reminderScheduler = FakeMedicationReminderScheduler(),
        profileStore = profiles,
        sync = sync,
        remoteWrites = router,
        dayMarks = dayMarks,
        contextRepo = selectedContextRepository(profiles)
    )

    @Test
    fun `a child's long-pressed day without an opened mark joins the live mark of that day`() {
        val live = SymptomMark(id = 5L, date = DATE, notes = "aevastab", stationId = 2)
        sync.childrenSymptomMarks.value = mapOf(CHILD to listOf(live))
        val sent = slot<SymptomMark>()
        every { router.updateChildSymptomMark(CHILD, capture(sent)) } returns true

        assertTrue(viewModel.saveRemoteSymptomMark(CHILD, null, DATE, "köhib", 1, null, 1, NOW))

        assertEquals(5L, sent.captured.id)
        assertEquals("the live mark's place is kept", 2, sent.captured.stationId)
        assertTrue(sent.captured.notes.contains("aevastab") && sent.captured.notes.contains("köhib"))
    }

    @Test
    fun `a long-pressed day the router refuses reports nothing written, so no undo is offered`() {
        every { router.updateChildSymptomMark(CHILD, any()) } returns false
        every { router.uploadDependentSymptomMark(DEPENDENT, any()) } returns false

        assertFalse(viewModel.saveRemoteSymptomMark(CHILD, null, DATE, "", 1, null, 1, NOW))
        assertFalse(viewModel.saveRemoteSymptomMark(null, DEPENDENT, DATE, "", 1, null, 1, NOW))
    }

    @Test
    fun `a dependent's long-pressed day goes to the dependent's route and no one selected writes nothing`() {
        every { router.uploadDependentSymptomMark(DEPENDENT, any()) } returns true
        assertTrue(viewModel.saveRemoteSymptomMark(null, DEPENDENT, DATE, "", 1, null, 1, NOW))
        verify { router.uploadDependentSymptomMark(DEPENDENT, any()) }

        assertFalse(viewModel.saveRemoteSymptomMark(null, null, DATE, "", 1, null, 1, NOW))
        verify(exactly = 0) { router.updateChildSymptomMark(any(), any()) }
    }

    @Test
    fun `an own remote mark edit goes out only signed in and reports the router's answer`() {
        val mark = SymptomMark(id = 1L, date = DATE)
        every { router.onSymptomMarkToggled("", mark, null) } returns true

        sync.currentUid.value = null
        assertFalse(viewModel.updateOwnRemoteMark(mark))
        verify(exactly = 0) { router.onSymptomMarkToggled(any(), any(), any()) }

        sync.currentUid.value = "me"
        assertTrue(viewModel.updateOwnRemoteMark(mark))
        every { router.onSymptomMarkToggled("", mark, null) } returns false
        assertFalse(viewModel.updateOwnRemoteMark(mark))
    }

    @Test
    fun `day taps and taken logs are handed to the router for the person given`() {
        val log = MedicationTakenLog(id = 3L, medicationEntryId = 4L, date = DATE, takenByUid = viewModel.currentUid())

        viewModel.toggleChildSymptomMark(CHILD, DATE)
        viewModel.toggleDependentSymptomMark(DEPENDENT, DATE)
        viewModel.deleteOwnRemoteSymptomMarkByDate(DATE)
        viewModel.uploadMedicationTakenLog(log, CHILD)
        viewModel.deleteMedicationTakenLogRemote(3L, DEPENDENT)
        val entry = MedicationEntry(id = 4L, medicationId = 5L, startDate = DATE)
        val record = MedicationRecord(id = 5L, name = "Zyrtec")
        viewModel.uploadMedicationEntry(entry, CHILD, record)
        viewModel.deleteMedicationEntryRemote(4L, DEPENDENT)

        assertEquals("me", log.takenByUid)
        verify { router.toggleChildSymptomMark(CHILD, DATE) }
        verify { router.toggleDependentSymptomMark(DEPENDENT, DATE) }
        verify { router.deleteOwnRemoteSymptomMarkByDate(DATE) }
        verify { router.uploadMedicationTakenLog(log, CHILD) }
        verify { router.deleteMedicationTakenLogRemote(3L, DEPENDENT) }
        verify { router.uploadMedicationEntry(entry, CHILD, record, remoteOnly = true) }
        verify { router.deleteMedicationEntryRemote(4L, DEPENDENT) }
    }

    private val removedMark = SymptomMark(id = 5L, date = DATE, notes = "aevastab", createdAt = 7L, stationId = 2)
    private val answers = mutableListOf<Boolean>()

    private fun restore(removed: RemovedDayMark) {
        viewModel.restoreDayMark(removed) { answers += it }
        dispatcher.scheduler.runCurrent()
    }

    @Test
    fun `each remote removal is restored through the router for its home and person, stamped`() {
        every { router.toggleChildSymptomMark(CHILD, DATE) } returns removedMark
        every { router.toggleDependentSymptomMark(DEPENDENT, DATE) } returns removedMark.copy(id = 6L)
        every { router.deleteOwnRemoteSymptomMarkByDate(DATE) } returns removedMark.copy(id = 7L)
        every { router.restoreRemoteSymptomMark(any(), any(), any(), any()) } returns true

        val removals = listOf(
            requireNotNull(viewModel.toggleChildSymptomMark(CHILD, DATE)),
            requireNotNull(viewModel.toggleDependentSymptomMark(DEPENDENT, DATE)),
            requireNotNull(viewModel.deleteOwnRemoteSymptomMarkByDate(DATE))
        )
        removals.forEach(::restore)

        assertEquals(listOf(CHILD, DEPENDENT, null), removals.map { it.personKey })
        assertEquals(listOf(true, true, true), answers)
        verify { router.restoreRemoteSymptomMark(RemoteWriteRouter.MarkHome.CHILD, CHILD, removedMark, any()) }
        verify { router.restoreRemoteSymptomMark(RemoteWriteRouter.MarkHome.DEPENDENT, DEPENDENT, removedMark.copy(id = 6L), any()) }
        verify { router.restoreRemoteSymptomMark(RemoteWriteRouter.MarkHome.OWN, null, removedMark.copy(id = 7L), any()) }
    }

    @Test
    fun `a tap on the owner's day removes every own mark of it, the other phone's too, and one undo restores them all`() {
        every { router.deleteOwnRemoteSymptomMarkByDate(DATE) } returns removedMark.copy(id = 7L)
        every { router.deleteOtherOwnRemoteSymptomMarks(DATE, 7L) } returns listOf(removedMark.copy(id = 8L))
        every { router.restoreRemoteSymptomMark(any(), any(), any(), any(), any()) } returns true

        val removed = requireNotNull(viewModel.deleteOwnRemoteSymptomMarkByDate(DATE))
        assertEquals(listOf(8L), removed.alongWith.map { it.mark.id })
        restore(removed)

        assertEquals(listOf(true), answers)
        verify { router.restoreRemoteSymptomMark(RemoteWriteRouter.MarkHome.OWN, null, removedMark.copy(id = 7L), any(), setOf(8L)) }
        verify { router.restoreRemoteSymptomMark(RemoteWriteRouter.MarkHome.OWN, null, removedMark.copy(id = 8L), any(), setOf(7L)) }
    }

    @Test
    fun `un-marking the owner's local day also removes the other phone's mark of it, in the same removal`() {
        val local = SymptomMark(id = 3L, date = DATE)
        dispatcher.scheduler.runCurrent()
        kotlinx.coroutines.runBlocking { dayMarks.insertSymptomMark(local) }
        every { router.deleteOtherOwnRemoteSymptomMarks(DATE, 3L) } returns listOf(removedMark.copy(id = 9L))
        var removed: RemovedDayMark? = null

        viewModel.toggleSymptomMark(DATE) { removed = it }
        dispatcher.scheduler.runCurrent()

        assertEquals(3L, removed?.mark?.id)
        assertEquals(listOf(9L), removed?.alongWith?.map { it.mark.id })
    }

    @Test
    fun `the day card's confirmed delete goes to the router for the card's home and marks, and a quick tap on it after offers nothing`() {
        every { router.deleteConfirmedSymptomMark(RemoteWriteRouter.MarkHome.CHILD, CHILD, DATE, 5L, setOf(5L)) } returns listOf(removedMark)
        every { router.deleteConfirmedSymptomMark(RemoteWriteRouter.MarkHome.OWN, null, DATE, 7L, setOf(7L)) } returns listOf(removedMark.copy(id = 7L))
        every { router.toggleChildSymptomMark(CHILD, DATE) } returns removedMark
        every { router.deleteOwnRemoteSymptomMarkByDate(DATE) } returns removedMark.copy(id = 7L)

        viewModel.deleteConfirmedRemoteSymptomMark(RemovedDayMark.Home.Child(CHILD), DATE, 5L, setOf(5L))
        viewModel.deleteConfirmedRemoteSymptomMark(RemovedDayMark.Home.OwnRemote, DATE, 7L, setOf(7L))

        verify { router.deleteConfirmedSymptomMark(RemoteWriteRouter.MarkHome.CHILD, CHILD, DATE, 5L, setOf(5L)) }
        verify { router.deleteConfirmedSymptomMark(RemoteWriteRouter.MarkHome.OWN, null, DATE, 7L, setOf(7L)) }
        assertEquals(null, viewModel.toggleChildSymptomMark(CHILD, DATE))
        assertEquals(null, viewModel.deleteOwnRemoteSymptomMarkByDate(DATE))
    }

    @Test
    fun `a dependent's confirmed delete stays a dependent's while the dependents list is empty`() {
        sync.dependents.value = emptyList()

        viewModel.deleteConfirmedRemoteSymptomMark(RemovedDayMark.Home.Dependent(DEPENDENT), DATE, 6L, setOf(6L, 8L))

        verify { router.deleteConfirmedSymptomMark(RemoteWriteRouter.MarkHome.DEPENDENT, DEPENDENT, DATE, 6L, setOf(6L, 8L)) }
        verify(exactly = 0) { router.deleteConfirmedSymptomMark(RemoteWriteRouter.MarkHome.CHILD, any(), any(), any(), any()) }
    }

    @Test
    fun `a tap that adds a mark offers nothing to restore`() {
        every { router.toggleChildSymptomMark(CHILD, DATE) } returns null
        every { router.deleteOwnRemoteSymptomMarkByDate(DATE) } returns null

        assertEquals(null, viewModel.toggleChildSymptomMark(CHILD, DATE))
        assertEquals(null, viewModel.deleteOwnRemoteSymptomMarkByDate(DATE))
    }

    @Test
    fun `a quick second tap on a mark the listener still shows offers it only once, until it is restored`() {
        every { router.toggleChildSymptomMark(CHILD, DATE) } returns removedMark
        every { router.restoreRemoteSymptomMark(any(), any(), any(), any()) } returns true

        val first = viewModel.toggleChildSymptomMark(CHILD, DATE)
        val second = viewModel.toggleChildSymptomMark(CHILD, DATE)
        restore(requireNotNull(first))
        val afterRestore = viewModel.toggleChildSymptomMark(CHILD, DATE)

        assertEquals(null, second)
        assertEquals(first, afterRestore)
    }

    @Test
    fun `a parent-written own mark is not restored over a mark made here meanwhile`() {
        runBlocking { dayMarks.insertSymptomMark(SymptomMark(id = 9L, date = DATE)) }

        restore(RemovedDayMark(removedMark, RemovedDayMark.Home.OwnRemote))

        assertEquals(listOf(false), answers)
        verify(exactly = 0) { router.restoreRemoteSymptomMark(any(), any(), any(), any()) }
    }

    @Test
    fun `a restore that fails is logged and reports nothing written`() {
        every { router.restoreRemoteSymptomMark(any(), any(), any(), any()) } throws IllegalStateException("disk")

        restore(RemovedDayMark(removedMark, RemovedDayMark.Home.Child(CHILD)))

        assertEquals(listOf(false), answers)
    }

    @Test
    fun `the write-rejected notice is dismissed on the sync role`() {
        sync.writeRejected.value = true
        viewModel.dismissWriteRejected()
        assertFalse(sync.writeRejected.value)
    }

    private companion object {
        const val CHILD = "kid"
        const val DEPENDENT = "dep"
        const val DATE = "2026-09-20"
        const val NOW = 1_000L
    }
}
