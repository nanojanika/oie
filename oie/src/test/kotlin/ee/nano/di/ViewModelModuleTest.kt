package ee.nano.di

import ee.nano.domain.model.SelectedAppContext
import ee.nano.domain.repository.IDiaryRepository
import ee.nano.domain.repository.IMedicationRepository
import ee.nano.domain.repository.IOieRepository
import ee.nano.domain.repository.ISelectedContextRepository
import ee.nano.ui.analysis.EffectivenessTimelineViewModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.koin.core.KoinApplication
import org.koin.dsl.koinApplication
import org.koin.dsl.module

@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelModuleTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var koinApplication: KoinApplication

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        if (::koinApplication.isInitialized) {
            koinApplication.close()
        }
        Dispatchers.resetMain()
    }

    @Test
    fun `effectiveness timeline ViewModel resolves with production wiring`() {
        val contextRepository = mockk<ISelectedContextRepository>()
        every { contextRepository.selectedContext } returns MutableStateFlow(SelectedAppContext())

        val repositoryDependencies = module {
            single<IOieRepository> { mockk() }
            single<IDiaryRepository> { mockk() }
            single<IMedicationRepository> { mockk() }
            single<ISelectedContextRepository> { contextRepository }
        }

        koinApplication = koinApplication {
            modules(repositoryDependencies, viewModelModule)
        }

        assertNotNull(koinApplication.koin.get<EffectivenessTimelineViewModel>())
    }
}
