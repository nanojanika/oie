package ee.nano.ui.analysis

import androidx.lifecycle.SavedStateHandle
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.domain.usecase.GetMergedPollenDataUseCase
import ee.nano.testsupport.FakeCsvFileWriter
import ee.nano.testsupport.FakeForecastRepository
import ee.nano.testsupport.FakePendingExportFileStore
import ee.nano.testsupport.FakePollenRepository
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.analysisDataViewModel
import ee.nano.util.AppLanguage
import ee.nano.domain.repository.ICsvFileWriter
import io.mockk.every
import io.mockk.mockk
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class AnalysisDataViewModelSavedStateTest {

    private val profileStore = FakeUserProfileRepository()
    private val clock = TestClock("2026-08-14T00:00:00Z")
    private val store = FakePendingExportFileStore()
    private val files = FakeCsvFileWriter()
    private val exportCsv = mockk<ExportCsvUseCase>().also { every { it.invoke(any(), any()) } returns "stub\n" }

    init {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(savedState: SavedStateHandle) = analysisDataViewModel(
        profileStore = profileStore,
        clock = clock,
        getMergedPollenData = GetMergedPollenDataUseCase(FakePollenRepository(emptyList()), FakeForecastRepository(), clock),
        exportCsvUseCase = exportCsv,
        pendingExports = store,
        csvFiles = files,
        savedState = savedState,
    ).also { advanceUntilIdle() }

    private suspend fun TestScope.export(vm: AnalysisDataViewModel, action: CsvExportAction): CsvExportEvent {
        val event = async { vm.csvExportEvent.first() }
        vm.exportCsv(action, AppLanguage.EN, setOf("self"))
        advanceUntilIdle()
        return event.await()
    }

    @Test
    fun `a save stages the csv, and a view model rebuilt from the handle takes it once`() = runTest {
        val handle = SavedStateHandle()
        val event = export(viewModel(handle), CsvExportAction.SAVE) as CsvExportEvent.Save
        val fileName = handle.get<String>(KEY_PENDING_SAVE)!!
        assertNotEquals("staged under its own name, not the one the user saves under", event.payload.fileName, fileName)
        assertEquals("stub\n", store.files[fileName])

        val restored = viewModel(SavedStateHandle(mapOf(KEY_PENDING_SAVE to fileName)))

        assertEquals("stub\n", restored.takePendingSaveCsv())
        assertTrue("the file is deleted once taken", store.files.isEmpty())
        assertNull("taken once", restored.takePendingSaveCsv())
    }

    @Test
    fun `a pending file that is gone reads as nothing, so the screen reports the failure`() = runTest {
        val restored = viewModel(SavedStateHandle(mapOf(KEY_PENDING_SAVE to "gone.csv")))

        assertNull(restored.takePendingSaveCsv())
    }

    @Test
    fun `a cancelled picker deletes the staged file and forgets its name`() = runTest {
        val handle = SavedStateHandle()
        val vm = viewModel(handle)
        export(vm, CsvExportAction.SAVE)

        vm.discardPendingSave()
        advanceUntilIdle()

        assertTrue(store.files.isEmpty())
        assertFalse(handle.contains(KEY_PENDING_SAVE))
    }

    @Test
    fun `a csv that cannot be staged fails the export instead of opening the picker`() = runTest {
        store.failWrites = true
        val handle = SavedStateHandle()

        assertEquals(CsvExportEvent.Failed, export(viewModel(handle), CsvExportAction.SAVE))
        assertFalse(handle.contains(KEY_PENDING_SAVE))
    }

    @Test
    fun `a share writes its file before the event and stages nothing`() = runTest {
        val handle = SavedStateHandle()

        val event = export(viewModel(handle), CsvExportAction.SHARE) as CsvExportEvent.Share

        assertEquals(mapOf(event.payload.fileName to "stub\n"), files.shareFiles)
        assertEquals("content://test.fileprovider/pollen_exports/${event.payload.fileName}", event.contentUri)
        assertFalse(handle.contains(KEY_PENDING_SAVE))
        assertTrue(store.files.isEmpty())
    }

    @Test
    fun `a share file that cannot be written reports a share failure`() = runTest {
        files.failShareWrites = true

        assertEquals(CsvExportEvent.ShareFailed, export(viewModel(SavedStateHandle()), CsvExportAction.SHARE))
    }

    @Test
    fun `the picker result is written through the injected writer and reported saved`() = runTest {
        val handle = SavedStateHandle()
        val vm = viewModel(handle)
        export(vm, CsvExportAction.SAVE)
        var result: Boolean? = null

        vm.savePendingTo(DOC) { result = it }
        advanceUntilIdle()

        assertEquals(mapOf(DOC to "stub\n"), files.documents)
        assertEquals(emptyList<String>(), files.deletedDocuments)
        assertEquals(true, result)
        assertTrue(store.files.isEmpty())
    }

    @Test
    fun `nothing pending or a failed write reports not saved and deletes the empty document`() = runTest {
        val vm = viewModel(SavedStateHandle())
        var result: Boolean? = null

        vm.savePendingTo(DOC) { result = it }
        advanceUntilIdle()
        assertEquals(false, result)
        assertEquals(listOf(DOC), files.deletedDocuments)

        export(vm, CsvExportAction.SAVE)
        files.failDocumentWrites = true
        vm.savePendingTo(DOC) { result = it }
        advanceUntilIdle()
        assertEquals(false, result)
        assertEquals(listOf(DOC, DOC), files.deletedDocuments)
        assertTrue(store.files.isEmpty())
    }

    @Test
    fun `a save the sheet did not complete deletes its file, a completed one keeps it`() = runTest {
        val vm = viewModel(SavedStateHandle())

        vm.settleSave(DOC, SaveOutcome.SAVED)
        advanceUntilIdle()
        assertEquals(emptyList<String>(), files.deletedDocuments)

        vm.settleSave(DOC, SaveOutcome.CANCELLED)
        advanceUntilIdle()
        assertEquals(listOf(DOC), files.deletedDocuments)

        vm.settleSave(DOC, SaveOutcome.FAILED)
        advanceUntilIdle()
        assertEquals(listOf(DOC, DOC), files.deletedDocuments)
    }

    @Test
    fun `a sheet dismissed as the view model is cleared still deletes the file`() = runTest {
        val vm = viewModel(SavedStateHandle())

        vm.viewModelScope.cancel()
        vm.settleSave(DOC, SaveOutcome.CANCELLED)
        advanceUntilIdle()

        assertEquals(listOf(DOC), files.deletedDocuments)
    }

    @Test
    fun `a save already started runs to the end when the view model is cleared`() = runTest {
        val vm = viewModel(SavedStateHandle())
        export(vm, CsvExportAction.SAVE)
        val gate = CompletableDeferred<Unit>()
        val slow = object : ICsvFileWriter by files {
            override suspend fun writeDocument(documentUri: String, csv: String): Boolean {
                gate.await()
                return files.writeDocument(documentUri, csv)
            }
        }
        val handle = SavedStateHandle(mapOf(KEY_PENDING_SAVE to store.files.keys.single()))
        val waiting = analysisDataViewModel(
            profileStore = profileStore,
            clock = clock,
            getMergedPollenData = GetMergedPollenDataUseCase(FakePollenRepository(emptyList()), FakeForecastRepository(), clock),
            exportCsvUseCase = exportCsv,
            pendingExports = store,
            csvFiles = slow,
            savedState = handle,
        )
        var result: Boolean? = null
        waiting.savePendingTo(DOC) { result = it }
        runCurrent()

        waiting.viewModelScope.cancel()
        gate.complete(Unit)
        advanceUntilIdle()

        assertEquals(mapOf(DOC to "stub\n"), files.documents)
        assertEquals(emptyList<String>(), files.deletedDocuments)
        assertEquals(true, result)
        assertTrue("the staging was taken", store.files.isEmpty())
        assertFalse(handle.contains(KEY_PENDING_SAVE))
    }

    @Test
    fun `a picker result that arrives as the view model is cleared still saves`() = runTest {
        val handle = SavedStateHandle()
        val vm = viewModel(handle)
        export(vm, CsvExportAction.SAVE)
        var result: Boolean? = null

        vm.viewModelScope.cancel()
        vm.savePendingTo(DOC) { result = it }
        advanceUntilIdle()

        assertEquals(mapOf(DOC to "stub\n"), files.documents)
        assertEquals(true, result)
        assertTrue(store.files.isEmpty())
    }

    @Test
    fun `a new view model sweeps old share files`() = runTest {
        viewModel(SavedStateHandle())

        assertEquals(1, files.oldShareSweeps)
    }

    @Test
    fun `a save event that expires unseen discards its staged csv`() = runTest {
        val handle = SavedStateHandle()
        val vm = viewModel(handle)
        vm.exportCsv(CsvExportAction.SAVE, AppLanguage.EN, setOf("self"))
        advanceUntilIdle()
        assertTrue(handle.contains(KEY_PENDING_SAVE))

        clock.now = clock.now + (EXPORT_EVENT_TTL_MS + 1).milliseconds
        val late = async { vm.csvExportEvent.first() }
        advanceUntilIdle()

        assertFalse(late.isCompleted)
        assertFalse(handle.contains(KEY_PENDING_SAVE))
        assertTrue(store.files.isEmpty())
        late.cancel()
    }

    @Test
    fun `a new view model deletes stagings its handle does not name`() = runTest {
        store.files["pending-old.csv"] = "old"
        store.files["pending-kept.csv"] = "kept"

        viewModel(SavedStateHandle(mapOf(KEY_PENDING_SAVE to "pending-kept.csv")))

        assertEquals(setOf("pending-kept.csv"), store.files.keys)
    }

    private companion object {
        const val DOC = "content://com.android.providers.downloads.documents/document/42"
    }
}
