package ee.nano.util

import ee.nano.domain.repository.IPersonCacheRepository
import ee.nano.notification.reminderPersonName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NicknameLabelsAndroidTest {

    @Test
    fun `a reminder title names a nameless child or dependent by the cached person type`() {
        val child = IPersonCacheRepository.TYPE_CHILD
        val dependent = IPersonCacheRepository.TYPE_DEPENDENT
        assertEquals("Child", reminderPersonName("kid", "", child, AppLanguage.EN))
        assertEquals("Person", reminderPersonName("dep", "", dependent, AppLanguage.EN))
        assertEquals("Person", reminderPersonName("gone", "", null, AppLanguage.EN))
        assertEquals("Child", reminderPersonName("kid", "Laps", null, AppLanguage.EN))
        assertEquals("Vanem", reminderPersonName("dep", "Vanem", IPersonCacheRepository.TYPE_DEPENDENT, AppLanguage.EN))
        assertEquals("Mari", reminderPersonName("kid", "Mari", child, AppLanguage.EN))
        assertEquals("", reminderPersonName(null, "", null, AppLanguage.EN))
        assertNull(reminderPersonName("kid", null, child, AppLanguage.EN))
    }
}
