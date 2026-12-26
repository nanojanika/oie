package ee.nano.testsupport

import ee.nano.domain.enum.DiarySubTab
import ee.nano.domain.enum.StartView
import ee.nano.domain.enum.PollenStation
import ee.nano.domain.model.UserProfile
import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.util.AppLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FakeProfileRepositoriesTest {

    @Test
    fun `every write that changes get is published on profileFlow afterwards`() {
        val profile = FakeUserProfileRepository()

        profile.save(UserProfile(nickname = "Mari"))
        assertEquals(profile.get(), profile.profileFlow.value)
        profile.setFirebaseUid("uid-1")
        assertEquals("uid-1", profile.profileFlow.value.firebaseUid)
        profile.setStartView(StartView.POLLEN)
        profile.setDiaryTab(DiarySubTab.ALLERGY)
        assertEquals(StartView.POLLEN to DiarySubTab.ALLERGY, profile.profileFlow.value.let { it.startView to it.diaryTab })
        profile.setShowSymptoms(false)
        assertFalse(profile.profileFlow.value.showSymptoms)
        assertFalse(profile.showSymptomsFlow.value)

        assertEquals(profile.get(), profile.profileFlow.value)
        assertEquals("Mari", profile.get().nickname)
    }

    @Test
    fun `the station and show-symptoms writes read back the way the store reads them`() {
        val profile = FakeUserProfileRepository(PollenStation.TARTU)
        assertEquals(PollenStation.TARTU, profile.getSelectedStation())

        profile.setSelectedStation(PollenStation.TALLINN.id)
        assertEquals(PollenStation.TALLINN, profile.getSelectedStation())
        assertEquals(PollenStation.TALLINN.id, profile.profileFlow.value.selectedStation)
        assertEquals(1, profile.stationWrites)

        profile.save(UserProfile(selectedStation = PollenStation.TARTU.id, showSymptoms = false))
        assertEquals(PollenStation.TARTU, profile.getSelectedStation())
        assertFalse(profile.showSymptomsFlow.value)
        assertFalse(profile.getShowSymptoms())
    }

    @Test
    fun `the language round-trips and starts in estonian`() {
        val profile = FakeUserProfileRepository()
        assertEquals(AppLanguage.ET, profile.getLanguage())

        assertEquals(AppLanguage.ET, profile.languageFlow.value)

        profile.setLanguage(AppLanguage.EN)

        assertEquals(AppLanguage.EN, profile.getLanguage())
        assertEquals(AppLanguage.EN, profile.languageFlow.value, "the store publishes a pick on languageFlow at once")
    }

    @Test
    fun `monitored ids round-trip and start empty`() {
        val profile = FakeUserProfileRepository()
        assertEquals(emptySet<Long>(), profile.getMonitoredSymptomIds())

        profile.setMonitoredSymptomIds(setOf(3L, 5L))

        assertEquals(setOf(3L, 5L), profile.getMonitoredSymptomIds())
    }

    @Test
    fun `the person cache round-trips and a null uid names the owner`() {
        val profile = FakeUserProfileRepository().apply { save(UserProfile(nickname = "Mari")) }
        val cache = FakePersonCacheRepository(profile)

        cache.savePersonName("kid", "Kai")
        cache.savePersonType("kid", IPersonCacheRepository.TYPE_CHILD)
        cache.savePersonInactive("kid", true)

        assertEquals("Kai", cache.getPersonName("kid"))
        assertEquals("Mari", cache.getPersonName(null))
        assertEquals(IPersonCacheRepository.TYPE_CHILD, cache.getPersonType("kid"))
        assertTrue(cache.isPersonInactive("kid"))
        assertNull(cache.getPersonType("gone"))
        assertFalse(cache.isPersonInactive("gone"))
    }
}
