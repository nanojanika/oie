package ee.nano.data.local

import android.app.Application
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import ee.nano.data.repository.MedicationRepositoryImpl
import ee.nano.domain.model.MedicationEntry
import ee.nano.domain.model.MedicationRecord
import ee.nano.domain.model.PersonTarget
import ee.nano.domain.model.medicationChoiceOf
import ee.nano.domain.model.withCourseToggled
import ee.nano.domain.usecase.ObservePersonCoursesUseCase
import ee.nano.testsupport.FakeSyncRoles
import ee.nano.testsupport.FakeUserProfileRepository
import ee.nano.testsupport.RobolectricSdk
import ee.nano.testsupport.TestClock
import ee.nano.testsupport.selectedContextRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.seconds

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [RobolectricSdk.TARGET])
class OwnMedicineCoursesRoomTest {

    @Test
    fun `a medicine the user adds and then uses in courses is offered and chosen, for each person`() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Application>(), DiaryDatabase::class.java)
            .setDriver(AndroidSQLiteDriver()).allowMainThreadQueries().build()
        try {
            val medications = MedicationRepositoryImpl(db.medicationDao())
            val context = selectedContextRepository(FakeUserProfileRepository())
            val sync = FakeSyncRoles()
            val observe = ObservePersonCoursesUseCase(medications, context, sync, sync, sync, TestClock("2026-12-24T09:00:00Z"))
            listOf(
                PersonTarget.Self to null,
                PersonTarget.LinkedChild("kid") to "kid",
                PersonTarget.ManagedDependent("dep") to "dep"
            ).forEach { (person, uid) ->
                context.transformContext { it.copy(activePerson = person) }
                val own = medications.insertMedicationWithFreshId(MedicationRecord(name = "Minu tilgad", isCustom = true, targetUid = uid))
                val spring = medications.insertMedicationEntryWithFreshId(
                    MedicationEntry(medicationId = own.id, startDate = "2026-04-01", endDate = "2026-04-30", targetUid = uid)
                )
                val winter = medications.insertMedicationEntryWithFreshId(MedicationEntry(medicationId = own.id, startDate = "2026-12-01", targetUid = uid))

                val known = withTimeout(10.seconds) { observe().first { it.courses.size == 2 } }
                val choice = medicationChoiceOf(known, context.selectedContext.value.withCourseToggled(spring.courseId()))

                assertEquals(person, known.person)
                assertEquals(
                    listOf("Minu tilgad" to winter.courseId(), "Minu tilgad" to spring.courseId()),
                    known.courses.map { it.medicationName to it.courseId }
                )
                assertEquals(listOf(spring.courseId()), choice.shown(known.courses).map { it.courseId })
            }
        } finally {
            db.close()
        }
    }

    private fun MedicationEntry.courseId() = remoteId ?: id
}
