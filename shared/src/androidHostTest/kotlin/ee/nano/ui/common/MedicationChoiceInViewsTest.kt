package ee.nano.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.DateRange
import ee.nano.domain.model.LinkedChild
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationPeriodDisplay
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.PollenMeasurement
import ee.nano.domain.model.withCourseToggled
import ee.nano.domain.model.withEveryCourse
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.usecase.ExportCsvUseCase
import ee.nano.domain.usecase.ExportInput
import ee.nano.domain.usecase.GetMergedPollenDataUseCase
import ee.nano.testsupport.FakeForecastRepository
import ee.nano.testsupport.FakeMedicationRepository
import ee.nano.testsupport.FakePollenRepository
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.analysisDataViewModel
import ee.nano.testsupport.pollenForecastViewModel
import ee.nano.testsupport.pollenViewModel
import ee.nano.testsupport.selectedContextRepository
import ee.nano.ui.analysis.CsvExportAction
import ee.nano.util.AppLanguage
import ee.nano.util.DateUtils
import ee.nano.util.DefaultClock
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MedicationChoiceInViewsTest {

    private val today = DateUtils.today(DefaultClock())
    private val start = DateUtils.addDays(today, -5)
    private val profile = FakeUserProfileRepository(PollenStation.TALLINN)
    private val context = selectedContextRepository(profile)
    private val sync = FakeSyncRoles()
    private val opened = mutableListOf<ViewModel>()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        sync.linkedChildren.value = listOf(LinkedChild(uid = MARI, nickname = "Mari", avatar = "🦋", colorIndex = 0))
        sync.childrenMedicationRecords.value = mapOf(
            MARI to listOf(MedicationRecord(id = 5L, name = "Zyrtec"), MedicationRecord(id = 6L, name = "Tilgad", isCustom = true))
        )
        sync.childrenMedicationEntries.value = mapOf(
            MARI to listOf(
                MedicationEntry(id = ZYRTEC, medicationId = 5L, startDate = start),
                MedicationEntry(id = DROPS, medicationId = 6L, startDate = DateUtils.addDays(today, -3)),
                MedicationEntry(id = OLD, medicationId = 5L, startDate = "2024-05-01", endDate = "2024-06-01")
            )
        )
        context.transformContext { it.copy(activePerson = PersonTarget.LinkedChild(MARI), dateRange = DateRange.of(start, today)) }
    }

    @After
    fun tearDown() {
        opened.forEach { it.viewModelScope.coroutineContext[Job]?.cancel() }
        Dispatchers.resetMain()
    }

    private fun <T> ViewModel.collected(state: StateFlow<T>): StateFlow<T> {
        opened += this
        viewModelScope.launch { state.collect {} }
        return state
    }

    private fun pollen(medications: IMedicationRepository = FakeMedicationRepository()) = pollenViewModel(
        medications = medications,
        repository = FakePollenRepository(listOf(PollenMeasurement(measured = "$today 01:00:00", value = "20", station = 23, indicator = 44))),
        profileStore = profile,
        contextRepo = context,
        sync = sync
    )

    private fun forecast(medications: IMedicationRepository = FakeMedicationRepository()) = pollenForecastViewModel(
        repository = FakeForecastRepository(),
        profileRepository = profile,
        contextRepo = context,
        sync = sync,
        medications = medications
    )

    private fun analysis(
        exportCsv: ExportCsvUseCase = ExportCsvUseCase(),
        medications: IMedicationRepository = FakeMedicationRepository()
    ) = analysisDataViewModel(
        medications = medications,
        profileStore = profile,
        contextRepo = context,
        sync = sync,
        clock = DefaultClock(),
        exportCsvUseCase = exportCsv,
        getMergedPollenData = GetMergedPollenDataUseCase(FakePollenRepository(emptyList()), FakeForecastRepository(), DefaultClock())
    )

    private fun follows(shown: () -> List<MedicationPeriodDisplay>, offered: () -> List<Long>) {
        fun ids() = shown().map { it.courseId }.toSet()
        assertEquals("every course of the period", setOf(ZYRTEC, DROPS), ids())
        assertEquals("the menu has the old course too", listOf(DROPS, ZYRTEC, OLD), offered())

        context.transformContext { it.withCourseToggled(DROPS) }
        assertEquals(setOf(DROPS), ids())
        context.transformContext { it.withCourseToggled(ZYRTEC) }
        assertEquals(setOf(ZYRTEC, DROPS), ids())
        context.transformContext { it.withCourseToggled(DROPS) }
        assertEquals(setOf(ZYRTEC), ids())
        context.transformContext { it.withEveryCourse() }
        assertEquals(setOf(ZYRTEC, DROPS), ids())
    }

    @Test
    fun `Õietolm shows the chosen courses`() {
        val vm = pollen()
        val state = vm.collected(vm.uiState)
        vm.toggleShowMedications()

        follows({ state.value.medicationPeriods }, { state.value.medicationChoice.courses.map { it.courseId } })
    }

    @Test
    fun `Analüüs shows the chosen courses`() {
        val vm = analysis()
        val state = vm.collected(vm.uiState)

        follows({ state.value.data.medicationPeriods }, { state.value.medicationChoice.courses.map { it.courseId } })
    }

    @Test
    fun `Prognoos shows the chosen courses`() {
        val vm = forecast()
        val state = vm.collected(vm.uiState)
        vm.loadForecastMarkOverlays(start, today)

        follows({ state.value.overlays.medicationPeriods }, { state.value.medicationChoice.courses.map { it.courseId } })
    }

    @Test
    fun `courses of an own medicine saved on the device are chosen in every view for every person`() {
        listOf(PersonTarget.Self to null, PersonTarget.LinkedChild("kid") to "kid", PersonTarget.ManagedDependent("dep") to "dep").forEach { (person, uid) ->
            context.transformContext { it.copy(activePerson = person) }
            val medications = FakeMedicationRepository(
                records = listOf(
                    MedicationRecord(id = 1L, name = "Desloratadiin"),
                    MedicationRecord(id = 30L, name = "Vanaema tilgad", isCustom = true, targetUid = uid)
                ),
                entries = listOf(
                    MedicationEntry(id = ZYRTEC, medicationId = 1L, startDate = start, targetUid = uid),
                    MedicationEntry(id = DROPS, medicationId = 30L, startDate = start, targetUid = uid)
                )
            )
            val pollen = pollen(medications).also { it.toggleShowMedications() }
            val analysis = analysis(medications = medications)
            val forecast = forecast(medications)
            val pollenState = pollen.collected(pollen.uiState)
            val analysisState = analysis.collected(analysis.uiState)
            val forecastState = forecast.collected(forecast.uiState)
            forecast.loadForecastMarkOverlays(start, today)
            fun shown() = listOf(
                pollenState.value.medicationPeriods,
                analysisState.value.data.medicationPeriods,
                forecastState.value.overlays.medicationPeriods
            ).map { periods -> periods.map { it.medicationName }.toSet() }

            assertEquals("$person", List(3) { setOf("Desloratadiin", "Vanaema tilgad") }, shown())
            context.transformContext { it.withCourseToggled(DROPS) }
            assertEquals("$person", List(3) { setOf("Vanaema tilgad") }, shown())
        }
    }

    @Test
    fun `an old choice holds in the first state, before the courses are known`() {
        context.transformContext { it.withCourseToggled(ZYRTEC) }

        assertEquals(setOf(ZYRTEC), pollen().also { opened += it }.uiState.value.medicationChoice.chosenIds)
    }

    @Test
    fun `the CSV export keeps every course`() {
        val input = slot<ExportInput>()
        val exportCsv = mockk<ExportCsvUseCase>()
        every { exportCsv.invoke(capture(input), any()) } returns "csv"
        val vm = analysis(exportCsv)
        val _ = vm.collected(vm.uiState)
        context.transformContext { it.withCourseToggled(DROPS) }

        vm.exportCsv(CsvExportAction.SAVE, AppLanguage.ET, setOf("child:$MARI"))

        assertEquals(setOf(ZYRTEC, DROPS), input.captured.people.single().medicationPeriods.map { it.courseId }.toSet())
    }

    private companion object {
        const val MARI = "mari"
        const val ZYRTEC = 101L
        const val DROPS = 102L
        const val OLD = 103L
    }
}
