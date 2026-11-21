package ee.nano.ui.diary

import ee.nano.app.BuildFlags
import ee.nano.data.local.KeyValueStore
import ee.nano.data.repository.StudyVariantRepositoryImpl
import ee.nano.data.repository.StudyVariantRepositoryImpl.Companion.KEY_STUDY_VARIANT
import ee.nano.di.metro.ProfileBindings
import ee.nano.domain.enum.StudyVariant
import ee.nano.testsupport.FakeKeyValueStore
import org.junit.Assert.assertEquals
import org.junit.Test

class StudyVariantRepositoryTest {

    private class CountingStore(private val store: KeyValueStore) : KeyValueStore by store {
        var reads = 0
        override fun getString(key: String, default: String?): String? {
            reads++
            return store.getString(key, default)
        }
    }

    private fun storeWith(value: String?) = FakeKeyValueStore().apply {
        if (value != null) edit { putString(KEY_STUDY_VARIANT, value) }
    }

    @Test
    fun `a release build gives A without reading the stored B and ignores the setter`() {
        val stored = storeWith("B")
        val counting = CountingStore(stored)
        val repository = ProfileBindings.provideStudyVariantRepository(counting, BuildFlags.PRODUCTION)

        assertEquals(StudyVariant.A, repository.variant.value)
        repository.setVariant(StudyVariant.B)

        assertEquals(StudyVariant.A, repository.variant.value)
        assertEquals("B", stored.getString(KEY_STUDY_VARIANT, null))
        assertEquals("the release build never reads the stored variant", 0, counting.reads)
    }

    @Test
    fun `a release build does not write the variant`() {
        val stored = storeWith(null)
        val repository = StudyVariantRepositoryImpl(stored, switchable = false)

        repository.setVariant(StudyVariant.B)

        assertEquals(null, stored.getString(KEY_STUDY_VARIANT, null))
    }

    @Test
    fun `a debug build with no stored variant gives A`() {
        val repository = ProfileBindings.provideStudyVariantRepository(storeWith(null), BuildFlags.PRODUCTION.copy(debug = true))

        assertEquals(StudyVariant.A, repository.variant.value)
    }

    @Test
    fun `an unknown stored value reads as A`() {
        listOf("C", "", "b", "AB").forEach { value ->
            assertEquals(value, StudyVariant.A, StudyVariantRepositoryImpl(storeWith(value), switchable = true).variant.value)
        }
    }

    @Test
    fun `a debug build reads B and keeps a switch for the next start`() {
        val stored = storeWith("B")
        assertEquals(StudyVariant.B, StudyVariantRepositoryImpl(stored, switchable = true).variant.value)

        val repository = StudyVariantRepositoryImpl(stored, switchable = true)
        repository.setVariant(StudyVariant.A)

        assertEquals(StudyVariant.A, repository.variant.value)
        assertEquals(StudyVariant.A, StudyVariantRepositoryImpl(stored, switchable = true).variant.value)
    }
}
