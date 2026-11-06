package ee.nano.domain.usecase

import ee.nano.data.local.UserProfileStore
import ee.nano.domain.enum.PollenIndicator
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.PersonExportBlock
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.UserProfile
import ee.nano.testsupport.FakePollenRepository
import ee.nano.testsupport.NoForecastRepository
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.analysisDataViewModel
import ee.nano.testsupport.stubAndroidLog
import ee.nano.testsupport.unstubAndroidLog
import ee.nano.ui.analysis.CsvExportAction
import ee.nano.ui.analysis.CsvExportEvent
import ee.nano.util.AppLanguage
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ExportFromUiStateRegressionTest {

    private val profileStore = mockk<UserProfileStore>(relaxed = true)
    private val clock = TestClock("2026-08-14T00:00:00Z")

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
        stubAndroidLog()
        every { profileStore.getSelectedStation() } returns PollenStation.TALLINN
        every { profileStore.showSymptomsFlow } returns MutableStateFlow(true)
        every { profileStore.getMonitoredSymptomIds() } returns emptySet()
        every { profileStore.profileFlow } returns MutableStateFlow(UserProfile(nickname = "Mari", avatar = "🦊"))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        unstubAndroidLog()
    }

    @Test
    fun `export output identical when built from the UI state or from its literal inputs`() = runTest {
        val tartuReading = PollenMeasurement(
            measured = "2026-06-21T08:00:00Z",
            value = "12",
            station = PollenStation.TARTU.id,
            indicator = PollenIndicator.ALTERNARIA.id
        )
        val pollenRepo = FakePollenRepository(listOf(tartuReading))
        val captured = slot<ExportInput>()
        val exportCsvUseCase = mockk<ExportCsvUseCase>()
        every { exportCsvUseCase.invoke(capture(captured), any()) } answers { ExportCsvUseCase().invoke(firstArg(), secondArg()) }
        val vm = analysisDataViewModel(
            profileStore = profileStore,
            clock = clock,
            getMergedPollenData = GetMergedPollenDataUseCase(pollenRepo, NoForecastRepository, clock),
            exportCsvUseCase = exportCsvUseCase
        )
        vm.setStation(PollenStation.TARTU)
        vm.setIndicators(setOf(PollenIndicator.ALTERNARIA.id, PollenIndicator.GOOSEFOOT.id))
        vm.setDateRange("2026-06-20", "2026-06-22")
        advanceUntilIdle()

        val event = async { vm.csvExportEvent.first() }
        runCurrent()
        vm.exportCsv(CsvExportAction.SAVE, AppLanguage.EN, setOf("self"))
        advanceUntilIdle()
        val exported = event.await()

        val expected = ExportInput(
            measurements = listOf(tartuReading),
            selectedIndicatorIds = setOf(PollenIndicator.ALTERNARIA.id, PollenIndicator.GOOSEFOOT.id),
            dateRange = DateRange.of("2026-06-20", "2026-06-22"),
            stationName = "Tartu",
            people = listOf(PersonExportBlock(displayName = "🦊 Mari")),
            defaultPersonName = "Mine"
        )
        assertTrue("the export failed: $exported", exported is CsvExportEvent.Save)
        assertEquals(PollenStation.TARTU, pollenRepo.lastStation)
        assertEquals("Tartu", captured.captured.stationName)
        assertEquals(expected.selectedIndicatorIds, captured.captured.selectedIndicatorIds)
        assertEquals(expected.dateRange, captured.captured.dateRange)
        assertEquals(listOf("🦊 Mari"), captured.captured.people.map { it.displayName })
        assertEquals(expected, captured.captured)
        assertEquals(ExportCsvUseCase().invoke(expected, lang = AppLanguage.EN), (exported as CsvExportEvent.Save).payload.csv)
    }
}
