package ee.nano.ui.diary

import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.CustomIcon
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.SymptomRecord
import ee.nano.domain.repository.IDayMarkRepository
import ee.nano.domain.repository.IDiaryEntryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IPollenRepository
import ee.nano.domain.repository.ISymptomCatalogRepository
import ee.nano.domain.repository.IUserProfileRepository
import ee.nano.testsupport.FakeMedicationReminderScheduler
import ee.nano.testsupport.calendarViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarCatalogSharingTest {

    private val testDispatcher = StandardTestDispatcher()
    private val symptoms = MutableStateFlow(emptyList<SymptomRecord>())
    private val icons = MutableStateFlow(emptyList<CustomIcon>())
    private val medicationRecords = MutableStateFlow(emptyList<MedicationRecord>())

    private val symptomCatalog = mockk<ISymptomCatalogRepository>(relaxed = true)
    private val medications = mockk<IMedicationRepository>(relaxed = true)
    private val diaryEntries = mockk<IDiaryEntryRepository>(relaxed = true)
    private val dayMarks = mockk<IDayMarkRepository>(relaxed = true)
    private val pollenRepo = mockk<IPollenRepository>(relaxed = true)
    private val profileStore = mockk<IUserProfileRepository>(relaxed = true)

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        every { profileStore.getSelectedStation() } returns PollenStation.DEFAULT
        every { profileStore.profileFlow } returns kotlinx.coroutines.flow.MutableStateFlow(ee.nano.domain.model.UserProfile())
        every { symptomCatalog.getAllSymptoms() } returns symptoms
        every { symptomCatalog.getAllCustomIcons() } returns icons
        every { medications.getAllMedications(any()) } returns medicationRecords
        coEvery { medications.getUncompletedMedicationEntries() } returns emptyList()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test(timeout = 30_000)
    fun `catalog upstreams stop five seconds after the last collector and keep their last value`() {
        val viewModel = calendarViewModel(
            diaryEntries = diaryEntries, symptomCatalog = symptomCatalog, dayMarks = dayMarks, medications = medications,
            pollenRepo = pollenRepo, reminderScheduler = FakeMedicationReminderScheduler(), profileStore = profileStore,
            dayCheckIntervalMillis = Long.MAX_VALUE
        )
        val scheduler = testDispatcher.scheduler
        scheduler.runCurrent()
        assertEquals(listOf(0, 0, 0), subscriptions())

        val screen = CoroutineScope(testDispatcher)
        screen.launch { viewModel.allSymptoms.collect {} }
        screen.launch { viewModel.allCustomIcons.collect {} }
        screen.launch { viewModel.allMedications.collect {} }
        scheduler.runCurrent()
        assertEquals(listOf(1, 1, 1), subscriptions())

        val itch = SymptomRecord(id = 7, nameEt = "Sügelus", icon = "x")
        symptoms.value = listOf(itch)
        scheduler.runCurrent()
        assertEquals(listOf(itch), viewModel.allSymptoms.value)

        screen.cancel()
        scheduler.advanceTimeBy(4_999)
        scheduler.runCurrent()
        assertEquals(listOf(1, 1, 1), subscriptions())

        scheduler.advanceTimeBy(2)
        scheduler.runCurrent()
        assertEquals(listOf(0, 0, 0), subscriptions())
        assertEquals(listOf(itch), viewModel.allSymptoms.value)
    }

    private fun subscriptions() = listOf(symptoms, icons, medicationRecords).map { it.subscriptionCount.value }
}
